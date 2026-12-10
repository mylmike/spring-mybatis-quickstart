package com.itheima.mapper.second;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Map;

/**
 * 电子主计划批处理记录表 logkuc_t（2026-12-02 按页面最新表结构更正）。
 *
 * 字段语义（截图 + 只读核对 user_constraints 确认）：
 *   logkucent  企业代码 ┐
 *   logkucsite 营运据点 ├ 五列联合主键
 *   logkuc001  提交人   │
 *   logkuc002  提交时间 │
 *   logkuc003  完成时间 ┘
 *   logkuc004  耗时：HHMMSS 数字（1小时2分30秒 → 10230，NUMBER(20,6)）
 *   logkuc005  展开记录条数（NUMBER(10,0)）
 *   logkuc006  进度（0~100，NUMBER(20,6)）
 *   logkuc007  提交人姓名（VARCHAR2(80)，2026-12-02 新增）
 *
 * 因主键含完成时间，提交时先写一条占位行：003=带微秒的占位时间，004/005/006=0，007=提交人姓名；
 * 运行中实时更新 006；完成时把 003 改成真实 SYSTIMESTAMP，并写 004/005/006。
 * 任务号、阶段文案、请求参数、OA 结果仍只在内存台账 MainPlanBatchStore。
 * 放在 mapper.second 包下，自动走 ERP（dsdata/second）数据源。
 */
@Mapper
public interface LogkucMapper {

    /** 提交时插占位行（003 用带微秒的占位时间，保证同秒多次提交不撞主键；007 写提交人姓名） */
    @Insert("INSERT INTO logkuc_t (logkucent, logkucsite, logkuc001, logkuc002, logkuc003, "
            + "logkuc004, logkuc005, logkuc006, logkuc007) "
            + "VALUES (#{ent}, #{site}, #{userid}, #{submitTime}, #{placeholderTime}, 0, 0, 0, #{userName})")
    int insertRunning(Map<String, Object> params);

    /** 运行中实时写进度 logkuc006（按五列主键定位，003 仍是占位时间） */
    @Update("UPDATE logkuc_t SET logkuc006 = #{progress} "
            + "WHERE logkucent = #{ent} AND logkucsite = #{site} AND logkuc001 = #{userid} "
            + "AND logkuc002 = #{submitTime} AND logkuc003 = #{placeholderTime}")
    int updateProgress(Map<String, Object> params);

    /** 完成/终止/失败：003 改真实完成时间，004 写 HHMMSS 耗时，005 写落库笔数，006 写最终进度 */
    @Update("UPDATE logkuc_t SET logkuc003 = SYSTIMESTAMP, logkuc004 = #{hhmmss}, "
            + "logkuc005 = #{recordCount}, logkuc006 = #{progress} "
            + "WHERE logkucent = #{ent} AND logkucsite = #{site} AND logkuc001 = #{userid} "
            + "AND logkuc002 = #{submitTime} AND logkuc003 = #{placeholderTime}")
    int finish(Map<String, Object> params);

    /** 查本企业最近提交记录（展示用；进度实时值仍以内存台账/轮询为准） */
    @Select("SELECT logkucent AS ent, logkucsite AS site, logkuc001 AS userid, "
            + "logkuc002 AS submitTime, logkuc003 AS finishTime, logkuc004 AS elapsedHhmmss, "
            + "logkuc005 AS expandedRecords, logkuc006 AS progress, logkuc007 AS userName "
            + "FROM logkuc_t WHERE logkucent = #{ent} ORDER BY logkuc002 DESC")
    java.util.List<Map<String, Object>> recent(Map<String, Object> params);
}
