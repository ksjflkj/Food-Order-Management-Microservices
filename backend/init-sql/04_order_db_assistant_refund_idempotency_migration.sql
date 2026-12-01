-- Add persistent idempotency for user refund applications on existing order_db installations.
SET NAMES utf8mb4;
USE `order_db`;

SET @column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'refund_request_no'
);
SET @migration_sql := IF(@column_exists = 0,
    'ALTER TABLE `orders` ADD COLUMN `refund_request_no` VARCHAR(64) DEFAULT NULL COMMENT ''退款申请幂等请求号'' AFTER `refund_reason`',
    'SELECT 1');
PREPARE migration_stmt FROM @migration_sql; EXECUTE migration_stmt; DEALLOCATE PREPARE migration_stmt;

SET @index_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND INDEX_NAME = 'uk_refund_request_no'
);
SET @migration_sql := IF(@index_exists = 0,
    'ALTER TABLE `orders` ADD UNIQUE INDEX `uk_refund_request_no` (`refund_request_no`)',
    'SELECT 1');
PREPARE migration_stmt FROM @migration_sql; EXECUTE migration_stmt; DEALLOCATE PREPARE migration_stmt;

CREATE TABLE IF NOT EXISTS `order_schema_migration` (
    `version`      VARCHAR(100) NOT NULL COMMENT '迁移版本',
    `applied_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '应用时间',
    PRIMARY KEY (`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单库迁移版本';
INSERT IGNORE INTO `order_schema_migration` (`version`)
VALUES ('2026-08-07-assistant-refund-idempotency-v1');
