package com.itheima.mapper.second;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequisitionTrackSqlProviderTest {

    private final RequisitionTrackSqlProvider provider = new RequisitionTrackSqlProvider();

    private static final String OPEN_QTY_EXPR =
        "CASE WHEN pmdlstus = 'Y' AND pmdn045 = '1' "
      + "THEN NVL(pmdo006, 0) - NVL(pmdo015, 0) + NVL(pmdo016, 0) + NVL(pmdo017, 0) ELSE 0 END";

    private static final String OPEN_PREDICATE = "AND " + OPEN_QTY_EXPR + " > 0";

    private Map<String, Object> params(String openBranch, boolean onlyOpenQty) {
        Map<String, Object> params = new HashMap<>();
        params.put("ent", "60");
        params.put("site", "NBYL");
        params.put("lang", "zh_CN");
        params.put("planMode", "nl");
        params.put("rowLimit", 500);
        params.put("onlyOpenQty", onlyOpenQty);
        if (openBranch != null) params.put("openBranch", openBranch);
        return params;
    }

    private String selectColumns(String sql) {
        return sql.substring(sql.indexOf("pmdb050 AS 来源单号"), sql.indexOf("FROM pmdb_t"));
    }

    @Test
    void defaultBranchFiltersByPurchaseOpenQtyOnly() {
        String sql = provider.queryRequisitionTrackingMain(params(null, true));

        assertTrue(sql.contains(OPEN_PREDICATE));
        // 「已请未转量>0」不再作为独立 OR 分支，分批采购数<=已收货数量的行不会被带出来
        assertFalse(sql.contains("AND ((pmdb006 - NVL(pmdb049, 0)) > 0"));
        assertFalse(sql.contains("OR CASE WHEN pmdlstus = 'Y'"));
        assertTrue(sql.contains("ROWNUM <= 500"));
        assertTrue(sql.contains("NO_UNNEST"));
    }

    @Test
    void requisitionSplitBranchStillRequiresPurchaseOpenQty() {
        String sql = provider.queryRequisitionTrackingMain(params("req", true));

        assertTrue(sql.contains("AND (pmdb006 - NVL(pmdb049, 0)) > 0"));
        assertTrue(sql.contains(OPEN_PREDICATE));
        assertFalse(sql.contains("NVL(pmdb006 - NVL(pmdb049, 0), 0) <= 0"));
        assertFalse(sql.contains("OR CASE WHEN pmdlstus = 'Y'"));
        assertTrue(sql.contains("NO_UNNEST"));
    }

    @Test
    void purchaseSplitBranchUsesComplementAndPurchaseOpenQty() {
        String sql = provider.queryRequisitionTrackingMain(params("po", true));

        assertTrue(sql.contains("AND NVL(pmdb006 - NVL(pmdb049, 0), 0) <= 0"));
        assertTrue(sql.contains(OPEN_PREDICATE));
        assertFalse(sql.contains("OR CASE WHEN pmdlstus = 'Y'"));
        assertTrue(sql.contains("NO_UNNEST"));
    }

    @Test
    void displayedOpenQtyColumnAndFilterShareSameExpression() {
        String sql = provider.queryRequisitionTrackingMain(params(null, true));

        assertTrue(sql.contains(OPEN_QTY_EXPR + " AS 采购未交量"));
        assertTrue(sql.contains(OPEN_QTY_EXPR + " > 0"));
    }

    @Test
    void bothBranchesExposeRequisitionRemarkRightAfterAuditDate() {
        String main = provider.queryRequisitionTrackingMain(params(null, true));
        String sub = provider.queryRequisitionTrackingSub(params(null, true));

        assertTrue(main.contains("TO_CHAR(pmdacnfdt, 'YYYY-MM-DD') AS 审核日期,\n"
                + "       pmda022 AS 请购单备注,"));
        assertTrue(sub.contains("TO_CHAR(sfaa019, 'YYYY-MM-DD') AS 审核日期,\n"
                + "       NULL AS 请购单备注,"));
    }

    @Test
    void bothBranchesExposeDemandChangeColumns() {
        String main = provider.queryRequisitionTrackingMain(params(null, true));
        String sub = provider.queryRequisitionTrackingSub(params(null, true));

        assertTrue(main.contains("FROM logiuc_t WHERE logiucud004 = 'pmdb030'"));
        assertTrue(main.contains("NVL(chg.chg_cnt, 0) AS 需求变更次数"));
        assertTrue(main.contains("TRIM(chg.logiucud007) = TO_CHAR(pmdbseq)"));
        assertTrue(sub.contains("0 AS 需求变更次数"));
        assertTrue(sub.contains("NULL AS 最后变更需求时间"));
    }

    @Test
    void splitBranchesKeepExactlyTheSameSelectColumns() {
        String req = provider.queryRequisitionTrackingMain(params("req", true));
        String po = provider.queryRequisitionTrackingMain(params("po", true));
        String legacy = provider.queryRequisitionTrackingMain(params(null, true));

        assertEquals(selectColumns(legacy), selectColumns(req));
        assertEquals(selectColumns(legacy), selectColumns(po));
    }

    @Test
    void disablingOnlyOpenQtyDoesNotAddOpenPredicates() {
        String sql = provider.queryRequisitionTrackingMain(params(null, false));

        assertFalse(sql.contains("AND ((pmdb006 - NVL(pmdb049, 0)) > 0"));
        assertFalse(sql.contains("AND (pmdb006 - NVL(pmdb049, 0)) > 0"));
        assertFalse(sql.contains("NVL(pmdb006 - NVL(pmdb049, 0), 0) <= 0"));
        assertFalse(sql.contains(OPEN_PREDICATE));
    }

    @Test
    void outsourceBranchUsesSameOpenQtyRule() {
        String sql = provider.queryRequisitionTrackingSub(params(null, true));

        assertTrue(sql.contains(OPEN_PREDICATE));
        assertFalse(sql.contains("OR NVL(sfaastus, 'N') NOT IN ('C', 'M')"));
    }

    @Test
    void outsourceBranchWithoutOnlyOpenQtyHasNoOpenPredicate() {
        String sql = provider.queryRequisitionTrackingSub(params(null, false));

        assertFalse(sql.contains(OPEN_PREDICATE));
        assertFalse(sql.contains("OR NVL(sfaastus, 'N') NOT IN ('C', 'M')"));
    }
}
