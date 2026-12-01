-- Migration: add a receiver-scoped index for notification pagination and deleting read rows.
-- The existing index does not include receiver_id, so a busy user/merchant can make
-- MySQL scan all rows for the receiver type before applying the receiver scope.
-- Idempotent: safe to execute more than once.

SET NAMES utf8mb4;
USE `notification_db`;

SET @notification_receiver_scope_index_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'notification'
      AND INDEX_NAME = 'idx_receiver_scope_status_time'
);
SET @notification_receiver_scope_index_sql := IF(
    @notification_receiver_scope_index_exists = 0,
    'ALTER TABLE `notification` ADD INDEX `idx_receiver_scope_status_time` (`receiver_type`, `receiver_id`, `status`, `create_time`)',
    'SELECT 1'
);
PREPARE _migration FROM @notification_receiver_scope_index_sql;
EXECUTE _migration;
DEALLOCATE PREPARE _migration;
