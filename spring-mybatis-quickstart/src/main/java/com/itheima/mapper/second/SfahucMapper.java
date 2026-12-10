package com.itheima.mapper.second;

import com.itheima.pojo.sfahuc;
import org.apache.ibatis.annotations.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Mapper
public interface SfahucMapper {

    /**
     * 按可选条件查询 sfahuc_t 明细
     * 参数统一用 Map 传入（与 SfaaMapper 既有 Provider 模式一致）：
     *   sfahucdocno  单号，可选
     *   sfahuc008    可选
     *   sfahuc004    订单号，可选
     *   sfahuc005    订单序号，可选
     *   sfahuc001    工单号，可选
     * null / 空串 / 纯空白 均视为条件未设置
     */
    @SelectProvider(type = SfahucSqlProvider.class, method = "listByDocno")
    List<sfahuc> listByDocno(Map<String, Object> params);

    /**
     * 查询 sfajuc_t 按 工单号+产线+日期 汇总的排产数量（排产子表数据）
     * 返回 List<Map>，列含 sfajuc001 / sfajuc004 / PAICHANDATE / PAICHANQTY
     * 由 Controller 按 (sfajuc001 + 产线) 分组挂到对应 sfahuc 主表记录下
     */
    @SelectProvider(type = SfahucSqlProvider.class, method = "listSfajucPlan")
    List<Map<String, Object>> listSfajucPlan(Map<String, Object> params);

    /**
     * 批量 BOM 展开用：按多个订单号一次查 sfahuc_t 排程明细（listByDocno 的 IN 版本）。
     * JOIN 完全一致，只是 sfahuc004/sfahuc005 换成 IN 子句。
     */
    @SelectProvider(type = SfahucSqlProvider.class, method = "listByDocnoBatch")
    List<sfahuc> listByDocnoBatch(Map<String, Object> params);

    /**
     * 批量版排产子表查询：与 listByDocnoBatch 共用同一 IN 订单号集合。
     */
    @SelectProvider(type = SfahucSqlProvider.class, method = "listSfajucPlanBatch")
    List<Map<String, Object>> listSfajucPlanBatch(Map<String, Object> params);

    @Select("select * from sfahuc_t " +
            "where sfahucent=TO_NUMBER(#{sfahucent}) and sfahucsite=#{sfahucsite} " +

            "and sfahucdocno=#{sfahucdocno} and sfahucseq=TO_NUMBER(#{sfahucseq})")
    sfahuc findByKey(@Param("sfahucent") String sfahucent,
                     @Param("sfahucsite") String sfahucsite,
                     @Param("sfahucdocno") String sfahucdocno,
                     @Param("sfahucseq") String sfahucseq);
    @Select("select * from sfahuc_t where sfahucdocno=#{sfahucdocno} and sfahucseq=TO_NUMBER(#{sfahucseq})")
    List<sfahuc> findByDocnoAndSeq(@Param("sfahucdocno") String sfahucdocno,
                                    @Param("sfahucseq") String sfahucseq);

    /**
     * 按判重四字段查询：账套 + 据点 + 工单号(sfahuc001) + 品号(sfahuc002)
     * 一个工单号通常对应多个品号，故返回 List
     * 与 /saveSfahuc 的保存逻辑配套
     */
    @Select("select * from sfahuc_t " +
            "where sfahucent=TO_NUMBER(#{sfahucent}) and sfahucsite=#{sfahucsite} " +
            "and sfahuc001=#{sfahuc001} and sfahuc002=#{sfahuc002}")
    List<sfahuc> findByEntSiteDocno(@Param("sfahucent") String sfahucent,
                                    @Param("sfahucsite") String sfahucsite,
                                    @Param("sfahuc001") String sfahuc001,
                                    @Param("sfahuc002") String sfahuc002);

