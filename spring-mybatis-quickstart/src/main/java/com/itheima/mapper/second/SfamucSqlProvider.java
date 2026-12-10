package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.Map;

/**
 * sfamuc_t 主计划档动态 SQL（2026-11-25 换表）。
 * queryMainList：按账套+据点查询，支持订单号/序号/品号/工单号可选精确过滤。
 */
public class SfamucSqlProvider {

    public String queryMainList(final Map<String, Object> params) {
        final String docNo = str(params.get("docNo"));
        final String seq = str(params.get("docSeq"));
        final String itemNo = str(params.get("itemNo"));
        final String workOrderNo = str(params.get("workOrderNo"));
        return new SQL() {{
            // 计划员姓名/品名规格只显示不落库：ooag_t 是企业级主档只关联账套；
            // imaal_t 按账套+品号+语言 zh_CN 关联（与全项目品名规格口径一致）
            // 2026-11-27 主计划专用 UPPH = ROUND(3600 / ecba_t.ecbaua050, 2)：保留 2 位小数四舍五入
            // 工艺表按 账套+据点+ecba001=品号+ecba002='01'(固定工艺编号) 关联；标准工时 0/NULL 时记 0。
            // 注意：仅主计划改用 ecbaua050，BOM 展开工单 UPPH 仍用 imae_t.imae051，口径不再相同。
            // 别名直接用 POJO 属性名（驼峰）：second 数据源未开下划线转驼峰，
            // 用 item_name 等下划线别名会映射不到 sfamuc.itemName，导致品名/规格/姓名/PPH 全为空。
            SELECT("m.*, u.ooag011 AS planUserName, i.imaal003 AS itemName, i.imaal004 AS itemSpec");
            // 2026-11-27 主计划表新增「业务员/客户」两列：取数口径与左表 queryUnfinishedOrders 完全一致
            // 业务员 = ooag_t.ooag011（按订单单头 xmda_t.xmdaownid 关联）；
            // 客户   = pmaal_t.pmaal004（按订单单头 xmda_t.xmda004 + zh_CN 关联）。
            // 两列只显示不落库，与左表列名/字段名保持一致，便于前端直接复用。
            // 注意：这里必须用表别名限定。前面计划员已 JOIN ooag_t u，若直接写 ooag011，
            // Oracle 会因 u/su 两张 ooag_t 都存在该列报 ORA-00918（列含义不明确），导致整表查询失败显示空。
            SELECT("su.ooag011 AS ooag011");
            SELECT("pm.pmaal004 AS customerName");
            // 主计划 UPPH 标准工时来源：ecba_t.ecbaua050（ecba001=品号、ecba002='01'）
            SELECT("CASE WHEN ecb.std_hour IS NULL OR ecb.std_hour = 0 THEN 0 ELSE ROUND(3600 / ecb.std_hour, 2) END AS pphCalc");
            FROM("sfamuc_t m");
            LEFT_OUTER_JOIN("ooag_t u ON u.ooagent = m.sfamucent AND u.ooag001 = m.sfamuc012");
            LEFT_OUTER_JOIN("imaal_t i ON i.imaalent = m.sfamucent AND i.imaal001 = m.sfamuc006 AND i.imaal002 = 'zh_CN'");
            // 2026-11-27 UPPH 标准工时改用工艺表 ecba_t.ecbaua050：按品号+固定工艺编号 01；
            // 用 MAX 聚合成子查询，避免同品号多行工艺造成主计划行重复。
            LEFT_OUTER_JOIN("(SELECT ecba001, MAX(ecbaua050) AS std_hour FROM ecba_t "
                    + "WHERE ecbaent = TO_NUMBER(#{sfamucent}) AND ecbasite = #{sfamucsite} AND ecba002 = '01' "
                    + "GROUP BY ecba001) ecb ON ecb.ecba001 = m.sfamuc006");
            // 2026-11-27 业务员/客户：主计划行 订单号+订单序号 对齐订单单身/单头，
            // 与左表 xmdd_t→xmda_t→ooag_t/pmaal_t 的关联方式完全一致。
            LEFT_OUTER_JOIN("xmdd_t d ON d.xmddent = m.sfamucent AND d.xmddsite = m.sfamucsite "
                    + "AND d.xmdddocno = m.sfamuc002 AND d.xmddseq = m.sfamuc005");
            LEFT_OUTER_JOIN("xmda_t h ON h.xmdaent = m.sfamucent AND h.xmdadocno = m.sfamuc002");
            LEFT_OUTER_JOIN("pmaal_t pm ON pm.pmaalent = m.sfamucent AND pm.pmaal001 = h.xmda004 AND pm.pmaal002 = 'zh_CN'");
            LEFT_OUTER_JOIN("ooag_t su ON su.ooagent = m.sfamucent AND su.ooag001 = h.xmdaownid");
            WHERE("m.sfamucent = TO_NUMBER(#{sfamucent})");
            WHERE("m.sfamucsite = #{sfamucsite}");
            // 2026-12-01 订单号改前缀模糊匹配（与左表查询口径一致）：输入 YLS103- 即可查出该前缀所有订单；
            // 完整订单号仍然精确命中。下拉输入未选完整订单号时不再因精确匹配查出空表。
            if (!docNo.isEmpty()) WHERE("m.sfamuc002 LIKE #{docNo} || '%'");
            // sfamuc005 是 NUMBER：仅纯数字时加条件，避免 TO_NUMBER('ABC') 报错
            if (isDigits(seq)) WHERE("m.sfamuc005 = TO_NUMBER(#{docSeq})");
            if (!itemNo.isEmpty()) WHERE("m.sfamuc006 = #{itemNo}");
            if (!workOrderNo.isEmpty()) WHERE("m.sfamuc008 = #{workOrderNo}");
            // 2026-11-27 新增序号 sfamucseq：列表按序号优先展示，与原品号/订单号/序号排序兼容
            ORDER_BY("m.sfamucseq, m.sfamuc006, m.sfamuc002, m.sfamuc005");
        }}.toString();
    }

