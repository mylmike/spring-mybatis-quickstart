package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import com.itheima.pojo.sfahuc;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * sfahuc_t 相关动态 SQL 构造器
 * 空值约定：可选条件参数为 null / 空串 / 纯空白 时，视为该项条件未设置，不拼接 where 条件
 */
public class SfahucSqlProvider {

    /** 可选查询条件（顺序即 where 拼接顺序），前端未传 / 空值 时不拼接 */
    private static final List<String> CONDITION_FIELDS = Arrays.asList(
            "sfahucdocno",   // 单号
            "sfahuc004",     // 订单号
            "sfahuc005",     // 订单序号
            "sfahuc001"      // 工单号
    );
    // 注：成本中心 sfahuc008 不在此列表，改为下方逗号分隔 IN 查询（见循环后处理）

    /** sfaa_t 左连接条件：主查询与排产子表共用（别名约定 h = sfahuc_t、a = sfaa_t） */
    private static final String SFAA_JOIN = "sfaa_t a ON a.sfaaent = h.sfahucent " +
                                            "AND a.sfaasite = h.sfahucsite " +
                                            "AND a.sfaadocno = h.sfahuc001";
    /** 2026-11-26 成本中心名称关联：ooefl_t.ooefl001 = sfahuc_t.sfahuc008（成本中心编号），中文语种。
     *  主查询返回名称 + 排产子表子查询按名称过滤都用它，两边保持同一 JOIN。 */
    private static final String OOEFL_JOIN = "ooefl_t o ON o.ooeflent = h.sfahucent " +
                                             "AND o.ooefl001 = h.sfahuc008 " +
                                             "AND o.ooefl002 = 'zh_CN'";