    /**
     * 批量版 findByEntSiteDocno：按 (工单号, 品号) 组合 OR 一次查出多行。
     * 用于 /saveSfahuc 批量预取旧值/判重/落库自校验，把原来的每行 3 次单查（3N 次）压到 1~2 次。
     * keys 元素：Map{a=工单号, b=品号}
     */
    @Select({"<script>",
             "select * from sfahuc_t ",
             "where sfahucent=TO_NUMBER(#{sfahucent}) and sfahucsite=#{sfahucsite} and (",
             "<foreach collection='keys' item='k' separator=' OR '>",
             "(sfahuc001=#{k.a} and sfahuc002=#{k.b})",
             "</foreach>",
             ")",
             "</script>"})
    List<sfahuc> findByEntSiteDocnoBatch(@Param("sfahucent") String sfahucent,
                                         @Param("sfahucsite") String sfahucsite,
                                         @Param("keys") List<Map<String, String>> keys);

    /**
     * 按 订单号+订单序号 汇总该订单在 sfahuc_t 的排程数量合计 SUM(sfahuc016)（供给总数）
     * 条件：sfahucent=账套 and sfahucsite=据点 and sfahuc004=订单号 and sfahuc005=订单序号
     * 用于 saveSfahuc 保存后回写 sfaguc_t.sfaguc004
     */
    @Select("select NVL(SUM(sfahuc016),0) from sfahuc_t " +
            "where sfahucent=TO_NUMBER(#{sfahucent}) and sfahucsite=#{sfahucsite} " +
            "and sfahuc004=#{sfahuc004} " +
            // 序号为空时按 IS NULL 匹配，避免 TO_NUMBER(NULL) 使条件恒不成立导致查不到/插不进
            "and ((NULLIF(#{sfahuc005},'') IS NULL and sfahuc005 IS NULL) " +
            "     or sfahuc005=TO_NUMBER(NULLIF(#{sfahuc005},'')))")
    BigDecimal sumScheduleQtyByOrderSeq(@Param("sfahucent") String sfahucent,
                                        @Param("sfahucsite") String sfahucsite,
                                        @Param("sfahuc004") String sfahuc004,
                                        @Param("sfahuc005") String sfahuc005);

    /**
     * 按 账套+据点+订单号(sfahuc004)+订单序号(sfahuc005)+品号(sfahuc002) 五字段
     * 汇总 sfahuc_t 的排程数量合计 SUM(sfahuc016)
     * 用于 saveSfahuc 保存前校验「排程数量是否超出订单需求数量」
     */
    @Select("select NVL(SUM(sfahuc016),0) from sfahuc_t " +
            "where sfahucent=TO_NUMBER(#{sfahucent}) and sfahucsite=#{sfahucsite} " +
            "and sfahuc004=#{sfahuc004} " +
            // 序号为空时按 IS NULL 匹配，避免 TO_NUMBER(NULL) 使条件恒不成立导致查不到/插不进
            "and ((NULLIF(#{sfahuc005},'') IS NULL and sfahuc005 IS NULL) " +
            "     or sfahuc005=TO_NUMBER(NULLIF(#{sfahuc005},''))) " +
            "and sfahuc002=#{sfahuc002}")
    BigDecimal sumScheduleQtyByOrderItem(@Param("sfahucent") String sfahucent,
                                         @Param("sfahucsite") String sfahucsite,
                                         @Param("sfahuc004") String sfahuc004,
                                         @Param("sfahuc005") String sfahuc005,
                                         @Param("sfahuc002") String sfahuc002);

    /**
     * 批量版 sumScheduleQtyByOrderItem：按 (订单号, 订单序号, 品号) 组合一次分组汇总多个分组。
     * 用于 /saveSfahuc 超量扣减、保存后回写 sfaguc_t（把原来的每组一次查询 G 次压到 1~2 次）。
     * keys 元素：Map{d=订单号, sq=订单序号, b=品号}
     * 返回列：SFAHUC004 / SFAHUC005 / SFAHUC002 / QTY
     */
    @Select({"<script>",
             "select sfahuc004, sfahuc005, sfahuc002, NVL(SUM(sfahuc016),0) as QTY from sfahuc_t ",
             "where sfahucent=TO_NUMBER(#{sfahucent}) and sfahucsite=#{sfahucsite} and (",
             "<foreach collection='keys' item='k' separator=' OR '>",
             "(sfahuc004=#{k.d} and ((NULLIF(#{k.sq},'') IS NULL and sfahuc005 IS NULL) ",
             "or sfahuc005=TO_NUMBER(NULLIF(#{k.sq},''))) and sfahuc002=#{k.b})",
             "</foreach>",
             ") ",
             "group by sfahuc004, sfahuc005, sfahuc002",
             "</script>"})
    List<Map<String, Object>> sumScheduleQtyByOrderItemBatch(@Param("sfahucent") String sfahucent,
                                                             @Param("sfahucsite") String sfahucsite,
                                                             @Param("keys") List<Map<String, String>> keys);

