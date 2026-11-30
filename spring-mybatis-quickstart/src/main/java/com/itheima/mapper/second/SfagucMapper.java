package com.itheima.mapper.second;

import com.itheima.pojo.sfaguc;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

/**
 * sfaguc_t 工单计划排程主档 Mapper（dsdata/second）
 * 主键（2026-11-25 用户确认扩为 5 列，DDL 见 sql/sfaguc_pk_alter.sql）：
 *   sfagucent + sfagucsite + sfaguc002（订单号）+ sfaguc005（订单序号）+ sfaguc006（品号）
 *
 * 注意：DDL 未执行前物理主键仍只有 4 列，按 5 列定位的查询/更新在「同订单序号多品号」场景仍会互相覆盖；
 *       请先让 DBA 执行 DDL，再用主计划档做多品号录入。
 */
@Mapper
public interface SfagucMapper {

    /** 按 5 列主键查询单行；不存在返回 null */
    @Select("select * from sfaguc_t " +
            "where sfagucent=TO_NUMBER(#{sfagucent}) and sfagucsite=#{sfagucsite} " +
            "and sfaguc002=#{sfaguc002} " +
            "and ((NULLIF(#{sfaguc005},'') IS NULL and sfaguc005 IS NULL) " +
            "     or sfaguc005=TO_NUMBER(NULLIF(#{sfaguc005},''))) " +
            "and NVL(sfaguc006,' ')=NVL(NULLIF(#{sfaguc006},''),' ')")
    sfaguc findByKey(@Param("sfagucent") String sfagucent,
                     @Param("sfagucsite") String sfagucsite,
                     @Param("sfaguc002") String sfaguc002,
                     @Param("sfaguc005") String sfaguc005,
                     @Param("sfaguc006") String sfaguc006);

    /** 查询主计划档：账套+据点必填，订单号/序号/品号/工单号可选精确过滤（2026-11-25 查询按钮） */
    @SelectProvider(type = SfagucSqlProvider.class, method = "queryMainList")
    List<sfaguc> queryMainList(@Param("sfagucent") String sfagucent,
                               @Param("sfagucsite") String sfagucsite,
                               @Param("docNo") String docNo,
                               @Param("docSeq") String docSeq,
                               @Param("itemNo") String itemNo,
                               @Param("workOrderNo") String workOrderNo);

    /** 新增一行（数量字段空值落 0，日期/工单号/pph 可空） */
    @Insert("insert into sfaguc_t " +
            "(sfagucent,sfagucsite,sfaguc002,sfaguc003,sfaguc004,sfaguc005,sfaguc006,sfaguc007,sfaguc008,sfaguc009,sfaguc010,sfaguc011) " +
            "values (TO_NUMBER(#{sfagucent}),#{sfagucsite},#{sfaguc002}," +
            "NVL(TO_NUMBER(NULLIF(#{sfaguc003},'')),0),NVL(TO_NUMBER(NULLIF(#{sfaguc004},'')),0)," +
            "TO_NUMBER(NULLIF(#{sfaguc005},'')),#{sfaguc006}," +
            "TO_NUMBER(NULLIF(#{sfaguc007},'')),#{sfaguc008}," +
            "TO_DATE(NULLIF(#{sfaguc009},''),'YYYY-MM-DD')," +
            "TO_DATE(NULLIF(#{sfaguc010},''),'YYYY-MM-DD')," +
            "TO_DATE(NULLIF(#{sfaguc011},''),'YYYY-MM-DD'))")
    int insertFull(sfaguc record);

    /** 兼容旧调用：只写 4 列（需求/供给/序号为空落 0），品号为空时用占位空格避免主键 NULL */
    @Insert("insert into sfaguc_t (sfagucent,sfagucsite,sfaguc002,sfaguc003,sfaguc004,sfaguc005,sfaguc006) " +
            "values (TO_NUMBER(#{sfagucent}),#{sfagucsite},#{sfaguc002}," +
            "NVL(TO_NUMBER(NULLIF(#{sfaguc003},'')),0),NVL(TO_NUMBER(NULLIF(#{sfaguc004},'')),0)," +
            "TO_NUMBER(NULLIF(#{sfaguc005},'')),NVL(NULLIF(#{sfaguc006},''),' '))")
    int insert(sfaguc record);