    /**
     * 2026-11-27 主计划查询增强版：在原 queryMainList 基础上支持
     *   排程日期起止(sfamuc013 计划日期)、成本中心(sfamuc016)、生产部门(ooeg_t 递归含下级部门)。
     * 生产部门递归坑点（实测）：下级部门 ooegstus='N'，递归条件里绝不能加 ooegstus='Y' 或 ooeg009 限制，
     * 否则查不到下级；只在 START WITH 用部门编号定位起点。
     */
    public String queryMainListByCond(final Map<String, Object> params) {
        final String docNo = str(params.get("docNo"));
        final String seq = str(params.get("docSeq"));
        final String itemNo = str(params.get("itemNo"));
        final String workOrderNo = str(params.get("workOrderNo"));
        final String planDateStart = str(params.get("planDateStart"));
        final String planDateEnd = str(params.get("planDateEnd"));
        final String costCenter = str(params.get("costCenter"));
        final String prodDept = str(params.get("prodDept"));
        return new SQL() {{
            SELECT("m.*, u.ooag011 AS planUserName, i.imaal003 AS itemName, i.imaal004 AS itemSpec");
            // 2026-11-27 主计划表新增「业务员/客户」两列：取数口径与左表 queryUnfinishedOrders 完全一致
            // 注意：这里必须用表别名限定。前面计划员已 JOIN ooag_t u，若直接写 ooag011，
            // Oracle 会因 u/su 两张 ooag_t 都存在该列报 ORA-00918（列含义不明确），导致整表查询失败显示空。
            SELECT("su.ooag011 AS ooag011");
            SELECT("pm.pmaal004 AS customerName");
            // 主计划 UPPH 标准工时来源：ecba_t.ecbaua050（ecba001=品号、ecba002='01'）
            SELECT("CASE WHEN ecb.std_hour IS NULL OR ecb.std_hour = 0 THEN 0 ELSE ROUND(3600 / ecb.std_hour, 2) END AS pphCalc");
            FROM("sfamuc_t m");
            LEFT_OUTER_JOIN("ooag_t u ON u.ooagent = m.sfamucent AND u.ooag001 = m.sfamuc012");
            LEFT_OUTER_JOIN("imaal_t i ON i.imaalent = m.sfamucent AND i.imaal001 = m.sfamuc006 AND i.imaal002 = 'zh_CN'");
            // 2026-11-27 UPPH 标准工时改用工艺表 ecba_t.ecbaua050：按品号+固定工艺编号 01；
            // 用 MAX 聚合成子查询，避免同品号多行工艺造成主计划行重复。
            LEFT_OUTER_JOIN("(SELECT ecba001, MAX(ecbaua050) AS std_hour FROM ecba_t "
                    + "WHERE ecbaent = TO_NUMBER(#{sfamucent}) AND ecbasite = #{sfamucsite} AND ecba002 = '01' "
                    + "GROUP BY ecba001) ecb ON ecb.ecba001 = m.sfamuc006");
            // 业务员/客户：与左表 xmdd_t→xmda_t→ooag_t/pmaal_t 的关联方式完全一致
            LEFT_OUTER_JOIN("xmdd_t d ON d.xmddent = m.sfamucent AND d.xmddsite = m.sfamucsite "
                    + "AND d.xmdddocno = m.sfamuc002 AND d.xmddseq = m.sfamuc005");
            LEFT_OUTER_JOIN("xmda_t h ON h.xmdaent = m.sfamucent AND h.xmdadocno = m.sfamuc002");
            LEFT_OUTER_JOIN("pmaal_t pm ON pm.pmaalent = m.sfamucent AND pm.pmaal001 = h.xmda004 AND pm.pmaal002 = 'zh_CN'");
            LEFT_OUTER_JOIN("ooag_t su ON su.ooagent = m.sfamucent AND su.ooag001 = h.xmdaownid");
            WHERE("m.sfamucent = TO_NUMBER(#{sfamucent})");
            WHERE("m.sfamucsite = #{sfamucsite}");
            // 2026-12-01 订单号改前缀模糊匹配（与左表查询口径一致）：输入 YLS103- 即可查出该前缀所有订单；
            // 完整订单号仍然精确命中。下拉输入未选完整订单号时不再因精确匹配查出空表。
            if (!docNo.isEmpty()) WHERE("m.sfamuc002 LIKE #{docNo} || '%'");
            if (isDigits(seq)) WHERE("m.sfamuc005 = TO_NUMBER(#{docSeq})");
            if (!itemNo.isEmpty()) WHERE("m.sfamuc006 = #{itemNo}");
            if (!workOrderNo.isEmpty()) WHERE("m.sfamuc008 = #{workOrderNo}");
            // 排程日期（计划日期 sfamuc013）：闭区间
            // 2026-11-27 性能优化：原来 TRIM(TO_CHAR(sfamuc013,'YYYY-MM-DD')) 把列包了函数，
            // 导致 sfamuc013 上的索引失效、按 ent/site 全扫逐行算表达式（主计划查询 ~9s 的主因）。
            // 改为直接与 DATE 比较（>= 起始日 且 < 结束日+1），可用索引；非法日期串则不加该条件。
            if (isDate10(planDateStart)) WHERE("m.sfamuc013 >= TO_DATE(#{planDateStart},'YYYY-MM-DD')");
            if (isDate10(planDateEnd)) WHERE("m.sfamuc013 < TO_DATE(#{planDateEnd},'YYYY-MM-DD') + 1");
            // 成本中心编号（sfamuc016 精确）
            if (!costCenter.isEmpty()) WHERE("m.sfamuc016 = #{costCenter}");
            // 生产部门（含下级）：递归取该部门及所有下级的 ooeg001，用 IN 过滤成本中心编号
            if (!prodDept.isEmpty()) {
                WHERE("m.sfamuc016 IN ("
                    + "SELECT g.ooeg001 FROM ooeg_t g "
                    + "START WITH g.ooegent = TO_NUMBER(#{sfamucent}) AND g.ooeg001 = #{prodDept} "
                    + "CONNECT BY PRIOR g.ooeg001 = g.ooeg002 AND PRIOR g.ooegent = g.ooegent)");
            }
            // 2026-11-27 新增序号 sfamucseq：列表按序号优先展示，与原品号/订单号/序号排序兼容
            ORDER_BY("m.sfamucseq, m.sfamuc006, m.sfamuc002, m.sfamuc005");
        }}.toString();
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static boolean isDigits(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) return false;
        }
        return true;
    }

    /** 校验 yyyy-MM-dd 形式的日期串（长度 10、数字与分隔符位置正确），用于安全拼接 TO_DATE */
    private static boolean isDate10(String s) {
        if (s == null || s.length() < 10) return false;
        return s.charAt(4) == '-' && s.charAt(7) == '-'
                && isDigits(s.substring(0, 4))
                && isDigits(s.substring(5, 7))
                && isDigits(s.substring(8, 10));
    }
}
