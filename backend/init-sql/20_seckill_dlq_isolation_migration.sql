-- Persist the second-level seckill DLQ before any controlled replay is allowed.
CREATE DATABASE IF NOT EXISTS seckill_db DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE seckill_db;

CREATE TABLE IF NOT EXISTS `seckill_dlq_isolation_message` (
    `id`                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `broker_message_id` VARCHAR(128) NOT NULL COMMENT '二级 DLQ Broker 消息ID',
    `origin_message_id` VARCHAR(128) DEFAULT NULL COMMENT '原始消息ID',
    `origin_topic`      VARCHAR(255) DEFAULT NULL COMMENT '原始 Topic',
    `seckill_no`        VARCHAR(50)  DEFAULT NULL COMMENT '秒杀幂等键',
    `activity_id`       BIGINT       DEFAULT NULL COMMENT '活动ID',
    `broker_name`       VARCHAR(128) DEFAULT NULL COMMENT 'Broker 名称',
    `queue_id`          INT          NOT NULL COMMENT '队列ID',
    `queue_offset`      BIGINT       NOT NULL COMMENT '队列偏移',
    `reconsume_times`   INT          NOT NULL COMMENT '累计重试次数',
    `payload`           MEDIUMBLOB   NOT NULL COMMENT '原始消息体，用于受控回放',
    `status`            VARCHAR(20)  NOT NULL COMMENT 'PENDING / QUARANTINED / REPLAYED',
    `store_time`        DATETIME     NOT NULL COMMENT 'Broker 存储时间',
    `create_time`       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '隔离时间',
    `update_time`       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_dlq_broker_message_id` (`broker_message_id`),
    KEY `idx_dlq_status_store` (`status`, `store_time`, `id`),
    KEY `idx_dlq_seckill_no` (`seckill_no`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀二级DLQ隔离消息';

CREATE TABLE IF NOT EXISTS `seckill_schema_migration` (
    `version`      VARCHAR(100) NOT NULL COMMENT '迁移版本',
    `applied_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '应用时间',
    PRIMARY KEY (`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀库迁移版本';

INSERT IGNORE INTO `seckill_schema_migration` (`version`)
VALUES ('2026-08-27-seckill-dlq-isolation-v1');