    @Insert("insert into sfahuc_t " +
            "(sfahucent,sfahucsite,sfahucdocno,sfahucseq,sfahuc001,sfahuc002,sfahuc003,sfahuc004,sfahuc005,sfahuc006,sfahuc007,sfahuc008,sfahuc009,sfahuc010,sfahuc011,sfahuc012,sfahuc013,sfahuc014,sfahuc015,sfahuc016,sfahuc022,sfahuc023,sfahuc025,sfahuc026,sfahuc027,sfahuc028,sfahuc029,sfahucstus,sfahuccrtdt,sfahuccrtid) " +
            "values (" +
            "TO_NUMBER(#{sfahucent}),#{sfahucsite},#{sfahucdocno},TO_NUMBER(NULLIF(#{sfahucseq},''))," +
            "#{sfahuc001},#{sfahuc002},TO_NUMBER(NULLIF(#{sfahuc003},'')),#{sfahuc004},TO_NUMBER(NULLIF(#{sfahuc005},''))," +
            "TO_DATE(SUBSTR(NULLIF(#{sfahuc006},''),1,10),'YYYY-MM-DD'),TO_DATE(SUBSTR(NULLIF(#{sfahuc007},''),1,10),'YYYY-MM-DD'),#{sfahuc008},TO_NUMBER(NULLIF(#{sfahuc009},''))," +
            "#{sfahuc010,jdbcType=VARCHAR},TO_NUMBER(NULLIF(#{sfahuc011,jdbcType=VARCHAR},''))," +
            "TO_NUMBER(NULLIF(#{sfahuc012},'')),TO_NUMBER(NULLIF(#{sfahuc013},'')),TO_NUMBER(NULLIF(#{sfahuc014},'')),TO_NUMBER(NULLIF(#{sfahuc015},'')),TO_NUMBER(NULLIF(#{sfahuc016,jdbcType=VARCHAR},''))," +
            "TO_DATE(SUBSTR(NULLIF(#{sfahuc022},''),1,10),'YYYY-MM-DD')," +
            "#{sfahuc023,jdbcType=VARCHAR},#{sfahuc025,jdbcType=VARCHAR}," +
            "TO_NUMBER(NULLIF(#{sfahuc026},''))," +
            "TO_DATE(SUBSTR(NULLIF(#{sfahuc027},''),1,10),'YYYY-MM-DD')," +
            "TO_NUMBER(NULLIF(#{sfahuc028},'')),#{sfahuc029,jdbcType=VARCHAR}," +
            "NVL(#{sfahucstus},'N'),sysdate,#{sfahuccrtid})")
    int insert(sfahuc record);

