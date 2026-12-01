-- Add order event outbox table for existing order_db.
SET NAMES utf8mb4;

USE `order_db`;

CREATE TABLE IF NOT EXISTS `order_event_outbox` (
    `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `event_id`        VARCHAR(80)  NOT NULL COMMENT '业务事件唯一键',
    `order_id`        BIGINT       NOT NULL COMMENT '订单ID',
    `order_no`        VARCHAR(50)  DEFAULT NULL COMMENT '订单编号',
    `user_id`         BIGINT       DEFAULT NULL COMMENT '用户ID',
    `merchant_id`     BIGINT       DEFAULT NULL COMMENT '商户ID',
    `event_type`      VARCHAR(50)  NOT NULL COMMENT '事件类型',
    `payload`         JSON         DEFAULT NULL COMMENT '事件快照',
    `status`          VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING/PROCESSING/SUCCESS/FAILED',
    `retry_count`     INT          NOT NULL DEFAULT 0 COMMENT '重试次数',
    `next_retry_time` DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '下次可重试时间',
    `last_error`      VARCHAR(500) DEFAULT NULL COMMENT '最后失败原因',
    `processed_time`  DATETIME     DEFAULT NULL COMMENT '处理成功时间',
    `create_time`     DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`     DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_event_id` (`event_id`),
    KEY `idx_status_retry` (`status`, `next_retry_time`),
    KEY `idx_order_id` (`order_id`),
    KEY `idx_event_type` (`event_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单事件Outbox表';
