-- Allow one cancellation re-entry while preserving every seckill order as an audit fact.
SET NAMES utf8mb4;
USE `seckill_db`;

SET @column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order'
      AND COLUMN_NAME = 'activity_end_time'
);
SET @migration_sql := IF(
    @column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `activity_end_time` DATETIME DEFAULT NULL COMMENT ''抢购时固化的活动结束时间'' AFTER `activity_id`',
    'SELECT 1'
);
PREPARE migration_stmt FROM @migration_sql;
EXECUTE migration_stmt;
DEALLOCATE PREPARE migration_stmt;

UPDATE `seckill_order` so
JOIN `seckill_activity` sa ON sa.id = so.activity_id
SET so.activity_end_time = sa.end_time
WHERE so.activity_end_time IS NULL;

SET @column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order'
      AND COLUMN_NAME = 'release_reason'
);
SET @migration_sql := IF(
    @column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `release_reason` VARCHAR(50) DEFAULT NULL COMMENT ''库存释放业务原因'' AFTER `release_status`',
    'SELECT 1'
);
PREPARE migration_stmt FROM @migration_sql;
EXECUTE migration_stmt;
DEALLOCATE PREPARE migration_stmt;

SET @column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order'
      AND COLUMN_NAME = 'release_mode'
);
SET @migration_sql := IF(
    @column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `release_mode` VARCHAR(20) DEFAULT NULL COMMENT ''库存释放模式：REOPEN/PERMANENT'' AFTER `release_reason`',
    'SELECT 1'
);
PREPARE migration_stmt FROM @migration_sql;
EXECUTE migration_stmt;
DEALLOCATE PREPARE migration_stmt;

UPDATE `seckill_order`
SET release_reason = COALESCE(release_reason, 'LEGACY_RELEASE'),
    release_mode = COALESCE(release_mode, 'PERMANENT')
WHERE release_status <> 'NONE';

SET @unique_index_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order'
      AND INDEX_NAME = 'uk_activity_user'
);
SET @migration_sql := IF(
    @unique_index_exists > 0,
    'ALTER TABLE `seckill_order` DROP INDEX `uk_activity_user`',
    'SELECT 1'
);
PREPARE migration_stmt FROM @migration_sql;
EXECUTE migration_stmt;
DEALLOCATE PREPARE migration_stmt;

SET @index_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order'
      AND INDEX_NAME = 'idx_activity_user'
);
SET @migration_sql := IF(
    @index_exists = 0,
    'ALTER TABLE `seckill_order` ADD INDEX `idx_activity_user` (`activity_id`, `user_id`)',
    'SELECT 1'
);
PREPARE migration_stmt FROM @migration_sql;
EXECUTE migration_stmt;
DEALLOCATE PREPARE migration_stmt;

CREATE TABLE IF NOT EXISTS `seckill_schema_migration` (
    `version`      VARCHAR(100) NOT NULL COMMENT '迁移版本',
    `applied_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '应用时间',
    PRIMARY KEY (`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀库迁移版本';

INSERT IGNORE INTO `seckill_schema_migration` (`version`)
VALUES ('2026-08-02-seckill-cancellation-reopen-v1');
