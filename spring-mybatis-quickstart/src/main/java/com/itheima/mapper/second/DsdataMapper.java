package com.itheima.mapper.second;

import org.apache.ibatis.annotations.DeleteProvider;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.InsertProvider;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.SelectProvider;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.UpdateProvider;

import java.util.List;
import java.util.Map;

/**
 * dsdata 数据源对应的 Mapper
 */
@Mapper
public interface DsdataMapper {

    /**
     * 按主键查询 bgbsuc_t 记录
     */
    @SelectProvider(type = BgbsucSqlProvider.class, method = "findByPk")
    Map<String, Object> findBgbsucByPk(Map<String, Object> params);

    /**
     * 新增 bgbsuc_t 记录
     */
    @InsertProvider(type = BgbsucSqlProvider.class, method = "insert")
    int insertBgbsuc(Map<String, Object> params);

    /**
     * 更新 bgbsuc_t 记录
     */
    @UpdateProvider(type = BgbsucSqlProvider.class, method = "update")
    int updateBgbsuc(Map<String, Object> params);

    /**
     * 按条件查询 bgbsuc_t 记录
     */
    @SelectProvider(type = BgbsucSqlProvider.class, method = "query")
    List<Map<String, Object>> queryBgbsuc(Map<String, Object> params);

    /**
     * 按主键删除 bgbsuc_t 记录
     */
    @DeleteProvider(type = BgbsucSqlProvider.class, method = "deleteByPk")
    int deleteBgbsucByPk(Map<String, Object> params);

    /**
     * 按条件删除 bgbsuc_t 记录（账套+据点+部门+年度等）
     */
    @DeleteProvider(type = BgbsucSqlProvider.class, method = "deleteByCondition")
    int deleteBgbsucByCondition(Map<String, Object> params);

    /**
     * 按主键查询 bgbtuc_t 采购价格预算记录
     */
    @SelectProvider(type = BgbtucSqlProvider.class, method = "findByPk")
    Map<String, Object> findBgbtucByPk(Map<String, Object> params);

    /**
     * 新增 bgbtuc_t 采购价格预算记录
     */
    @InsertProvider(type = BgbtucSqlProvider.class, method = "insert")
    int insertBgbtuc(Map<String, Object> params);

    /**
     * 更新 bgbtuc_t 采购价格预算记录
     */
    @UpdateProvider(type = BgbtucSqlProvider.class, method = "update")
    int updateBgbtuc(Map<String, Object> params);

    /**
     * 按条件查询 bgbtuc_t 采购价格预算记录
     */
    @SelectProvider(type = BgbtucSqlProvider.class, method = "query")
    List<Map<String, Object>> queryBgbtuc(Map<String, Object> params);

    /**
     * 按主键删除 bgbtuc_t 采购价格预算记录
     */
    @DeleteProvider(type = BgbtucSqlProvider.class, method = "deleteByPk")
    int deleteBgbtucByPk(Map<String, Object> params);

    /**
     * 按条件删除 bgbtuc_t 采购价格预算记录
     */
    @DeleteProvider(type = BgbtucSqlProvider.class, method = "deleteByCondition")
    int deleteBgbtucByCondition(Map<String, Object> params);

    /**
     * 查询部门编号和名称（ooefl_t + ooeg_t 联合）
     */
    @SelectProvider(type = OoeflSqlProvider.class, method = "queryDept")
    List<Map<String, Object>> queryDept(Map<String, Object> params);

    /** 2026-11-27 主计划查询下拉：成本中心/生产部门（ooefl003 显示名称） */
    @SelectProvider(type = OoeflSqlProvider.class, method = "queryPlanDeptOptions")
    List<Map<String, Object>> queryPlanDeptOptions(Map<String, Object> params);

    /**
     * auth 认证成功后查询用户所属部门（ooag_t + ooefl_t）
     */
    @SelectProvider(type = OoeflSqlProvider.class, method = "queryAuthDept")
    Map<String, Object> queryAuthDept(Map<String, Object> params);

    /**
     * 查询产线名和成本中心（ooeluc_t）
     */
    @SelectProvider(type = OoelucSqlProvider.class, method = "query")
    List<Map<String, Object>> queryOoeluc(Map<String, Object> params);

    /**
     * 2026-11-26 主计划线体下拉：按成本中心编号查 ooeluc_t.ooeluc003 线体名称
     */
    @SelectProvider(type = OoelucSqlProvider.class, method = "queryLinesByCostCenter")
    List<Map<String, Object>> queryLinesByCostCenter(Map<String, Object> params);

    /**
     * 查询科目编码和名称（glacl_t + glac_t 联合）
     */
    @SelectProvider(type = GlaclSqlProvider.class, method = "querySubject")
    List<Map<String, Object>> querySubject(Map<String, Object> params);

    /**
     * 预算与实际差异明细表：实际费用 LEFT JOIN 预算结存，按原 SQL 一次查询
     */
    @SelectProvider(type = BudgetActualSqlProvider.class, method = "queryBudgetActualVariance")
    List<Map<String, Object>> queryBudgetActualVariance(Map<String, Object> params);

    /**
     * 预算采购核价分析报表：APBA 对账单 关联 采购价格预算(bgbtuc_t)，计算采购价差/偏差率/差异额
     */
    @SelectProvider(type = BudgetPurchaseSqlProvider.class, method = "queryBudgetPurchaseAnalysis")
    List<Map<String, Object>> queryBudgetPurchaseAnalysis(Map<String, Object> params);

    /**
     * 查询销售订单单身品号和数量
     */
    @SelectProvider(type = BomSqlProvider.class, method = "queryXmddItems")
    List<Map<String, Object>> queryXmddItems(Map<String, Object> params);

    /**
     * 查询备单单身根节点（主计划排程「备单来源」时 /queryOrderBom 的根节点数据源）
     * 返回列名与 queryXmddItems 对齐（xmdd001/xmdd005/xmdd014/xmdddocno/xmddseq/xmdd011）
     */
    @SelectProvider(type = BomSqlProvider.class, method = "queryPsabItems")
    List<Map<String, Object>> queryPsabItems(Map<String, Object> params);

    /**
     * 销售预测 BOM 根节点（xmdcuc_t，列名映射为 xmdd*，2026-12-06 新增）
     */
    @SelectProvider(type = BomSqlProvider.class, method = "queryXmdcucItems")
    List<Map<String, Object>> queryXmdcucItems(Map<String, Object> params);

    /**
     * 2026-12-08 销售预测后台非合并批量展开：按勾选的 (项次,品号,预计交货日) 精确取根节点。
     * 仍然只取勾选行，不把同单号未勾选行带进来；参数 forecastKeys=[{seq,item,shipDate}]。
     */
    @SelectProvider(type = BomSqlProvider.class, method = "queryXmdcucItemsByKeys")
    List<Map<String, Object>> queryXmdcucItemsByKeys(Map<String, Object> params);

    /**
     * 查询指定主件的下阶 BOM 子件（取默认版本）
     */
    @SelectProvider(type = BomSqlProvider.class, method = "queryBomChildren")
    List<Map<String, Object>> queryBomChildren(@Param("ent") String ent,
                                               @Param("site") String site,
                                               @Param("itemNo") String itemNo,
                                               @Param("imaf013") String imaf013,
                                               @Param("lang") String lang);

