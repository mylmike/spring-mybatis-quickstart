package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * sfba_t LEFT JOIN sfaa_t 工单查询 动态 SQL 构造器
 * 空值约定：条件参数为 null / 空串 / 纯空白 时，视为该项条件未设置，不拼接 where 条件
 */
public class SfbaSqlProvider {

    /** 前端未传 row_max 或传入非法值时，使用的默认返回行数 */
    private static final int DEFAULT_ROW_MAX = 200;

    /** 允许作为查询条件的字段（顺序即 where 拼接顺序） */
    private static final List<String> CONDITION_FIELDS = Arrays.asList(
            // 单头 sfaa_t
            "sfbaent", "sfaasite", "sfaadocno", "sfaastus",
            "sfaa010", "sfaa012", "sfaa068", "sfaadocdt",
            "sfaa019", "sfaa020", "sfaa022", "sfaa023", "sfaa050", "sfaa047",
            // 单身 sfba_t
            "sfbaseq", "sfba006", "sfba023", "sfba024",
            "sfba013", "sfba017", "sfba025", "sfba009", "sfba028"
    );

    /**
     * 工单查询（单头+单身）
     * 所有条件均可选，null / 空串 / 纯空白 不拼接 where
     * row_max：未传 / <=0 / 非法 时取默认值 200
     * 固定排序：order by sfaadocdt desc（内层先排好序，外层 rownum 截断才有确定语义）
     */
    public String queryWorkOrder(final Map<String, Object> params) {
        final int rowMax = parseRowMax(params.get("row_max"));

        SQL inner = new SQL() {{
            // 注意：MyBatis SQL 会自动在多个 SELECT() 片段之间补逗号，片段末尾不能再写逗号
            SELECT("sfbaent, sfaasite, sfaadocno, sfaastus, sfaa010, sfaa012, sfaa068");
            SELECT("sfaadocdt, sfaa019, sfaa020, sfaa022, sfaa023, sfaa050, sfaa047");
            SELECT("sfbaseq, sfba006, sfba023, sfba024, sfba013, sfba016, sfba017, sfba025, sfba009, sfba028");
            // 补货策略 imaf013（1采购件/2自制件/3委外件）：按 账套+据点+单身料号 关联 imaf_t，
            // 供「自动计算物料齐套性」只纳入采购件；与 BomSqlProvider 的关联口径一致
            SELECT("f.imaf013 AS imaf013");
            FROM("sfba_t");
            LEFT_OUTER_JOIN("sfaa_t on sfbaent = sfaaent and sfbasite = sfaasite and sfbadocno = sfaadocno");
            LEFT_OUTER_JOIN("imaf_t f on f.imafent = sfbaent and f.imafsite = sfbasite and f.imaf001 = sfba006");
            for (String field : CONDITION_FIELDS) {
                if (hasText(params.get(field))) {
                    WHERE(field + " = #{" + field + "}");
                }
            }
            ORDER_BY("sfaadocdt desc");
        }};

        return "select * from (" + inner.toString() + ") where rownum <= " + rowMax;
    }

    /**
     * 批量查询工单未领量相关字段。
     * 用途：自动计算齐套性「增量模式」下，不变工单不重新展开 BOM（行结构从 sfakuc_t 复用），
     * 但 sfba016（已发料量）不落库、且车间实时变动，必须对所有工单全量刷新最新未领量，
     * 否则 woUnissued 会回退到 sfakuc014 的旧快照，导致成套计算/齐套标志算错。
     * 按 sfaadocno IN 查询；Oracle IN 上限 1000，超过时拆成多组用 OR 连接。
     * 返回列：sfaadocno / sfba006(品号) / sfbaseq / sfba013(总应发) / sfba016(已发料) / sfaa012(主件生产数量) / imaf013
     */
    @SuppressWarnings("unchecked")
    public String queryWorkOrderUnissuedBatch(final Map<String, Object> params) {
        final List<Object> workOrders = (List<Object>) params.get("workOrders");
        StringBuilder sql = new StringBuilder();
        sql.append("SELECT s.sfbadocno AS sfaadocno, s.sfba006 AS sfba006, s.sfbaseq AS sfbaseq, ");
        sql.append("s.sfba013 AS sfba013, s.sfba016 AS sfba016, a.sfaa012 AS sfaa012, a.sfaa050 AS sfaa050, f.imaf013 AS imaf013 ");
        sql.append("FROM sfba_t s ");
        sql.append("LEFT JOIN sfaa_t a ON a.sfaaent = s.sfbaent AND a.sfaasite = s.sfbasite AND a.sfaadocno = s.sfbadocno ");
        sql.append("LEFT JOIN imaf_t f ON f.imafent = s.sfbaent AND f.imafsite = s.sfbasite AND f.imaf001 = s.sfba006 ");
        sql.append("WHERE s.sfbaent = #{ent} AND TRIM(s.sfbasite) = TRIM(#{site}) ");
        if (workOrders == null || workOrders.isEmpty()) {
            sql.append("AND 1 = 0");
        } else {
            final int BATCH = 900;
            sql.append("AND (");
            for (int i = 0; i < workOrders.size(); i += BATCH) {
                int to = Math.min(i + BATCH, workOrders.size());
                if (i > 0) {
                    sql.append(" OR ");
                }
                sql.append("s.sfbadocno IN (");
                for (int j = i; j < to; j++) {
                    if (j > i) {
                        sql.append(",");
                    }
                    sql.append("#{workOrders[").append(j).append("]}");
                }
                sql.append(")");
            }
            sql.append(")");
        }
        return sql.toString();
    }