    @Update("update sfahuc_t set " +
            "sfahucent=TO_NUMBER(#{sfahucent}),sfahucsite=#{sfahucsite}," +
            "sfahuc001=#{sfahuc001},sfahuc002=#{sfahuc002}," +
            "sfahuc003=TO_NUMBER(NULLIF(#{sfahuc003},''))," +
            "sfahuc004=#{sfahuc004},sfahuc005=TO_NUMBER(NULLIF(#{sfahuc005},''))," +
            "sfahuc006=TO_DATE(SUBSTR(NULLIF(#{sfahuc006},''),1,10),'YYYY-MM-DD'),sfahuc007=TO_DATE(SUBSTR(NULLIF(#{sfahuc007},''),1,10),'YYYY-MM-DD')," +
            "sfahuc008=#{sfahuc008,jdbcType=VARCHAR},sfahuc009=TO_NUMBER(NULLIF(#{sfahuc009,jdbcType=VARCHAR},'')),sfahuc010=#{sfahuc010,jdbcType=VARCHAR},sfahuc011=TO_NUMBER(NULLIF(#{sfahuc011,jdbcType=VARCHAR},''))," +
            "sfahuc012=TO_NUMBER(NULLIF(#{sfahuc012},'')),sfahuc013=TO_NUMBER(NULLIF(#{sfahuc013},'')),sfahuc014=TO_NUMBER(NULLIF(#{sfahuc014},'')),sfahuc015=TO_NUMBER(NULLIF(#{sfahuc015},'')),sfahuc016=TO_NUMBER(NULLIF(#{sfahuc016,jdbcType=VARCHAR},''))," +
            "sfahuc022=TO_DATE(SUBSTR(NULLIF(#{sfahuc022},''),1,10),'YYYY-MM-DD')," +
            "sfahuc025=#{sfahuc025,jdbcType=VARCHAR}," +
            "sfahuc026=TO_NUMBER(NULLIF(#{sfahuc026},''))," +
            "sfahuc029=#{sfahuc029,jdbcType=VARCHAR} " +
            "where sfahucdocno=#{sfahucdocno} and sfahucseq=TO_NUMBER(#{sfahucseq})")
    int update(sfahuc record);

    /**
     * 自动计算齐套性：按 账套+据点+工单号 回写该工单的齐套数(sfahuc017 = 该工单所有物料的最小成套数)。
     */
    @Update("UPDATE sfahuc_t SET sfahuc017 = TO_NUMBER(NULLIF(#{kits},'')) " +
            "WHERE sfahucent = TO_NUMBER(#{ent}) AND TRIM(sfahucsite) = TRIM(#{site}) " +
            "AND TRIM(sfahuc001) = TRIM(#{workOrderNo})")
    int updateSfahucKits(@Param("ent") String ent,
                         @Param("site") String site,
                         @Param("workOrderNo") String workOrderNo,
                         @Param("kits") String kits);

    /**
     * 批量版 updateSfahucKits：一次 UPDATE 回写一批工单的齐套数 sfahuc017。
     * 原逐工单调用时，每条 UPDATE 的 WHERE 用 TRIM(sfahuc001) 只能全表扫，几十~几百张工单会放大成大量全表扫描；
     * 这里合并成一条 CASE，全表只扫一次，结果与逐条更新完全一致（同一工单号以最后一条为准由调用方去重）。
     * 参数 list 元素：workOrderNo / kits。
     */
    @Update({"<script>",
            "UPDATE sfahuc_t SET sfahuc017 = CASE TRIM(sfahuc001) ",
            "<foreach collection='list' item='it'>",
            " WHEN TRIM(#{it.workOrderNo}) THEN TO_NUMBER(NULLIF(#{it.kits},'')) ",
            "</foreach>",
            " ELSE sfahuc017 END ",
            "WHERE sfahucent = TO_NUMBER(#{ent}) AND TRIM(sfahucsite) = TRIM(#{site}) ",
            " AND TRIM(sfahuc001) IN ",
            "<foreach collection='list' item='it' open='(' separator=',' close=')'>TRIM(#{it.workOrderNo})</foreach>",
            "</script>"})
    int updateSfahucKitsBatch(@Param("ent") String ent, @Param("site") String site,
                              @Param("list") List<Map<String, Object>> list);

