package com.itheima.mapper.second;

import java.util.List;
import java.util.Map;

/**
 * ERP 生产计划档（pspc_t / pspa_t / psph_t）相关动态 SQL 构造器
 * 用于 querySchedulableWorkOrders 的「推荐/默认工单号」查找：
 *   根据前端传入的来源单号(sfaa022)/来源序号(sfaa023)，从计划档得到对应的工单号集合
 */
public class PlanSqlProvider {

    /**
     * 查询最近的 ERP 计划编号：max(pspc002)
     * 参数：ent(账套, 默认60)、site(据点, 默认NBYL)
     * 用于定位当前生效的计划（第二步）
     */
    public String latestPlanNo(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        sb.append("select max(pspc002) from pspc_t ");
        sb.append("where pspcent = TO_NUMBER(#{ent}) ");
        sb.append("  and pspcsite = #{site} ");
        // pspc001 固定为 'PMC'（生产计划类别），取最新生产计划编号
        sb.append("  and pspc001 = 'PMC' ");
        return sb.toString();
    }

    /**
     * 查询计划档，得到与指定来源单号(sfaa022)/来源序号(sfaa023) 对应的工单号集合（记录集A）
     * 关联 pspa_t（生产计划明细）与 psph_t（生产计划），按：
     *   账套(pspaent=ent) / 据点(pspasite=site) / 计划编号(pspa002=planNo) /
     *   生产品号(psph017=前端sfaa010) / 来源单号 / 来源序号 匹配
     * 来源单号/来源序号由 psph009 按 '-' 拆分（取第2、第3个 '-' 之间的分段）得到
     * 返回列：工单号(pspa006)、需求数量(psph020)、可供给数量(psph026)
     */
    public String planWorkOrderNos(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        // 工单号：若 pspa006 为空（库存供应无对应工单），用 '库存' 标识，作为默认供应返回
        sb.append("select NVL(trim(pspa006),'库存') 工单号, psph020 需求数量, psph026 可供给数量 from ( ");
        sb.append("  select pspa012, pspa006, psph009, psph010, psph011, ");
        sb.append("         substr(psph009,1,instr(psph009,'-',1,2)-1) 来源单号, ");
        sb.append("         substr(psph009,instr(psph009,'-',1,2)+1,instr(psph009,'-',1,3)-instr(psph009,'-',1,2)-1) 来源序号, ");
        sb.append("         psph020, psph026 ");
        sb.append("  from pspa_t ");
        // 工单号关联：pspa006=psph010；库存行两端均为 NULL，Oracle 中 NULL=NULL 不成立，
        // 故补充 (pspa006 IS NULL AND psph010 IS NULL) 分支，使库存行也能 join 到 psph_t 取 psph020/psph026
        sb.append("  left join psph_t on psphent=pspaent and psphsite=pspasite and psph001=pspa001 and psph002=pspa002 and psph017=pspa012 and (pspa006=psph010 or (pspa006 is null and psph010 is null)) ");
        // 供应来源：在制工单(M1) 与 库存(I) 都可作为默认供应
        sb.append("  where pspaent=TO_NUMBER(#{ent}) and pspasite=#{site} and (pspa020='M1' or pspa020='I') ");
        sb.append("    and psph017=#{sfaa010} ");
        sb.append("    and pspa002=#{planNo} ");
        sb.append(") where 来源单号=#{sfaa022} and 来源序号=#{sfaa023} ");
        return sb.toString();
    }

    /**
     * 2026-11-27 自动适配最后一层兜底：按品号查最新计划中的「库存」供应行，不限制来源单号/序号。
     * 用途：前面 A→B→C（含去掉③、去掉②）都适配不到时，允许把来源单号为空或不等于当前订单的库存也拿来判断。
     * 参数：ent / site / sfaa010(生产品号) / planNo(最新计划编号)
     * 返回列：工单号(固定 '库存')、可供给数量(psph026)
     * 与 planWorkOrderNos 共用同一组 join 口径（pspa_t+psph_t，库存行两端均 NULL 补 IS NULL 分支），
     * 只把外层的「来源单号/来源序号 = 当前订单」过滤去掉。
     */
    public String planStockByItem(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        sb.append("select '库存' 工单号, psph026 可供给数量 from ( ");
        sb.append("  select pspa012, pspa006, psph010, psph026 ");
        sb.append("  from pspa_t ");
        sb.append("  left join psph_t on psphent=pspaent and psphsite=pspasite and psph001=pspa001 and psph002=pspa002 and psph017=pspa012 and (pspa006=psph010 or (pspa006 is null and psph010 is null)) ");
        sb.append("  where pspaent=TO_NUMBER(#{ent}) and pspasite=#{site} ");
        // pspa020='I' 即库存供应；工单号两端为空才是库存行（与 planWorkOrderNos 口径一致）
        sb.append("    and pspa020='I' and pspa006 is null and psph010 is null ");
        sb.append("    and psph017=#{sfaa010} and pspa002=#{planNo} ");
        sb.append(") ");
        return sb.toString();
    }

