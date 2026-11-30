package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.Map;

/**
 * 计划员成本中心维护：oolfuc_t（员工-成本中心对照档）读写 SQL 构造器。
 *
 * 库表字段（已只读核对 owner=DS， ent=NUMBER(5)，其余 VARCHAR2）：
 *   oolfucent   企业代码/账套
 *   oolfucsite  营运据点
 *   oolfuc001   员工账号（对应 ooag_t.ooag001）
 *   oolfuc002   成本中心编码（对应 ooefl_t.ooefl001）
 *
 * 业务主键 = 以上 4 列，全部 NOT NULL；没有额外的可变列，
 * 因此「编辑」实际是改主键（账号或成本中心），需带旧键定位。
 *
 * 名称口径：
 *   - 员工中文名取 ooag_t.ooag011；ooag_t 是企业级主档（只有账套、无据点），只按 ent 关联；
 *   - 成本中心下拉：编码取组织档 ooeg_t.ooeg001，名称取 ooefl_t.ooefl003（默认 ooefl002='zh_CN'），
 *     按 ent + 组织编号关联，并限定据点 ooeg009 与有效状态 ooegstus='Y'；
 *   - oolfuc_t 列表里的成本中心名称同样按 ooefl001 + zh_CN 关联取 ooefl003。
 */
public class OolfucManageSqlProvider {

    private static final String TABLE = "oolfuc_t";

    /**
     * 列表查询：按账套+据点过滤，账号/姓名关键字与成本中心可选。
     * 只显示有效行：员工必须 ooagstus='Y'，成本中心必须 ooegstus='Y'（无效主档的对照行不展示）。
     */
    public String query(final Map<String, Object> params) {
        Object kwObj = params.get("keyword");
        String kw = kwObj == null ? "" : kwObj.toString().trim();
        if (!kw.isEmpty()) {
            params.put("_keywordLike", "%" + kw + "%");
        }
        return new SQL() {{
            SELECT("f.oolfucent");
            SELECT("f.oolfucsite");
            SELECT("f.oolfuc001");
            SELECT("f.oolfuc002");
            SELECT("NVL(a.ooag011, '') AS staffName");
            SELECT("NVL(c.ooefl003, '') AS costCenterName");
            FROM(TABLE + " f");
            // 状态条件直接放在 ON 上：等同内连接，只留有效员工/有效成本中心；
            // ooeg_t 带据点(ooeg009)，与主表 oolfucsite 对齐，避免同编码多据点造成重复行。
            INNER_JOIN("ooag_t a ON a.ooagent = f.oolfucent AND a.ooag001 = f.oolfuc001 AND a.ooagstus = 'Y'");
            INNER_JOIN("ooeg_t g ON g.ooegent = f.oolfucent AND g.ooeg001 = f.oolfuc002 AND g.ooeg009 = f.oolfucsite AND g.ooegstus = 'Y'");
            // 名称档 ooefl_t 是企业级主档（无 site），仅按 ent + 编码 + zh_CN 关联
            LEFT_OUTER_JOIN("ooefl_t c ON c.ooeflent = f.oolfucent AND c.ooefl001 = f.oolfuc002 AND c.ooefl002 = 'zh_CN'");
            WHERE("f.oolfucent = #{ent}");
            WHERE("f.oolfucsite = #{site}");
            if (params.containsKey("_keywordLike")) {
                WHERE("(f.oolfuc001 LIKE #{_keywordLike} OR a.ooag011 LIKE #{_keywordLike})");
            }
            // 2026-11-28 新增：按员工账号精确过滤（区别于 keyword 的模糊匹配，主计划页限定下拉用）
            if (hasText(params, "account")) {
                WHERE("f.oolfuc001 = #{account}");
            }
            if (hasText(params, "costCenter")) {
                WHERE("f.oolfuc002 = #{costCenter}");
            }
            ORDER_BY("f.oolfuc001, f.oolfuc002");
        }}.toString() + " FETCH FIRST 500 ROWS ONLY";
    }

    /**
     * 成本中心下拉：编码取 ooeg_t.ooeg001，名称取 ooefl_t.ooefl003。
     * 语言默认 zh_CN；按 ent + 组织编号关联，限定据点 ooeg009 与有效状态。
     * 别名用双引号固定为小写 code/name，避免 Oracle 返回大写列名导致前端取值为空。
     */
    public String queryCostCenters(final Map<String, Object> params) {
        return new SQL() {{
            SELECT_DISTINCT("b.ooeg001 AS \"code\"");
            SELECT("a.ooefl003 AS \"name\"");
            FROM("ooeg_t b");
            INNER_JOIN("ooefl_t a ON a.ooeflent = b.ooegent AND a.ooefl001 = b.ooeg001 AND a.ooefl002 = 'zh_CN'");
            WHERE("b.ooegent = #{ent}");
            WHERE("b.ooeg009 = #{site}");
            WHERE("b.ooegstus = 'Y'");
            ORDER_BY("b.ooeg001");
        }}.toString();
    }

    /** 判断业务键是否已存在，供新增/编辑前查重（主键 4 列） */
    public String existsByPk(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("COUNT(*) AS cnt");
            FROM(TABLE);
            WHERE("oolfucent = #{ent}");
            WHERE("oolfucsite = #{site}");
            WHERE("oolfuc001 = #{account}");
            WHERE("oolfuc002 = #{costCenter}");
        }}.toString();
    }

    /** 新增一条员工-成本中心对照 */
    public String insert(final Map<String, Object> params) {
        return new SQL() {{
            INSERT_INTO(TABLE);
            VALUES("oolfucent", "#{ent}");
            VALUES("oolfucsite", "#{site}");
            VALUES("oolfuc001", "#{account}");
            VALUES("oolfuc002", "#{costCenter}");
        }}.toString();
    }

    /** 按旧业务键改员工账号/成本中心（两张主档的编号都是可改的） */
    public String update(final Map<String, Object> params) {
        return new SQL() {{
            UPDATE(TABLE);
            SET("oolfuc001 = #{newAccount}");
            SET("oolfuc002 = #{newCostCenter}");
            WHERE("oolfucent = #{ent}");
            WHERE("oolfucsite = #{site}");
            WHERE("oolfuc001 = #{oldAccount}");
            WHERE("oolfuc002 = #{oldCostCenter}");
        }}.toString();
    }

    /** 按业务主键删除一条 */
    public String deleteByPk(final Map<String, Object> params) {
        return new SQL() {{
            DELETE_FROM(TABLE);
            WHERE("oolfucent = #{ent}");
            WHERE("oolfucsite = #{site}");
            WHERE("oolfuc001 = #{account}");
            WHERE("oolfuc002 = #{costCenter}");
        }}.toString();
    }

    private static boolean hasText(Map<String, Object> params, String key) {
        Object val = params.get(key);
        return val != null && !val.toString().trim().isEmpty();
    }
}
