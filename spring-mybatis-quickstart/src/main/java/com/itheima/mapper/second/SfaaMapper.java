package com.itheima.mapper.second;

import com.itheima.pojo.sfaa;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.SelectProvider;
import org.apache.ibatis.annotations.UpdateProvider;

import java.util.List;
import java.util.Map;

@Mapper
public interface SfaaMapper {

    /**
     * 按订单号(+成本中心)查询工单
     * 参数统一用 Map 传入（与 DsdataMapper 既有模式一致）：
     *   orderNo  来源单号 sfaa022，可选
     *   sfaa068  成本中心，可选
     *   rowMax   期望行数，可选
     */
    @SelectProvider(type = SfaaSqlProvider.class, method = "listByOrderNo")
    List<sfaa> listByOrderNo(Map<String, Object> params);

    /**
     * 查询「可排产」工单（去掉已排完的工单，已排未排完的返回剩余可排数量）
     * 参数（Map 传入）：
     *   sfaaent   账套，默认 60
     *   sfaasite  营运据点，默认 NBYL
     *   sfaa010   生产品号，必填（前端传入）
     *   sfaastus  工单状态，逗号分隔，可选；空则不加该条件
     * 返回：List<Map>，列含 sfaadocno / sfaa010 / sfaa012 / kpsl / sfaa050 / sfaa019 / sfaa020
     */
    @SelectProvider(type = SfaaSqlProvider.class, method = "listSchedulableByItem")
    List<Map<String, Object>> listSchedulableByItem(Map<String, Object> params);

    /**
     * 根据「来源单号(sfaa022) + 来源序号(sfaa023) + 品号(sfaa010)」查询对应的工单信息
     * 用于前端按「订单 + 序号 + 品号」关联对应的工单。
     * 参数（Map 传入）：
     *   sfaaent   账套，默认 60
     *   sfaasite  营运据点，默认 NBYL
     *   sfaa010   生产品号，必填
     *   sfaa022   来源单号，必填
     *   sfaa023   来源序号，必填
     * 返回：List<Map>，列含 sfaadocno / sfaa010 / sfaa012 / kpsl / sfaa050 / sfaa019 / sfaa020
     *       / sfaa068 / sfaastus / sfaa022 / sfaa023 / xmdd005
     */
    @SelectProvider(type = SfaaSqlProvider.class, method = "listBySourceOrderItem")
    List<Map<String, Object>> listBySourceOrderItem(Map<String, Object> params);

    /**
     * 批量关联工单（2026-11-25「从订单获取」）：按 订单号+序号+品号 分组返回
     *   docnos(工单号空格串) / startdate(最早sfaa019) / enddate(最晚sfaa020) / supplyqty(SUM sfaa012)
     * 参数：ent/site/keyCount/k0doc,k0seq,k0item...（每批 ≤200 键）
     */
    @SelectProvider(type = SfaaSqlProvider.class, method = "aggWorkOrderBySourceItems")
    List<Map<String, Object>> aggWorkOrderBySourceItems(Map<String, Object> params);

    /**
     * 2026-12-03 主计划 Excel 导入自动适配工单：只按 来源单号(sfaa022)+品号(sfaa010) 查 sfaa_t，
     * 返回每张工单的 sfaadocno/sfaa023/sfaa012，供前端回填工单号/订单序号并按需拆行。
     * 与 aggWorkOrderBySourceItems 的区别：这里【不要求 sfaa023 已知】，且【不聚合】，一张工单一行。
     * 参数：ent/site/keyCount/k{i}doc,k{i}item（每批 ≤200 键）；返回 docno/item/seq/workorder/qty。
     * 坑点：sfaa010 是品号不是数量，数量一律取 sfaa012（工单生产数量）。
     */
    @SelectProvider(type = SfaaSqlProvider.class, method = "listWorkOrdersForPlanImportByOrderItem")
    List<Map<String, Object>> listWorkOrdersForPlanImportByOrderItem(Map<String, Object> params);

