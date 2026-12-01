-- Add the controlled replay state machine and immutable operator audit trail.
-- Prerequisite: 20_seckill_dlq_isolation_migration.sql.
CREATE DATABASE IF NOT EXISTS seckill_db DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE seckill_db;

SET @dlq_replay_sql := IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES
     WHERE TABLE_SCHEMA=DATABASE()
       AND TABLE_NAME='seckill_dlq_isolation_message') = 0,
    'CREATE TABLE `seckill_dlq_isolation_message` (
        `id` BIGINT NOT NULL AUTO_INCREMENT,
        `broker_message_id` VARCHAR(128) NOT NULL,
        `origin_message_id` VARCHAR(128) DEFAULT NULL,
        `origin_topic` VARCHAR(255) DEFAULT NULL,
        `seckill_no` VARCHAR(50) DEFAULT NULL,
        `activity_id` BIGINT DEFAULT NULL,
        `broker_name` VARCHAR(128) DEFAULT NULL,
        `queue_id` INT NOT NULL,
        `queue_offset` BIGINT NOT NULL,
        `reconsume_times` INT NOT NULL,
        `payload` MEDIUMBLOB NOT NULL,
        `status` VARCHAR(20) NOT NULL,
        `store_time` DATETIME NOT NULL,
        `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
        PRIMARY KEY (`id`),
        UNIQUE KEY `uk_dlq_broker_message_id` (`broker_message_id`),
        KEY `idx_dlq_status_store` (`status`, `store_time`, `id`),
        KEY `idx_dlq_seckill_no` (`seckill_no`, `id`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci',
    'SELECT 1'
);
PREPARE dlq_replay_stmt FROM @dlq_replay_sql;
EXECUTE dlq_replay_stmt;
DEALLOCATE PREPARE dlq_replay_stmt;

SET @dlq_replay_sql := IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='seckill_dlq_isolation_message'
       AND COLUMN_NAME='replay_batch_id') = 0,
    'ALTER TABLE `seckill_dlq_isolation_message` ADD COLUMN `replay_batch_id` VARCHAR(64) DEFAULT NULL COMMENT ''回放批次ID'' AFTER `status`',
    'SELECT 1'
);
PREPARE dlq_replay_stmt FROM @dlq_replay_sql;
EXECUTE dlq_replay_stmt;
DEALLOCATE PREPARE dlq_replay_stmt;

SET @dlq_replay_sql := IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='seckill_dlq_isolation_message'
       AND COLUMN_NAME='replay_operator_id') = 0,
    'ALTER TABLE `seckill_dlq_isolation_message` ADD COLUMN `replay_operator_id` BIGINT DEFAULT NULL COMMENT ''回放操作者ID'' AFTER `replay_batch_id`',
    'SELECT 1'
);
PREPARE dlq_replay_stmt FROM @dlq_replay_sql;
EXECUTE dlq_replay_stmt;
DEALLOCATE PREPARE dlq_replay_stmt;

SET @dlq_replay_sql := IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='seckill_dlq_isolation_message'
       AND COLUMN_NAME='replay_reason') = 0,
    'ALTER TABLE `seckill_dlq_isolation_message` ADD COLUMN `replay_reason` VARCHAR(500) DEFAULT NULL COMMENT ''回放原因'' AFTER `replay_operator_id`',
    'SELECT 1'
);
PREPARE dlq_replay_stmt FROM @dlq_replay_sql;
EXECUTE dlq_replay_stmt;
DEALLOCATE PREPARE dlq_replay_stmt;

SET @dlq_replay_sql := IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='seckill_dlq_isolation_message'
       AND COLUMN_NAME='replay_error') = 0,
    'ALTER TABLE `seckill_dlq_isolation_message` ADD COLUMN `replay_error` VARCHAR(500) DEFAULT NULL COMMENT ''回放错误'' AFTER `replay_reason`',
    'SELECT 1'
);
PREPARE dlq_replay_stmt FROM @dlq_replay_sql;
EXECUTE dlq_replay_stmt;
DEALLOCATE PREPARE dlq_replay_stmt;

SET @dlq_replay_index := (
    SELECT GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX SEPARATOR ',')
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='seckill_dlq_isolation_message'
      AND INDEX_NAME='idx_dlq_replay_batch'
);
SET @dlq_replay_sql := CASE
    WHEN @dlq_replay_index IS NULL THEN
        'ALTER TABLE `seckill_dlq_isolation_message` ADD INDEX `idx_dlq_replay_batch` (`replay_batch_id`, `id`)'
    WHEN @dlq_replay_index <> 'replay_batch_id,id' THEN
        'ALTER TABLE `seckill_dlq_isolation_message` DROP INDEX `idx_dlq_replay_batch`, ADD INDEX `idx_dlq_replay_batch` (`replay_batch_id`, `id`)'
    ELSE 'SELECT 1'
END;
PREPARE dlq_replay_stmt FROM @dlq_replay_sql;
EXECUTE dlq_replay_stmt;
DEALLOCATE PREPARE dlq_replay_stmt;

CREATE TABLE IF NOT EXISTS `seckill_dlq_replay_audit` (
    `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `batch_id`        VARCHAR(64)  NOT NULL COMMENT '回放批次ID',
    `ticket_no`       VARCHAR(100) NOT NULL COMMENT '审计/变更单号',
    `operator_id`     BIGINT       NOT NULL COMMENT '操作者ID',
    `reason`          VARCHAR(500) NOT NULL COMMENT '回放原因',
    `requested_count` INT          NOT NULL COMMENT '请求回放数量',
    `replayed_count`  INT          NOT NULL DEFAULT 0 COMMENT '成功数量',
    `failed_count`    INT          NOT NULL DEFAULT 0 COMMENT '失败数量',
    `status`          VARCHAR(20)  NOT NULL COMMENT 'PROCESSING / COMPLETED / PARTIAL_FAILED / FAILED',
    `error`           VARCHAR(500) DEFAULT NULL COMMENT '批次首个错误',
    `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `finish_time`     DATETIME     DEFAULT NULL,
    `update_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_dlq_replay_batch` (`batch_id`),
    KEY `idx_dlq_replay_ticket` (`ticket_no`, `id`),
    KEY `idx_dlq_replay_status_time` (`status`, `create_time`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀二级DLQ回放审计';

CREATE TABLE IF NOT EXISTS `seckill_schema_migration` (
    `version`      VARCHAR(100) NOT NULL COMMENT '迁移版本',
    `applied_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '应用时间',
    PRIMARY KEY (`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀库迁移版本';

INSERT IGNORE INTO `seckill_schema_migration` (`version`)
VALUES ('2026-08-27-seckill-dlq-replay-v1');