    /**
     * 产成品外购物料价格穿透：查询指定主件的下阶 BOM 子件（含上阶成本中心/产品分类等扩展字段，不关联工单/请购单）
     */
    @SelectProvider(type = BomSqlProvider.class, method = "queryProductBomChildren")
    List<Map<String, Object>> queryProductBomChildren(@Param("ent") String ent,
                                                      @Param("site") String site,
                                                      @Param("itemNo") String itemNo,
                                                      @Param("lang") String lang);

    /**
     * 产成品外购物料价格穿透：根节点（主件品号本身）的扩展信息
     */
    @SelectProvider(type = BomSqlProvider.class, method = "queryProductItemInfo")
    Map<String, Object> queryProductItemInfo(@Param("ent") String ent,
                                             @Param("site") String site,
                                             @Param("itemNo") String itemNo,
                                             @Param("lang") String lang);

    /**
     * 产成品外购物料价格穿透：按录入年月统计各元件料号的采购入库数量/含税金额/单价
     */
    @SelectProvider(type = BomSqlProvider.class, method = "queryPurchaseInbound")
    List<Map<String, Object>> queryPurchaseInbound(@Param("ent") String ent,
                                                   @Param("site") String site,
                                                   @Param("year") String year,
                                                   @Param("month") String month,
                                                   @Param("itemNos") List<String> itemNos);

    /**
     * 产成品外购物料价格穿透：上年度平均采购单价（含税），按元件料号聚合上一年全年
     */
    @SelectProvider(type = BomSqlProvider.class, method = "queryLastYearPurchasePrice")
    List<Map<String, Object>> queryLastYearPurchasePrice(@Param("ent") String ent,
                                                         @Param("site") String site,
                                                         @Param("year") String year,
                                                         @Param("itemNos") List<String> itemNos);

    /**
     * 产成品外购物料价格穿透：当期对账单均价（发票单价），按品号 + 查询年/月 聚合
     */
    @SelectProvider(type = BomSqlProvider.class, method = "queryStatementInvoicePrice")
    List<Map<String, Object>> queryStatementInvoicePrice(@Param("ent") String ent,
                                                        @Param("site") String site,
                                                        @Param("year") String year,
                                                        @Param("month") String month,
                                                        @Param("itemNos") List<String> itemNos);

    /**
     * 查询品号基本资料 imaf_t 的补货策略（imaf013）
     */
    @SelectProvider(type = ItemImSqlProvider.class, method = "queryByItem")
    Map<String, Object> queryItemIm(@Param("ent") String ent,
                                    @Param("site") String site,
                                    @Param("item") String item);

    /**
     * 查询品号描述 imaal_t 的品名（imaal003）、规格（imaal004）
     */
    @SelectProvider(type = ItemDescSqlProvider.class, method = "queryByItem")
    Map<String, Object> queryItemDesc(@Param("ent") String ent,
                                      @Param("lang") String lang,
                                      @Param("item") String item);

    /**
     * 按品号列表批量查品名/规格（自动计算补齐联动列，参数 Map: ent/lang/items）
     */
    @SelectProvider(type = ItemDescSqlProvider.class, method = "queryByItems")
    List<Map<String, Object>> queryItemDescBatch(Map<String, Object> params);

    /**
     * 按品号列表批量查补货策略 imaf013（参数 Map: ent/site/items）
     */
    @SelectProvider(type = ItemImSqlProvider.class, method = "queryByItems")
    List<Map<String, Object>> queryItemImBatch(Map<String, Object> params);

    /**
     * 模糊查询物料品名/规格：品号精确 + 品名/规格 like
     * 参数（Map）：imaalent(默认60)、imaal002(默认zh_CN)、
     *            imaal001(品号,可选)、imaal003(品名,可选)、imaal004(规格,可选)
     * 返回：List<Map>，列含 imaal001 / imaal003 / imaal004
     */
    @SelectProvider(type = ItemDescSqlProvider.class, method = "search")
    List<Map<String, Object>> searchItemDesc(Map<String, Object> params);

    /**
     * 查询管理系统菜单目录 gzweuc_t 原始数据
     */
    @SelectProvider(type = GzweucSqlProvider.class, method = "queryMenuTree")
    List<Map<String, Object>> queryMenuTree(Map<String, Object> params);

    /**
     * 菜单维护：gzweuc_t 明细列表（ent + 上阶编号/编号/名称关键字过滤）
     * 参数（Map）：ent(默认60)、parentCode(可选)、keyword(编号或名称模糊，可选)
     */
    @SelectProvider(type = GzweucManageSqlProvider.class, method = "query")
    List<Map<String, Object>> queryGzweuc(Map<String, Object> params);

    /** 菜单维护：取「自身编号 → 上阶编号」关系，供编辑时校验父级成环 */
    @SelectProvider(type = GzweucManageSqlProvider.class, method = "queryParentLinks")
    List<Map<String, Object>> queryGzweucParentLinks(Map<String, Object> params);

    /** 菜单维护：按 ent+上阶+自身 查重 */
    @SelectProvider(type = GzweucManageSqlProvider.class, method = "countByPk")
    int countGzweucByPk(Map<String, Object> params);

    /** 菜单维护：统计子菜单数（排除 000 自引用），防止删除后产生孤儿菜单 */
    @SelectProvider(type = GzweucManageSqlProvider.class, method = "countChildren")
    int countGzweucChildren(Map<String, Object> params);

    /** 菜单维护：统计 gzypuc_t 权限引用数，防止删除后留下孤立授权 */
    @SelectProvider(type = GzweucManageSqlProvider.class, method = "countPermissionRef")
    int countGzweucPermissionRef(Map<String, Object> params);

    /** 菜单维护：新增一条菜单 */
    @InsertProvider(type = GzweucManageSqlProvider.class, method = "insert")
    int insertGzweuc(Map<String, Object> params);

    /** 菜单维护：按旧上阶+自身编号定位，修改上阶/顺序/名称/状态 */
    @UpdateProvider(type = GzweucManageSqlProvider.class, method = "update")
    int updateGzweuc(Map<String, Object> params);

    /** 菜单维护：按 ent+上阶+自身 删除 */
    @DeleteProvider(type = GzweucManageSqlProvider.class, method = "deleteByPk")
    int deleteGzweucByPk(Map<String, Object> params);

    /**
     * BOM 展开时关联工单主表 sfaa_t
     * 条件：sfaaent(账套) + sfaasite(据点) + sfaa022(来源单号) + sfaa023(来源序号，可选)
     * 返回行含 sfaa010(生产料号)，供 Java 侧与 BOM 元件 bmba003 匹配
     */
    @SelectProvider(type = SfaaBomSqlProvider.class, method = "queryByOrder")
    List<Map<String, Object>> querySfaaByOrder(Map<String, Object> params);

    /**
     * BOM 展开时关联「工单计划排程档」sfahuc_t（按订单号/序号）取工单信息。
     * 与 querySfaaByOrder 返回字段一致，供 Java 侧按 sfaa010 建索引；优先级高于直接关联 sfaa_t。
     */
    @SelectProvider(type = SfaaBomSqlProvider.class, method = "queryBySchedule")
    List<Map<String, Object>> querySfaaBySchedule(Map<String, Object> params);

    /**
     * 采购件关联请购单/采购单（pmdb_t/pmda_t/pmdp_t/pmdo_t 联合查询）。
     * 返回字段复用工单字段名（sfaadocno/sfaa019/sfaa020/sfaa012/sfaa050）+ itemNo(请购品号)。
     */
    @SelectProvider(type = QgdSqlProvider.class, method = "queryQgd")
    List<Map<String, Object>> queryQgd(Map<String, Object> params);