    /**
     * 物料计划排程右表「请购单号」默认值（供需平衡）：根据最新 MRP 计划编号(pspa002)，
     * 从计划档(pspa_t 联 psph_t) 返回 ERP 系统推荐的默认请购单 或 库存（供给项）。
     *
     * 参数（Map）：ent(默认60)、site(默认NBYL)、itemNo(需求品号 psph017)、planNo(最新计划编号 pspa002)、
     *             sourceOrderNo(来源订单号)、sourceOrderSeq(来源订单序号)
     *
     * 逻辑：
     *   - 供应来源 pspa020 取 在制工单(P1) 与 库存(I)；CASE 给出 供给类型('请购单'/'库存')
     *   - pspa006 形如 "请购单号-序号"，拆出 请购单号(reqdocno) / 请购单序号(reqseq)，关联 pmdb_t 取原来源单号/需求日期
     *   - 工单号关联：pspa006=psph010；库存行两端均为 NULL，补 (pspa006 IS NULL AND psph010 IS NULL) 分支
     *   - 按 来源订单号/序号 过滤后，按 供给类型 + 请购单号/序号 + 来源单号/序号 + 供需日期 聚合 需求数量/可供给数量
     *
     * 返回字段（英文别名，controller 再映射为与 Part1 一致的统一字段）：
     *   supplytype = CASE 供给类型('请购单'/'库存')
     *   reqdocno   = 请购单号（SUBSTR(pspa006,1,第2个'-'-1)）
     *   reqseq     = 请购单序号（SUBSTR(pspa006, 最后一个'-'+1)）
     *   reqqty     = SUM(psph020) 需求数量
     *   availqty   = SUM(psph026) 可供给数量
     *   sourceno   = 来源单号（psph009 按 '-' 拆分）
     *   sourceseq  = 来源序号（psph009 按 '-' 拆分）
     *   supplydate = pspa011 供需日期(YYYY-MM-DD)
     *   origsource = pmdb050 原来源单号
     *   reqdate    = pmdb030 需求日期(YYYY-MM-DD)
     *   isdefault  = '默认'
     *
     * 注：采用扁平写法（无内联视图），避免 Oracle 中“别名用于 WHERE/GROUP BY”的兼容性问题；
     *     原稿外层 SELECT 聚合列与非聚合列混合却缺 GROUP BY 会报 ORA-00937，已补 GROUP BY。
     */
    public String defaultSupplyByPlan(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT CASE WHEN pspa020='P1' THEN '请购单' WHEN pspa020='I' THEN '库存' END AS supplytype, ");
        sb.append("       SUBSTR(pspa006, 1, INSTR(pspa006,'-',1,2)-1) AS reqdocno, ");                     // 请购单号
        sb.append("       SUBSTR(pspa006, INSTR(pspa006, '-', -1) + 1) AS reqseq, ");                     // 请购单序号
        sb.append("       SUM(psph020) AS reqqty, ");                                                    // 需求数量
        sb.append("       SUM(psph026) AS availqty, ");                                                  // 可供给数量
        sb.append("       SUBSTR(psph009, 1, INSTR(psph009,'-',1,2)-1) AS sourceno, ");                  // 来源单号
        sb.append("       SUBSTR(psph009, INSTR(psph009,'-',1,2)+1, INSTR(psph009,'-',1,3)-INSTR(psph009,'-',1,2)-1) AS sourceseq, "); // 来源序号
        sb.append("       TO_CHAR(pspa011, 'YYYY-MM-DD') AS supplydate, ");                               // 供需日期
        sb.append("       pmdb050 AS origsource, ");                                                     // 原来源单号
        sb.append("       TO_CHAR(pmdb030, 'YYYY-MM-DD') AS reqdate, ");                                 // 需求日期
        sb.append("       '默认' AS isdefault ");
        sb.append("FROM pspa_t ");
        // 工单号关联：库存行两端均为 NULL，补 (pspa006 IS NULL AND psph010 IS NULL) 分支
        sb.append("LEFT JOIN psph_t ON psphent=pspaent AND psphsite=pspasite AND psph001=pspa001 AND psph002=pspa002 AND psph017=pspa012 ");
        sb.append("       AND (pspa006=psph010 OR (pspa006 IS NULL AND psph010 IS NULL)) ");
        // pspa006 形如 "请购单号-序号"，拆出 请购单号 / 序号 关联 pmdb_t 取原来源单号/需求日期
        sb.append("LEFT JOIN pmdb_t ON pmdbent=pspaent ");
        sb.append("       AND pmdbdocno=SUBSTR(pspa006, 1, INSTR(pspa006,'-',1,2)-1) ");
        sb.append("       AND pmdbseq=SUBSTR(pspa006, INSTR(pspa006, '-', -1) + 1) ");
        sb.append("WHERE pspaent=TO_NUMBER(#{ent}) AND pspasite=#{site} ");
        sb.append("  AND (pspa020='P1' OR pspa020='I') ");
        sb.append("  AND psph017=#{itemNo} ");
        sb.append("  AND pspa002=#{planNo} ");
        // 来源订单号/序号：仅当前端传非空时才按订单过滤；
        // 兜底场景（无该订单供给行且无对应请购单）会传空，放开过滤以取该料号的库存数量
        Object soNo = params.get("sourceOrderNo");
        Object soSeq = params.get("sourceOrderSeq");
        String soNoStr = soNo == null ? "" : String.valueOf(soNo).trim();
        String soSeqStr = soSeq == null ? "" : String.valueOf(soSeq).trim();
        if (!soNoStr.isEmpty() && !soSeqStr.isEmpty()) {
            sb.append("  AND SUBSTR(psph009, 1, INSTR(psph009,'-',1,2)-1) = #{sourceOrderNo} ");
            sb.append("  AND SUBSTR(psph009, INSTR(psph009,'-',1,2)+1, INSTR(psph009,'-',1,3)-INSTR(psph009,'-',1,2)-1) = #{sourceOrderSeq} ");
        }
        sb.append("GROUP BY pspa020, ");
        sb.append("         SUBSTR(pspa006, 1, INSTR(pspa006,'-',1,2)-1), ");
        sb.append("         SUBSTR(pspa006, INSTR(pspa006, '-', -1) + 1), ");
        sb.append("         SUBSTR(psph009, 1, INSTR(psph009,'-',1,2)-1), ");
        sb.append("         SUBSTR(psph009, INSTR(psph009,'-',1,2)+1, INSTR(psph009,'-',1,3)-INSTR(psph009,'-',1,2)-1), ");
        sb.append("         pspa011, pmdb050, pmdb030 ");
        sb.append("ORDER BY pspa011 ");
        return sb.toString();
    }

