package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.List;
import java.util.Map;

/**
 * 需求评审计算 sfaluc_t 的动态 SQL。
 * 全部为 ERP 表（无 schema 前缀）；关联/过滤一律带 账套 ent + 营运据点 site；
 * 品号等 CHAR 列用 TRIM 比较，避免定长补空格导致匹配失败。
 */
public class SfalucSqlProvider {

    /**
     * 计算参数：固定/变动生产前置时间、变动批量（imae_t），
     * 采购单位批量/最小采购量、交货/到厂前置时间（imaf_t）。
     * 用 DUAL 左连接，保证品号主档缺一行时仍返回一行（缺失值按 0 处理）。
     */
    public String queryItemPlanAttrs(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("ie.imae071 AS fixedLead");
            SELECT("ie.imae072 AS variableLead");
            SELECT("ie.imae073 AS variableLot");
            SELECT("f.imaf145 AS purchaseLot");
            SELECT("f.imaf146 AS minPurchaseQty");
            SELECT("f.imaf171 AS deliveryLead");
            SELECT("f.imaf172 AS arrivalLead");
            SELECT("f.imaf013 AS imaf013");
            FROM("DUAL");
            LEFT_OUTER_JOIN("imaf_t f ON f.imafent = TO_NUMBER(#{ent}) AND f.imafsite = #{site} "
                    + "AND TRIM(f.imaf001) = TRIM(#{item})");
            LEFT_OUTER_JOIN("imae_t ie ON ie.imaeent = TO_NUMBER(#{ent}) AND ie.imaesite = #{site} "
                    + "AND TRIM(ie.imae001) = TRIM(#{item})");
        }}.toString();
    }

    /**
     * 2026-12-07 性能优化：按品号列表一次查出计算所需属性，替代 calculateSfalucNode 里逐品号 queryItemPlanAttrs（BOM 节点级 N+1）。
     * 生成 `SELECT #{items[0]} AS item FROM DUAL UNION ALL ...` 驱动表再左连字典，避免依赖临时表/PLSQL；
     * ent/site 仍作为关联条件，品号继续 TRIM（ERP CHAR 列定长补空格口径不变）。
     */
    public String queryItemPlanAttrsBatch(final Map<String, Object> params) {
        @SuppressWarnings("unchecked")
        List<String> items = (List<String>) params.get("items");
        if (items == null || items.isEmpty()) {
            return "SELECT NULL AS item, NULL AS fixedLead, NULL AS variableLead, NULL AS variableLot, "
                    + "NULL AS purchaseLot, NULL AS minPurchaseQty, NULL AS deliveryLead, NULL AS arrivalLead, NULL AS imaf013 "
                    + "FROM DUAL WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder("SELECT x.item, f.imaf145 AS purchaseLot, f.imaf146 AS minPurchaseQty, "
                + "f.imaf171 AS deliveryLead, f.imaf172 AS arrivalLead, f.imaf013 AS imaf013, "
                + "ie.imae071 AS fixedLead, ie.imae072 AS variableLead, ie.imae073 AS variableLot FROM (");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(" UNION ALL ");
            sb.append("SELECT #{items[").append(i).append("]} AS item FROM DUAL");
        }
        sb.append(") x LEFT OUTER JOIN imaf_t f ON f.imafent = TO_NUMBER(#{ent}) AND f.imafsite = #{site} "
                + "AND TRIM(f.imaf001) = TRIM(x.item) "
                + "LEFT OUTER JOIN imae_t ie ON ie.imaeent = TO_NUMBER(#{ent}) AND ie.imaesite = #{site} "
                + "AND TRIM(ie.imae001) = TRIM(x.item)");
        return sb.toString();
    }

    /**
     * 最近一个计划编号：psoz002 为按时间生成的编号（14 位时间戳），直接 MAX 可走 PSOZ_PK 前缀。
     * 一次请求只查一次，结果传给 queryStockByPlan，避免逐品号重复扫描计划档。
     */
    public String queryLatestPlanNo(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("MAX(p.psoz002) AS planNo");
            FROM("psoz_t p");
            WHERE("p.psozent = TO_NUMBER(#{ent})");
            WHERE("p.psozsite = #{site}");
            WHERE("p.psoz001 = #{planType}");
        }}.toString();
    }

    /** 预计结存：只取指定 AMRP 版本(psoz001，默认 PMC) + 最近计划 psoz002=#{planNo}，按料号 psoz038 汇总 psoz036 */
    public String queryStockByPlan(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("p.psoz038 AS item");
            SELECT("SUM(p.psoz036) AS stockQty");
            FROM("psoz_t p");
            WHERE("p.psozent = TO_NUMBER(#{ent})");
            WHERE("p.psozsite = #{site}");
            WHERE("p.psoz001 = #{planType}");
            WHERE("p.psoz002 = #{planNo}");
            GROUP_BY("p.psoz038");
        }}.toString();
    }

    /** 按 账套+据点+订单号+订单序号 查询已保存的计算结果 */
    public String queryByOrder(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("sfalucseq, sfaluc004, sfaluc005, sfaluc001, sfaluc002, sfaluc016");
            SELECT("TO_CHAR(sfaluc006, 'YYYY-MM-DD') AS sfaluc006");
            SELECT("TO_CHAR(sfaluc012, 'YYYY-MM-DD') AS sfaluc012");
            SELECT("TO_CHAR(sfaluc013, 'YYYY-MM-DD') AS sfaluc013");
            FROM("sfaluc_t");
            WHERE("sfalucent = TO_NUMBER(#{ent})");
            WHERE("sfalucsite = #{site}");
            WHERE("sfaluc004 = #{docNo}");
            Object seq = params.get("seq");
            if (seq == null || String.valueOf(seq).trim().isEmpty()) {
                WHERE("sfaluc005 IS NULL");
            } else {
                WHERE("sfaluc005 = TO_NUMBER(#{seq})");
            }
            ORDER_BY("sfalucseq");
        }}.toString();
    }

    /** 当前账套+据点下已计算过的不同 订单号+序号（给左表行加浅蓝底） */
    public String queryCalculatedOrders(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("DISTINCT sfaluc004 AS docNo, sfaluc005 AS seq");
            FROM("sfaluc_t");
            WHERE("sfalucent = TO_NUMBER(#{ent})");
            WHERE("sfalucsite = #{site}");
            ORDER_BY("sfaluc004, sfaluc005");
        }}.toString();
    }

    /** 重算前按 账套+据点+订单号+订单序号 清理旧结果 */
    public String deleteByOrder(final Map<String, Object> params) {
        return new SQL() {{
            DELETE_FROM("sfaluc_t");
            WHERE("sfalucent = TO_NUMBER(#{ent})");
            WHERE("sfalucsite = #{site}");
            WHERE("sfaluc004 = #{docNo}");
            Object seq = params.get("seq");
            if (seq == null || String.valueOf(seq).trim().isEmpty()) {
                WHERE("sfaluc005 IS NULL");
            } else {
                WHERE("sfaluc005 = TO_NUMBER(#{seq})");
            }
        }}.toString();
    }

    /** 批量插入：一次 SQL 多值 SELECT FROM DUAL UNION ALL，减少往返与事务时长 */
    @SuppressWarnings("unchecked")
    public String batchInsert(final Map<String, Object> params) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) params.get("rows");
        if (rows == null || rows.isEmpty()) {
            return "SELECT 1 FROM DUAL WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder(2048);
        sb.append("<script>INSERT INTO sfaluc_t "
                + "(sfalucent, sfalucsite, sfalucdocno, sfalucseq, sfaluc001, sfaluc002, "
                + "sfaluc004, sfaluc005, sfaluc006, sfaluc012, sfaluc013, sfaluc016, "
                + "sfaluccrtdt, sfaluccrtid) (");
        sb.append("<foreach collection='rows' item='r' separator=' UNION ALL '>");
        sb.append("SELECT TO_NUMBER(#{r.sfalucent}), #{r.sfalucsite}, #{r.sfalucdocno}, "
                + "TO_NUMBER(NULLIF(#{r.sfalucseq},'')), #{r.sfaluc001}, #{r.sfaluc002}, "
                + "#{r.sfaluc004}, TO_NUMBER(NULLIF(#{r.sfaluc005},'')), "
                + "TO_TIMESTAMP(NULLIF(#{r.sfaluc006},''), 'YYYY-MM-DD'), "
                + "TO_TIMESTAMP(NULLIF(#{r.sfaluc012},''), 'YYYY-MM-DD'), "
                + "TO_TIMESTAMP(NULLIF(#{r.sfaluc013},''), 'YYYY-MM-DD'), "
                + "TO_NUMBER(NULLIF(#{r.sfaluc016},'')), SYSDATE, 'API' FROM DUAL");
        sb.append("</foreach>)");
        // 无分隔符的空集合由上方提前返回处理
        sb.append("</script>");
        return sb.toString();
    }
}
