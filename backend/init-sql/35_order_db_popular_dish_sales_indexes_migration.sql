-- 依赖 04_order_db.sql（或 04_order_db_event_outbox_migration.sql）；排行榜退款数量读取另依赖 V9。
-- 只补充近7天支付确认扫描索引，不回填支付时间、不改业务行或旧事件。
SET NAMES utf8mb4;
USE order_db;

SET @idx_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'order_event_outbox'
                      AND INDEX_NAME = 'idx_outbox_paid_sales_scan');
SET @sql := IF(@idx_exists = 0,
    'ALTER TABLE order_db.order_event_outbox ADD INDEX idx_outbox_paid_sales_scan (event_type, create_time, order_id) COMMENT ''近7天支付确认范围扫描''',
    'SELECT 1');
PREPARE _migration FROM @sql; EXECUTE _migration; DEALLOCATE PREPARE _migration;

SET @idx_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'order_event_outbox'
                      AND INDEX_NAME = 'idx_outbox_order_event_time');
SET @sql := IF(@idx_exists = 0,
    'ALTER TABLE order_db.order_event_outbox ADD INDEX idx_outbox_order_event_time (order_id, event_type, create_time) COMMENT ''支付确认去重与原始时间回查''',
    'SELECT 1');
PREPARE _migration FROM @sql; EXECUTE _migration; DEALLOCATE PREPARE _migration;

-- 幂等：可重复执行。