    /**
     * 自动计算齐套性：按「已发料套数(sfaa049) + 齐套数(sfahuc017) >= 生产数量(sfaa012)」回写是否齐套(sfahuc019)。
     * sfaa049 / sfaa012 取自工单主表 sfaa_t（按 账套+据点+工单号 关联）。
     * 优化：两列合并为一次 sfaa_t 查找（原写法每行查两次）；查不到时退化为 0+齐套数>=0，与原口径一致。
     * workOrders 非空时只回写本次计算涉及的工单。
     * 关联去掉 TRIM：直接命中现有主键 SFAA_PK(SFAAENT, SFAADOCNO)。
     * 前提：SFAA_T.SFAADOCNO / SFAASITE 与 SFAHUC_T.SFAHUC001 / SFAHUCSITE 同为 CHAR
     *      （CHAR 到 CHAR 为空白填充比较，长度不同也相等；若混入 VARCHAR2 会因尾随空格不相等，需回退加 TRIM）。
     */
    @Update({"<script>",
            "UPDATE sfahuc_t h SET sfahuc019 = NVL((",
            "  SELECT CASE WHEN NVL(a.sfaa049, 0) + NVL(h.sfahuc017, 0) >= NVL(a.sfaa012, 0) ",
            "              THEN 'Y' ELSE 'N' END ",
            "  FROM sfaa_t a WHERE a.sfaaent = h.sfahucent AND a.sfaasite = h.sfahucsite ",
            "   AND a.sfaadocno = h.sfahuc001 AND ROWNUM = 1), ",
            "  CASE WHEN NVL(h.sfahuc017, 0) >= 0 THEN 'Y' ELSE 'N' END) ",
            "WHERE h.sfahucent = TO_NUMBER(#{ent}) AND h.sfahucsite = #{site}",
            "<if test='workOrders != null and workOrders.size() > 0'>",
            " AND TRIM(h.sfahuc001) IN ",
            "<foreach collection='workOrders' item='wo' open='(' separator=',' close=')'>#{wo}</foreach>",
            "</if>",
            "</script>"})
    int updateSfahucKitFlag(@Param("ent") String ent, @Param("site") String site,
                            @Param("workOrders") List<String> workOrders);

    /**
     * 自动计算齐套性：回写「采购件齐套数 sfahuc020」与「采购件是否齐套 sfahuc021」。
     *   sfahuc020 = 该工单展开后所有采购件(imaf013='1')里最小的成套数 sfakuc018
     *   sfahuc021 = 整单已齐套(sfahuc019='Y')直接判 'Y'（整单齐套则采购件必然齐套）；
     *               否则该工单所有采购件的 sfakuc019 均为 'Y' 则 'Y'，否则 'N'（无采购件也算 N）
     * 采购件判定：sfakuc_t 不存补货策略，按 账套+据点+品号 关联 imaf_t 取 imaf013。
     * 工单关联：sfakuc010(工单号) = sfahuc001；账套/据点同时对齐（ERP 表默认无 schema 前缀）。
     * 据点列不加 TRIM（走索引）；工单号列到列比较保留 TRIM 以兼容 CHAR/VARCHAR2 混用。
     * workOrders 非空时只回写本次计算涉及的工单，避免整据点全表更新与长时间行锁。
     * 必须在 updateSfakucKitFlag 之后调用（sfakuc019 刚落库）。
     */
    @Update({"<script>",
            "UPDATE sfahuc_t h SET (sfahuc020, sfahuc021) = (",
            "  SELECT MIN(CASE WHEN TRIM(s.sfakuc018) IS NOT NULL ",
            "                  THEN TO_NUMBER(TRIM(s.sfakuc018)) END), ",
            "         CASE WHEN NVL(TRIM(h.sfahuc019), 'N') = 'Y' THEN 'Y' ",
            "              WHEN COUNT(*) > 0 AND ",
            "                   SUM(CASE WHEN NVL(TRIM(s.sfakuc019), 'N') != 'Y' THEN 1 ELSE 0 END) = 0 ",
            "              THEN 'Y' ELSE 'N' END ",
            "  FROM sfakuc_t s ",
            "  WHERE s.sfakucent = TO_NUMBER(#{ent}) ",
            "    AND s.sfakucsite = #{site} ",
            "    AND TRIM(s.sfakuc010) = TRIM(h.sfahuc001) ",
            "    AND EXISTS (SELECT 1 FROM imaf_t f ",
            "                WHERE f.imafent = s.sfakucent ",
            "                  AND f.imafsite = s.sfakucsite ",
            "                  AND f.imaf001 = s.sfakuc002 ",
            "                  AND f.imaf013 = '1')) ",
            "WHERE h.sfahucent = TO_NUMBER(#{ent}) AND h.sfahucsite = #{site}",
            "<if test='workOrders != null and workOrders.size() > 0'>",
            " AND TRIM(h.sfahuc001) IN ",
            "<foreach collection='workOrders' item='wo' open='(' separator=',' close=')'>#{wo}</foreach>",
            "</if>",
            "</script>"})
    int updateSfahucPurchaseKits(@Param("ent") String ent, @Param("site") String site,
                                 @Param("workOrders") List<String> workOrders);

