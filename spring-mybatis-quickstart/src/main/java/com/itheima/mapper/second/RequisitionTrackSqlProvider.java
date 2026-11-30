package com.itheima.mapper.second;

import java.util.Map;

/**
 * 物料请购追踪 SQL 构造器（dsdata 数据源，账套 ent / 据点 site / 语言 lang 由调用方传入）。
 *
 * Part 一「请购物料清单」按数据来源拆成两条独立 SQL，由 Java 侧合并（不再单条 UNION ALL）：
 *   queryRequisitionTrackingMain —— 分支一：请购单来源（pmdb_t → pmdp_t 采购单）
 *   queryRequisitionTrackingSub  —— 分支二：委外工单来源（sfaa_t → pmdp_t，pmdp003=工单号）
 * 原因：单条 UNION ALL 使优化器无法按分支选择最优计划（百万级表被整体物化），
 * 拆分后每条 SQL 各自走「索引顺序驱动 + ROWNUM 提前截断」的快计划。
 * 「只看未交」时统一按 采购未交量>0 过滤（分批采购数<=已收货数量的行不查看）；
 * 分支一在 openSplit=on 时再由 Controller 按 openBranch=req/po 拆成两个互斥 SQL
 * （已请未转量>0 ／ 其余），仅用于 A/B 复测，两个分支都同样要求 采购未交量>0。
 * 各 SQL 均以 ROWNUM<=rowLimit 截断，Java 侧合并后交给前端按状态排序。
 *
 * 分支二字段对齐（委外采购 pmdl005=2/5 无请购来源，其 pmdp003=委外工单号 sfaadocno，sfaa057='2'）：
 *   来源单号=sfaa022||'-'||sfaa023(来源订单-序号)  请购单号列=工单号(sfaadocno)  请购号=空(工单无此项)
 *   审核日期=sfaa019(开工日)  需求日期=sfaa020(完工日)  请购需求数量=sfaa012(生产数量)
 *   请购物料=sfaa010(委外加工品号)  行状态=空  已请未转量=0(无请购环节)  计划员=ooag_t(sfaa002)
 *
 * 关键取数（与用户给定 SQL 一致）：
 *   pmdt_t（收货第2单身）：pmdt020=收货数量、pmdt001=采购单、pmdt002=采购单序号、pmdtent/pmdtdocno 关联单头
 *   pmds_t（收货单头档）：pmds000='1'/'8' 收货单；pmdsdocdt=收货日期
 *   「收货数量(pmdt020)」「最后一次收货日期」由 recvagg 派生表（按 采购单+采购序号 聚合 pmdt_t）提供，
 *   避免逐行相关子查询导致的 N× 扫描。
 */
public class RequisitionTrackSqlProvider {

    /**
     * 采购未交量口径：分批采购数(pmdo006) - 已收货数量(pmdo015) + 验退(pmdo016) + 在途(pmdo017)，
     * 仅在采购单已确认(pmdlstus='Y')且未结案(pmdn045='1')时生效。
     * 「只看未交数量>0」的筛选与页面「采购未交量」列共用此表达式，避免两处口径漂移。
     */
    private static final String OPEN_QTY_EXPR =
        "CASE WHEN pmdlstus = 'Y' AND pmdn045 = '1' "
      + "THEN NVL(pmdo006, 0) - NVL(pmdo015, 0) + NVL(pmdo016, 0) + NVL(pmdo017, 0) ELSE 0 END";

    /** 行数上限（防止全量返回拖垮浏览器）；最大不超过 10000 */
    private static int parseRowLimit(final Map<String, Object> params) {
        int rowLimit = 500;
        Object rl = params.get("rowLimit");
        if (rl != null) {
            try {
                int v = Integer.parseInt(String.valueOf(rl).trim());
                if (v > 0) rowLimit = Math.min(v, 10000);
            } catch (Exception ignore) {}
        }
        return rowLimit;
    }

    /** 布尔参数解析（true/1/Y），默认 def */
    private static boolean flag(final Map<String, Object> params, String key, boolean def) {
        Object v = params.get(key);
        if (v == null) return def;
        String s = String.valueOf(v).trim();
        return "true".equalsIgnoreCase(s) || "1".equals(s) || "Y".equalsIgnoreCase(s);
    }

