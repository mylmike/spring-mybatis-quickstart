package com.itheima.service;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import com.itheima.controller.IndexController;
import com.itheima.mapper.second.LogkucMapper;
import com.itheima.service.MaterialKitBatchStore.BatchTask;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 物料齐套性后台计算 Worker（2026-12-06）。
 *
 * 与主计划 MainPlanBatchWorker 同一套异步骨架，但业务上复刻浏览器端
 * MaterialPlanSchedule.runAutoCalculate（全量模式）+ MaterialSchedule.computeAvailability：
 *   字段检查 → 清空 sfakuc_t → 全量查 sfahuc_t → 批量展开工单/请购/子工单
 *   → 补品名/库存 → Java 算可供应量/成套数/齐套标志 → 批量保存 → 回写 sfahuc_t/sfakuc_t。
 *
 * 注意：本 Worker 复用 IndexController 的 public 方法（与 MainPlanBatchWorker 已有先例一致），
 * 这些方法的 @Transactional 在跨 Bean 调用时正常生效；每批独立调用，避免一次大事务长锁。
 * 全量重算会先清空 sfakuc_t，Controller 已按 ent+site 做互斥，取消采用阶段边界协作式退出。
 */
@Service
@SuppressWarnings({"unchecked", "deprecation"}) // Hutool JSONObject.put 已标记 deprecated，但项目其它批处理沿用；这里保持同一写法
public class MaterialKitBatchWorker {

    @Autowired
    private IndexController indexController;

    @Autowired
    private LogkucMapper logkucMapper;

    private static final int WO_BATCH = 150;
    private static final int KEY_BATCH = 300;
    private static final int REQ_ORDER_BATCH = 100;
    private static final int STOCK_BATCH = 1000;
    private static final int LOT_STOCK_BATCH = 200;
    private static final int SAVE_BATCH = 500;
    private static final int WRITE_BATCH = 200;

    /** @Async 必须经 Spring 代理调用（Controller 注入本 Bean 即满足）；线程池复用主计划的专用池 */
    @Async("mainPlanBatchExecutor")
    public void execute(BatchTask task) {
        int recordCount = 0;
        task.status = MaterialKitBatchStore.ST_RUNNING;
        task.startMs = System.currentTimeMillis();
        try {
            mark(task, 3, "提交成功，开始后台物料齐套计算");
            checkColumns(task);

            mark(task, 8, "正在清空物料计划档 sfakuc_t ...");
            checkCancel(task);
            call(indexController.clearMaterialPlan(reqOf(task)));

            mark(task, 12, "正在查询车间排程工单 ...");
            JSONObject sfahucRes = (JSONObject) indexController.querySfahuc(reqOf(task));
            JSONArray master = new JSONArray(array(sfahucRes.get("master")));
            checkCancel(task);

            mark(task, 18, "正在整理工单/库存行 ...");
            List<Map<String, Object>> sourceRows = buildSourceRows(master);
            List<Map<String, Object>> rows = expandRows(task, sourceRows);
            if (rows.isEmpty()) throw new RuntimeException("没有可计算的工单/库存行，sfakuc_t 未写入");
            checkCancel(task);

            mark(task, 58, "正在补齐品名规格与库存总数量 ...");
            fillItemInfo(task, rows);
            fillStockQty(task, rows);
            checkCancel(task);

            mark(task, 64, "正在计算库存可供应量与成套数 ...");
            List<String> keywords = lotKeywords(task);
            MaterialKitCalculator.Result calc = MaterialKitCalculator.calculate(rows, keywords);
            checkCancel(task);

            mark(task, 68, "正在处理采购件未关联请购单 ...");
            if (task.forceUnmatched) fillUnmatchedRequisitions(task, rows);
            markLinkedFlag(rows);
            checkCancel(task);

            mark(task, 74, "正在分批保存物料计划档 ...");
            List<Map<String, Object>> saves = toSaveRows(task, rows);
            recordCount = saveRows(task, saves);
            checkCancel(task);

            mark(task, 84, "正在回写工单齐套数 sfahuc017 ...");
            writeKits(task, calc.kits);
            checkCancel(task);

            mark(task, 90, "正在回写齐套标志 ...");
            writeFlags(task, calc.kits);
            checkCancel(task);

            mark(task, 95, "正在回写库存行齐套结果 ...");
            writeStockKits(task, rows);
            checkCancel(task);

            mark(task, 98, "正在回写工单计算日期 sfahuc024 ...");
            writeCalcDates(task, calc.kits);

            task.status = MaterialKitBatchStore.ST_DONE;
            task.progress = 100;
            task.stage = "计算完成";
            task.result = "保存 " + recordCount + " 行；回写齐套数 " + calc.kits.size() + " 张工单"
                    + (task.cancelled ? "（已终止）" : "");
        } catch (CancelledException e) {
            task.status = MaterialKitBatchStore.ST_CANCELLED;
            task.result = "任务已终止（终止前阶段：" + task.stage + "）";
        } catch (Exception e) {
            task.status = MaterialKitBatchStore.ST_FAILED;
            task.result = "处理失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            e.printStackTrace();
        } finally {
            task.endMs = System.currentTimeMillis();
            finishDb(task, recordCount);
        }
    }

