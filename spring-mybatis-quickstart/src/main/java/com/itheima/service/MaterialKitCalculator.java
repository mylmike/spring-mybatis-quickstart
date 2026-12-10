package com.itheima.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 物料齐套核心算法的服务端版本（2026-12-06）。
 *
 * 从 MaterialSchedule.vue::computeAvailability 逐条移植，确保「页面前台算」与
 * 「后台一键提交算」结果一致：
 *   1) 分组：普通物料按品号；品名命中 imaduc_t 关键字的专单专用包装物料按「品号+订单号」；
 *   2) 占用顺序：锁定(sfakucstus='Y') → 开工日期(sfaa019) → 优先级(sfahucseq 小在前)，严格在前才占用；
 *   3) 可供应量 sfakuc017 = 库存总量 − 前面各行的未领量合计，再按本行未领量封顶；
 *   4) 真实工单成套数 = round(可供应量 × 生产数量 / 总应发量)，齐套 = 可供应量 >= 未领量；
 *   5) 库存伪工单（'库存'/'可供应库存'）：成套数 = 可供应量，齐套 = 可供应量 == 未领量；
 *   6) 返回每张工单所有物料行的最小成套数（供回写 sfahuc_t.sfahuc017）。
 *
 * 纯 Java、无 Spring/DB 依赖，便于单元测试；行对象用 Map 是为了直接承接 Controller/Mapper 的 JSON 行。
 */
public final class MaterialKitCalculator {

    private MaterialKitCalculator() {}

    /** 与前端 STOCK_WORK_ORDERS 保持一致：两类伪工单同口径 */
    private static final Set<String> STOCK_WORK_ORDERS = Set.of("库存", "可供应库存");

    public static boolean isStockWorkOrder(Object wo) {
        return STOCK_WORK_ORDERS.contains(str(wo));
    }

    /** 计算结果：rows 被就地写入 availQty/kitQty/kitFlag；kits 为 [{workOrderNo,kits}] */
    public static final class Result {
        public final List<Map<String, Object>> kits = new ArrayList<>();
    }

    public static Result calculate(List<Map<String, Object>> rows, Collection<String> lotKeywords) {
        Result result = new Result();
        if (rows == null || rows.isEmpty()) return result;
        List<String> keywords = lotKeywords == null ? List.of() : lotKeywords.stream().map(String::trim).filter(s -> !s.isEmpty()).toList();

        Map<String, List<Map<String, Object>>> groups = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String item = str(row.get("itemno"));
            if (item.isEmpty()) continue;
            String name = str(row.get("itemName"));
            boolean lot = keywords.stream().anyMatch(name::contains);
            String key = lot ? item + "||" + str(row.get("orderno")) : item;
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
        }

        for (List<Map<String, Object>> list : groups.values()) {
            BigDecimal stock = decimal(list.get(0).get("stockQty"));
            // 坑点：行对象会被写入 availQty/kitQty 而改变 hashCode，普通 HashMap 以行为 key 会查不到前序行，
            // 导致「更早工单占用库存」失效。这里必须按对象身份寻址。
            Map<Map<String, Object>, double[]> orderKeys = new IdentityHashMap<>();
            Map<Map<String, Object>, BigDecimal> unissuedMap = new IdentityHashMap<>();
            for (Map<String, Object> r : list) {
                orderKeys.put(r, orderKey(r));
                unissuedMap.put(r, unissuedOf(r));
            }
            for (Map<String, Object> r : list) {
                BigDecimal myUnissued = unissuedMap.get(r);
                // 已发完料：不占用也不再分库存，成套数取工单总应发量（与前端保持一致）
                if (myUnissued != null && myUnissued.compareTo(BigDecimal.ZERO) <= 0) {
                    r.put("availQty", BigDecimal.ZERO);
                    r.put("kitQty", decimal(r.get("orderqty")).setScale(0, RoundingMode.HALF_UP));
                    r.put("kitFlag", "Y");
                    continue;
                }
                double[] myKey = orderKeys.get(r);
                BigDecimal occupied = BigDecimal.ZERO;
                for (Map<String, Object> other : list) {
                    if (other == r) continue;
                    BigDecimal ou = unissuedMap.get(other);
                    if (ou == null || ou.compareTo(BigDecimal.ZERO) <= 0) continue;
                    if (!before(orderKeys.get(other), myKey)) continue;
                    occupied = occupied.add(ou);
                }
                BigDecimal avail = stock.subtract(occupied);
                if (myUnissued != null && avail.compareTo(myUnissued) >= 0) avail = myUnissued;
                if (avail.compareTo(BigDecimal.ZERO) < 0) avail = BigDecimal.ZERO;
                r.put("availQty", avail);

                if (isStockWorkOrder(r.get("sfaadocno"))) {
                    // 库存伪工单：成套数 = 可供应量；齐套 = 可供应量 == 未领量（1e-6 容差）
                    r.put("kitQty", avail);
                    boolean ok = myUnissued != null && avail.subtract(myUnissued).abs().compareTo(new BigDecimal("0.000001")) < 0;
                    r.put("kitFlag", ok ? "Y" : "N");
                } else {
                    BigDecimal total = decimal(r.get("orderqty"));   // sfba013 总应发量
                    BigDecimal produce = decimal(r.get("produceQty")); // sfaa012 生产数量
                    BigDecimal kits = total.compareTo(BigDecimal.ZERO) == 0
                            ? null : avail.multiply(produce).divide(total, 0, RoundingMode.HALF_UP);
                    r.put("kitQty", kits == null ? "" : kits);
                    r.put("kitFlag", avail.subtract(myUnissued == null ? BigDecimal.ZERO : myUnissued).compareTo(BigDecimal.ZERO) >= 0 ? "Y" : "N");
                }
            }
        }

