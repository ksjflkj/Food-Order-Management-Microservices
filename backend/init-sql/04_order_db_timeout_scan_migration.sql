-- Bound overdue-order scans and provide covering access paths for existing order_db installs.
SET NAMES utf8mb4;

USE `order_db`;

SET @index_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'orders'
      AND INDEX_NAME = 'idx_status_expire_time_id'
);
SET @migration_sql := IF(@index_exists = 0,
    'ALTER TABLE `orders` ADD INDEX `idx_status_expire_time_id` (`status`, `expire_time`, `id`)',
    'SELECT 1');
PREPARE migration_stmt FROM @migration_sql;
EXECUTE migration_stmt;
DEALLOCATE PREPARE migration_stmt;

SET @index_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'orders'
      AND INDEX_NAME = 'idx_status_ready_time_id'
);
SET @migration_sql := IF(@index_exists = 0,
    'ALTER TABLE `orders` ADD INDEX `idx_status_ready_time_id` (`status`, `ready_time`, `id`)',
    'SELECT 1');
PREPARE migration_stmt FROM @migration_sql;
EXECUTE migration_stmt;
DEALLOCATE PREPARE migration_stmt;
