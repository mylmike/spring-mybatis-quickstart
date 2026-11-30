package com.itheima.mapper.second;

import com.itheima.pojo.WorkOrderRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.SelectProvider;

import java.util.List;
import java.util.Map;

@Mapper
public interface SfbaMapper {

    /**
     * 工单查询（sfba_t LEFT JOIN sfaa_t），返回单头+单身扁平行
     * 参数统一用 Map 传入，所有条件均可选：
     *   null / 空串 / 纯空白 视为条件未设置，不拼接 where
     *   row_max：未传 / <=0 / 非法 时默认 200
     * 详见 SfbaSqlProvider
     */
    @SelectProvider(type = SfbaSqlProvider.class, method = "queryWorkOrder")
    List<WorkOrderRow> queryWorkOrder(Map<String, Object> params);

    /**
     * 批量查询工单未领量（sfba013/sfba016）及主件生产数量 sfaa012、补货策略 imaf013。
     * 供自动计算齐套性增量模式全量刷新未领量用。参数 workOrders 为工单号 List。
     */
    @SelectProvider(type = SfbaSqlProvider.class, method = "queryWorkOrderUnissuedBatch")
    List<WorkOrderRow> queryWorkOrderUnissuedBatch(Map<String, Object> params);

    /**
     * 批量工单查询（单头+单身）：一次按 sfaadocno IN 查多张工单。
     * 供自动计算齐套性展开阶段使用，替代逐工单 N 次 HTTP 往返。参数 workOrders 为工单号 List。
     */
    @SelectProvider(type = SfbaSqlProvider.class, method = "queryWorkOrdersBatch")
    List<WorkOrderRow> queryWorkOrdersBatch(Map<String, Object> params);
}