    /**
     * 查询「当时实际库存」：按品号统计纳入 ERP/MRP 计算、状态有效的仓库账面库存(inag008)合计。
     * 过滤：inag008 > 0、库位/仓库 inaa009='Y'(纳入 MRP 计算)、仓库状态 inaastus='Y'。
     * 参数：ent(账套)、site(据点)、itemNo(品号 inag001)
     * 返回：SUM(inag008)；无匹配行时无结果行（MyBatis 标量返回 null）
     */
    public String queryMrpStock(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT SUM(inag008) AS stock ");
        sb.append("FROM inag_t ");
        sb.append("LEFT JOIN inaa_t ON inaaent = inagent AND inaasite = inagsite AND inaa001 = inag004 ");
        sb.append("WHERE inagent = TO_NUMBER(#{ent}) AND inagsite = #{site} ");
        sb.append("  AND inag008 > 0 ");
        sb.append("  AND inaa009 = 'Y' ");
        sb.append("  AND inaastus = 'Y' ");
        sb.append("  AND inag001 = #{itemNo} ");
        sb.append("GROUP BY inag001");
        return sb.toString();
    }

    /**
     * 批量查询「当时实际库存」：按品号列表一次统计 inag008 合计，过滤条件与 queryMrpStock 一致。
     * 参数：ent(账套)、site(据点)、items(品号 List)、item0..itemN(独立占位符，避免依赖 OGNL 索引语法)
     * 返回：每行 { itemno(品号), stockqty(SUM(inag008)) }
     */
    public String queryMrpStockByItems(final Map<String, Object> params) {
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT inag001 AS itemno, SUM(inag008) AS stockqty ");
        sb.append("FROM inag_t ");
        sb.append("LEFT JOIN inaa_t ON inaaent = inagent AND inaasite = inagsite AND inaa001 = inag004 ");
        sb.append("WHERE inagent = TO_NUMBER(#{ent}) AND inagsite = #{site} ");
        sb.append("  AND inag008 > 0 ");
        sb.append("  AND inaa009 = 'Y' ");
        sb.append("  AND inaastus = 'Y' ");
        List<?> items = (List<?>) params.get("items");
        if (items == null || items.isEmpty()) {
            sb.append("  AND 1 = 0 ");
        } else {
            StringBuilder in = new StringBuilder();
            for (int i = 0; i < items.size(); i++) {
                if (i > 0) in.append(",");
                in.append("#{item").append(i).append("}");
            }
            sb.append("  AND inag001 IN (").append(in).append(") ");
        }
        sb.append("GROUP BY inag001");
        return sb.toString();
    }