    /** 收货聚合派生表 recvagg：按 (账套, 采购单, 采购序号) 聚合实收数量与最后收货日期；entAlias 为驱动表账套列名 */
    private static void appendRecvagg(StringBuilder sb, String entAlias) {
        sb.append("LEFT JOIN (\n");
        // 口径与已收货数量(pmdo015)一致：限有效收货单(pmds000 1/8，pmdt_t 里还混有入库单 6/12) + 精确到采购项序(pmdt003)
        sb.append("    SELECT t.pmdtent AS rent, t.pmdt001 AS rpo, t.pmdt002 AS rseq, t.pmdt003 AS rseq1,\n");
        sb.append("           NVL(SUM(t.pmdt020), 0) AS rsum,\n");
        sb.append("           MAX(TO_CHAR(s.pmdsdocdt, 'YYYY-MM-DD')) AS rdate\n");
        sb.append("    FROM pmdt_t t\n");
        sb.append("    JOIN pmds_t s ON s.pmdsent = t.pmdtent AND s.pmdsdocno = t.pmdtdocno AND s.pmds000 IN ('1', '8')\n");
        sb.append("    WHERE t.pmdtent = #{ent}\n");
        sb.append("    GROUP BY t.pmdtent, t.pmdt001, t.pmdt002, t.pmdt003\n");
        sb.append(") recvagg ON recvagg.rent = ").append(entAlias)
          .append(" AND recvagg.rpo = pmdpdocno AND recvagg.rseq = pmdpseq AND recvagg.rseq1 = pmdpseq1\n");
    }