    /** 2026-11-27 主计划 UPPH：按品号批量从 ecba_t.ecbaua050(ecba002='01') 算 ROUND(3600/ecbaua050, 2) */
    @SelectProvider(type = SfaaSqlProvider.class, method = "queryEcbaUpphByItems")
    List<Map<String, Object>> queryEcbaUpphByItems(Map<String, Object> params);

    /**
     * 批量查订单交期 xmdd_t.xmdd011（2026-11-26，Excel 导入后自动补 sfaguc011）。
     * 参数：ent/site/keyCount/k0doc,k0seq...（每批 ≤200 键）；返回 docno/seq/deliverydate。
     * 按 订单号+序号 聚合取 MAX(xmdd011)，避免同一订单行多条明细造成重复。
     */
    @SelectProvider(type = SfaaSqlProvider.class, method = "queryDeliveryDatesByOrders")
    List<Map<String, Object>> queryDeliveryDatesByOrders(Map<String, Object> params);

    /**
     * 查询最近的 ERP 计划编号：max(pspc002)
     * 参数：ent(账套, 默认60)、site(据点, 默认NBYL)
     * 返回最新计划编号（字符串）；无记录时返回 null
     */
    @SelectProvider(type = PlanSqlProvider.class, method = "latestPlanNo")
    String latestPlanNo(Map<String, Object> params);

    /**
     * 按来源单号(sfaa022)/来源序号(sfaa023) 查询计划档，得到对应的工单号集合（记录集A）
     * 参数：ent、site、sfaa010(生产品号)、planNo(计划编号)、sfaa022、sfaa023
     * 返回：List<Map>，列含 工单号(pspa006) / 需求数量(psph020) / 可供给数量(psph026)
     */
    @SelectProvider(type = PlanSqlProvider.class, method = "planWorkOrderNos")
    List<Map<String, Object>> planWorkOrderNos(Map<String, Object> params);

    /**
     * 2026-11-27 自动适配最后一层兜底：按品号取最新计划中的库存供应行，不限制来源单号/序号。
     * 参数：ent / site / sfaa010(品号) / planNo(最新计划编号)
     * 返回：List<Map>，列含 工单号(固定'库存') / 可供给数量(psph026)
     */
    @SelectProvider(type = PlanSqlProvider.class, method = "planStockByItem")
    List<Map<String, Object>> planStockByItem(Map<String, Object> params);

    /**
     * 物料计划排程右表「请购单号」默认值（供需平衡）：根据最新 MRP 计划编号，
     * 从计划档(pspa_t 联 psph_t) 返回 ERP 系统推荐的默认请购单 或 库存（供给项）。
     * 参数（Map）：ent(默认60)、site(默认NBYL)、itemNo(需求品号 psph017)、planNo(最新计划编号 pspa002)、
     *             sourceOrderNo(来源订单号)、sourceOrderSeq(来源订单序号)
     * 返回：List<Map>，列含 supplytype / reqdocno / reqseq / reqqty / availqty / sourceno / sourceseq / supplydate / origsource / reqdate / isdefault
     */
    @SelectProvider(type = PlanSqlProvider.class, method = "defaultSupplyByPlan")
    List<Map<String, Object>> defaultSupplyByPlan(Map<String, Object> params);

    /**
     * 查询品号的「当时实际库存」：inag_t 账面库存合计，仅统计纳入 MRP 计算(inaa009='Y')
     * 且仓库状态有效(inaastus='Y')的库位。
     * 参数（Map）：ent(账套)、site(据点)、itemNo(品号)
     * 返回：SUM(inag008)；无库存记录返回 null
     */
    @SelectProvider(type = PlanSqlProvider.class, method = "queryMrpStock")
    java.math.BigDecimal queryMrpStock(Map<String, Object> params);

    /**
     * 批量查询品号「当时实际库存」：条件与 queryMrpStock 相同，按品号分组一次返回。
     * 参数（Map）：ent、site、items(品号 List)、item0..itemN(独立占位符)
     * 返回：List<Map>，列含 itemno / stockqty
     */
    @SelectProvider(type = PlanSqlProvider.class, method = "queryMrpStockByItems")
    List<Map<String, Object>> queryMrpStockByItems(Map<String, Object> params);