    /**
     * 按条件查询 sfahuc_t 明细（主表，不展开排产子表）
     * 固定条件：
     *   sfahucent 账套，数值型，Controller 保证有值（默认 60）
     *   sfahucsite 营运据点，Controller 保证有值（默认 NBYL）
     * 可选条件（CONDITION_FIELDS）：
     *   null / 空串 / 纯空白 均视为条件未设置，不拼接 where
     * 固定排序：order by sfahucseq
     */
    public String listByDocno(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("h.*");
            // 工单结案状态 sfaastus 取自 sfaa_t（无需新表，LEFT JOIN 即可）
            SELECT("a.sfaastus AS SFAASTUS");
            // 入库数量 sfaa050、余量 = 订单量(sfaa012) - 入库量(sfaa050)，均取自 sfaa_t
            SELECT("a.sfaa050 AS SFAA050");
            SELECT("a.sfaa049 AS SFAA049");   // 已发料套数（取自 sfaa_t）
            SELECT("NVL(a.sfaa012, 0) - NVL(a.sfaa050, 0) AS YULIANG");
            // 客户简称(pmaal004) / 业务员(ooag011)：经订单单头档 xmda_t 关联 pmaal_t / ooag_t 取得
            SELECT("p.pmaal004 AS PMAAL004");
            SELECT("g.ooag011 AS OOAG011");
            // 出货日期(xmdc012)：经订单单身档 xmdc_t 关联取得（按 订单号+订单序号）
            SELECT("x.xmdc012 AS XMDC012");
            // 2026-11-26 成本中心名称（按 sfahuc008=ooefl001 关联 ooefl_t 中文名）
            SELECT("o.ooefl003 AS COSTCENTERNAME");
            // 2026-11-28 左表行背景状态（用户口径）：
            //   sfahuc024（最后一次自动计算日期）为空 → 'new'（新增/从未计算记录，浅蓝绿色）；
            //   sfahuc024 < sfahucmoddt（计算后又被修改）→ 'modified'（浅黄色）。
            // 直接在 SQL 里用 TIMESTAMP(0) 原生比较，避免把日期转成字符串后格式/精度不一致误判；
            // 两列都是 TIMESTAMP(0)（秒级），比较结果确定。
            // 另返回 TO_CHAR 到秒的字符串，仅供前端排查/展示，不参与判定。
            SELECT("CASE WHEN h.sfahuc024 IS NULL THEN 'new' "
                    + "WHEN h.sfahucmoddt IS NOT NULL AND h.sfahuc024 < h.sfahucmoddt THEN 'modified' "
                    + "ELSE '' END AS CALCSTATUS");
            SELECT("TO_CHAR(h.sfahuc024, 'YYYY-MM-DD HH24:MI:SS') AS CALCDATESTR");
            SELECT("TO_CHAR(h.sfahucmoddt, 'YYYY-MM-DD HH24:MI:SS') AS MODDATESTR");
            // 人数(sfahuc012)、工作时长(sfahuc013)、UPPH(sfahuc014) 均为主表 sfahuc_t 自有列；
            // 日产量(sfahuc015) = 人数 * 工作时长 * UPPH，由 Controller 计算后返回（避免与 h.* 的 sfahuc015 列重名冲突）
            FROM("sfahuc_t h");
            // LEFT JOIN 工单主表 sfaa_t 取工单结案状态（ent=账套、site=据点、sfaadocno=工单号=sfahuc001），无匹配时 sfaastus 为 NULL
            LEFT_OUTER_JOIN(SFAA_JOIN);
            // 订单单头档 xmda_t（ent=账套、site=据点、xmdadocno=订单号 sfahuc004）
            LEFT_OUTER_JOIN("xmda_t d ON d.xmdaent = h.sfahucent AND d.xmdasite = h.sfahucsite AND d.xmdadocno = h.sfahuc004");
            // 客户简称：pmaalent=账套、pmaal001=客户编号(xmda004)
            // PMAAL_PK=(pmaalent,pmaal001,pmaal002)，第三列是语种；必须限定 'zh_CN'，
            // 否则同一客户的多语种档会把主表 1 行复制成多行（右表行数/合计全部翻倍）。
            LEFT_OUTER_JOIN("pmaal_t p ON p.pmaalent = h.sfahucent AND p.pmaal001 = d.xmda004 AND p.pmaal002 = 'zh_CN'");
            // 业务员：ooagent=账套、ooag001=业务员编号(xmda002)
            LEFT_OUTER_JOIN("ooag_t g ON g.ooagent = h.sfahucent AND g.ooag001 = d.xmda002");
            // 出货日期：xmdcent=账套、xmdcsite=据点、xmdcdocno=订单号(sfahuc004)、xmdcseq=订单序号(sfahuc005)
            LEFT_OUTER_JOIN("xmdc_t x ON x.xmdcent = h.sfahucent AND x.xmdcsite = h.sfahucsite AND x.xmdcdocno = h.sfahuc004 AND x.xmdcseq = h.sfahuc005");
            LEFT_OUTER_JOIN(OOEFL_JOIN);
            for (String cond : buildConditions(params)) {
                WHERE(cond);
            }
            ORDER_BY("h.sfahucseq");
        }}.toString();
    }

    /**
     * 主查询与排产子表共用的过滤条件（别名约定：h = sfahuc_t，a = sfaa_t）。
     * 抽出来是为了让 listSfajucPlan 与主查询保持完全一致的筛选范围，避免排产子表全据点扫描 sfajuc_t。
     */
    private List<String> buildConditions(final Map<String, Object> params) {
        List<String> conds = new ArrayList<>();
        // 固定条件：账套（数值型）、营运据点
        conds.add("h.sfahucent = TO_NUMBER(#{sfahucent})");
        conds.add("h.sfahucsite = #{sfahucsite}");
        // 可选条件
        for (String field : CONDITION_FIELDS) {
            if (hasText(params.get(field))) {
                conds.add("h." + field + " = #{" + field + "}");
            }
        }
        // 成本中心 sfahuc008 支持逗号分隔多值 IN 查询（如 'A18,A15,A16,A17' -> IN ('A18','A15','A16','A17')）
        // 仅允许字母数字/下划线，防 SQL 注入；含非法字符的值忽略，全部非法则该条件不拼接
        String ccIn = buildInList(params.get("sfahuc008"), "h.sfahuc008");
        if (ccIn != null) {
            conds.add(ccIn);
        }
        // 2026-11-26 右表查询：品号（精确）、成本中心名称（模糊，取自 ooefl_t.ooefl003）
        if (hasText(params.get("sfahuc002"))) {
            conds.add("h.sfahuc002 = #{sfahuc002}");
        }
        if (hasText(params.get("costCenterName"))) {
            // 用 LIKE 模糊匹配，值由 Controller 包好 %...%，避免拼接用户输入
            conds.add("o.ooefl003 LIKE #{costCenterName}");
        }
        // 工单主表 sfaa_t（LEFT JOIN 的 a 表）的日期/状态过滤。
        // 工单号='库存'/'可供应库存' 都是「库存供应」伪工单，sfaa_t 里没有对应主档，LEFT JOIN 后 a.* 全为 NULL，
        // 若把下面这些 a.* 条件直接 AND 进 WHERE，这类行会被全部过滤掉（左表查不出来，自然也点不到）。
        // 故先收集成一组，最后以「库存类伪工单放行 OR 满足全部工单主档条件」整体拼入 WHERE；
        // 主表自身的条件（账套/据点/单号/订单/成本中心）仍逐条 AND，对库存行照常生效。
        List<String> sfaaConds = new ArrayList<>();
        if (hasText(params.get("sfaadocdt_start"))) {
            sfaaConds.add("a.sfaadocdt >= TO_DATE(SUBSTR(NULLIF(#{sfaadocdt_start},''),1,10),'YYYY-MM-DD')");
        }
        if (hasText(params.get("sfaadocdt_end"))) {
            sfaaConds.add("a.sfaadocdt <= TO_DATE(SUBSTR(NULLIF(#{sfaadocdt_end},''),1,10),'YYYY-MM-DD')");
        }
        if (hasText(params.get("sfaa019_start"))) {
            sfaaConds.add("a.sfaa019 >= TO_DATE(SUBSTR(NULLIF(#{sfaa019_start},''),1,10),'YYYY-MM-DD')");
        }
        if (hasText(params.get("sfaa019_end"))) {
            sfaaConds.add("a.sfaa019 <= TO_DATE(SUBSTR(NULLIF(#{sfaa019_end},''),1,10),'YYYY-MM-DD')");
        }
        if (hasText(params.get("sfaa020_start"))) {
            sfaaConds.add("a.sfaa020 >= TO_DATE(SUBSTR(NULLIF(#{sfaa020_start},''),1,10),'YYYY-MM-DD')");
        }
        if (hasText(params.get("sfaa020_end"))) {
            sfaaConds.add("a.sfaa020 <= TO_DATE(SUBSTR(NULLIF(#{sfaa020_end},''),1,10),'YYYY-MM-DD')");
        }
        // 生产日期范围（prod_start=最小值, prod_end=最大值）：「区间重叠」语义
        //   工单生产期 [sfaa019, sfaa020] 与筛选期 [prod_start, prod_end] 有交集即返回：
        //   sfaa019 <= prod_end 且 sfaa020 >= prod_start
        if (hasText(params.get("prod_start"))) {
            sfaaConds.add("a.sfaa020 >= TO_DATE(SUBSTR(NULLIF(#{prod_start},''),1,10),'YYYY-MM-DD')");
        }
        if (hasText(params.get("prod_end"))) {
            sfaaConds.add("a.sfaa019 <= TO_DATE(SUBSTR(NULLIF(#{prod_end},''),1,10),'YYYY-MM-DD')");
        }
        // 状态码过滤：支持逗号分隔多状态，如 'F,N,M' -> a.sfaastus IN ('F','N','M')
        String statusIn = buildInList(params.get("sfaastus"), "a.sfaastus");
        if (statusIn != null) {
            sfaaConds.add(statusIn);
        }
        if (!sfaaConds.isEmpty()) {
            // TRIM 是因 ERP 单据列多为 CHAR，存值可能带尾空格；该分支仅对库存类伪工单放行，
            // 固定条件 h.sfahucent / h.sfahucsite 仍可走 sfahuc_t 主键索引前缀
            conds.add("(TRIM(h.sfahuc001) IN ('库存', '可供应库存') OR (" + String.join(" AND ", sfaaConds) + "))");
        }
        return conds;
    }

    /**
     * 构造逗号分隔多值的 IN 条件，如 'A18,A15' -> h.sfahuc008 IN ('A18','A15')。
     * 单值也走 IN（IN ('A18')），仅允许字母数字下划线防止拼接 SQL 注入；
     * 全部非法则返回 null，表示该项条件不拼接。
     */
    private String buildInList(Object val, String column) {
        if (!hasText(val)) {
            return null;
        }
        StringBuilder inSql = new StringBuilder(column).append(" IN (");
        boolean first = true;
        for (String t : String.valueOf(val).split(",")) {
            String s = t.trim();
            if (!s.isEmpty() && s.matches("[A-Za-z0-9_]+")) {
                if (!first) {
                    inSql.append(",");
                }
                inSql.append("'").append(s).append("'");
                first = false;
            }
        }
        return first ? null : inSql.append(")").toString();
    }

    /**
     * 查询 sfajuc_t 按 工单号(sfajuc001) + 产线(sfajuc004) + 排产日期(TRUNC(sfajuc007)) 汇总的排产数量。
     * 用于挂到 sfahuc_t 主表记录下、作为「排产子表」返回（一对多：一个工单+产线可对应多天排产）。
     * 固定条件：sfajucent（默认 60）、sfajucsite（默认 NBYL），由 Controller 保证有值。
     * 返回列：sfajuc001(工单号)、sfajuc004(产线)、PAICHANDATE(排产日期 YYYY-MM-DD)、PAICHANQTY(排产数量 SUM)
     * 筛选范围：与主查询 listByDocno 完全一致（共用 buildConditions），只统计主查询命中的工单。
     */
    public String listSfajucPlan(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("j.sfajuc001");
            SELECT("j.sfajuc004");
            SELECT("TO_CHAR(TRUNC(j.sfajuc007),'YYYY-MM-DD') AS PAICHANDATE");
            SELECT("SUM(j.sfajuc003) AS PAICHANQTY");
            FROM("sfajuc_t j");
            // 与主查询一致的筛选范围：只取主查询命中的工单，避免全据点扫描 sfajuc_t。
            // 用 IN 子查询而不是 JOIN sfahuc_t：同一工单在 sfahuc_t 中可能有多行（多品号），
            // 直接 JOIN 会把 sfajuc_t 的行复制多份，导致 SUM(排产数量) 重复累加。
            StringBuilder inSub = new StringBuilder("j.sfajuc001 IN (SELECT h.sfahuc001 FROM sfahuc_t h LEFT OUTER JOIN ")
                    .append(SFAA_JOIN).append(" LEFT OUTER JOIN ").append(OOEFL_JOIN).append(" WHERE ");
            boolean first = true;
            for (String cond : buildConditions(params)) {
                if (!first) {
                    inSub.append(" AND ");
                }
                inSub.append(cond);
                first = false;
            }
            WHERE(inSub.append(")").toString());
            WHERE("j.sfajucent = TO_NUMBER(#{sfahucent})");
            WHERE("j.sfajucsite = #{sfahucsite}");
            GROUP_BY("j.sfajuc001, j.sfajuc004, TRUNC(j.sfajuc007)");
            ORDER_BY("j.sfajuc001, j.sfajuc004, TRUNC(j.sfajuc007)");
        }}.toString();
    }

    /**
     * 按表主键（账套+据点+工单号+品号）更新 sfahuc_t
     * set 中【不包含】主键四列（避免多行撞同一主键 ORA-00001）
     * sfahucstus 仅在传入非空时才更新；未传则保持原行审核状态不变
     */
    public String updateByPk(final sfahuc h) {
        return new SQL() {{
            UPDATE("sfahuc_t");
            // 业务列一律「有值才更新」：前端未传 / 空串 / 纯空白 均视为本次不涉及该列，保持原行不变。
            // 这样各页面只带自己关心的字段时，不会把其它页面已存的列覆盖成 NULL（如主计划页不带人数/工时/UPPH）
            if (hasVal(h.getSfahucdocno())) {
                SET("sfahucdocno=#{sfahucdocno}");
            }
            if (hasVal(h.getSfahucseq())) {
                SET("sfahucseq=TO_NUMBER(NULLIF(#{sfahucseq},''))");
            }
            if (hasVal(h.getSfahuc003())) {
                SET("sfahuc003=TO_NUMBER(NULLIF(#{sfahuc003},''))");
            }
            if (hasVal(h.getSfahuc004())) {
                SET("sfahuc004=#{sfahuc004}");
            }
            if (hasVal(h.getSfahuc005())) {
                SET("sfahuc005=TO_NUMBER(NULLIF(#{sfahuc005},''))");
            }
            if (hasVal(h.getSfahuc006())) {
                SET("sfahuc006=TO_DATE(SUBSTR(NULLIF(#{sfahuc006},''),1,10),'YYYY-MM-DD')");
            }
            if (hasVal(h.getSfahuc007())) {
                SET("sfahuc007=TO_DATE(SUBSTR(NULLIF(#{sfahuc007},''),1,10),'YYYY-MM-DD')");
            }
            if (hasVal(h.getSfahuc008())) {
                SET("sfahuc008=#{sfahuc008}");
            }
            if (hasVal(h.getSfahuc009())) {
                SET("sfahuc009=TO_NUMBER(NULLIF(#{sfahuc009},''))");
            }
            if (hasVal(h.getSfahuc010())) {
                SET("sfahuc010=#{sfahuc010,jdbcType=VARCHAR}");
            }
            if (hasVal(h.getSfahuc011())) {
                SET("sfahuc011=TO_NUMBER(NULLIF(#{sfahuc011,jdbcType=VARCHAR},''))");
            }
            if (hasVal(h.getSfahuc012())) {
                SET("sfahuc012=TO_NUMBER(NULLIF(#{sfahuc012},''))");
            }
            if (hasVal(h.getSfahuc013())) {
                SET("sfahuc013=TO_NUMBER(NULLIF(#{sfahuc013},''))");
            }
            if (hasVal(h.getSfahuc014())) {
                SET("sfahuc014=TO_NUMBER(NULLIF(#{sfahuc014},''))");
            }
            if (hasVal(h.getSfahuc015())) {
                SET("sfahuc015=TO_NUMBER(NULLIF(#{sfahuc015},''))");
            }
            // 排程数量：仅本次请求有值才更新（留空=不改动原值，避免被别的页面保存清空）
            if (hasVal(h.getSfahuc016())) {
                SET("sfahuc016=TO_NUMBER(NULLIF(#{sfahuc016,jdbcType=VARCHAR},''))");
            }
            // 需求日期：仅本次请求有值才更新（留空=不改动原值）
            if (hasVal(h.getSfahuc022())) {
                SET("sfahuc022=TO_DATE(SUBSTR(NULLIF(#{sfahuc022},''),1,10),'YYYY-MM-DD')");
            }
            // 是否计划排程自动匹配（Y/N）：仅本次请求有值才更新（留空=不改动原值）
            if (hasVal(h.getSfahuc023())) {
                SET("sfahuc023=#{sfahuc023}");
            }
            // 上级工单号：2026-12-04 起为「直接上阶」完整工单号串（多张空格分隔），与需求日期解耦；
            // 仅本次请求有值才更新（留空=不改动原值），长度由前端/保存接口按 200 兜底截断。
            if (hasVal(h.getSfahuc025())) {
                SET("sfahuc025=#{sfahuc025}");
            }
            // 上阶品号：2026-12-09 新列，与上级工单号一起回填；仅有值才更新
            if (hasVal(h.getSfahuc029())) {
                SET("sfahuc029=#{sfahuc029}");
            }
            // 2026-11-26 BOM层级：加入右表时从左侧 BOM 树的 level 带入；仅有值才更新（NUMBER 列）
            if (hasVal(h.getSfahuc026())) {
                SET("sfahuc026=TO_NUMBER(NULLIF(#{sfahuc026},''))");
            }
            // 2026-12-01 计划日期：取自主计划档 sfamuc013；仅有值才更新（DATE 列，YYYY-MM-DD）
            if (hasVal(h.getSfahuc027())) {
                SET("sfahuc027=TO_DATE(SUBSTR(NULLIF(#{sfahuc027},''),1,10),'YYYY-MM-DD')");
            }
            // 2026-12-04 需求数量：工单展开逐阶算出的可排数量，仅供右表展示核对；仅有值才更新（NUMBER 列）
            if (hasVal(h.getSfahuc028())) {
                SET("sfahuc028=TO_NUMBER(NULLIF(#{sfahuc028},''))");
            }
            // 状态码：仅前端传入非空才更新，未传则保持原行不变
            if (h.getSfahucstus() != null) {
                SET("sfahucstus=#{sfahucstus}");
            }
            SET("sfahucmoddt=sysdate");
            SET("sfahucmodid=#{sfahucmodid}");
            WHERE("sfahucent=TO_NUMBER(#{sfahucent})");
            WHERE("sfahucsite=#{sfahucsite}");
            WHERE("sfahuc001=#{sfahuc001}");
            WHERE("sfahuc002=#{sfahuc002}");
        }}.toString();
    }

    /** 判断参数是否为有效非空文本（null / 空串 / 纯空白 均返回 false） */
    private boolean hasText(Object val) {
        return val != null && !String.valueOf(val).trim().isEmpty();
    }

    /**
     * 批量版 listByDocno：按多个订单号 IN 查询 sfahuc_t 排程明细。
     * JOIN 结构与 listByDocno 完全一致，只是把 sfahuc004/sfahuc005 换成 IN 条件。
     * 参数（Map）：sfahucent / sfahucsite + orderNos(订单号 List) + orderSeqs(订单序号 List, 可选)
     */
    public String listByDocnoBatch(final Map<String, Object> params) {
        Object rawNos = params.get("orderNos");
        java.util.List<?> orderNos = (rawNos instanceof java.util.List) ? (java.util.List<?>) rawNos : java.util.Collections.emptyList();
        Object rawPairs = params.get("pairs");
        java.util.List<?> pairs = (rawPairs instanceof java.util.List) ? (java.util.List<?>) rawPairs : java.util.Collections.emptyList();
        if (pairs.isEmpty() && orderNos.isEmpty()) {
            return "SELECT NULL AS sfahucent FROM dual WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT h.*, a.sfaastus AS SFAASTUS, a.sfaa050 AS SFAA050, a.sfaa049 AS SFAA049, ");
        sb.append("NVL(a.sfaa012, 0) - NVL(a.sfaa050, 0) AS YULIANG, ");
        sb.append("p.pmaal004 AS PMAAL004, g.ooag011 AS OOAG011, x.xmdc012 AS XMDC012, o.ooefl003 AS COSTCENTERNAME ");
        sb.append("FROM sfahuc_t h ");
        sb.append("LEFT OUTER JOIN ").append(SFAA_JOIN).append(" ");
        sb.append("LEFT OUTER JOIN xmda_t d ON d.xmdaent = h.sfahucent AND d.xmdasite = h.sfahucsite AND d.xmdadocno = h.sfahuc004 ");
        sb.append("LEFT OUTER JOIN pmaal_t p ON p.pmaalent = h.sfahucent AND p.pmaal001 = d.xmda004 AND p.pmaal002 = 'zh_CN' ");
        sb.append("LEFT OUTER JOIN ooag_t g ON g.ooagent = h.sfahucent AND g.ooag001 = d.xmda002 ");
        sb.append("LEFT OUTER JOIN xmdc_t x ON x.xmdcent = h.sfahucent AND x.xmdcsite = h.sfahucsite AND x.xmdcdocno = h.sfahuc004 AND x.xmdcseq = h.sfahuc005 ");
        sb.append("LEFT OUTER JOIN ").append(OOEFL_JOIN).append(" ");
        sb.append("WHERE h.sfahucent = TO_NUMBER(#{sfahucent}) AND h.sfahucsite = #{sfahucsite} ");
        if (!pairs.isEmpty()) {
            // 精确 (订单号, 订单序号) 组合，避免 orderNos × orderSeqs 的笛卡尔积带出范围外的行
            appendPairConditions(sb, "h", pairs);
        } else {
            // 订单号 IN
            sb.append("AND h.sfahuc004 IN (");
            for (int i = 0; i < orderNos.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append("#{orderNos[").append(i).append("]}");
            }
            sb.append(") ");
            // 订单序号 IN（可选）
            Object rawSeqs = params.get("orderSeqs");
            java.util.List<?> orderSeqs = (rawSeqs instanceof java.util.List) ? (java.util.List<?>) rawSeqs : null;
            if (orderSeqs != null && !orderSeqs.isEmpty()) {
                sb.append("AND h.sfahuc005 IN (");
                for (int i = 0; i < orderSeqs.size(); i++) {
                    if (i > 0) sb.append(",");
                    sb.append("TO_NUMBER(#{orderSeqs[").append(i).append("]})");
                }
                sb.append(") ");
            }
        }
        sb.append("ORDER BY h.sfahucseq");
        return sb.toString();
    }

    /**
     * 拼「精确 (订单号, 订单序号) 组合」条件：((no1 AND seq1) OR (no2 AND seq2) ...)。
     * pairs 元素支持两种形态：Map{no,seq} 或 List[no,seq]；seq 为空时按 IS NULL 匹配。
     */
    private void appendPairConditions(StringBuilder sb, String alias, java.util.List<?> pairs) {
        sb.append("AND (");
        for (int i = 0; i < pairs.size(); i++) {
            if (i > 0) sb.append(" OR ");
            Object po = pairs.get(i);
            String pno = "";
            String pseq = "";
            if (po instanceof Map) {
                Object v1 = ((Map<?, ?>) po).get("no");
                Object v2 = ((Map<?, ?>) po).get("seq");
                pno = v1 == null ? "" : String.valueOf(v1);
                pseq = v2 == null ? "" : String.valueOf(v2);
            } else if (po instanceof java.util.List && !((java.util.List<?>) po).isEmpty()) {
                java.util.List<?> pl = (java.util.List<?>) po;
                pno = pl.get(0) == null ? "" : String.valueOf(pl.get(0));
                pseq = (pl.size() > 1 && pl.get(1) != null) ? String.valueOf(pl.get(1)) : "";
            }
            sb.append("(").append(alias).append(".sfahuc004 = #{pairs[").append(i).append("].no} AND ");
            if (pseq.trim().isEmpty()) {
                sb.append(alias).append(".sfahuc005 IS NULL)");
            } else {
                sb.append(alias).append(".sfahuc005 = TO_NUMBER(NULLIF(#{pairs[").append(i).append("].seq},'')))");
            }
        }
        sb.append(") ");
    }

    /**
     * 批量版 listSfajucPlan：按多个订单号 IN 查 sfajuc_t 排产子表。
     * 用 IN 子查询 sfahuc_t 过滤，避免 JOIN 导致重复。
     */
    public String listSfajucPlanBatch(final Map<String, Object> params) {
        Object rawNos = params.get("orderNos");
        java.util.List<?> orderNos = (rawNos instanceof java.util.List) ? (java.util.List<?>) rawNos : java.util.Collections.emptyList();
        Object rawPairs = params.get("pairs");
        java.util.List<?> pairs = (rawPairs instanceof java.util.List) ? (java.util.List<?>) rawPairs : java.util.Collections.emptyList();
        if (pairs.isEmpty() && orderNos.isEmpty()) {
            return "SELECT NULL AS sfajuc001 FROM dual WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT j.sfajuc001, j.sfajuc004, ");
        sb.append("TO_CHAR(TRUNC(j.sfajuc007),'YYYY-MM-DD') AS PAICHANDATE, ");
        sb.append("SUM(j.sfajuc003) AS PAICHANQTY ");
        sb.append("FROM sfajuc_t j ");
        sb.append("WHERE j.sfajucent = TO_NUMBER(#{sfahucent}) AND j.sfajucsite = #{sfahucsite} ");
        sb.append("AND j.sfajuc001 IN (SELECT h.sfahuc001 FROM sfahuc_t h ");
        sb.append("WHERE h.sfahucent = TO_NUMBER(#{sfahucent}) AND h.sfahucsite = #{sfahucsite} ");
        if (!pairs.isEmpty()) {
            appendPairConditions(sb, "h", pairs);
        } else {
            sb.append("AND h.sfahuc004 IN (");
            for (int i = 0; i < orderNos.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append("#{orderNos[").append(i).append("]}");
            }
            sb.append(") ");
        }
        sb.append(") ");
        sb.append("GROUP BY j.sfajuc001, j.sfajuc004, TRUNC(j.sfajuc007) ");
        sb.append("ORDER BY j.sfajuc001, j.sfajuc004, TRUNC(j.sfajuc007)");
        return sb.toString();
    }

    /**
     * 2026-12-03 重排前清理用：查询同一「订单号+序号+品号」下由自动匹配或占位产生的排程明细。
     * 命中条件：sfahuc023='Y'（自动匹配）或 工单号='无法配到工单'/'上阶已领料'（占位）；已审核行不删，沿用 /deleteSfahuc 规则。
     * 2026-12-09：补上「上阶已领料」——它是系统按 ddkpsj<0 生成的占位行（sfahuc023 为空），
     * 旧口径漏删会让存量占位行一直留在右表，用户重排后误以为又新生成了一行。
     * 参数：sfahucent / sfahucsite / orders:[{no,seq,item}]；返回主键与删除接口所需字段。
     */
    public String listAutoScheduleRowsByOrders(final Map<String, Object> params) {
        Object raw = params.get("orders");
        java.util.List<?> orders = (raw instanceof java.util.List) ? (java.util.List<?>) raw : java.util.Collections.emptyList();
        if (orders.isEmpty()) {
            return "SELECT NULL AS sfahuc001 FROM dual WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT sfahuc001, sfahuc002, sfahuc004, sfahuc005, sfahuc008 ");
        sb.append("FROM sfahuc_t ");
        sb.append("WHERE sfahucent = TO_NUMBER(#{sfahucent}) AND sfahucsite = #{sfahucsite} ");
        sb.append("AND (TRIM(sfahuc023) = 'Y' OR TRIM(sfahuc001) IN ('无法配到工单', '上阶已领料')) ");
        sb.append("AND NVL(TRIM(sfahucstus), '') <> 'Y' ");
        sb.append("AND (");
        for (int i = 0; i < orders.size(); i++) {
            if (i > 0) sb.append(" OR ");
            Object po = orders.get(i);
            String pno = "";
            String pseq = "";
            String pitem = "";
            if (po instanceof java.util.Map) {
                java.util.Map<?, ?> m = (java.util.Map<?, ?>) po;
                pno = m.get("no") == null ? "" : String.valueOf(m.get("no")).trim();
                pseq = m.get("seq") == null ? "" : String.valueOf(m.get("seq")).trim();
                pitem = m.get("item") == null ? "" : String.valueOf(m.get("item")).trim();
            }
            sb.append("(sfahuc004 = #{orders[").append(i).append("].no} AND sfahuc002 = #{orders[").append(i).append("].item} AND ");
            if (pseq.isEmpty()) {
                sb.append("sfahuc005 IS NULL)");
            } else {
                sb.append("sfahuc005 = TO_NUMBER(NULLIF(#{orders[").append(i).append("].seq},'')))");
            }
        }
        sb.append(") ");
        return sb.toString();
    }

    /**
     * 判断更新字段是否「本次有传入」：null / 空串 / 纯空白 均视为未传入，
     * update 时不拼进 set，保持数据库原值不变。
     */
    private boolean hasVal(String val) {
        return val != null && !val.trim().isEmpty();
    }
}