    /**
     * 分支一：请购单来源（pmdb_t 请购单身 → pmdp_t 采购单第4身）。
     * 主表 pmdb_t，关联请购单头(pmda_t)、品号描述(imaal_t)、计划员(ooag_t c)、
     * 采购单头(pmdl_t)、供应商描述(pmaal_t)、采购员(ooag_t d)、采购收货单身(pmdo_t)、采购收货(pmdn_t)。
     */
    public String queryRequisitionTrackingMain(final Map<String, Object> params) {
        int rowLimit = parseRowLimit(params);
        boolean onlyOpenQty = flag(params, "onlyOpenQty", true);
        // 不看已结案的请购单（默认 true）：行状态 pmdb032 结案码 2=正常结案 3=长结 4=短结
        boolean excludeClosed = flag(params, "excludeClosed", true);
        // 不看未转采购的请购单（默认 true）
        boolean excludeNotTransferred = flag(params, "excludeNotTransferred", true);
        // openSplit=on 时由 Controller 拆成两个互斥 SQL（仅 A/B 复测用）：
        //   req = 已请未转量>0；po = 其余（<=0/为空），两者都要求 采购未交量>0。
        // 不传 openBranch 时走单条 SQL，口径同样是 采购未交量>0。
        String openBranch = params.get("openBranch") == null ? "" : String.valueOf(params.get("openBranch")).trim();
        // 执行计划模式（Controller 按筛选条件决定，实测各自最优）：
        //   nl    = 请购单身索引驱动（有料号/请购单号，或无条件时）
        //   buyer = 采购员驱动（有采购员且无料号/请购单号时；依赖 pmdl_t(pmdlent,pmdl002) 索引，
        //           从 ooag 按姓名定位 1 人 → pmdl(员工号) → pmdp(采购单) → pmdb(请购行) 反查）
        //   auto  = 交给优化器（供应商/日期等其余筛选）
        String planMode = params.get("planMode") == null ? "nl" : String.valueOf(params.get("planMode")).trim();
        boolean useNl = "nl".equals(planMode) || "nlDesc".equals(planMode) || "buyer".equals(planMode);

        StringBuilder sb = new StringBuilder();
        if ("nl".equals(planMode) || "nlDesc".equals(planMode)) {
            // 强制「索引驱动 + 嵌套循环 + ROWNUM 提前截断」：
            //   LEADING+INDEX(PMDB_PK)：按 (ent,docno,seq) 索引序扫描请购单身；
            //   nlDesc：倒序扫描（从最新单号开始）。勾选「不看未转采购」时，
            //   正序会跳过海量 pmdb049=0 的历史行才凑满 rowLimit（实测 10.5s），倒序可让已转采行优先命中。
            //   USE_NL：各关联表按主键/来源索引逐行探测（pmdp 用 PMDP_N2(ent,pmdp003)）；
            //   收货聚合改为按行标量子查询（走 PMDT_N(ent,pmdt001,pmdt002) 索引），只对输出行求值；
            //   ROWNUM<=N 直接内联在 WHERE 中（无外层包装、无 ORDER BY），凑满 N 行立即停止扫描。
            //   前端拿到结果后会按 状态/延误天数 重排，SQL 内排序无必要。
            //   （无提示时优化器对 4 张百万级表做全量 hash join，实测 ~20s）
            sb.append("SELECT /*+ LEADING(pmdb_t) ")
              .append("nlDesc".equals(planMode) ? "INDEX_DESC(pmdb_t PMDB_PK) " : "INDEX(pmdb_t PMDB_PK) ")
              .append("USE_NL(pmdp_t) USE_NL(pmdl_t) USE_NL(pmdo_t) USE_NL(pmdn_t) USE_NL(pmda_t) USE_NL(imaal_t) USE_NL(c) USE_NL(d) USE_NL(pmaal_t) */\n");
        } else if ("buyer".equals(planMode)) {
            // 采购员驱动：WHERE d.ooag011=? 已把 LEFT JOIN 的 d 退化为内连接，允许以 d 为驱动表；
            // d(1行) → pmdl(pmdlent+pmdl002) → pmdp(主键 ent+docno) → pmdb(主键 ent+docno+seq) → 其余按索引探测
            sb.append("SELECT /*+ LEADING(d) USE_NL(pmdl_t) USE_NL(pmdp_t) USE_NL(pmdb_t) USE_NL(pmda_t) ")
              .append("USE_NL(pmdo_t) USE_NL(pmdn_t) USE_NL(imaal_t) USE_NL(c) USE_NL(pmaal_t) */\n");
        } else {
            sb.append("SELECT\n");
        }
        sb.append("       pmdb050 AS 来源单号,\n");
        sb.append("       TO_CHAR(pmdacnfdt, 'YYYY-MM-DD') AS 审核日期,\n");
        sb.append("       pmda022 AS 请购单备注,\n");
        sb.append("       pmdbdocno AS 请购单号,\n");
        sb.append("       pmdbseq AS 请购号,\n");
        sb.append("       pmdb004 AS 请购物料,\n");
        sb.append("       imaal003 AS 品名,\n");
        sb.append("       imaal004 AS 规格,\n");
        sb.append("       c.ooag011 AS 计划员,\n");
        sb.append("       TO_CHAR(pmdb030, 'YYYY-MM-DD') AS 需求日期,\n");
        sb.append("       NVL(chg.chg_cnt, 0) AS 需求变更次数,\n");
        sb.append("       TO_CHAR(chg.chg_time, 'YYYY-MM-DD HH24:MI:SS') AS 最后变更需求时间,\n");
        sb.append("       pmdb032 AS 行状态,\n");
        sb.append("       pmdpdocno AS 采购单号,\n");
        sb.append("       TO_CHAR(pmdldocdt, 'YYYY-MM-DD') AS 采购日期,\n");
        sb.append("       pmdpseq AS 采购序号,\n");
        sb.append("       pmdpseq1 AS 采购项序,\n");
        sb.append("       d.ooag011 AS 采购员,\n");
        sb.append("       pmdl004 AS 供应商,\n");
        sb.append("       pmaal004 AS 供应商名称,\n");
        sb.append("       pmdnud002 AS 采购回复备注,\n");
        sb.append("       pmdb006 AS 请购需求数量,\n");
        sb.append("       pmdo005 AS 采购数量,\n");
        sb.append("       pmdo006 AS 分批采购数,\n");
        sb.append("       pmdo015 AS 已收货数量,\n");
        sb.append("       pmdo016 AS 验退数量,\n");
        sb.append("       NVL(pmdo019, 0) AS \"pmdo019\",\n");
        sb.append("       (NVL(pmdo015, 0) - NVL(pmdo019, 0)) AS \"stockin_n\",\n");
        sb.append("       (pmdb006 - NVL(pmdb049, 0)) AS 已请未转量,\n");
        sb.append("       ").append(OPEN_QTY_EXPR).append(" AS 采购未交量,\n");
        sb.append("       NVL(pmdn045, 0) AS \"pmdn045\",\n");
        if (useNl) {
            // NL 计划：收货数量/最后收货日期用标量子查询按 PMDT_N 索引探测，仅对输出行求值。
            // 口径必须与 已收货数量(pmdo015) 一致：
            //   1) JOIN pmds_t 限 pmds000 IN ('1','8') —— pmdt_t 里还存有采购/委外入库单(pmds000 6/12)，
            //      不过滤会把「收货+对应入库」双倍计入（实测收货数量恰为已收货数量的 2 倍）；
            //   2) t.pmdt003 = pmdpseq1 —— 收货明细精确到采购项序（pmdo015 也是项序级）。
            sb.append("       NVL((SELECT /*+ NO_UNNEST */ SUM(t.pmdt020) FROM pmdt_t t JOIN pmds_t s ON s.pmdsent = t.pmdtent AND s.pmdsdocno = t.pmdtdocno AND s.pmds000 IN ('1', '8') WHERE t.pmdtent = pmdbent AND t.pmdt001 = pmdpdocno AND t.pmdt002 = pmdpseq AND t.pmdt003 = pmdpseq1), 0) AS \"pmdt020\",\n");
            sb.append("       (SELECT /*+ NO_UNNEST */ MAX(TO_CHAR(s.pmdsdocdt, 'YYYY-MM-DD')) FROM pmdt_t t JOIN pmds_t s ON s.pmdsent = t.pmdtent AND s.pmdsdocno = t.pmdtdocno AND s.pmds000 IN ('1', '8') WHERE t.pmdtent = pmdbent AND t.pmdt001 = pmdpdocno AND t.pmdt002 = pmdpseq AND t.pmdt003 = pmdpseq1) AS 最后一次收货日期\n");
        } else {
            // hash 计划：recvagg 聚合派生表只算一次，避免标量子查询被逐行求值
            sb.append("       NVL(recvagg.rsum, 0) AS \"pmdt020\",\n");
            sb.append("       recvagg.rdate AS 最后一次收货日期\n");
        }
        sb.append("FROM pmdb_t\n");
        sb.append("LEFT JOIN pmda_t ON pmdaent = pmdbent AND pmdadocno = pmdbdocno\n");
        // 需求日期(pmdb030)变更日志：按 账套+请购单号+请购序号 一次性聚合，避免对每行做标量子查询全表扫描。
        // logiucud006/007 是 VARCHAR2，pmdbseq 是 NUMBER，比较时统一转成字符串。
        sb.append("LEFT JOIN (\n");
        sb.append("    SELECT /*+ NO_MERGE */ logiucent, logiucud006, logiucud007,\n");
        sb.append("           COUNT(1) AS chg_cnt, MAX(logiuc003) AS chg_time\n");
        sb.append("    FROM logiuc_t WHERE logiucud004 = 'pmdb030'\n");
        sb.append("    GROUP BY logiucent, logiucud006, logiucud007\n");
        sb.append(") chg ON chg.logiucent = pmdbent AND chg.logiucud006 = pmdbdocno\n");
        sb.append("     AND TRIM(chg.logiucud007) = TO_CHAR(pmdbseq)\n");
        sb.append("LEFT JOIN imaal_t ON imaalent = pmdbent AND imaal002 = #{lang} AND imaal001 = pmdb004\n");
        sb.append("LEFT JOIN ooag_t c ON c.ooagent = pmdbent AND c.ooag001 = pmda002\n");
        sb.append("LEFT JOIN pmdp_t ON pmdpent = pmdbent AND pmdp003 = pmdbdocno AND pmdp004 = pmdbseq\n");
        sb.append("LEFT JOIN pmdl_t ON pmdlent = pmdbent AND pmdldocno = pmdpdocno AND pmdlstus = 'Y'\n");
        sb.append("LEFT JOIN pmaal_t ON pmaalent = pmdlent AND pmaal002 = 'zh_CN' AND pmaal001 = pmdl004\n");
        sb.append("LEFT JOIN ooag_t d ON d.ooagent = pmdbent AND d.ooag001 = pmdl002\n");
        sb.append("LEFT JOIN pmdo_t ON pmdoent = pmdbent AND pmdodocno = pmdpdocno AND pmdoseq = pmdpseq AND pmdoseq1 = pmdpseq1\n");
        sb.append("LEFT JOIN pmdn_t ON pmdnent = pmdbent AND pmdndocno = pmdpdocno AND pmdnseq = pmdpseq\n");
        if (!useNl) appendRecvagg(sb, "pmdbent");
        sb.append("WHERE pmdbent = #{ent}\n");
        sb.append("  AND pmdbsite = #{site}\n");
        appendIfPresent(sb, params, "reqNo", "pmdbdocno = #{reqNo}");
        appendIfPresent(sb, params, "itemNo", "pmdb004 LIKE '%' || #{itemNo} || '%'");
        appendIfPresent(sb, params, "poNo", "pmdpdocno = #{poNo}");
        appendIfPresent(sb, params, "buyerName", "d.ooag011 = #{buyerName}");
        appendIfPresent(sb, params, "supplierCode", "pmdl004 = #{supplierCode}");
        // 供应商名称模糊：下推到 pmaal_t 小表（供应商主档）先过滤，再 IN 回 pmdl004，
        // 避免 nl 计划对每行做 pmaal 全表 LIKE 探测（"有限"等常见后缀会拖到 12s）
        appendIfPresent(sb, params, "supplierName",
            "pmdl004 IN (SELECT pmaal001 FROM pmaal_t WHERE pmaalent = #{ent} AND pmaal002 = 'zh_CN' AND pmaal004 LIKE '%' || #{supplierName} || '%')");
        appendIfPresent(sb, params, "itemName", "imaal003 LIKE #{itemNameLike} ESCAPE '\\'");
        appendIfPresent(sb, params, "spec", "imaal004 LIKE #{specLike} ESCAPE '\\'");
        appendIfPresent(sb, params, "purchaseDateStart", "TO_CHAR(pmdldocdt, 'YYYY-MM-DD') >= #{purchaseDateStart}");
        appendIfPresent(sb, params, "purchaseDateEnd", "TO_CHAR(pmdldocdt, 'YYYY-MM-DD') <= #{purchaseDateEnd}");
        // 请购日期（与采购日期同取自 pmdl_t.pmdldocdt，两个区间同时填写时为 AND 叠加）
        appendIfPresent(sb, params, "reqDateStart", "TO_CHAR(pmdldocdt, 'YYYY-MM-DD') >= #{reqDateStart}");
        appendIfPresent(sb, params, "reqDateEnd", "TO_CHAR(pmdldocdt, 'YYYY-MM-DD') <= #{reqDateEnd}");
        // 请购需求日期（pmdb030）
        appendIfPresent(sb, params, "needDateStart", "TO_CHAR(pmdb030, 'YYYY-MM-DD') >= #{needDateStart}");
        appendIfPresent(sb, params, "needDateEnd", "TO_CHAR(pmdb030, 'YYYY-MM-DD') <= #{needDateEnd}");
        appendIfPresent(sb, params, "sourceNo", "pmdb050 = #{sourceNo}");
        if (onlyOpenQty) {
            // 2026-11-16 口径：只看未交数量>0 时，「分批采购数 <= 已收货数量」的行不查看，
            // 即结果必须满足 采购未交量>0（含验退/在途），不再让「已请未转量>0」单独把已收完的行带出来。
            // openSplit=on 时仍按已请未转量把两条 SQL 拆成互斥集合（仅 A/B 复测用），两分支口径一致。
            if ("req".equals(openBranch)) {
                sb.append("  AND (pmdb006 - NVL(pmdb049, 0)) > 0\n");
            } else if ("po".equals(openBranch)) {
                sb.append("  AND NVL(pmdb006 - NVL(pmdb049, 0), 0) <= 0\n");
            }
            sb.append("  AND ").append(OPEN_QTY_EXPR).append(" > 0\n");
        }
        if (excludeClosed) {
            sb.append("  AND (pmdb032 IS NULL OR pmdb032 NOT IN ('2', '3', '4'))\n");
        }
        if (excludeNotTransferred) {
            // 已转采购数量 pmdb049>0：未转采的请购行不显示，部分转采的仍显示
            sb.append("  AND NVL(pmdb049, 0) > 0\n");
        }
        // 凑满 rowLimit 行立即停止扫描（配合索引驱动计划）
        sb.append("  AND ROWNUM <= ").append(rowLimit);
        return sb.toString();
    }

