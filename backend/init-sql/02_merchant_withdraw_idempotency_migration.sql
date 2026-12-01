-- Add persistent idempotency for merchant withdrawal applications on existing installations.
SET NAMES utf8mb4;
USE `merchant_db`;

SET @withdraw_request_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'merchant_withdraw'
      AND COLUMN_NAME = 'request_no'
);
SET @withdraw_request_sql := IF(
    @withdraw_request_column_exists = 0,
    'ALTER TABLE `merchant_withdraw` ADD COLUMN `request_no` VARCHAR(80) DEFAULT NULL COMMENT ''提现幂等请求号'' AFTER `merchant_id`',
    'SELECT 1'
);
PREPARE withdraw_request_stmt FROM @withdraw_request_sql;
EXECUTE withdraw_request_stmt;
DEALLOCATE PREPARE withdraw_request_stmt;

UPDATE `merchant_withdraw`
SET `request_no` = CONCAT('LEGACY_WITHDRAW_', `id`)
WHERE `request_no` IS NULL OR `request_no` = '';

SET @withdraw_request_nullable := (
    SELECT IS_NULLABLE FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'merchant_withdraw'
      AND COLUMN_NAME = 'request_no'
);
SET @withdraw_request_sql := IF(
    @withdraw_request_nullable = 'YES',
    'ALTER TABLE `merchant_withdraw` MODIFY COLUMN `request_no` VARCHAR(80) NOT NULL COMMENT ''提现幂等请求号''',
    'SELECT 1'
);
PREPARE withdraw_request_stmt FROM @withdraw_request_sql;
EXECUTE withdraw_request_stmt;
DEALLOCATE PREPARE withdraw_request_stmt;

SET @withdraw_request_index_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'merchant_withdraw'
      AND INDEX_NAME = 'uk_merchant_withdraw_request'
);
SET @withdraw_request_sql := IF(
    @withdraw_request_index_exists = 0,
    'ALTER TABLE `merchant_withdraw` ADD UNIQUE INDEX `uk_merchant_withdraw_request` (`merchant_id`, `request_no`)',
    'SELECT 1'
);
PREPARE withdraw_request_stmt FROM @withdraw_request_sql;
EXECUTE withdraw_request_stmt;
DEALLOCATE PREPARE withdraw_request_stmt;

CREATE TABLE IF NOT EXISTS `merchant_schema_migration` (
    `version`      VARCHAR(100) NOT NULL COMMENT '迁移版本',
    `applied_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '应用时间',
    PRIMARY KEY (`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商户库迁移版本';

INSERT IGNORE INTO `merchant_schema_migration` (`version`)
VALUES ('2026-08-17-merchant-withdraw-idempotency-v1');
