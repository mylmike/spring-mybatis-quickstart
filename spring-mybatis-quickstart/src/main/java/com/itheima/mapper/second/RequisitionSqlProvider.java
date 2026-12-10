package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.List;
import java.util.Map;

/**
 * 物料计划排程：点「>」时，按 订单号 + 订单序号 + 品号 从请购单身(pmdb_t) 带出默认请购数据。
 *
 * pmdb050 形如 "订单号-?-订单序号"（订单号本身可能含 '-'），用 REGEXP_SUBSTR 拆分：
 *   订单号   = REGEXP_SUBSTR(pmdb050, '[^-]+', 1, 1) || '-' || REGEXP_SUBSTR(pmdb050, '[^-]+', 1, 2)
 *   订单序号 = REGEXP_SUBSTR(pmdb050, '[^-]+', 1, 3)
 *
 * 关联：
 *   - pmdp_t：采购单第4身（pmdp003=pmdbdocno 请购单号, pmdp004=pmdbseq 请购序号）
 *   - pmdo_t：已收货数量(pmdo015)，按 请购单号+序号 聚合 SUM，避免 1:N 行被放大
 *
 * 返回字段：
 *   orderno   = 重组订单号
 *   orderseq  = 订单序号
 *   itemno    = pmdb004 品号
 *   pmdocno   = pmdbdocno 请购单号
 *   pmseq     = pmdbseq 请购序号
 *   reqdate   = pmdb030 需求日期(YYYY-MM-DD)
 *   reqqty    = pmdb006 需求数量
 *   recvqty   = pmdo015 已收货数量(聚合)
 *
 * queryRequisitionByItem：物料计划排程右表「请购单号」候选列表，按 需求品号(pmdb004) 抓取系统对应请购单。
 */
public class RequisitionSqlProvider {

    public String queryRequisitionByOrder(final Map<String, Object> params) {
        final Object itemNoObj = params.get("itemNo");
        final boolean hasItemNo = itemNoObj != null && !String.valueOf(itemNoObj).trim().isEmpty();
        return new SQL() {{
            // 【性能】原先 SELECT/WHERE 用 REGEXP_SUBSTR 逐行解析 pmdb050（全表正则，无法走索引，实测单次 ~43ms）。
            // 改为 SUBSTR/INSTR 等价写法（与 QgdSqlProvider、queryRequisitionByItem 一致）：
            //   订单号（第1段||'-'||第2段） = 第 2 个 '-' 之前的整个前缀
            //   订单序号（第3段）           = 第 2、3 个 '-' 之间；无第 3 个 '-' 时取到末尾（与正则取第 3 段等价）
            // 这样 WHERE 上的订单号条件可命中函数索引 IDX_PMDB050_ORDSEQ
            SELECT("SUBSTR(p.pmdb050, 1, INSTR(p.pmdb050, '-', 1, 2) - 1) AS orderno");
            SELECT("SUBSTR(p.pmdb050, INSTR(p.pmdb050, '-', 1, 2) + 1, "
                    + "CASE WHEN INSTR(p.pmdb050, '-', 1, 3) = 0 "
                    + "     THEN LENGTH(p.pmdb050) - INSTR(p.pmdb050, '-', 1, 2) "
                    + "     ELSE INSTR(p.pmdb050, '-', 1, 3) - INSTR(p.pmdb050, '-', 1, 2) - 1 END) AS orderseq");
            SELECT("p.pmdb004 AS itemno");
            SELECT("p.pmdbdocno AS pmdocno");
            SELECT("p.pmdbseq AS pmseq");
            SELECT("TO_CHAR(p.pmdb030, 'YYYY-MM-DD') AS reqdate");
            SELECT("p.pmdb006 AS reqqty");
            // 已收货数量：相关子查询按「请购单号+序号」聚合其下所有采购单身(pmdo015)，
            // 避免 pmdb 直连 pmdp/pmdo 在 1:N(一张请购单对应多条收货记录)时把主表行放大
            SELECT("(SELECT NVL(SUM(o.pmdo015), 0) FROM pmdp_t pp "
                    + "JOIN pmdo_t o ON o.pmdoent = pp.pmdpent AND o.pmdodocno = pp.pmdpdocno "
                    + "AND o.pmdoseq = pp.pmdpseq AND o.pmdoseq1 = pp.pmdpseq1 "
                    + "WHERE pp.pmdpent = p.pmdbent AND pp.pmdp003 = p.pmdbdocno AND pp.pmdp004 = p.pmdbseq) AS recvqty");
            FROM("pmdb_t p");
            WHERE("p.pmdbent = #{ent}");
            WHERE("p.pmdbsite = #{site}");
            WHERE("SUBSTR(p.pmdb050, 1, INSTR(p.pmdb050, '-', 1, 2) - 1) = #{orderNo}");
            WHERE("SUBSTR(p.pmdb050, INSTR(p.pmdb050, '-', 1, 2) + 1, "
                    + "CASE WHEN INSTR(p.pmdb050, '-', 1, 3) = 0 "
                    + "     THEN LENGTH(p.pmdb050) - INSTR(p.pmdb050, '-', 1, 2) "
                    + "     ELSE INSTR(p.pmdb050, '-', 1, 3) - INSTR(p.pmdb050, '-', 1, 2) - 1 END) = #{orderSeq}");
            // itemNo 可选：自动计算按「订单号+订单序号」一次查回该订单项次下所有品号的请购单，
            // 再由前端按品号拆分，避免 900+ 个 key 逐个请求。
            if (hasItemNo) {
                WHERE("p.pmdb004 = #{itemNo}");
            }
        }}.toString();
    }

