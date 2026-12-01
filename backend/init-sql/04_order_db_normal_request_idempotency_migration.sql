-- Persistent idempotency for ordinary order creation on existing order_db volumes.
-- Safe to run repeatedly. Duplicate source facts abort before a unique index is changed.
USE `order_db`;

SET @normal_request_fingerprint_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'orders'
      AND COLUMN_NAME = 'request_fingerprint'
);
SET @normal_request_sql := IF(
    @normal_request_fingerprint_exists = 0,
    'ALTER TABLE `orders` ADD COLUMN `request_fingerprint` VARCHAR(64) DEFAULT NULL COMMENT ''下单请求参数SHA-256指纹'' AFTER `source_no`',
    'SELECT 1'
);
PREPARE normal_request_stmt FROM @normal_request_sql;
EXECUTE normal_request_stmt;
DEALLOCATE PREPARE normal_request_stmt;

SET @normal_request_duplicate_count := (
    SELECT COUNT(*)
    FROM (
        SELECT `source_type`, `source_no`
        FROM `orders`
        WHERE `source_no` IS NOT NULL
        GROUP BY `source_type`, `source_no`
        HAVING COUNT(*) > 1
    ) AS duplicate_order_sources
);
DROP PROCEDURE IF EXISTS `__normal_request_duplicate_guard`;
CREATE PROCEDURE `__normal_request_duplicate_guard`()
SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Duplicate non-null order source pairs block ordinary order idempotency';

SET @normal_request_sql := IF(
    @normal_request_duplicate_count > 0,
    'CALL `__normal_request_duplicate_guard`()',
    'SELECT 1'
);
PREPARE normal_request_stmt FROM @normal_request_sql;
EXECUTE normal_request_stmt;
DEALLOCATE PREPARE normal_request_stmt;
DROP PROCEDURE IF EXISTS `__normal_request_duplicate_guard`;

SET @normal_request_source_index_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'orders'
      AND INDEX_NAME = 'uk_order_source'
);
SET @normal_request_source_index_matches := (
    SELECT IF(
        COUNT(*) = 2
        AND SUM(CASE WHEN SEQ_IN_INDEX = 1 AND COLUMN_NAME = 'source_type' THEN 1 ELSE 0 END) = 1
        AND SUM(CASE WHEN SEQ_IN_INDEX = 2 AND COLUMN_NAME = 'source_no' THEN 1 ELSE 0 END) = 1
        AND MAX(NON_UNIQUE) = 0,
        1,
        0
    )
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'orders'
      AND INDEX_NAME = 'uk_order_source'
);
SET @normal_request_sql := IF(
    @normal_request_source_index_exists > 0 AND @normal_request_source_index_matches = 0,
    'ALTER TABLE `orders` DROP INDEX `uk_order_source`',
    'SELECT 1'
);
PREPARE normal_request_stmt FROM @normal_request_sql;
EXECUTE normal_request_stmt;
DEALLOCATE PREPARE normal_request_stmt;

SET @normal_request_sql := IF(
    @normal_request_source_index_matches = 0,
    'ALTER TABLE `orders` ADD UNIQUE INDEX `uk_order_source` (`source_type`, `source_no`)',
    'SELECT 1'
);
PREPARE normal_request_stmt FROM @normal_request_sql;
EXECUTE normal_request_stmt;
DEALLOCATE PREPARE normal_request_stmt;

CREATE TABLE IF NOT EXISTS `order_schema_migration` (
    `version`      VARCHAR(100) NOT NULL COMMENT '迁移版本',
    `applied_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '应用时间',
    PRIMARY KEY (`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单库迁移版本';

INSERT IGNORE INTO `order_schema_migration` (`version`)
VALUES ('2026-08-17-normal-order-request-idempotency-v1');
