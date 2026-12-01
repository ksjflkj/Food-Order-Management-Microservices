-- Persist merchant notifications so delivery failures can be retried outside business transactions.
SET NAMES utf8mb4;

USE `merchant_db`;

CREATE TABLE IF NOT EXISTS `merchant_notification_outbox` (
    `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `request_no`      VARCHAR(191) NOT NULL COMMENT '通知幂等请求号',
    `receiver_type`   VARCHAR(32)  DEFAULT NULL COMMENT '接收人类型',
    `receiver_id`     BIGINT       DEFAULT NULL COMMENT '接收人用户ID',
    `category`        VARCHAR(64)  NOT NULL COMMENT '通知分类',
    `title`           VARCHAR(128) NOT NULL COMMENT '通知标题',
    `content`         VARCHAR(512) DEFAULT NULL COMMENT '通知内容',
    `biz_type`        VARCHAR(64)  DEFAULT NULL COMMENT '业务类型',
    `biz_id`          BIGINT       DEFAULT NULL COMMENT '业务ID',
    `level`           VARCHAR(32)  DEFAULT NULL COMMENT '通知级别',
    `status`          VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING/PROCESSING/SUCCESS/FAILED',
    `retry_count`     INT          NOT NULL DEFAULT 0 COMMENT '重试次数',
    `next_retry_time` DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '下次可重试时间',
    `last_error`      VARCHAR(500) DEFAULT NULL COMMENT '最后失败原因',
    `processed_time`  DATETIME     DEFAULT NULL COMMENT '处理成功时间',
    `create_time`     DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`     DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_merchant_notification_request` (`request_no`),
    KEY `idx_merchant_notification_retry` (`status`, `next_retry_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商户通知Outbox表';