    /**
     * 查询品号基础信息（imae_t）
     * 当前仅取标准工时 imae051，后续有需求可直接扩展 SELECT 字段
     * imaeent 数值型（默认 60），imaesite 字符型（默认 NBYL），imae001 为品号
     */
    @Select("select imae051 from imae_t " +
            "where imaeent = #{imaeent} " +
            "and imaesite = #{imaesite} " +
            "and imae001 = #{imae001}")
    List<Map<String, Object>> findImae051(@Param("imaeent") String imaeent,
                                          @Param("imaesite") String imaesite,
                                          @Param("imae001") String imae001);

    /**
     * 批量版 findImae051：按多个品号 IN 一次查所有标准工时（imae051）。
     * 参数（Map）：imaeent / imaesite / items(品号 List)
     * 返回：List<Map>，列含 imae001(品号) / imae051(标准工时)
     */
    @Select({"<script>",
             "SELECT imae001, imae051 FROM imae_t ",
             "WHERE imaeent = #{imaeent} AND imaesite = #{imaesite} ",
             "AND imae001 IN ",
             "<foreach collection='items' item='it' open='(' separator=',' close=')'>#{it}</foreach>",
             "</script>"})
    List<Map<String, Object>> findImae051Batch(Map<String, Object> params);

    /**
     * 按 账套 + 据点 + 品号 查询品号默认成本中心（imae035）及其名称（ooefl003，按语言 lang）
     * 用于 BOM 根节点（订单品号）补充默认成本中心信息
     */
    @Select("SELECT e.imae035 AS imae035, d.ooefl003 AS imae035Name " +
            "FROM imae_t e " +
            "LEFT JOIN ooefl_t d ON d.ooeflent = e.imaeent AND d.ooefl001 = e.imae035 AND d.ooefl002 = #{lang} " +
            "WHERE e.imaeent = #{ent} AND e.imaesite = #{site} AND e.imae001 = #{item}")
    Map<String, Object> queryItemCostCenter(@Param("ent") String ent,
                                            @Param("site") String site,
                                            @Param("item") String item,
                                            @Param("lang") String lang);

    /**
     * 批量版 queryItemCostCenter：按多个品号一次查询。
     * 参数（Map）：ent/site/lang/items(品号 List)
     */
    @SelectProvider(type = BomSqlProvider.class, method = "queryItemCostCenterBatch")
    List<Map<String, Object>> queryItemCostCenterBatch(Map<String, Object> params);

    /**
     * 批量 BOM 展开：按多个订单号一次查 sfaa_t 直接关联工单（用于批量展开）。
     */
    @SelectProvider(type = SfaaBomSqlProvider.class, method = "queryByOrderBatch")
    List<Map<String, Object>> querySfaaByOrderBatch(Map<String, Object> params);

    /**
     * 批量 BOM 展开：按多个订单号一次查 sfahuc_t + sfaa_t 排程档工单（用于批量展开）。
     */
    @SelectProvider(type = SfaaBomSqlProvider.class, method = "queryByScheduleBatch")
    List<Map<String, Object>> querySfaaByScheduleBatch(Map<String, Object> params);

    /**
     * 批量 BOM 展开：按多个订单号一次查 qgd 请购单/采购单。
     */
    @SelectProvider(type = QgdSqlProvider.class, method = "queryQgdBatch")
    List<Map<String, Object>> queryQgdBatch(Map<String, Object> params);

    /**
     * 查询物料计划档 sfakuc_t：按 账套 + 据点 + 订单号 + 订单序号，关联请购单数量与已收货数量。
     * 供前端「物料计划排程」右表展示前期已排好的物料计划。
     */
    @SelectProvider(type = SfakucSqlProvider.class, method = "queryMaterialPlan")
    List<Map<String, Object>> queryMaterialPlan(Map<String, Object> params);

    /** 批量已收货数量（按 请购单号+序号 聚合 pmdo015），用于物料计划档分页后补值 */
    @SelectProvider(type = RequisitionSqlProvider.class, method = "queryRecvQtyByKeys")
    List<Map<String, Object>> queryRecvQtyByKeys(Map<String, Object> params);

    /** 批量采购回复备注（pmdnud002），用于物料计划档分页后补值 */
    @SelectProvider(type = RequisitionSqlProvider.class, method = "queryPmReplyRemarkByKeys")
    List<Map<String, Object>> queryPmReplyRemarkByKeys(Map<String, Object> params);

    /** 请购单身备注(pmdb050)：用于「请购单号/序号变更」时记录旧备注值 */
    @Select("SELECT pmdb050 FROM pmdb_t WHERE pmdbent = TO_NUMBER(#{ent}) " +
            "AND TRIM(TO_CHAR(pmdbdocno)) = TRIM(#{docno}) " +
            "AND TRIM(TO_CHAR(pmdbseq)) = TRIM(#{seq}) AND ROWNUM = 1")
    String selectPmdb050(@Param("ent") String ent, @Param("docno") String docno, @Param("seq") String seq);

    /** 回写请购单身备注(pmdb050)：订单号-订单序号-1-1 */
    @Update("UPDATE pmdb_t SET pmdb050 = #{remark} WHERE pmdbent = TO_NUMBER(#{ent}) " +
            "AND TRIM(TO_CHAR(pmdbdocno)) = TRIM(#{docno}) " +
            "AND TRIM(TO_CHAR(pmdbseq)) = TRIM(#{seq})")
    int updatePmdb050(@Param("ent") String ent, @Param("docno") String docno,
                      @Param("seq") String seq, @Param("remark") String remark);

    /** 请购单身需求日期(pmdb030)：用于「需求日期变更」时记录旧值 */
    @Select("SELECT TO_CHAR(pmdb030, 'YYYY-MM-DD') FROM pmdb_t WHERE pmdbent = TO_NUMBER(#{ent}) " +
            "AND TRIM(TO_CHAR(pmdbdocno)) = TRIM(#{docno}) " +
            "AND TRIM(TO_CHAR(pmdbseq)) = TRIM(#{seq}) AND ROWNUM = 1")
    String selectPmdb030(@Param("ent") String ent, @Param("docno") String docno, @Param("seq") String seq);

    /** 回写请购单身需求日期(pmdb030) */
    @Update("UPDATE pmdb_t SET pmdb030 = TO_DATE(#{needDate}, 'YYYY-MM-DD') " +
            "WHERE pmdbent = TO_NUMBER(#{ent}) " +
            "AND TRIM(TO_CHAR(pmdbdocno)) = TRIM(#{docno}) " +
            "AND TRIM(TO_CHAR(pmdbseq)) = TRIM(#{seq})")
    int updatePmdb030(@Param("ent") String ent, @Param("docno") String docno,
                      @Param("seq") String seq, @Param("needDate") String needDate);

    /** 变更历程 logiuc_t：logiuc001 用户 / logiuc003 时间 / logiuc004 旧值 / logiuc006 新值 / logiucud004 字段 / logiucud005 字段名 / logiucud006 请购单号 / logiucud007 请购序号 */
    @Insert("INSERT INTO logiuc_t (logiuc001, logiuc003, logiuc004, logiuc006, logiucud004, logiucud005, logiucud006, logiucud007) " +
            "VALUES (#{userName}, SYSDATE, #{oldValue}, #{newValue}, #{fieldCode}, #{fieldName}, #{docno}, #{seq})")
    int insertLogiuc(@Param("userName") String userName, @Param("oldValue") String oldValue,
                     @Param("newValue") String newValue, @Param("fieldCode") String fieldCode,
                     @Param("fieldName") String fieldName, @Param("docno") String docno,
                     @Param("seq") String seq);