    /**
     * 批量工单查询（单头+单身），一次按 sfaadocno IN 查多张工单。
     * 用途：自动计算齐套性「展开工单单身」阶段，把原来逐工单 N 次 HTTP 往返压成少量批量请求。
     * 参数：ent / site / workOrders(List)。Oracle IN 上限 1000，超过按 900 拆 OR。
     * 返回列与 queryWorkOrder 一致，前端可复用同一套 head/detail 分组。
     */
    @SuppressWarnings("unchecked")
    public String queryWorkOrdersBatch(final Map<String, Object> params) {
        final List<Object> workOrders = (List<Object>) params.get("workOrders");
        StringBuilder sql = new StringBuilder();
        sql.append("SELECT s.sfbaent AS sfbaent, s.sfbasite AS sfaasite, s.sfbadocno AS sfaadocno, ");
        sql.append("a.sfaastus AS sfaastus, a.sfaa010 AS sfaa010, a.sfaa012 AS sfaa012, a.sfaa068 AS sfaa068, ");
        sql.append("a.sfaadocdt AS sfaadocdt, a.sfaa019 AS sfaa019, a.sfaa020 AS sfaa020, a.sfaa022 AS sfaa022, ");
        sql.append("a.sfaa023 AS sfaa023, a.sfaa050 AS sfaa050, a.sfaa047 AS sfaa047, ");
        sql.append("s.sfbaseq AS sfbaseq, s.sfba006 AS sfba006, s.sfba023 AS sfba023, s.sfba024 AS sfba024, ");
        sql.append("s.sfba013 AS sfba013, s.sfba016 AS sfba016, s.sfba017 AS sfba017, s.sfba025 AS sfba025, ");
        sql.append("s.sfba009 AS sfba009, s.sfba028 AS sfba028, f.imaf013 AS imaf013 ");
        sql.append("FROM sfba_t s ");
        sql.append("LEFT JOIN sfaa_t a ON a.sfaaent = s.sfbaent AND a.sfaasite = s.sfbasite AND a.sfaadocno = s.sfbadocno ");
        sql.append("LEFT JOIN imaf_t f ON f.imafent = s.sfbaent AND f.imafsite = s.sfbasite AND f.imaf001 = s.sfba006 ");
        sql.append("WHERE s.sfbaent = #{ent} AND TRIM(s.sfbasite) = TRIM(#{site}) ");
        if (workOrders == null || workOrders.isEmpty()) {
            sql.append("AND 1 = 0");
        } else {
            final int BATCH = 900;
            sql.append("AND (");
            for (int i = 0; i < workOrders.size(); i += BATCH) {
                int to = Math.min(i + BATCH, workOrders.size());
                if (i > 0) {
                    sql.append(" OR ");
                }
                sql.append("s.sfbadocno IN (");
                for (int j = i; j < to; j++) {
                    if (j > i) {
                        sql.append(",");
                    }
                    sql.append("#{workOrders[").append(j).append("]}");
                }
                sql.append(")");
            }
            sql.append(")");
        }
        sql.append(" ORDER BY a.sfaadocdt DESC, s.sfbadocno, s.sfbaseq");
        return sql.toString();
    }

    /** 判断参数是否为有效非空文本（null / 空串 / 纯空白 均返回 false） */
    private boolean hasText(Object val) {
        return val != null && !String.valueOf(val).trim().isEmpty();
    }

    /** 解析行数限制：未传 / 非法 / <=0 取 DEFAULT_ROW_MAX */
    private int parseRowMax(Object val) {
        if (val == null) {
            return DEFAULT_ROW_MAX;
        }
        try {
            int n = Integer.parseInt(String.valueOf(val).trim());
            return n > 0 ? n : DEFAULT_ROW_MAX;
        } catch (NumberFormatException e) {
            return DEFAULT_ROW_MAX;
        }
    }
}
