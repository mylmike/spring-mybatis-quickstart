package com.itheima.mapper.second;

import org.apache.ibatis.annotations.DeleteProvider;
import org.apache.ibatis.annotations.InsertProvider;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.SelectProvider;

import java.util.List;
import java.util.Map;

/**
 * 需求评审计算结果表 sfaluc_t（dsdata 数据源）
 */
@Mapper
public interface SfalucMapper {

    /** 按品号取计算所需的前置时间 / 批量 / 采购提前期（imae_t + imaf_t，按 ent+site） */
    @SelectProvider(type = SfalucSqlProvider.class, method = "queryItemPlanAttrs")
    Map<String, Object> queryItemPlanAttrs(Map<String, Object> params);

    /** 2026-12-07 性能优化：按多个品号一次取计算属性，替代逐节点 queryItemPlanAttrs */
    @SelectProvider(type = SfalucSqlProvider.class, method = "queryItemPlanAttrsBatch")
    List<Map<String, Object>> queryItemPlanAttrsBatch(Map<String, Object> params);

    /** 取当前账套+据点下最近一个计划编号（psoz002 按时间生成，直接 MAX） */
    @SelectProvider(type = SfalucSqlProvider.class, method = "queryLatestPlanNo")
    Map<String, Object> queryLatestPlanNo(Map<String, Object> params);

    /** 按最近计划编号汇总各料号的预计结存：SUM(psoz036) group by psoz038 */
    @SelectProvider(type = SfalucSqlProvider.class, method = "queryStockByPlan")
    List<Map<String, Object>> queryStockByPlan(Map<String, Object> params);

    /** 按订单号+订单序号查询已保存的计算结果 */
    @SelectProvider(type = SfalucSqlProvider.class, method = "queryByOrder")
    List<Map<String, Object>> queryByOrder(Map<String, Object> params);

    /** 查询当前账套+据点下所有已计算过的订单号+序号（左表行标记用） */
    @SelectProvider(type = SfalucSqlProvider.class, method = "queryCalculatedOrders")
    List<Map<String, Object>> queryCalculatedOrders(Map<String, Object> params);

    /** 重算前清理该订单旧结果 */
    @DeleteProvider(type = SfalucSqlProvider.class, method = "deleteByOrder")
    int deleteByOrder(Map<String, Object> params);

    /** 批量写入计算结果 */
    @InsertProvider(type = SfalucSqlProvider.class, method = "batchInsert")
    int batchInsert(Map<String, Object> params);
}