    /**
     * 2026-12-03 可供应库存：SUM(inag008) 扣除同品号且开工日期早于右表预计开工日的 sfakuc016 合计。
     * 参数：ent、site、pairs:[{itemno,planStart}]、item0/date0...；返回 itemno / planStart / availqty。
     */
    @SelectProvider(type = PlanSqlProvider.class, method = "queryAvailableStockByItems")
    List<Map<String, Object>> queryAvailableStockByItems(Map<String, Object> params);

    /**
     * 「按订单批次管控」物料的品名关键字（imaduc_t.imaduc001：不干胶/外箱/外盖/彩盒等）。
     * 仅账套(ent)+据点(site)下生效；只读，不加 FOR UPDATE。
     * 参数（Map）：ent、site；返回：List<Map>，列 imaduc001。
     */
    @SelectProvider(type = PlanSqlProvider.class, method = "queryLotControlKeywords")
    List<Map<String, Object>> queryLotControlKeywords(Map<String, Object> params);

    /**
     * 按「品号 + 订单号」批量查专用批次库存：inag006 = 订单号 或 订单号 || '-' || 订单项次，
     * 其余过滤条件与 queryMrpStockByItems 一致（inag008>0、inaa009='Y'、inaastus='Y'）。
     * 参数（Map）：ent、site、pairs(去重后的品号+订单号对)、item0..itemN / order0..orderN。
     * 返回：List<Map>，列 itemno / orderno / stockqty；无匹配组合不返回行（前端按 0 处理）。
     */
    @SelectProvider(type = PlanSqlProvider.class, method = "queryMrpStockByItemOrders")
    List<Map<String, Object>> queryMrpStockByItemOrders(Map<String, Object> params);

    /**
     * 按订单行（来源单号 sfahuc004 + 来源序号 sfahuc005）查询已排工单合计数量
     * 用于判断订单行是否已排完：ypgds(已排工单数) = 0 表示未排，> 0 表示已排
     * 参数（Map 传入）：
     *   sfahucent   账套，默认 60
     *   sfahucsite  营运据点，默认 NBYL
     *   sfahuc004   来源单号，必填
     *   sfahuc005   来源序号，必填
     * 返回：List<Map>，列含 sfahuc004 / sfahuc005 / ypgds（已排工单数）
     */
    @SelectProvider(type = SfaaSqlProvider.class, method = "orderScheduledQty")
    List<Map<String, Object>> queryOrderScheduledQty(Map<String, Object> params);

    /**
     * 按订单行（来源单号 sfahuc004 + 来源序号 sfahuc005）聚合每个品号(sfahuc002)已排工单数量
     *   ypgds = sum(NVL(sfahuc016, 0))，按 sfahuc002 分组（2026-12-03 已排量统一取排程数量）
     * 用于 queryOrderBom：按 BOM 元件品号(bmba003) 取该品号已排工单数量，计算订单可排数量 ddkpsj
     * 参数（Map 传入）：
     *   sfahucent   账套，默认 60
     *   sfahucsite  营运据点，默认 NBYL
     *   sfahuc004   来源单号，必填
     *   sfahuc005   来源序号，可选（为空则不拼接）
     * 返回：List<Map>，列含 sfahuc002（品号）/ ypgds（已排工单数量）
     */
    @SelectProvider(type = SfaaSqlProvider.class, method = "orderScheduledQtyByItem")
    List<Map<String, Object>> queryOrderScheduledQtyByItem(Map<String, Object> params);

    /**
     * 批量版：按多个订单号一次聚合各品号已排工单数量（ypgds）。
     * 用于批量 BOM 展开时计算订单可排数量。
     * 参数（Map）：sfahucent/sfahucsite + orderNos(订单号 List)
     */
    @SelectProvider(type = SfaaSqlProvider.class, method = "orderScheduledQtyByItemBatch")
    List<Map<String, Object>> queryOrderScheduledQtyByItemBatch(Map<String, Object> params);