    /**
     * 工单已入库完成（余量=0）时不再计算物料，直接把齐套标志 sfahuc019 与采购件齐套标志 sfahuc020 置 'Y'。
     * 供左表「>」展开工单前调用；按 账套+据点+工单号 批量更新。
     */
    @Update({"<script>",
            "UPDATE sfahuc_t SET sfahuc019 = 'Y', sfahuc020 = 'Y' ",
            "WHERE sfahucent = TO_NUMBER(#{ent}) AND sfahucsite = #{site} ",
            " AND TRIM(sfahuc001) IN ",
            "<foreach collection='workOrders' item='wo' open='(' separator=',' close=')'>#{wo}</foreach>",
            "</script>"})
    int markKitFlagsY(@Param("ent") String ent, @Param("site") String site,
                      @Param("workOrders") List<String> workOrders);

    /**
     * 同一工单在 sfahuc_t 被排多次时，取最早开工/最晚完工，用于回写 sfaa_t.sfaa019/020。
     * 返回列：wo / minStart / maxEnd（均 TO_CHAR 成 YYYY-MM-DD）。
     */
    @Select({"<script>",
            "SELECT TRIM(sfahuc001) AS wo, ",
            " TO_CHAR(MIN(sfahuc006), 'YYYY-MM-DD') AS minStart, ",
            " TO_CHAR(MAX(sfahuc007), 'YYYY-MM-DD') AS maxEnd ",
            "FROM sfahuc_t ",
            "WHERE sfahucent = TO_NUMBER(#{ent}) AND sfahucsite = #{site} ",
            " AND TRIM(sfahuc001) IN ",
            "<foreach collection='workOrders' item='wo' open='(' separator=',' close=')'>TRIM(#{wo})</foreach>",
            "GROUP BY TRIM(sfahuc001)",
            "</script>"})
    List<Map<String, Object>> minMaxDatesByWorkOrders(@Param("ent") String ent,
                                                      @Param("site") String site,
                                                      @Param("workOrders") List<String> workOrders);

    /**
     * 按表主键更新：账套 + 据点 + 工单号 + 品号
     * 主键四列（sfahucent + sfahucsite + sfahuc001 + sfahuc002），用于精确定位到单行
     * 注意：set 中【不包含】主键字段，避免把多行改成相同主键导致 ORA-00001
     */
    @UpdateProvider(type = SfahucSqlProvider.class, method = "updateByPk")
    int updateByPk(sfahuc record);

    /**
     * 删除 sfahuc_t 记录
     * 固定条件：sfahucent(账套)、sfahucsite(营运据点)、sfahuc001、sfahuc002
     * 可选条件：sfahuc008(成本中心)，空值不拼接
     * 已去掉 sfahucdocno、sfahucseq
     */
    @DeleteProvider(type = SfahucDeleteSqlProvider.class, method = "deleteByKey")
    int deleteByKey(Map<String, Object> params);

    /**
     * 2026-12-03 重排前清理：查同一订单号+序号+品号下自动匹配(sfahuc023='Y')或占位行，
     * 结果直接作为 /batchDeleteSfahuc 的入参复用既有删除逻辑（已审核拦截、sfajuc 同步、供给回写）。
     * 参数：sfahucent / sfahucsite / orders:[{no,seq,item}]
     */
    @SelectProvider(type = SfahucSqlProvider.class, method = "listAutoScheduleRowsByOrders")
    List<Map<String, Object>> listAutoScheduleRowsByOrders(Map<String, Object> params);