    /**
     * 「自动计算物料齐套性」前置检查：确认新增列是否已由 DBA 加到表中。
     * 从数据字典 all_tab_columns 读取，不做任何写操作。
     */
    @Select("SELECT table_name, column_name, data_type FROM all_tab_columns " +
            "WHERE table_name IN ('SFAKUC_T','SFAHUC_T') " +
            "AND column_name IN ('SFAKUC009','SFAKUC017','SFAKUC018','SFAKUC019','SFAKUC020','SFAKUC021'," +
            "'SFAKUCCRTDT','SFAKUCCRTID'," +
            "'SFAHUC017','SFAHUC018','SFAHUC019','SFAHUC020','SFAHUC021')")
    List<Map<String, Object>> queryPlanColumns();

    /**
     * 销售预测新增列探测（2026-12-06）：queryPlanColumns 的 WHERE 白名单只含 SFAKUC/SFAHUC，
     * 用它探测 XMDCUC005/XMDDUC006~009 永远返回 false（实测 xmdcuc005 已同步但左表仍查不到展开行数）。
     * 这里单独按预测表/预算表白名单查一次，避免为探测新列改动原齐套探测口径。
     */
    @Select("SELECT table_name, column_name, data_type FROM all_tab_columns " +
            "WHERE table_name IN ('XMDCUC_T','XMDDUC_T') " +
            "AND column_name IN ('XMDCUC005','XMDDUC006','XMDDUC007','XMDDUC008','XMDDUC009'," +
            "'XMDDUCDOCNO','XMDDUC010','XMDDUC011','XMDDUC012','XMDDUC013','XMDDUC014')")
    List<Map<String, Object>> queryForecastColumns();

    /**
     * 2026-12-06：预算结果档是否具备「按 BOM 节点存明细」的主键。
     * 列加好但主键仍是 (ent, seq) 时，一个项次写多行会 ORA-00001；
     * 只读查主键列，未扩键前自动退回「每个预测行一行」老口径，不阻塞原功能。
     */
    @Select("SELECT b.column_name FROM user_constraints a " +
            "JOIN user_cons_columns b ON a.constraint_name = b.constraint_name " +
            "WHERE a.table_name = 'XMDDUC_T' AND a.constraint_type = 'P'")
    List<Map<String, Object>> queryXmdducPkColumns();

    /**
     * 自动计算齐套性：按「库存可供应量(sfakuc017) - 工单未领量(sfakuc014) >= 0」回写是否齐套(sfakuc019)。
     * workOrders 非空时只回写本次计算涉及的工单，避免整账套/据点全表更新与长时间行锁；
     * 据点列不加 TRIM（走索引），工单号加 TRIM（与 SfakucSqlProvider 的过滤口径一致，兼容 CHAR 补空格）。
     */
    @Update({"<script>",
            "UPDATE sfakuc_t SET sfakuc019 = ",
            "CASE WHEN NVL(sfakuc014, 0) &lt;= 0 THEN 'Y' ",
            "     WHEN NVL(sfakuc017, 0) - NVL(sfakuc014, 0) >= 0 THEN 'Y' ",
            "     ELSE 'N' END ",
            "WHERE sfakucent = TO_NUMBER(#{ent}) AND sfakucsite = #{site}",
            "<if test='workOrders != null and workOrders.size() > 0'>",
            " AND TRIM(sfakuc010) IN ",
            "<foreach collection='workOrders' item='wo' open='(' separator=',' close=')'>#{wo}</foreach>",
            "</if>",
            "</script>"})
    int updateSfakucKitFlag(@Param("ent") String ent, @Param("site") String site,
                            @Param("workOrders") List<String> workOrders);

    /**
     * 自制件 / 委外件：按 账套+据点+来源订单号+来源序号+生产料号 查对应生产工单（取开单日期最新一张）。
     * 自动计算物料齐套性时，用该工单代替请购单：工单号→请购单号、sfaa012→请购数量、sfaa050→已收货数量。
     */
    @Select("SELECT * FROM (SELECT sfaadocno, sfaa012, sfaa050, sfaa020 FROM sfaa_t " +
            "WHERE sfaaent = TO_NUMBER(#{ent}) AND TRIM(sfaasite) = TRIM(#{site}) " +
            "AND TRIM(sfaa022) = TRIM(#{orderno}) AND TRIM(sfaa023) = TRIM(#{orderseq}) " +
            "AND TRIM(sfaa010) = TRIM(#{itemno}) ORDER BY sfaadocdt DESC) WHERE ROWNUM <= 1")
    Map<String, Object> querySubWorkOrder(@Param("ent") String ent,
                                          @Param("site") String site,
                                          @Param("orderno") String orderno,
                                          @Param("orderseq") String orderseq,
                                          @Param("itemno") String itemno);

    /**
     * 自制件 / 委外件：批量按 (订单号, 订单序号, 品号) 查对应生产工单（取开单日期最新一张）。
     * 自动计算「展开工单单身」阶段替代上千次逐 key 请求，用 ROW_NUMBER() 窗口函数一次算完。
     * 参数（Map）：ent / site / keys(List&lt;Map&gt;，元素含 orderno/orderseq/itemno)；单批 ≤300。
     * 返回列：sfaadocno / sfaa012 / sfaa050 / sfaa020 / orderno / orderseq / itemno
     */
    @SelectProvider(type = SubWorkOrderSqlProvider.class, method = "querySubWorkOrderBatch")
    List<Map<String, Object>> querySubWorkOrderBatch(Map<String, Object> params);

    /**
     * 按主键查询 sfakuc_t 是否存在（物料计划排程保存时判重用）
     */
    @SelectProvider(type = SfakucSqlProvider.class, method = "findByPk")
    Map<String, Object> findSfakucByPk(Map<String, Object> params);

    /**
     * 新增 sfakuc_t 记录（7 主键列 + 值列 sfakuc003/sfakuc006/sfakuc016 + sfakuc011）
     */
    @InsertProvider(type = SfakucSqlProvider.class, method = "insert")
    int insertSfakuc(Map<String, Object> params);

    /**
     * 批量新增 sfakuc_t（Oracle INSERT ALL，单次 100 行）
     * 自动计算保存用：逐行 INSERT 每行一次网络往返，1000+ 行实测约 44s。
     * 参数（Map）：list = List&lt;Map&gt;，元素字段与 insertSfakuc 相同
     */
    @InsertProvider(type = SfakucSqlProvider.class, method = "insertBatch")
    int insertSfakucBatch(Map<String, Object> params);

    /**
     * 按主键更新 sfakuc_t 记录（仅更新 sfakuc003/sfakuc006/sfakuc016）
     */
    @UpdateProvider(type = SfakucSqlProvider.class, method = "updateByPk")
    int updateSfakucByPk(Map<String, Object> params);

    /**
     * 按主键删除 sfakuc_t 记录
     */
    @DeleteProvider(type = SfakucSqlProvider.class, method = "deleteByPk")
    int deleteSfakucByPk(Map<String, Object> params);

