package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.Map;

/**
 * 计划排程逻辑：ooenuc_t 读写 SQL 构造器。
 *
 * 2026-12-10 用户调整主键与字段后，已只读核对 dsdata/TOPPRD 库表与截图完全一致：
 *   ooenucent   企业代码（NUMBER(5)，主键第 1 列）
 *   ooenucsite  营运据点（VARCHAR2(10)，主键第 2 列）
 *   ooenuc001   逻辑编号（VARCHAR2(10)，主键第 3 列）
 *   ooenuc002   逻辑名（VARCHAR2(80)，主键第 4 列）
 *   ooenuc003   节点排序（NUMBER(5)，主键第 5 列，数值型按数值排序）
 *   ooenuc004   节点名称（VARCHAR2(80)）
 *   ooenuc005   生产周期（NUMBER(5)）
 *   ooenuc006   备注（VARCHAR2(80)）
 *   注：没有 ooenuc007，旧版为兼容 007 做的 _hasRemark 分支已移除。
 *
 * 业务主键 = ent + site + ooenuc001 + ooenuc002 + ooenuc003（五列，与库 OOENUC_PK 一致）。
 * 编辑时须带旧逻辑编号/旧逻辑名/旧节点排序定位原记录，再写新键与新属性。
 * 排序口径：按逻辑编号 → 逻辑名 → 节点排序（数值）升序。
 */
public class OoenucSqlProvider {

    private static final String TABLE = "ooenuc_t";

    /** 列表查询：账套+据点过滤，关键字模糊匹配逻辑编号/逻辑名/节点排序/节点名称 */
    public String query(final Map<String, Object> params) {
        String kw = getString(params, "keyword");
        if (!kw.isEmpty()) {
            params.put("_keywordLike", "%" + kw + "%");
        }
        return new SQL() {{
            SELECT("ooenucent AS \"ent\"");
            SELECT("ooenucsite AS \"site\"");
            SELECT("ooenuc001 AS \"logicNo\"");
            SELECT("ooenuc002 AS \"logicName\"");
            SELECT("ooenuc003 AS \"nodeOrder\"");
            SELECT("ooenuc004 AS \"nodeName\"");
            SELECT("ooenuc005 AS \"productionCycle\"");
            SELECT("ooenuc006 AS \"remark\"");
            FROM(TABLE);
            WHERE("ooenucent = #{ent}");
            WHERE("ooenucsite = #{site}");
            // NVL 包裹可空列，避免 NULL 被 LIKE 过滤掉导致关键字查询漏行；节点排序是数值列，TO_CHAR 后模糊匹配
            if (params.containsKey("_keywordLike")) {
                WHERE("(ooenuc001 LIKE #{_keywordLike} OR ooenuc002 LIKE #{_keywordLike} OR TO_CHAR(ooenuc003) LIKE #{_keywordLike} OR NVL(ooenuc004, '') LIKE #{_keywordLike})");
            }
            ORDER_BY("ooenuc001, ooenuc002, ooenuc003");
        }}.toString() + " FETCH FIRST 500 ROWS ONLY";
    }

    /** 按业务主键查重（ent + site + 逻辑编号 + 逻辑名 + 节点排序，共 5 列） */
    public String existsByPk(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("COUNT(*) AS cnt");
            FROM(TABLE);
            WHERE("ooenucent = #{ent}");
            WHERE("ooenucsite = #{site}");
            WHERE("ooenuc001 = #{logicNo}");
            WHERE("ooenuc002 = #{logicName}");
            WHERE("ooenuc003 = #{nodeOrder}");
        }}.toString();
    }

    /** 新增一行计划排程逻辑配置 */
    public String insert(final Map<String, Object> params) {
        return new SQL() {{
            INSERT_INTO(TABLE);
            VALUES("ooenucent", "#{ent}");
            VALUES("ooenucsite", "#{site}");
            VALUES("ooenuc001", "#{logicNo}");
            VALUES("ooenuc002", "#{logicName}");
            VALUES("ooenuc003", "#{nodeOrder}");
            VALUES("ooenuc004", "#{nodeName}");
            VALUES("ooenuc005", "#{productionCycle}");
            VALUES("ooenuc006", "#{remark}");
        }}.toString();
    }

    /** 按旧业务主键定位，改三列主键 + 节点名称/生产周期/备注 */
    public String update(final Map<String, Object> params) {
        return new SQL() {{
            UPDATE(TABLE);
            SET("ooenuc001 = #{newLogicNo}");
            SET("ooenuc002 = #{newLogicName}");
            SET("ooenuc003 = #{newNodeOrder}");
            SET("ooenuc004 = #{nodeName}");
            SET("ooenuc005 = #{productionCycle}");
            SET("ooenuc006 = #{remark}");
            WHERE("ooenucent = #{ent}");
            WHERE("ooenucsite = #{site}");
            WHERE("ooenuc001 = #{oldLogicNo}");
            WHERE("ooenuc002 = #{oldLogicName}");
            WHERE("ooenuc003 = #{oldNodeOrder}");
        }}.toString();
    }

    /** 按业务主键删除一行 */
    public String deleteByPk(final Map<String, Object> params) {
        return new SQL() {{
            DELETE_FROM(TABLE);
            WHERE("ooenucent = #{ent}");
            WHERE("ooenucsite = #{site}");
            WHERE("ooenuc001 = #{logicNo}");
            WHERE("ooenuc002 = #{logicName}");
            WHERE("ooenuc003 = #{nodeOrder}");
        }}.toString();
    }

    private static String getString(Map<String, Object> params, String key) {
        Object val = params.get(key);
        return val == null ? "" : val.toString().trim();
    }
}
