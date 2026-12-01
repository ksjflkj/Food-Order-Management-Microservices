-- Migration for existing order_db.cart tables created before spec-level cart items.
-- Idempotent: each step runs only when needed. Safe on fresh installs (baseline
-- 04_order_db.sql already defines `spec_key` and `uk_user_dish_spec`, and the legacy
-- `uk_user_dish` index does not exist, so every step is a no-op) and on existing installs.
SET NAMES utf8mb4;
USE `order_db`;

-- 1. Add spec_key when absent. Remember whether it was just added so the backfill
--    only touches rows on a genuine legacy upgrade.
SET @cart_spec_key_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cart' AND COLUMN_NAME = 'spec_key'
);
SET @cart_spec_sql := IF(
    @cart_spec_key_exists = 0,
    'ALTER TABLE `cart` ADD COLUMN `spec_key` VARCHAR(220) NOT NULL DEFAULT ''__default__'' COMMENT ''菜品规格唯一键'' AFTER `dish_tags`',
    'SELECT 1'
);
PREPARE cart_spec_stmt FROM @cart_spec_sql;
EXECUTE cart_spec_stmt;
DEALLOCATE PREPARE cart_spec_stmt;

-- 2. Backfill spec_key from dish_tags only when the column was just created.
SET @cart_spec_backfill_sql := IF(
    @cart_spec_key_exists = 0,
    'UPDATE `cart` SET `spec_key` = CASE WHEN `dish_tags` IS NULL OR TRIM(`dish_tags`) = '''' THEN ''__default__'' ELSE TRIM(`dish_tags`) END',
    'SELECT 1'
);
PREPARE cart_spec_stmt FROM @cart_spec_backfill_sql;
EXECUTE cart_spec_stmt;
DEALLOCATE PREPARE cart_spec_stmt;

-- 3. Drop the legacy uk_user_dish index only if it still exists.
SET @cart_legacy_uk_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cart' AND INDEX_NAME = 'uk_user_dish'
);
SET @cart_spec_sql := IF(
    @cart_legacy_uk_exists > 0,
    'ALTER TABLE `cart` DROP INDEX `uk_user_dish`',
    'SELECT 1'
);
PREPARE cart_spec_stmt FROM @cart_spec_sql;
EXECUTE cart_spec_stmt;
DEALLOCATE PREPARE cart_spec_stmt;

-- 4. Add the spec-aware unique index when absent.
SET @cart_spec_uk_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cart' AND INDEX_NAME = 'uk_user_dish_spec'
);
SET @cart_spec_sql := IF(
    @cart_spec_uk_exists = 0,
    'ALTER TABLE `cart` ADD UNIQUE KEY `uk_user_dish_spec` (`user_id`, `dish_id`, `spec_key`)',
    'SELECT 1'
);
PREPARE cart_spec_stmt FROM @cart_spec_sql;
EXECUTE cart_spec_stmt;
DEALLOCATE PREPARE cart_spec_stmt;