    /**
     * 分支二：委外工单来源（sfaa_t → pmdp_t，pmdp003=sfaadocno）。
     * 委外采购(pmdl005 IN 2,5)来源于委外工单(sfaa057='2')，这类行没有请购单来源。
     * 采购/供应商/收货等列与主分支同源(pmdp/pmdl/pmdo/pmdn)。
     */
    public String queryRequisitionTrackingSub(final Map<String, Object> params) {
        int rowLimit = parseRowLimit(params);
        boolean onlyOpenQty = flag(params, "onlyOpenQty", true);
        // 不看已结案的工单（默认 true）：sfaastus C=生管结案 M=成本结案（X 作废始终排除）
        boolean excludeClosed = flag(params, "excludeClosed", true);
        // 不看未转采购的请购单（默认 true）
        boolean excludeNotTransferred = flag(params, "excludeNotTransferred", true);

        // 采购员驱动模式（与主分支一致；WHERE d.ooag011=? 使 d 可作驱动表）
        String planMode = params.get("planMode") == null ? "nl" : String.valueOf(params.get("planMode")).trim();
        boolean buyerMode = "buyer".equals(planMode);
        // 无筛选场景：从委外采购单(pmdl005 IN 2,5)驱动，走 PMDL_N(ent,pmdl005,pmdlstus) 索引，
        // 避免对 sfaa(76万)/pmdp(156万)/pmdt(294万聚合) 做全量 hash join（实测 4.9s → 目标 1s 内）
        boolean pmdlMode = "pmdl".equals(String.valueOf(params.get("subPlan")).trim());
        boolean fastMode = buyerMode || pmdlMode;

        StringBuilder sb = new StringBuilder();
        if (buyerMode) {
            sb.append("SELECT /*+ LEADING(d) USE_NL(pmdl_t) USE_NL(pmdp_t) USE_NL(sfaa_t) ")
              .append("USE_NL(imaal_t) USE_NL(k) USE_NL(pmaal_t) USE_NL(pmdo_t) USE_NL(pmdn_t) */\n");
        } else if (pmdlMode) {
            sb.append("SELECT /*+ LEADING(pmdl_t) INDEX(pmdl_t PMDL_N) USE_NL(pmdp_t) USE_NL(sfaa_t) ")
              .append("USE_NL(imaal_t) USE_NL(k) USE_NL(pmaal_t) USE_NL(d) USE_NL(pmdo_t) USE_NL(pmdn_t) */\n");
        } else {
            sb.append("SELECT /*+ FIRST_ROWS(500) */ * FROM (\n");
            sb.append("SELECT\n");
        }
        sb.append("       sfaa022 || '-' || sfaa023 AS 来源单号,\n");
        sb.append("       TO_CHAR(sfaa019, 'YYYY-MM-DD') AS 审核日期,\n");
        sb.append("       NULL AS 请购单备注,\n"); // 委外工单无请购单头(pmda_t)，补空列保持两分支列一致
        sb.append("       sfaadocno AS 请购单号,\n");
        sb.append("       NULL AS 请购号,\n");
        sb.append("       sfaa010 AS 请购物料,\n");
        sb.append("       imaal003 AS 品名,\n");
        sb.append("       imaal004 AS 规格,\n");
        sb.append("       k.ooag011 AS 计划员,\n");
        sb.append("       TO_CHAR(sfaa020, 'YYYY-MM-DD') AS 需求日期,\n");
        sb.append("       0 AS 需求变更次数,\n");
        sb.append("       NULL AS 最后变更需求时间,\n"); // 委外工单无请购单身，需求日期变更日志不适用
        sb.append("       sfaastus AS 行状态,\n");
        sb.append("       pmdpdocno AS 采购单号,\n");
        sb.append("       TO_CHAR(pmdldocdt, 'YYYY-MM-DD') AS 采购日期,\n");
        sb.append("       pmdpseq AS 采购序号,\n");
        sb.append("       pmdpseq1 AS 采购项序,\n");
        sb.append("       d.ooag011 AS 采购员,\n");
        sb.append("       pmdl004 AS 供应商,\n");
        sb.append("       pmaal004 AS 供应商名称,\n");
        sb.append("       pmdnud002 AS 采购回复备注,\n");
        sb.append("       sfaa012 AS 请购需求数量,\n");
        sb.append("       pmdo005 AS 采购数量,\n");
        sb.append("       pmdo006 AS 分批采购数,\n");
        sb.append("       pmdo015 AS 已收货数量,\n");
        sb.append("       pmdo016 AS 验退数量,\n");
        sb.append("       NVL(pmdo019, 0) AS \"pmdo019\",\n");
        sb.append("       (NVL(pmdo015, 0) - NVL(pmdo019, 0)) AS \"stockin_n\",\n");
        sb.append("       0 AS 已请未转量,\n");
        sb.append("       ").append(OPEN_QTY_EXPR).append(" AS 采购未交量,\n");
        sb.append("       NVL(pmdn045, 0) AS \"pmdn045\",\n");
        if (fastMode) {
            // 口径与已收货数量(pmdo015)一致：限有效收货单(pmds000 1/8) + 采购项序(pmdt003=pmdpseq1)
            sb.append("       NVL((SELECT /*+ NO_UNNEST */ SUM(t.pmdt020) FROM pmdt_t t JOIN pmds_t s ON s.pmdsent = t.pmdtent AND s.pmdsdocno = t.pmdtdocno AND s.pmds000 IN ('1', '8') WHERE t.pmdtent = sfaaent AND t.pmdt001 = pmdpdocno AND t.pmdt002 = pmdpseq AND t.pmdt003 = pmdpseq1), 0) AS \"pmdt020\",\n");
            sb.append("       (SELECT /*+ NO_UNNEST */ MAX(TO_CHAR(s.pmdsdocdt, 'YYYY-MM-DD')) FROM pmdt_t t JOIN pmds_t s ON s.pmdsent = t.pmdtent AND s.pmdsdocno = t.pmdtdocno AND s.pmds000 IN ('1', '8') WHERE t.pmdtent = sfaaent AND t.pmdt001 = pmdpdocno AND t.pmdt002 = pmdpseq AND t.pmdt003 = pmdpseq1) AS 最后一次收货日期\n");
        } else {
            sb.append("       NVL(recvagg.rsum, 0) AS \"pmdt020\",\n");
            sb.append("       recvagg.rdate AS 最后一次收货日期\n");
        }
        sb.append("FROM sfaa_t\n");
        sb.append("JOIN pmdp_t ON pmdpent = sfaaent AND pmdp003 = sfaadocno\n");
        sb.append("JOIN pmdl_t ON pmdlent = pmdpent AND pmdldocno = pmdpdocno AND pmdlstus = 'Y' AND pmdl005 IN ('2', '5')\n");
        sb.append("LEFT JOIN imaal_t ON imaalent = sfaaent AND imaal002 = #{lang} AND imaal001 = sfaa010\n");
        sb.append("LEFT JOIN ooag_t k ON k.ooagent = sfaaent AND k.ooag001 = sfaa002\n");
        sb.append("LEFT JOIN pmaal_t ON pmaalent = pmdlent AND pmaal002 = 'zh_CN' AND pmaal001 = pmdl004\n");
        sb.append("LEFT JOIN ooag_t d ON d.ooagent = pmdpent AND d.ooag001 = pmdl002\n");
        sb.append("LEFT JOIN pmdo_t ON pmdoent = pmdpent AND pmdodocno = pmdpdocno AND pmdoseq = pmdpseq AND pmdoseq1 = pmdpseq1\n");
        sb.append("LEFT JOIN pmdn_t ON pmdnent = pmdpent AND pmdndocno = pmdpdocno AND pmdnseq = pmdpseq\n");
        if (!fastMode) appendRecvagg(sb, "sfaaent");
        sb.append("WHERE sfaaent = #{ent}\n");
        sb.append("  AND sfaasite = #{site}\n");
        sb.append("  AND NVL(sfaastus, 'N') != 'X'\n");
        appendIfPresent(sb, params, "reqNo", "sfaadocno = #{reqNo}");
        appendIfPresent(sb, params, "itemNo", "sfaa010 LIKE '%' || #{itemNo} || '%'");
        appendIfPresent(sb, params, "poNo", "pmdpdocno = #{poNo}");
        appendIfPresent(sb, params, "buyerName", "d.ooag011 = #{buyerName}");
        appendIfPresent(sb, params, "supplierCode", "pmdl004 = #{supplierCode}");
        // 供应商名称模糊：下推到 pmaal_t 小表（供应商主档）先过滤，再 IN 回 pmdl004，
        // 避免 nl 计划对每行做 pmaal 全表 LIKE 探测（"有限"等常见后缀会拖到 12s）
        appendIfPresent(sb, params, "supplierName",
            "pmdl004 IN (SELECT pmaal001 FROM pmaal_t WHERE pmaalent = #{ent} AND pmaal002 = 'zh_CN' AND pmaal004 LIKE '%' || #{supplierName} || '%')");
        appendIfPresent(sb, params, "itemName", "imaal003 LIKE #{itemNameLike} ESCAPE '\\'");
        appendIfPresent(sb, params, "spec", "imaal004 LIKE #{specLike} ESCAPE '\\'");
        appendIfPresent(sb, params, "purchaseDateStart", "TO_CHAR(pmdldocdt, 'YYYY-MM-DD') >= #{purchaseDateStart}");
        appendIfPresent(sb, params, "purchaseDateEnd", "TO_CHAR(pmdldocdt, 'YYYY-MM-DD') <= #{purchaseDateEnd}");
        // 请购日期：委外分支按工单开单日期 sfaadocdt（主分支按请购/采购单日期 pmdldocdt）；
        // 采购日期仍按采购单日期 pmdldocdt，两者互不混淆
        appendIfPresent(sb, params, "reqDateStart", "TO_CHAR(sfaadocdt, 'YYYY-MM-DD') >= #{reqDateStart}");
        appendIfPresent(sb, params, "reqDateEnd", "TO_CHAR(sfaadocdt, 'YYYY-MM-DD') <= #{reqDateEnd}");
        // 需求日期：委外分支与显示列一致，取 sfaa020（完工日）
        appendIfPresent(sb, params, "needDateStart", "TO_CHAR(sfaa020, 'YYYY-MM-DD') >= #{needDateStart}");
        appendIfPresent(sb, params, "needDateEnd", "TO_CHAR(sfaa020, 'YYYY-MM-DD') <= #{needDateEnd}");
        appendIfPresent(sb, params, "sourceNo", "sfaa022 || '-' || sfaa023 = #{sourceNo}");
        if (onlyOpenQty) {
            // 与主分支口径一致：只看 采购未交量>0 的行，分批采购数<=已收货数量的不查看；
            // 工单未结案但采购已收完的行也不再显示（委外无请转环节，已请未转量恒为 0）
            sb.append("  AND ").append(OPEN_QTY_EXPR).append(" > 0\n");
        }
        if (excludeClosed) {
            sb.append("  AND NVL(sfaastus, 'N') NOT IN ('C', 'M')\n");
        }
        if (excludeNotTransferred) {
            // 委外工单：只保留有对应采购单的工单（pmdpdocno 非空）
            sb.append("  AND pmdpdocno IS NOT NULL\n");
        }
        if (fastMode) {
            sb.append("  AND ROWNUM <= ").append(rowLimit);
        } else {
            sb.append("ORDER BY sfaadocno, pmdpdocno, pmdpseq, pmdpseq1\n");
            sb.append(") WHERE ROWNUM <= ").append(rowLimit);
        }
        return sb.toString();
    }

