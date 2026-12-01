-- Add SKU snapshot columns for existing order_db.
-- Idempotent: each column/index is added only when absent. Safe on fresh installs
-- (baseline 04_order_db.sql already defines these, so every step is a no-op) and on
-- existing installs created before the SKU snapshot model.
SET NAMES utf8mb4;
USE `order_db`;

SET @cart_sku_id_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cart' AND COLUMN_NAME = 'sku_id'
);
SET @order_sku_sql := IF(
    @cart_sku_id_exists = 0,
    'ALTER TABLE `cart` ADD COLUMN `sku_id` BIGINT DEFAULT NULL COMMENT ''SKU ID'' AFTER `dish_id`',
    'SELECT 1'
);
PREPARE order_sku_stmt FROM @order_sku_sql;
EXECUTE order_sku_stmt;
DEALLOCATE PREPARE order_sku_stmt;

SET @order_item_sku_id_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'order_item' AND COLUMN_NAME = 'sku_id'
);
SET @order_sku_sql := IF(
    @order_item_sku_id_exists = 0,
    'ALTER TABLE `order_item` ADD COLUMN `sku_id` BIGINT DEFAULT NULL COMMENT ''SKU ID'' AFTER `dish_id`',
    'SELECT 1'
);
PREPARE order_sku_stmt FROM @order_sku_sql;
EXECUTE order_sku_stmt;
DEALLOCATE PREPARE order_sku_stmt;

SET @order_item_sku_name_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'order_item' AND COLUMN_NAME = 'sku_name'
);
SET @order_sku_sql := IF(
    @order_item_sku_name_exists = 0,
    'ALTER TABLE `order_item` ADD COLUMN `sku_name` VARCHAR(255) DEFAULT NULL COMMENT ''SKU名称（快照）'' AFTER `dish_image`',
    'SELECT 1'
);
PREPARE order_sku_stmt FROM @order_sku_sql;
EXECUTE order_sku_stmt;
DEALLOCATE PREPARE order_sku_stmt;

SET @order_item_spec_key_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'order_item' AND COLUMN_NAME = 'spec_key'
);
SET @order_sku_sql := IF(
    @order_item_spec_key_exists = 0,
    'ALTER TABLE `order_item` ADD COLUMN `spec_key` VARCHAR(220) DEFAULT NULL COMMENT ''菜品规格唯一键'' AFTER `dish_tags`',
    'SELECT 1'
);
PREPARE order_sku_stmt FROM @order_sku_sql;
EXECUTE order_sku_stmt;
DEALLOCATE PREPARE order_sku_stmt;

SET @order_item_sku_idx_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'order_item' AND INDEX_NAME = 'idx_sku_id'
);
SET @order_sku_sql := IF(
    @order_item_sku_idx_exists = 0,
    'ALTER TABLE `order_item` ADD KEY `idx_sku_id` (`sku_id`)',
    'SELECT 1'
);
PREPARE order_sku_stmt FROM @order_sku_sql;
EXECUTE order_sku_stmt;
DEALLOCATE PREPARE order_sku_stmt;