    /**
     * 「按订单批次管控」物料的品名关键字：imaduc_t.imaduc001（不干胶/外箱/外盖/彩盒等）。
     * 用户口径（2026-11-24）：右表展开行里，品名(imaal003) 命中这些关键字的包装物料，
     * 在 inag_t 查库存时不能用「同品号全部批次」，必须只取批次号(inag006)里订单号与本行订单号
     * 完全一致的批次；批次号格式 = 订单号 || '-' || 订单项次，项次后缀不同不影响。
     * 表结构实测（192.168.0.81/TOPPRD，应用账号 dsdata 下同名实体表）：
     *   IMADUCENT NUMBER(账套)、IMADUCSITE VARCHAR2(据点)、IMADUC001 VARCHAR2(40)(关键字)，
     *   账套 60 / 据点 NBYL 下共 4 行；按项目约定 JOIN/过滤必须带 ent + site。
     * 只读查询，不加用户截图里的 FOR UPDATE（那是 PL/SQL Developer 结果集编辑模式，
     * 生产接口加锁会无谓占用行锁，违反「控制锁时长」原则）。
     * 参数：ent(账套)、site(据点)；返回：List<Map>，列 imaduc001。
     */
    public String queryLotControlKeywords(final Map<String, Object> params) {
        return "SELECT imaduc001 FROM imaduc_t " +
               "WHERE imaducent = TO_NUMBER(#{ent}) AND imaducsite = #{site}";
    }

    /**
     * 按「品号 + 订单号」批量查专单专用库存（自动计算物料齐套性用）。
     * 口径（2026-11-24）：仅品名命中 imaduc_t 关键字的物料走本查询，条件与原 queryMrpStockByItems
     * 完全一致（inag008>0、inaa009='Y' 纳入 MRP、inaastus='Y' 仓库有效），额外按批次号限定订单号：
     *   inag006 = 订单号                  —— 批次号恰好等于订单号（无项次后缀）
     *   OR inag006 LIKE 订单号 || '-%'   —— 批次号 = 订单号-订单项次（线上实际格式，例 YLS103-260900108-4）
     * 为什么不用用户描述的 inag006 LIKE '%订单号%'：
     *   前置通配符无法命中索引，且会把「订单号前缀相同但不是同一订单」的批次算进来
     *   （例 YLS103-2609001080-1 会被 YLS103-260900108 误匹配），与「订单号一定要一样」冲突；
     *   这里用「相等 / 订单号后紧跟 '-'」保证订单号段精确相等，项次后缀任意。
     * 实现：把去重的 (品号, 订单号) 对拼成 DUAL 内联视图 p，一次 SQL 与 inag_t 关联后
     *   GROUP BY p.itemno, p.orderno 返回；避免逐对往返（N+1）和逐行相关子查询。
     * 执行计划（2026-11-24 线上 EXPLAIN PLAN 实测，TOPPRD/Oracle 12.2，4 对绑定变量）：
     *   VIEW(UNION-ALL FAST DUAL) 驱动 → INAG_PK INDEX RANGE SCAN(ent+site+inag001)
     *   → INAA_PK INDEX UNIQUE SCAN → NESTED LOOPS → HASH GROUP BY，Cost 32；
     *   inag006 条件出现在 INDEX RANGE SCAN 的 filter 里（列 = 常量 / 列 LIKE 前缀||'-%'），
     *   未包裹函数、非前置通配符，索引不失效。接口层单批限制 500 对（前端 200/批），控制 UNION ALL 分支与 SQL 长度。
     * 正确性实测：品号 40100062 / 订单 YLS103-260900108 → 76，40600076 → 1896，与手工 SUM 完全一致；
     *   同一订单的 -4/-5/-6 等不同项次批次被合并（符合「项次后缀不一致没关系」）；
     *   订单号 YLS103-26090010（前缀相似但不同订单）返回 0 行，不会被误匹配。
     *   绑定变量 ? 经 PreparedStatement 实测为 VARCHAR2，与 inag001/inag006 的 VARCHAR2 列比较无 CHAR 补空格问题。
     * 参数：ent、site、pairs(List)、item0..itemN / order0..orderN（独立占位符，避免 OGNL 索引语法）
     * 返回：每行 { itemno, orderno, stockqty(SUM(inag008)) }；无匹配的组合不返回行，前端按 0 处理。
     */
    public String queryMrpStockByItemOrders(final Map<String, Object> params) {
        List<?> pairs = (List<?>) params.get("pairs");
        if (pairs == null || pairs.isEmpty()) {
            return "SELECT NULL AS itemno, NULL AS orderno, 0 AS stockqty FROM dual WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT p.itemno AS itemno, p.orderno AS orderno, SUM(i.inag008) AS stockqty ");
        sb.append("FROM (");
        for (int i = 0; i < pairs.size(); i++) {
            if (i > 0) sb.append(" UNION ALL ");
            sb.append("SELECT #{item").append(i).append("} AS itemno, #{order")
              .append(i).append("} AS orderno FROM dual");
        }
        sb.append(") p ");
        sb.append("JOIN inag_t i ON i.inag001 = p.itemno ");
        sb.append("  AND (i.inag006 = p.orderno OR i.inag006 LIKE p.orderno || '-%') ");
        sb.append("LEFT JOIN inaa_t ON inaaent = i.inagent AND inaasite = i.inagsite AND inaa001 = i.inag004 ");
        sb.append("WHERE i.inagent = TO_NUMBER(#{ent}) AND i.inagsite = #{site} ");
        sb.append("  AND i.inag008 > 0 ");
        sb.append("  AND inaa009 = 'Y' ");
        sb.append("  AND inaastus = 'Y' ");
        sb.append("GROUP BY p.itemno, p.orderno");
        return sb.toString();
    }

