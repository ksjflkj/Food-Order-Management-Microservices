-- Upgrade an existing seckill database to the operations state model.
SET NAMES utf8mb4;
USE `seckill_db`;

SET @seckill_ops_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'submit_time'
);
SET @seckill_ops_sql := IF(
    @seckill_ops_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `submit_time` DATETIME DEFAULT NULL COMMENT ''提交审核时间'' AFTER `status`',
    'SELECT 1'
);
PREPARE seckill_ops_stmt FROM @seckill_ops_sql;
EXECUTE seckill_ops_stmt;
DEALLOCATE PREPARE seckill_ops_stmt;

SET @seckill_ops_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'reviewer_id'
);
SET @seckill_ops_sql := IF(
    @seckill_ops_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `reviewer_id` BIGINT DEFAULT NULL COMMENT ''审核人ID'' AFTER `submit_time`',
    'SELECT 1'
);
PREPARE seckill_ops_stmt FROM @seckill_ops_sql;
EXECUTE seckill_ops_stmt;
DEALLOCATE PREPARE seckill_ops_stmt;

SET @seckill_ops_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'review_time'
);
SET @seckill_ops_sql := IF(
    @seckill_ops_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `review_time` DATETIME DEFAULT NULL COMMENT ''审核时间'' AFTER `reviewer_id`',
    'SELECT 1'
);
PREPARE seckill_ops_stmt FROM @seckill_ops_sql;
EXECUTE seckill_ops_stmt;
DEALLOCATE PREPARE seckill_ops_stmt;

SET @seckill_ops_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'review_reason'
);
SET @seckill_ops_sql := IF(
    @seckill_ops_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `review_reason` VARCHAR(500) DEFAULT NULL COMMENT ''审核原因'' AFTER `review_time`',
    'SELECT 1'
);
PREPARE seckill_ops_stmt FROM @seckill_ops_sql;
EXECUTE seckill_ops_stmt;
DEALLOCATE PREPARE seckill_ops_stmt;

SET @seckill_ops_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'warmup_status'
);
SET @seckill_ops_sql := IF(
    @seckill_ops_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `warmup_status` VARCHAR(20) NOT NULL DEFAULT ''PENDING'' COMMENT ''预热状态：PENDING / SUCCESS / FAILED / MANUAL_REQUIRED'' AFTER `warmed_up`',
    'SELECT 1'
);
PREPARE seckill_ops_stmt FROM @seckill_ops_sql;
EXECUTE seckill_ops_stmt;
DEALLOCATE PREPARE seckill_ops_stmt;

SET @seckill_ops_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'warmup_retry_count'
);
SET @seckill_ops_sql := IF(
    @seckill_ops_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `warmup_retry_count` INT NOT NULL DEFAULT 0 COMMENT ''预热失败尝试次数（含首次）'' AFTER `warmup_status`',
    'SELECT 1'
);
PREPARE seckill_ops_stmt FROM @seckill_ops_sql;
EXECUTE seckill_ops_stmt;
DEALLOCATE PREPARE seckill_ops_stmt;

SET @seckill_ops_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'warmup_error'
);
SET @seckill_ops_sql := IF(
    @seckill_ops_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `warmup_error` VARCHAR(1000) DEFAULT NULL COMMENT ''最近一次预热错误'' AFTER `warmup_retry_count`',
    'SELECT 1'
);
PREPARE seckill_ops_stmt FROM @seckill_ops_sql;
EXECUTE seckill_ops_stmt;
DEALLOCATE PREPARE seckill_ops_stmt;

SET @seckill_ops_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'version'
);
SET @seckill_ops_sql := IF(
    @seckill_ops_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `version` INT NOT NULL DEFAULT 0 COMMENT ''乐观锁版本号'' AFTER `warmup_error`',
    'SELECT 1'
);
PREPARE seckill_ops_stmt FROM @seckill_ops_sql;
EXECUTE seckill_ops_stmt;
DEALLOCATE PREPARE seckill_ops_stmt;

ALTER TABLE `seckill_activity`
    MODIFY COLUMN `status` VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT '活动状态';

