-- Persist wallet reversal work so a transient wallet failure is retried after the
-- payment process has returned an error or restarted.
SET NAMES utf8mb4;

USE `payment_db`;

CREATE TABLE IF NOT EXISTS `payment_reversal_task` (
    `id`              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `order_id`        BIGINT        NOT NULL COMMENT '订单ID',
    `pay_no`          VARCHAR(50)   NOT NULL COMMENT '支付单号',
    `user_id`         BIGINT        NOT NULL COMMENT '用户ID',
    `amount`          DECIMAL(10,2) NOT NULL COMMENT '冲正金额',
    `channel`         VARCHAR(30)   NOT NULL COMMENT '支付渠道',
    `pay_attempt`     INT           NOT NULL COMMENT '支付尝试序号',
    `request_no`      VARCHAR(120)  NOT NULL COMMENT '钱包冲正幂等请求号',
    `reason`          VARCHAR(255)  DEFAULT NULL COMMENT '冲正原因',
    `status`          VARCHAR(20)   NOT NULL COMMENT 'PENDING/PROCESSING/SUCCESS/FAILED',
    `retry_count`     INT           NOT NULL DEFAULT 0 COMMENT '已重试次数',
    `next_retry_time` DATETIME      DEFAULT NULL COMMENT '下一次重试时间',
    `last_error`      VARCHAR(500)  DEFAULT NULL COMMENT '最近一次失败原因',
    `create_time`     DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`     DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_attempt` (`order_id`, `pay_attempt`),
    UNIQUE KEY `uk_request_no` (`request_no`),
    KEY `idx_reversal_due` (`status`, `next_retry_time`, `update_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='支付冲正持久化重试任务';
