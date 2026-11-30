-- ============================================================================
-- sfamuc_t 新增 sfamuc014「阶数」（2026-11-25）
-- 口径：BOM 展开后，按 订单号(sfamuc002)+订单序号(sfamuc005) 统计展开节点总行数，
--       回写到该订单+序号对应的所有主计划行；用于判断是否全部发放（含部分发放场景）。
-- 只读实测：当前库尚无 SFAMUC014 字段，需 DBA 执行本脚本后回写才会生效。
-- 权限：DSDATA 无 ALTER TABLE 权限，需 DBA 或表 owner 执行。
-- ============================================================================

ALTER TABLE sfamuc_t ADD (sfamuc014 NUMBER(10));
COMMENT ON COLUMN sfamuc_t.sfamuc014 IS '阶数-BOM展开节点总行数(按订单号+序号)，用于判断是否发放完成';

-- 老数据初始化（可选）：按订单+序号给已有主计划行补一个初始行数 0
-- UPDATE sfamuc_t SET sfamuc014 = 0 WHERE sfamuc014 IS NULL;
-- COMMIT;

-- 回滚：ALTER TABLE sfamuc_t DROP COLUMN sfamuc014;
