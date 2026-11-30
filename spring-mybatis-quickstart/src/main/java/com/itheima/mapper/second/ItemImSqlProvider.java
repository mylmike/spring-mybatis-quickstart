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
            SELECT("imaf013");
            FROM("imaf_t");
            WHERE("imafent = #{ent}");
            WHERE("imafsite = #{site}");
            WHERE("imaf001 = #{item}");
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
            return "SELECT NULL AS imaf001, NULL AS imaf013 FROM dual WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT imaf001, imaf013 FROM imaf_t ");
        sb.append("WHERE imafent = #{ent} AND imafsite = #{site} AND imaf001 IN (");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("#{items[").append(i).append("]}");
        }
        sb.append(")");
        return sb.toString();
    }
}
