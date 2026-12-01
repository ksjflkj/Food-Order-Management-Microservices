-- Migration: Add notify_status column to payment_order and payment_refund tables.
-- Purpose: Fix P1-4 compensation starvation — successfully notified records must exit the
-- compensation query set. Without this flag, the oldest 50 PAID records are re-notified
-- every cycle while newer truly-unnotified records are starved.
-- Idempotent: safe to run on both fresh installs (column absent) and existing installs.

USE `payment_db`;

-- payment_order.notify_status
SET @col_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = 'payment_db' AND TABLE_NAME = 'payment_order' AND COLUMN_NAME = 'notify_status');
SET @stmt = IF(@col_exists = 0,
    'ALTER TABLE `payment_order` ADD COLUMN `notify_status` VARCHAR(20) DEFAULT NULL COMMENT ''通知状态：NULL=未通知/SUCCESS=已通知成功''',
    'SELECT 1');
PREPARE _migration FROM @stmt;
EXECUTE _migration;
DEALLOCATE PREPARE _migration;

-- payment_refund.notify_status
SET @col_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = 'payment_db' AND TABLE_NAME = 'payment_refund' AND COLUMN_NAME = 'notify_status');
SET @stmt = IF(@col_exists = 0,
    'ALTER TABLE `payment_refund` ADD COLUMN `notify_status` VARCHAR(20) DEFAULT NULL COMMENT ''通知状态：NULL=未通知/SUCCESS=已通知成功''',
    'SELECT 1');
PREPARE _migration FROM @stmt;
EXECUTE _migration;
DEALLOCATE PREPARE _migration;

-- Index to speed up compensation query (filter by status + notify_status)
SET @idx_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = 'payment_db' AND TABLE_NAME = 'payment_order' AND INDEX_NAME = 'idx_compensation');
SET @stmt = IF(@idx_exists = 0,
    'ALTER TABLE `payment_order` ADD INDEX `idx_compensation` (`status`, `notify_status`)',
    'SELECT 1');
PREPARE _migration FROM @stmt;
EXECUTE _migration;
DEALLOCATE PREPARE _migration;

SET @idx_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = 'payment_db' AND TABLE_NAME = 'payment_refund' AND INDEX_NAME = 'idx_compensation');
SET @stmt = IF(@idx_exists = 0,
    'ALTER TABLE `payment_refund` ADD INDEX `idx_compensation` (`status`, `notify_status`)',
    'SELECT 1');
PREPARE _migration FROM @stmt;
EXECUTE _migration;
DEALLOCATE PREPARE _migration;