    /**
     * 2026-12-03 主计划无原配工单时的「可供应库存」：M1(SUM inag008) - M2(sfakuc_t 早开工已排量)。
     * M1 口径沿用 queryMrpStockByItems：inag008>0、inaa009='Y'(纳入MRP)、inaastus='Y'(仓库有效)。
     * M2 口径按用户给定公式：sfakuc_t 同品号且 sfakuc012(开工日期) < 右表预计开工日期，SUM(sfakuc016)。
     * 返回 GREATEST(M1-M2, 0)，负数按 0 处理，避免生成负排程数量。
     * 参数：ent/site + pairs:[{itemno,planStart}]，占位符 item0/date0...；单批 ≤500 对。
     */
    public String queryAvailableStockByItems(final Map<String, Object> params) {
        List<?> pairs = (List<?>) params.get("pairs");
        if (pairs == null || pairs.isEmpty()) {
            return "SELECT NULL AS itemno, NULL AS planStart, 0 AS availqty FROM dual WHERE 1 = 0";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT p.itemno AS itemno, p.planStart AS planStart, ");
        sb.append("GREATEST(NVL(SUM(CASE WHEN a.inaa001 IS NOT NULL AND i.inag008 > 0 THEN i.inag008 ELSE 0 END), 0) ");
        sb.append("- NVL((SELECT SUM(TO_NUMBER(NVL(k.sfakuc016, '0'))) FROM sfakuc_t k ");
        sb.append("WHERE k.sfakucent = TO_NUMBER(#{ent}) AND k.sfakucsite = #{site} ");
        sb.append("AND k.sfakuc002 = p.itemno AND k.sfakuc012 < TO_DATE(p.planStart, 'YYYY-MM-DD')), 0), 0) AS availqty ");
        sb.append("FROM (");
        for (int i = 0; i < pairs.size(); i++) {
            if (i > 0) sb.append(" UNION ALL ");
            sb.append("SELECT #{item").append(i).append("} AS itemno, #{date")
              .append(i).append("} AS planStart FROM dual");
        }
        sb.append(") p ");
        sb.append("LEFT JOIN inag_t i ON i.inagent = TO_NUMBER(#{ent}) AND i.inagsite = #{site} ");
        sb.append("AND i.inag001 = p.itemno AND i.inag008 > 0 ");
        sb.append("LEFT JOIN inaa_t a ON a.inaaent = i.inagent AND a.inaasite = i.inagsite ");
        sb.append("AND a.inaa001 = i.inag004 AND a.inaa009 = 'Y' AND a.inaastus = 'Y' ");
        sb.append("GROUP BY p.itemno, p.planStart");
        return sb.toString();
    }
}
