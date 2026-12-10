package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * SFAA_T 相关动态 SQL 构造器
 */
public class SfaaSqlProvider {

    /** 返回行数硬上限：最多 2000 条 */
    private static final int MAX_ROWS = 2000;

    /**
     * 按可选条件查询工单
     * 参数（全部可选）：
     *   orderNo    来源单号 sfaa022
     *   sfaa023    来源序号
     *   sfaa068    成本中心
     *   sfaadocno  工单号
     *   sfaa010    生产料号
     *   rowMax     期望行数
     * 规则：
     *   0. 固定条件（始终拼接，Controller 保证有默认值）：
     *      sfaaent  账套，默认 60（数值型）
     *      sfaasite 营运据点，默认 NBYL
     *      sfaastus 工单状态：未传/空串 -> 'F'；传入 'C,F,M' -> 按逗号拆解 IN(...)
     *   1. 其余条件为 null / 空串 / 纯空白 时，视为不设置该条件，不拼接 where
     *   2. 始终限制返回行数，最多 MAX_ROWS(2000) 条：
     *      - 未传 rowMax 或 rowMax <= 0  →  取 2000
     *      - rowMax > 2000               →  截断为 2000
     *      - 0 < rowMax <= 2000          →  取 rowMax
     *   3. 排序：按预计完工日期 sfaa020 降序（NULL 排最后），同日期再按 sfaadocno 降序
     *      内层先排好序，外层再截 rownum，保证截断结果确定（取完工日期最新的一批），
     *      而非 Oracle 任意扫描到的行
     */
    public String listByOrderNo(final Map<String, Object> params) {
        final int rowMax = parseRowMax(params.get("rowMax"));

        SQL sql = new SQL() {{
            SELECT("a.*, b.ooefl003");
            // UPPH = 3600 / 标准工时(imae051)；imae051 为 0 或 NULL 时 UPPH = 0
            SELECT("CASE WHEN i.imae051 IS NULL OR i.imae051 = 0 THEN 0 ELSE ROUND(3600 / i.imae051) END AS UPPH");
            // 客户简称(pmaal004) / 业务员(ooag011)：经订单单头档 xmda_t 关联 pmaal_t / ooag_t 取得
            // 出货日期(xmdc012)：经订单单身档 xmdc_t 关联取得（按 订单号 sfaa022 + 订单序号 sfaa023）
            // 与 SfahucSqlProvider.listByDocno 的关联口径一致，供前端「左表 > 带到右表」使用
            SELECT("p.pmaal004 AS PMAAL004");
            SELECT("g.ooag011 AS OOAG011");
            SELECT("x.xmdc012 AS XMDC012");
            FROM("SFAA_T a");
            LEFT_OUTER_JOIN("ooefl_t b on b.ooeflent = a.sfaaent and b.ooefl001 = a.sfaa068 and b.ooefl002 = 'zh_CN'");
            // LEFT JOIN 品号基础信息 imae_t（ent=账套、site=据点、imae001=生产料号=sfaa010），无匹配时 UPPH 记 0
            LEFT_OUTER_JOIN("imae_t i on i.imaeent = a.sfaaent and i.imaesite = a.sfaasite and i.imae001 = a.sfaa010");
            // 订单单头档 xmda_t（ent=账套、site=据点、xmdadocno=订单号 sfaa022）
            LEFT_OUTER_JOIN("xmda_t d ON d.xmdaent = a.sfaaent AND d.xmdasite = a.sfaasite AND d.xmdadocno = a.sfaa022");
            // 客户简称：pmaalent=账套、pmaal001=客户编号(xmda004)
            // PMAAL_PK=(pmaalent,pmaal001,pmaal002)，第三列是语种；必须限定 'zh_CN'，
            // 否则同一客户的多语种档会把主表 1 行复制成多行（左表行数翻倍）
            LEFT_OUTER_JOIN("pmaal_t p ON p.pmaalent = a.sfaaent AND p.pmaal001 = d.xmda004 AND p.pmaal002 = 'zh_CN'");
            // 业务员：ooagent=账套、ooag001=业务员编号(xmda002)
            LEFT_OUTER_JOIN("ooag_t g ON g.ooagent = a.sfaaent AND g.ooag001 = d.xmda002");
            // 出货日期：xmdcent=账套、xmdcsite=据点、xmdcdocno=订单号(sfaa022)、xmdcseq=订单序号(sfaa023)
            LEFT_OUTER_JOIN("xmdc_t x ON x.xmdcent = a.sfaaent AND x.xmdcsite = a.sfaasite AND x.xmdcdocno = a.sfaa022 AND x.xmdcseq = a.sfaa023");
            // 固定条件：账套（数值型）、营运据点
            WHERE("a.sfaaent = TO_NUMBER(#{sfaaent})");
            WHERE("a.sfaasite = #{sfaasite}");
            // 排除已排过产的单（sfahuc_t 中已存在对应工单号），即"未排产"工单才返回
            WHERE("a.sfaadocno NOT IN (SELECT sfahuc001 FROM sfahuc_t WHERE sfahucent = a.sfaaent AND sfahucsite = a.sfaasite)");
            // 工单状态过滤：
            //   未传 / 空串  ->  sfaastus = 'F'
            //   传入 'C,F,M' ->  按逗号拆解后  sfaastus IN ('C','F','M')
            Object statusObj = params.get("sfaastus");
            List<String> statuses = new ArrayList<>();
            if (statusObj != null) {
                for (String t : String.valueOf(statusObj).split(",")) {
                    String s = t.trim();
                    if (!s.isEmpty()) {
                        statuses.add(s);
                    }
                }
            }
            if (statuses.isEmpty()) {
                statuses.add("F");
            }
            if (statuses.size() == 1) {
                WHERE("a.sfaastus = '" + statuses.get(0) + "'");
            } else {
                StringBuilder inSql = new StringBuilder("a.sfaastus IN (");
                for (int i = 0; i < statuses.size(); i++) {
                    if (i > 0) {
                        inSql.append(",");
                    }
                    inSql.append("'").append(statuses.get(i)).append("'");
                }
                inSql.append(")");
                WHERE(inSql.toString());
            }
            if (hasText(params.get("orderNo"))) {
                WHERE("a.sfaa022 = #{orderNo}");
            }
            // 来源序号
            if (hasText(params.get("sfaa023"))) {
                WHERE("a.sfaa023 = #{sfaa023}");
            }
            // 成本中心 sfaa068 支持逗号分隔多值 IN 查询（如 'A18,A15,A16,A17' -> IN ('A18','A15','A16','A17')）
            // 仅允许字母数字/下划线，防 SQL 注入；含非法字符的值忽略，全部非法则该条件不拼接
            if (hasText(params.get("sfaa068"))) {
                StringBuilder inSql = new StringBuilder("a.sfaa068 IN (");
                boolean first = true;
                for (String t : String.valueOf(params.get("sfaa068")).split(",")) {
                    String s = t.trim();
                    if (!s.isEmpty() && s.matches("[A-Za-z0-9_]+")) {
                        if (!first) {
                            inSql.append(",");
                        }
                        inSql.append("'").append(s).append("'");
                        first = false;
                    }
                }
                if (!first) {
                    WHERE(inSql.append(")").toString());
                }
            }
            // 工单号
            if (hasText(params.get("sfaadocno"))) {
                WHERE("a.sfaadocno = #{sfaadocno}");
            }
            // 生产料号
            if (hasText(params.get("sfaa010"))) {
                WHERE("a.sfaa010 = #{sfaa010}");
            }
            // 开单日期范围
            if (hasText(params.get("sfaadocdt_start"))) {
                WHERE("a.sfaadocdt >= TO_DATE(SUBSTR(NULLIF(#{sfaadocdt_start},''),1,10),'YYYY-MM-DD')");
            }
            if (hasText(params.get("sfaadocdt_end"))) {
                WHERE("a.sfaadocdt <= TO_DATE(SUBSTR(NULLIF(#{sfaadocdt_end},''),1,10),'YYYY-MM-DD')");
            }
            // 预计开工日期范围
            if (hasText(params.get("sfaa019_start"))) {
                WHERE("a.sfaa019 >= TO_DATE(SUBSTR(NULLIF(#{sfaa019_start},''),1,10),'YYYY-MM-DD')");
            }
            if (hasText(params.get("sfaa019_end"))) {
                WHERE("a.sfaa019 <= TO_DATE(SUBSTR(NULLIF(#{sfaa019_end},''),1,10),'YYYY-MM-DD')");
            }
            // 预计完工日期范围
            if (hasText(params.get("sfaa020_start"))) {
                WHERE("a.sfaa020 >= TO_DATE(SUBSTR(NULLIF(#{sfaa020_start},''),1,10),'YYYY-MM-DD')");
            }
            if (hasText(params.get("sfaa020_end"))) {
                WHERE("a.sfaa020 <= TO_DATE(SUBSTR(NULLIF(#{sfaa020_end},''),1,10),'YYYY-MM-DD')");
            }
            // 按预计完工日期(sfaa020)降序，NULL 排最后
            // 内层先排好序，外层 rownum 截断取到的才是"完工日期最新的一批"，而非随机行
            // 第二排序键 sfaadocno 保证同日期时结果稳定
            ORDER_BY("a.sfaa020 DESC NULLS LAST, a.sfaadocno DESC");
        }};

        return "select * from (" + sql.toString() + ") where rownum <= " + rowMax;
    }

