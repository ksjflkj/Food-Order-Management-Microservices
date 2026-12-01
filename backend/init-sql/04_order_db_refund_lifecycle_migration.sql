-- Split order fulfillment and refund state for existing order_db installations.
SET NAMES utf8mb4;
USE `order_db`;

SELECT `status`, COUNT(*) AS `row_count`
FROM `orders`
GROUP BY `status`
ORDER BY `status`;
SELECT COUNT(*) AS `orders_before` FROM `orders`;

SET @column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'refund_status'
);
SET @migration_sql := IF(@column_exists = 0,
    'ALTER TABLE `orders` ADD COLUMN `refund_status` VARCHAR(30) NOT NULL DEFAULT ''NONE'' COMMENT ''退款状态：NONE/PENDING/REJECTED/ARBITRATING/PROCESSING/REFUNDED'' AFTER `status`',
    'SELECT 1');
PREPARE migration_stmt FROM @migration_sql; EXECUTE migration_stmt; DEALLOCATE PREPARE migration_stmt;

SET @column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'refund_origin_status'
);
SET @migration_sql := IF(@column_exists = 0,
    'ALTER TABLE `orders` ADD COLUMN `refund_origin_status` VARCHAR(30) DEFAULT NULL COMMENT ''发起退款时的履约状态快照'' AFTER `refund_status`',
    'SELECT 1');
PREPARE migration_stmt FROM @migration_sql; EXECUTE migration_stmt; DEALLOCATE PREPARE migration_stmt;

SET @column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'ready_time'
);
SET @migration_sql := IF(@column_exists = 0,
    'ALTER TABLE `orders` ADD COLUMN `ready_time` DATETIME DEFAULT NULL COMMENT ''商家完成出餐时间'' AFTER `refund_time`',
    'SELECT 1');
PREPARE migration_stmt FROM @migration_sql; EXECUTE migration_stmt; DEALLOCATE PREPARE migration_stmt;

SET @column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'completed_time'
);
SET @migration_sql := IF(@column_exists = 0,
    'ALTER TABLE `orders` ADD COLUMN `completed_time` DATETIME DEFAULT NULL COMMENT ''订单完成时间'' AFTER `received_time`',
    'SELECT 1');
PREPARE migration_stmt FROM @migration_sql; EXECUTE migration_stmt; DEALLOCATE PREPARE migration_stmt;

UPDATE `orders`
SET `completed_time` = CASE
        WHEN `status` IN ('RECEIVED', 'COMPLETED')
            OR (`status` IN ('REFUND_PENDING', 'REFUND_REJECTED', 'REFUND_ARBITRATING') AND `received_time` IS NOT NULL)
            THEN COALESCE(`completed_time`, `received_time`, `update_time`)
        ELSE `completed_time`
    END,
    `refund_origin_status` = CASE
        WHEN `refund_origin_status` IS NOT NULL THEN `refund_origin_status`
        WHEN `status` IN ('REFUND_PENDING', 'REFUND_REJECTED', 'REFUND_ARBITRATING', 'REFUNDED')
            THEN IF(`received_time` IS NULL, 'ACCEPTED', 'COMPLETED')
        ELSE NULL
    END,
    `refund_status` = CASE
        WHEN `status` = 'REFUND_PENDING' THEN 'PENDING'
        WHEN `status` = 'REFUND_REJECTED' THEN 'REJECTED'
        WHEN `status` = 'REFUND_ARBITRATING' THEN 'ARBITRATING'
        WHEN `status` = 'REFUNDED' THEN 'REFUNDED'
        WHEN `refund_status` IS NULL OR TRIM(`refund_status`) = '' THEN 'NONE'
        ELSE `refund_status`
    END,
    `status` = CASE
        WHEN `status` = 'RECEIVED' THEN 'COMPLETED'
        WHEN `status` IN ('REFUND_PENDING', 'REFUND_REJECTED', 'REFUND_ARBITRATING')
            THEN IF(`received_time` IS NULL, 'ACCEPTED', 'COMPLETED')
        ELSE `status`
    END;

SET @index_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND INDEX_NAME = 'idx_refund_status'
);
SET @migration_sql := IF(@index_exists = 0,
    'ALTER TABLE `orders` ADD INDEX `idx_refund_status` (`refund_status`)', 'SELECT 1');
PREPARE migration_stmt FROM @migration_sql; EXECUTE migration_stmt; DEALLOCATE PREPARE migration_stmt;

SET @index_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND INDEX_NAME = 'idx_status_ready_time'
);
SET @migration_sql := IF(@index_exists = 0,
    'ALTER TABLE `orders` ADD INDEX `idx_status_ready_time` (`status`, `ready_time`)', 'SELECT 1');
PREPARE migration_stmt FROM @migration_sql; EXECUTE migration_stmt; DEALLOCATE PREPARE migration_stmt;

CREATE TABLE IF NOT EXISTS `order_schema_migration` (
    `version`      VARCHAR(100) NOT NULL COMMENT '迁移版本',
    `applied_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '应用时间',
    PRIMARY KEY (`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单库迁移版本';
INSERT IGNORE INTO `order_schema_migration` (`version`)
VALUES ('2026-08-02-order-refund-lifecycle-v1');

SELECT `status`, `refund_status`, COUNT(*) AS `row_count`
FROM `orders`
GROUP BY `status`, `refund_status`
ORDER BY `status`, `refund_status`;
SELECT COUNT(*) AS `orders_after` FROM `orders`;
SELECT COUNT(*) AS `unknown_state_count`
FROM `orders`
WHERE `status` NOT IN ('PENDING_PAYMENT', 'PAID', 'ACCEPTED', 'READY_FOR_RECEIPT', 'COMPLETED', 'CANCELLED', 'REFUNDED')
   OR `refund_status` NOT IN ('NONE', 'PENDING', 'REJECTED', 'ARBITRATING', 'PROCESSING', 'REFUNDED');
