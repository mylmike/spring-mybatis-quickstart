package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 物料计划排程 sfakuc_t 动态 SQL 构造器。
 *
 * 判重口径（8 列）：sfakucent(账套) + sfakucsite(据点) + sfakuc004(订单号)
 *             + sfakuc005(订单序号) + sfakuc002(品号) + sfakuc001(请购单号)
 *             + sfakuc0012(请购序号) + sfakuc010(工单号)
 *
 * 【为什么加 sfakuc010】数据库实物主键 SFAKUC_PK 只有 4 列（账套+据点+请购单号+品号），
 * 不含订单序号/请购序号/工单号。同一请购单+品号在多个订单项次、多张工单下会撞主键，
 * 后写行 INSERT 报 ORA-00001 转 UPDATE 又因口径不一致匹配 0 行而被丢弃（典型：工单
 * YLM109-261000065 的下阶物料被序号1 的 YLM109-261000063 抢占，整张工单无展开数据）。
 * 需 DBA 把 SFAKUC_PK 扩成上面 8 列，代码判重口径同步跟上，才能真正「按工单分开算」。
 *
 * 说明：sfakuc0012 为请购序号列（与查询端 queryMaterialPlan 中
 *      SELECT s.sfakuc0012 AS pmseq 保持一致，即实际列名为 sfakuc0012）。
 */
public class SfakucSqlProvider {

    /** sfakuc020（是否关联请购单 Y/N）是否真实存在于 sfakuc_t。
     *  由 Controller 在保存/查询前按数据字典探测一次后写入；不存在时下列 SQL 不引用该列，
     *  避免 INSERT/UPDATE/SELECT 因 ORA-00904 直接失败（DBA 未加列时也能正常运行）。 */
    public static volatile boolean SFAKUC020_PRESENT = false;

    /** sfakuc021（库存总数量，物料成套计算时合计的库存数）是否存在。
     *  与 sfakuc020 同样按数据字典探测；列未就绪时 INSERT/UPDATE/SELECT 均不引用，
     *  避免 ORA-00904 使整轮自动计算失败。 */
    public static volatile boolean SFAKUC021_PRESENT = false;

    /** sfakuccrtdt/sfakuccrtid（创建时间/创建人）是否存在：新增行时写 sysdate + userid。
     *  同样按数据字典探测，列未就绪时 INSERT 不引用，避免 ORA-00904。 */
    public static volatile boolean SFAKUC_CRT_COLS_PRESENT = false;

    private static final String TABLE = "sfakuc_t";
    // 8 列判重：末尾 sfakuc010(工单号) 是区分「同订单项次+同品号+同请购单」多工单的关键列，
    // 缺它会导致后展开的工单行撞主键被丢弃；必须与 DBA 扩后的 SFAKUC_PK 列集一致。
    private static final List<String> PK_FIELDS = Arrays.asList(
            "sfakucent", "sfakucsite", "sfakuc004", "sfakuc005", "sfakuc002", "sfakuc001", "sfakuc0012", "sfakuc010");

    /** 主键列非空则 TRIM(col) = #{bind} 匹配，为空（空串/空引用）则视为 NULL 匹配。
     *  用 TRIM 是因为 ERP 主键列多为 CHAR 类型：已存数据会补尾空格，而 MyBatis 的 VARCHAR2 绑定变量
     *  走非补空格比较，直接 col = #{bind} 查不到，导致「判重」误判为不存在而 INSERT，触发 ORA-00001 主键冲突。
     *  TRIM 对 VARCHAR2 列也安全。 */
    private static void applyPkWhere(SQL sql, Map<String, Object> params) {
        for (String f : PK_FIELDS) {
            Object v = params.get(f);
            if (v != null && !"".equals(String.valueOf(v).trim())) {
                // 绑定值同样 TRIM：前端传值带首尾空格（如 '10 '）时，
                // TRIM(col)='10 ' 匹配不到库里 '10'，会误判「不存在」而 INSERT，触发 ORA-00001
                sql.WHERE("TRIM(" + f + ") = TRIM(#{" + f + "})");
            } else {
                sql.WHERE(f + " IS NULL");
            }
        }
    }

