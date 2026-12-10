package com.itheima.mapper.second;

import org.apache.ibatis.annotations.DeleteProvider;
import org.apache.ibatis.annotations.InsertProvider;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.SelectProvider;
import org.apache.ibatis.annotations.UpdateProvider;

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

    /**
     * 销售预测左表：预测数据表 xmdcuc_t（2026-12-06 新增）
     * 返回键名映射成 xmdd*：单号='YL'+开单日(YYYY/MM/DD)、序号=xmdcucseq、品号=xmdcuc001、
     *                       预测数量=xmdcuc004、交期=xmdcuc002
     */
    @SelectProvider(type = OrderSqlProvider.class, method = "queryForecastOrders")
    List<Map<String, Object>> queryForecastOrders(Map<String, Object> params);

    /** 2026-12-07 单号流水：查当日 YL+yyyyMMdd 前缀的最大 3 位流水，导入时 +1 生成新单号 */
    @SelectProvider(type = OrderSqlProvider.class, method = "queryMaxForecastDocNo")
    String queryMaxForecastDocNo(Map<String, Object> params);

    /** 销售预测 Excel 导入：按本次文件的 (项次, 单号) 删除旧行，实现同键覆盖 */
    @DeleteProvider(type = OrderSqlProvider.class, method = "deleteForecastByKeys")
    int deleteForecastByKeys(Map<String, Object> params);

    /** 销售预测 Excel 导入：批量写入 xmdcuc_t */
    @InsertProvider(type = OrderSqlProvider.class, method = "batchInsertForecast")
    int batchInsertForecast(Map<String, Object> params);

    /** 2026-12-06 计算后回写预测行展开行数 xmdcuc005（NUMBER 列，按 ent+seq+docno 定位） */
    @UpdateProvider(type = OrderSqlProvider.class, method = "updateForecastExpandedRows")
    int updateForecastExpandedRows(Map<String, Object> params);

    /** 预算结果档：删除该账套+项次的旧结果（主键 ent+seq） */
    @DeleteProvider(type = OrderSqlProvider.class, method = "deleteXmdducBySeq")
    int deleteXmdducBySeq(Map<String, Object> params);

    /** 2026-12-07：跨项次合并重算时按单号整单删除旧明细 */
    @DeleteProvider(type = OrderSqlProvider.class, method = "deleteXmdducByDocNo")
    int deleteXmdducByDocNo(Map<String, Object> params);

    /** 2026-12-07 性能优化：非合并模式按多个项次一次删除旧明细（替代逐 budgetRow 删除） */
    @DeleteProvider(type = OrderSqlProvider.class, method = "deleteXmdducBySeqs")
    int deleteXmdducBySeqs(Map<String, Object> params);

    /** 2026-12-07 性能优化：一次 UPDATE 回写多行的 xmdcuc005 展开行数 */
    @UpdateProvider(type = OrderSqlProvider.class, method = "updateForecastExpandedRowsBatch")
    int updateForecastExpandedRowsBatch(Map<String, Object> params);

    /** 预算结果档：销售预测计算后批量写入（006~008/009 列存在与否由探测开关决定；009=最上层品号） */
    @InsertProvider(type = OrderSqlProvider.class, method = "batchInsertXmdduc")
    int batchInsertXmdduc(Map<String, Object> params);

    /** 2026-12-06 明细模式：按预测单号+项次从 xmdduc_t 读回 BOM 节点计算结果（别名 sfaluc*） */
    @SelectProvider(type = OrderSqlProvider.class, method = "queryXmdducByOrder")
    List<Map<String, Object>> queryXmdducByOrder(Map<String, Object> params);

    /** 2026-12-07 性能修正：合并模式明细只存一份，按预测单号读取整单合并结果 */
    @SelectProvider(type = OrderSqlProvider.class, method = "queryXmdducByDocNo")
    List<Map<String, Object>> queryXmdducByDocNo(Map<String, Object> params);

    /** 2026-12-06 明细模式：从 xmdduc_t 查已计算过的预测单号+项次 */
    @SelectProvider(type = OrderSqlProvider.class, method = "queryCalculatedForecastOrders")
    List<Map<String, Object>> queryCalculatedForecastOrders(Map<String, Object> params);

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
