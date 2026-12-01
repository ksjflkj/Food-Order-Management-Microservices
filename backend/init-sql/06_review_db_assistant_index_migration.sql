-- Support the merchant assistant's bounded recent-review query on existing databases.
SET NAMES utf8mb4;

USE `review_db`;

SET @assistant_idx_exists := (
    SELECT COUNT(*)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = 'review_db'
      AND TABLE_NAME = 'review'
      AND INDEX_NAME = 'idx_merchant_status_created_id'
);
SET @add_assistant_idx_sql := IF(@assistant_idx_exists = 0,
    'ALTER TABLE review ADD INDEX `idx_merchant_status_created_id` (`merchant_id`, `status`, `create_time`, `id`)',
    'DO 0');
PREPARE stmt FROM @add_assistant_idx_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- The composite index covers the old merchant_id-only access path.
SET @merchant_idx_exists := (
    SELECT COUNT(*)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = 'review_db'
      AND TABLE_NAME = 'review'
      AND INDEX_NAME = 'idx_merchant_id'
);
SET @drop_merchant_idx_sql := IF(@merchant_idx_exists > 0,
    'ALTER TABLE review DROP INDEX `idx_merchant_id`',
    'DO 0');
PREPARE stmt FROM @drop_merchant_idx_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
