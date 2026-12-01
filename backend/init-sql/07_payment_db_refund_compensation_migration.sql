-- Migration: add durable UNKNOWN/refund compensation metadata to payment_refund.
-- Idempotent: every column/index is checked before ALTER.
-- 前置脚本：07_payment_db.sql（提供 payment_refund）。
SET NAMES utf8mb4;
USE `payment_db`;

SET @col_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payment_refund' AND COLUMN_NAME = 'retry_count');
SET @stmt = IF(@col_exists = 0,
    'ALTER TABLE `payment_refund` ADD COLUMN `retry_count` INT NOT NULL DEFAULT 0 COMMENT ''结果未知后的自动补偿次数'' AFTER `refunded_time`',
    'SELECT 1');
PREPARE _migration FROM @stmt; EXECUTE _migration; DEALLOCATE PREPARE _migration;

SET @col_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payment_refund' AND COLUMN_NAME = 'next_retry_time');
SET @stmt = IF(@col_exists = 0,
    'ALTER TABLE `payment_refund` ADD COLUMN `next_retry_time` DATETIME DEFAULT NULL COMMENT ''下次允许回查/补偿时间'' AFTER `retry_count`',
    'SELECT 1');
PREPARE _migration FROM @stmt; EXECUTE _migration; DEALLOCATE PREPARE _migration;

SET @col_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payment_refund' AND COLUMN_NAME = 'last_error');
SET @stmt = IF(@col_exists = 0,
    'ALTER TABLE `payment_refund` ADD COLUMN `last_error` VARCHAR(500) DEFAULT NULL COMMENT ''最近一次结果未知或校验异常摘要'' AFTER `next_retry_time`',
    'SELECT 1');
PREPARE _migration FROM @stmt; EXECUTE _migration; DEALLOCATE PREPARE _migration;

SET @col_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payment_refund' AND COLUMN_NAME = 'claim_token');
SET @stmt = IF(@col_exists = 0,
    'ALTER TABLE `payment_refund` ADD COLUMN `claim_token` VARCHAR(64) DEFAULT NULL COMMENT ''退款补偿行级领取令牌'' AFTER `last_error`',
    'SELECT 1');
PREPARE _migration FROM @stmt; EXECUTE _migration; DEALLOCATE PREPARE _migration;

SET @col_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payment_refund' AND COLUMN_NAME = 'claim_until');
SET @stmt = IF(@col_exists = 0,
    'ALTER TABLE `payment_refund` ADD COLUMN `claim_until` DATETIME DEFAULT NULL COMMENT ''退款补偿行级领取租约到期时间'' AFTER `claim_token`',
    'SELECT 1');
PREPARE _migration FROM @stmt; EXECUTE _migration; DEALLOCATE PREPARE _migration;

SET @idx_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payment_refund' AND INDEX_NAME = 'idx_refund_due');
SET @stmt = IF(@idx_exists = 0,
    'ALTER TABLE `payment_refund` ADD INDEX `idx_refund_due` (`status`, `next_retry_time`, `claim_until`)',
    'SELECT 1');
PREPARE _migration FROM @stmt; EXECUTE _migration; DEALLOCATE PREPARE _migration;

-- Rows that already exhausted the replay budget are terminal manual work and
-- must not be reclaimed every 24 hours by the automatic compensation task.
UPDATE `payment_refund`
SET `status` = 'MANUAL_REVIEW',
    `next_retry_time` = NULL,
    `claim_token` = NULL,
    `claim_until` = NULL
WHERE `status` = 'UNKNOWN'
  AND `retry_count` >= 5;

-- Existing non-terminal refunds become immediately eligible for reconciliation.
UPDATE `payment_refund`
SET `retry_count` = COALESCE(`retry_count`, 0),
    `next_retry_time` = COALESCE(`next_retry_time`, `update_time`, `create_time`, NOW())
WHERE `status` IN ('REFUNDING', 'UNKNOWN', 'FAILED')
  AND `next_retry_time` IS NULL;

-- 幂等：可重复执行。列与索引先探测再 ALTER；末尾回填带
-- next_retry_time IS NULL 守卫，二次执行不会覆盖已推进的重试时间。