    // ------------------------------------------------------------------ 阶段实现

    /** 前置字段检查：缺列直接失败，避免清表后写到一半才发现列不存在 */
    private void checkColumns(BatchTask task) {
        JSONObject res = indexController.querySfakucColumns(new JSONObject());
        if (Boolean.FALSE.equals(res.getBool("success", true))) {
            throw new RuntimeException("检查数据库字段失败：" + res.getStr("message"));
        }
        JSONArray missing = res.getJSONArray("missing");
        if (missing != null && !missing.isEmpty()) {
            throw new RuntimeException("物料齐套所需字段缺失：" + missing.join(","));
        }
    }

    /** 从 /querySfahuc 的 master 拆出「库存伪工单行」与「真实工单行」，口径与前端 runAutoCalculate 一致 */
    private List<Map<String, Object>> buildSourceRows(JSONArray master) {
        List<Map<String, Object>> source = new ArrayList<>();
        for (Object o : master) {
            JSONObject m = (JSONObject) o;
            String wo = str(m.get("sfahuc001"));
            if (wo.isEmpty()) continue;
            BigDecimal sched = decimal(m.get("sfahuc016"));
            // 排程数量为 0 的行不参与计算（空值视为未填、不排除）
            if (m.get("sfahuc016") != null && !str(m.get("sfahuc016")).isEmpty()
                    && sched.compareTo(BigDecimal.ZERO) == 0) continue;
            Map<String, Object> head = new LinkedHashMap<>();
            head.put("workOrderNo", wo);
            head.put("sourceOrderNo", str(m.get("sfahuc004")));
            head.put("seq", str(m.get("sfahuc005")));
            head.put("itemNo", str(m.get("sfahuc002")));
            head.put("sfahucseq", str(m.get("sfahucseq")));
            head.put("sfahucstus", str(m.get("sfahucstus")));
            head.put("scheduleQty", sched.toPlainString());
            head.put("demand", date10(m.get("sfahuc022")));
            head.put("sfaa019", date10(m.get("sfaa019")));
            head.put("sfaastus", str(m.get("sfaastus")));
            head.put("remain", decimal(m.get("余量")));
            if (MaterialKitCalculator.isStockWorkOrder(wo)) {
                head.put("stockRow", Boolean.TRUE);
            } else {
                // 全量模式：已结案/已入完库的真实工单不展开、不回写（前端同口径）
                if (!"F".equals(str(m.get("sfaastus")))) continue;
                if (decimal(m.get("余量")).compareTo(BigDecimal.ZERO) <= 0) continue;
                head.put("stockRow", Boolean.FALSE);
            }
            source.add(head);
        }
        return source;
    }