    /**
     * 「自动计算物料齐套性」：清空指定账套 + 营运据点下的全部 sfakuc_t 记录
     * 参数：ent(账套)、site(据点)；返回删除行数
     */
    @DeleteProvider(type = SfakucSqlProvider.class, method = "clearByEntSite")
    int clearSfakucByEntSite(Map<String, Object> params);

    /**
     * 物料计划排程「>」：按 订单号+订单序号+品号 从请购单身(pmdb_t) 带出默认请购数据。
     */
    @SelectProvider(type = RequisitionSqlProvider.class, method = "queryRequisitionByOrder")
    List<Map<String, Object>> queryRequisitionByOrder(Map<String, Object> params);

    /**
     * 批量版 queryRequisitionByOrder：按 (订单号,订单序号) 列表一次查回全部品号的请购单。
     * 自动计算「展开工单单身」阶段替代逐订单项次请求（原几百次 HTTP）。单批建议 keys ≤ 100。
     */
    @SelectProvider(type = RequisitionSqlProvider.class, method = "queryRequisitionByOrderBatch")
    List<Map<String, Object>> queryRequisitionByOrderBatch(Map<String, Object> params);

    /**
     * 物料计划排程右表「请购单号」：按 需求品号(pmdb004) 抓取系统对应请购单列表。
     * 参数（Map）：ent(默认60)、site(默认NBYL)、itemNo(需求品号,必填)
     */
    @SelectProvider(type = RequisitionSqlProvider.class, method = "queryRequisitionByItem")
    List<Map<String, Object>> queryRequisitionByItem(Map<String, Object> params);

    /**
     * 批量版：按品号列表(IN)一次查询候选请购单（自动计算「未关联请购单」用）
     * 参数（Map）：ent、site、items(品号 List，单批 ≤300)
     */
    @SelectProvider(type = RequisitionSqlProvider.class, method = "queryRequisitionByItemBatch")
    List<Map<String, Object>> queryRequisitionByItemBatch(Map<String, Object> params);

    /**
     * 查询请购单可排数量：请购单数量(pmdb006) - 已排程数量合计(SUM sfakuc016)
     * 按 账套+据点+请购单号+请购序号+品号 维度汇总，供右表「请购可排余量」联动
     * 返回：List<Map>，列含 sfakuc001 / sfakuc0012 / sfakuc002 / reqSchedulableQty
     */
    @SelectProvider(type = RequisitionSqlProvider.class, method = "requisitionSchedulableQty")
    List<Map<String, Object>> queryRequisitionSchedulableQty(Map<String, Object> params);

    /**
     * 批量查询请购单可排数量：itemList=去重品号（单批 <= 500），一次 SQL 返回所有候选。
     * 与单条版 queryRequisitionSchedulableQty 口径一致，供自动计算的万级 items 批量场景使用。
     */
    @SelectProvider(type = RequisitionSqlProvider.class, method = "requisitionSchedulableQtyBatch")
    List<Map<String, Object>> queryRequisitionSchedulableQtyBatch(Map<String, Object> params);

    /**
     * 按用户账号查询权限（gzypuc_t）
     * 参数（Map）：gzypucent(默认60)、gzypucld(默认NBYL)、gzypuc001(用户账号,必填)
     * 返回：List<Map>，列含 gzypuc002(功能菜单编号)、gzypuc003(权限)、gzypuc004(功能)、gzypuc005(权限部门)
     */
    @SelectProvider(type = GzypucSqlProvider.class, method = "queryByUser")
    List<Map<String, Object>> queryUserPermission(Map<String, Object> params);

    /**
     * 权限设置：人员清单（ooag_t + ooefl_t）
     * 参数（Map）：ent(账套)、keyword(账号/姓名模糊)
     */
    @SelectProvider(type = PermissionStaffSqlProvider.class, method = "query")
    List<Map<String, Object>> queryPermissionStaff(Map<String, Object> params);

    /**
     * 权限设置：按账套+据点查询 gzypuc_t 授权明细，账号可选
     */
    @SelectProvider(type = GzypucManageSqlProvider.class, method = "query")
    List<Map<String, Object>> queryGzypuc(Map<String, Object> params);

    /** 权限设置：新增一条 gzypuc_t 授权 */
    @InsertProvider(type = GzypucManageSqlProvider.class, method = "insert")
    int insertGzypuc(Map<String, Object> params);

    /** 权限设置：更新一条 gzypuc_t 授权的可变字段 */
    @UpdateProvider(type = GzypucManageSqlProvider.class, method = "update")
    int updateGzypuc(Map<String, Object> params);

    /** 权限设置：按业务唯一键删除一条 gzypuc_t 授权 */
    @DeleteProvider(type = GzypucManageSqlProvider.class, method = "deleteByPk")
    int deleteGzypucByPk(Map<String, Object> params);

    /** 权限设置：清空某账号的全部 gzypuc_t 授权 */
    @DeleteProvider(type = GzypucManageSqlProvider.class, method = "deleteByAccount")
    int deleteGzypucByAccount(Map<String, Object> params);

    /**
     * 计划员成本中心维护：oolfuc_t 列表，带员工姓名(ooag011)与成本中心名称(ooefl003)
     * 参数（Map）：ent(默认60)、site(默认NBYL)、keyword(账号/姓名模糊，可选)、costCenter(编码精确，可选)
     */
    @SelectProvider(type = OolfucManageSqlProvider.class, method = "query")
    List<Map<String, Object>> queryOolfuc(Map<String, Object> params);

    /** 计划员成本中心维护：下拉选项（ooeg001 编码 + ooefl003 名称，zh_CN） */
    @SelectProvider(type = OolfucManageSqlProvider.class, method = "queryCostCenters")
    List<Map<String, Object>> queryPlannerCostCenters(Map<String, Object> params);

    /** 计划员成本中心维护：按业务主键(ent+site+账号+成本中心)统计，用于查重 */
    @SelectProvider(type = OolfucManageSqlProvider.class, method = "existsByPk")
    int countOolfucByPk(Map<String, Object> params);

    /** 计划员成本中心维护：新增员工-成本中心对照 */
    @InsertProvider(type = OolfucManageSqlProvider.class, method = "insert")
    int insertOolfuc(Map<String, Object> params);

    /** 计划员成本中心维护：按旧业务键修改账号/成本中心 */
    @UpdateProvider(type = OolfucManageSqlProvider.class, method = "update")
    int updateOolfuc(Map<String, Object> params);

    /** 计划员成本中心维护：按业务主键删除 */
    @DeleteProvider(type = OolfucManageSqlProvider.class, method = "deleteByPk")
    int deleteOolfucByPk(Map<String, Object> params);

    /** 成本中心前置日期设置：ooemuc_t 列表（成本中心编码/名称 + 前置天数 + 补货策略） */
    @SelectProvider(type = OoemucSqlProvider.class, method = "query")
    List<Map<String, Object>> queryOoemuc(Map<String, Object> params);

    /** 成本中心前置日期设置：按业务主键(ent+site+成本中心+补货策略)统计，用于查重 */
    @SelectProvider(type = OoemucSqlProvider.class, method = "existsByPk")
    int countOoemucByPk(Map<String, Object> params);

    /** 成本中心前置日期设置：新增配置 */
    @InsertProvider(type = OoemucSqlProvider.class, method = "insert")
    int insertOoemuc(Map<String, Object> params);

    /** 成本中心前置日期设置：按旧业务主键修改成本中心/前置天数/补货策略 */
    @UpdateProvider(type = OoemucSqlProvider.class, method = "update")
    int updateOoemuc(Map<String, Object> params);

