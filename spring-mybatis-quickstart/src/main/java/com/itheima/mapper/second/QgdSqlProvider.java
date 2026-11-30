package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.Map;

/**
 * 物料计划排程：采购件(imaf013='1')关联「请购单(pmdb_t)+请购单头(pmda_t)
 * +采购单第4身(pmdp_t)+采购第3单身(pmdo_t)」的动态 SQL 构造器
 *
 * 目的：为 BOM 展开中出现的「采购件」补充请购/收货信息。
 * 关联条件：账套+据点 + 订单号/序号（从请购单身备注 pmdb050 中解析）+ 请购品号(pmdb004)。
 *
 * 返回字段刻意复用工单字段名，便于 Java 侧与 attachSfaaInfo 共用同一套合并逻辑：
 *   sfaadocno = 请购单号(pmdbdocno-pmdbseq)
 *   sfaa019   = 需求日期(pmdb030) -> 预计开工（一对多时取最早）
 *   sfaa020   = 需求日期(pmdb030) -> 预计完工（一对多时取最晚）
 *   sfaa012   = 请购数量(pmdb006) -> 生产数量
 *   sfaa050   = 已收货数量(pmdo015) -> 入库数量
 *   itemNo    = 请购品号(pmdb004)，用作建索引的 key（与 BOM 元件 bmba003 对应）
 *
 * 一对多（同一订单相同品号有多张请购单）的合并：单号空格分隔、日期 min/max、数量求和，
 * 由 IndexController.attachSfaaInfo 统一处理。
 */
public class QgdSqlProvider {

