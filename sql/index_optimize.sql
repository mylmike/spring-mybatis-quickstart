-- ============================================================================
-- 物料计划排程 / 物料齐套性 查询提速：索引 DDL（已按线上实际索引核对）
--
-- 线上核查结果（2026-11-23，库：192.168.0.81:1521:TOPPRD，Oracle 12.2 企业版）
--   SFAKUC_T  812 行   SFAHUC_T 236 行   SFAA_T 759K
--   PMDB_T 1.56M  PMDP_T 1.57M  PMDN_T 1.34M  PMDO_T 1.36M
--   INAG_T 1.42M  IMAAL_T 470K  INAA_T 311
--   → 右表全量慢的主因是「逐行相关子查询扫 pmdp/pmdn/pmdo 百万行」，
--     该问题已在代码层修复（改为分页后按 200 键批量聚合），不是 sfakuc 本身慢。
--
-- 与已有索引重复、已剔除的候选（不要再建）：
--   SFAKUC_PK (ent,site,001,002)                 → 原 sfakuc 工单/订单索引全部不建
--   SFAHUC_PK (ent,site,001,002)                 → sfahuc 相关索引不建（表仅 236 行）
--   PMDB_PK   (ent,docno,seq)                    → IX_PMDB_DOC_SEQ 不建
--   PMDP_PK / PMDP_N2 (ent,003)                  → IX_PMDP_PO_SEQ 不建
--   PMDO_PK   (ent,docno,seq,seq1,seq2)          → IX_PMDO_PO_SEQ 不建
--   INAG_PK   (ent,site,001,...)                 → IX_INAG_ITEM 不建
--   INAA_PK   (ent,site,001)                     → IX_INAA_LOC 不建
--   IMAAL_PK  (ent,001,002)                      → IX_IMAAL_ITEM_LANG 不建
--
-- 权限要求：当前应用账号 DSDATA 只有 CREATE INDEXTYPE，**无 CREATE INDEX**。
--   执行前需 DBA 执行：GRANT CREATE INDEX TO DSDATA;（或由 DBA 直接执行本脚本）
--   建议业务低峰执行；Oracle 12.2 企业版支持 ONLINE，建索引期间不阻塞 DML。
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1) 定单/工单单头：按成本中心 + 状态筛选（左表车间排程、右表 EXISTS 过滤）
--    现状：SFAA_T 无 sfaa068 索引，759K 行按成本中心筛选需全扫
-- ----------------------------------------------------------------------------
CREATE INDEX IX_SFAA_CC_STUS
  ON sfaa_t (sfaaent, sfaasite, sfaa068, sfaastus) ONLINE;

-- ----------------------------------------------------------------------------
-- 2) 请购单：按品号批量找可用请购单（采购件未关联请购单分配）
--    现状：PMDB_N1 为 (ent,site,docno,004)，004 在末位，单独按 004 IN 用不上
-- ----------------------------------------------------------------------------
CREATE INDEX IX_PMDB_ITEM
  ON pmdb_t (pmdbent, pmdbsite, pmdb004) ONLINE;

-- ----------------------------------------------------------------------------
-- 3) 采购单身：按「请购单号+请购序号」聚合（已收货数量 / 回复备注补值）
--    现状：PMDP_N2 只有 (ent,003)，需回表过滤 004
-- ----------------------------------------------------------------------------
CREATE INDEX IX_PMDP_REQ_SEQ
  ON pmdp_t (pmdpent, pmdp003, pmdp004) ONLINE;

-- ----------------------------------------------------------------------------
-- 4) 【已在代码层解决，无需索引】
--    采购备注 pmdn_t 原关联只带 docno+seq，用不上 PMDN_PK 的首列 ent；
--    已在 RequisitionSqlProvider.queryPmReplyRemarkByKeys 中补上 pmdnent，
--    直接复用现有 PMDN_PK(pmdnent, pmdndocno, pmdnseq)。
-- ----------------------------------------------------------------------------

-- ----------------------------------------------------------------------------
-- 5) 刷新统计信息（建索引后执行）
-- ----------------------------------------------------------------------------
BEGIN
  DBMS_STATS.GATHER_TABLE_STATS(USER, 'SFAA_T',  CASCADE => TRUE, DEGREE => 4);
  DBMS_STATS.GATHER_TABLE_STATS(USER, 'PMDB_T',  CASCADE => TRUE, DEGREE => 4);
  DBMS_STATS.GATHER_TABLE_STATS(USER, 'PMDP_T',  CASCADE => TRUE, DEGREE => 4);
  DBMS_STATS.GATHER_TABLE_STATS(USER, 'PMDN_T',  CASCADE => TRUE, DEGREE => 4);
END;
/

-- ----------------------------------------------------------------------------
-- 6) 验证
-- ----------------------------------------------------------------------------
-- EXPLAIN PLAN FOR
--   SELECT p3.pmdp003, p3.pmdp004, MIN(n.pmdnud002)
--     FROM pmdp_t p3
--     JOIN pmdn_t n ON n.pmdndocno = p3.pmdpdocno AND n.pmdnseq = p3.pmdpseq
--    WHERE p3.pmdpent = 60 AND (p3.pmdp003, p3.pmdp004) IN (('YLP101-261000009','17'))
--    GROUP BY p3.pmdp003, p3.pmdp004;
-- SELECT * FROM TABLE(DBMS_XPLAN.DISPLAY);
-- 期望：PMDP 走 IX_PMDP_REQ_SEQ 或 PMDP_N2，PMDN 走 IX_PMDN_DOC_SEQ，无全表扫描。

-- ----------------------------------------------------------------------------
-- 7) 回滚
-- ----------------------------------------------------------------------------
-- DROP INDEX IX_SFAA_CC_STUS;
-- DROP INDEX IX_PMDB_ITEM;
-- DROP INDEX IX_PMDP_REQ_SEQ;
