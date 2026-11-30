-- ============================================================================
-- sfamuc_t.sfamuc008（工单号列）扩宽：VARCHAR2(20) → VARCHAR2(200)（2026-11-28）
--
-- 问题现象：主计划保存报 ORA-12899
--   value too large for column "DSDATA"."SFAMUC_T"."SFAMUC008" (actual: 33, maximum: 20)
-- 根因：主计划「工单号」按口径支持多张工单空格分隔（「从订单获取」linkWorkOrdersForPlan
--   一次回填多张、Excel 导入模板同口径），单张工单号约 14 字符，两张拼起来就超 20；
--   订单号 YLS103-260900123 序号 2 的工单号串长 33，落库即报错。
-- 说明：VARCHAR2 加宽是纯元数据变更，不重写表、不失效索引，可在线执行。
-- 权限：DSDATA 无 ALTER TABLE 权限，需 DBA 或表 owner(DS) 执行。
-- 执行后：前端 MainSchedule.vue 的 SFAMUC008_MAXLEN 常量需同步改为 200。
-- ============================================================================

ALTER TABLE sfamuc_t MODIFY (sfamuc008 VARCHAR2(200));

-- 核对：应显示 VARCHAR2(200)
-- SELECT column_name, data_type, data_length FROM all_tab_columns
--  WHERE owner = 'DS' AND table_name = 'SFAMUC_T' AND column_name = 'SFAMUC008';

-- 回滚（确认无超 20 字符数据后才能缩回）：
-- ALTER TABLE sfamuc_t MODIFY (sfamuc008 VARCHAR2(20));
