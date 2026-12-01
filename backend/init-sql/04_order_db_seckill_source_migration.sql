-- Add source identity and expiry fields required by seckill order materialization.
SET NAMES utf8mb4;
USE `order_db`;

SET @order_source_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'address_id'
);
SET @order_source_sql := IF(
    @order_source_column_exists = 0,
    'ALTER TABLE `orders` ADD COLUMN `address_id` BIGINT DEFAULT NULL COMMENT ''地址ID'' AFTER `remark`',
    'SELECT 1'
);
PREPARE order_source_stmt FROM @order_source_sql;
EXECUTE order_source_stmt;
DEALLOCATE PREPARE order_source_stmt;

SET @order_source_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'source_type'
);
SET @order_source_sql := IF(
    @order_source_column_exists = 0,
    'ALTER TABLE `orders` ADD COLUMN `source_type` VARCHAR(20) NOT NULL DEFAULT ''NORMAL'' COMMENT ''订单来源类型'' AFTER `address_id`',
    'SELECT 1'
);
PREPARE order_source_stmt FROM @order_source_sql;
EXECUTE order_source_stmt;
DEALLOCATE PREPARE order_source_stmt;

SET @order_source_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'source_no'
);
SET @order_source_sql := IF(
    @order_source_column_exists = 0,
    'ALTER TABLE `orders` ADD COLUMN `source_no` VARCHAR(50) DEFAULT NULL COMMENT ''来源业务单号'' AFTER `source_type`',
    'SELECT 1'
);
PREPARE order_source_stmt FROM @order_source_sql;
EXECUTE order_source_stmt;
DEALLOCATE PREPARE order_source_stmt;

SET @order_source_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'source_activity_id'
);
SET @order_source_sql := IF(
    @order_source_column_exists = 0,
    'ALTER TABLE `orders` ADD COLUMN `source_activity_id` BIGINT DEFAULT NULL COMMENT ''来源活动ID'' AFTER `source_no`',
    'SELECT 1'
);
PREPARE order_source_stmt FROM @order_source_sql;
EXECUTE order_source_stmt;
DEALLOCATE PREPARE order_source_stmt;

SET @order_source_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'expire_time'
);
SET @order_source_sql := IF(
    @order_source_column_exists = 0,
    'ALTER TABLE `orders` ADD COLUMN `expire_time` DATETIME DEFAULT NULL COMMENT ''支付过期时间'' AFTER `source_activity_id`',
    'SELECT 1'
);
PREPARE order_source_stmt FROM @order_source_sql;
EXECUTE order_source_stmt;
DEALLOCATE PREPARE order_source_stmt;

UPDATE `orders`
SET `source_type` = 'NORMAL'
WHERE `source_type` IS NULL OR TRIM(`source_type`) = '';

ALTER TABLE `orders`
    MODIFY COLUMN `source_type` VARCHAR(20) NOT NULL DEFAULT 'NORMAL' COMMENT '订单来源类型';

SET @order_source_duplicate_count := (
    SELECT COUNT(*)
    FROM (
        SELECT `source_type`, `source_no`
        FROM `orders`
        WHERE `source_no` IS NOT NULL
        GROUP BY `source_type`, `source_no`
        HAVING COUNT(*) > 1
    ) AS duplicate_order_sources
);
DROP PROCEDURE IF EXISTS `__order_source_duplicate_guard`;
CREATE PROCEDURE `__order_source_duplicate_guard`()
SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Duplicate non-null order source pairs block uk_order_source';

SET @order_source_sql := IF(
    @order_source_duplicate_count > 0,
    'CALL `__order_source_duplicate_guard`()',
    'SELECT 1'
);
PREPARE order_source_stmt FROM @order_source_sql;
EXECUTE order_source_stmt;
DEALLOCATE PREPARE order_source_stmt;
DROP PROCEDURE IF EXISTS `__order_source_duplicate_guard`;

SET @order_source_index_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND INDEX_NAME = 'uk_order_source'
);
SET @order_source_index_matches := (
    SELECT IF(
        COUNT(*) = 2
        AND SUM(CASE WHEN SEQ_IN_INDEX = 1 AND COLUMN_NAME = 'source_type' THEN 1 ELSE 0 END) = 1
        AND SUM(CASE WHEN SEQ_IN_INDEX = 2 AND COLUMN_NAME = 'source_no' THEN 1 ELSE 0 END) = 1
        AND MAX(NON_UNIQUE) = 0,
        1,
        0
    )
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND INDEX_NAME = 'uk_order_source'
);
SET @order_source_sql := IF(
    @order_source_index_exists > 0 AND @order_source_index_matches = 0,
    'ALTER TABLE `orders` DROP INDEX `uk_order_source`',
    'SELECT 1'
);
PREPARE order_source_stmt FROM @order_source_sql;
EXECUTE order_source_stmt;
DEALLOCATE PREPARE order_source_stmt;

SET @order_source_sql := IF(
    @order_source_index_matches = 0,
    'ALTER TABLE `orders` ADD UNIQUE INDEX `uk_order_source` (`source_type`, `source_no`)',
    'SELECT 1'
);
PREPARE order_source_stmt FROM @order_source_sql;
EXECUTE order_source_stmt;
DEALLOCATE PREPARE order_source_stmt;

CREATE TABLE IF NOT EXISTS `order_schema_migration` (
    `version`      VARCHAR(100) NOT NULL COMMENT '迁移版本',
    `applied_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '应用时间',
    PRIMARY KEY (`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单库迁移版本';

INSERT IGNORE INTO `order_schema_migration` (`version`)
VALUES ('2026-07-19-seckill-order-source-v1');