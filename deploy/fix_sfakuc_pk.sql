-- =====================================================================
-- 修复 sfakuc_t 唯一性约束口径错误
-- ---------------------------------------------------------------------
-- 背景：
--   业务需要按「工单 + 请购序号」维度区分物料计划行（8 列粒度），
--   代码判重口径 PK_FIELDS =
--     sfakucent, sfakucsite, sfakuc001, sfakuc002, sfakuc004, sfakuc005,
--     sfakuc010(工单号), sfakuc0012(请购序号)
--   但现主键 SFAKUC_PK 第 8 列误建成了 sfakuc012(开工日期)，导致：
--     同请购单 / 不同请购序号 / 相同开工日期 的多行 → 撞主键 ORA-00001
--     → 批量直路径插入全部回退逐行，保存耗时 40s+。
--   本脚本：删除口径错误的旧主键，新建口径正确的唯一索引 sfakuc_u。
--
-- 执行人：DBA（建议业务低峰，DDL 期间锁表）
-- 连接用户：dsdata（表所在 schema），或具备 DDL 权限的账号
-- 执行前请先在测试/预发验证；生产执行前务必备份。
-- =====================================================================

SET ECHO ON
SET TIMING ON

-- ---------------------------------------------------------------------
-- STEP 0. 确认当前用户与表
-- ---------------------------------------------------------------------
SHOW USER
SELECT owner, table_name FROM all_tables WHERE table_name = 'SFAKUC_T';

-- ---------------------------------------------------------------------
-- STEP 1. 检查是否有外键引用旧主键 SFAKUC_PK（有则不能直接删，需先处理）
-- ---------------------------------------------------------------------
PROMPT === 引用 SFAKUC_PK 的外键（若有结果，先联系 DBA 评估处理这些外键）===
SELECT owner, table_name, constraint_name
FROM   all_constraints
WHERE  r_constraint_name = 'SFAKUC_PK'
  AND  r_owner = USER;

-- ---------------------------------------------------------------------
-- STEP 2. 检查新口径（含 sfakuc0012）下是否有重复数据
--         有重复则 CREATE UNIQUE INDEX 会失败（ORA-01452），必须先去重
-- ---------------------------------------------------------------------
PROMPT === 新口径下的重复行（cnt>1 表示有重复）===
SELECT sfakucent, sfakucsite, sfakuc001, sfakuc002, sfakuc004, sfakuc005,
       sfakuc010, sfakuc0012, COUNT(*) AS cnt
FROM   sfakuc_t
GROUP  BY sfakucent, sfakucsite, sfakuc001, sfakuc002, sfakuc004, sfakuc005,
          sfakuc010, sfakuc0012
HAVING COUNT(*) > 1;

-- ---------------------------------------------------------------------
-- STEP 2b. 检查 sfakuc0012 是否有 NULL（方式A 建主键会失败，需改用方式B）
-- ---------------------------------------------------------------------
PROMPT === sfakuc0012 为 NULL 的行数（=0 才能用方式A建主键）===
SELECT COUNT(*) AS null_cnt FROM sfakuc_t WHERE sfakuc0012 IS NULL;

-- ---------------------------------------------------------------------
-- STEP 3. （仅当 STEP 2 有结果时执行）去重：每组保留 rowid 最小的一行
--         注意：请确认保留规则符合业务预期后再执行！
-- ---------------------------------------------------------------------
-- DELETE FROM sfakuc_t
--  WHERE rowid NOT IN (
--     SELECT MIN(rowid) FROM sfakuc_t
--     GROUP BY sfakucent, sfakucsite, sfakuc001, sfakuc002, sfakuc004, sfakuc005,
--              sfakuc010, sfakuc0012
--  );
-- COMMIT;

-- ---------------------------------------------------------------------
-- STEP 4. 删除口径错误的旧主键（会同时删除其唯一索引）
-- ---------------------------------------------------------------------
PROMPT === 删除旧主键 SFAKUC_PK ===
ALTER TABLE sfakuc_t DROP CONSTRAINT SFAKUC_PK;

-- ---------------------------------------------------------------------
-- STEP 5. 二选一重建唯一性约束（列口径 = 代码 PK_FIELDS）
--   方式A（推荐）：直接改主键。要求 sfakuc0012 无 NULL（见 STEP 2b）。
--   方式B        ：仅建唯一索引，不重建主键。允许 sfakuc0012 为 NULL。
-- ---------------------------------------------------------------------
-- ---- 方式A：重建主键（把第8列从 sfakuc012 换成 sfakuc0012）----
PROMPT === 方式A：重建主键 SFAKUC_PK（第8列=sfakuc0012）===
ALTER TABLE sfakuc_t ADD CONSTRAINT SFAKUC_PK PRIMARY KEY (
    sfakucent, sfakucsite, sfakuc001, sfakuc002,
    sfakuc004, sfakuc005, sfakuc010, sfakuc0012
);

-- ---- 方式B：仅建唯一索引（方式A失败时使用，把上面 ALTER 注释掉再执行）----
-- PROMPT === 方式B：新建唯一索引 sfakuc_u ===
-- CREATE UNIQUE INDEX sfakuc_u ON sfakuc_t (
--     sfakucent, sfakucsite, sfakuc001, sfakuc002,
--     sfakuc004, sfakuc005, sfakuc010, sfakuc0012
-- );

-- ---------------------------------------------------------------------
-- STEP 6. 收集统计信息（让优化器感知新索引）
-- ---------------------------------------------------------------------
BEGIN
  DBMS_STATS.GATHER_TABLE_STATS(ownname => USER, tabname => 'SFAKUC_T', cascade => TRUE);
END;
/

-- ---------------------------------------------------------------------
-- STEP 7. 验证
-- ---------------------------------------------------------------------
PROMPT === 验证：当前唯一索引 ===
SELECT index_name, uniqueness, status FROM user_indexes WHERE table_name = 'SFAKUC_T';
PROMPT === 验证：sfakuc_u 的列 ===
SELECT column_name, column_position
FROM   user_ind_columns
WHERE  index_name = 'SFAKUC_U'
ORDER  BY column_position;
PROMPT === 验证：是否还残留旧主键约束 ===
SELECT constraint_name, constraint_type, status FROM user_constraints
WHERE  table_name = 'SFAKUC_T';

-- =====================================================================
-- 回滚（如需恢复旧结构）：
--   DROP INDEX sfakuc_u;
--   ALTER TABLE sfakuc_t ADD CONSTRAINT SFAKUC_PK PRIMARY KEY
--     (sfakucent, sfakucsite, sfakuc001, sfakuc002, sfakuc004, sfakuc005,
--      sfakuc010, sfakuc012);
--   （回滚前同样要保证 012 口径下无重复，否则会失败）
-- =====================================================================
PROMPT === DONE ===