    public String queryQgd(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("pd.pmdb004 AS itemNo");                                      // 请购品号(=bmba003)
            SELECT("pd.pmdbdocno || '-' || pd.pmdbseq AS sfaadocno");            // 请购单号(复用工单号字段)
            SELECT("TO_CHAR(pd.pmdb030, 'YYYY-MM-DD') AS sfaa019");              // 需求日期 -> 预计开工
            SELECT("TO_CHAR(pd.pmdb030, 'YYYY-MM-DD') AS sfaa020");              // 需求日期 -> 预计完工
            SELECT("pd.pmdb006 AS sfaa012");                                     // 请购数量 -> 生产数量
            // 收货数量(pmdo015)：用相关子查询按「请购单号+序号」聚合其下所有采购单身。
            // 说明：曾改为「预聚合内联视图 LEFT JOIN」，实测该全量聚合（pmdp_t JOIN pmdo_t 按账套整体聚合）
            // 是每请求固定开销且波动大（1.2~2.5s），遂回退为相关子查询——外层命中行数少（几十行），
            // 逐行走 IDX_PMDP_REQ(pmdpent,pmdp003,pmdp004) 索引查找更快更稳定。
            // 关键：聚合后不会把 pmdb006(请购数量) 随 1:N 连接放大（pmdb 只 LEFT JOIN 1:1 的 pmda）。
            SELECT("(SELECT NVL(SUM(o.pmdo015), 0) FROM pmdp_t p "
                    + "JOIN pmdo_t o ON o.pmdoent = p.pmdpent AND o.pmdodocno = p.pmdpdocno "
                    + "AND o.pmdoseq = p.pmdpseq AND o.pmdoseq1 = p.pmdpseq1 "
                    + "WHERE p.pmdpent = pd.pmdbent AND p.pmdp003 = pd.pmdbdocno AND p.pmdp004 = pd.pmdbseq) AS sfaa050");
            FROM("pmdb_t pd");                                                   // 请购单身（别名 pd）
            LEFT_OUTER_JOIN("pmda_t pa ON pa.pmdaent = pd.pmdbent AND pa.pmdadocno = pd.pmdbdocno");  // 请购单头(1:1，别名 pa)
            WHERE("pd.pmdbent = #{ent}");
            WHERE("pd.pmdbsite = #{site}");
            // 注意：pmdastus(审核状态) 属于「请购单头」pmda_t，不属于单身 pmdb_t，必须用 pa 限定
            WHERE("pa.pmdastus IN ('Y', 'N')");   // 已审 + 未审
            WHERE("pd.pmdb032 = '1'");            // 未结案
            // 订单号/序号：从请购单身备注 pmdb050 中解析（格式 订单号-订单序号 拼在备注里）
            // 【性能】原写法 REGEXP_SUBSTR(...) 拼接两次：对 pmdb_t 全表逐行正则，完全无法走索引（实测 ~1.3s，占接口 60%+）。
            // 等价改写：
            //   第1段||'-'||第2段  ==  第 2 个 '-' 之前的整个前缀  →  SUBSTR(pmdb050,1,INSTR(pmdb050,'-',1,2)-1)
            //   第3段              ==  第 2、3 个 '-' 之间（无第 3 个 '-' 时取到末尾，与正则取第 3 段一致）
            // SUBSTR/INSTR 为确定性函数，可配合「函数索引」走索引（见 deploy/sql 下的建索引脚本）
            if (hasText(params.get("orderNo"))) {
                WHERE("SUBSTR(pd.pmdb050, 1, INSTR(pd.pmdb050, '-', 1, 2) - 1) = #{orderNo}");
            }
            if (hasText(params.get("orderSeq"))) {
                WHERE("SUBSTR(pd.pmdb050, INSTR(pd.pmdb050, '-', 1, 2) + 1, "
                        + "CASE WHEN INSTR(pd.pmdb050, '-', 1, 3) = 0 "
                        + "     THEN LENGTH(pd.pmdb050) - INSTR(pd.pmdb050, '-', 1, 2) "
                        + "     ELSE INSTR(pd.pmdb050, '-', 1, 3) - INSTR(pd.pmdb050, '-', 1, 2) - 1 END) = #{orderSeq}");
            }
        }}.toString();
    }

    /** 判断参数是否为有效非空文本（null / 空串 / 纯空白 均返回 false） */
    private boolean hasText(Object val) {
        return val != null && !String.valueOf(val).trim().isEmpty();
    }

    /**
     * 批量版 qgd 查询：按多个订单号从 pmdb050 解析出来做 IN 过滤。
     * 参数（Map）：ent/site 固定；orderNos(订单号 List)；lang
     */
    public String queryQgdBatch(final Map<String, Object> params) {
        Object rawNos = params.get("orderNos");
        java.util.List<?> orderNos = (rawNos instanceof java.util.List) ? (java.util.List<?>) rawNos : java.util.Collections.emptyList();
        if (orderNos.isEmpty()) {
            return "SELECT NULL AS itemNo, NULL AS sfaadocno, NULL AS sfaa019, NULL AS sfaa020, NULL AS sfaa012, NULL AS sfaa050 FROM dual WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT pd.pmdb004 AS itemNo, ");
        sb.append("pd.pmdbdocno || '-' || pd.pmdbseq AS sfaadocno, ");
        sb.append("TO_CHAR(pd.pmdb030, 'YYYY-MM-DD') AS sfaa019, ");
        sb.append("TO_CHAR(pd.pmdb030, 'YYYY-MM-DD') AS sfaa020, ");
        sb.append("pd.pmdb006 AS sfaa012, ");
        sb.append("(SELECT NVL(SUM(o.pmdo015), 0) FROM pmdp_t p ");
        sb.append("JOIN pmdo_t o ON o.pmdoent = p.pmdpent AND o.pmdodocno = p.pmdpdocno ");
        sb.append("AND o.pmdoseq = p.pmdpseq AND o.pmdoseq1 = p.pmdpseq1 ");
        sb.append("WHERE p.pmdpent = pd.pmdbent AND p.pmdp003 = pd.pmdbdocno AND p.pmdp004 = pd.pmdbseq) AS sfaa050 ");
        sb.append("FROM pmdb_t pd ");
        sb.append("LEFT JOIN pmda_t pa ON pa.pmdaent = pd.pmdbent AND pa.pmdadocno = pd.pmdbdocno ");
        sb.append("WHERE pd.pmdbent = #{ent} AND pd.pmdbsite = #{site} ");
        sb.append("AND pa.pmdastus IN ('Y', 'N') AND pd.pmdb032 = '1' ");
        sb.append("AND SUBSTR(pd.pmdb050, 1, INSTR(pd.pmdb050, '-', 1, 2) - 1) IN (");
        for (int i = 0; i < orderNos.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("#{orderNos[").append(i).append("]}");
        }
        sb.append(")");
        return sb.toString();
    }
}