    /** 成本中心前置日期设置：按业务主键删除 */
    @DeleteProvider(type = OoemucSqlProvider.class, method = "deleteByPk")
    int deleteOoemucByPk(Map<String, Object> params);

    // ========== 系统设置 > 计划排程逻辑（ooenuc_t） ==========

    /** 计划排程逻辑：ooenuc_t 列表（逻辑编号/逻辑名/节点排序/节点名称/生产周期/备注） */
    @SelectProvider(type = OoenucSqlProvider.class, method = "query")
    List<Map<String, Object>> queryOoenuc(Map<String, Object> params);

    /** 计划排程逻辑：按业务主键(ent+site+逻辑编号+逻辑名+节点排序)统计，用于查重 */
    @SelectProvider(type = OoenucSqlProvider.class, method = "existsByPk")
    int countOoenucByPk(Map<String, Object> params);

    /** 计划排程逻辑：新增配置 */
    @InsertProvider(type = OoenucSqlProvider.class, method = "insert")
    int insertOoenuc(Map<String, Object> params);

    /** 计划排程逻辑：按旧业务主键修改三列主键 + 节点属性 */
    @UpdateProvider(type = OoenucSqlProvider.class, method = "update")
    int updateOoenuc(Map<String, Object> params);

    /** 计划排程逻辑：按业务主键删除 */
    @DeleteProvider(type = OoenucSqlProvider.class, method = "deleteByPk")
    int deleteOoenucByPk(Map<String, Object> params);

    /**
     * 物料请购追踪：按条件查询请购单身及采购/收货明细（Part 一 请购物料清单）
     * 参数（Map）：ent(默认60)、site(默认NBYL)、lang(默认zh_CN)、
     *            reqNo(请购单号)、itemNo(物料)、poNo(采购单号)、buyerName(采购员)、
     *            supplierCode(供应商编码)、supplierName(供应商名称)、itemName(品名)、
     *            spec(规格)、purchaseDateStart/purchaseDateEnd(采购日期起止区间,YYYY-MM-DD)，为空则不拼接
     * 返回：List<Map>，列含 来源单号/审核日期/请购单备注(pmda022)/请购单号/请购号/请购物料/品名/规格/计划员/需求日期/
     *            行状态/采购单号/采购日期/采购序号/采购项序/采购员/供应商/供应商名称/
     *            请购需求数量/采购数量/分批采购数/已收货数量/验退数量/已请未转量/采购未交量/
     *            收货数量(pmdt020)/最后一次收货日期(pmdsdocdt)
     */
    /** 物料请购追踪 分支一：请购单来源（pmdb→pmdp），独立 ROWNUM 截断，Java 侧与分支二合并 */
    @SelectProvider(type = RequisitionTrackSqlProvider.class, method = "queryRequisitionTrackingMain")
    List<Map<String, Object>> queryRequisitionTrackingMain(Map<String, Object> params);

    /** 物料请购追踪 分支二：委外工单来源（sfaa→pmdp，pmdp003=工单号），独立 ROWNUM 截断 */
    @SelectProvider(type = RequisitionTrackSqlProvider.class, method = "queryRequisitionTrackingSub")
    List<Map<String, Object>> queryRequisitionTrackingSub(Map<String, Object> params);

    /**
     * 物料请购追踪 - 收货/检验子表：按 采购单号(poNo)+采购序号(poSeq) 查询收货(pmdt_t)与检验(qcba_t)明细
     */
    @SelectProvider(type = RequisitionTrackSqlProvider.class, method = "queryReceiveDetail")
    List<Map<String, Object>> queryReceiveDetail(Map<String, Object> params);

    /**
     * 采购回复备注：更新采购单(pmdn_t) 自定义字段 pmdnud002。
     * 按 账套(pmdnent) + 采购单号(pmdndocno) + 采购序号(pmdnseq) 定位唯一行。
     * @return 影响行数（0 = 未找到对应采购单行）
     */
    @Update("UPDATE pmdn_t SET pmdnud002 = #{reply} "
            + "WHERE pmdnent = #{ent} AND pmdndocno = #{poNo} AND pmdnseq = #{poSeq}")
    int updateRequisitionReply(Map<String, Object> params);

    /** 查询采购单(pmdl_t)对应的采购员中文姓名(ooag011)，用于采购回复备注的权限校验 */
    @Select("SELECT a.ooag011 AS buyerName FROM ooag_t a "
            + "JOIN pmdl_t l ON l.pmdlent = a.ooagent AND l.pmdl002 = a.ooag001 "
            + "WHERE l.pmdlent = #{ent} AND l.pmdldocno = #{poNo} AND l.pmdlstus = 'Y' AND ROWNUM <= 1")
    String queryBuyerNameByPo(@Param("ent") String ent, @Param("poNo") String poNo);

    /** 性能诊断：请购追踪相关表的索引列（只读） */
    @Select("SELECT table_name, index_name, column_name, column_position "
            + "FROM all_ind_columns "
            + "WHERE table_name IN ('PMDB_T','PMDP_T','PMDO_T','PMDN_T','PMDT_T','PMDA_T','PMDL_T','SFAA_T','PMDS_T','IMAAL_T','OOAG_T','PMAAL_T') "
            + "ORDER BY table_name, index_name, column_position")
    List<Map<String, Object>> diagIndexes();

    /** 性能诊断：相关表的行数统计与最近分析时间（只读） */
    @Select("SELECT table_name, num_rows, TO_CHAR(last_analyzed, 'YYYY-MM-DD') AS last_analyzed "
            + "FROM all_tables "
            + "WHERE table_name IN ('PMDB_T','PMDP_T','PMDO_T','PMDN_T','PMDT_T','PMDA_T','PMDL_T','SFAA_T','PMDS_T','IMAAL_T','OOAG_T','PMAAL_T') "
            + "ORDER BY table_name")
    List<Map<String, Object>> diagTables();

    /** 性能诊断：当前连接的使用者与当前 schema（只读） */
    @Select("SELECT USER AS cur_user, SYS_CONTEXT('USERENV','CURRENT_SCHEMA') AS cur_schema FROM dual")
    Map<String, Object> diagSession();

    /** 性能诊断：当前连接的建索引相关权限（只读） */
    @Select("SELECT privilege FROM session_privs WHERE privilege LIKE '%INDEX%'")
    List<Map<String, Object>> diagPrivs();

    /** 性能诊断：pmdl_t 等表经同义词指向的真实 owner（只读） */
    @Select("SELECT owner, table_owner, table_name FROM all_synonyms "
            + "WHERE synonym_name IN ('PMDL_T','PMDB_T','PMDN_T','PMDP_T')")
    List<Map<String, Object>> diagSynonyms();

    /** 性能诊断：pmdl_t 现有索引所在表空间（只读） */
    @Select("SELECT table_name, index_name, tablespace_name FROM all_indexes WHERE table_name = 'PMDL_T'")
    List<Map<String, Object>> diagIndexTablespaces();

