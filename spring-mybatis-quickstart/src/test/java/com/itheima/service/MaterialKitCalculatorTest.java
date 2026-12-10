package com.itheima.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 后台齐套算法单元测试（2026-12-06）。
 * 不连数据库，直接用内存行验证从前端 computeAvailability 移植的口径，
 * 重点覆盖：库存占用封顶、锁定优先、两类库存伪工单同口径、专单专用批次分组、已发完料。
 */
class MaterialKitCalculatorTest {

    private static Map<String, Object> row(String wo, String item, String order, String qty,
                                           String issued, String stock, String date, String prio, String locked) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("sfaadocno", wo);
        r.put("itemno", item);
        r.put("orderno", order);
        r.put("orderqty", qty);
        r.put("sfba016", issued);
        r.put("unissuedQty", qty);
        r.put("stockQty", stock);
        r.put("produceQty", "120");
        r.put("sfaa019", date);
        r.put("sfahucseq", prio);
        r.put("sfakucstus", locked);
        r.put("itemName", "普通物料");
        return r;
    }

    private static BigDecimal num(Object v) { return new BigDecimal(String.valueOf(v)); }

    @Test
    void normalRowsConsumeEarlierStockAndCapAtOwnUnissued() {
        Map<String, Object> a = row("WO1", "ITEM1", "ORD1", "60", "", "100", "2026-01-01", "1", "N");
        Map<String, Object> b = row("WO2", "ITEM1", "ORD1", "60", "", "100", "2026-02-01", "1", "N");
        MaterialKitCalculator.Result res = MaterialKitCalculator.calculate(List.of(a, b), List.of());

        assertEquals(0, num(a.get("availQty")).compareTo(new BigDecimal("60")));
        assertEquals(0, num(b.get("availQty")).compareTo(new BigDecimal("40")));
        assertEquals("Y", a.get("kitFlag"));
        assertEquals("N", b.get("kitFlag"));
        assertEquals(0, num(a.get("kitQty")).compareTo(new BigDecimal("120")));
        assertEquals(0, num(b.get("kitQty")).compareTo(new BigDecimal("80")));
        assertEquals(2, res.kits.size());
        assertEquals("WO1", res.kits.get(0).get("workOrderNo"));
        assertEquals(0, num(res.kits.get(0).get("kits")).compareTo(new BigDecimal("120")));
    }

    @Test
    void lockedRowTakesStockBeforeEarlierUnlockedRow() {
        Map<String, Object> early = row("WO1", "ITEM1", "ORD1", "10", "", "10", "2026-01-01", "1", "N");
        Map<String, Object> locked = row("WO2", "ITEM1", "ORD1", "10", "", "10", "2026-12-01", "9", "Y");
        MaterialKitCalculator.calculate(List.of(early, locked), List.of());

        assertEquals(0, num(locked.get("availQty")).compareTo(new BigDecimal("10")));
        assertEquals(0, num(early.get("availQty")).compareTo(BigDecimal.ZERO));
    }

    @Test
    void bothStockLikeWorkOrdersUseStockRowFormula() {
        Map<String, Object> stock = row("库存", "ITEM1", "ORD1", "30", "0", "50", "2026-01-01", "1", "N");
        Map<String, Object> available = row("可供应库存", "ITEM2", "ORD1", "10", "0", "5", "2026-01-01", "1", "N");
        MaterialKitCalculator.calculate(List.of(stock, available), List.of());

        assertEquals(0, num(stock.get("kitQty")).compareTo(new BigDecimal("30")));
        assertEquals("Y", stock.get("kitFlag"));
        assertEquals(0, num(available.get("kitQty")).compareTo(new BigDecimal("5")));
        assertEquals("N", available.get("kitFlag"), "可供应库存不足时齐套标志必须为 N");
    }

    @Test
    void lotControlledItemsGroupByItemAndOrder() {
        Map<String, Object> a = row("WO1", "外箱", "ORD1", "5", "", "8", "2026-01-01", "1", "N");
        Map<String, Object> b = row("WO2", "外箱", "ORD2", "5", "", "20", "2026-01-01", "1", "N");
        a.put("itemName", "外箱专单专用");
        b.put("itemName", "外箱专单专用");
        MaterialKitCalculator.calculate(List.of(a, b), List.of("外箱"));

        assertEquals(0, num(a.get("availQty")).compareTo(new BigDecimal("5")));
        // ORD2 独立分组，只能用自己批次库存 20，绝不能串用 ORD1 的行
        assertEquals(0, num(b.get("availQty")).compareTo(new BigDecimal("5")));
        assertEquals("Y", b.get("kitFlag"));
    }

    @Test
    void fullyIssuedRowDoesNotOccupyStock() {
        Map<String, Object> done = row("WO1", "ITEM1", "ORD1", "20", "20", "30", "2026-01-01", "1", "N");
        Map<String, Object> next = row("WO2", "ITEM1", "ORD1", "20", "", "30", "2026-02-01", "1", "N");
        MaterialKitCalculator.calculate(List.of(done, next), List.of());

        assertEquals(0, num(done.get("availQty")).compareTo(BigDecimal.ZERO));
        assertEquals(0, num(done.get("kitQty")).compareTo(new BigDecimal("20")));
        assertEquals("Y", done.get("kitFlag"));
        assertEquals(0, num(next.get("availQty")).compareTo(new BigDecimal("20")));
        assertTrue(num(next.get("availQty")).compareTo(BigDecimal.ZERO) > 0);
    }
}
