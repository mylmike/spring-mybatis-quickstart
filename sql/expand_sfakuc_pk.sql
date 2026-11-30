-- ============================================================================
-- 物料计划档 sfakuc_t 主键扩容：4 列 → 8 列，支持「同订单项次+同品号+同请购单
-- 的多张工单分开存、分开算齐套」
--
-- 背景（2026-11-23 线上核查，库 192.168.0.81:1521:TOPPRD，账套 60 / 据点 NBYL）：
--   实物主键 SFAKUC_PK 只有 4 列：
--     SFAKUCENT(账套) + SFAKUCSITE(据点) + SFAKUC001(请购单号) + SFAKUC002(品号)
--   不含订单序号 sfakuc005 / 请购序号 sfakuc0012 / 工单号 sfakuc010。
--   导致同一请购单+品号在多个订单项次、多张工单下会撞主键：
--     工单 YLM109-261000065（订单 YLS103-260900121 序号3）的下阶物料
--     22502100501/23100100701/... 与序号1 的 YLM109-261000063 用同一请购单
--     YLP101-261000030，序号3 的行 INSERT 报 ORA-00001 → 转 UPDATE 又因
--     代码按 8 列判重匹配 0 行 → 整行被丢弃 → 该工单在右表完全没有展开数据。
--
-- 代码侧已同步改造（前端 dedupeRowsByPk / 后端 SfakucSqlProvider.PK_FIELDS
-- 与 Controller save/delete 全部按下面 8 列判重），本 DDL 必须由 DBA 执行后
-- 「分开算」才真正生效：代码判重 8 列 + 数据库主键 4 列时，后写行仍会撞库主键丢失。
--
-- 数据体检（2026-11-23，812 行）：
--   1) 按目标 8 列分组：0 组重复 → 扩容不会产生 ORA-02437（唯一约束违例）
--   2) 8 列全部无 NULL（含 sfakuc010 工单号）→ 满足 Oracle 主键列非空要求
--   3) 无外键引用 SFAKUC_T 的主键，DROP 约束不影响其他表
--
-- 权限：应用账号 DSDATA 无 DDL 权限，需 DBA 以表 owner 身份执行。
-- 风险：DROP/ADD PRIMARY KEY 会短暂锁表；请在业务低峰执行。
-- ============================================================================

-- 1) 先复核：确认下面三条体检结果仍成立（DBA 执行前再跑一次）
--    a. 8 列无重复（应返回 0 行）
SELECT sfakucent, sfakucsite, sfakuc004, sfakuc005, sfakuc002,
       sfakuc001, sfakuc0012, sfakuc010, COUNT(*) AS cnt
  FROM sfakuc_t
 GROUP BY sfakucent, sfakucsite, sfakuc004, sfakuc005, sfakuc002,
          sfakuc001, sfakuc0012, sfakuc010
HAVING COUNT(*) > 1;

--    b. 主键列无 NULL（应返回 0 行）
SELECT COUNT(*) AS bad_rows
  FROM sfakuc_t
 WHERE sfakucent IS NULL OR sfakucsite IS NULL OR sfakuc004 IS NULL
    OR sfakuc005 IS NULL OR sfakuc002 IS NULL OR sfakuc001 IS NULL
    OR sfakuc0012 IS NULL OR sfakuc010 IS NULL;

--    c. 当前主键列构成（应只有 4 列：ENT/SITE/001/002）
SELECT con.constraint_name, col.column_name, col.position
  FROM user_constraints con
  JOIN user_cons_columns col ON con.constraint_name = col.constraint_name
 WHERE con.table_name = 'SFAKUC_T' AND con.constraint_type = 'P'
 ORDER BY col.position;

-- 2) 扩容主键（DBA 执行；如主键名不是 SFAKUC_PK，按 c 查询实际名称替换）
ALTER TABLE sfakuc_t DROP CONSTRAINT sfakuc_pk;

ALTER TABLE sfakuc_t ADD CONSTRAINT sfakuc_pk PRIMARY KEY (
    sfakucent,      -- 账套
    sfakucsite,     -- 营运据点
    sfakuc004,      -- 订单号
    sfakuc005,      -- 订单序号
    sfakuc002,      -- 品号
    sfakuc001,      -- 请购单号
    sfakuc0012,     -- 请购序号
    sfakuc010       -- 工单号（新增：多工单分开算的关键列）
);

-- 3) 复核：主键应为 8 列，且顺序与代码 SfakucSqlProvider.PK_FIELDS 一致
SELECT con.constraint_name, col.column_name, col.position
  FROM user_constraints con
  JOIN user_cons_columns col ON con.constraint_name = col.constraint_name
 WHERE con.table_name = 'SFAKUC_T' AND con.constraint_type = 'P'
 ORDER BY col.position;

-- 4) 扩容后操作：重跑一次「自动计算物料齐套性 - 全部重算」，
--    让原本被撞主键丢弃的工单行（如 YLM109-261000065）重新展开落库。
--    重跑前确认 sfahuc_t 的排程行完整（自动计算只清空 sfakuc_t，不清 sfahuc_t）。
