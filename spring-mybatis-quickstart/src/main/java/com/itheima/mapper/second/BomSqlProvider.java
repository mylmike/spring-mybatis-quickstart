package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.List;
import java.util.Map;

/**
 * 订单 BOM 递归展阶 SQL 构造器
 * 涉及表：xmdd_t（销售订单单身）、bmaa_t（BOM 单头）、bmba_t（BOM 单身）、bmbb_t（BOM 损耗）
 */
public class BomSqlProvider {

    /**
     * 查询销售订单单身品号、数量、单价
     * 参数：ent(必填)、site(必填)、xmdddocno(可选)、xmdd001(可选)
     */
    public String queryXmddItems(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("xmdd001, xmdd005, xmdd014, xmdddocno, xmddseq, TO_CHAR(xmdd011, 'YYYY-MM-DD') AS xmdd011");
            FROM("xmdd_t");
            WHERE("xmddent = #{ent}");
            WHERE("xmddsite = #{site}");
            Object docNo = params.get("xmdddocno");
            if (docNo != null && !String.valueOf(docNo).trim().isEmpty()) {
                WHERE("xmdddocno = #{xmdddocno}");
            }
            Object itemNo = params.get("xmdd001");
            if (itemNo != null && !String.valueOf(itemNo).trim().isEmpty()) {
                WHERE("xmdd001 = #{xmdd001}");
            }
            Object seq = params.get("xmddseq");
            if (seq != null && !String.valueOf(seq).trim().isEmpty()) {
                WHERE("xmddseq = #{xmddseq}");
            }
            ORDER_BY("xmdddocno, xmddseq");
        }}.toString();
    }

    /**
     * 查询备单单身根节点（主计划排程「备单来源」时 /queryOrderBom 的根节点数据源）
     * 返回列名与 queryXmddItems 对齐（xmdd001/xmdd005/xmdd014/xmdddocno/xmddseq/xmdd011），
     * 使 queryOrderBom 的根节点构建/树展开/工单关联逻辑无需区分来源即可复用：
     *   xmdddocno←psabdocno(备单号,对应订单号)、xmddseq←psabseq、xmdd001←psab001(品号)、
     *   xmdd005←psab005(需求数量)、xmdd014←psab006(已耗数量)、xmdd011←psab003(需求日期)
     */
    public String queryPsabItems(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("psab001 AS xmdd001, psab005 AS xmdd005, psab006 AS xmdd014, "
                    + "psabdocno AS xmdddocno, psabseq AS xmddseq, "
                    + "TO_CHAR(psab003, 'YYYY-MM-DD') AS xmdd011");
            FROM("psab_t");
            WHERE("psabent = #{ent}");
            WHERE("psabsite = #{site}");
            Object docNo = params.get("psabdocno");
            if (docNo != null && !String.valueOf(docNo).trim().isEmpty()) {
                WHERE("psabdocno = #{psabdocno}");
            }
            Object itemNo = params.get("psab001");
            if (itemNo != null && !String.valueOf(itemNo).trim().isEmpty()) {
                WHERE("psab001 = #{psab001}");
            }
            Object seq = params.get("psabseq");
            if (seq != null && !String.valueOf(seq).trim().isEmpty()) {
                WHERE("psabseq = #{psabseq}");
            }
            ORDER_BY("psabdocno, psabseq");
        }}.toString();
    }

    /**
     * 销售预测 BOM 根节点（2026-12-06）：/queryOrderBom 的 forecastMode 分支数据源。
     * 返回列名与 queryXmddItems 对齐，复用原根节点构建/树展开/工单关联逻辑：
     *   xmdddocno ← xmdcucdocno（物理列，主键第 3 列；导入时写 'YL'+开单日 YYYY/MM/DD）
     *   xmddseq   ← xmdcucseq（项次当订单序号）
     *   xmdd001   ← xmdcuc001（预测品号）
     *   xmdd005/xmdd014 ← xmdcuc004（预测数量；预测单无已出货，两个都当需求数量）
     *   xmdd011   ← xmdcuc002（预计交货日当订单交期）
     * 注意：2026-12-06 实测 DSDATA.XMDCUC_T 已含 xmdcuc004 / xmdcucdocno。
     */
    public String queryXmdcucItems(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("xmdcucdocno AS xmdddocno");
            SELECT("xmdcucseq AS xmddseq");
            SELECT("xmdcuc001 AS xmdd001");
            // 2026-12-06：xmdcuc005 已改存「计算后展开行数」(NUMBER(5,0))，不能再当主件品号读出来；
            // 采购件成本中心需要的 parentItem 由前端计算请求透传，不从预测表取该列。
            SELECT("xmdcuc004 AS xmdd005");
            SELECT("xmdcuc004 AS xmdd014");
            SELECT("TO_CHAR(xmdcuc002, 'YYYY-MM-DD') AS xmdd011");
            FROM("xmdcuc_t");
            WHERE("xmdcucent = #{ent}");
            WHERE("xmdcucsite = #{site}");
            WHERE("xmdcuc004 > 0");
            Object docNo = params.get("xmdcucdocno");
            if (docNo != null && !String.valueOf(docNo).trim().isEmpty()) {
                WHERE("xmdcucdocno = #{xmdcucdocno}");
            }
            Object seq = params.get("xmdcucseq");
            if (seq != null && !String.valueOf(seq).trim().isEmpty()) {
                // 项次是 NUMBER：显式 TO_NUMBER，别让字符串参数隐式转换把索引弄失效
                WHERE("xmdcucseq = TO_NUMBER(#{xmdcucseq})");
            }
            Object itemNo = params.get("xmdcuc001");
            if (itemNo != null && !String.valueOf(itemNo).trim().isEmpty()) {
                WHERE("xmdcuc001 = #{xmdcuc001}");
            }
            // 2026-12-07：xmdcuc_t 主键第 4 列是预计交货日；同项次不同交货日是不同预测行，
            // 必须按交货日收窄，否则点 2027-01-01 的行会取到 2027-07-01 的数量/交期。
            Object shipDate = params.get("xmdcuc002");
            if (shipDate != null && !String.valueOf(shipDate).trim().isEmpty()) {
                WHERE("xmdcuc002 = TO_DATE(#{xmdcuc002}, 'YYYY-MM-DD')");
            }
            ORDER_BY("xmdcuc003, xmdcucseq");
        }}.toString();
    }

    /**
     * 2026-12-08 销售预测后台非合并批量展开专用：按勾选的 (项次,品号,预计交货日) 精确取根节点。
     * 与 queryXmdcucItems 的列映射完全一致；区别是不会把同单号未勾选行带进来，
     * 避免「整单批量展开」偷改后台提交范围。调用方按 500 键分批，避免 OR 链过长。
     */
    public String queryXmdcucItemsByKeys(final Map<String, Object> params) {
        Object rawKeys = params.get("forecastKeys");
        java.util.List<?> keys = (rawKeys instanceof java.util.List) ? (java.util.List<?>) rawKeys
                : java.util.Collections.emptyList();
        String cols = "SELECT xmdcucdocno AS xmdddocno, xmdcucseq AS xmddseq, xmdcuc001 AS xmdd001, "
                + "xmdcuc004 AS xmdd005, xmdcuc004 AS xmdd014, "
                + "TO_CHAR(xmdcuc002, 'YYYY-MM-DD') AS xmdd011 FROM xmdcuc_t WHERE 1 = 0";
        if (keys.isEmpty()) return cols;

        StringBuilder sb = new StringBuilder();
        sb.append("SELECT xmdcucdocno AS xmdddocno, xmdcucseq AS xmddseq, xmdcuc001 AS xmdd001, ");
        sb.append("xmdcuc004 AS xmdd005, xmdcuc004 AS xmdd014, ");
        sb.append("TO_CHAR(xmdcuc002, 'YYYY-MM-DD') AS xmdd011 ");
        sb.append("FROM xmdcuc_t WHERE xmdcucent = #{ent} AND xmdcucsite = #{site} ");
        Object docNo = params.get("xmdcucdocno");
        if (docNo != null && !String.valueOf(docNo).trim().isEmpty()) {
            sb.append("AND xmdcucdocno = #{xmdcucdocno} ");
        }
        sb.append("AND xmdcuc004 > 0 AND (");
        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) sb.append(" OR ");
            sb.append("(xmdcucseq = TO_NUMBER(#{forecastKeys[").append(i).append("].seq}) ");
            sb.append("AND xmdcuc001 = #{forecastKeys[").append(i).append("].item} ");
            sb.append("AND xmdcuc002 = TO_DATE(#{forecastKeys[").append(i).append("].shipDate}, 'YYYY-MM-DD'))");
        }
        sb.append(")");
        return sb.toString();
    }

    /**
     * 查询指定主件的下阶 BOM 子件（默认取 bmaa002 最小的生效版本）
     * 参数：ent(必填)、site(必填)、itemNo(必填，即 bmaa001)
     */
    public String queryBomChildren(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("a.bmaa001 AS bmba001");
            SELECT("m.bmba002, m.bmba003, m.bmba004, m.bmba005, m.bmba009, m.bmba010, m.bmba011, m.bmba012");
            SELECT("b.bmbb011");
            // 关联品号基本资料 imaf_t，取出补货策略 imaf013（1=采购/2=自制/...）
            SELECT("f.imaf013 AS imaf013");
            // 关联品号主档 imaa_t，取出虚拟件标志 imaa004（'X' = 虚拟件）
            SELECT("v.imaa004 AS imaa004");
            // 2026-12-07：右表新增「单位」列取品号主档 imaa006（基本单位），与 BOM 用量单位 bmba010 区分
            SELECT("v.imaa006 AS unit");
            // 关联品号描述 imaal_t，取出品名/规格（按语言）
            SELECT("al.imaal003 AS imaal003");
            SELECT("al.imaal004 AS imaal004");
            // 关联物料基础信息 imae_t，取出默认成本中心 imae035
            SELECT("ie.imae035 AS imae035");
            // 关联成本中心多语言表 ooefl_t（别名 t2），取出默认成本中心名（字段名 imae035Name，避免与工单成本中心名 ooefl003 冲突）
            SELECT("t2.ooefl003 AS imae035Name");
            FROM("bmaa_t a");
            INNER_JOIN("bmba_t m ON m.bmbaent = a.bmaaent AND m.bmbasite = a.bmaasite AND m.bmba001 = a.bmaa001 AND m.bmba002 = a.bmaa002");
            LEFT_OUTER_JOIN("bmbb_t b ON b.bmbbent = a.bmaaent AND b.bmbbsite = a.bmaasite " +
                    "AND b.bmbb001 = m.bmba001 AND b.bmbb002 = m.bmba002 AND b.bmbb003 = m.bmba003 " +
                    "AND b.bmbb004 = m.bmba004 AND b.bmbb005 = m.bmba005");
            LEFT_OUTER_JOIN("imaf_t f ON f.imafent = #{ent} AND f.imafsite = #{site} AND f.imaf001 = m.bmba003");
            // 关联品号主档 imaa_t，取虚拟件标志 imaa004（'X' = 虚拟件，仅编号无实物）
            LEFT_OUTER_JOIN("imaa_t v ON v.imaaent = #{ent} AND v.imaa001 = m.bmba003");
            // 关联品号描述多语言表（按语言 lang 取品名/规格）
            LEFT_OUTER_JOIN("imaal_t al ON al.imaalent = #{ent} AND al.imaal002 = #{lang} AND al.imaal001 = m.bmba003");
            // 关联物料基础信息 imae_t（默认成本中心），imae001 = 元件品号 bmba003
            LEFT_OUTER_JOIN("imae_t ie ON ie.imaeent = #{ent} AND ie.imaesite = #{site} AND ie.imae001 = m.bmba003");
            // 关联成本中心多语言表 ooefl_t（别名 t2），按 lang 取成本中心名
            LEFT_OUTER_JOIN("ooefl_t t2 ON t2.ooeflent = #{ent} AND t2.ooefl001 = ie.imae035 AND t2.ooefl002 = #{lang}");
            WHERE("a.bmaaent = #{ent}");
            WHERE("a.bmaasite = #{site}");
            WHERE("a.bmaa001 = #{itemNo}");
            WHERE("a.bmaastus = 'Y'");
            WHERE("a.bmaa002 = (SELECT MIN(bmaa002) FROM bmaa_t WHERE bmaaent = #{ent} AND bmaasite = #{site} AND bmaa001 = #{itemNo} AND bmaastus = 'Y')");
            // 过滤已失效的 BOM 单身：bmba006（失效日期）必须为 NULL
            WHERE("m.bmba006 IS NULL");
            // 补货策略过滤：仅当传入 imaf013='2'（自制件）时返回自制件子件；
            // 自制件含 imaf013='2' 与 imaf013='3' 两类，故条件为 IN ('2','3')；其余情况展开返回所有。
            // 虚拟件（imaa004='X'）不受此限制：虚拟件只是编号、通常无补货策略，
            // 若被过滤掉会导致其下阶子件整条链路丢失，故此处放行，由 Java 侧决定是否隐藏。
            Object imaf013 = params.get("imaf013");
            if (imaf013 != null && "2".equals(String.valueOf(imaf013).trim())) {
                WHERE("(f.imaf013 IN ('2', '3') OR NVL(v.imaa004, ' ') = 'X')");
            }
            ORDER_BY("m.bmba009");
        }}.toString();
    }

    /**
     * 产成品外购物料价格穿透：查询指定主件的下阶 BOM 子件（取默认生效版本，bmaa002 最小）。
     * 与 queryBomChildren 区别：不关联工单 sfaa_t / 请购单 pmdb_t，
     * 但额外按「上阶品号(=bmba001)」关联 imae_t(默认成本中心)/imaa_t(产品分类码)/rtaxl_t(分类名)/ooefl_t(成本中心名)，
     * 并按上阶品号、元件品号各自关联 imaal_t 取品名规格。返回供前端明细表 13 列：
     *   bmba001(主件品号), parentName(主件品名), parentSpec(主件规格), bmba009(项序),
     *   bmba003(元件品号), childName(元件品名), childSpec(元件规格), bmba003raw(=bmba003), bmba011(BOM用量),
     *   imae035(所在成本中心), costCenterName(成本中心名称), imaa009(产品分类码), productClassName(产品分类名)
     */
    public String queryProductBomChildren(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("a.bmaa001 AS bmba001");
            SELECT("alp.imaal003 AS parentName");
            SELECT("alp.imaal004 AS parentSpec");
            SELECT("m.bmba009 AS bmba009");
            SELECT("m.bmba003 AS bmba003");
            SELECT("alc.imaal003 AS childName");
            SELECT("alc.imaal004 AS childSpec");
            SELECT("m.bmba003 AS bmba003raw");
            SELECT("m.bmba011 AS bmba011");
            SELECT("m.bmba012 AS bmba012");
            // 上阶品号(bmba001)的默认成本中心 + 名称
            SELECT("ie.imae035 AS imae035");
            SELECT("o.ooefl003 AS costCenterName");
            // 上阶品号(bmba001)的产品分类码 + 分类名
            SELECT("ia.imaa009 AS imaa009");
            SELECT("rx.rtaxl003 AS productClassName");
            // 补货策略（采购件不再下展）
            SELECT("f.imaf013 AS imaf013");
            FROM("bmaa_t a");
            INNER_JOIN("bmba_t m ON m.bmbaent = a.bmaaent AND m.bmbasite = a.bmaasite AND m.bmba001 = a.bmaa001 AND m.bmba002 = a.bmaa002");
            // 损耗 bmbb_t（用于与 queryOrderBom 一致的 BOM用量 计算）
            LEFT_OUTER_JOIN("bmbb_t b ON b.bmbbent = a.bmaaent AND b.bmbbsite = a.bmaasite " +
                    "AND b.bmbb001 = m.bmba001 AND b.bmbb002 = m.bmba002 AND b.bmbb003 = m.bmba003 " +
                    "AND b.bmbb004 = m.bmba004 AND b.bmbb005 = m.bmba005");
            // 上阶品名/规格
            LEFT_OUTER_JOIN("imaal_t alp ON alp.imaalent = #{ent} AND alp.imaal002 = #{lang} AND alp.imaal001 = a.bmaa001");
            // 元件品名/规格
            LEFT_OUTER_JOIN("imaal_t alc ON alc.imaalent = #{ent} AND alc.imaal002 = #{lang} AND alc.imaal001 = m.bmba003");
            // 上阶默认成本中心 imae_t(imae001=上阶品号 bmba001)
            LEFT_OUTER_JOIN("imae_t ie ON ie.imaeent = #{ent} AND ie.imaesite = #{site} AND ie.imae001 = a.bmaa001");
            // 成本中心名称 ooefl_t(ooefl001=imae035, ooefl002=lang)
            LEFT_OUTER_JOIN("ooefl_t o ON o.ooeflent = #{ent} AND o.ooefl001 = ie.imae035 AND o.ooefl002 = #{lang}");
            // 上阶产品分类码 imaa_t(imaa001=上阶品号 bmba001)
            LEFT_OUTER_JOIN("imaa_t ia ON ia.imaaent = #{ent} AND ia.imaa001 = a.bmaa001");
            // 产品分类名 rtaxl_t(rtaxl001=imaa009, rtaxl002=lang)
            LEFT_OUTER_JOIN("rtaxl_t rx ON rx.rtaxlent = #{ent} AND rx.rtaxl001 = ia.imaa009 AND rx.rtaxl002 = #{lang}");
            // 补货策略
            LEFT_OUTER_JOIN("imaf_t f ON f.imafent = #{ent} AND f.imafsite = #{site} AND f.imaf001 = m.bmba003");
            WHERE("a.bmaaent = #{ent}");
            WHERE("a.bmaasite = #{site}");
            WHERE("a.bmaa001 = #{itemNo}");
            WHERE("a.bmaastus = 'Y'");
            WHERE("a.bmaa002 = (SELECT MIN(bmaa002) FROM bmaa_t WHERE bmaaent = #{ent} AND bmaasite = #{site} AND bmaa001 = #{itemNo} AND bmaastus = 'Y')");
            WHERE("m.bmba006 IS NULL");
            ORDER_BY("m.bmba009");
        }}.toString();
    }

    /**
     * 产成品外购物料价格穿透：根节点（主件品号本身）的 13 列扩展信息（上阶=自身）。
     */
    public String queryProductItemInfo(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("a.imaal003 AS parentName");
            SELECT("a.imaal004 AS parentSpec");
            SELECT("ie.imae035 AS imae035");
            SELECT("o.ooefl003 AS costCenterName");
            SELECT("ia.imaa009 AS imaa009");
            SELECT("rx.rtaxl003 AS productClassName");
            FROM("imaal_t a");
            LEFT_OUTER_JOIN("imae_t ie ON ie.imaeent = #{ent} AND ie.imaesite = #{site} AND ie.imae001 = a.imaal001");
            LEFT_OUTER_JOIN("ooefl_t o ON o.ooeflent = #{ent} AND o.ooefl001 = ie.imae035 AND o.ooefl002 = #{lang}");
            LEFT_OUTER_JOIN("imaa_t ia ON ia.imaaent = #{ent} AND ia.imaa001 = a.imaal001");
            LEFT_OUTER_JOIN("rtaxl_t rx ON rx.rtaxlent = #{ent} AND rx.rtaxl001 = ia.imaa009 AND rx.rtaxl002 = #{lang}");
            WHERE("a.imaalent = #{ent}");
            WHERE("a.imaal002 = #{lang}");
            WHERE("a.imaal001 = #{itemNo}");
        }}.toString();
    }

    /**
     * 产成品外购物料价格穿透：按录入年月(过账日期 pmds001)统计各元件料号的采购入库数量/含税金额/单价。
     * 数据源：pmdt_t(采购入库单身) LEFT JOIN pmds_t(采购入库单头, pmdsstus='S' 已过账)。
     * itemNos 为空时按年月聚合全部；一般传入 BOM 展开得到的元件料号列表，按 元件料号(pmdt006)+年+月 聚合。
     * 返回列：itemNo(pmdt006), inboundQty(SUM(pmdt020)), inboundAmount(SUM(pmdt039)),
     *        inboundPrice(ROUND(含税金额/数量,4)), maxPrice(MAX(pmdt036)), minPrice(MIN(pmdt036))
     */
    public String queryPurchaseInbound(final Map<String, Object> params) {
        String ent = (String) params.get("ent");
        String site = (String) params.get("site");
        String year = (String) params.get("year");
        String month = (String) params.get("month");
        @SuppressWarnings("unchecked")
        List<String> itemNos = (List<String>) params.get("itemNos");

        StringBuilder inSb = new StringBuilder();
        if (itemNos != null) {
            for (String it : itemNos) {
                if (it == null) continue;
                if (inSb.length() > 0) inSb.append(", ");
                inSb.append("'").append(it.replace("'", "''")).append("'");
            }
        }

        StringBuilder sql = new StringBuilder();
        sql.append("SELECT pmdt006 itemNo, ");
        sql.append("SUM(pmdt020) inboundQty, ");
        sql.append("SUM(pmdt039) inboundAmount, ");
        sql.append("ROUND(SUM(pmdt039) / NULLIF(SUM(pmdt020), 0), 4) inboundPrice, ");
        sql.append("MAX(pmdt036) maxPrice, ");
        sql.append("MIN(pmdt036) minPrice, ");
        sql.append("EXTRACT(YEAR FROM pmds001) y, EXTRACT(MONTH FROM pmds001) m ");
        sql.append("FROM pmdt_t ");
        sql.append("LEFT JOIN pmds_t ON pmdsent = pmdtent AND pmdsdocno = pmdtdocno ");
        sql.append("WHERE pmdtent = ").append(ent);
        sql.append(" AND pmdtsite = '").append(site).append("'");
        sql.append(" AND pmdsstus = 'S'");
        if (inSb.length() > 0) {
            sql.append(" AND pmdt006 IN (").append(inSb).append(")");
        }
        if (year != null && !year.isEmpty()) {
            sql.append(" AND EXTRACT(YEAR FROM pmds001) = '").append(year).append("'");
        }
        if (month != null && !month.isEmpty()) {
            sql.append(" AND EXTRACT(MONTH FROM pmds001) = '").append(month).append("'");
        }
        sql.append(" GROUP BY pmdt006, EXTRACT(YEAR FROM pmds001), EXTRACT(MONTH FROM pmds001)");
        return sql.toString();
    }

    /**
     * 产成品外购物料价格穿透：上年度平均采购单价（含税）。
     * 取查询年度的上一年（year 参数已为上一年），按 元件料号(pmdt006) 聚合全年，
     * 单价 = ROUND(SUM(pmdt039)/NULLIF(SUM(pmdt020),0), 4)。
     */
    public String queryLastYearPurchasePrice(final Map<String, Object> params) {
        String ent = (String) params.get("ent");
        String site = (String) params.get("site");
        String year = (String) params.get("year");
        @SuppressWarnings("unchecked")
        List<String> itemNos = (List<String>) params.get("itemNos");

        StringBuilder inSb = new StringBuilder();
        if (itemNos != null) {
            for (String it : itemNos) {
                if (it == null) continue;
                if (inSb.length() > 0) inSb.append(", ");
                inSb.append("'").append(it.replace("'", "''")).append("'");
            }
        }

        StringBuilder sql = new StringBuilder();
        sql.append("SELECT pmdt006 itemNo, ");
        sql.append("ROUND(SUM(pmdt039) / NULLIF(SUM(pmdt020), 0), 4) lastYearAvgPrice ");
        sql.append("FROM pmdt_t ");
        sql.append("LEFT JOIN pmds_t ON pmdsent = pmdtent AND pmdsdocno = pmdtdocno ");
        sql.append("WHERE pmdtent = ").append(ent);
        sql.append(" AND pmdtsite = '").append(site).append("'");
        sql.append(" AND pmdsstus = 'S'");
        if (inSb.length() > 0) {
            sql.append(" AND pmdt006 IN (").append(inSb).append(")");
        }
        if (year != null && !year.isEmpty()) {
            sql.append(" AND EXTRACT(YEAR FROM pmds001) = '").append(year).append("'");
        }
        sql.append(" GROUP BY pmdt006, EXTRACT(YEAR FROM pmds001)");
        return sql.toString();
    }

    /**
     * 产成品外购物料价格穿透：当期对账单均价（发票单价）。
     * apba_t(对账单身) LEFT JOIN apbb_t(对账单头) ON apbbent=apbaent AND apbbdocno=apbadocno，
     * 按 品号(apba007) + 查询年 + 查询月 聚合，发票单价 = ROUND(SUM(apba115)/NULLIF(SUM(apba010),0), 4)。
     */
    public String queryStatementInvoicePrice(final Map<String, Object> params) {
        String ent = (String) params.get("ent");
        String site = (String) params.get("site");
        String year = (String) params.get("year");
        String month = (String) params.get("month");
        @SuppressWarnings("unchecked")
        List<String> itemNos = (List<String>) params.get("itemNos");

        StringBuilder inSb = new StringBuilder();
        if (itemNos != null) {
            for (String it : itemNos) {
                if (it == null) continue;
                if (inSb.length() > 0) inSb.append(", ");
                inSb.append("'").append(it.replace("'", "''")).append("'");
            }
        }

        StringBuilder sql = new StringBuilder();
        sql.append("SELECT apba007 itemNo, ");
        sql.append("ROUND(SUM(apba115) / NULLIF(SUM(apba010), 0), 4) invoicePrice ");
        sql.append("FROM apba_t ");
        sql.append("LEFT JOIN apbb_t ON apbbent = apbaent AND apbbdocno = apbadocno ");
        sql.append("WHERE apbaent = ").append(ent);
        sql.append(" AND apbbcomp = '").append(site).append("'");
        if (inSb.length() > 0) {
            sql.append(" AND apba007 IN (").append(inSb).append(")");
        }
        if (year != null && !year.isEmpty()) {
            sql.append(" AND EXTRACT(YEAR FROM apbbdocdt) = '").append(year).append("'");
        }
        if (month != null && !month.isEmpty()) {
            sql.append(" AND EXTRACT(MONTH FROM apbbdocdt) = '").append(month).append("'");
        }
        sql.append(" GROUP BY apba007, EXTRACT(YEAR FROM apbbdocdt), EXTRACT(MONTH FROM apbbdocdt)");
        return sql.toString();
    }

    /**
     * 批量版 queryItemCostCenter：按多个品号一次查 imae_t 默认成本中心 + ooefl_t 成本中心名。
     * 参数（Map）：ent/site/lang/items(品号 List)；返回：itemNo/imae035/imae035Name
     */
    public String queryItemCostCenterBatch(final Map<String, Object> params) {
        Object rawItems = params.get("items");
        java.util.List<?> items = (rawItems instanceof java.util.List) ? (java.util.List<?>) rawItems : java.util.Collections.emptyList();
        if (items.isEmpty()) {
            return "SELECT NULL AS itemNo, NULL AS imae035, NULL AS imae035Name FROM dual WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT e.imae001 AS itemNo, e.imae035 AS imae035, d.ooefl003 AS imae035Name ");
        sb.append("FROM imae_t e ");
        sb.append("LEFT JOIN ooefl_t d ON d.ooeflent = e.imaeent AND d.ooefl001 = e.imae035 AND d.ooefl002 = #{lang} ");
        sb.append("WHERE e.imaeent = #{ent} AND e.imaesite = #{site} AND e.imae001 IN (");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("#{items[").append(i).append("]}");
        }
        sb.append(")");
        return sb.toString();
    }
}
