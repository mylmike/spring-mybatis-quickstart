-- ============================================================================
-- sfaguc_t 工单计划排程主档：主键扩为「账套+据点+订单号+序号+品号」
-- 2026-11-25 用户确认口径：同一订单序号下允许多个品号各自一行主计划。
--
-- 现状：物理主键只有 4 列 (sfagucent, sfagucsite, sfaguc002, sfaguc005)，
--       同一订单+序号下第二个品号会撞主键 ORA-00001；代码层已按 5 列定位
--       （SfagucMapper.findByKey/insertFull/updateFull/deleteByKey）。
-- 风险：DDL 未执行前，多品号场景仍会互相覆盖；请业务低峰执行。
-- 权限：DSDATA 只有 CREATE INDEXTYPE，无 ALTER TABLE；需 DBA 执行或用 owner 账号。
-- ============================================================================

-- 1) 先确认现有主键名（不同环境可能不同，按查询结果替换下面两处约束名）
-- SELECT constraint_name FROM user_constraints
--  WHERE table_name='SFAGUC_T' AND constraint_type='P';

-- 2) 品号是新增主键列，NOT NULL 约束必须有值；旧数据品号为空时用占位空格（代码查询用 NVL(sfaguc006,' ') 兼容）
UPDATE sfaguc_t SET sfaguc006 = ' ' WHERE sfaguc006 IS NULL;
COMMIT;

-- 3) 删旧主键、建新主键（把 PK_SFAGUC 替换为步骤 1 查到的真实约束名）
-- ALTER TABLE sfaguc_t DROP CONSTRAINT PK_SFAGUC;
-- ALTER TABLE sfaguc_t ADD CONSTRAINT PK_SFAGUC
--   PRIMARY KEY (sfagucent, sfagucsite, sfaguc002, sfaguc005, sfaguc006);

-- 4) 统计信息
-- BEGIN DBMS_STATS.GATHER_TABLE_STATS(USER, 'SFAGUC_T', CASCADE => TRUE); END;
-- /

-- 5) 回滚（新主键导致数据异常时使用，重新指向 4 列）
-- ALTER TABLE sfaguc_t DROP CONSTRAINT PK_SFAGUC;
-- ALTER TABLE sfaguc_t ADD CONSTRAINT PK_SFAGUC
--   PRIMARY KEY (sfagucent, sfagucsite, sfaguc002, sfaguc005);
