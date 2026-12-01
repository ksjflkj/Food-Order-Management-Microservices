-- 前置脚本：02_merchant_db.sql 或 02_merchant_settlement_migration.sql。
-- 结算/退款在账户锁内按订单当前读流水，避免扫描并锁定该商家的全部历史记录。
SET NAMES utf8mb4;
USE `merchant_db`;

SET @merchant_order_record_index_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'merchant_settlement_record'
      AND INDEX_NAME = 'idx_merchant_order_record'
);
SET @merchant_order_record_index_sql := IF(
    @merchant_order_record_index_exists = 0,
    'ALTER TABLE `merchant_settlement_record` ADD INDEX `idx_merchant_order_record` (`merchant_id`, `biz_type`, `biz_id`, `type`)',
    'SELECT 1'
);
PREPARE merchant_order_record_index_stmt FROM @merchant_order_record_index_sql;
EXECUTE merchant_order_record_index_stmt;
DEALLOCATE PREPARE merchant_order_record_index_stmt;

-- 幂等：可重复执行。