    /** 判断参数是否为有效非空文本（null / 空串 / 纯空白 均返回 false） */
    private boolean hasText(Object val) {
        return val != null && !String.valueOf(val).trim().isEmpty();
    }

    /** 解析行数限制：未传/非法/<=0 取 MAX_ROWS，超过 MAX_ROWS 截断为 MAX_ROWS */
    private int parseRowMax(Object val) {
        if (val == null) {
            return MAX_ROWS;
        }
        try {
            int n = Integer.parseInt(String.valueOf(val).trim());
            if (n <= 0) {
                return MAX_ROWS;
            }
            return Math.min(n, MAX_ROWS);
        } catch (NumberFormatException e) {
            return MAX_ROWS;
        }
    }

    /**
     * 查询「可排产」工单：
     *   - 去掉已排完（可排数量 = 0）的工单
     *   - 已排但未排完的工单，返回剩余可排数量 kpsl
     *   - 从未排过的工单，kpsl = 生产数量 - 已入库数量（sfaa012 - sfaa050），即扣除已完工入库（用户 2026-11-20 口径）
     * 关联 sfahuc_t 汇总每个工单已排/已分配数量，计算可排数量：
     *   可排数量 = sfahuc003(已排数量) - sum(sfahuc011)(已分配订单需求)
     *            < 0 时取 0；未排过时该工单不在 sfahuc_t 汇总结果中，LEFT JOIN 后为 NULL，
     *            用 NVL 回退到 sfaa012 - sfaa050（扣除已完工入库后的剩余，NULL 按 0 处理）
     * 过滤条件：账套(sfaaent)/据点(sfaasite) 固定；生产品号(sfaa010) 必填；工单状态(sfaastus) 可选（逗号分隔 IN）；
     *          来源单号(sfaa022)/来源序号(sfaa023)/工单号(sfaadocno) 可选精确匹配；空则不拼接；
     *          工单开立日期(sfaadocdt) 限制最近一年内（无日期的工单不限制）
     * 不再限制返回条数（原 ROWNUM<=30 已移除）
     */
    public String listSchedulableByItem(final Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        // 返回列新增：sfaa022(来源单号)、sfaa023(来源序号)、xmdd005(订单数量)
        sb.append("select x.* ");
        sb.append("from ( ");
        sb.append("  select a.sfaadocno, a.sfaa010, a.sfaa012, a.sfaa022, a.sfaa023, ");
        // 从未排过的工单（M.kpsl 为 NULL）：可排数量 = 生产数量 - 已入库数量（扣已完工入库），NULL 按 0 处理
        sb.append("         NVL(M.kpsl, NVL(a.sfaa012,0) - NVL(a.sfaa050,0)) kpsl, ");
        sb.append("         a.sfaa050, a.sfaa019, a.sfaa020, a.sfaa068, a.sfaastus, ");
        // NVL 保证 xmdd005 非 null：无匹配订单行时返回 0，避免该字段因 null 在序列化时被丢弃
        sb.append("         NVL(d.xmdd005, 0) xmdd005 ");
        sb.append("  from sfaa_t a ");
        sb.append("  left join ( ");
        sb.append("    select sfahuc001, ");
        sb.append("           case when (sfahuc003 - 已排量) < 0 then 0 else (sfahuc003 - 已排量) end kpsl ");
        sb.append("    from ( ");
        sb.append("      select sfahuc001, sfahuc003, sum(NVL(sfahuc016,0)) 已排量, count(1) ");
        sb.append("      from sfahuc_t ");
        sb.append("      where sfahucent = TO_NUMBER(#{sfaaent}) and sfahucsite = #{sfaasite} ");
        sb.append("      group by sfahuc001, sfahuc003 ");
        sb.append("    ) ");
        sb.append("  ) M on M.sfahuc001 = a.sfaadocno ");
        // 关联订单表 xmdd_t：按 账套(sfaaent=xmddent) / 来源单号(sfaa022=xmdddocno) / 来源序号(sfaa023=xmddseq) 匹配，取订单数量 xmdd005
        sb.append("  left join xmdd_t d on d.xmddent = a.sfaaent and d.xmdddocno = a.sfaa022 and d.xmddseq = a.sfaa023 ");
        sb.append("  where a.sfaaent = TO_NUMBER(#{sfaaent}) ");
        sb.append("    and a.sfaasite = #{sfaasite} ");
        sb.append("    and a.sfaa010 = #{sfaa010} ");
        // 仅取工单开立日期(sfaadocdt)在最近一年内的工单，避免历史工单过多、结果失真
        // （如工单无开立日期，保留不限制：OR a.sfaadocdt IS NULL）
        sb.append("    and (a.sfaadocdt IS NULL OR a.sfaadocdt >= ADD_MONTHS(TRUNC(SYSDATE), -12)) ");

        // 可选：工单状态，逗号分隔；为空则不拼接该条件
        Object statusObj = params.get("sfaastus");
        List<String> statuses = new ArrayList<>();
        if (statusObj != null) {
            for (String t : String.valueOf(statusObj).split(",")) {
                String s = t.trim();
                // 仅允许字母数字下划线，防止拼接 SQL 注入
                if (!s.isEmpty() && s.matches("[A-Za-z0-9_]+")) {
                    statuses.add(s);
                }
            }
        }
        if (!statuses.isEmpty()) {
            StringBuilder inSql = new StringBuilder("    and a.sfaastus IN (");
            for (int i = 0; i < statuses.size(); i++) {
                if (i > 0) {
                    inSql.append(",");
                }
                inSql.append("'").append(statuses.get(i)).append("'");
            }
            inSql.append(") ");
            sb.append(inSql.toString());
        }

        // 可选精确匹配条件：工单号；为空则不拼接
        // 注：sfaa022/ sfaa023 不再用于过滤主查询（避免把"尚未关联来源单号"的推荐工单过滤掉），
        //     改由 Controller 用于计划档推荐逻辑（见 querySchedulableWorkOrders）
        // 列名固定（非用户输入），值用 #{} 绑定，避免 SQL 注入
        for (String col : new String[]{"sfaadocno"}) {
            Object v = params.get(col);
            if (v != null && !String.valueOf(v).trim().isEmpty()) {
                sb.append("    and a.").append(col).append(" = #{").append(col).append("} ");
            }
        }

        // 只返回「有来源单号 且 工单生产数量(sfaa012) 与 订单数量(xmdd005) 不一致」的工单：
        // 数量一致的说明工单与订单已一对一关联好，无需返回；仅返回有差异的
        // 注：左连接下若 sfaa022 指向的订单在 xmdd_t 中无匹配行，d.xmdd005 为 NULL，
        //     (sfaa012 - NULL) <> 0 结果为 NULL，该行也会被过滤掉（等同不返回）。
        //     若要连「有来源单号但查不到对应订单」的悬挂引用也返回，可改为 (a.sfaa012 - NVL(d.xmdd005,0)) <> 0
        sb.append("    and (a.sfaa012 - NVL(d.xmdd005,0)) <> 0 ");

        // 去掉已排完（可排数量 = 0）的工单：未排过的按 sfaa012 - sfaa050 判定（扣已完工入库，口径与 kpsl 一致）
        sb.append("    and NVL(M.kpsl, NVL(a.sfaa012,0) - NVL(a.sfaa050,0)) > 0 ");
        sb.append("  order by a.sfaadocno ");
        sb.append(") x ");

        return sb.toString();
    }