    /**
     * 批量版 queryRequisitionByOrder：按订单号 IN 列表一次查回这些订单下全部品号的请购单。
     * 列口径与单条版一致，但不含 recvqty（已收货数量）：
     *   原单条版 recvqty 是逐行相关子查询，批量返回数千行时等于执行数千次索引查找。
     *   改由 Controller 拿到结果后，按去重的 (请购单号,序号) 用 queryRecvQtyByKeys 批量聚合再合并，口径相同。
     * 【性能】WHERE 不再用 N 组 (订单号 AND 订单序号) OR 展开（实测 100 组会退化为全表扫，单批 7~26s），
     *   改为订单号 IN 列表，可命中函数索引 IDX_PMDB050_ORDSEQ；同一订单的其它序号行由 Controller 精确过滤。
     * 单批建议 keys ≤ 100，避免 SQL 过长与解析开销。
     * 参数：ent / site / keys(List&lt;Map&gt;，元素含 orderno / orderseq)
     */
    public String queryRequisitionByOrderBatch(final Map<String, Object> params) {
        Object raw = params.get("keys");
        List<?> keys = (raw instanceof List) ? (List<?>) raw : java.util.Collections.emptyList();
        if (keys.isEmpty()) {
            return "SELECT NULL AS orderno, NULL AS orderseq, NULL AS itemno, NULL AS pmdocno, "
                    + "NULL AS pmseq, NULL AS reqdate, 0 AS reqqty FROM dual WHERE 1 = 0";
        }
        final String orderNoExpr = "SUBSTR(p.pmdb050, 1, INSTR(p.pmdb050, '-', 1, 2) - 1)";
        final String orderSeqExpr = "SUBSTR(p.pmdb050, INSTR(p.pmdb050, '-', 1, 2) + 1, "
                + "CASE WHEN INSTR(p.pmdb050, '-', 1, 3) = 0 "
                + "     THEN LENGTH(p.pmdb050) - INSTR(p.pmdb050, '-', 1, 2) "
                + "     ELSE INSTR(p.pmdb050, '-', 1, 3) - INSTR(p.pmdb050, '-', 1, 2) - 1 END)";
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT ").append(orderNoExpr).append(" AS orderno, ");
        sb.append(orderSeqExpr).append(" AS orderseq, ");
        sb.append("p.pmdb004 AS itemno, p.pmdbdocno AS pmdocno, p.pmdbseq AS pmseq, ");
        sb.append("TO_CHAR(p.pmdb030, 'YYYY-MM-DD') AS reqdate, p.pmdb006 AS reqqty ");
        sb.append("FROM pmdb_t p ");
        sb.append("WHERE p.pmdbent = #{ent} AND p.pmdbsite = #{site} AND ");
        sb.append(orderNoExpr).append(" IN (");
        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("#{keys[").append(i).append("].orderno}");
        }
        sb.append(")");
        return sb.toString();
    }

    /**
     * 物料计划排程右表「请购单号」候选列表：按 需求品号(pmdb004) 抓取系统对应请购单。
     *
     * 来源：
     *   - pmdb_t：请购单身（pmdbdocno 请购单号 / pmdbseq 请购序号 / pmdb004 品号 / pmdb030 需求日期 /
     *             pmdb006 需求数量 / pmdb046 请转采数量 / pmdb050 备注 / pmdb032 状态码）
     *   - pmda_t：请购单头（pmdastus 审核码）
     *   - pmdp_t：采购单第4身，按 请购单号(pmdp003)+序号(pmdp004) 聚合 SUM(pmdp025) 已收货 / SUM(pmdp026) 已入库
     *
     * 过滤：状态码=一般(pmdb032='1')；需求数量>0 且 未全部入库(pmdb006 - 已入库数量 > 0)
     *
     * 返回字段（与前端约定一致，key 全小写、中文列名原样）：
     *   pmdastus   审核码 / pmdbdocno 请购单号 / pmdbseq 请购序号 /
     *   来源单号(pmdb050 按 '-' 拆分第1~2段) / 来源序号(pmdb050 按 '-' 拆分第3段) /
     *   pmdb030 需求日期(YYYY-MM-DD) / pmdb006 需求数量 / pmdb046 请转采数量 /
     *   pmdp025 已收货数量(聚合) / pmdp026 已入库数量(聚合) / pmdb050 备注
     */
    public String queryRequisitionByItem(final Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT pmdastus, ");                                                                  // 审核码
        sb.append("       pmdbdocno, ");                                                                 // 请购单号
        sb.append("       pmdbseq, ");                                                                   // 请购序号
        sb.append("       SUBSTR(pmdb050, 1, INSTR(pmdb050,'-',1,2)-1) AS 来源单号, ");                   // 来源单号
        // 【修复】来源序号原写法无第 3 个 '-' 时 INSTR(...,1,3) 返回 0，SUBSTR 长度变负 → 解析错乱。
        // 与 queryRequisitionByOrder 保持一致：无第 3 段时取到末尾。
        sb.append("       SUBSTR(pmdb050, INSTR(pmdb050,'-',1,2)+1, ")
          .append("CASE WHEN INSTR(pmdb050,'-',1,3)=0 ")
          .append("     THEN LENGTH(pmdb050)-INSTR(pmdb050,'-',1,2) ")
          .append("     ELSE INSTR(pmdb050,'-',1,3)-INSTR(pmdb050,'-',1,2)-1 END) AS 来源序号, "); // 来源序号
        sb.append("       TO_CHAR(pmdb030, 'YYYY-MM-DD') AS pmdb030, ");                                  // 需求日期
        sb.append("       pmdb006, ");                                                                   // 需求数量
        sb.append("       pmdb046, ");                                                                   // 请转采数量
        // 【性能】已收货/已入库改为相关子查询（按 请购单号+序号 走 pmdp_t 的 (pmdpent,pmdp003,pmdp004) 索引逐行查找）。
        // 原写法是 LEFT JOIN (SELECT ... FROM pmdp_t GROUP BY ...) dp 预聚合内联视图：
        // 外层通常只命中几行（单品号的请购单），但每请求仍要对 pmdp_t 整表做一次 SUM+GROUP BY（固定全表聚合开销）。
        // 与 QgdSqlProvider 的实测结论一致：外层行数少时，相关子查询+索引 远快于 全量预聚合。
        sb.append("       NVL((SELECT SUM(p.pmdp025) FROM pmdp_t p ");
        sb.append("           WHERE p.pmdpent = pmdbent AND p.pmdp003 = pmdbdocno AND p.pmdp004 = pmdbseq), 0) AS pmdp025, "); // 已收货数量
        sb.append("       NVL((SELECT SUM(p.pmdp026) FROM pmdp_t p ");
        sb.append("           WHERE p.pmdpent = pmdbent AND p.pmdp003 = pmdbdocno AND p.pmdp004 = pmdbseq), 0) AS pmdp026, "); // 已入库数量
        // 可排数量 = 请购单数量(pmdb006) - 该请购单该品号已排数量(SUM(sfakuc_t.sfakuc016))
        // 条件：sfakuc001=请购单号(pmdbdocno) AND sfakuc0012=请购序号(pmdbseq) AND sfakuc002=请购单品号(pmdb004)，
        //       并加账套(ent)+营运据点(site)；即按 sfakucent,sfakucsite,sfakuc001,sfakuc0012,sfakuc002 维度汇总
        sb.append("       (pmdb006 - NVL((SELECT SUM(TO_NUMBER(NVL(s.sfakuc016, '0'))) FROM sfakuc_t s ");
        sb.append("           WHERE s.sfakuc001 = pmdbdocno AND s.sfakuc0012 = pmdbseq AND s.sfakuc002 = pmdb004 ");
        sb.append("             AND s.sfakucsite = pmdbsite AND s.sfakucent = pmdbent), 0)) AS 可排数量, ");
        sb.append("       pmdb050 ");                                                                    // 备注
        sb.append("FROM pmdb_t ");
        sb.append("LEFT JOIN pmda_t ON pmdaent = pmdbent AND pmdadocno = pmdbdocno ");
        sb.append("WHERE pmdbent = #{ent} ");
        sb.append("  AND pmdbsite = #{site} ");
        sb.append("  AND pmdb006 > 0 ");
        sb.append("  AND pmdb032 = '1' ");                                                                 // 状态码=一般
        // 已入完库的不查询（与 SELECT 里 pmdp026 的相关子查询同条件，走同一索引查找）
        sb.append("  AND pmdb006 - NVL((SELECT SUM(p.pmdp026) FROM pmdp_t p ");
        sb.append("           WHERE p.pmdpent = pmdbent AND p.pmdp003 = pmdbdocno AND p.pmdp004 = pmdbseq), 0) > 0 ");
        sb.append("  AND (pmdastus IS NULL OR pmdastus <> 'X') ");                                         // 已作废(X)不查
        sb.append("  AND pmdb004 = #{itemNo} ");                                                           // 需求品号(来自前端)
        sb.append("ORDER BY pmdb030 ");
        return sb.toString();
    }

    /**
     * 批量版 queryRequisitionByItem：按品号列表一次查出全部候选请购单（pmdb004 IN (...))。
     * 自动计算「未关联请购单」原实现按品号逐条请求，100 个品号约 60s；改为单次 IN 查询，
     * 前端按 pmdb004 分组后自行做贪心分配。列口径与单条版完全一致，仅多返回 pmdb004(品号)。
     * 参数：ent / site / items(品号 List，单批建议 ≤300)
     */
    public String queryRequisitionByItemBatch(final Map<String, Object> params) {
        Object raw = params.get("items");
        List<?> items = (raw instanceof List) ? (List<?>) raw : java.util.Collections.emptyList();
        if (items.isEmpty()) {
            return "SELECT NULL AS pmdb004, NULL AS pmdbdocno FROM dual WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT pmdb004, ");                                                                   // 需求品号（前端分组用）
        sb.append("       pmdastus, ");                                                                  // 审核码
        sb.append("       pmdbdocno, ");                                                                 // 请购单号
        sb.append("       pmdbseq, ");                                                                   // 请购序号
        sb.append("       SUBSTR(pmdb050, 1, INSTR(pmdb050,'-',1,2)-1) AS 来源单号, ");                   // 来源单号
        sb.append("       SUBSTR(pmdb050, INSTR(pmdb050,'-',1,2)+1, ")
          .append("CASE WHEN INSTR(pmdb050,'-',1,3)=0 ")
          .append("     THEN LENGTH(pmdb050)-INSTR(pmdb050,'-',1,2) ")
          .append("     ELSE INSTR(pmdb050,'-',1,3)-INSTR(pmdb050,'-',1,2)-1 END) AS 来源序号, "); // 来源序号
        sb.append("       TO_CHAR(pmdb030, 'YYYY-MM-DD') AS pmdb030, ");                                  // 需求日期
        sb.append("       pmdb006, ");                                                                   // 需求数量
        sb.append("       pmdb046, ");                                                                   // 请转采数量
        sb.append("       NVL((SELECT SUM(p.pmdp025) FROM pmdp_t p ");
        sb.append("           WHERE p.pmdpent = pmdbent AND p.pmdp003 = pmdbdocno AND p.pmdp004 = pmdbseq), 0) AS pmdp025, ");
        sb.append("       NVL((SELECT SUM(p.pmdp026) FROM pmdp_t p ");
        sb.append("           WHERE p.pmdpent = pmdbent AND p.pmdp003 = pmdbdocno AND p.pmdp004 = pmdbseq), 0) AS pmdp026, ");
        sb.append("       (pmdb006 - NVL((SELECT SUM(TO_NUMBER(NVL(s.sfakuc016, '0'))) FROM sfakuc_t s ");
        sb.append("           WHERE s.sfakuc001 = pmdbdocno AND s.sfakuc0012 = pmdbseq AND s.sfakuc002 = pmdb004 ");
        sb.append("             AND s.sfakucsite = pmdbsite AND s.sfakucent = pmdbent), 0)) AS 可排数量, ");
        sb.append("       pmdb050 ");                                                                    // 备注
        sb.append("FROM pmdb_t ");
        sb.append("LEFT JOIN pmda_t ON pmdaent = pmdbent AND pmdadocno = pmdbdocno ");
        sb.append("WHERE pmdbent = #{ent} ");
        sb.append("  AND pmdbsite = #{site} ");
        sb.append("  AND pmdb006 > 0 ");
        sb.append("  AND pmdb032 = '1' ");
        sb.append("  AND pmdb006 - NVL((SELECT SUM(p.pmdp026) FROM pmdp_t p ");
        sb.append("           WHERE p.pmdpent = pmdbent AND p.pmdp003 = pmdbdocno AND p.pmdp004 = pmdbseq), 0) > 0 ");
        sb.append("  AND (pmdastus IS NULL OR pmdastus <> 'X') ");
        sb.append("  AND pmdb004 IN (");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append("#{items[").append(i).append("]}");
        }
        sb.append(") ");
        sb.append("ORDER BY pmdb004, pmdb030");
        return sb.toString();
    }

    /**
     * 查询请购单可排数量（独立后端功能，供右表「请购可排余量」联动）
     *   请购单可排数量 = 请购单数量(pmdb006) - 已排程数量合计(SUM(sfakuc_t.sfakuc016))
     * 汇总条件：sfakuc001=请购单号(pmdbdocno) AND sfakuc0012=请购序号(pmdbseq) AND sfakuc002=请购单品号(pmdb004)，
     *           并加账套(sfakucent)+营运据点(sfakucsite)
     * 分组：sfakucent, sfakucsite, sfakuc001, sfakuc0012, sfakuc002（即 pmdbent,pmdbsite,pmdbdocno,pmdbseq,pmdb004）
     * 参数（Map 传入）：sfakucent(默认60)、sfakucsite(默认NBYL)、
     *                  sfakuc001(请购单号,必填)、sfakuc0012(请购序号,必填)、sfakuc002(品号,必填)
     * 返回：List<Map>，列含 sfakuc001 / sfakuc0012 / sfakuc002 / reqSchedulableQty(请购单可排数量)
     * 索引说明：sfakuc_t 侧连接列为 (sfakucent,sfakucsite,sfakuc001,sfakuc0012,sfakuc002)=主键前缀，走索引；
     *           pmdb_t 侧按 账套+据点+单号+序号+品号 精确定位单行，结果集 1 行
     */
    public String requisitionSchedulableQty(final Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT p.pmdbdocno AS sfakuc001, p.pmdbseq AS sfakuc0012, p.pmdb004 AS sfakuc002, ");
        sb.append("       NVL(p.pmdb006, 0) - NVL(SUM(TO_NUMBER(NVL(s.sfakuc016, '0'))), 0) AS reqSchedulableQty ");
        sb.append("FROM pmdb_t p ");
        sb.append("LEFT JOIN sfakuc_t s ");
        sb.append("  ON s.sfakucent = p.pmdbent AND s.sfakucsite = p.pmdbsite ");
        sb.append(" AND s.sfakuc001 = p.pmdbdocno AND s.sfakuc0012 = p.pmdbseq AND s.sfakuc002 = p.pmdb004 ");
        sb.append("WHERE p.pmdbent = TO_NUMBER(#{sfakucent}) ");
        sb.append("  AND p.pmdbsite = #{sfakucsite} ");
        sb.append("  AND p.pmdbdocno = #{sfakuc001} ");
        sb.append("  AND p.pmdbseq = #{sfakuc0012} ");
        sb.append("  AND p.pmdb004 = #{sfakuc002} ");
        sb.append("GROUP BY p.pmdbent, p.pmdbsite, p.pmdbdocno, p.pmdbseq, p.pmdb004, p.pmdb006 ");
        return sb.toString();
    }

    /**
     * 批量版 requisitionSchedulableQty：按品号列表一次查出所有候选请购单的可排数量。
     * 口径与单条版完全一致：pmdb006 - SUM(TO_NUMBER(NVL(sfakuc016,'0')))。
     * 参数：sfakucent / sfakucsite / itemList（去重品号，单批 <= 500，避免绑定变量过多）。
     * 用途：自动计算「未关联请购单」时，前端一次会传上万条 (单号,序号,品号)，
     *       原逐条版会在一个请求里执行上万次 SQL，是计算卡住的主因。
     */
    public String requisitionSchedulableQtyBatch(final Map<String, Object> params) {
        Object raw = params.get("itemList");
        List<?> items = (raw instanceof List) ? (List<?>) raw : java.util.Collections.emptyList();
        if (items.isEmpty()) {
            return "SELECT NULL AS sfakuc001, NULL AS sfakuc0012, NULL AS sfakuc002, 0 AS reqSchedulableQty FROM dual WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT p.pmdbdocno AS sfakuc001, p.pmdbseq AS sfakuc0012, p.pmdb004 AS sfakuc002, ");
        sb.append("       NVL(p.pmdb006, 0) - NVL(SUM(TO_NUMBER(NVL(s.sfakuc016, '0'))), 0) AS reqSchedulableQty ");
        sb.append("FROM pmdb_t p ");
        sb.append("LEFT JOIN sfakuc_t s ");
        sb.append("  ON s.sfakucent = p.pmdbent AND s.sfakucsite = p.pmdbsite ");
        sb.append(" AND s.sfakuc001 = p.pmdbdocno AND s.sfakuc0012 = p.pmdbseq AND s.sfakuc002 = p.pmdb004 ");
        sb.append("WHERE p.pmdbent = TO_NUMBER(#{sfakucent}) AND p.pmdbsite = #{sfakucsite} ");
        sb.append("  AND p.pmdb004 IN (");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("#{itemList[").append(i).append("]}");
        }
        sb.append(") ");
        sb.append("GROUP BY p.pmdbent, p.pmdbsite, p.pmdbdocno, p.pmdbseq, p.pmdb004, p.pmdb006 ");
        return sb.toString();
    }

    /**
     * 批量查「已收货数量」：按 请购单号+请购序号 聚合 pmdo_t.pmdo015。
     * 用于物料计划档右表分页查询后补值，替代原逐行相关子查询（全量时每行 1 次，导致超时）。
     * 参数：ent / keyCount / k0doc,k0seq,k1doc,k1seq...（每批建议 ≤200 个键）
     * 返回列：pmdocno / pmseq / recvqty
     */
    public String queryRecvQtyByKeys(final Map<String, Object> params) {
        int n = intParam(params.get("keyCount"));
        if (n <= 0) return "SELECT NULL AS pmdocno, NULL AS pmseq, 0 AS recvqty FROM dual WHERE 1 = 0";
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) in.append(",");
            in.append("(#{k").append(i).append("doc},#{k").append(i).append("seq})");
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT p.pmdp003 AS pmdocno, p.pmdp004 AS pmseq, NVL(SUM(o.pmdo015), 0) AS recvqty ");
        sb.append("FROM pmdp_t p ");
        sb.append("JOIN pmdo_t o ON o.pmdoent = p.pmdpent AND o.pmdodocno = p.pmdpdocno ");
        sb.append("  AND o.pmdoseq = p.pmdpseq AND o.pmdoseq1 = p.pmdpseq1 ");
        sb.append("WHERE p.pmdpent = #{ent} AND (p.pmdp003, p.pmdp004) IN (").append(in).append(") ");
        sb.append("GROUP BY p.pmdp003, p.pmdp004");
        return sb.toString();
    }

    /**
     * 批量查「采购回复备注」：按 请购单号+请购序号 取 pmdn_t.pmdnud002（多张采购单取 MIN 收敛）。
     * 参数与返回口径同 queryRecvQtyByKeys。
     */
    public String queryPmReplyRemarkByKeys(final Map<String, Object> params) {
        int n = intParam(params.get("keyCount"));
        if (n <= 0) return "SELECT NULL AS pmdocno, NULL AS pmseq, NULL AS pmdnud002 FROM dual WHERE 1 = 0";
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) in.append(",");
            in.append("(#{k").append(i).append("doc},#{k").append(i).append("seq})");
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT p3.pmdp003 AS pmdocno, p3.pmdp004 AS pmseq, MIN(n.pmdnud002) AS pmdnud002 ");
        sb.append("FROM pmdp_t p3 ");
        // 关联带上 pmdnent，命中现有主键 PMDN_PK(pmdnent, pmdndocno, pmdnseq)；
        // 若只按 docno+seq 关联，主键首列 ent 缺失，无法使用索引
        sb.append("JOIN pmdn_t n ON n.pmdnent = p3.pmdpent "
                + "AND n.pmdndocno = p3.pmdpdocno AND n.pmdnseq = p3.pmdpseq ");
        sb.append("WHERE p3.pmdpent = #{ent} AND (p3.pmdp003, p3.pmdp004) IN (").append(in).append(") ");
        sb.append("GROUP BY p3.pmdp003, p3.pmdp004");
        return sb.toString();
    }

    private static int intParam(Object v) {
        if (v instanceof Number) return ((Number) v).intValue();
        try {
            return v == null ? 0 : Integer.parseInt(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
