-- Add merchant settlement tables for existing merchant_db.
SET NAMES utf8mb4;
USE `merchant_db`;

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
