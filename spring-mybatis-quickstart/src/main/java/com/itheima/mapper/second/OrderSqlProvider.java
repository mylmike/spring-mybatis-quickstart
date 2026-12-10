package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.List;
import java.util.Map;

/**
 * 订单相关动态 SQL 构造器
 */
public class OrderSqlProvider {

    /**
     * xmdcuc005（计算后展开行数）是否已同步。2026-12-06 用户最终口径：该列是 NUMBER(5,0)，
     * 记录每行预测计算后实际展开的 sfaluc_t 行数，不再存「主件品号」字符串（否则 ORA-01722）。
     * 列未同步前查询/回写都不引用，避免 ORA-00904。由 IndexController.detectXmdcucExpandedRows() 按数据字典赋值。
     */
    public static volatile boolean XMDCUC_EXPANDED_ROWS_PRESENT = false;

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
     * 销售预测模块左表（2026-12-06 新增）：预测数据表 xmdcuc_t。
     *
     * 业务口径（用户确认）：
     *   1) 数量取 xmdcuc004（2026-12-06 实测该列已加到 DSDATA.XMDCUC_T）；
     *   2) 预测单号取物理列 xmdcucdocno（主键第 3 列），导入时按用户口径写入
     *      「'YL' + xmdcuc003(YYYY/MM/DD)」；同一天开单的预测行共用一个单号，用 xmdcucseq（项次）区分行；
     *   3) 预计交货日 xmdcuc002 当作订单交期，开单日 xmdcuc003 当作订单日期；
     *   4) 预测数据没有「已出货/未交」概念：xmdd014 固定 0，undqty = 预测数量。
     * 返回键名映射成 xmdd*，与需求评审左表列、点击联动完全复用。
     *
     * 过滤：ent/site 固定；可选 单号/项次/品号/品名(like)/补货策略/生产部门/
     *       预计交货日范围/开单日范围；limit 可选（默认 5000，2026-12-07 从 300 提高，
     *       修复导入 313 行只显示 300 行的问题）。
     */
    public String queryForecastOrders(final Map<String, Object> params) {
        final String docno     = (String) params.get("xmdddocno");   // 预测单号（YL+日期）
        // 项次是 NUMBER：前端可能传数字，不能强转 String；统一用 String.valueOf 兜底
        final String seq       = params.get("xmddseq") == null ? "" : String.valueOf(params.get("xmddseq")).trim();
        final String item      = (String) params.get("xmdd001");     // 品号
        final String pname     = (String) params.get("imaal003");    // 品名(like)
        final String prodDept  = (String) params.get("prodDept");    // 生产部门代码（imae035）
        final String imaf013   = (String) params.get("imaf013");     // 补货策略（逗号分隔多选）
        final String d002Start = (String) params.get("xmdd011_start");   // 预计交货日起
        final String d002End   = (String) params.get("xmdd011_end");     // 预计交货日止
        final String d003Start = (String) params.get("xmdadocdt_start"); // 开单日起
        final String d003End   = (String) params.get("xmdadocdt_end");   // 开单日止
        final String inner = new SQL() {{
            SELECT("f.xmdcucdocno AS xmdddocno");
            SELECT("f.xmdcucdocno AS xmdcucdocno");
            SELECT("f.xmdcucseq AS xmddseq");
            SELECT("f.xmdcuc001 AS xmdd001");
            SELECT("f.xmdcuc004 AS xmdd006");
            SELECT("CAST(0 AS NUMBER) AS xmdd014");
            SELECT("f.xmdcuc004 AS undqty");
            SELECT("TO_CHAR(f.xmdcuc002, 'YYYY-MM-DD') AS xmdd011");
            SELECT("TO_CHAR(f.xmdcuc003, 'YYYY-MM-DD') AS xmdadocdt");
            SELECT("imaal003");
            SELECT("gzcbl004");
            SELECT("ooefl003 AS proddept");
            // 2026-12-06 计算后展开行数 xmdcuc005（NUMBER(5,0)）：左表最后一列显示；未同步前不引用，避免 ORA-00904
            if (XMDCUC_EXPANDED_ROWS_PRESENT) SELECT("f.xmdcuc005 AS expandedRows");
            FROM("xmdcuc_t f");
            // 与企业级/据点级主档关联时同时带 ent + site（ooag/ooefl 多语言档只带 ent + 语言）
            LEFT_OUTER_JOIN("imaal_t on imaalent = f.xmdcucent and imaal002 = 'zh_CN' and imaal001 = f.xmdcuc001");
            LEFT_OUTER_JOIN("imaf_t on imafent = f.xmdcucent and imafsite = f.xmdcucsite and imaf001 = f.xmdcuc001");
            LEFT_OUTER_JOIN("gzcbl_t on gzcbl001 = '2022' and gzcbl002 = imaf013 and gzcbl003 = 'zh_CN'");
            LEFT_OUTER_JOIN("imae_t on imaeent = f.xmdcucent and imaesite = f.xmdcucsite and imae001 = f.xmdcuc001");
            LEFT_OUTER_JOIN("ooefl_t on ooeflent = f.xmdcucent and ooefl001 = imae035 and ooefl002 = 'zh_CN'");
            WHERE("f.xmdcucent = #{xmddent}");
            WHERE("f.xmdcucsite = #{xmddsite}");
            WHERE("f.xmdcuc004 > 0");
            if (hasText(docno)) {
                // 2026-12-06：库里已加 xmdcucdocno 物理列（主键第 3 列），直接按列过滤，不再用日期表达式
                WHERE("f.xmdcucdocno = #{xmdddocno}");
            }
            if (hasText(seq)) WHERE("f.xmdcucseq = TO_NUMBER(#{xmddseq})");
            if (hasText(item)) WHERE("f.xmdcuc001 = #{xmdd001}");
            if (hasText(pname)) WHERE("imaal003 like '%' || #{imaal003} || '%'");
            if (hasText(prodDept)) WHERE("imae035 = #{prodDept}");
            if (hasText(imaf013)) {
                // 与订单来源一致：逗号分隔白名单校验后拼 IN，避免 SQL 注入
                StringBuilder inSql = new StringBuilder();
                for (String token : imaf013.split(",")) {
                    String c = token.trim();
                    if (c.isEmpty() || !c.matches("[0-9A-Za-z]+")) continue;
                    if (inSql.length() > 0) inSql.append(", ");
                    inSql.append("'").append(c).append("'");
                }
                if (inSql.length() > 0) WHERE("imaf013 IN (" + inSql + ")");
            }
            if (hasText(d002Start)) WHERE("f.xmdcuc002 >= TO_DATE(#{xmdd011_start}, 'YYYY-MM-DD')");
            if (hasText(d002End))   WHERE("f.xmdcuc002 <= TO_DATE(#{xmdd011_end}, 'YYYY-MM-DD')");
            if (hasText(d003Start)) WHERE("f.xmdcuc003 >= TO_DATE(#{xmdadocdt_start}, 'YYYY-MM-DD')");
            if (hasText(d003End))   WHERE("f.xmdcuc003 <= TO_DATE(#{xmdadocdt_end}, 'YYYY-MM-DD')");
            ORDER_BY("f.xmdcuc002 DESC NULLS LAST, f.xmdcucseq DESC");
        }}.toString();
        // 2026-12-07 修复：原硬编码 ROWNUM<=300 导致用户导入 313 行只显示 300 行。
        // 改为从请求 limit 读取、默认 5000；白名单数字校验，避免注入。前端不传时也能看到全部常规导入量。
        int limit = 5000;
        Object limitObj = params.get("limit");
        if (limitObj != null) {
            try {
                int parsed = Integer.parseInt(String.valueOf(limitObj).trim());
                if (parsed > 0 && parsed <= 50000) limit = parsed;
            } catch (NumberFormatException ignore) { /* 非法值保持默认 5000 */ }
        }
        return "SELECT * FROM (" + inner + ") WHERE ROWNUM <= " + limit + " ORDER BY xmdd011, xmddseq";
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

    /**
     * 2026-12-07 单号流水：取当日 'YL' + yyyyMMdd 前缀已有的最大 3 位流水。
     * 导入时 max+1 生成新单号（每次导入换号，同日多次导入不覆盖旧数据）。
     * 返回字符串 MAXNO；无历史数据时返回 null，由 Controller 兜底 000。
     * TO_CHAR 把数字转定宽 3 位，避免 '9' < '10' 的字符串比较问题。
     */
    public String queryMaxForecastDocNo(final Map<String, Object> params) {
        return "SELECT MAX(TO_CHAR(TO_NUMBER(SUBSTR(xmdcucdocno, #{prefixLen} + 1)), 'FM000')) AS MAXNO "
                + "FROM xmdcuc_t WHERE xmdcucent = #{ent} "
                + "AND xmdcucdocno LIKE #{prefix} || '%' "
                + "AND SUBSTR(xmdcucdocno, #{prefixLen} + 1) IS NOT NULL";
    }

    /**
     * 销售预测 Excel 导入：批量写入 xmdcuc_t（2026-12-06 新增）。
     * 写法与 batchInsertOpeningData 一致（UNION ALL SELECT FROM DUAL），避免逐行 insert 往返。
     * 行字段：ent/site/seq/itemNo/deliveryDate/orderDate/qty/docno；
     *   docno 由 Controller 按用户口径生成 'YL' + 开单日(YYYY/MM/DD)，直接落物理列（主键第 3 列）。
     * 2026-12-06：xmdcuc005 是 NUMBER(5,0)，只由「计算」回写展开行数，导入时不写该列
     *   （早期当主件品号字符串写入会 ORA-01722，已废弃）。
     */
    public String batchInsertForecast(final Map<String, Object> params) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) params.get("rows");
        if (rows == null || rows.isEmpty()) {
            return "INSERT INTO xmdcuc_t (xmdcucent, xmdcucseq, xmdcucdocno, xmdcuc001, xmdcuc002, xmdcuc003, xmdcuc004) "
                    + "SELECT NULL, NULL, NULL, NULL, NULL, NULL, NULL FROM DUAL WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder("INSERT INTO xmdcuc_t "
                + "(xmdcucent, xmdcucsite, xmdcucseq, xmdcucdocno, xmdcuc001, xmdcuc002, xmdcuc003, xmdcuc004) ");
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) sb.append(" UNION ALL ");
            String p = "rows[" + i + "].";
            sb.append("SELECT #{").append(p).append("ent}, #{").append(p).append("site}, ")
              .append("TO_NUMBER(#{").append(p).append("seq}), #{").append(p).append("docno}, ")
              .append("#{").append(p).append("itemNo}, ")
              .append("TO_DATE(#{").append(p).append("deliveryDate}, 'YYYY-MM-DD'), ")
              .append("TO_DATE(#{").append(p).append("orderDate}, 'YYYY-MM-DD'), ")
              .append("TO_NUMBER(#{").append(p).append("qty}) FROM DUAL");
        }
        return sb.toString();
    }

    /**
     * 2026-12-07：计算后把「展开行数」回写 xmdcuc_t.xmdcuc005（NUMBER(5,0)）。
     * 主键含 (ent, site, seq, xmdcuc002 预计交货日, xmdcucdocno 单号)，必须全部带上，
     * 否则同项次不同交货日/不同批次的行会互相覆盖展开行数。
     */
    public String updateForecastExpandedRows(final Map<String, Object> params) {
        return "UPDATE xmdcuc_t SET xmdcuc005 = #{expandedRows} "
                + "WHERE xmdcucent = #{ent} AND xmdcucsite = #{site} "
                + "AND xmdcucseq = TO_NUMBER(#{seq}) "
                + "AND xmdcuc002 = TO_DATE(#{deliveryDate}, 'YYYY-MM-DD') "
                + "AND xmdcucdocno = #{docno}";
    }

    /**
     * 销售预测重复导入处理：按主键 (ent, site, seq, 预计交货日, 单号) 删除本次文件里已有的行，再插入新行。
     * 2026-12-07：单号改为 YL+当前日期+3位流水、每次导入换号，所以正常二次导入删不到旧行（旧批次保留）；
     * 同批次内重复键仍先删后插，避免 ORA-00001。
     * 只删本次文件命中的键，不动文件里没有的行（支持按项次分批导入）。
     * 参数：ent + rows[i].site / rows[i].seq / rows[i].deliveryDate / rows[i].docno；Controller 每批 ≤200 键。
     */
    public String deleteForecastByKeys(final Map<String, Object> params) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) params.get("rows");
        if (rows == null || rows.isEmpty()) {
            return "DELETE FROM xmdcuc_t WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder("DELETE FROM xmdcuc_t WHERE xmdcucent = #{ent} "
                + "AND (xmdcucsite, xmdcucseq, xmdcuc002, xmdcucdocno) IN (");
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append("(#{rows[").append(i).append("].site}, TO_NUMBER(#{rows[")
              .append(i).append("].seq}), TO_DATE(#{rows[")
              .append(i).append("].deliveryDate}, 'YYYY-MM-DD'), #{rows[")
              .append(i).append("].docno})");
        }
        sb.append(")");
        return sb.toString();
    }

    /**
     * 预算结果档 xmdduc_t：重算前删除该账套+项次的旧结果（主键仅 ent+seq）。
     * 2026-12-06 新增：销售预测计算后落库，sfaluc_t 原写入保持不变。
     */
    public String deleteXmdducBySeq(final Map<String, Object> params) {
        if (XMDDUC_DETAIL_MODE) {
            // 2026-12-07 完全停用 sfaluc_t：xmdduc_t 是唯一结果档，重算必须按单号+项次删净旧明细。
            // 坑：015/016 列已同步但历史结果在探测为 false 时写入（实测 015 全 NULL、016 全 0），
            // 服务重启后探测转 true 若改用 015/016 定位会一行都删不到。统一用始终有值的 docno/seq。
            return "DELETE FROM xmdduc_t WHERE xmdducent = #{ent} AND xmdducsite = #{site} "
                    + "AND xmdducdocno = #{docno} AND xmdducseq = TO_NUMBER(#{seq})";
        }
        return "DELETE FROM xmdduc_t WHERE xmdducent = #{ent} AND xmdducseq = TO_NUMBER(#{seq})";
    }

    /**
     * 2026-12-07 跨项次合并重算：按单号删除该预测单的全部旧明细。
     * 合并后所有项次的行归到首项次，普通按项次删会残留其它项次的旧行，故整单删一次。
     */
    public String deleteXmdducByDocNo(final Map<String, Object> params) {
        // 2026-12-07：同 deleteXmdducBySeq，固定用 xmdducdocno 定位整单，避免 015 为 NULL 时删不掉旧明细
        return "DELETE FROM xmdduc_t WHERE xmdducent = #{ent} AND xmdducsite = #{site} "
                + "AND xmdducdocno = #{docno}";
    }

    /**
     * 2026-12-07 性能优化：非合并模式旧明细按项次批量删。
     * 原实现按 budgetRow 逐条 DELETE（明细模式下一行 BOM 节点就一次），改为一次 IN 删掉本次涉及的项次。
     * 仍带 ent/site/docno，避免跨账套/跨批次误删；TO_NUMBER 与项次 NUMBER 列同型。
     */
    public String deleteXmdducBySeqs(final Map<String, Object> params) {
        @SuppressWarnings("unchecked")
        List<Object> seqs = (List<Object>) params.get("seqs");
        if (seqs == null || seqs.isEmpty()) {
            return "DELETE FROM xmdduc_t WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder("DELETE FROM xmdduc_t WHERE xmdducent = #{ent} "
                + "AND xmdducsite = #{site} AND xmdducdocno = #{docno} AND xmdducseq IN (");
        for (int i = 0; i < seqs.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append("TO_NUMBER(#{seqs[").append(i).append("]})");
        }
        return sb.append(")").toString();
    }

    /**
     * 2026-12-07 性能优化：把预测行展开行数回写合并成一次 UPDATE。
     * CASE 按 (项次, 预计交货日, 单号) 匹配，WHERE 用同一组键限定更新范围；
     * 坑：xmdcuc_t 主键含预计交货日，三个键缺一不可，否则同项次不同交期会互相覆盖。
     */
    public String updateForecastExpandedRowsBatch(final Map<String, Object> params) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) params.get("rows");
        if (rows == null || rows.isEmpty()) {
            return "UPDATE xmdcuc_t SET xmdcuc005 = xmdcuc005 WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder("UPDATE xmdcuc_t SET xmdcuc005 = CASE ");
        for (int i = 0; i < rows.size(); i++) {
            String p = "rows[" + i + "].";
            sb.append("WHEN xmdcucseq = TO_NUMBER(#{").append(p).append("seq}) ")
              .append("AND xmdcuc002 = TO_DATE(#{").append(p).append("deliveryDate}, 'YYYY-MM-DD') ")
              .append("AND xmdcucdocno = #{").append(p).append("docno} THEN #{").append(p).append("expandedRows} ");
        }
        sb.append("ELSE xmdcuc005 END WHERE xmdcucent = #{ent} AND xmdcucsite = #{site} "
                + "AND (xmdcucseq, xmdcuc002, xmdcucdocno) IN (");
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) sb.append(", ");
            String p = "rows[" + i + "].";
            sb.append("(TO_NUMBER(#{").append(p).append("seq}), ")
              .append("TO_DATE(#{").append(p).append("deliveryDate}, 'YYYY-MM-DD'), #{").append(p).append("docno})");
        }
        return sb.append(")").toString();
    }

    /**
     * 预算结果档 xmdduc_t 批量写入（2026-12-06 新增）。
     *
     * 列对应（用户确认「每个预测行一行」）：
     *   xmdducseq=预测项次、xmdduc001=预测品号、xmdduc004=主件品号(上阶品号，采购件取它算成本中心)、xmdduc002=预测数量、
     *   xmdduc003=预计交货日、xmdduc005=品号默认成本中心(imae035)、
     *   xmdduc006/007/008=计算后的需求日期/开工日期/完工日期、
     *   xmdduc009=最上层品号（BOM 顶层料号 = 预测表 xmdcuc001，2026-12-06 新增）。
     * 006~008/009 是用户新加的列，DSDATA 实表可能还没有；用静态开关探测，未同步的列不写，
     * 避免整个「计算」因 ORA-00904 失败（与 sfakuc020/021 的探测口径一致）。
     */
    public static volatile boolean XMDDUC_CALC_DATES_PRESENT = false;
    /** xmdduc009（最上层品号）是否已同步；由 IndexController.detectXmdducExtraColumns() 按数据字典赋值 */
    public static volatile boolean XMDDUC_TOP_ITEM_PRESENT = false;

    /**
     * 2026-12-06：xmdduc_t 是否已具备「按 BOM 节点存明细」条件：
     *   docno + 010~014 列齐全，且主键已扩到含 docno + 计算序号。
     * 2026-12-07 主键改为 9 列（ent/site/seq/001/003/004/010/011/012，已去掉 docno）；
     * 这里探测 010 在主键中即可——其余主键列明细写入时都有非空值，缺 010 则避免 ORA-00001 退回老口径。
     */
    public static volatile boolean XMDDUC_DETAIL_MODE = false;
    /** 2026-12-07：xmdduc015/016/crtdt/crtid 已同步，sfaluc_* 字段可完整映射到 xmdduc_t */
    public static volatile boolean XMDDUC_FULL_MAP_PRESENT = false;

    public String batchInsertXmdduc(final Map<String, Object> params) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) params.get("rows");
        if (rows == null || rows.isEmpty()) {
            return "INSERT INTO xmdduc_t (xmdducent, xmdducseq) SELECT NULL, NULL FROM DUAL WHERE 1 = 0";
        }
        boolean dates = XMDDUC_CALC_DATES_PRESENT;
        boolean topItem = XMDDUC_TOP_ITEM_PRESENT;
        // 2026-12-07：主键含 010/011/012，必须始终写全这些列，否则 ORA-01400。
        // 列本身由 detectXmdducExtraColumns 探测（缺列时预算写入整段跳过），这里不再走只写 001~009 的老口径。
        boolean detail = true;
        StringBuilder sb = new StringBuilder("INSERT INTO xmdduc_t "
                + "(xmdducent, xmdducsite, xmdducseq, xmdduc001, xmdduc002, xmdduc003, xmdduc004, xmdduc005");
        if (dates) sb.append(", xmdduc006, xmdduc007, xmdduc008");
        // 009 最上层品号与 006~008 独立探测：只加了 009 没加日期列时也能单独写入
        if (topItem) sb.append(", xmdduc009");
        if (detail) {
            // 2026-12-06 明细模式：docno + 010~014 让 xmdduc_t 一行对应一个 BOM 计算节点，
            // 右表可完全脱离 sfaluc_t；主键未扩到 docno+计算序号时本开关为 false，自动退回老口径。
            sb.append(", xmdducdocno, xmdduc010, xmdduc011, xmdduc012, xmdduc013, xmdduc014");
            if (XMDDUC_FULL_MAP_PRESENT) {
                // 2026-12-07 完整替代 sfaluc_t：015=订单/预测单号(sfaluc004)、016=项次(sfaluc005)、
                // crtdt/crtid=建立日期/人员（对应 sfaluccrtdt/sfaluccrtid）。
                sb.append(", xmdduc015, xmdduc016, xmdduccrtdt, xmdduccrtid");
            }
        }
        sb.append(") ");
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) sb.append(" UNION ALL ");
            String p = "rows[" + i + "].";
            sb.append("SELECT #{").append(p).append("ent}, #{").append(p).append("site}, ")
              .append("TO_NUMBER(#{").append(p).append("seq}), #{").append(p).append("item}, ")
              .append("TO_NUMBER(#{").append(p).append("qty}), ")
              .append("TO_DATE(#{").append(p).append("deliveryDate}, 'YYYY-MM-DD'), ")
              // 主件品号(上阶品号)：采购件的成本中心取它的 imae035，故 004 写 parentItem 而不是 001 品号
              .append("#{").append(p).append("parentItem}, #{").append(p).append("costCenter}");
            if (dates) {
                // 006/007/008 在明细模式下写「本行节点」的需求/开工/完工日期，老模式仍写根节点日期
                sb.append(", TO_DATE(NULLIF(#{").append(p).append("demandDate}, ''), 'YYYY-MM-DD'), ")
                  .append("TO_DATE(NULLIF(#{").append(p).append("startDate}, ''), 'YYYY-MM-DD'), ")
                  .append("TO_DATE(NULLIF(#{").append(p).append("finishDate}, ''), 'YYYY-MM-DD')");
            }
            if (topItem) {
                // 最上层品号：Controller 传进来的 BOM 根料号（预测表 xmdcuc001）
                sb.append(", #{").append(p).append("topItem}");
            }
            if (detail) {
                sb.append(", #{").append(p).append("docNo}, ")
                  .append("TO_NUMBER(NULLIF(#{").append(p).append("lineNo}, '')), ")
                  .append("#{").append(p).append("parentNode}, #{").append(p).append("itemNode}, ")
                  .append("TO_NUMBER(NULLIF(#{").append(p).append("leadTime}, '')), ")
                  .append("TO_NUMBER(NULLIF(#{").append(p).append("netQty}, ''))");
                if (XMDDUC_FULL_MAP_PRESENT) {
                    // sfaluc004→015、sfaluc005→016、建立日期→SYSDATE、创建人→'API'
                    sb.append(", #{").append(p).append("docNo}, ")
                      .append("TO_NUMBER(NULLIF(#{").append(p).append("seq}, '')), ")
                      .append("SYSDATE, 'API'");
                }
            }
            sb.append(" FROM DUAL");
        }
        return sb.toString();
    }

    /**
     * 2026-12-06 明细模式右表查询：从 xmdduc_t 读每个 BOM 节点的计算结果，
     * 列名映射成 sfaluc* 别名，前端 applySfalucToTree 不用改匹配逻辑。
     * 仅在 XMDDUC_DETAIL_MODE=true 时调用，避免老库缺列 ORA-00904。
     */
    public String queryXmdducByOrder(final Map<String, Object> params) {
        // 2026-12-07 坑：015/016 列已同步（探测为 true），但历史计算结果在探测为 false 时写入，
        // 实测 015 全 NULL、016 全 0；若按 015/016 查询会一行都匹配不到，右表计算列全空。
        // 改为始终用 xmdducdocno/xmdducseq 定位与映射（值与 015/016 同义），兼容新旧数据。
        return "SELECT xmdducdocno AS sfaluc004, xmdducseq AS sfaluc005, xmdduc010 AS sfalucseq, "
                + "xmdduc011 AS sfaluc001, xmdduc012 AS sfaluc002, "
                + "TO_CHAR(xmdduc006, 'YYYY-MM-DD') AS sfaluc006, "
                + "TO_CHAR(xmdduc007, 'YYYY-MM-DD') AS sfaluc012, "
                + "TO_CHAR(xmdduc008, 'YYYY-MM-DD') AS sfaluc013, "
                + "xmdduc014 AS sfaluc016, xmdduc013 AS leadTime, "
                + "TO_CHAR(xmdduc003, 'YYYY-MM-DD') AS shipDate, xmdduc002 AS orderDemandQty, "
                + "xmdducdocno AS sfalucdocno "
                + "FROM xmdduc_t WHERE xmdducent = TO_NUMBER(#{ent}) AND xmdducsite = #{site} "
                + "AND xmdducdocno = #{docNo} AND xmdducseq = TO_NUMBER(#{seq}) "
                + "ORDER BY xmdduc010";
    }

    /**
     * 2026-12-07 性能修正：合并模式的明细只存一份，右表按「预测单号」读取整单合并结果，
     * 不再按项次复制。列映射与 queryXmdducByOrder 完全一致，前端 applySfalucToTree / buildMergedCalcNodes 不用改。
     * 坑：仍用 xmdducdocno 定位（不用 015），兼容历史数据里 015 为 NULL 的情况。
     */
    public String queryXmdducByDocNo(final Map<String, Object> params) {
        return "SELECT xmdducdocno AS sfaluc004, xmdducseq AS sfaluc005, xmdduc010 AS sfalucseq, "
                + "xmdduc011 AS sfaluc001, xmdduc012 AS sfaluc002, "
                + "TO_CHAR(xmdduc006, 'YYYY-MM-DD') AS sfaluc006, "
                + "TO_CHAR(xmdduc007, 'YYYY-MM-DD') AS sfaluc012, "
                + "TO_CHAR(xmdduc008, 'YYYY-MM-DD') AS sfaluc013, "
                + "xmdduc014 AS sfaluc016, xmdduc013 AS leadTime, "
                + "TO_CHAR(xmdduc003, 'YYYY-MM-DD') AS shipDate, xmdduc002 AS orderDemandQty, "
                + "xmdducdocno AS sfalucdocno "
                + "FROM xmdduc_t WHERE xmdducent = TO_NUMBER(#{ent}) AND xmdducsite = #{site} "
                + "AND xmdducdocno = #{docNo} "
                + "ORDER BY xmdduc010";
    }

    /** 明细模式下查询已计算过的预测单号+项次，替代 sfaluc_t 给左表行标浅蓝底 */
    public String queryCalculatedForecastOrders(final Map<String, Object> params) {
        // 2026-12-07 性能修正后：合并明细只存一份，所以「整单已算过」时要把 xmdcuc_t 里该单号下所有预测行都标蓝，
        // 不能只看 xmdduc_t 里实际写了哪几个 seq。
        return "SELECT DISTINCT c.xmdcucdocno AS docNo, c.xmdcucseq AS seq FROM xmdcuc_t c "
                + "WHERE c.xmdcucent = TO_NUMBER(#{ent}) AND c.xmdcucsite = #{site} "
                + "AND EXISTS (SELECT 1 FROM xmdduc_t d WHERE d.xmdducent = c.xmdcucent "
                + "AND d.xmdducsite = c.xmdcucsite AND d.xmdducdocno = c.xmdcucdocno) "
                + "ORDER BY docNo, seq";
    }

    /** 判断参数是否为有效非空文本（null / 空串 / 纯空白 均返回 false） */
    private boolean hasText(Object val) {
        return val != null && !String.valueOf(val).trim().isEmpty();
    }
}
