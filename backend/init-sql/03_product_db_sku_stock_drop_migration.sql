-- Drop obsolete SKU stock column: dish.stock is now the single source of truth.
-- Idempotent: only drops when the column still exists. Safe on fresh installs
-- (baseline dish_sku has no stock column, so this is a no-op) and on existing
-- installs that applied 03_product_db_sku_migration.sql with a `stock` column.
SET NAMES utf8mb4;
USE `product_db`;

SET @dish_sku_stock_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'dish_sku' AND COLUMN_NAME = 'stock'
);
SET @dish_sku_stock_sql := IF(
    @dish_sku_stock_exists = 1,
    'ALTER TABLE `dish_sku` DROP COLUMN `stock`',
    'SELECT 1'
);
PREPARE dish_sku_stock_stmt FROM @dish_sku_stock_sql;
EXECUTE dish_sku_stock_stmt;
DEALLOCATE PREPARE dish_sku_stock_stmt;
