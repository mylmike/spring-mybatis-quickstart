package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.List;
import java.util.Map;

/**
 * 订单相关动态 SQL 构造器
 */
public class OrderSqlProvider {

    /**
     * 订单未交货查询清单（用于前端下拉框绑定）
     * 基于 xmdd_t / xmdc_t / xmda_t 三表关联
     * 限制：仅返回开单日期(xmdadocdt)最近 6 个月的记录
     * 返回条数由前端控制（不做服务端 ROWNUM 限制）
     */
    public String queryUndeliveredOrders(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("xmdddocno AS docno");
            SELECT("xmddseq AS seq");
            SELECT("xmdd001 AS item");
            SELECT("(xmdd006 - xmdd031) AS undeliveredQty");
            SELECT("xmda004 AS customer");
            SELECT("xmdadocdt AS docDate");
            FROM("xmdd_t");
            LEFT_OUTER_JOIN("xmdc_t on xmdcent = xmddent and xmdcdocno = xmdddocno and xmdcseq = xmddseq");
            LEFT_OUTER_JOIN("xmda_t on xmdaent = xmddent and xmdadocno = xmdddocno");
            WHERE("xmddent = 60");
            WHERE("xmddsite = 'NBYL'");
            WHERE("(xmdd006 - xmdd014) > 0");
            WHERE("xmdc045 = '1'");
            WHERE("xmdastus = 'Y'");
            // 仅返回开单日期(xmdadocdt)最近 6 个月的记录
            WHERE("xmdadocdt >= ADD_MONTHS(TRUNC(SYSDATE), -6)");
            ORDER_BY("xmdadocdt DESC, xmdddocno, xmddseq");
        }}.toString();
    }

    /**
     * 查询未完成订单（订单量 > 已出货量，即尚未出完货）
     * 基于 xmdd_t / xmda_t / xmdc_t / pmaal_t / ooag_t 关联
     * 固定条件：xmddent(账套,默认60) + xmddsite(据点,默认NBYL)
     *          + (xmdd006 - xmdd014) > 0 + xmdc045='1'
     *          + xmdastus 状态码由调用方传入（默认 'Y' 已审核；需求评审传 'W' 已送签）
     * 可选条件（前端传入，未传则忽略）：
     *   xmdd011_start / xmdd011_end      订单交期(xmdd011) 范围
     *   xmdadocdt_start / xmdadocdt_end  开单日期(xmdadocdt) 范围
     * 硬上限：最多返回最近的 300 条（按 xmdd011 降序取前 300，外层再升序展示）
     * 返回：订单号/序号/品号/订单量/已出货量/未交量/订单交期/客户名称(pmaal004)/品名(imaal003)/业务员(ooag011)/业务员工号(xmda002)/补货策略(gzcbl004)
     *       / 成本中心(proddept = ooefl003，经 品号主档 imae035 → ooefl_t.ooefl001 关联)、
     *       工单入库量(wgrkqty = SUM(sfaa050)，由 Controller 按本表 300 条订单的键批量聚合 querySfaaWgrkqtyByKeys 回填)/
     *       工单未入量(wwrkqty = 订单量 - 工单入库量，同在 Controller 回填)/
     *       订单未排数量(wpsl = NVL(sfaguc003,0) - NVL(sfaguc004,0)，LEFT JOIN sfaguc_t 按 账套+据点+订单号+订单序号 匹配)
     */
    public String queryUnfinishedOrders(final Map<String, Object> params) {
        final String d011Start = (String) params.get("xmdd011_start");
        final String d011End   = (String) params.get("xmdd011_end");
        final String dDocStart = (String) params.get("xmdadocdt_start");
        final String dDocEnd   = (String) params.get("xmdadocdt_end");
        final String docno  = (String) params.get("xmdddocno");   // 订单号
        final String seq    = (String) params.get("xmddseq");     // 订单序号
        final String item   = (String) params.get("xmdd001");     // 品号
        final String pname  = (String) params.get("imaal003");    // 品名(like)
        final String saler  = (String) params.get("ooag011");     // 业务员(like)
        final String imaf013 = (String) params.get("imaf013");    // 补货策略
        final String prodDept = (String) params.get("prodDept");  // 生产部门代码（imae035/ooefl001，默认当前账号部门）
        // 订单状态码：'Y' 已审核（默认） / 'W' 已送签（需求评审）
        final String xmdastus = hasText((String) params.get("xmdastus"))
                ? ((String) params.get("xmdastus")).trim()
                : "Y";
        final String inner = new SQL() {{
            SELECT("xmdddocno");
            SELECT("xmddseq");
            SELECT("xmdd001");
            SELECT("xmdd006");
            SELECT("xmdd014");
            SELECT("(xmdd006 - xmdd014) undqty");
            SELECT("xmdd011");
            SELECT("pmaal004");
            SELECT("imaal003");
            SELECT("ooag011");
            SELECT("xmda002 salesempno");
            SELECT("gzcbl004");
            SELECT("ooefl003 AS proddept"); // 成本中心：品号主档 imae035 → ooefl_t.ooefl003(zh_CN)
            // 订单单头日期：开单日期(xmdadocdt)/送签日期(xmdaud002, VARCHAR2 YYYY/MM/DD → YYYY-MM-DD)/审核日期(xmdacnfdt)
            SELECT("xmdadocdt");
            SELECT("REPLACE(xmdaud002, '/', '-') AS xmdaud002");
            SELECT("xmdacnfdt");
            // 工单入库量(wgrkqty)/工单未入量(wwrkqty) 已改为两段式补值：
            // 原写法「全表 GROUP BY sfaa_t 再 JOIN」在 sfaa_t 涨到 76 万行后变成新瓶颈，
            // 现由 Controller 先取本页 300 条订单，再按这批键调用 querySfaaWgrkqtyByKeys 批量聚合回填。
            // 禁止回退为逐行相关子查询（实测 300 行 × 2 子查询 = 42 秒超时）。
            // 订单未排数量 = 需求总数(sfaguc003) - 供给总数(sfaguc004)；未匹配到 sfaguc_t 行时 NVL 取 0
            SELECT("(NVL(g.sfaguc003,xmdd006) - NVL(g.sfaguc004,0)) wpsl");
            FROM("xmdd_t");
            LEFT_OUTER_JOIN("xmda_t on xmdaent = xmddent and xmdadocno = xmdddocno");
            LEFT_OUTER_JOIN("xmdc_t on xmdcent = xmddent and xmdcdocno = xmdddocno and xmdcseq = xmddseq");
            LEFT_OUTER_JOIN("pmaal_t on pmaalent = xmddent and pmaal001 = xmda004 and pmaal002 = 'zh_CN'");
            LEFT_OUTER_JOIN("imaal_t on imaalent = xmddent and imaal002 = 'zh_CN' and imaal001 = xmdd001");
            LEFT_OUTER_JOIN("imaf_t on imafent = xmddent and imaf001 = xmdd001 and imafsite = #{xmddsite}");
            LEFT_OUTER_JOIN("gzcbl_t on gzcbl001 = '2022' and gzcbl002 = imaf013 and gzcbl003 = 'zh_CN'");
            LEFT_OUTER_JOIN("ooag_t on ooagent = xmddent and ooag001 = xmdaownid");
            // 生产部门：品号主档 imae_t（账套+据点+品号 imae001=xmdd001）取默认生产部门 imae035（如 A19），
            // 再关联 ooefl_t.ooefl001（zh_CN）取 ooefl003 成本中心名称（如 电子包装生产线）。
            // 不使用 xmdcua001/xmdcua002：前者是订单单身组织字段、后者是数字代码，均非本列口径
            LEFT_OUTER_JOIN("imae_t on imaeent = xmddent and imaesite = xmddsite and imae001 = xmdd001");
            LEFT_OUTER_JOIN("ooefl_t on ooeflent = xmddent and ooefl001 = imae035 and ooefl002 = 'zh_CN'");
            // 关联 sfaguc_t 取 需求总数/供给总数：按 账套+据点+订单号+订单序号 匹配。
            // 2026-11-25 主键扩品号后同一订单+序号会有多行，必须先在子查询按订单+序号聚合，
            // 否则直接 JOIN 会让左表订单行按品号数翻倍（原来 4 列主键时不会）。
            LEFT_OUTER_JOIN("(SELECT sfagucent, sfagucsite, sfaguc002, sfaguc005, "
                    + "SUM(NVL(sfaguc003,0)) sfaguc003, SUM(NVL(sfaguc004,0)) sfaguc004 "
                    + "FROM sfaguc_t WHERE sfagucent = #{xmddent} AND sfagucsite = #{xmddsite} "
                    + "GROUP BY sfagucent, sfagucsite, sfaguc002, sfaguc005) g "
                    + "on g.sfagucent = xmddent and g.sfagucsite = xmddsite "
                    + "and g.sfaguc002 = xmdddocno and g.sfaguc005 = xmddseq");
            WHERE("xmddent = #{xmddent}");
            WHERE("xmddsite = #{xmddsite}");
            WHERE("(xmdd006 - xmdd014) > 0");
            WHERE("xmdastus = #{xmdastus}");
            WHERE("xmdc045 = '1'");
            // 可选精确匹配条件
            if (hasText(docno)) {
                WHERE("xmdddocno = #{xmdddocno}");
            }
            if (hasText(seq)) {
                WHERE("xmddseq = #{xmddseq}");
            }
            if (hasText(item)) {
                WHERE("xmdd001 = #{xmdd001}");
            }
            // 名称类字段模糊匹配
            if (hasText(pname)) {
                WHERE("imaal003 like '%' || #{imaal003} || '%'");
            }
            if (hasText(saler)) {
                WHERE("ooag011 like '%' || #{ooag011} || '%'");
            }
            if (hasText(prodDept)) {
                WHERE("imae035 = #{prodDept}");
            }
            if (hasText(imaf013)) {
                // 支持逗号分隔多项：'1,2,3' → imaf013 IN ('1','2','3')
                // 每个 token 仅允许字母数字（白名单），避免 SQL 注入；空白 token 跳过
                StringBuilder inSql = new StringBuilder();
                for (String token : imaf013.split(",")) {
                    String c = token.trim();
                    if (c.isEmpty() || !c.matches("[0-9A-Za-z]+")) continue;
                    if (inSql.length() > 0) inSql.append(", ");
                    inSql.append("'").append(c).append("'");
                }
                if (inSql.length() > 0) {
                    WHERE("imaf013 IN (" + inSql + ")");
                }
            }
            if (hasText(d011Start)) {
                WHERE("xmdd011 >= TO_DATE(#{xmdd011_start}, 'YYYY-MM-DD')");
            }
            if (hasText(d011End)) {
                WHERE("xmdd011 <= TO_DATE(#{xmdd011_end}, 'YYYY-MM-DD')");
            }
            if (hasText(dDocStart)) {
                WHERE("xmdadocdt >= TO_DATE(#{xmdadocdt_start}, 'YYYY-MM-DD')");
            }
            if (hasText(dDocEnd)) {
                WHERE("xmdadocdt <= TO_DATE(#{xmdadocdt_end}, 'YYYY-MM-DD')");
            }
            ORDER_BY("xmdd011 DESC, xmddseq DESC");
        }}.toString();
        // 硬上限：最多返回最近的 300 条（内层降序取最近，外层恢复升序展示）
        return "SELECT * FROM (" + inner + ") WHERE ROWNUM <= 300 ORDER BY xmdd011, xmddseq";
    }

    /**
     * 按「订单号(sfaa022)+序号(sfaa023)+品号(sfaa010)」批量聚合工单入库量 SUM(sfaa050)。
     * 用于 /queryUnfinishedOrders 两段式查询的第二步：主查询先取最近 300 条订单，
     * 这里只聚合这 300 个键（每批 ≤200），避免原「先 GROUP BY 全表 sfaa_t(76 万行) 再 JOIN」的全扫。
     * 参数：ent / site / keyCount / k0doc,k0seq,k0item,k1doc,k1seq,k1item...
     * 返回列：docno / seq / item / wgrkqty（key 用 Java 绑定参数，避免拼接造成注入和隐式类型转换）。
     * 命中索引：tic_sfaa_n (sfaaent, sfaasite, sfaa022, sfaa023, sfaa010)。
     */
    public String querySfaaWgrkqtyByKeys(final Map<String, Object> params) {
        int n = intParam(params.get("keyCount"));
        if (n <= 0) return "SELECT NULL AS docno, NULL AS seq, NULL AS item, 0 AS wgrkqty FROM dual WHERE 1 = 0";
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) in.append(",");
            in.append("(#{k").append(i).append("doc},#{k").append(i).append("seq},#{k").append(i).append("item})");
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT sfaa022 AS docno, sfaa023 AS seq, sfaa010 AS item, ");
        sb.append("NVL(SUM(sfaa050), 0) AS wgrkqty FROM sfaa_t ");
        sb.append("WHERE sfaaent = #{ent} AND sfaasite = #{site} AND sfaa022 IS NOT NULL ");
        sb.append("AND (sfaa022, sfaa023, sfaa010) IN (").append(in).append(") ");
        sb.append("GROUP BY sfaa022, sfaa023, sfaa010");
        return sb.toString();
    }

    /** 解析批量键个数（兼容 Integer / String / BigDecimal） */
    private int intParam(Object v) {
        if (v instanceof Number) return ((Number) v).intValue();
        try {
            return v == null ? 0 : Integer.parseInt(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * 查询未结案备单（主计划排程页左表「备单」来源）
     * 基于 psab_t（备单单身）LEFT JOIN psaa_t（备单主表）+ imaal_t（品名）
     * 固定条件：psabent(账套,默认60) + psabsite(据点,默认NBYL)
     *          + psab008='N'(备单未结案) + psaastus='Y'(备单主表有效)
     *          + (psab005 - psab006) > 0(订单量 > 已出货量，尚有未交量)
     * 可选条件（前端传入，未传则忽略）：
     *   psabdocno(备单号)/psabseq(备单序号)/psab001(品号) 精确匹配
     *   psab003_start / psab003_end  订单交期(psab003) 范围
     *   imaal003                     品名(like)
     *   prodDept                     生产部门代码（品号主档 imae035，默认当前账号部门）
     * 硬上限：最多返回 300 条（内层按交期降序，外层恢复升序展示）
     * 返回：psabdocno(备单号,对应订单号)/psabseq(备单序号,对应订单序号)/psab001(品号)/
     *       psab005(订单量)/psab006(已出货量)/undqty(未交量=psab005-psab006)/psab003(订单交期)/imaal003(品名)
     */
    public String queryBackupOrders(final Map<String, Object> params) {
        final String docno    = (String) params.get("psabdocno");      // 备单号
        final String seq      = (String) params.get("psabseq");        // 备单序号
        final String item     = (String) params.get("psab001");        // 品号
        final String d003Start = (String) params.get("psab003_start"); // 订单交期起
        final String d003End   = (String) params.get("psab003_end");   // 订单交期止
        final String pname    = (String) params.get("imaal003");       // 品名(like)
        final String prodDept = (String) params.get("prodDept");       // 生产部门代码（imae035）
        final String inner = new SQL() {{
            SELECT("psabdocno");
            SELECT("psabseq");
            SELECT("psab001");
            SELECT("psab005");
            SELECT("psab006");
            SELECT("(psab005 - psab006) undqty");
            SELECT("psab003");
            SELECT("imaal003");
            SELECT("ooag011");
            SELECT("ooefl003 AS proddept"); // 成本中心：品号主档 imae035 → ooefl_t.ooefl003(zh_CN)
            FROM("psab_t");
            // 备单主表：按 账套+据点+备单号 关联（psaastus='Y' 为固定过滤条件）
            LEFT_OUTER_JOIN("psaa_t on psaaent = psabent and psaasite = psabsite and psaadocno = psabdocno");
            // 业务员：ooagent=账套、ooag001=备单主表申请人(psaa001)（作业人员档为企业级主档，只关联账套）
            LEFT_OUTER_JOIN("ooag_t on ooagent = psabent and ooag001 = psaa001");
            // 品名：imaalent=账套、imaal001=品号、imaal002='zh_CN'（与 queryUnfinishedOrders 同写法）
            LEFT_OUTER_JOIN("imaal_t on imaalent = psabent and imaal002 = 'zh_CN' and imaal001 = psab001");
            // 生产部门：按备单品号取品号主档默认生产部门
            LEFT_OUTER_JOIN("imae_t on imaeent = psabent and imaesite = psabsite and imae001 = psab001");
            LEFT_OUTER_JOIN("ooefl_t on ooeflent = psabent and ooefl001 = imae035 and ooefl002 = 'zh_CN'");
            WHERE("psabent = #{psabent}");
            WHERE("psabsite = #{psabsite}");
            WHERE("psab008 = 'N'");
            WHERE("psaastus = 'Y'");
            WHERE("(psab005 - psab006) > 0");
            if (hasText(docno)) {
                WHERE("psabdocno = #{psabdocno}");
            }
            if (hasText(seq)) {
                WHERE("psabseq = #{psabseq}");
            }
            if (hasText(item)) {
                WHERE("psab001 = #{psab001}");
            }
            if (hasText(pname)) {
                WHERE("imaal003 like '%' || #{imaal003} || '%'");
            }
            if (hasText(d003Start)) {
                WHERE("psab003 >= TO_DATE(#{psab003_start}, 'YYYY-MM-DD')");
            }
            if (hasText(d003End)) {
                WHERE("psab003 <= TO_DATE(#{psab003_end}, 'YYYY-MM-DD')");
            }
            if (hasText(prodDept)) {
                WHERE("imae035 = #{prodDept}");
            }
            ORDER_BY("psab003 DESC, psabseq DESC");
        }}.toString();
        // 硬上限：最多返回 300 条（内层按交期降序取最近，外层恢复升序展示）
        return "SELECT * FROM (" + inner + ") WHERE ROWNUM <= 300 ORDER BY psab003, psabseq";
    }

    /**
     * 查询期初数据（表 K）：A=订单号、B=订单序号、C=品号、D=数量
     * 可选条件：kdocno(A)/kseq(B)/kitem(C) 精确匹配；D > 0（数量为 0 的不显示）
     *          prodDept 生产部门代码（按品号 C 取品号主档 imae035，默认当前账号部门）
     * 返回键名与 queryUnfinishedOrders 对齐，供主计划排程左表直接复用
     */
    public String queryOpeningData(final Map<String, Object> params) {
        final String docno = (String) params.get("kdocno");
        final String seq   = (String) params.get("kseq");
        final String item  = (String) params.get("kitem");
        final String prodDept = (String) params.get("prodDept");
        return new SQL() {{
            SELECT("A AS xmdddocno");
            SELECT("B AS xmddseq");
            SELECT("C AS xmdd001");
            SELECT("D AS xmdd006");
            SELECT("D AS undqty");
            SELECT("CAST(NULL AS VARCHAR2(10)) AS xmdd011");
            SELECT("ooefl003 AS proddept"); // 成本中心：品号 C → 品号主档 imae035 → ooefl_t.ooefl003
            FROM("K");
            // 期初表 K 无账套/据点列，品号主档按请求默认账套/据点关联
            LEFT_OUTER_JOIN("imae_t on imaeent = #{kent} and imaesite = #{ksite} and imae001 = C");
            LEFT_OUTER_JOIN("ooefl_t on ooeflent = #{kent} and ooefl001 = imae035 and ooefl002 = 'zh_CN'");
            WHERE("D > 0");
            if (hasText(docno)) WHERE("A = #{kdocno}");
            if (hasText(seq))   WHERE("B = #{kseq}");
            if (hasText(item))  WHERE("C = #{kitem}");
            if (hasText(prodDept)) WHERE("imae035 = #{prodDept}");
            ORDER_BY("A, B");
        }}.toString();
    }

    /**
     * 期初数据 BOM 根节点（主计划排程「期初」来源时 /queryOrderBom 的根节点数据源）
     * 列名映射为 xmdd* 复用原有树展开逻辑：A→xmdddocno、B→xmddseq、C→xmdd001、D→xmdd005
     */
    public String queryKItems(final Map<String, Object> params) {
        final String docno = (String) params.get("kdocno");
        final String seq   = (String) params.get("kseq");
        final String item  = (String) params.get("kitem");
        return new SQL() {{
            SELECT("A AS xmdddocno, B AS xmddseq, C AS xmdd001");
            SELECT("D AS xmdd005, D AS xmdd014");
            SELECT("CAST(NULL AS VARCHAR2(10)) AS xmdd011");
            FROM("K");
            WHERE("D > 0");
            if (hasText(docno)) WHERE("A = #{kdocno}");
            if (hasText(seq))   WHERE("B = #{kseq}");
            if (hasText(item))  WHERE("C = #{kitem}");
            ORDER_BY("A, B");
        }}.toString();
    }

    /** 批量写入期初数据（表 K）：A=订单号、B=订单序号、C=品号、D=数量 */
    public String batchInsertOpeningData(final Map<String, Object> params) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) params.get("rows");
        StringBuilder sb = new StringBuilder("INSERT INTO K (A, B, C, D) ");
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) sb.append(" UNION ALL ");
            sb.append("SELECT #{rows[").append(i).append("].orderNo}, #{rows[")
              .append(i).append("].orderSeq}, #{rows[").append(i).append("].itemNo}, ");
            sb.append("TO_NUMBER(#{rows[").append(i).append("].qty}) FROM DUAL");
        }
        return sb.toString();
    }

    /** 判断参数是否为有效非空文本（null / 空串 / 纯空白 均返回 false） */
    private boolean hasText(Object val) {
        return val != null && !String.valueOf(val).trim().isEmpty();
    }
}