    /**
     * 物料请购追踪 - 收货/检验子表：给定 采购单号(poNo)+采购序号(poSeq)，
     * 返回该采购单行下的收货明细(pmdt_t)与检验情况(qcba_t)。
     * 关联：pmdt_t(pmdt001=采购单, pmdt002=采购序号) 左接 pmdl_t/pmaal_t(供应商)、
     *       qcba_t(检验, qcba001=收货单号, qcba002=收货序号)。
     * 采购数量/料件编号 取自主表点击行的对应字段（前端注入，与 PO 行一致），此处不重复取数。
     * 返回列：收货单号/收货序号/收货数量/供应商编号/供应商名称/检验单号(qcbadocno)/
     *        待检量(qcba017-pmdt053)/送验量(qcba017)/合格量(qcba023)/批次号(pmdt018)
     */
    public String queryReceiveDetail(final Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT\n");
        sb.append("       t.pmdtdocno AS 收货单号,\n");
        sb.append("       t.pmdtseq AS 收货序号,\n");
        sb.append("       t.pmdt020 AS 收货数量,\n");
        sb.append("       l.pmdl004 AS 供应商编号,\n");
        sb.append("       a.pmaal004 AS 供应商名称,\n");
        sb.append("       q.qcbadocno AS 检验单号,\n");
        sb.append("       (NVL(q.qcba017, 0) - NVL(t.pmdt053, 0)) AS 待检量,\n");
        sb.append("       NVL(q.qcba017, 0) AS 送验量,\n");
        sb.append("       NVL(q.qcba023, 0) AS 合格量,\n");
        sb.append("       NVL(q.qcba027, 0) AS 检验不良,\n");
        sb.append("       TO_CHAR(q.qcba028, 'YYYY-MM-DD') AS 检验日期,\n");
        sb.append("       ROUND(NVL(q.qcba026, 0) / 60, 2) AS 检验耗时,\n");
        sb.append("       t.pmdt018 AS 批次号,\n");
        // 入库信息：同一 pmdt_t 表中 pmds000='6'采购入库 / '12'委外采购入库 的记录，
        // 通过 入库.pmdt027=收货单号、pmdt028=收货序号 关联回收货行。
        // 用一次 LEFT JOIN 聚合派生表替代原先的逐行相关子查询（避免 3×N 次全表扫，显著提速）
        sb.append("       NVL(inbagg.indocno, '') AS 入库单号,\n");
        sb.append("       NVL(inbagg.inqty, 0) AS 入库数量,\n");
        sb.append("       inbagg.indate AS 入库日期\n");
        sb.append("FROM pmdt_t t\n");
        sb.append("LEFT JOIN pmdl_t l ON l.pmdlent = t.pmdtent AND l.pmdldocno = t.pmdt001 AND l.pmdlstus = 'Y'\n");
        sb.append("LEFT JOIN pmaal_t a ON a.pmaalent = l.pmdlent AND a.pmaal002 = 'zh_CN' AND a.pmaal001 = l.pmdl004\n");
        sb.append("LEFT JOIN qcba_t q ON q.qcbaent = t.pmdtent AND q.qcba001 = t.pmdtdocno AND q.qcba002 = t.pmdtseq\n");
        // 入库聚合派生表：仅聚合「本 PO 对应收货」的入库记录(pmds000 6/12)，按 收货单号/序号 关联回收货行。
        // 入库明细的 pmdt001/pmdt002 同样指向采购单（与收货行一致），因此直接按 (ent,采购单,采购序号) 走
        // PMDT_N 索引取数；旧写法对全量 pmdt(294万行) 做 EXISTS 探测，是子表慢的主因。
        sb.append("LEFT JOIN (\n");
        sb.append("    SELECT inb.pmdtent AS rent, inb.pmdt027 AS rdoc, inb.pmdt028 AS rseq,\n");
        sb.append("           MAX(inb.pmdtdocno) AS indocno,\n");
        sb.append("           NVL(MAX(NVL(inb.pmdt020, 0)), 0) AS inqty,\n");
        sb.append("           TO_CHAR(MAX(inbH.pmds001), 'YYYY-MM-DD') AS indate\n");
        sb.append("    FROM pmdt_t inb\n");
        sb.append("    JOIN pmds_t inbH ON inbH.pmdsent = inb.pmdtent AND inbH.pmdsdocno = inb.pmdtdocno AND inbH.pmds000 IN ('6', '12')\n");
        sb.append("    WHERE inb.pmdtent = #{ent} AND inb.pmdt001 = #{poNo} AND inb.pmdt002 = #{poSeq}\n");
        sb.append("    GROUP BY inb.pmdtent, inb.pmdt027, inb.pmdt028\n");
        sb.append(") inbagg ON inbagg.rent = t.pmdtent AND inbagg.rdoc = t.pmdtdocno AND inbagg.rseq = t.pmdtseq\n");
        sb.append("WHERE t.pmdtent = #{ent} AND t.pmdt001 = #{poNo} AND t.pmdt002 = #{poSeq}\n");
        // 传入采购项序时精确到项序（主表行是项序级，避免把同序号其他项序的收货也列进来）
        Object seq1 = params.get("poSeq1");
        if (seq1 != null && !String.valueOf(seq1).trim().isEmpty()) {
            sb.append("  AND t.pmdt003 = #{poSeq1}\n");
        }
        sb.append("  AND EXISTS (SELECT 1 FROM pmds_t s WHERE s.pmdsent = t.pmdtent AND s.pmdsdocno = t.pmdtdocno AND s.pmds000 IN ('1', '8'))\n");
        sb.append("ORDER BY t.pmdtdocno, t.pmdtseq");
        return sb.toString();
    }

    private void appendIfPresent(StringBuilder sb, Map<String, Object> params, String key, String clause) {
        Object v = params.get(key);
        if (v != null && !String.valueOf(v).trim().isEmpty()) {
            sb.append("  AND ").append(clause).append("\n");
        }
    }
}
