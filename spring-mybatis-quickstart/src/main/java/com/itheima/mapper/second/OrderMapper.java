package com.itheima.mapper.second;

import org.apache.ibatis.annotations.InsertProvider;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.SelectProvider;

import java.util.List;
import java.util.Map;

@Mapper
public interface OrderMapper {

    /**
     * 订单未交货查询清单（用于前端下拉框绑定）
     * 基于 xmdd_t / xmdc_t / xmda_t 三表关联
     * 限制：仅返回开单日期(xmdadocdt)最近 6 个月的记录
     */
    @SelectProvider(type = OrderSqlProvider.class, method = "queryUndeliveredOrders")
    List<Map<String, Object>> queryUndeliveredOrders(Map<String, Object> params);

    /**
     * 查询未完成订单（订单量 > 已出货量，即尚未出完货）
     * 基于 xmdd_t / xmda_t / xmdc_t / pmaal_t / ooag_t 关联
     * 参数（Map）：xmddent(默认60)、xmddsite(默认NBYL)、
     *            xmdd011_start/xmdd011_end(订单交期范围,可选)、
     *            xmdadocdt_start/xmdadocdt_end(开单日期范围,可选)
     * 返回：List<Map>，列含 xmdddocno/xmddseq/xmdd001/xmdd006/xmdd014/undqty/xmdd011/
     *                      pmaal004/ooag011/salesempno
     */
    @SelectProvider(type = OrderSqlProvider.class, method = "queryUnfinishedOrders")
    List<Map<String, Object>> queryUnfinishedOrders(Map<String, Object> params);

    /**
     * 按「订单号+序号+品号」批量聚合工单入库量 SUM(sfaa050)。
     * 用于 queryUnfinishedOrders 两段式补值：只聚合主查询返回的 300 个键，
     * 参数 ent/site/keyCount/k0doc,k0seq,k0item...（每批 ≤200 个键）。
     */
    @SelectProvider(type = OrderSqlProvider.class, method = "querySfaaWgrkqtyByKeys")
    List<Map<String, Object>> querySfaaWgrkqtyByKeys(Map<String, Object> params);

    /**
     * 查询未结案备单（主计划排程页左表「备单」来源）
     * 基于 psab_t / psaa_t / imaal_t 关联
     * 参数（Map）：psabent(默认60)、psabsite(默认NBYL)、
     *            psabdocno/psabseq/psab001(精确,可选)、psab003_start/psab003_end(交期范围,可选)、
     *            imaal003(品名 like,可选)
     * 返回：List<Map>，列含 psabdocno/psabseq/psab001/psab005/psab006/undqty/psab003/imaal003
     */
    @SelectProvider(type = OrderSqlProvider.class, method = "queryBackupOrders")
    List<Map<String, Object>> queryBackupOrders(Map<String, Object> params);

    /** 查询期初数据（表 K：A=订单号 B=订单序号 C=品号 D=数量） */
    @SelectProvider(type = OrderSqlProvider.class, method = "queryOpeningData")
    List<Map<String, Object>> queryOpeningData(Map<String, Object> params);

    /** 期初数据 BOM 根节点（列名映射为 xmdd*） */
    @SelectProvider(type = OrderSqlProvider.class, method = "queryKItems")
    List<Map<String, Object>> queryKItems(Map<String, Object> params);

    /** 批量写入期初数据（Excel 导入） */
    @InsertProvider(type = OrderSqlProvider.class, method = "batchInsertOpeningData")
    int batchInsertOpeningData(Map<String, Object> params);

}