    /**
     * 增量计算：查询各工单的计算状态与开工日期。
     * sfahuc024 为空 = 从未计算；sfahuc024 <= sfahucmoddt = 计算后被修改。
     * 返回列：wo / calcDate / modDate / workDate / orderNo / orderSeq
     */
    @Select("SELECT TRIM(h.sfahuc001) AS wo, h.sfahuc024 AS calcDate, h.sfahucmoddt AS modDate, " +
            "TO_CHAR(a.sfaa019, 'YYYY-MM-DD') AS workDate, " +
            "TRIM(h.sfahuc004) AS orderNo, h.sfahuc005 AS orderSeq " +
            "FROM sfahuc_t h LEFT JOIN sfaa_t a ON a.sfaaent = h.sfahucent " +
            "AND a.sfaasite = h.sfahucsite AND a.sfaadocno = h.sfahuc001 " +
            "WHERE h.sfahucent = TO_NUMBER(#{ent}) AND TRIM(h.sfahucsite) = TRIM(#{site}) " +
            // 2026-12-06：两类库存供应伪工单都不参与「按工单号」的增量范围/回写，
            // 它们的齐套结果由 updateStockRowKits 按订单号+序号+品号专项回写。
            "AND TRIM(h.sfahuc001) NOT IN ('库存', '可供应库存')")
    List<Map<String, Object>> queryCalcScope(@Param("ent") String ent, @Param("site") String site);

    /**
     * 增量计算：按「订单号+订单序号」整组删除 sfakuc_t 旧展开记录。
     * 按工单号删除会误伤同组共享行（7 列主键不含工单号，sfakuc010 只存首行工单号），
     * 故按订单项次整组删除，由该组重算后的新行统一回填。
     */
    @Delete({"<script>",
            "DELETE FROM sfakuc_t WHERE sfakucent = TO_NUMBER(#{ent}) AND TRIM(sfakucsite) = TRIM(#{site}) AND (",
            "<foreach collection='groups' item='g' separator=' OR '>",
            "(TRIM(sfakuc004) = TRIM(#{g.orderNo}) AND sfakuc005 = TO_NUMBER(#{g.orderSeq}))",
            "</foreach>",
            ")</script>"})
    int deleteSfakucByOrderGroups(@Param("ent") String ent, @Param("site") String site,
                                  @Param("groups") List<Map<String, Object>> groups);

    /**
     * 库存行（工单号='库存' / '可供应库存'）齐套结果回写 sfahuc_t：
     *   2026-12-06 两类伪工单同口径：sfaa_t 无主档、无 BOM，都按库存行公式算，并同法回写。
     *   sfahuc018 = sfakuc018（成套数 = 计算后的库存可供应量）
     *   sfahuc019 = sfakuc019（是否齐套 = 可供应量是否等于未领量）
     *   sfahuc020 = sfakuc018（同成套数）、sfahuc021 = sfakuc019（同齐套标志）
     *   sfahuc024 = SYSTIMESTAMP（计算当时日期时间）
     * 定位键：账套+据点+订单号(sfahuc004)+订单序号(sfahuc005)+品号(sfahuc002)+工单号 IN 两类。
     * 坑点：sfahuc005 是 NUMBER，传字符串用 NULLIF+TO_NUMBER；工单号列 TRIM 兼容 CHAR 尾空格。
     *       必须是「单条 UPDATE」逐行调用：早先用 foreach 把多条 `UPDATE ...;` 拼成一条交给 JDBC，
     *       Oracle 报 ORA-00933（SQL command not properly ended）在第一个分号后的第二条 UPDATE 处。
     *       库存行数量很少（个位数到几十行），逐行往返开销可忽略。
     */
    @Update("UPDATE sfahuc_t SET sfahuc018 = TO_NUMBER(NULLIF(#{kitQty},'')), " +
            "sfahuc019 = NULLIF(#{kitFlag},''), " +
            "sfahuc020 = TO_NUMBER(NULLIF(#{kitQty},'')), " +
            "sfahuc021 = NULLIF(#{kitFlag},''), sfahuc024 = SYSTIMESTAMP " +
            "WHERE sfahucent = TO_NUMBER(#{ent}) AND TRIM(sfahucsite) = TRIM(#{site}) " +
            "AND TRIM(sfahuc001) IN ('库存', '可供应库存') " +
            "AND TRIM(sfahuc004) = TRIM(#{orderNo}) " +
            "AND sfahuc005 = TO_NUMBER(NULLIF(#{orderSeq},'')) " +
            "AND TRIM(sfahuc002) = TRIM(#{itemNo})")
    int updateStockRowKits(@Param("ent") String ent, @Param("site") String site,
                           @Param("orderNo") String orderNo, @Param("orderSeq") String orderSeq,
                           @Param("itemNo") String itemNo, @Param("kitQty") String kitQty,
                           @Param("kitFlag") String kitFlag);

