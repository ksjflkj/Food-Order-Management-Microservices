-- 依赖 V30（30_order_db_fulfillment_exceptions_migration.sql）；仅保存后续真实动作，不回填历史秒级时间。
USE order_db;

SET @column_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
                       WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'order_fulfillment_delay_policy'
                         AND COLUMN_NAME = 'actual_ready_at_utc');
SET @sql := IF(@column_exists = 0,
    'ALTER TABLE order_fulfillment_delay_policy ADD COLUMN actual_ready_at_utc DATETIME(6) NULL COMMENT ''实际备妥UTC微秒快照，历史未采集为NULL''',
    'SELECT 1');
PREPARE _migration FROM @sql; EXECUTE _migration; DEALLOCATE PREPARE _migration;

SET @column_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
                       WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'order_fulfillment_delay_policy'
                         AND COLUMN_NAME = 'actual_delivered_at_utc');
SET @sql := IF(@column_exists = 0,
    'ALTER TABLE order_fulfillment_delay_policy ADD COLUMN actual_delivered_at_utc DATETIME(6) NULL COMMENT ''实际送达UTC微秒快照，历史未采集为NULL''',
    'SELECT 1');
PREPARE _migration FROM @sql; EXECUTE _migration; DEALLOCATE PREPARE _migration;

-- 幂等：可重复执行；不改写原承诺、历史延误或资金事实。
