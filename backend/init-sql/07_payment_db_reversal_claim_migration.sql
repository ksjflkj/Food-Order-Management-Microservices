-- Prerequisite: 07_payment_db.sql or 07_payment_db_reversal_task_migration.sql.
-- Apply before starting payment-service with reversal claim fencing.
-- Drain/stop old payment JVMs before rollout: old code does not enforce this token.
SET NAMES utf8mb4;
USE `payment_db`;

SET @col_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payment_reversal_task' AND COLUMN_NAME = 'claim_token');
SET @stmt = IF(@col_exists = 0,
    'ALTER TABLE `payment_reversal_task` ADD COLUMN `claim_token` VARCHAR(64) DEFAULT NULL COMMENT ''Reversal claim ownership token'' AFTER `last_error`',
    'SELECT 1');
PREPARE _migration FROM @stmt;
EXECUTE _migration;
DEALLOCATE PREPARE _migration;
