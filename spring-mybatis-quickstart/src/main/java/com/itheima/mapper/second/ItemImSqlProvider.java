package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.Map;

/**
 * 品号基本资料 imaf_t 查询 SQL 构造器
 */
public class ItemImSqlProvider {

    /**
     * 按 账套 + 据点 + 品号 查询补货策略 imaf013
     * 参数：ent(必填)、site(必填)、item(必填，即 imaf001)
     */
    public String queryByItem(final Map<String, Object> params) {
        return new SQL() {{
            // 2026-12-07：根节点「单位」列取品号主档 imaa006，复用本次补货策略查询，不额外增加 DB 往返。
            // imaa_t 是企业级主档（无 site），只按 ent + 品号关联，与 queryBomChildren 同口径。
            SELECT("i.imaf013 AS imaf013, a.imaa006 AS unit");
            FROM("imaf_t i");
            LEFT_OUTER_JOIN("imaa_t a ON a.imaaent = i.imafent AND a.imaa001 = i.imaf001");
            WHERE("i.imafent = #{ent}");
            WHERE("i.imafsite = #{site}");
            WHERE("i.imaf001 = #{item}");
        }}.toString();
    }

    /**
     * 按品号列表批量查询补货策略（自动计算补齐联动列用）。
     * 参数：ent、site、items（品号列表，单批 <= 500，避免绑定变量过多）
     */
    public String queryByItems(final Map<String, Object> params) {
        Object raw = params.get("items");
        java.util.List<?> items = (raw instanceof java.util.List) ? (java.util.List<?>) raw : java.util.Collections.emptyList();
        if (items.isEmpty()) {
            return "SELECT NULL AS imaf001, NULL AS imaf013, NULL AS unit FROM dual WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder();
        // 2026-12-08 性能优化 F：与单行 queryByItem 保持一致带回品号主档单位 imaa006，
        // 整单批量展开的根节点单位不再逐行查库；多返回的 unit 列对原调用方无影响。
        sb.append("SELECT i.imaf001 AS imaf001, i.imaf013 AS imaf013, a.imaa006 AS unit ");
        sb.append("FROM imaf_t i ");
        sb.append("LEFT JOIN imaa_t a ON a.imaaent = i.imafent AND a.imaa001 = i.imaf001 ");
        sb.append("WHERE i.imafent = #{ent} AND i.imafsite = #{site} AND i.imaf001 IN (");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("#{items[").append(i).append("]}");
        }
        sb.append(")");
        return sb.toString();
    }
}