    /**
     * 按主键查询是否存在记录（用于保存时判重：存在则更新，不存在则插入）。
     */
    public String findByPk(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("*");
            FROM(TABLE);
            applyPkWhere(this, params);
        }}.toString();
    }

    /**
     * 新增：写入 7 主键列 + 值列(sfakuc003 请购单数量 / sfakuc006 需求日期 / sfakuc016 排程数量)
     *       + sfakuc011 订单需求数量(便于刷新后右表直接展示)
     *       + sfakuc010 工单号 / sfakuc012 开工日期 / sfakuc013 完工日期（点「>」从中间表 BOM 行同步带出）。
     * 说明：日期列(sfakuc006/sfakuc012/sfakuc013)前端以字符串 YYYY-MM-DD 传入，这里用 TO_DATE 显式转换，
     *       避免依赖会话 NLS_DATE_FORMAT 隐式转换（否则 'YYYY-MM-DD' 与 NLS 不匹配会报 ORA-01843）。
     *       空值/空串置 NULL（避免 TO_DATE('') 报 ORA-01858）。
     */
    public String insert(final Map<String, Object> params) {
        return new SQL() {{
            INSERT_INTO(TABLE);
            VALUES("sfakucent", "#{sfakucent}");
            VALUES("sfakucsite", "#{sfakucsite}");
            VALUES("sfakuc004", "#{sfakuc004}");
            VALUES("sfakuc005", "#{sfakuc005}");
            VALUES("sfakuc002", "#{sfakuc002}");
            VALUES("sfakuc001", "#{sfakuc001}");
            VALUES("sfakuc0012", "#{sfakuc0012}");
            VALUES("sfakuc003", "#{sfakuc003}");
            VALUES("sfakuc006", "CASE WHEN #{sfakuc006} IS NULL OR #{sfakuc006} = '' THEN NULL ELSE TO_DATE(#{sfakuc006}, 'YYYY-MM-DD') END");
            VALUES("sfakuc016", "#{sfakuc016}");
            VALUES("sfakuc011", "#{sfakuc011}");
            VALUES("sfakuc010", "#{sfakuc010}");
            VALUES("sfakuc012", "CASE WHEN #{sfakuc012} IS NULL OR #{sfakuc012} = '' THEN NULL ELSE TO_DATE(#{sfakuc012}, 'YYYY-MM-DD') END");
            VALUES("sfakuc013", "CASE WHEN #{sfakuc013} IS NULL OR #{sfakuc013} = '' THEN NULL ELSE TO_DATE(#{sfakuc013}, 'YYYY-MM-DD') END");
            VALUES("sfakuc014", "#{sfakuc014}");   // 工单未领量 = sfba013 - sfba016
            VALUES("sfakuc015", "#{sfakuc015}");   // 工单优先级 = 左表 sfahucseq
            VALUES("sfakuc009", "#{sfakuc009}");   // 已收货数量(自制件取对应工单入库数)
            VALUES("sfakuc017", "#{sfakuc017}");   // 库存可供应量
            VALUES("sfakuc018", "#{sfakuc018}");   // 成套数
            VALUES("sfakucstus", "NVL(TRIM(#{sfakucstus}), 'N')"); // 审核码：未传默认 N
            if (SFAKUC020_PRESENT) VALUES("sfakuc020", "#{sfakuc020}"); // 是否关联请购单 Y/N
            if (SFAKUC021_PRESENT) VALUES("sfakuc021", "#{sfakuc021}"); // 库存总数量（成套计算时合计）
            // 新增行写创建时间/创建人：时间取数据库 sysdate、账号取前端传入的 userid；
            // 这两列只在 INSERT 写，UPDATE 不动（与 sfahuc_t 口径一致）
            if (SFAKUC_CRT_COLS_PRESENT) {
                VALUES("sfakuccrtdt", "SYSTIMESTAMP");
                VALUES("sfakuccrtid", "#{userid}");
            }
        }}.toString();
    }

    /**
     * 批量新增：每批一条 SQL 写入多行，避免逐行 INSERT 的网络往返。
     *
     * 【为什么用 INSERT ... SELECT ... UNION ALL，而不是 INSERT ALL】
     * Oracle 的 APPEND 直路径插入只对「单表 INSERT ... SELECT」生效；
     * INSERT ALL / INSERT FIRST 属于多表插入(multitable insert)，Oracle 明确不支持与
     * direct-path INSERT 并用，hint 会被静默忽略而退回常规路径（每行生成 redo + 维护唯一索引），
     * 实测 1 万行仍需 40s+。改成单表 INSERT ... SELECT（多行用 UNION ALL 拼接）后，APPEND 才真正
     * 走直路径：绕过 buffer cache、大幅减少 redo，写入从几十秒降到秒级。
     *
     * 注意：直路径插入后同一事务内不能再 DML 该表（ORA-12838），调用方必须让每批在独立事务中提交。
     * 仅用于「自动计算全量保存」路径（先 clear 整表，无主键冲突）；手动保存走逐行 insert，不走这里。
     *
     * 参数：list = List 映射，元素字段与 insert 相同。
     */
    public String insertBatch(final Map<String, Object> params) {
        Object raw = params.get("list");
        List<?> list = (raw instanceof List) ? (List<?>) raw : java.util.Collections.emptyList();
        if (list.isEmpty()) {
            return "SELECT 1 FROM DUAL WHERE 1 = 0";
        }
        // 列定义（INTO 后只声明一次，所有 SELECT 行共享，列数与每行 SELECT 值列表严格对齐）
        StringBuilder cols = new StringBuilder();
        cols.append("sfakucent, sfakucsite, sfakuc004, sfakuc005, sfakuc002, sfakuc001, sfakuc0012, ")
            .append("sfakuc003, sfakuc006, sfakuc016, sfakuc011, sfakuc010, sfakuc012, sfakuc013, ")
            .append("sfakuc014, sfakuc015, sfakuc009, sfakuc017, sfakuc018, sfakucstus")
            .append(SFAKUC020_PRESENT ? ", sfakuc020" : "")
            .append(SFAKUC021_PRESENT ? ", sfakuc021" : "")
            .append(SFAKUC_CRT_COLS_PRESENT ? ", sfakuccrtdt, sfakuccrtid" : "");

        StringBuilder sb = new StringBuilder();
        sb.append("INSERT /*+ APPEND */ INTO ").append(TABLE).append(" (").append(cols).append(") ");
        for (int i = 0; i < list.size(); i++) {
            String p = "list[" + i + "].";
            if (i > 0) sb.append("UNION ALL ");
            sb.append("SELECT ")
              .append("#{").append(p).append("sfakucent}, ")
              .append("#{").append(p).append("sfakucsite}, ")
              .append("#{").append(p).append("sfakuc004}, ")
              .append("#{").append(p).append("sfakuc005}, ")
              .append("#{").append(p).append("sfakuc002}, ")
              .append("#{").append(p).append("sfakuc001}, ")
              .append("#{").append(p).append("sfakuc0012}, ")
              .append("#{").append(p).append("sfakuc003}, ")
              .append("CASE WHEN #{").append(p).append("sfakuc006} IS NULL OR #{").append(p)
              .append("sfakuc006} = '' THEN NULL ELSE TO_DATE(#{").append(p).append("sfakuc006}, 'YYYY-MM-DD') END, ")
              .append("#{").append(p).append("sfakuc016}, ")
              .append("#{").append(p).append("sfakuc011}, ")
              .append("#{").append(p).append("sfakuc010}, ")
              .append("CASE WHEN #{").append(p).append("sfakuc012} IS NULL OR #{").append(p)
              .append("sfakuc012} = '' THEN NULL ELSE TO_DATE(#{").append(p).append("sfakuc012}, 'YYYY-MM-DD') END, ")
              .append("CASE WHEN #{").append(p).append("sfakuc013} IS NULL OR #{").append(p)
              .append("sfakuc013} = '' THEN NULL ELSE TO_DATE(#{").append(p).append("sfakuc013}, 'YYYY-MM-DD') END, ")
              .append("#{").append(p).append("sfakuc014}, ")
              .append("#{").append(p).append("sfakuc015}, ")
              .append("#{").append(p).append("sfakuc009}, ")
              .append("#{").append(p).append("sfakuc017}, ")
              .append("#{").append(p).append("sfakuc018}, ")
              .append("NVL(TRIM(#{").append(p).append("sfakucstus}), 'N')")
              .append(SFAKUC020_PRESENT ? ", #{" + p + "sfakuc020}" : "")
              .append(SFAKUC021_PRESENT ? ", #{" + p + "sfakuc021}" : "")
              .append(SFAKUC_CRT_COLS_PRESENT ? ", SYSTIMESTAMP, #{" + p + "userid}" : "")
              .append(" FROM DUAL ");
        }
        return sb.toString();
    }

    /**
     * 按 8 列主键更新：只更新值列 sfakuc003 / sfakuc006 / sfakuc016 / sfakuc012 / sfakuc013 等；
     * sfakuc010 已加入判重主键，只能进 WHERE（applyPkWhere），不能再出现在 SET 里，
     * 否则「按工单分开」的行会被互相覆盖。日期列用 TO_DATE 显式转换 + 空值兜底。
     */
    public String updateByPk(final Map<String, Object> params) {
        return new SQL() {{
            UPDATE(TABLE);
            SET("sfakuc003 = #{sfakuc003}");
            SET("sfakuc006 = CASE WHEN #{sfakuc006} IS NULL OR #{sfakuc006} = '' THEN NULL ELSE TO_DATE(#{sfakuc006}, 'YYYY-MM-DD') END");
            SET("sfakuc016 = #{sfakuc016}");
            // sfakuc010(工单号) 现在是主键列：由 applyPkWhere 放进 WHERE，不再 SET
            SET("sfakuc012 = CASE WHEN #{sfakuc012} IS NULL OR #{sfakuc012} = '' THEN NULL ELSE TO_DATE(#{sfakuc012}, 'YYYY-MM-DD') END");
            SET("sfakuc013 = CASE WHEN #{sfakuc013} IS NULL OR #{sfakuc013} = '' THEN NULL ELSE TO_DATE(#{sfakuc013}, 'YYYY-MM-DD') END");
            SET("sfakuc014 = #{sfakuc014}");       // 工单未领量 = sfba013 - sfba016
            SET("sfakuc015 = #{sfakuc015}");       // 工单优先级 = 左表 sfahucseq
            SET("sfakuc009 = #{sfakuc009}");       // 已收货数量
            SET("sfakuc017 = #{sfakuc017}");       // 库存可供应量
            SET("sfakuc018 = #{sfakuc018}");       // 成套数
            SET("sfakucstus = NVL(TRIM(#{sfakucstus}), 'N')"); // 审核码：未传默认 N
            if (SFAKUC020_PRESENT) SET("sfakuc020 = #{sfakuc020}"); // 是否关联请购单 Y/N
            if (SFAKUC021_PRESENT) SET("sfakuc021 = #{sfakuc021}"); // 库存总数量（成套计算时合计）
            applyPkWhere(this, params);
        }}.toString();
    }

    /**
     * 按主键删除：存在才删（DELETE 语句本身即“存在才删”语义，无匹配行时影响 0 行）。
     */
    public String deleteByPk(final Map<String, Object> params) {
        return new SQL() {{
            DELETE_FROM(TABLE);
            applyPkWhere(this, params);
        }}.toString();
    }

    /**
     * 「自动计算物料齐套性」：计算前清空当前账套 + 营运据点下的全部 sfakuc_t 记录。
     * 仅按 ent/site 过滤；sfakucent 为数值列，sfakucsite 为 CHAR 列需 TRIM 对齐尾空格。
     */
    public String clearByEntSite(final Map<String, Object> params) {
        return new SQL() {{
            DELETE_FROM(TABLE);
            WHERE("sfakucent = TO_NUMBER(#{ent})");
            WHERE("TRIM(sfakucsite) = TRIM(#{site})");
        }}.toString();
    }

    /**
     * 物料计划排程：按「订单号 + 订单序号」查询前期已排好的物料计划档 sfakuc_t。
     *
     * 关联：
     *   - imaal_t：品号描述（按语言 lang，默认 zh_CN），与前端查询条件一致；左连接，不影响主表行数
     *   - pmdb_t：请购单身（pmdbdocno=sfakuc001 请购单号, pmdbseq=sfakuc0012 请购序号），取 请购单数量(pmdb006)
     *   - pmdo_t：已收货数量(pmdo015)，通过 pmdp_t(采购单第4身) 由请购单号+序号 反查，
     *             用相关子查询按「请购单号+序号」聚合 SUM(pmdo015)，避免 1:N 行被放大
     *
     * 返回字段（统一英文别名，避免 Oracle 大小写/中文别名歧义）：
     *   orderno   = sfakuc004 订单号
     *   orderseq  = sfakuc005 订单序号
     *   itemno    = sfakuc002 品号
     *   orderqty  = sfakuc011 订单需求量
     *   pmdocno   = sfakuc001 请购单号
     *   pmseq     = sfakuc0012 请购序号
     *   planqty   = sfakuc016 排程数量
     *   reqdate   = sfakuc006 需求日期(YYYY-MM-DD)
     *   pmdbqty   = pmdb006  请购单数量
     *   recvqty   = pmdo015  已收货数量(聚合)
     *   sfaadocno = sfakuc010 工单号（点「>」从中间表带出）
     *   sfaa019   = sfakuc012 开工日期(YYYY-MM-DD)
     *   sfaa020   = sfakuc013 完工日期(YYYY-MM-DD)
     *   unissuedQty = sfakuc014 工单未领量(保存时写入，刷新后回显)
     *   sfakuc015  = 工单优先级(左表 sfahucseq，保存时写入，刷新后回显)
     */
    public String queryMaterialPlan(final Map<String, Object> params) {
        String inner = new SQL() {{
            SELECT("s.sfakuc004 AS orderno");                 // 订单号
            SELECT("s.sfakuc005 AS orderseq");                // 订单序号
            SELECT("s.sfakuc002 AS itemno");                  // 品号
            SELECT("s.sfakuc011 AS orderqty");                // 订单需求量
            SELECT("s.sfakuc001 AS pmdocno");                 // 请购单号
            SELECT("s.sfakuc0012 AS pmseq");                   // 请购序号
            SELECT("s.sfakuc016 AS planqty");                 // 排程数量
            SELECT("TO_CHAR(s.sfakuc006, 'YYYY-MM-DD') AS reqdate"); // 需求日期
            SELECT("s.sfakuc010 AS sfaadocno");               // 工单号
            SELECT("TO_CHAR(s.sfakuc012, 'YYYY-MM-DD') AS sfaa019"); // 开工日期
            SELECT("TO_CHAR(s.sfakuc013, 'YYYY-MM-DD') AS sfaa020"); // 完工日期
            SELECT("s.sfakuc014 AS unissuedQty");     // 工单未领量（保存时写入 sfakuc014）
            SELECT("s.sfakuc015 AS sfakuc015");       // 工单优先级（保存时写入 sfakuc015）
            SELECT("s.sfakuc009 AS sfakuc009");       // 已收货数量（自制件对应工单入库数）
            SELECT("s.sfakuc017 AS availQty");        // 库存可供应量
            SELECT("s.sfakuc018 AS kitQty");          // 成套数
            SELECT("s.sfakuc019 AS kitFlag");         // 是否齐套 Y/N（自动计算回写）
            SELECT("s.sfakucstus AS sfakucstus");     // 审核码 Y/N（点「审核」回写）
            if (SFAKUC020_PRESENT) SELECT("s.sfakuc020 AS sfakuc020"); // 是否关联请购单 Y/N
            if (SFAKUC021_PRESENT) SELECT("s.sfakuc021 AS stockQty");   // 库存总数量（成套计算时写入）
            SELECT("pd.pmdb006 AS pmdbqty");                  // 请购单数量
            // 采购回复备注(pmdnud002)与已收货数量(recvqty)已从 SQL 移除：
            // 原先是逐行相关子查询，全量查询时每行执行 2 次，造成超时；
            // 现由 Controller 针对当前页的请购单号+序号批量聚合补值（每批一次 SQL）
            SELECT("im.imaal003 AS itemName");                 // 品名
            SELECT("im.imaal004 AS itemSpec");                 // 规格
            FROM("sfakuc_t s");
            // 品号描述：左连接，按语言 lang（前端可传，默认 zh_CN）
            LEFT_OUTER_JOIN("imaal_t im ON im.imaalent = s.sfakucent AND im.imaal001 = s.sfakuc002 AND im.imaal002 = #{lang}");
            // 请购单身：1:1（按请购单号+序号），取 请购单数量(pmdb006)
            LEFT_OUTER_JOIN("pmdb_t pd ON pd.pmdbent = s.sfakucent AND pd.pmdbdocno = s.sfakuc001 AND pd.pmdbseq = s.sfakuc0012");
            WHERE("s.sfakucent = #{ent}");
            // ERP 单据列多为 CHAR：已存值带尾空格，VARCHAR2 绑定变量走非补空格比较会查不到；
            // 与 findByPk/applyPkWhere 的判重口径一致，统一用 TRIM 对齐
            WHERE("TRIM(s.sfakucsite) = TRIM(#{site})");
            // 右表「查询」默认来源：左表记录的（工单号+订单号+订单序号）三键，
            // 精确匹配该工单自己的物料行（同订单项次多工单共享行时不会把其他工单行带进来）。
            // 三组平行 List 由 Controller 拆分写入，用独立占位符 lw0/lw0o/lw0s... 拼 (wo AND ord AND seq) OR ...
            List<?> leftWos = (List<?>) params.get("leftWos");
            List<?> leftOrds = (List<?>) params.get("leftOrds");
            List<?> leftSeqs = (List<?>) params.get("leftSeqs");
            List<?> leftItems = (List<?>) params.get("leftItems");
            if (leftWos != null && !leftWos.isEmpty()) {
                StringBuilder keys = new StringBuilder("(");
                for (int i = 0; i < leftWos.size(); i++) {
                    if (i > 0) keys.append(" OR ");
                    keys.append("(TRIM(s.sfakuc010) = TRIM(#{lw").append(i).append("})")
                        .append(" AND TRIM(s.sfakuc004) = TRIM(#{lw").append(i).append("o})")
                        .append(" AND TRIM(s.sfakuc005) = TRIM(#{lw").append(i).append("s})");
                    // 第4段品号可选：库存项工单号='库存'/'可供应库存'，同订单项次有多个品号行，需带品号精确定位。
                    // 兼容原三键（item 为空时不拼该条件）。
                    if (leftItems != null && i < leftItems.size()
                            && leftItems.get(i) != null && !String.valueOf(leftItems.get(i)).trim().isEmpty()) {
                        keys.append(" AND TRIM(s.sfakuc002) = TRIM(#{lw").append(i).append("i})");
                    }
                    keys.append(")");
                }
                WHERE(keys.append(")").toString());
            } else {
            // 未录订单条件时按左侧车间排程的工单号(sfakuc010)批量过滤；
            // 每个工单号用独立占位符 wo0/wo1...（Controller 已写入 params），避免依赖 OGNL 索引语法
            List<?> workOrders = (List<?>) params.get("workOrders");
            if (workOrders != null && !workOrders.isEmpty()) {
                StringBuilder in = new StringBuilder();
                for (int i = 0; i < workOrders.size(); i++) {
                    if (i > 0) in.append(",");
                    in.append("TRIM(#{wo").append(i).append("})");
                }
                WHERE("TRIM(s.sfakuc010) IN (" + in + ")");
            } else if (hasText(params.get("orderNo")) && hasText(params.get("orderSeq"))) {
                WHERE("TRIM(s.sfakuc004) = TRIM(#{orderNo})");
                WHERE("TRIM(s.sfakuc005) = TRIM(#{orderSeq})");
            }
            }
            // 右表独立查询：生产料号是「工单产品品号」(sfahuc002)，不是物料行品号(sfakuc002)，
            // 需按工单主键关联 sfahuc_t 过滤
            if (hasText(params.get("itemNo"))) {
                WHERE("EXISTS (SELECT 1 FROM sfahuc_t h2 "
                        + "WHERE h2.sfahucent = s.sfakucent AND h2.sfahucsite = s.sfakucsite "
                        + "AND TRIM(h2.sfahuc001) = TRIM(s.sfakuc010) "
                        + "AND TRIM(h2.sfahuc002) = TRIM(#{itemNo}))");
            }
            if (hasText(params.get("workOrderNo"))) {
                WHERE("TRIM(s.sfakuc010) = TRIM(#{workOrderNo})");
            }
            // 状态码 / 工单日期在工单主档 sfaa_t：EXISTS 走 SFAA_PK，避免 1:N 放大主表行。
            // 成本中心不用 sfaa068（工单开立部门），改用排程档 sfahuc_t.sfahuc008，见下方 hasCc 注释。
            List<?> costCenters = (List<?>) params.get("costCenters");
            List<?> statuses = (List<?>) params.get("statuses");
            boolean hasCc = costCenters != null && !costCenters.isEmpty();
            boolean hasSt = statuses != null && !statuses.isEmpty();
            boolean hasDocStart = hasText(params.get("sfaadocdt_start"));
            boolean hasDocEnd = hasText(params.get("sfaadocdt_end"));
            boolean hasStart = hasText(params.get("sfaa019_start"));
            boolean hasStartEnd = hasText(params.get("sfaa019_end"));
            boolean hasEnd = hasText(params.get("sfaa020_start"));
            boolean hasEndEnd = hasText(params.get("sfaa020_end"));
            if (hasCc || hasSt || hasDocStart || hasDocEnd || hasStart || hasStartEnd || hasEnd || hasEndEnd) {
                StringBuilder ex = new StringBuilder();
                ex.append("EXISTS (SELECT 1 FROM sfahuc_t h ");
                ex.append("JOIN sfaa_t a ON a.sfaaent = h.sfahucent AND a.sfaasite = h.sfahucsite ")
                  .append("AND a.sfaadocno = h.sfahuc001 ");
                ex.append("WHERE h.sfahucent = s.sfakucent AND h.sfahucsite = s.sfakucsite ")
                  .append("AND TRIM(h.sfahuc001) = TRIM(s.sfakuc010) ");
                if (hasCc) {
                    // 2026-11-28 口径对齐：成本中心过滤从 sfaa_t.sfaa068（工单主档/开立部门）改为
                    // sfahuc_t.sfahuc008（排程时选的站点/成本中心），与左表「车间计划排程」/querySfahuc
                    // 的过滤口径完全一致。原因：工单主档部门与排程部门可能不同，原口径会出现
                    // 「右表按成本中心查出左表没有的订单」（工单主档是该部门但排程在别的部门），反之亦然。
                    // 注意 EXISTS 里 h = sfahuc_t（按 工单号=sfakuc010 关联），同一工单多品号行时
                    // 任一行命中即通过（EXISTS 语义），与原来按 sfaa068 单值判断基本等价。
                    ex.append("AND h.sfahuc008 IN (");
                    for (int i = 0; i < costCenters.size(); i++) {
                        if (i > 0) ex.append(",");
                        ex.append("#{cc").append(i).append("}");
                    }
                    ex.append(") ");
                }
                if (hasSt) {
                    ex.append("AND a.sfaastus IN (");
                    for (int i = 0; i < statuses.size(); i++) {
                        if (i > 0) ex.append(",");
                        ex.append("#{st").append(i).append("}");
                    }
                    ex.append(") ");
                }
                if (hasDocStart) ex.append("AND a.sfaadocdt >= TO_DATE(SUBSTR(NULLIF(#{sfaadocdt_start},''),1,10),'YYYY-MM-DD') ");
                if (hasDocEnd) ex.append("AND a.sfaadocdt <= TO_DATE(SUBSTR(NULLIF(#{sfaadocdt_end},''),1,10),'YYYY-MM-DD') ");
                if (hasStart) ex.append("AND a.sfaa019 >= TO_DATE(SUBSTR(NULLIF(#{sfaa019_start},''),1,10),'YYYY-MM-DD') ");
                if (hasStartEnd) ex.append("AND a.sfaa019 <= TO_DATE(SUBSTR(NULLIF(#{sfaa019_end},''),1,10),'YYYY-MM-DD') ");
                if (hasEnd) ex.append("AND a.sfaa020 >= TO_DATE(SUBSTR(NULLIF(#{sfaa020_start},''),1,10),'YYYY-MM-DD') ");
                if (hasEndEnd) ex.append("AND a.sfaa020 <= TO_DATE(SUBSTR(NULLIF(#{sfaa020_end},''),1,10),'YYYY-MM-DD') ");
                ex.append(")");
                WHERE(ex.toString());
            }
            // 分批加载：按 订单号+订单序号+请购单号+请购序号+品号 排序
            ORDER_BY("TRIM(s.sfakuc004), TRIM(s.sfakuc005), TRIM(s.sfakuc001), "
                    + "TRIM(s.sfakuc0012), TRIM(s.sfakuc002)");
        }}.toString();
        // 行数上限：默认 1000 行/页（Controller 传 rowLimit = 页大小 + 1 用于判断是否还有下一页）
        int limit = 1000;
        Object rl = params.get("rowLimit");
        if (rl instanceof Number) limit = ((Number) rl).intValue();
        if (limit <= 0) limit = 1000;
        if (limit > 5000) limit = 5000;
        // 翻页：Oracle 不支持行值比较(ORA-01796)，用 ROWNUM 包裹实现 offset 分页
        int offset = 0;
        Object offObj = params.get("offset");
        if (offObj instanceof Number) offset = Math.max(0, ((Number) offObj).intValue());
        if (offset > 0) {
            return "SELECT * FROM (SELECT q.*, ROWNUM rn FROM (" + inner + ") q) "
                    + "WHERE rn > " + offset + " AND rn <= " + (offset + limit) + " ORDER BY rn";
        }
        return "SELECT * FROM (" + inner + ") WHERE ROWNUM <= " + limit;
    }

    /** 参数是否有效：null / 空串 / 纯空白 视为未传 */
    private static boolean hasText(Object v) {
        return v != null && !"".equals(String.valueOf(v).trim());
    }
}
