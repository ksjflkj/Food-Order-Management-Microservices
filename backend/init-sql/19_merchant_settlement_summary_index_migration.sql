-- Bound the all-merchant settlement summary's date-range scan on existing merchant_db installs.
-- 前置脚本：02_merchant_db.sql 与 02_merchant_settlement_migration.sql（提供 merchant_settlement_record）。
SET NAMES utf8mb4;
USE `merchant_db`;

SET @merchant_settlement_summary_index_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'merchant_settlement_record'
      AND INDEX_NAME = 'idx_create_time'
);
SET @merchant_settlement_summary_index_sql := IF(
    @merchant_settlement_summary_index_exists = 0,
    'ALTER TABLE `merchant_settlement_record` ADD INDEX `idx_create_time` (`create_time`)',
    'SELECT 1'
);
PREPARE merchant_settlement_summary_index_stmt FROM @merchant_settlement_summary_index_sql;
EXECUTE merchant_settlement_summary_index_stmt;
DEALLOCATE PREPARE merchant_settlement_summary_index_stmt;

-- 幂等：可重复执行。索引存在性经 information_schema 探测后再决定是否 ALTER。