    /** 展开 sfba_t + 请购单/子工单，组装右表行（与 buildExpandedRows 同口径） */
    private List<Map<String, Object>> expandRows(BatchTask task, List<Map<String, Object>> source) {
        List<Map<String, Object>> rows = new ArrayList<>();
        List<Map<String, Object>> real = new ArrayList<>();
        for (Map<String, Object> h : source) {
            if (Boolean.TRUE.equals(h.get("stockRow"))) {
                rows.add(stockRow(h));
            } else {
                real.add(h);
            }
        }
        if (real.isEmpty()) return rows;

        Map<String, JSONObject> heads = new LinkedHashMap<>();
        List<String> wos = real.stream().map(h -> str(h.get("workOrderNo"))).toList();
        for (int from = 0; from < wos.size(); from += WO_BATCH) {
            checkCancel(task);
            Map<String, Object> req = reqOf(task);
            req.put("workOrders", new ArrayList<>(wos.subList(from, Math.min(from + WO_BATCH, wos.size()))));
            List<Object> headArr = array(indexController.queryWorkOrdersBatch(req).get("head"));
            for (Object o : headArr) {
                JSONObject head = (JSONObject) o;
                heads.put(str(head.get("sfaadocno")), head);
            }
            mark(task, 22 + (int) (16.0 * Math.min(wos.size(), from + WO_BATCH) / wos.size()), "展开工单单身 ...");
        }

        // 每个 sfba_t 单身整理成一条待关联行；采购件取请购单，其他取子工单代请购单
        List<Map<String, Object>> pending = new ArrayList<>();
        for (Map<String, Object> h : real) {
            JSONObject head = heads.get(str(h.get("workOrderNo")));
            if (head == null) continue;
            List<Object> details = array(head.get("detail"));
            for (Object d : details) {
                JSONObject det = (JSONObject) d;
                String item = str(det.get("sfba006"));
                if (item.isEmpty()) continue;
                Map<String, Object> p = new LinkedHashMap<>();
                p.put("head", h);
                p.put("itemno", item);
                p.put("purchase", "1".equals(str(det.get("imaf013"))));
                p.put("imaf013", str(det.get("imaf013")));
                p.put("sfbaseq", str(det.get("sfbaseq")));
                p.put("sfahucseq", str(h.get("sfahucseq")));
                p.put("sfakucstus", str(h.get("sfahucstus")));
                p.put("orderqty", str(det.get("sfba013")));
                p.put("sfba016", str(det.get("sfba016")));
                p.put("produceQty", str(head.get("sfaa012")));
                p.put("sfaa019", date10(head.get("sfaa019")));
                p.put("sfaa020", date10(head.get("sfaa020")));
                pending.add(p);
            }
        }

        Map<String, JSONObject> subs = lookupSubs(task, pending);
        Map<String, List<JSONObject>> reqs = lookupRequisitions(task, pending);
        for (Map<String, Object> p : pending) {
            Map<String, Object> h = (Map<String, Object>) p.get("head");
            String key = str(h.get("sourceOrderNo")) + "||" + str(h.get("seq")) + "||" + str(p.get("itemno"));
            if (Boolean.TRUE.equals(p.get("purchase"))) {
                List<JSONObject> found = reqs.getOrDefault(key, List.of());
                if (found.isEmpty()) {
                    rows.add(materialRow(p, null));
                } else {
                    for (JSONObject q : found) rows.add(materialRow(p, q));
                }
            } else {
                JSONObject sub = subs.get(key);
                JSONObject fake = new JSONObject();
                fake.put("pmdocno", sub == null || str(sub.get("sfaadocno")).isEmpty()
                        ? "无对应工单" : str(sub.get("sfaadocno")));
                fake.put("pmseq", "0");
                fake.put("reqdate", "2".equals(str(p.get("imaf013"))) && sub != null ? date10(sub.get("sfaa020")) : "");
                fake.put("reqqty", sub == null ? "" : str(sub.get("sfaa012")));
                fake.put("recvqty", sub == null ? "" : str(sub.get("sfaa050")));
                rows.add(materialRow(p, fake));
            }
        }
        // 排程数量为 0 的明细不落库、不参与计算（前端同口径）
        rows.removeIf(r -> r.get("planqty") != null && !str(r.get("planqty")).isEmpty()
                && decimal(r.get("planqty")).compareTo(BigDecimal.ZERO) == 0);
        return rows;
    }

    private Map<String, Object> stockRow(Map<String, Object> h) {
        String demand = str(h.get("demand"));
        if (demand.isEmpty()) demand = str(h.get("sfaa019"));
        String qty = str(h.get("scheduleQty"));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("orderno", str(h.get("sourceOrderNo")));
        r.put("orderseq", str(h.get("seq")));
        r.put("sfaadocno", str(h.get("workOrderNo")));
        r.put("sfaa019", demand);
        r.put("sfaa020", "");
        r.put("sfbaseq", "");
        r.put("sfahucseq", str(h.get("sfahucseq")));
        r.put("sfakucstus", str(h.get("sfahucstus")).isEmpty() ? "N" : str(h.get("sfahucstus")));
        r.put("itemno", str(h.get("itemNo")));
        r.put("orderqty", qty);
        r.put("sfba016", "0");
        r.put("unissuedQty", qty);
        r.put("pmdocno", "库存");
        r.put("pmseq", "0");
        r.put("planqty", qty);
        r.put("reqdate", demand);
        r.put("pmdbqty", "");
        r.put("recvqty", "");
        r.put("stockQty", "");
        r.put("isStockRow", Boolean.TRUE);
        return r;
    }

