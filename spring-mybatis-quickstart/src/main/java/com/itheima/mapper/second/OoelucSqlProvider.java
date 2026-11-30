package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.Map;

/**
 * ooeluc_t 产线与成本中心对应表动态 SQL 构造器
 * ooeluc003 产线名, ooeluc004 成本中心编码
 */
public class OoelucSqlProvider {

    private static final String TABLE = "ooeluc_t";

    /**
     * 按条件查询产线名和成本中心
     * 固定：ooelucent(账套)、ooelucsite(据点)，默认由前端传入（Controller 兜底 60/NBYL）
     * 可选：ooeluc003(产线名，模糊匹配)、ooeluc004(成本中心编码，精确匹配)
     */
    public String query(final Map<String, Object> params) {
        // 产线名模糊匹配
        if (params.containsKey("ooeluc003") && params.get("ooeluc003") != null) {
            String v = params.get("ooeluc003").toString().trim();
            if (!v.isEmpty()) {
                params.put("_ooeluc003Like", "%" + v + "%");
            }
        }

        return new SQL() {{
            SELECT("ooelucent, ooelucsite, ooeluc003, ooeluc004");
            FROM(TABLE);
            if (params.containsKey("ooelucent")
                    && params.get("ooelucent") != null
                    && !params.get("ooelucent").toString().trim().isEmpty()) {
                WHERE("ooelucent = #{ooelucent}");
            }
            if (params.containsKey("ooelucsite")
                    && params.get("ooelucsite") != null
                    && !params.get("ooelucsite").toString().trim().isEmpty()) {
                WHERE("ooelucsite = #{ooelucsite}");
            }
            if (params.containsKey("_ooeluc003Like")) {
                WHERE("ooeluc003 LIKE #{_ooeluc003Like}");
            }
            if (params.containsKey("ooeluc004")
                    && params.get("ooeluc004") != null
                    && !params.get("ooeluc004").toString().trim().isEmpty()) {
                WHERE("ooeluc004 = #{ooeluc004}");
            }
            ORDER_BY("ooeluc001, ooeluc004, ooeluc003");
        }}.toString();
    }

    /**
     * 2026-11-26 主计划「线体」下拉：按成本中心编号取线体列表。
     * 实测口径：ooeluc001=部门/工作站(A14)，ooeluc004=成本中心编码(A15~A19)，
     * 工单成本中心 sfaa068 实际值(A15)匹配 ooeluc004；但用户口径 ooeluc001 为成本中心编号，
     * 故两者都匹配以兼容。只取 ooeluc003(产线名称)作为线体下拉值。
     */
    public String queryLinesByCostCenter(final Map<String, Object> params) {
        return new SQL() {{
            SELECT_DISTINCT("TRIM(ooeluc003) AS lineName");
            SELECT("TRIM(ooeluc001) AS costCenterDept");
            SELECT("TRIM(ooeluc004) AS costCenterNo");
            FROM(TABLE);
            WHERE("ooelucent = #{ent}");
            WHERE("ooelucsite = #{site}");
            // 实测：CHAR 列 ooeluc001 与 VARCHAR2 列 ooeluc004 直接 = 比较可命中；
            // 加 TRIM 反而在 OR 组合下返回 0 行（Oracle 隐式转换差异），故不加 TRIM。
            WHERE("(ooeluc001 = #{costCenter} OR ooeluc004 = #{costCenter})");
            // 实测：Oracle 空串等价 NULL，TRIM(col) <> '' 恒 false；只判 IS NOT NULL 即可
            WHERE("ooeluc003 IS NOT NULL");
            // DISTINCT 下 ORDER BY 必须用 SELECT 列表里的别名，否则 ORA-01791
            ORDER_BY("costCenterDept, lineName");
        }}.toString();
    }
}