    /**
     * 诊断：已收货数量(pmdo015, 按 项序seq1) 与 收货明细汇总(pmdt020, 按 序号/项序两种口径) 对比。
     * 用于验证「收货数量≈2倍已收货」是否因 pmdt 漏加 pmdt003(采购项序) 过滤导致重复汇总。
     */
    @Select("SELECT * FROM ("
            + "SELECT o.pmdodocno AS po, o.pmdoseq AS seq, o.pmdoseq1 AS seq1, o.pmdo015, "
            + "NVL(SUM(t.pmdt020), 0) AS sum_all, "
            + "NVL(SUM(CASE WHEN t.pmdt003 = o.pmdoseq1 THEN t.pmdt020 END), 0) AS sum_seq1 "
            + "FROM pmdo_t o "
            + "JOIN pmdt_t t ON t.pmdtent = o.pmdoent AND t.pmdt001 = o.pmdodocno AND t.pmdt002 = o.pmdoseq "
            + "WHERE o.pmdoent = #{ent} AND o.pmdo015 > 0 "
            + "GROUP BY o.pmdodocno, o.pmdoseq, o.pmdoseq1, o.pmdo015 "
            + "ORDER BY o.pmdodocno, o.pmdoseq) "
            + "WHERE sum_all != sum_seq1 AND ROWNUM <= 10")
    List<Map<String, Object>> diagReceiveCompare(@Param("ent") String ent);

    /** 诊断：列出一张采购单某个序号下的全部收货明细（含项序与收货单状态），核对 pmdt003 语义 */
    @Select("SELECT t.pmdtdocno AS recv_no, t.pmdtseq AS recv_seq, t.pmdt001 AS po, t.pmdt002 AS po_seq, "
            + "t.pmdt003 AS po_seq1, t.pmdt020 AS qty, s.pmds000 AS recv_status, "
            + "TO_CHAR(s.pmdsdocdt, 'YYYY-MM-DD') AS recv_date "
            + "FROM pmdt_t t LEFT JOIN pmds_t s ON s.pmdsent = t.pmdtent AND s.pmdsdocno = t.pmdtdocno "
            + "WHERE t.pmdtent = #{ent} AND t.pmdt001 = #{poNo} AND t.pmdt002 = #{poSeq} "
            + "ORDER BY t.pmdtdocno, t.pmdtseq")
    List<Map<String, Object>> diagReceiveDetail(@Param("ent") String ent, @Param("poNo") String poNo, @Param("poSeq") String poSeq);

    /** 诊断：采购单的 pmdp(请购来源关联) 原始行 */
    @Select("SELECT pmdpdocno AS po, pmdpseq AS po_seq, pmdpseq1 AS po_seq1, pmdp003 AS req_no, pmdp004 AS req_seq "
            + "FROM pmdp_t WHERE pmdpent = #{ent} AND pmdpdocno = #{poNo} ORDER BY pmdpseq, pmdpseq1")
    List<Map<String, Object>> diagPmdpRows(@Param("ent") String ent, @Param("poNo") String poNo);

    /** 诊断：采购单的 pmdo(单身数量) 原始行 */
    @Select("SELECT pmdodocno AS po, pmdoseq AS po_seq, pmdoseq1 AS po_seq1, "
            + "pmdo005 AS qty_po, pmdo006 AS qty_batch, pmdo015 AS qty_recv, pmdo016 AS qty_ret "
            + "FROM pmdo_t WHERE pmdoent = #{ent} AND pmdodocno = #{poNo} ORDER BY pmdoseq, pmdoseq1")
    List<Map<String, Object>> diagPmdoRows(@Param("ent") String ent, @Param("poNo") String poNo);

    /** 诊断：请购单 pmdb 单身原始行（据点/结案码/请转数量），排查追踪页过滤原因 */
    @Select("SELECT pmdbent AS ent, pmdbdocno AS req_no, pmdbseq AS req_seq, pmdbsite AS site, pmdb004 AS item_no, "
            + "pmdb006 AS req_qty, pmdb049 AS transferred, pmdb032 AS close_code "
            + "FROM pmdb_t WHERE TO_CHAR(pmdbent) = #{ent} AND pmdbdocno = #{reqNo} ORDER BY pmdbseq")
    List<Map<String, Object>> diagPmdbRows(@Param("ent") String ent, @Param("reqNo") String reqNo);

    /** 诊断：采购单头 pmdl 原始行（单据性质/审核状态/据点/采购员） */
    @Select("SELECT pmdldocno AS po, pmdl005 AS doc_type, pmdlstus AS status, pmdlsite AS site, "
            + "pmdl002 AS buyer_id, TO_CHAR(pmdldocdt, 'YYYY-MM-DD') AS po_date "
            + "FROM pmdl_t WHERE pmdlent = #{ent} AND pmdldocno = #{poNo}")
    List<Map<String, Object>> diagPmdlRows(@Param("ent") String ent, @Param("poNo") String poNo);

    /** 诊断：按尾部编号模糊找请购单头/单身（排查编号形式差异） */
    @Select("SELECT 'pmdb' AS src, pmdbent AS ent, pmdbdocno AS docno, pmdbsite AS site FROM pmdb_t WHERE pmdbdocno LIKE '%210800002'"
            + " UNION ALL "
            + "SELECT 'pmda' AS src, pmdaent AS ent, pmdadocno AS docno, NULL AS site FROM pmda_t WHERE pmdadocno LIKE '%210800002'")
    List<Map<String, Object>> diagReqFuzzy();

    /** 诊断：pmdb 单号前缀分布（判断哪类请购单在表里） */
    @Select("SELECT SUBSTR(pmdbdocno, 1, 6) AS prefix, TO_CHAR(COUNT(*)) AS cnt "
            + "FROM pmdb_t GROUP BY SUBSTR(pmdbdocno, 1, 6) ORDER BY cnt DESC")
    List<Map<String, Object>> diagPmdbPrefix();

    /** 诊断：sfaa_t 工单头全部 DATE 栏位及中文注释，用于确认「需求日期」对应列 */
    @Select("SELECT t.owner, t.column_name, c.comments FROM all_tab_columns t " +
            "LEFT JOIN all_col_comments c ON c.owner = t.owner AND c.table_name = t.table_name AND c.column_name = t.column_name " +
            "WHERE t.table_name = 'SFAA_T' AND t.data_type LIKE '%DATE%' ORDER BY t.owner, t.column_id")
    List<Map<String, Object>> diagSfaaDateComments();

    /** 诊断：未转采购(pmdb049<=0)的请购单样本，用于验证「不看未转采购」勾选项 */
    @Select("SELECT pmdbdocno AS req_no, pmdbseq AS req_seq, pmdb006 AS req_qty, NVL(pmdb049, 0) AS transferred "
            + "FROM pmdb_t WHERE pmdbent = #{ent} AND pmdbsite = #{site} AND NVL(pmdb049, 0) = 0 AND ROWNUM <= 5")
    List<Map<String, Object>> diagNotTransferredReqs(@Param("ent") String ent, @Param("site") String site);

    /** 诊断：委外工单开单日期(sfaadocdt) 与 采购单日期(pmdldocdt) 不同的样本，用于验证请购日期口径 */
    @Select("SELECT * FROM ("
            + "SELECT a.sfaadocno AS wo_no, TO_CHAR(a.sfaadocdt, 'YYYY-MM-DD') AS wo_date, "
            + "p.pmdpdocno AS po_no, TO_CHAR(l.pmdldocdt, 'YYYY-MM-DD') AS po_date "
            + "FROM sfaa_t a "
            + "JOIN pmdp_t p ON p.pmdpent = a.sfaaent AND p.pmdp003 = a.sfaadocno "
            + "JOIN pmdl_t l ON l.pmdlent = a.sfaaent AND l.pmdldocno = p.pmdpdocno AND l.pmdlstus = 'Y' AND l.pmdl005 IN ('2', '5') "
            + "WHERE a.sfaaent = #{ent} AND a.sfaasite = #{site} AND a.sfaa057 = '2' "
            + "  AND a.sfaadocdt IS NOT NULL AND l.pmdldocdt IS NOT NULL "
            + "  AND TRUNC(a.sfaadocdt) != TRUNC(l.pmdldocdt) "
            + "ORDER BY a.sfaadocdt DESC) WHERE ROWNUM <= 3")
    List<Map<String, Object>> diagOutsourceDates(@Param("ent") String ent, @Param("site") String site);