    /** 按 5 列主键更新全字段（主计划档手工编辑后的保存） */
    @Update("update sfaguc_t set " +
            "sfaguc003=NVL(TO_NUMBER(NULLIF(#{sfaguc003},'')),0), " +
            "sfaguc004=NVL(TO_NUMBER(NULLIF(#{sfaguc004},'')),0), " +
            "sfaguc007=TO_NUMBER(NULLIF(#{sfaguc007},'')), " +
            "sfaguc008=#{sfaguc008}, " +
            "sfaguc009=TO_DATE(NULLIF(#{sfaguc009},''),'YYYY-MM-DD'), " +
            "sfaguc010=TO_DATE(NULLIF(#{sfaguc010},''),'YYYY-MM-DD'), " +
            "sfaguc011=TO_DATE(NULLIF(#{sfaguc011},''),'YYYY-MM-DD') " +
            "where sfagucent=TO_NUMBER(#{sfagucent}) and sfagucsite=#{sfagucsite} " +
            "and sfaguc002=#{sfaguc002} " +
            "and ((NULLIF(#{sfaguc005},'') IS NULL and sfaguc005 IS NULL) " +
            "     or sfaguc005=TO_NUMBER(NULLIF(#{sfaguc005},''))) " +
            "and NVL(sfaguc006,' ')=NVL(NULLIF(#{sfaguc006},''),' ')")
    int updateFull(sfaguc record);

    /** 按 5 列主键删除整行（主计划档删除） */
    @Delete("delete from sfaguc_t where sfagucent=TO_NUMBER(#{sfagucent}) and sfagucsite=#{sfagucsite} " +
            "and sfaguc002=#{sfaguc002} " +
            "and ((NULLIF(#{sfaguc005},'') IS NULL and sfaguc005 IS NULL) " +
            "     or sfaguc005=TO_NUMBER(NULLIF(#{sfaguc005},''))) " +
            "and NVL(sfaguc006,' ')=NVL(NULLIF(#{sfaguc006},''),' ')")
    int deleteByKey(@Param("sfagucent") String sfagucent,
                    @Param("sfagucsite") String sfagucsite,
                    @Param("sfaguc002") String sfaguc002,
                    @Param("sfaguc005") String sfaguc005,
                    @Param("sfaguc006") String sfaguc006);

    /** 兼容旧调用：按 4 列主键更新「需求总数」，不触碰 sfaguc004（品号用 NVL 兼容占位空格） */
    @Update("update sfaguc_t set sfaguc003=TO_NUMBER(NULLIF(#{sfaguc003},'')) " +
            "where sfagucent=TO_NUMBER(#{sfagucent}) and sfagucsite=#{sfagucsite} " +
            "and sfaguc002=#{sfaguc002} " +
            "and ((NULLIF(#{sfaguc005},'') IS NULL and sfaguc005 IS NULL) " +
            "     or sfaguc005=TO_NUMBER(NULLIF(#{sfaguc005},''))) " +
            "and NVL(sfaguc006,' ')=NVL(NULLIF(#{sfaguc006},''),' ')")
    int updateDemand(sfaguc record);

    /** 兼容旧调用：按 5 列主键更新「供给总数」，不触碰 sfaguc003 */
    @Update("update sfaguc_t set sfaguc004=TO_NUMBER(NULLIF(#{sfaguc004},'')) " +
            "where sfagucent=TO_NUMBER(#{sfagucent}) and sfagucsite=#{sfagucsite} " +
            "and sfaguc002=#{sfaguc002} " +
            "and ((NULLIF(#{sfaguc005},'') IS NULL and sfaguc005 IS NULL) " +
            "     or sfaguc005=TO_NUMBER(NULLIF(#{sfaguc005},''))) " +
            "and NVL(sfaguc006,' ')=NVL(NULLIF(#{sfaguc006},''),' ')")
    int updateSupply(sfaguc record);
}