CREATE TABLE IF NOT EXISTS `seckill_activity_audit` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `activity_id`   BIGINT       NOT NULL COMMENT '秒杀活动ID',
    `action`        VARCHAR(30)  NOT NULL COMMENT '审计动作',
    `from_status`   VARCHAR(20)  DEFAULT NULL COMMENT '变更前状态',
    `to_status`     VARCHAR(20)  DEFAULT NULL COMMENT '变更后状态',
    `operator_id`   BIGINT       DEFAULT NULL COMMENT '操作人ID',
    `operator_role` VARCHAR(30)  DEFAULT NULL COMMENT '操作人角色',
    `reason`        VARCHAR(500) DEFAULT NULL COMMENT '操作原因',
    `create_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀活动审计表';

SET @seckill_ops_audit_index_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'seckill_activity_audit'
      AND INDEX_NAME = 'idx_activity_create_time'
);
SET @seckill_ops_sql := IF(
    @seckill_ops_audit_index_exists = 0,
    'ALTER TABLE `seckill_activity_audit` ADD INDEX `idx_activity_create_time` (`activity_id`, `create_time`)',
    'SELECT 1'
);
PREPARE seckill_ops_stmt FROM @seckill_ops_sql;
EXECUTE seckill_ops_stmt;
DEALLOCATE PREPARE seckill_ops_stmt;

CREATE TABLE IF NOT EXISTS `seckill_schema_migration` (
    `version`      VARCHAR(100) NOT NULL COMMENT '迁移版本',
    `applied_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '应用时间',
    PRIMARY KEY (`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀库迁移版本';

-- The legacy conversion and durable marker are committed together. If this transaction
-- is interrupted, both changes roll back and the next run safely retries the conversion.
START TRANSACTION;

SET @seckill_ops_v1_applied := (
    SELECT COUNT(*)
    FROM `seckill_schema_migration`
    WHERE `version` = '2026-07-12-seckill-operations-v1'
);

UPDATE `seckill_activity`
SET `status` = CASE
        WHEN `warmed_up` = 1
             AND CURRENT_TIMESTAMP >= `start_time`
             AND CURRENT_TIMESTAMP < `end_time` THEN 'RUNNING'
        WHEN `warmed_up` = 1
             AND CURRENT_TIMESTAMP < `start_time` THEN 'READY'
        ELSE 'DRAFT'
    END,
    `warmup_status` = CASE
        WHEN `warmed_up` = 1 THEN 'SUCCESS'
        ELSE 'PENDING'
    END
WHERE @seckill_ops_v1_applied = 0
  AND `status` IN ('PENDING', 'RUNNING', 'ENDED');

INSERT INTO `seckill_schema_migration` (`version`)
SELECT '2026-07-12-seckill-operations-v1'
FROM DUAL
WHERE @seckill_ops_v1_applied = 0;

COMMIT;

CREATE TABLE IF NOT EXISTS `seckill_termination_intent` (
    `id` BIGINT NOT NULL AUTO_INCREMENT, `activity_id` BIGINT NOT NULL, `request_version` INT NOT NULL,
    `operator_id` BIGINT NOT NULL, `reason` VARCHAR(500) NOT NULL,
    `status` VARCHAR(20) NOT NULL DEFAULT 'PENDING', `error` VARCHAR(500) DEFAULT NULL,
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`), UNIQUE KEY `uk_activity_version` (`activity_id`,`request_version`),
    KEY `idx_intent_status_update` (`status`,`update_time`,`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

SET @idx_warmup := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='seckill_activity' AND INDEX_NAME='idx_status_warmup_update');
SET @update_time_column := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='seckill_activity' AND COLUMN_NAME='update_time');
SET @seckill_ops_sql := IF(@idx_warmup=0 AND @update_time_column=1,'ALTER TABLE `seckill_activity` ADD INDEX `idx_status_warmup_update` (`status`,`warmup_status`,`update_time`,`id`)','SELECT 1');
PREPARE seckill_ops_stmt FROM @seckill_ops_sql; EXECUTE seckill_ops_stmt; DEALLOCATE PREPARE seckill_ops_stmt;
SET @idx_end := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='seckill_activity' AND INDEX_NAME='idx_status_end');
SET @seckill_ops_sql := IF(@idx_end=0,'ALTER TABLE `seckill_activity` ADD INDEX `idx_status_end` (`status`,`end_time`,`id`)','SELECT 1');
PREPARE seckill_ops_stmt FROM @seckill_ops_sql; EXECUTE seckill_ops_stmt; DEALLOCATE PREPARE seckill_ops_stmt;
