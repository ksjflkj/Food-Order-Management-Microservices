-- Merchant service database
SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS `merchant_db`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE `merchant_db`;

CREATE TABLE IF NOT EXISTS `merchant` (
    `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id`          BIGINT       NOT NULL COMMENT '关联用户ID',
    `shop_name`        VARCHAR(100) NOT NULL COMMENT '店铺名称',
    `shop_logo`        VARCHAR(500) DEFAULT NULL COMMENT '店铺Logo',
    `address`          VARCHAR(300) DEFAULT NULL COMMENT '店铺地址',
    `phone`            VARCHAR(20)  DEFAULT NULL COMMENT '联系电话',
    `description`      VARCHAR(500) DEFAULT NULL COMMENT '店铺描述',
    `business_license` VARCHAR(500) DEFAULT NULL COMMENT '营业执照',
    `reject_reason`    VARCHAR(500) DEFAULT NULL COMMENT '审核驳回理由',
    `status`           INT          NOT NULL DEFAULT 0 COMMENT '状态：0待审核 1正常 2禁用 3已驳回',
    `is_open`          INT          NOT NULL DEFAULT 1 COMMENT '营业开关：1营业中 0打烊',
    `rating`           DECIMAL(3,1) DEFAULT 5.0 COMMENT '评分',
    `create_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_status_open` (`status`, `is_open`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商户表';

CREATE TABLE IF NOT EXISTS `merchant_account` (
    `merchant_id`       BIGINT        NOT NULL COMMENT '商户ID',
    `available_balance` DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '可提现余额',
    `pending_balance`   DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '提现冻结金额',
    `settled_amount`    DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '累计结算金额',
    `withdrawn_amount`  DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '累计提现成功金额',
    `create_time`       DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`       DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`merchant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商户资金账户表';

CREATE TABLE IF NOT EXISTS `merchant_settlement_record` (
    `id`            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `merchant_id`   BIGINT        NOT NULL COMMENT '商户ID',
    `type`          VARCHAR(30)   NOT NULL COMMENT '流水类型',
    `amount`        DECIMAL(10,2) NOT NULL COMMENT '变动金额',
    `balance_after` DECIMAL(10,2) NOT NULL COMMENT '变动后可用余额',
    `biz_type`      VARCHAR(30)   NOT NULL COMMENT '业务类型',
    `biz_id`        BIGINT        DEFAULT NULL COMMENT '业务ID',
    `request_no`    VARCHAR(80)   NOT NULL COMMENT '幂等请求号',
    `remark`        VARCHAR(255)  DEFAULT NULL COMMENT '备注',
    `create_time`   DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_request_no` (`request_no`),
    KEY `idx_merchant_time` (`merchant_id`, `create_time`),
    KEY `idx_create_time` (`create_time`),
    KEY `idx_type` (`type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商户结算流水表';

CREATE TABLE IF NOT EXISTS `merchant_withdraw` (
    `id`            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `merchant_id`   BIGINT        NOT NULL COMMENT '商户ID',
    `request_no`    VARCHAR(80)   NOT NULL COMMENT '提现幂等请求号',
    `amount`        DECIMAL(10,2) NOT NULL COMMENT '提现金额',
    `account_name`  VARCHAR(50)   NOT NULL COMMENT '收款人',
    `account_no`    VARCHAR(80)   NOT NULL COMMENT '收款账号',
    `bank_name`     VARCHAR(100)  NOT NULL COMMENT '开户行',
    `status`        VARCHAR(30)   NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING/APPROVED/REJECTED',
    `reject_reason` VARCHAR(200)  DEFAULT NULL COMMENT '驳回原因',
    `create_time`   DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`   DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_merchant_withdraw_request` (`merchant_id`, `request_no`),
    KEY `idx_merchant_status` (`merchant_id`, `status`),
    KEY `idx_status_time` (`status`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商户提现申请表';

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