    /**
     * 根据「来源单号(sfaa022) + 来源序号(sfaa023) + 品号(sfaa010)」查询对应的工单信息
     * 用于前端按「订单 + 序号 + 品号」关联对应的工单：
     *   与 listSchedulableByItem 不同，本方法以 sfaa022/sfaa023 作为主过滤条件（必填精确匹配），
     *   且【不】排除已排完(kpsl=0)的工单、也不限制工单开立日期，
     *   目的是把「已与该订单行关联」的工单都找出来提供给前端做关联展示。
     * 过滤条件：账套(sfaaent)/据点(sfaasite) 固定；品号(sfaa010) 必填；来源单号(sfaa022)/来源序号(sfaa023) 必填；
     *          工单状态(sfaastus) 可选，逗号分隔，空则不拼接该条件。
     * 返回列：sfaadocno(工单号)、sfaa010(生产品号)、sfaa012(生产数量)、kpsl(可排数量)、sfaa050(入库数量)、
     *         sfaa019(预计开工日期)、sfaa020(预计完工日期)、sfaa068(成本中心)、sfaastus(工单状态码)、
     *         sfaa022(来源单号)、sfaa023(来源序号)
     */
    public String listBySourceOrderItem(final Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        sb.append("select x.* ");
        sb.append("from ( ");
        sb.append("  select a.sfaadocno, a.sfaa010, a.sfaa012, a.sfaa022, a.sfaa023, ");
        // 从未排过的工单（M.kpsl 为 NULL）：可排数量 = 生产数量 - 已入库数量（扣已完工入库），口径与下拉框接口一致
        sb.append("         NVL(M.kpsl, NVL(a.sfaa012,0) - NVL(a.sfaa050,0)) kpsl, ");
        sb.append("         a.sfaa050, a.sfaa019, a.sfaa020, a.sfaa068, a.sfaastus ");
        sb.append("  from sfaa_t a ");
        sb.append("  left join ( ");
        sb.append("    select sfahuc001, ");
        sb.append("           case when (sfahuc003 - 已排量) < 0 then 0 else (sfahuc003 - 已排量) end kpsl ");
        sb.append("    from ( ");
        sb.append("      select sfahuc001, sfahuc003, sum(NVL(sfahuc016,0)) 已排量, count(1) ");
        sb.append("      from sfahuc_t ");
        sb.append("      where sfahucent = TO_NUMBER(#{sfaaent}) and sfahucsite = #{sfaasite} ");
        sb.append("      group by sfahuc001, sfahuc003 ");
        sb.append("    ) ");
        sb.append("  ) M on M.sfahuc001 = a.sfaadocno ");
        sb.append("  where a.sfaaent = TO_NUMBER(#{sfaaent}) ");
        sb.append("    and a.sfaasite = #{sfaasite} ");
        sb.append("    and a.sfaa010 = #{sfaa010} ");
        // 来源单号/来源序号：主过滤条件，精确匹配（必填，由 Controller 校验非空）
        sb.append("    and a.sfaa022 = #{sfaa022} ");
        sb.append("    and a.sfaa023 = #{sfaa023} ");

        // 可选：工单状态，逗号分隔；为空则不拼接该条件
        Object statusObj = params.get("sfaastus");
        List<String> statuses = new ArrayList<>();
        if (statusObj != null) {
            for (String t : String.valueOf(statusObj).split(",")) {
                String s = t.trim();
                // 仅允许字母数字下划线，防止拼接 SQL 注入
                if (!s.isEmpty() && s.matches("[A-Za-z0-9_]+")) {
                    statuses.add(s);
                }
            }
        }
        if (!statuses.isEmpty()) {
            StringBuilder inSql = new StringBuilder("    and a.sfaastus IN (");
            for (int i = 0; i < statuses.size(); i++) {
                if (i > 0) {
                    inSql.append(",");
                }
                inSql.append("'").append(statuses.get(i)).append("'");
            }
            inSql.append(") ");
            sb.append(inSql.toString());
        }

        sb.append("  order by a.sfaadocno ");
        sb.append(") x ");

        return sb.toString();
    }