    /**
     * 批量版（精确到订单行）：按多个 (订单号, 订单序号) 组合一次聚合各品号已排工单数量。
     * 用于右表回显时批量补「订单可排数量」，替代前端逐行调用 /queryOrderScheduledQty。
     * 参数（Map）：sfahucent/sfahucsite + pairs(List<Map{no,seq}>)
     * 返回列：sfahuc004 / sfahuc005 / sfahuc002 / ypgds
     */
    @SelectProvider(type = SfaaSqlProvider.class, method = "orderScheduledQtyByItemPairs")
    List<Map<String, Object>> queryOrderScheduledQtyByItemPairs(Map<String, Object> params);

    /**
     * 按 订单行(来源单号+来源序号+品号) 聚合已排程数量合计（sfakuc016）
     * 返回：List<Map>，列含 sfahuc004 / sfahuc005 / sfahuc002 / ypgds（已排程数量）
     */
    @SelectProvider(type = SfaaSqlProvider.class, method = "orderUnscheduledQty")
    List<Map<String, Object>> queryOrderUnscheduledQty(Map<String, Object> params);

    /**
     * 将 sfahuc_t 中某工单的 订单号/订单序号/预计开工/预计完工 同步回写 sfaa_t
     * 匹配条件：sfaaent=ent and sfaasite=site and sfaadocno=docno（工单号务必对应）
     * 仅在源值非空且（目标列当前值不同 或 目标列为空）时才更新对应列，否则保持原值
     */
    @UpdateProvider(type = SfaaSqlProvider.class, method = "syncSfaaFromSfahuc")
    int syncSfaaFromSfahuc(Map<String, Object> params);

    /**
     * 主计划档保存时：按工单号同步预计开工/完工日期到 sfaa_t.sfaa019/sfaa020（2026-11-25）。
     * 仅改日期两列，不动来源单号/序号。
     * 参数：ent/site/docno(工单号)/sd(开工)/ed(完工)
     */
    @UpdateProvider(type = SfaaSqlProvider.class, method = "updateEstimatedDates")
    int updateEstimatedDates(Map<String, Object> params);

    /**
     * 车间计划排程「审核」联动：若工单仍为已审核(Y)，更新为已发放(F)。
     * 参数（Map 传入）：ent(账套，默认60由Controller保证)、site(营运据点)、docno(工单号 sfaadocno)
     * 返回影响行数：1=发生了 Y→F 更新；0=工单不存在或状态非 Y（未改动）
     */
    @UpdateProvider(type = SfaaSqlProvider.class, method = "releaseSfaaIfApproved")
    int releaseSfaaIfApproved(Map<String, Object> params);

    // ========== 2026-12-01 P0-2 批量展开性能优化 ==========

    /**
     * 批量关联工单（2026-12-01 P0-2）：一次 SQL 按多组 (sfaa010, sfaa022, sfaa023) 批量查 sfaa_t。
     * 参数：ent/site/keyCount/k{i}item + k{i}doc + k{i}seq (每组 3 个) + sfaastus(可选)
     * 返回列同 listBySourceOrderItem。
     */
    @SelectProvider(type = SfaaSqlProvider.class, method = "listBySourceOrderItemBatch")
    List<Map<String, Object>> listBySourceOrderItemBatch(Map<String, Object> params);

    /**
     * 批量候选工单（2026-12-01 P0-2）：一次 SQL 按多个品号 IN 批量查 sfaa_t。
     * 参数：ent/site/keyCount/k{i}item + sfaastus(可选)
     * 返回列同 listSchedulableByItem（不含推荐工单/库存兜底，由 Controller 补）。
     */
    @SelectProvider(type = SfaaSqlProvider.class, method = "listSchedulableByItemBatch")
    List<Map<String, Object>> listSchedulableByItemBatch(Map<String, Object> params);

}