    /** 诊断：主查询 join 链逐级计数，定位行在哪一环丢失 */
    @Select("SELECT "
            + "(SELECT COUNT(*) FROM pmdb_t WHERE pmdbent = #{ent} AND pmdbsite = #{site} AND pmdbdocno = #{reqNo}) AS c_pmdb, "
            + "(SELECT COUNT(*) FROM pmdb_t b JOIN pmdp_t p ON p.pmdpent = b.pmdbent AND p.pmdp003 = b.pmdbdocno AND p.pmdp004 = b.pmdbseq "
            + "  WHERE b.pmdbent = #{ent} AND b.pmdbsite = #{site} AND b.pmdbdocno = #{reqNo}) AS c_pmdp, "
            + "(SELECT COUNT(*) FROM pmdb_t b JOIN pmdp_t p ON p.pmdpent = b.pmdbent AND p.pmdp003 = b.pmdbdocno AND p.pmdp004 = b.pmdbseq "
            + "  JOIN pmdl_t l ON l.pmdlent = b.pmdbent AND l.pmdldocno = p.pmdpdocno AND l.pmdlstus = 'Y' "
            + "  WHERE b.pmdbent = #{ent} AND b.pmdbsite = #{site} AND b.pmdbdocno = #{reqNo}) AS c_pmdl, "
            + "(SELECT COUNT(*) FROM pmdb_t b JOIN pmdp_t p ON p.pmdpent = b.pmdbent AND p.pmdp003 = b.pmdbdocno AND p.pmdp004 = b.pmdbseq "
            + "  JOIN pmda_t a ON a.pmdaent = b.pmdbent AND a.pmdadocno = b.pmdbdocno "
            + "  WHERE b.pmdbent = #{ent} AND b.pmdbsite = #{site} AND b.pmdbdocno = #{reqNo}) AS c_pmda, "
            + "(SELECT COUNT(*) FROM pmdb_t b JOIN pmdp_t p ON p.pmdpent = b.pmdbent AND p.pmdp003 = b.pmdbdocno AND p.pmdp004 = b.pmdbseq "
            + "  JOIN pmdn_t n ON n.pmdnent = b.pmdbent AND n.pmdndocno = p.pmdpdocno AND n.pmdnseq = p.pmdpseq "
            + "  WHERE b.pmdbent = #{ent} AND b.pmdbsite = #{site} AND b.pmdbdocno = #{reqNo}) AS c_pmdn, "
            + "(SELECT COUNT(*) FROM pmdb_t b JOIN pmdp_t p ON p.pmdpent = b.pmdbent AND p.pmdp003 = b.pmdbdocno AND p.pmdp004 = b.pmdbseq "
            + "  JOIN pmdo_t o ON o.pmdoent = b.pmdbent AND o.pmdodocno = p.pmdpdocno AND o.pmdoseq = p.pmdpseq AND o.pmdoseq1 = p.pmdpseq1 "
            + "  WHERE b.pmdbent = #{ent} AND b.pmdbsite = #{site} AND b.pmdbdocno = #{reqNo}) AS c_pmdo "
            + "FROM dual")
    Map<String, Object> diagJoinChain(@Param("ent") String ent, @Param("site") String site, @Param("reqNo") String reqNo);

    /** 诊断：复刻主查询（全 LEFT JOIN + 主查询 WHERE），直接返回行以对比 */
    @Select("SELECT b.pmdbdocno AS req_no, b.pmdbseq AS req_seq, b.pmdb004 AS item_no, b.pmdb032 AS close_code, "
            + "b.pmdb006 AS req_qty, b.pmdb049 AS transferred, "
            + "p.pmdpdocno AS po, p.pmdpseq AS po_seq, p.pmdpseq1 AS po_seq1, "
            + "l.pmdl005 AS doc_type, l.pmdlstus AS po_status, l.pmdl002 AS buyer_id, "
            + "i.imaal001 AS imaal_item, d.ooag001 AS ooag_d, "
            + "o.pmdo005 AS qty_po, o.pmdo006 AS qty_batch, o.pmdo015 AS qty_recv, "
            + "n.pmdn045 AS n045 "
            + "FROM pmdb_t b "
            + "LEFT JOIN pmdp_t p ON p.pmdpent = b.pmdbent AND p.pmdp003 = b.pmdbdocno AND p.pmdp004 = b.pmdbseq "
            + "LEFT JOIN pmdl_t l ON l.pmdlent = b.pmdbent AND l.pmdldocno = p.pmdpdocno AND l.pmdlstus = 'Y' "
            + "LEFT JOIN imaal_t i ON i.imaalent = b.pmdbent AND i.imaal002 = #{lang} AND i.imaal001 = b.pmdb004 "
            + "LEFT JOIN pmda_t a ON a.pmdaent = b.pmdbent AND a.pmdadocno = b.pmdbdocno "
            + "LEFT JOIN ooag_t c ON c.ooagent = b.pmdbent AND c.ooag001 = a.pmda002 "
            + "LEFT JOIN pmaal_t m ON m.pmaalent = l.pmdlent AND m.pmaal002 = 'zh_CN' AND m.pmaal001 = l.pmdl004 "
            + "LEFT JOIN ooag_t d ON d.ooagent = b.pmdbent AND d.ooag001 = l.pmdl002 "
            + "LEFT JOIN pmdo_t o ON o.pmdoent = b.pmdbent AND o.pmdodocno = p.pmdpdocno AND o.pmdoseq = p.pmdpseq AND o.pmdoseq1 = p.pmdpseq1 "
            + "LEFT JOIN pmdn_t n ON n.pmdnent = b.pmdbent AND n.pmdndocno = p.pmdpdocno AND n.pmdnseq = p.pmdpseq "
            + "WHERE b.pmdbent = #{ent} AND b.pmdbsite = #{site} AND b.pmdbdocno = #{reqNo}")
    List<Map<String, Object>> diagMainReplica(@Param("ent") String ent, @Param("site") String site,
                                               @Param("reqNo") String reqNo, @Param("lang") String lang);

    // ========== 2026-12-01 诊断：Oracle 版本 & 行比较语法兼容性 ==========

    /** 查 Oracle 版本 banner */
    @Select("SELECT banner FROM v$version WHERE ROWNUM = 1")
    Map<String, Object> diagOracleVersion();

    /** 查版本号数值 */
    @Select("SELECT version FROM v$instance")
    Map<String, Object> diagOracleInstanceVersion();

    /** 2026-12-01 行比较语法探测：(col1, col2) IN ((v1,v2), ...) 能不能执行 */
    @Select("SELECT CASE WHEN EXISTS (SELECT 1 FROM dual WHERE ('A','1') IN (('A','1'),('B','2'))) THEN 'OK' ELSE 'FAIL' END AS row_cmp_support FROM dual")
    Map<String, Object> diagRowCompareSyntax();

}