    /**
     * 批量关联 sfaa_t 工单信息（2026-11-25「从订单获取」按钮）：
     * 按 来源单号(sfaa022)+来源序号(sfaa023)+品号(sfaa010) 精确匹配，每组一行：
     *   docNos   = 多张工单号空格分隔（LISTAGG）
     *   startDate= MIN(sfaa019 预计开工日)，endDate = MAX(sfaa020 预计完工日)
     *   supplyQty= SUM(NVL(sfaa012,0)) 工单生产数量合计
     * 参数：ent/site/keyCount/k0doc,k0seq,k0item...（每批 ≤200 键，Java 绑定避免注入/隐式转换）
     * 注意：sfaa010 是品号不是数量；用户口述「sfaa010 合计数量」按 sfaa012 生产数量实现。
     * 2026-11-27：主计划 UPPH 不再从这里按 imae051 计算，改由 queryEcbaUpphByItems 按 ecba_t.ecbaua050 统一带出。
     */
    public String aggWorkOrderBySourceItems(final Map<String, Object> params) {
        int n = 0;
        Object cnt = params.get("keyCount");
        if (cnt instanceof Number) n = ((Number) cnt).intValue();
        else if (cnt != null) { try { n = Integer.parseInt(String.valueOf(cnt).trim()); } catch (Exception e) { n = 0; } }
        if (n <= 0) return "SELECT NULL AS docno, NULL AS seq, NULL AS item, '' AS docnos, NULL AS startdate, NULL AS enddate, 0 AS supplyqty FROM dual WHERE 1=0";
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) in.append(",");
            in.append("(#{k").append(i).append("doc},TO_NUMBER(NULLIF(#{k").append(i).append("seq},'')),#{k").append(i).append("item})");
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT sfaa022 AS docno, sfaa023 AS seq, sfaa010 AS item, ");
        sb.append("LISTAGG(sfaadocno, ' ') WITHIN GROUP (ORDER BY sfaadocno) AS docnos, ");
        sb.append("MIN(sfaa019) AS startdate, MAX(sfaa020) AS enddate, ");
        sb.append("SUM(NVL(sfaa012,0)) AS supplyqty, ");
        // 2026-11-26 工单成本中心 sfaa068（主计划「成本中心编号」默认值）：多张工单取 MAX 非空值
        sb.append("MAX(TRIM(sfaa068)) AS costcenter ");
        sb.append("FROM sfaa_t WHERE sfaaent = TO_NUMBER(#{ent}) AND sfaasite = #{site} ");
        sb.append("AND sfaa022 IS NOT NULL AND (sfaa022, sfaa023, sfaa010) IN (").append(in).append(") ");
        sb.append("GROUP BY sfaa022, sfaa023, sfaa010");
        return sb.toString();
    }

    /**
     * 2026-12-03 主计划 Excel 导入：工单号+订单序号都留空时，仅按 订单号(sfaa022)+品号(sfaa010) 查 sfaa_t。
     * 目的：把对应工单 sfaadocno、来源序号 sfaa023、生产数量 sfaa012 一次性带回，前端按 sfaa023 拆行。
     * 口径：① 不过滤工单状态（与 /queryWorkOrderBySource 默认一致）；② 不做 LISTAGG/聚合，一张工单一行；
     *       ③ sfaa010 是品号，需求/供给数量只能取 sfaa012，禁止把品号当数量；
     *       ④ sfaa023 用 TRIM(TO_CHAR(...)) 输出字符串，避免 NUMBER 列返回 1.0 与前端序号 '1' 对不上。
     * 参数：ent/site/keyCount/k{i}doc,k{i}item（每批 ≤200 键，Java 绑定避免注入/隐式转换）。
     */
    public String listWorkOrdersForPlanImportByOrderItem(final Map<String, Object> params) {
        int n = 0;
        Object cnt = params.get("keyCount");
        if (cnt instanceof Number) n = ((Number) cnt).intValue();
        else if (cnt != null) { try { n = Integer.parseInt(String.valueOf(cnt).trim()); } catch (Exception e) { n = 0; } }
        if (n <= 0) {
            return "SELECT NULL AS docno, NULL AS item, NULL AS seq, NULL AS workorder, 0 AS qty FROM dual WHERE 1=0";
        }
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) in.append(",");
            in.append("(#{k").append(i).append("doc},#{k").append(i).append("item})");
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT a.sfaa022 AS docno, a.sfaa010 AS item, ");
        sb.append("TRIM(TO_CHAR(a.sfaa023)) AS seq, TRIM(a.sfaadocno) AS workorder, ");
        sb.append("NVL(a.sfaa012, 0) AS qty ");
        sb.append("FROM sfaa_t a WHERE a.sfaaent = TO_NUMBER(#{ent}) AND a.sfaasite = #{site} ");
        sb.append("AND a.sfaa022 IS NOT NULL AND a.sfaa010 IS NOT NULL AND a.sfaa023 IS NOT NULL ");
        sb.append("AND (a.sfaa022, a.sfaa010) IN (").append(in).append(") ");
        sb.append("ORDER BY a.sfaa022, a.sfaa010, a.sfaa023, a.sfaadocno");
        return sb.toString();
    }

    /**
     * 2026-11-27 主计划「从订单获取 / Excel 导入」批量带出 UPPH：
     * 标准工时来源改为工艺表 ecba_t.ecbaua050，条件 ecba001=品号、ecba002='01'(固定工艺编号)，
     * 按 账套+据点 过滤；同品号多行用 MAX 去重，避免主计划行被放大。
     * UPPH = ROUND(3600 / ecbaua050, 2)：保留 2 位小数四舍五入；标准工时 NULL/0 时为 0。
     * 参数复用 linkWorkOrdersForPlan 的 ent/site/keyCount/k{i}item（每批 ≤200）。
     */
    public String queryEcbaUpphByItems(final Map<String, Object> params) {
        int n = 0;
        Object cnt = params.get("keyCount");
        if (cnt instanceof Number) n = ((Number) cnt).intValue();
        else if (cnt != null) { try { n = Integer.parseInt(String.valueOf(cnt).trim()); } catch (Exception e) { n = 0; } }
        if (n <= 0) return "SELECT NULL AS item, 0 AS upph FROM dual WHERE 1=0";
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) in.append(",");
            in.append("#{k").append(i).append("item}");
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT ecba001 AS item, ");
        sb.append("CASE WHEN MAX(ecbaua050) IS NULL OR MAX(ecbaua050) = 0 THEN 0 ELSE ROUND(3600 / MAX(ecbaua050), 2) END AS upph ");
        sb.append("FROM ecba_t ");
        sb.append("WHERE ecbaent = TO_NUMBER(#{ent}) AND ecbasite = #{site} AND ecba002 = '01' ");
        sb.append("AND ecba001 IN (").append(in).append(") ");
        sb.append("GROUP BY ecba001");
        return sb.toString();
    }

    /**
     * 批量查订单交期 xmdd_t.xmdd011（2026-11-26，Excel 导入后自动补 sfaguc011）。
     * 按 订单号+序号 取 MAX(xmdd011)；序号用 TRIM(TO_CHAR(...)) 兼容 NUMBER/CHAR，
     * 订单号用 TRIM 去掉 CHAR 类型尾随空格。参数 ent/site/keyCount/k{i}doc/k{i}seq。
     */
    public String queryDeliveryDatesByOrders(final Map<String, Object> params) {
        int n = 0;
        Object cnt = params.get("keyCount");
        if (cnt instanceof Number) n = ((Number) cnt).intValue();
        else if (cnt != null) { try { n = Integer.parseInt(String.valueOf(cnt).trim()); } catch (Exception e) { n = 0; } }
        if (n <= 0) return "SELECT NULL AS docno, NULL AS seq, NULL AS deliverydate FROM dual WHERE 1=0";
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) in.append(",");
            in.append("(#{k").append(i).append("doc},#{k").append(i).append("seq})");
        }
        StringBuilder sb = new StringBuilder();
        // 序号直接 TO_CHAR 输出字符串，避免 NUMBER 列返回 1.0 与请求串 '1' 无法匹配
        sb.append("SELECT TRIM(xmdddocno) AS docno, TRIM(TO_CHAR(xmddseq)) AS seq, MAX(xmdd011) AS deliverydate ");
        sb.append("FROM xmdd_t WHERE xmddent = TO_NUMBER(#{ent}) AND xmddsite = #{site} ");
        sb.append("AND (TRIM(xmdddocno), TRIM(TO_CHAR(xmddseq))) IN (").append(in).append(") ");
        sb.append("GROUP BY xmdddocno, xmddseq");
        return sb.toString();
    }

    /**
     * 按订单行（来源单号 sfahuc004 + 来源序号 sfahuc005）查询已排工单合计数量
     *   ypgds = sum(sfahuc003)，即该订单行累计已排工单数
     * 用于判断订单行是否已排完：ypgds 与订单需求量比较，= 订单量即排完；< 订单量则可继续排
     * 过滤条件：账套(sfahucent)/据点(sfahucsite) 固定；来源单号(sfahuc004)/来源序号(sfahuc005) 必填
     */
    public String orderScheduledQty(final Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        sb.append("select sfahuc004, sfahuc005, sum(NVL(sfahuc016, 0)) ypgds ");
        sb.append("from sfahuc_t ");
        sb.append("where sfahucent = TO_NUMBER(#{sfahucent}) ");
        sb.append("  and sfahucsite = #{sfahucsite} ");
        sb.append("  and sfahuc004 = #{sfahuc004} ");
        sb.append("  and sfahuc005 = #{sfahuc005} ");
        if (params.get("sfahuc002") != null
                && !String.valueOf(params.get("sfahuc002")).trim().isEmpty()) {
            sb.append("  and sfahuc002 = #{sfahuc002} ");
        }
        sb.append("group by sfahuc004, sfahuc005 ");
        return sb.toString();
    }

    /**
     * 按订单行（来源单号 sfahuc004 + 来源序号 sfahuc005）聚合每个品号(sfahuc002)已排工单数量
     *   ypgds = sum(NVL(sfahuc016, 0))，按 sfahuc002 分组（2026-12-03 已排量统一取排程数量）
     * 用于 queryOrderBom：按 BOM 元件品号(bmba003) 取该品号已排工单数量，计算订单可排数量 ddkpsj
     * 过滤条件：账套(sfahucent)/据点(sfahucsite) 固定；来源单号(sfahuc004) 必填；来源序号(sfahuc005) 可选
     */
    public String orderScheduledQtyByItem(final Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        sb.append("select sfahuc002, sum(NVL(sfahuc016, 0)) ypgds ");
        sb.append("from sfahuc_t ");
        sb.append("where sfahucent = TO_NUMBER(#{sfahucent}) ");
        sb.append("  and sfahucsite = #{sfahucsite} ");
        sb.append("  and sfahuc004 = #{sfahuc004} ");
        if (params.get("sfahuc005") != null
                && !String.valueOf(params.get("sfahuc005")).trim().isEmpty()) {
            sb.append("  and sfahuc005 = #{sfahuc005} ");
        }
        sb.append("group by sfahuc002 ");
        return sb.toString();
    }

    /**
     * 批量版 orderScheduledQtyByItem：按多个 (订单号, 订单序号) 组合一次聚合各品号已排工单数量。
     * 用于右表回显批量补齐「订单可排数量」，替代前端逐行查询。
     * 参数（Map）：sfahucent/sfahucsite + pairs：List<Map{no=订单号, seq=订单序号}>
     * 返回列：sfahuc004 / sfahuc005 / sfahuc002 / ypgds
     */
    public String orderScheduledQtyByItemPairs(final Map<String, Object> params) {
        Object raw = params.get("pairs");
        java.util.List<?> pairs = (raw instanceof java.util.List) ? (java.util.List<?>) raw : java.util.Collections.emptyList();
        if (pairs.isEmpty()) {
            return "select NULL as sfahuc004 from dual where 1 = 0";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("select sfahuc004, sfahuc005, sfahuc002, sum(NVL(sfahuc016, 0)) ypgds ");
        sb.append("from sfahuc_t ");
        sb.append("where sfahucent = TO_NUMBER(#{sfahucent}) ");
        sb.append("  and sfahucsite = #{sfahucsite} ");
        sb.append("  and (");
        for (int i = 0; i < pairs.size(); i++) {
            if (i > 0) sb.append(" or ");
            Object po = pairs.get(i);
            String seq = "";
            if (po instanceof Map && ((Map<?, ?>) po).get("seq") != null) {
                seq = String.valueOf(((Map<?, ?>) po).get("seq")).trim();
            }
            sb.append("(sfahuc004 = #{pairs[").append(i).append("].no} and ");
            if (seq.isEmpty()) {
                sb.append("sfahuc005 IS NULL)");
            } else {
                sb.append("sfahuc005 = TO_NUMBER(NULLIF(#{pairs[").append(i).append("].seq},'')))");
            }
        }
        sb.append(") ");
        sb.append("group by sfahuc004, sfahuc005, sfahuc002 ");
        return sb.toString();
    }

    /**
     * 按 订单行(订单号 sfakuc004 + 订单序号 sfakuc005 + 品号 sfakuc002) 查询已排程数量合计
     *   ypgds = sum(TO_NUMBER(NVL(sfakuc016, '0')))，即该订单行累计已排程数量(sfakuc016)
     * 数据源：sfakuc_t（物料计划排程档；sfakuc016=排程数量）
     * 用于计算「订单未排量 = 订单需求量 - 已排程数量」
     * 过滤条件：账套(sfakucent)/据点(sfakucsite) 固定；订单号(sfakuc004)/订单序号(sfakuc005)/品号(sfakuc002) 必填
     * 分组：sfakucent, sfakucsite, sfakuc004, sfakuc005, sfakuc002
     * 注：入参沿用控制器键名 sfahucent/sfahucsite/sfahuc004/...，绑定到 sfakuc_t 对应列
     */
    public String orderUnscheduledQty(final Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        sb.append("select sfakuc004, sfakuc005, sfakuc002, sum(TO_NUMBER(NVL(sfakuc016, '0'))) ypgds ");
        sb.append("from sfakuc_t ");
        sb.append("where sfakucent = TO_NUMBER(#{sfahucent}) ");
        sb.append("  and sfakucsite = #{sfahucsite} ");
        sb.append("  and sfakuc004 = #{sfahuc004} ");
        sb.append("  and sfakuc005 = #{sfahuc005} ");
        sb.append("  and sfakuc002 = #{sfahuc002} ");
        sb.append("group by sfakucent, sfakucsite, sfakuc004, sfakuc005, sfakuc002 ");
        return sb.toString();
    }

    /**
     * 主计划档保存时同步工单预计开工/完工日期（2026-11-25）。
     * 只更新 sfaa019/sfaa020，不碰 sfaa022/023（来源单号/序号由 ERP 工单自身维护，
     * 不能复用 syncSfaaFromSfahuc——那个会连来源单号一起改）。
     * 参数：ent/site/docno(工单号)/sd(预计开工)/ed(预计完工)；日期为空的字段不更新。
     */
    public String updateEstimatedDates(final Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        sb.append("UPDATE sfaa_t SET ");
        sb.append("  sfaa019 = CASE WHEN #{sd} IS NOT NULL AND #{sd} <> '' ");
        sb.append("    THEN TO_DATE(SUBSTR(#{sd},1,10),'YYYY-MM-DD') ELSE sfaa019 END, ");
        sb.append("  sfaa020 = CASE WHEN #{ed} IS NOT NULL AND #{ed} <> '' ");
        sb.append("    THEN TO_DATE(SUBSTR(#{ed},1,10),'YYYY-MM-DD') ELSE sfaa020 END ");
        sb.append("WHERE sfaaent = TO_NUMBER(#{ent}) AND sfaasite = #{site} AND sfaadocno = #{docno}");
        return sb.toString();
    }

    /**
     * 将 sfahuc_t 的 订单号(sfahuc004)/订单序号(sfahuc005)/预计开工(sfahuc006)/预计完工(sfahuc007)
     * 同步回写 sfaa_t 对应字段（sfaa022/sfaa023/sfaa019/sfaa020）
     * 匹配：sfaaent=ent and sfaasite=site and sfaadocno=docno（工单号务必对应，避免误更新）
     * 规则：源值非空 且（目标列当前值不同 或 目标列为空）时才更新该列，否则保持原值
     *   - 字符字段(022/023) 直接比较赋值
     *   - 日期字段(019/020) 用 TO_DATE(SUBSTR(?,1,10),'YYYY-MM-DD') 转换后比较/赋值，避免 ORA-01830
     */
    public String syncSfaaFromSfahuc(final Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        sb.append("UPDATE sfaa_t SET ");
        // sfaa022(来源单号) 类型不定(CHAR/NUMBER)：用 TO_CHAR(sfaa022) 转字符比较，CASE 两分支均为字符
        sb.append("  sfaa022 = CASE WHEN #{o} IS NOT NULL AND (#{o} <> TO_CHAR(sfaa022) OR sfaa022 IS NULL) THEN #{o} ELSE TO_CHAR(sfaa022) END, ");
        // sfaa023(来源序号) 类型不定(CHAR/NUMBER)：用 TO_CHAR(sfaa023) 转字符比较，CASE 两分支均为字符，
        // 赋值给 NUMBER 列时走隐式转换，避免解析期 CASE 字符/数字类型冲突(ORA-00932)
        sb.append("  sfaa023 = CASE WHEN #{s} IS NOT NULL AND (#{s} <> TO_CHAR(sfaa023) OR sfaa023 IS NULL) THEN #{s} ELSE TO_CHAR(sfaa023) END, ");
        // sfaa019/020 为 DATE 型：用 TO_DATE 显式转换后比较/赋值
        // 注意：源值可能带时分秒（如 '2026-10-18 00:00:00'），需 SUBSTR(?,1,10) 截取前 10 位日期部分，否则 ORA-01830
        sb.append("  sfaa019 = CASE WHEN #{sd} IS NOT NULL AND (TO_DATE(SUBSTR(#{sd},1,10),'YYYY-MM-DD') <> sfaa019 OR sfaa019 IS NULL) THEN TO_DATE(SUBSTR(#{sd},1,10),'YYYY-MM-DD') ELSE sfaa019 END, ");
        sb.append("  sfaa020 = CASE WHEN #{ed} IS NOT NULL AND (TO_DATE(SUBSTR(#{ed},1,10),'YYYY-MM-DD') <> sfaa020 OR sfaa020 IS NULL) THEN TO_DATE(SUBSTR(#{ed},1,10),'YYYY-MM-DD') ELSE sfaa020 END ");
        sb.append("WHERE sfaaent = TO_NUMBER(#{ent}) AND sfaasite = #{site} AND sfaadocno = #{docno}");
        return sb.toString();
    }

    /**
     * 车间计划排程「审核」联动：若工单当前状态为已审核(Y)，更新为已发放(F)。
     * 同时把 sfaaud012 写为「审核码来自排程系统」，标注该工单状态是排程系统更新的。
     * 仅在 TRIM(sfaastus)='Y' 时更新，其余状态（F/C/M/N/X）保持不变；
     * TRIM 是因 ERP 列多为 CHAR，存值可能带尾空格。
     */
    public String releaseSfaaIfApproved(final Map<String, Object> params) {
        return "UPDATE sfaa_t SET sfaastus = 'F', sfaaud012 = '审核码来自排程系统' " +
                "WHERE sfaaent = TO_NUMBER(#{ent}) AND sfaasite = #{site} AND sfaadocno = #{docno} " +
                "AND TRIM(sfaastus) = 'Y'";
    }

    /**
     * 批量版：按多个订单号一次查询 sfahuc_t 各品号已排数量（ypgds）。
     * 用于批量 BOM 展开时计算订单可排数量 ddkpsj，避免每个订单独立查一次。
     * 参数（Map）：sfahucent/sfahucsite 固定；orderNos(订单号 List)
     */
    public String orderScheduledQtyByItemBatch(final Map<String, Object> params) {
        Object rawNos = params.get("orderNos");
        java.util.List<?> orderNos = (rawNos instanceof java.util.List) ? (java.util.List<?>) rawNos : java.util.Collections.emptyList();
        if (orderNos.isEmpty()) {
            return "SELECT NULL AS sfahuc002, 0 AS ypgds FROM dual WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT sfahuc002, SUM(NVL(sfahuc016, 0)) ypgds ");
        sb.append("FROM sfahuc_t ");
        sb.append("WHERE sfahucent = TO_NUMBER(#{sfahucent}) AND sfahucsite = #{sfahucsite} ");
        sb.append("AND sfahuc004 IN (");
        for (int i = 0; i < orderNos.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("#{orderNos[").append(i).append("]}");
        }
        sb.append(") ");
        sb.append("GROUP BY sfahuc002");
        return sb.toString();
    }

    // ========== 2026-12-01 P0-2 批量展开性能优化：批量查询关联工单 & 候选工单 ==========

    /**
     * 批量关联工单（2026-12-01 P0-2）：一次 SQL 按多组 (sfaa010, sfaa022, sfaa023) 批量查 sfaa_t，
     * 返回所有匹配工单（不排除 kpsl=0、不限制开立日期、不数量一致过滤）。
     * 与 listBySourceOrderItem 过滤口径一致，只是批量传入多组键。
     * 参数：ent/site/keyCount/k{i}item + k{i}doc + k{i}seq (每组 3 个) + sfaastus(可选)
     * 返回列：sfaadocno / sfaa010 / sfaa012 / kpsl / sfaa050 / sfaa068 / sfaastus / sfaa019 / sfaa020 / sfaa022 / sfaa023
     */
    public String listBySourceOrderItemBatch(final Map<String, Object> params) {
        int n = 0;
        Object cnt = params.get("keyCount");
        if (cnt instanceof Number) n = ((Number) cnt).intValue();
        else if (cnt != null) { try { n = Integer.parseInt(String.valueOf(cnt).trim()); } catch (Exception e) { n = 0; } }
        if (n <= 0) return "SELECT NULL AS sfaadocno FROM dual WHERE 1=0";

        StringBuilder in = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) in.append(",");
            in.append("(#{k").append(i).append("item},#{k").append(i).append("doc},TO_NUMBER(NULLIF(#{k").append(i).append("seq},'')))");
        }

        StringBuilder sb = new StringBuilder();
        sb.append("select x.* ");
        sb.append("from ( ");
        sb.append("  select a.sfaadocno, a.sfaa010, a.sfaa012, a.sfaa022, a.sfaa023, ");
        sb.append("         NVL(M.kpsl, NVL(a.sfaa012,0) - NVL(a.sfaa050,0)) kpsl, ");
        sb.append("         a.sfaa050, a.sfaa019, a.sfaa020, a.sfaa068, a.sfaastus ");
        sb.append("  from sfaa_t a ");
        sb.append("  left join ( ");
        sb.append("    select sfahuc001, case when (sfahuc003 - 已排量) < 0 then 0 else (sfahuc003 - 已排量) end kpsl ");
        sb.append("    from ( select sfahuc001, sfahuc003, sum(NVL(sfahuc016,0)) 已排量, count(1) from sfahuc_t ");
        sb.append("            where sfahucent = TO_NUMBER(#{ent}) and sfahucsite = #{site} group by sfahuc001, sfahuc003 ) ");
        sb.append("  ) M on M.sfahuc001 = a.sfaadocno ");
        sb.append("  where a.sfaaent = TO_NUMBER(#{ent}) and a.sfaasite = #{site} ");
        sb.append("    and (a.sfaa010, a.sfaa022, a.sfaa023) IN (").append(in).append(") ");

        // 工单状态可选过滤
        Object statusObj = params.get("sfaastus");
        if (statusObj != null && !String.valueOf(statusObj).trim().isEmpty()) {
            StringBuilder in2 = new StringBuilder(" and a.sfaastus IN (");
            boolean first = true;
            for (String t : String.valueOf(statusObj).split(",")) {
                String s = t.trim();
                if (!s.isEmpty() && s.matches("[A-Za-z0-9_]+")) {
                    if (!first) in2.append(",");
                    in2.append("'").append(s).append("'");
                    first = false;
                }
            }
            in2.append(") ");
            sb.append(in2.toString());
        }
        sb.append("  order by a.sfaadocno ) x ");
        return sb.toString();
    }

    /**
     * 批量候选工单（2026-12-01 P0-2）：一次 SQL 按多个品号 IN 批量查询，
     * 返回所有可排产工单（过滤口径与 listSchedulableByItem 一致：开立日期近一年、有来源单号、数量有差异、kpsl>0）。
     * 参数：ent/site/keyCount/k{i}item + sfaastus(可选)
     * 返回列：sfaadocno / sfaa010 / sfaa012 / kpsl / sfaa050 / sfaa068 / sfaastus / sfaa019 / sfaa020 / sfaa022 / sfaa023 / xmdd005
     * 注：计划档推荐工单 + 库存兜底（includeNoSourceStock）逻辑不在此 SQL 中，由 Controller 单独处理。
     */
    public String listSchedulableByItemBatch(final Map<String, Object> params) {
        int n = 0;
        Object cnt = params.get("keyCount");
        if (cnt instanceof Number) n = ((Number) cnt).intValue();
        else if (cnt != null) { try { n = Integer.parseInt(String.valueOf(cnt).trim()); } catch (Exception e) { n = 0; } }
        if (n <= 0) return "SELECT NULL AS sfaadocno FROM dual WHERE 1=0";

        StringBuilder in = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) in.append(",");
            in.append("#{k").append(i).append("item}");
        }

        StringBuilder sb = new StringBuilder();
        sb.append("select x.* ");
        sb.append("from ( ");
        sb.append("  select a.sfaadocno, a.sfaa010, a.sfaa012, a.sfaa022, a.sfaa023, ");
        sb.append("         NVL(M.kpsl, NVL(a.sfaa012,0) - NVL(a.sfaa050,0)) kpsl, ");
        sb.append("         a.sfaa050, a.sfaa019, a.sfaa020, a.sfaa068, a.sfaastus, ");
        sb.append("         NVL(d.xmdd005, 0) xmdd005 ");
        sb.append("  from sfaa_t a ");
        sb.append("  left join ( ");
        sb.append("    select sfahuc001, case when (sfahuc003 - 已排量) < 0 then 0 else (sfahuc003 - 已排量) end kpsl ");
        sb.append("    from ( select sfahuc001, sfahuc003, sum(NVL(sfahuc016,0)) 已排量, count(1) from sfahuc_t ");
        sb.append("            where sfahucent = TO_NUMBER(#{ent}) and sfahucsite = #{site} group by sfahuc001, sfahuc003 ) ");
        sb.append("  ) M on M.sfahuc001 = a.sfaadocno ");
        sb.append("  left join xmdd_t d on d.xmddent = a.sfaaent and d.xmdddocno = a.sfaa022 and d.xmddseq = a.sfaa023 ");
        sb.append("  where a.sfaaent = TO_NUMBER(#{ent}) and a.sfaasite = #{site} ");
        sb.append("    and a.sfaa010 IN (").append(in).append(") ");
        sb.append("    and (a.sfaadocdt IS NULL OR a.sfaadocdt >= ADD_MONTHS(TRUNC(SYSDATE), -12)) ");

        Object statusObj = params.get("sfaastus");
        if (statusObj != null && !String.valueOf(statusObj).trim().isEmpty()) {
            StringBuilder in2 = new StringBuilder("    and a.sfaastus IN (");
            boolean first = true;
            for (String t : String.valueOf(statusObj).split(",")) {
                String s = t.trim();
                if (!s.isEmpty() && s.matches("[A-Za-z0-9_]+")) {
                    if (!first) in2.append(",");
                    in2.append("'").append(s).append("'");
                    first = false;
                }
            }
            in2.append(") ");
            sb.append(in2.toString());
        }

        sb.append("    and (a.sfaa012 - NVL(d.xmdd005,0)) <> 0 ");
        sb.append("    and NVL(M.kpsl, NVL(a.sfaa012,0) - NVL(a.sfaa050,0)) > 0 ");
        sb.append("  order by a.sfaadocno ");
        sb.append(") x ");
        return sb.toString();
    }
}
