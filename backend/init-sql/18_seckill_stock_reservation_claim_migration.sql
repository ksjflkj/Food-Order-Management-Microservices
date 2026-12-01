-- Add PROCESSING claim-token/lease columns to seckill_activity for stock reservation fencing.
-- 前置脚本：14_seckill_db.sql 与 15_seckill_operations_migration.sql（提供 seckill_activity）。
CREATE DATABASE IF NOT EXISTS seckill_db DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE seckill_db;

SET @seckill_claim_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity'
      AND COLUMN_NAME = 'stock_reservation_claim_token'
);
SET @seckill_claim_column_incompatible := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity'
      AND COLUMN_NAME = 'stock_reservation_claim_token'
      AND (DATA_TYPE <> 'varchar' OR CHARACTER_MAXIMUM_LENGTH <> 64
           OR IS_NULLABLE <> 'YES' OR COLUMN_DEFAULT IS NOT NULL
           OR COALESCE(EXTRA, '') <> '')
);
SET @seckill_claim_sql := IF(
    @seckill_claim_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `stock_reservation_claim_token` VARCHAR(64) DEFAULT NULL COMMENT ''商品库存预占处理令牌'' AFTER `stock_reservation_next_retry_time`',
    IF(
        @seckill_claim_column_incompatible > 0,
        'ALTER TABLE `seckill_activity` MODIFY COLUMN `stock_reservation_claim_token` VARCHAR(64) DEFAULT NULL COMMENT ''商品库存预占处理令牌'' AFTER `stock_reservation_next_retry_time`',
        'SELECT 1'
    )
);
PREPARE seckill_claim_stmt FROM @seckill_claim_sql;
EXECUTE seckill_claim_stmt;
DEALLOCATE PREPARE seckill_claim_stmt;

SET @seckill_claim_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity'
      AND COLUMN_NAME = 'stock_reservation_claim_until'
);
SET @seckill_claim_column_incompatible := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity'
      AND COLUMN_NAME = 'stock_reservation_claim_until'
      AND (DATA_TYPE <> 'datetime' OR IS_NULLABLE <> 'YES'
           OR COLUMN_DEFAULT IS NOT NULL OR COALESCE(EXTRA, '') <> '')
);
SET @seckill_claim_sql := IF(
    @seckill_claim_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `stock_reservation_claim_until` DATETIME DEFAULT NULL COMMENT ''商品库存预占处理租约截止时间'' AFTER `stock_reservation_claim_token`',
    IF(
        @seckill_claim_column_incompatible > 0,
        'ALTER TABLE `seckill_activity` MODIFY COLUMN `stock_reservation_claim_until` DATETIME DEFAULT NULL COMMENT ''商品库存预占处理租约截止时间'' AFTER `stock_reservation_claim_token`',
        'SELECT 1'
    )
);
PREPARE seckill_claim_stmt FROM @seckill_claim_sql;
EXECUTE seckill_claim_stmt;
DEALLOCATE PREPARE seckill_claim_stmt;

SET @seckill_claim_index_definition := (
    SELECT CONCAT(
        GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX SEPARATOR ','),
        ':', MIN(NON_UNIQUE)
    ) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity'
      AND INDEX_NAME = 'idx_stock_reservation_retry'
);
SET @seckill_claim_sql := CASE
    WHEN @seckill_claim_index_definition IS NULL THEN
        'ALTER TABLE `seckill_activity` ADD INDEX `idx_stock_reservation_retry` (`status`, `stock_reservation_status`, `stock_reservation_next_retry_time`, `id`)'
    WHEN @seckill_claim_index_definition <>
         'status,stock_reservation_status,stock_reservation_next_retry_time,id:1' THEN
        'ALTER TABLE `seckill_activity` DROP INDEX `idx_stock_reservation_retry`, ADD INDEX `idx_stock_reservation_retry` (`status`, `stock_reservation_status`, `stock_reservation_next_retry_time`, `id`)'
    ELSE 'SELECT 1'
END;
PREPARE seckill_claim_stmt FROM @seckill_claim_sql;
EXECUTE seckill_claim_stmt;
DEALLOCATE PREPARE seckill_claim_stmt;

SET @seckill_claim_index_definition := (
    SELECT CONCAT(
        GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX SEPARATOR ','),
        ':', MIN(NON_UNIQUE)
    ) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity'
      AND INDEX_NAME = 'idx_stock_reservation_claim'
);
SET @seckill_claim_sql := CASE
    WHEN @seckill_claim_index_definition IS NULL THEN
        'ALTER TABLE `seckill_activity` ADD INDEX `idx_stock_reservation_claim` (`status`, `stock_reservation_status`, `stock_reservation_claim_until`, `id`)'
    WHEN @seckill_claim_index_definition <>
         'status,stock_reservation_status,stock_reservation_claim_until,id:1' THEN
        'ALTER TABLE `seckill_activity` DROP INDEX `idx_stock_reservation_claim`, ADD INDEX `idx_stock_reservation_claim` (`status`, `stock_reservation_status`, `stock_reservation_claim_until`, `id`)'
    ELSE 'SELECT 1'
END;
PREPARE seckill_claim_stmt FROM @seckill_claim_sql;
EXECUTE seckill_claim_stmt;
DEALLOCATE PREPARE seckill_claim_stmt;

CREATE TABLE IF NOT EXISTS `seckill_schema_migration` (
    `version`      VARCHAR(100) NOT NULL COMMENT '迁移版本',
    `applied_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '应用时间',
    PRIMARY KEY (`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀库迁移版本';

INSERT IGNORE INTO `seckill_schema_migration` (`version`)
VALUES ('2026-08-23-seckill-stock-reservation-claim-v1');

-- 幂等：可重复执行。列存在性经 information_schema 探测；版本表用
-- CREATE TABLE IF NOT EXISTS + INSERT IGNORE，重复执行不会报主键冲突。
