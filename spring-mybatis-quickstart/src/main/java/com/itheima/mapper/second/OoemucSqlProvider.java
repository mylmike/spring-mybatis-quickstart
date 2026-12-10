package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.Map;

/**
 * 成本中心前置日期设置：ooemuc_t 读写 SQL 构造器。
 *
 * 表字段（ERP 的 dsdata 库，无 schema 前缀）：
 *   ooemucent   企业代码/账套（NUMBER(5)）
 *   ooemucsite  营运据点
 *   ooemuc001   成本中心（对应 ooeg_t.ooeg001）
 *   ooemuc002   前置天数（NUMBER(5)）
 *   ooemuc003   补货策略（对应 imaf_t.imaf013：1 采购件 / 2 自制件 / 3 委外件）
 *   ooemuc004   预留天数（NUMBER(5)）
 *   ooemuc005   项次/排序（NUMBER(10)，数值型）
 *
 * 业务主键 = ent + site + 成本中心 + 补货策略，编辑时须带旧成本中心/旧补货策略定位。
 * 成本中心名称按 ooeg_t.ooeg001 + ooefl_t.ooefl003(zh_CN) 取，关联带 ent + site。
 */
public class OoemucSqlProvider {

    private static final String TABLE = "ooemuc_t";

    /** 列表查询：账套+据点过滤，成本中心/名称/补货策略关键字模糊匹配；按项次(ooemuc005)升序，空项次排最后 */
    public String query(final Map<String, Object> params) {
        String kw = getString(params, "keyword");
        if (!kw.isEmpty()) {
            params.put("_keywordLike", "%" + kw + "%");
        }
        return new SQL() {{
            SELECT("m.ooemucent AS \"ent\"");
            SELECT("m.ooemucsite AS \"site\"");
            SELECT("m.ooemuc001 AS \"costCenter\"");
            SELECT("m.ooemuc002 AS \"leadDays\"");
            SELECT("m.ooemuc003 AS \"strategy\"");
            SELECT("m.ooemuc004 AS \"reserveDays\"");
            SELECT("m.ooemuc005 AS \"seq\"");
            SELECT("NVL(l.ooefl003, '') AS \"costCenterName\"");
            FROM(TABLE + " m");
            LEFT_OUTER_JOIN("ooeg_t g ON g.ooegent = m.ooemucent AND g.ooeg001 = m.ooemuc001 AND g.ooeg009 = m.ooemucsite");
            LEFT_OUTER_JOIN("ooefl_t l ON l.ooeflent = g.ooegent AND l.ooefl001 = g.ooeg001 AND l.ooefl002 = 'zh_CN'");
            WHERE("m.ooemucent = #{ent}");
            WHERE("m.ooemucsite = #{site}");
            if (params.containsKey("_keywordLike")) {
                WHERE("(m.ooemuc001 LIKE #{_keywordLike} OR m.ooemuc003 LIKE #{_keywordLike} OR NVL(l.ooefl003, '') LIKE #{_keywordLike})");
            }
            if (hasText(params, "costCenter")) {
                WHERE("m.ooemuc001 = #{costCenter}");
            }
            if (hasText(params, "strategy")) {
                WHERE("m.ooemuc003 = #{strategy}");
            }
            // 项次是数值型，空值用大数兜底排最后；相同项次再按成本中心+策略保证顺序稳定
            ORDER_BY("NVL(m.ooemuc005, 9999999999), m.ooemuc001, m.ooemuc003");
        }}.toString() + " FETCH FIRST 500 ROWS ONLY";
    }

    /** 按业务主键查重（4 列主键） */
    public String existsByPk(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("COUNT(*) AS cnt");
            FROM(TABLE);
            WHERE("ooemucent = #{ent}");
            WHERE("ooemucsite = #{site}");
            WHERE("ooemuc001 = #{costCenter}");
            WHERE("ooemuc003 = #{strategy}");
        }}.toString();
    }

    /** 新增一行配置 */
    public String insert(final Map<String, Object> params) {
        return new SQL() {{
            INSERT_INTO(TABLE);
            VALUES("ooemucent", "#{ent}");
            VALUES("ooemucsite", "#{site}");
            VALUES("ooemuc001", "#{costCenter}");
            VALUES("ooemuc002", "#{leadDays}");
            VALUES("ooemuc003", "#{strategy}");
            VALUES("ooemuc004", "#{reserveDays}");
            VALUES("ooemuc005", "#{seq}");
        }}.toString();
    }

    /** 按旧业务主键定位，改成本中心/前置天数/补货策略/预留天数/项次 */
    public String update(final Map<String, Object> params) {
        return new SQL() {{
            UPDATE(TABLE);
            SET("ooemuc001 = #{newCostCenter}");
            SET("ooemuc002 = #{leadDays}");
            SET("ooemuc003 = #{newStrategy}");
            SET("ooemuc004 = #{reserveDays}");
            SET("ooemuc005 = #{seq}");
            WHERE("ooemucent = #{ent}");
            WHERE("ooemucsite = #{site}");
            WHERE("ooemuc001 = #{oldCostCenter}");
            WHERE("ooemuc003 = #{oldStrategy}");
        }}.toString();
    }

    /** 按业务主键删除一行 */
    public String deleteByPk(final Map<String, Object> params) {
        return new SQL() {{
            DELETE_FROM(TABLE);
            WHERE("ooemucent = #{ent}");
            WHERE("ooemucsite = #{site}");
            WHERE("ooemuc001 = #{costCenter}");
            WHERE("ooemuc003 = #{strategy}");
        }}.toString();
    }

    private static boolean hasText(Map<String, Object> params, String key) {
        Object val = params.get(key);
        return val != null && !val.toString().trim().isEmpty();
    }

    private static String getString(Map<String, Object> params, String key) {
        Object val = params.get(key);
        return val == null ? "" : val.toString().trim();
    }
}