    private Map<String, Object> materialRow(Map<String, Object> p, JSONObject q) {
        Map<String, Object> h = (Map<String, Object>) p.get("head");
        String orderNo = str(h.get("sourceOrderNo"));
        String orderSeq = str(h.get("seq"));
        String qty = str(p.get("orderqty"));
        String issued = str(p.get("sfba016"));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("orderno", orderNo);
        r.put("orderseq", orderSeq);
        r.put("sfaadocno", str(h.get("workOrderNo")));
        r.put("sfaa019", str(p.get("sfaa019")));
        r.put("sfaa020", str(p.get("sfaa020")));
        r.put("sfbaseq", str(p.get("sfbaseq")));
        r.put("sfahucseq", str(p.get("sfahucseq")));
        r.put("sfakucstus", str(p.get("sfakucstus")).isEmpty() ? "N" : str(p.get("sfakucstus")));
        r.put("imaf013", str(p.get("imaf013")));
        r.put("produceQty", str(p.get("produceQty")));
        r.put("itemno", str(p.get("itemno")));
        r.put("orderqty", qty);
        r.put("sfba016", issued);
        r.put("unissuedQty", issued.isEmpty() ? qty : decimal(qty).subtract(decimal(issued)).toPlainString());
        r.put("pmdocno", q == null ? "" : str(q.get("pmdocno")));
        r.put("pmseq", q == null ? "" : str(q.get("pmseq")));
        // 记录「展开时就带真实请购单」：sfakuc020 只能这类为 Y，自动补的一律 N（与前端 _autoFilledReq 同口径）
        r.put("originallyLinked", Boolean.TRUE.equals(p.get("purchase")) && q != null
                && !str(q.get("pmdocno")).isEmpty() && !"库存".equals(str(q.get("pmdocno"))));
        r.put("planqty", qty);
        r.put("reqdate", q == null ? "" : str(q.get("reqdate")));
        r.put("pmdbqty", q == null ? "" : str(q.get("reqqty")));
        r.put("recvqty", q == null ? "" : str(q.get("recvqty")));
        r.put("isSubWorkOrder", !Boolean.TRUE.equals(p.get("purchase")));
        r.put("stockQty", "");
        return r;
    }