    /**
     * 库存行齐套标志回写物料计划档 sfakuc_t.sfakuc019：
     * 库存行（'库存'/'可供应库存'）被排除在 calculateKitFlags（按工单号回写 sfakuc019）之外，
     * 且保存 sfakuc_t 时不写 sfakuc019，导致其 sfakuc019 一直是 NULL。
     * 这里按 订单号+序号+品号+工单号 IN 两类 定位补写。
     * 两类口径一致：可供应量(sfakuc017) == 未领量(sfakuc014) 为 Y，否则 N。
     */
    @Update("UPDATE sfakuc_t SET sfakuc019 = NULLIF(#{kitFlag},'') " +
            "WHERE sfakucent = TO_NUMBER(#{ent}) AND TRIM(sfakucsite) = TRIM(#{site}) " +
            "AND TRIM(sfakuc010) IN ('库存', '可供应库存') " +
            "AND TRIM(sfakuc004) = TRIM(#{orderNo}) " +
            "AND sfakuc005 = TO_NUMBER(NULLIF(#{orderSeq},'')) " +
            "AND TRIM(sfakuc002) = TRIM(#{itemNo})")
    int updateStockSfakucKitFlag(@Param("ent") String ent, @Param("site") String site,
                                 @Param("orderNo") String orderNo, @Param("orderSeq") String orderSeq,
                                 @Param("itemNo") String itemNo, @Param("kitFlag") String kitFlag);

    /**
     * 清理：按工单号(sfakuc010)精确删除物料计划档 sfakuc_t 行。
     * 与 deleteSfakucByOrderGroups 的区别：后者按订单项次整组删、会误删同组其他工单；
     * 本方法只删 sfakuc010 命中工单号的行，用于清理「已结案 / 已入完库(余量<=0)」工单。
     * 坑点：sfakuc010 是工单号列、不在主键内；若同一工单有多行会一并删除（预期行为）。
     */
    @Delete({"<script>",
            "DELETE FROM sfakuc_t WHERE sfakucent = TO_NUMBER(#{ent}) AND TRIM(sfakucsite) = TRIM(#{site}) AND (",
            "<foreach collection='workOrders' item='wo' separator=' OR '>",
            "TRIM(sfakuc010) = TRIM(#{wo})",
            "</foreach>",
            ")</script>"})
    int deleteSfakucByWorkOrders(@Param("ent") String ent, @Param("site") String site,
                                 @Param("workOrders") List<String> workOrders);

    /**
     * 增量计算：计算完成后回写本批工单的 sfahuc024（最后一次展开工单计算日期）。
     */
    @Update({"<script>",
            "UPDATE sfahuc_t SET sfahuc024 = SYSTIMESTAMP ",
            "WHERE sfahucent = TO_NUMBER(#{ent}) AND TRIM(sfahucsite) = TRIM(#{site}) ",
            "AND TRIM(sfahuc001) IN ",
            "<foreach collection='workOrders' item='wo' open='(' separator=',' close=')'>TRIM(#{wo})</foreach>",
            "</script>"})
    int updateSfahucCalcDate(@Param("ent") String ent, @Param("site") String site,
                             @Param("workOrders") List<String> workOrders);
}