        Map<String, BigDecimal> byWo = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            String wo = str(r.get("sfaadocno"));
            Object kit = r.get("kitQty");
            if (wo.isEmpty() || kit == null || "".equals(kit)) continue;
            BigDecimal k = decimal(kit);
            BigDecimal old = byWo.get(wo);
            if (old == null || k.compareTo(old) < 0) byWo.put(wo, k);
        }
        for (Map.Entry<String, BigDecimal> e : byWo.entrySet()) {
            Map<String, Object> one = new HashMap<>();
            one.put("workOrderNo", e.getKey());
            one.put("kits", e.getValue().toPlainString());
            result.kits.add(one);
        }
        return result;
    }

    /** 未领量：有 sfba016（已发料量）时按 总应发-已发；否则沿用库里回显的 unissuedQty；都没有返回 null */
    private static BigDecimal unissuedOf(Map<String, Object> row) {
        Object issued = row.get("sfba016");
        if (issued != null && !str(issued).isEmpty()) {
            return decimal(row.get("orderqty")).subtract(decimal(issued));
        }
        Object saved = row.get("unissuedQty");
        return saved == null || str(saved).isEmpty() ? null : decimal(saved);
    }

    /** 优先序：locked(1/0) + 日期 + 优先级；无日期视为 9999-12-31，无优先级视为 +∞ */
    private static double[] orderKey(Map<String, Object> row) {
        double locked = "Y".equalsIgnoreCase(str(row.get("sfakucstus"))) ? 1 : 0;
        String d = str(row.get("sfaa019"));
        String date = d.length() >= 10 ? d.substring(0, 10) : (d.isEmpty() ? "9999-12-31" : d);
        String p = str(row.get("sfahucseq"));
        double prio = Double.POSITIVE_INFINITY;
        if (!p.isEmpty()) {
            try { prio = Double.parseDouble(p); } catch (NumberFormatException ignored) { }
        }
        return new double[]{locked, dateToDouble(date), prio};
    }

    /** YYYY-MM-DD → 可比较的 double，兼容其它长度的字符串（按字典序逐位加权） */
    private static double dateToDouble(String s) {
        if (s.length() == 10 && s.charAt(4) == '-' && s.charAt(7) == '-') {
            return Double.parseDouble(s.substring(0, 4) + s.substring(5, 7) + s.substring(8, 10));
        }
        double v = 0;
        for (int i = 0; i < s.length() && i < 12; i++) v += s.charAt(i) * Math.pow(128, 11 - i);
        return v;
    }

    /** a 是否严格排在 b 前面（完全相同优先序的行互不占用，与前端一致） */
    private static boolean before(double[] a, double[] b) {
        if (a[0] != b[0]) return a[0] > b[0];
        if (a[1] != b[1]) return a[1] < b[1];
        return a[2] < b[2];
    }

    private static BigDecimal decimal(Object v) {
        if (v == null || "".equals(str(v))) return BigDecimal.ZERO;
        if (v instanceof BigDecimal bd) return bd;
        if (v instanceof Number n) return new BigDecimal(n.toString());
        try { return new BigDecimal(str(v).replace(",", "")); } catch (NumberFormatException e) { return BigDecimal.ZERO; }
    }

    private static String str(Object v) { return v == null ? "" : String.valueOf(v).trim(); }
}
