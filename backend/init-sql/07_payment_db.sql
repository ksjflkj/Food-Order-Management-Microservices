-- Payment service database
SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS `payment_db`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE `payment_db`;

CREATE TABLE IF NOT EXISTS `payment_order` (
    `id`              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `pay_no`          VARCHAR(50)   NOT NULL COMMENT '支付单号',
    `order_id`        BIGINT        NOT NULL COMMENT '订单ID',
    `user_id`         BIGINT        NOT NULL COMMENT '用户ID',
    `amount`          DECIMAL(10,2) NOT NULL COMMENT '支付金额',
    `channel`         VARCHAR(30)   NOT NULL COMMENT '支付渠道：MOCK/WECHAT/ALIPAY',
    `status`          VARCHAR(30)   NOT NULL COMMENT '支付状态：PAYING/PAID/FAILED/CLOSED/REFUNDED',
    `request_no`      VARCHAR(100)  NOT NULL COMMENT '客户端幂等请求号',
    `third_trade_no`  VARCHAR(100)  DEFAULT NULL COMMENT '第三方交易号',
    `paid_time`       DATETIME      DEFAULT NULL COMMENT '支付成功时间',
    `create_time`     DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`     DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_pay_no` (`pay_no`),
    UNIQUE KEY `uk_request_no` (`request_no`),
    UNIQUE KEY `uk_order_id` (`order_id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='支付单表';

CREATE TABLE IF NOT EXISTS `payment_refund` (
    `id`              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `refund_no`       VARCHAR(50)   NOT NULL COMMENT '退款单号',
    `pay_no`          VARCHAR(50)   NOT NULL COMMENT '支付单号',
    `order_id`        BIGINT        NOT NULL COMMENT '订单ID',
    `user_id`         BIGINT        NOT NULL COMMENT '用户ID',
    `amount`          DECIMAL(10,2) NOT NULL COMMENT '退款金额',
    `channel`         VARCHAR(30)   NOT NULL COMMENT '退款渠道：MOCK/WECHAT/ALIPAY',
    `status`          VARCHAR(30)   NOT NULL COMMENT '退款状态：REFUNDING/UNKNOWN/MANUAL_REVIEW/REFUNDED/FAILED',
    `request_no`      VARCHAR(100)  NOT NULL COMMENT '退款幂等请求号',
    `third_refund_no` VARCHAR(100)  DEFAULT NULL COMMENT '第三方退款单号',
    `reason`          VARCHAR(255)  DEFAULT NULL COMMENT '退款原因',
    `refunded_time`   DATETIME      DEFAULT NULL COMMENT '退款成功时间',
    `retry_count`     INT           NOT NULL DEFAULT 0 COMMENT '结果未知后的自动补偿次数',
    `next_retry_time` DATETIME      DEFAULT NULL COMMENT '下次允许回查/补偿时间',
    `last_error`      VARCHAR(500)  DEFAULT NULL COMMENT '最近一次结果未知或校验异常摘要',
    `claim_token`     VARCHAR(64)   DEFAULT NULL COMMENT '退款补偿行级领取令牌',
    `claim_until`     DATETIME      DEFAULT NULL COMMENT '退款补偿行级领取租约到期时间',
    `create_time`     DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`     DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_refund_no` (`refund_no`),
    UNIQUE KEY `uk_request_no` (`request_no`),
    UNIQUE KEY `uk_order_id` (`order_id`),
    KEY `idx_pay_no` (`pay_no`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_status` (`status`),
    KEY `idx_refund_due` (`status`, `next_retry_time`, `claim_until`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='支付退款单表';

CREATE TABLE IF NOT EXISTS `payment_callback_log` (
    `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `pay_no`         VARCHAR(50)  NOT NULL COMMENT '支付单号',
    `channel`        VARCHAR(30)  NOT NULL COMMENT '支付渠道',
    `event_type`     VARCHAR(50)  NOT NULL COMMENT '回调事件类型',
    `payload`        TEXT         DEFAULT NULL COMMENT '回调原始报文',
    `process_status` VARCHAR(30)  NOT NULL COMMENT '处理状态：SUCCESS/IGNORED/FAILED',
    `message`        VARCHAR(500) DEFAULT NULL COMMENT '处理说明',
    `create_time`    DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_pay_no` (`pay_no`),
    KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='支付回调日志表';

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
    `claim_token`     VARCHAR(64)   DEFAULT NULL COMMENT '冲正任务本次领取令牌',
    `create_time`     DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`     DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_attempt` (`order_id`, `pay_attempt`),
    UNIQUE KEY `uk_request_no` (`request_no`),
    KEY `idx_reversal_due` (`status`, `next_retry_time`, `update_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='支付冲正持久化重试任务';

-- 定时任务分布式锁（ShedLock）。表名/列名是 JdbcTemplateLockProvider 的默认约定，
-- 改名需同时改 SchedulerLockConfig，故保持默认。
--
-- 精度到毫秒：usingDbTime 模式下 provider 用 UTC_TIMESTAMP(3) 取当前时间并与 lock_until 比较，
-- 列只到秒会把到期判断截断到秒边界。存的是 UTC 而非 Asia/Shanghai——时间在库内生成、
-- 也只在库内比较，不经过应用时区；排查时按 UTC 读这两列。
CREATE TABLE IF NOT EXISTS `shedlock` (
    `name`       VARCHAR(64)  NOT NULL COMMENT '锁名，对应 @SchedulerLock 的 name',
    `lock_until` TIMESTAMP(3) NOT NULL COMMENT '锁到期时间（UTC，由库内 UTC_TIMESTAMP(3) 生成）',
    `locked_at`  TIMESTAMP(3) NOT NULL COMMENT '获取锁的时间（UTC）',
    `locked_by`  VARCHAR(255) NOT NULL COMMENT '持有者标识，仅用于排查',
    PRIMARY KEY (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='定时任务分布式锁';