    private Map<String, JSONObject> lookupSubs(BatchTask task, List<Map<String, Object>> pending) {
        Map<String, JSONObject> subs = new LinkedHashMap<>();
        List<Map<String, Object>> keys = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> p : pending) {
            if (Boolean.TRUE.equals(p.get("purchase"))) continue;
            Map<String, Object> h = (Map<String, Object>) p.get("head");
            String order = str(h.get("sourceOrderNo")), seq = str(h.get("seq")), item = str(p.get("itemno"));
            String k = order + "||" + seq + "||" + item;
            if (!seen.add(k)) continue;
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("orderno", order); one.put("orderseq", seq); one.put("itemno", item);
            keys.add(one);
        }
        for (int from = 0; from < keys.size(); from += KEY_BATCH) {
            checkCancel(task);
            JSONObject req = new JSONObject(reqOf(task));
            req.put("keys", new JSONArray(keys.subList(from, Math.min(from + KEY_BATCH, keys.size()))));
            List<Object> data = array(indexController.querySubWorkOrderBatch(req).get("data"));
            for (Object o : data) {
                JSONObject one = (JSONObject) o;
                String k = str(one.get("orderno")) + "||" + str(one.get("orderseq")) + "||" + str(one.get("itemno"));
                subs.putIfAbsent(k, one);
            }
            mark(task, 40 + (int) (8.0 * Math.min(keys.size(), from + KEY_BATCH) / Math.max(keys.size(), 1)), "关联对应生产工单 ...");
        }
        return subs;
    }

    private Map<String, List<JSONObject>> lookupRequisitions(BatchTask task, List<Map<String, Object>> pending) {
        Map<String, List<JSONObject>> reqs = new LinkedHashMap<>();
        List<Map<String, Object>> keys = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> p : pending) {
            if (!Boolean.TRUE.equals(p.get("purchase"))) continue;
            Map<String, Object> h = (Map<String, Object>) p.get("head");
            String k = str(h.get("sourceOrderNo")) + "||" + str(h.get("seq"));
            if (!seen.add(k)) continue;
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("orderno", str(h.get("sourceOrderNo"))); one.put("orderseq", str(h.get("seq")));
            keys.add(one);
        }
        for (int from = 0; from < keys.size(); from += REQ_ORDER_BATCH) {
            checkCancel(task);
            JSONObject req = new JSONObject(reqOf(task));
            req.put("keys", new JSONArray(keys.subList(from, Math.min(from + REQ_ORDER_BATCH, keys.size()))));
            List<Object> data = array(indexController.queryRequisitionByOrderBatch(req).get("data"));
            for (Object o : data) {
                JSONObject one = (JSONObject) o;
                String k = str(one.get("orderno")) + "||" + str(one.get("orderseq")) + "||" + str(one.get("itemno"));
                reqs.computeIfAbsent(k, x -> new ArrayList<>()).add(one);
            }
            mark(task, 48 + (int) (6.0 * Math.min(keys.size(), from + REQ_ORDER_BATCH) / Math.max(keys.size(), 1)), "关联请购单 ...");
        }
        return reqs;
    }

    private void fillItemInfo(BatchTask task, List<Map<String, Object>> rows) {
        List<String> items = distinctItems(rows);
        Map<String, JSONObject> info = new LinkedHashMap<>();
        for (int from = 0; from < items.size(); from += 500) {
            Map<String, Object> req = reqOf(task);
            req.put("items", new ArrayList<>(items.subList(from, Math.min(from + 500, items.size()))));
            List<Object> list = array(indexController.batchQueryItemInfo(req).get("list"));
            for (Object o : list) {
                JSONObject one = (JSONObject) o;
                info.put(str(one.get("itemno")), one);
            }
        }
        for (Map<String, Object> r : rows) {
            JSONObject one = info.get(str(r.get("itemno")));
            if (one == null) continue;
            r.put("itemName", str(one.get("name")));
            r.put("itemSpec", str(one.get("spec")));
            if (str(r.get("imaf013")).isEmpty()) r.put("imaf013", str(one.get("imaf013")));
        }
    }

    private List<String> lotKeywords(BatchTask task) {
        JSONObject req = new JSONObject(reqOf(task));
        List<Object> arr = array(indexController.queryLotControlKeywords(req).get("keywords"));
        List<String> list = new ArrayList<>();
        for (Object o : arr) if (!str(o).isEmpty()) list.add(str(o));
        return list;
    }

    /** 库存总量：普通按品号，命中关键字按「品号+订单号」专属批次，绝不能互相串用 */
    private void fillStockQty(BatchTask task, List<Map<String, Object>> rows) {
        List<String> keywords = lotKeywords(task);
        List<Map<String, Object>> normal = new ArrayList<>();
        List<Map<String, Object>> lot = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            boolean lotItem = keywords.stream().anyMatch(k -> str(r.get("itemName")).contains(k));
            (lotItem ? lot : normal).add(r);
        }
        Map<String, BigDecimal> byItem = new HashMap<>();
        List<String> items = new ArrayList<>();
        for (Map<String, Object> r : normal) {
            String item = str(r.get("itemno"));
            if (item.isEmpty() || byItem.containsKey(item)) continue;
            byItem.put(item, BigDecimal.ZERO);
            items.add(item);
        }
        for (int from = 0; from < items.size(); from += STOCK_BATCH) {
            checkCancel(task);
            Map<String, Object> req = reqOf(task);
            req.put("items", String.join(",", items.subList(from, Math.min(from + STOCK_BATCH, items.size()))));
            List<Object> data = array(indexController.queryStockByItems(new JSONObject(req)).get("data"));
            for (Object o : data) {
                JSONObject one = (JSONObject) o;
                byItem.put(str(one.get("itemno")), decimal(one.get("stockqty")));
            }
        }
        for (Map<String, Object> r : normal) r.put("stockQty", byItem.getOrDefault(str(r.get("itemno")), BigDecimal.ZERO).toPlainString());

        Map<String, BigDecimal> byPair = new HashMap<>();
        List<Map<String, Object>> pairs = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> r : lot) {
            String item = str(r.get("itemno")), order = str(r.get("orderno"));
            if (item.isEmpty()) continue;
            if (order.isEmpty()) { r.put("stockQty", "0"); continue; }
            String k = item + "||" + order;
            if (!seen.add(k)) continue;
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("itemno", item); one.put("orderno", order);
            pairs.add(one);
            byPair.put(k, BigDecimal.ZERO);
        }
        for (int from = 0; from < pairs.size(); from += LOT_STOCK_BATCH) {
            checkCancel(task);
            Map<String, Object> req = reqOf(task);
            req.put("pairs", new ArrayList<>(pairs.subList(from, Math.min(from + LOT_STOCK_BATCH, pairs.size()))));
            List<Object> data = array(indexController.queryStockByItemOrders(req).get("data"));
            for (Object o : data) {
                JSONObject one = (JSONObject) o;
                byPair.put(str(one.get("itemno")) + "||" + str(one.get("orderno")), decimal(one.get("stockqty")));
            }
        }
        for (Map<String, Object> r : lot) {
            if (str(r.get("orderno")).isEmpty()) continue;
            r.put("stockQty", byPair.getOrDefault(str(r.get("itemno")) + "||" + str(r.get("orderno")), BigDecimal.ZERO).toPlainString());
        }
    }

    /** 强制处理采购件未关联请购单：A 库存 → B/C/D 候选请购单 → 兜底，与前端贪心口径一致 */
    private void fillUnmatchedRequisitions(BatchTask task, List<Map<String, Object>> rows) {
        List<Map<String, Object>> unmatched = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            if ("1".equals(str(r.get("imaf013"))) && str(r.get("pmdocno")).isEmpty()) unmatched.add(r);
        }
        if (unmatched.isEmpty()) return;
        List<String> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> r : unmatched) {
            String item = str(r.get("itemno"));
            if (!item.isEmpty() && seen.add(item)) items.add(item);
        }
        Map<String, List<Map<String, Object>>> cands = new LinkedHashMap<>();
        for (int from = 0; from < items.size(); from += KEY_BATCH) {
            JSONObject req = new JSONObject(reqOf(task));
            req.put("items", new JSONArray(items.subList(from, Math.min(from + KEY_BATCH, items.size()))));
            List<Object> data = array(indexController.queryRequisitionByItems(req).get("data"));
            for (Object o : data) {
                JSONObject one = (JSONObject) o;
                String item = str(one.get("pmdb004"));
                if (item.isEmpty()) item = str(one.get("itemno"));
                if (!cands.containsKey(item)) continue;
                Map<String, Object> c = new LinkedHashMap<>();
                c.put("pmdocno", str(one.get("pmdbdocno")));
                c.put("pmseq", str(one.get("pmdbseq")));
                c.put("sourceno", str(one.get("来源单号")));
                c.put("reqdate", date10(one.get("pmdb030")));
                c.put("schedulable", decimal(valueOf(one, "可排数量")));
                cands.computeIfAbsent(item, k -> new ArrayList<>()).add(c);
            }
        }
        for (String item : items) cands.putIfAbsent(item, List.of());
        Map<String, BigDecimal> remain = new HashMap<>();
        for (Map<String, Object> r : unmatched) {
            BigDecimal unissued = decimal(r.get("unissuedQty"));
            BigDecimal avail = decimal(r.get("availQty"));
            if (unissued.compareTo(BigDecimal.ZERO) <= 0) unissued = decimal(r.get("orderqty"));
            if (avail.compareTo(unissued) >= 0 && unissued.compareTo(BigDecimal.ZERO) > 0) {
                r.put("pmdocno", "库存"); r.put("pmseq", "0"); continue;   // A 档
            }
            String workStart = date10(r.get("sfaa019"));
            List<Map<String, Object>> pool = new ArrayList<>();
            for (Map<String, Object> c : cands.getOrDefault(str(r.get("itemno")), List.of())) {
                String key = str(c.get("pmdocno")) + "||" + str(c.get("pmseq"));
                BigDecimal left = remain.getOrDefault(key, decimal(c.get("schedulable")));
                if (left.compareTo(unissued) >= 0) {
                    Map<String, Object> copy = new LinkedHashMap<>(c);
                    copy.put("key", key); copy.put("remain", left);
                    pool.add(copy);
                }
            }
            pool.sort((a, b) -> decimal(b.get("remain")).compareTo(decimal(a.get("remain"))));
            Map<String, Object> chosen = null;
            for (Map<String, Object> c : pool) {
                if (str(c.get("sourceno")).isEmpty() && !str(c.get("reqdate")).isEmpty()
                        && str(c.get("reqdate")).compareTo(workStart) <= 0) { chosen = c; break; }   // B
            }
            if (chosen == null) for (Map<String, Object> c : pool) {
                if (!str(c.get("reqdate")).isEmpty() && str(c.get("reqdate")).compareTo(workStart) <= 0) { chosen = c; break; } // C
            }
            if (chosen == null && !pool.isEmpty()) chosen = pool.get(0);   // D
            if (chosen != null) {
                String key = str(chosen.get("key"));
                remain.put(key, decimal(chosen.get("remain")).subtract(unissued));
                r.put("pmdocno", chosen.get("pmdocno")); r.put("pmseq", chosen.get("pmseq"));
            } else {
                r.put("pmdocno", "无对应请购单"); r.put("pmseq", "0");   // 兜底
            }
        }
    }

    /** sfakuc020：只有原本就带真实请购单的采购件为 Y；自动补的（含库存/兜底）一律 N */
    private void markLinkedFlag(List<Map<String, Object>> rows) {
        for (Map<String, Object> r : rows) {
            if (!"1".equals(str(r.get("imaf013")))) { r.put("sfakuc020", ""); continue; }
            String pm = str(r.get("pmdocno"));
            boolean linked = !pm.isEmpty() && !"库存".equals(pm) && !"无对应请购单".equals(pm)
                    && !"无对应工单".equals(pm) && Boolean.TRUE.equals(r.get("originallyLinked"));
            r.put("sfakuc020", linked ? "Y" : "N");
        }
    }

    private List<Map<String, Object>> toSaveRows(BatchTask task, List<Map<String, Object>> rows) {
        List<Map<String, Object>> saves = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> save = new LinkedHashMap<>();
            save.put("sfakucent", task.ent);
            save.put("sfakucsite", task.site);
            save.put("sfakuc004", str(r.get("orderno")));
            save.put("sfakuc005", str(r.get("orderseq")));
            save.put("sfakuc002", str(r.get("itemno")));
            save.put("sfakuc003", str(r.get("pmdbqty")));
            save.put("sfakuc011", str(r.get("orderqty")));
            save.put("sfakuc001", str(r.get("pmdocno")));
            save.put("sfakuc0012", str(r.get("pmseq")));
            save.put("sfakuc016", str(r.get("planqty")));
            save.put("sfakuc006", str(r.get("reqdate")));
            save.put("sfakuc010", str(r.get("sfaadocno")));
            save.put("sfakuc012", str(r.get("sfaa019")));
            save.put("sfakuc013", str(r.get("sfaa020")));
            save.put("sfakuc014", str(r.get("unissuedQty")));
            save.put("sfakuc015", str(r.get("sfahucseq")));
            save.put("sfakuc009", ("0".equals(str(r.get("pmseq"))) || Boolean.TRUE.equals(r.get("isSubWorkOrder")))
                    ? str(r.get("recvqty")) : "");
            save.put("sfakuc017", text(r.get("availQty")));
            save.put("sfakuc018", text(r.get("kitQty")));
            save.put("sfakuc020", str(r.get("sfakuc020")));
            save.put("sfakuc021", text(r.get("stockQty")));
            save.put("sfakucstus", str(r.get("sfakucstus")));
            // 8 列主键去重：与前端 dedupeRowsByPk 一致，避免批量插入撞 ORA-00001
            String pk = task.ent + "||" + task.site + "||" + str(save.get("sfakuc004")) + "||" + str(save.get("sfakuc005"))
                    + "||" + str(save.get("sfakuc002")) + "||" + str(save.get("sfakuc001")) + "||" + str(save.get("sfakuc0012"))
                    + "||" + str(save.get("sfakuc010"));
            if (!seen.add(pk)) continue;
            saves.add(save);
        }
        return saves;
    }

    private int saveRows(BatchTask task, List<Map<String, Object>> saves) {
        int total = 0, inserted = 0;
        for (int from = 0; from < saves.size(); from += SAVE_BATCH) {
            checkCancel(task);
            Map<String, Object> req = reqOf(task);
            req.put("added", new ArrayList<>(saves.subList(from, Math.min(from + SAVE_BATCH, saves.size()))));
            req.put("deleted", List.of());
            req.put("skipExistCheck", "true");
            req.put("userid", task.userid);
            req.put("userName", task.userName);
            JSONObject res = (JSONObject) indexController.saveMaterialPlan(req);
            if (Boolean.FALSE.equals(res.getBool("success", true))) {
                throw new RuntimeException("保存物料计划失败：" + res.getStr("message"));
            }
            inserted += res.getInt("insertCount", 0) + res.getInt("updateCount", 0);
            total += res.getInt("insertCount", 0) + res.getInt("updateCount", 0) + res.getInt("skipCount", 0);
            mark(task, 74 + (int) (10.0 * Math.min(saves.size(), from + SAVE_BATCH) / saves.size()), "保存物料计划 ...");
        }
        task.result = "物料计划档写入 " + inserted + " 行";
        return total;
    }

    private void writeKits(BatchTask task, List<Map<String, Object>> kits) {
        for (int from = 0; from < kits.size(); from += WRITE_BATCH) {
            Map<String, Object> req = reqOf(task);
            req.put("list", new ArrayList<>(kits.subList(from, Math.min(from + WRITE_BATCH, kits.size()))));
            call(indexController.saveWorkOrderKits(req));
        }
    }

    private void writeFlags(BatchTask task, List<Map<String, Object>> kits) {
        List<String> wos = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> k : kits) {
            String wo = str(k.get("workOrderNo"));
            // 库存伪工单的齐套标志由 updateStockRowKits 按订单号+序号+品号专项回写
            if (wo.isEmpty() || MaterialKitCalculator.isStockWorkOrder(wo) || !seen.add(wo)) continue;
            wos.add(wo);
        }
        for (int from = 0; from < wos.size(); from += WRITE_BATCH) {
            Map<String, Object> req = reqOf(task);
            req.put("workOrders", new ArrayList<>(wos.subList(from, Math.min(from + WRITE_BATCH, wos.size()))));
            call(indexController.calculateKitFlags(req));
        }
    }

    private void writeStockKits(BatchTask task, List<Map<String, Object>> rows) {
        List<Map<String, Object>> kits = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            if (!Boolean.TRUE.equals(r.get("isStockRow")) && !MaterialKitCalculator.isStockWorkOrder(r.get("sfaadocno"))) continue;
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("orderNo", str(r.get("orderno")));
            one.put("orderSeq", str(r.get("orderseq")));
            one.put("itemNo", str(r.get("itemno")));
            one.put("kitQty", text(r.get("kitQty")));
            one.put("kitFlag", str(r.get("kitFlag")));
            kits.add(one);
        }
        if (!kits.isEmpty()) {
            Map<String, Object> req = reqOf(task);
            req.put("rows", kits);
            call(indexController.updateStockRowKits(req));
        }
    }

    private void writeCalcDates(BatchTask task, List<Map<String, Object>> kits) {
        List<String> wos = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> k : kits) {
            String wo = str(k.get("workOrderNo"));
            if (wo.isEmpty() || MaterialKitCalculator.isStockWorkOrder(wo) || !seen.add(wo)) continue;
            wos.add(wo);
        }
        for (int from = 0; from < wos.size(); from += WRITE_BATCH) {
            Map<String, Object> req = reqOf(task);
            req.put("workOrders", new ArrayList<>(wos.subList(from, Math.min(from + WRITE_BATCH, wos.size()))));
            call(indexController.updateSfahucCalcDate(req));
        }
    }

    // ------------------------------------------------------------------ 工具

    private Map<String, Object> reqOf(BatchTask task) {
        Map<String, Object> req = new HashMap<>();
        req.put("ent", task.ent);
        req.put("site", task.site);
        req.put("userid", task.userid);
        req.put("userName", task.userName);
        return req;
    }

    private static void call(JSONObject res) {
        if (res != null && Boolean.FALSE.equals(res.getBool("success", true))) {
            throw new RuntimeException(res.getStr("message", "后端处理失败"));
        }
    }

    private void mark(BatchTask task, int progress, String stage) {
        task.progress = progress;
        task.stage = stage;
        try {
            Map<String, Object> p = new HashMap<>();
            p.put("ent", task.ent); p.put("site", task.site); p.put("userid", task.userid);
            p.put("submitTime", task.submitTime); p.put("placeholderTime", task.placeholderFinishTime);
            p.put("progress", progress);
            logkucMapper.updateProgress(p);
        } catch (Exception ignore) {
            // 进度写库失败不阻断计算（与主计划批处理一致）
        }
    }

    private void finishDb(BatchTask task, int recordCount) {
        try {
            long sec = Math.max(0, (task.endMs - task.startMs) / 1000);
            String hhmmss = String.format("%02d%02d%02d", sec / 3600, (sec % 3600) / 60, sec % 60);
            Map<String, Object> p = new HashMap<>();
            p.put("ent", task.ent); p.put("site", task.site); p.put("userid", task.userid);
            p.put("submitTime", task.submitTime); p.put("placeholderTime", task.placeholderFinishTime);
            p.put("hhmmss", hhmmss); p.put("recordCount", recordCount);
            p.put("progress", ST_END_PROGRESS(task));
            logkucMapper.finish(p);
        } catch (Exception ignore) {
            // 完成写库失败只影响 logkuc_t 展示，不影响内存进度和已保存数据
        }
    }

    private static int ST_END_PROGRESS(BatchTask task) {
        return MaterialKitBatchStore.ST_DONE.equals(task.status) || MaterialKitBatchStore.ST_CANCELLED.equals(task.status)
                || MaterialKitBatchStore.ST_FAILED.equals(task.status) ? 100 : task.progress;
    }

    private static void checkCancel(BatchTask task) {
        if (task.cancelled) throw new CancelledException();
    }

    private static class CancelledException extends RuntimeException { }

    private static List<String> distinctItems(List<Map<String, Object>> rows) {
        List<String> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> r : rows) {
            String item = str(r.get("itemno"));
            if (!item.isEmpty() && seen.add(item)) items.add(item);
        }
        return items;
    }

    private static List<Object> array(Object v) {
        if (v instanceof List<?> list) return new ArrayList<>(list);
        return List.of();
    }

    private static Object valueOf(JSONObject o, String key) {
        Object v = o.get(key);
        if (v != null) return v;
        for (String k : o.keySet()) if (k.equalsIgnoreCase(key)) return o.get(k);
        return null;
    }

    private static String str(Object v) { return v == null ? "" : String.valueOf(v).trim(); }

    private static String text(Object v) {
        if (v == null || str(v).isEmpty()) return "";
        if (v instanceof BigDecimal bd) return bd.toPlainString();
        return str(v);
    }

    private static String date10(Object v) {
        String s = str(v);
        return s.length() >= 10 ? s.substring(0, 10) : s;
    }

    private static BigDecimal decimal(Object v) {
        if (v == null || str(v).isEmpty()) return BigDecimal.ZERO;
        if (v instanceof BigDecimal bd) return bd;
        if (v instanceof Number n) return new BigDecimal(n.toString());
        try { return new BigDecimal(str(v).replace(",", "")); } catch (NumberFormatException e) { return BigDecimal.ZERO; }
    }
}
