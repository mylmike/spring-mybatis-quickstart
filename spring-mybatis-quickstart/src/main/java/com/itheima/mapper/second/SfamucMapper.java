package com.itheima.mapper.second;

import com.itheima.pojo.sfamuc;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

/**
 * sfamuc_t 工单计划排程主档 Mapper（dsdata/second）。
 * 2026-11-25 主计划档明细表由 sfaguc_t 换表到 sfamuc_t，字段一一对应（sfaguc→sfamuc）。
 * 主键（只读实测，天然 5 列）：sfamucent + sfamucsite + sfamuc002(订单号) + sfamuc005(序号) + sfamuc006(品号)。
 * sfamuc006 NOT NULL，新增必须填品号。
 */
@Mapper
public interface SfamucMapper {

    /** 按 5 列主键查询单行；不存在返回 null */
    @Select("select * from sfamuc_t " +
            "where sfamucent=TO_NUMBER(#{sfamucent}) and sfamucsite=#{sfamucsite} " +
            "and sfamuc002=#{sfamuc002} " +
            "and sfamuc005=TO_NUMBER(NULLIF(#{sfamuc005},'')) " +
            "and sfamuc006=#{sfamuc006}")
    sfamuc findByKey(@Param("sfamucent") String sfamucent,
                     @Param("sfamucsite") String sfamucsite,
                     @Param("sfamuc002") String sfamuc002,
                     @Param("sfamuc005") String sfamuc005,
                     @Param("sfamuc006") String sfamuc006);

    /** 查询主计划档：账套+据点必填，订单号/序号/品号/工单号可选精确过滤 */
    @SelectProvider(type = SfamucSqlProvider.class, method = "queryMainList")
    List<sfamuc> queryMainList(@Param("sfamucent") String sfamucent,
                               @Param("sfamucsite") String sfamucsite,
                               @Param("docNo") String docNo,
                               @Param("docSeq") String docSeq,
                               @Param("itemNo") String itemNo,
                               @Param("workOrderNo") String workOrderNo);

    /**
     * 2026-11-27 主计划查询增强：Map 参数版，支持排程日期区间、成本中心、生产部门(含下级部门)。
     * 原 queryMainList 保留给其它调用方，避免改签名。
     */
    @SelectProvider(type = SfamucSqlProvider.class, method = "queryMainListByCond")
    List<sfamuc> queryMainListByCond(Map<String, Object> params);

    /** 新增一行（数量空值落 0；日期/工单号/pph 可空；品号 NOT NULL） */
    @Insert("insert into sfamuc_t " +
            "(sfamucent,sfamucsite,sfamucseq,sfamuc002,sfamuc003,sfamuc004,sfamuc005,sfamuc006,sfamuc007,sfamuc008,sfamuc009,sfamuc010,sfamuc011,sfamuc012,sfamuc013,sfamuc014,sfamuc015,sfamuc016,sfamuc017) " +
            "values (TO_NUMBER(#{sfamucent}),#{sfamucsite}," +
            "NVL(TO_NUMBER(NULLIF(#{sfamucseq},'')),0),#{sfamuc002}," +
            "NVL(TO_NUMBER(NULLIF(#{sfamuc003},'')),0),NVL(TO_NUMBER(NULLIF(#{sfamuc004},'')),0)," +
            "TO_NUMBER(NULLIF(#{sfamuc005},'')),#{sfamuc006}," +
            "TO_NUMBER(NULLIF(#{sfamuc007},'')),#{sfamuc008}," +
            "TO_DATE(NULLIF(#{sfamuc009},''),'YYYY-MM-DD')," +
            "TO_DATE(NULLIF(#{sfamuc010},''),'YYYY-MM-DD')," +
            "TO_DATE(NULLIF(#{sfamuc011},''),'YYYY-MM-DD')," +
            "#{sfamuc012},TO_DATE(NULLIF(#{sfamuc013},''),'YYYY-MM-DD')," +
            "NVL(TO_NUMBER(NULLIF(#{sfamuc014},'')),0),#{sfamuc015},#{sfamuc016}," +
            "NVL(TO_NUMBER(NULLIF(#{sfamuc017},'')),0))")
    int insertFull(sfamuc record);

    /** 按 5 列主键更新全字段 */
    @Update("update sfamuc_t set " +
            // 2026-11-27 新增序号列落库：seq 按数值处理，空值落 0（与 ERP seq 字段口径一致）
            "sfamucseq=NVL(TO_NUMBER(NULLIF(#{sfamucseq},'')),0), " +
            "sfamuc003=NVL(TO_NUMBER(NULLIF(#{sfamuc003},'')),0), " +
            "sfamuc004=NVL(TO_NUMBER(NULLIF(#{sfamuc004},'')),0), " +
            "sfamuc007=TO_NUMBER(NULLIF(#{sfamuc007},'')), " +
            "sfamuc008=#{sfamuc008}, " +
            "sfamuc009=TO_DATE(NULLIF(#{sfamuc009},''),'YYYY-MM-DD'), " +
            "sfamuc010=TO_DATE(NULLIF(#{sfamuc010},''),'YYYY-MM-DD'), " +
            "sfamuc011=TO_DATE(NULLIF(#{sfamuc011},''),'YYYY-MM-DD'), " +
            "sfamuc012=#{sfamuc012}, " +
            "sfamuc013=TO_DATE(NULLIF(#{sfamuc013},''),'YYYY-MM-DD'), " +
            "sfamuc014=NVL(TO_NUMBER(NULLIF(#{sfamuc014},'')),0), " +
            "sfamuc015=#{sfamuc015}, sfamuc016=#{sfamuc016}, " +
            "sfamuc017=NVL(TO_NUMBER(NULLIF(#{sfamuc017},'')),0) " +
            "where sfamucent=TO_NUMBER(#{sfamucent}) and sfamucsite=#{sfamucsite} " +
            "and sfamuc002=#{sfamuc002} " +
            "and sfamuc005=TO_NUMBER(NULLIF(#{sfamuc005},'')) " +
            "and sfamuc006=#{sfamuc006}")
    int updateFull(sfamuc record);

    /**
     * 按 订单号+序号 批量回写 BOM 展开节点总行数到 sfamuc014（2026-11-25）。
     * 同一订单序号下多个品号行都会写同一个总行数，用于判断是否全部发放（含部分发放）。
     */
    @Update("update sfamuc_t set sfamuc014 = #{levelCount} " +
            "where sfamucent = TO_NUMBER(#{sfamucent}) and sfamucsite = #{sfamucsite} " +
            "and sfamuc002 = #{docNo} and sfamuc005 = TO_NUMBER(NULLIF(#{docSeq},''))")
    int updateLevelCountByOrder(@Param("sfamucent") String sfamucent,
                                @Param("sfamucsite") String sfamucsite,
                                @Param("docNo") String docNo,
                                @Param("docSeq") String docSeq,
                                @Param("levelCount") int levelCount);

    /** 按 5 列主键删除整行 */
    @Delete("delete from sfamuc_t where sfamucent=TO_NUMBER(#{sfamucent}) and sfamucsite=#{sfamucsite} " +
            "and sfamuc002=#{sfamuc002} " +
            "and sfamuc005=TO_NUMBER(NULLIF(#{sfamuc005},'')) " +
            "and sfamuc006=#{sfamuc006}")
    int deleteByKey(@Param("sfamucent") String sfamucent,
                    @Param("sfamucsite") String sfamucsite,
                    @Param("sfamuc002") String sfamuc002,
                    @Param("sfamuc005") String sfamuc005,
                    @Param("sfamuc006") String sfamuc006);
}
