-- Marketing service database
SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

CREATE DATABASE IF NOT EXISTS `marketing_db`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE `marketing_db`;

CREATE TABLE IF NOT EXISTS `coupon` (
    `id`           BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `merchant_id`  BIGINT        DEFAULT NULL COMMENT '商户ID，NULL表示平台优惠券',
    `name`         VARCHAR(100)  NOT NULL COMMENT '优惠券名称',
    `type`         VARCHAR(20)   NOT NULL COMMENT '类型：DISCOUNT-折扣 REDUCE-满减 CASH-代金券',
    `value`        DECIMAL(10,2) NOT NULL COMMENT '折扣值/金额',
    `min_amount`   DECIMAL(10,2) DEFAULT 0 COMMENT '最低消费金额',
    `start_time`   DATETIME      NOT NULL COMMENT '开始时间',
    `end_time`     DATETIME      NOT NULL COMMENT '结束时间',
    `total_count`  INT           DEFAULT 0 COMMENT '发放总数，0不限',
    `remain_count` INT           DEFAULT 0 COMMENT '剩余数量',
    `each_limit`   INT           DEFAULT 1 COMMENT '每人限领数量',
    `source`       VARCHAR(30)   NOT NULL DEFAULT 'NORMAL' COMMENT '来源：NORMAL-普通优惠券 POINT_EXCHANGE-积分兑换券',
    `status`       VARCHAR(20)   DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE-可用 INACTIVE-禁用',
    `create_time`  DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`  DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_coupon_merchant_id` (`merchant_id`),
    KEY `idx_coupon_merchant_status_time` (`merchant_id`, `status`, `start_time`, `end_time`),
    KEY `idx_status_time` (`status`, `start_time`, `end_time`),
    KEY `idx_coupon_source` (`source`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='优惠券表';

CREATE TABLE IF NOT EXISTS `coupon_user` (
    `id`           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id`      BIGINT      NOT NULL COMMENT '用户ID',
    `coupon_id`    BIGINT      NOT NULL COMMENT '优惠券ID',
    `status`       VARCHAR(20) DEFAULT 'UNUSED' COMMENT '状态：UNUSED-未使用 USED-已使用 EXPIRED-已过期',
    `receive_time` DATETIME    DEFAULT CURRENT_TIMESTAMP COMMENT '领取时间',
    `use_time`     DATETIME    DEFAULT NULL COMMENT '使用时间',
    `order_id`     BIGINT      DEFAULT NULL COMMENT '使用的订单ID',
    PRIMARY KEY (`id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_coupon_id` (`coupon_id`),
    KEY `idx_order_id` (`order_id`),
    CONSTRAINT `fk_coupon_user_coupon` FOREIGN KEY (`coupon_id`) REFERENCES `coupon` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户优惠券表';

CREATE TABLE IF NOT EXISTS `activity` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `name`        VARCHAR(100) NOT NULL COMMENT '活动名称',
    `description` VARCHAR(500) DEFAULT NULL COMMENT '活动描述',
    `rules`       JSON         NOT NULL COMMENT '规则：满减阶梯[{"threshold":100,"reduce":10}]',
    `start_time`  DATETIME     NOT NULL COMMENT '开始时间',
    `end_time`    DATETIME     NOT NULL COMMENT '结束时间',
    `merchant_id` BIGINT       DEFAULT NULL COMMENT '商户ID，NULL表示平台活动',
    `status`      VARCHAR(20)  DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE-可用 INACTIVE-禁用',
    `create_time` DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_merchant_id` (`merchant_id`),
    KEY `idx_status_time` (`status`, `start_time`, `end_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='满减活动表';

CREATE TABLE IF NOT EXISTS `point_account` (
    `id`           BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id`      BIGINT   NOT NULL COMMENT '用户ID',
    `balance`      INT      NOT NULL DEFAULT 0 COMMENT '当前积分余额',
    `total_earned` INT      NOT NULL DEFAULT 0 COMMENT '累计获得积分',
    `total_spent`  INT      NOT NULL DEFAULT 0 COMMENT '累计消费积分',
    `create_time`  DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`  DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_point_account_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户积分账户表';

CREATE TABLE IF NOT EXISTS `point_record` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id`       BIGINT       NOT NULL COMMENT '用户ID',
    `change_type`   VARCHAR(30)  NOT NULL COMMENT '变动类型：SIGN_IN/ORDER_REWARD/EXCHANGE/REFUND_DEDUCT/ADMIN_ADJUST',
    `change_points` INT          NOT NULL COMMENT '积分变动，正数增加，负数扣减',
    `balance_after` INT          NOT NULL COMMENT '变动后余额',
    `biz_type`      VARCHAR(30)  DEFAULT NULL COMMENT '业务类型：SIGN_IN/ORDER/EXCHANGE',
    `biz_id`        BIGINT       DEFAULT NULL COMMENT '业务ID',
    `remark`        VARCHAR(200) DEFAULT NULL COMMENT '备注',
    `create_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_point_record_user_time` (`user_id`, `create_time`),
    UNIQUE KEY `uk_point_record_biz` (`user_id`, `change_type`, `biz_type`, `biz_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='积分流水表';

CREATE TABLE IF NOT EXISTS `point_sign_in` (
    `id`              BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id`         BIGINT NOT NULL COMMENT '用户ID',
    `sign_date`       DATE   NOT NULL COMMENT '签到日期',
    `points`          INT    NOT NULL COMMENT '获得积分',
    `continuous_days` INT    NOT NULL DEFAULT 1 COMMENT '连续签到天数',
    `create_time`     DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_point_sign_in_user_date` (`user_id`, `sign_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户签到表';

CREATE TABLE IF NOT EXISTS `point_exchange_item` (
    `id`                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `name`                VARCHAR(100) NOT NULL COMMENT '兑换项名称',
    `type`                VARCHAR(20)  NOT NULL COMMENT '类型：COUPON/PRODUCT',
    `coupon_id`           BIGINT       DEFAULT NULL COMMENT '优惠券ID',
    `product_name`        VARCHAR(100) DEFAULT NULL COMMENT '商品名称',
    `product_image`       VARCHAR(500) DEFAULT NULL COMMENT '商品图片',
    `product_description` VARCHAR(500) DEFAULT NULL COMMENT '商品说明',
    `points_cost`         INT          NOT NULL COMMENT '所需积分',
    `stock`               INT          NOT NULL DEFAULT 0 COMMENT '剩余库存',
    `total_stock`         INT          NOT NULL DEFAULT 0 COMMENT '总库存',
    `each_limit`          INT          NOT NULL DEFAULT 1 COMMENT '每人限兑次数，0不限',
    `status`              VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE/INACTIVE',
    `start_time`          DATETIME     NOT NULL COMMENT '开始时间',
    `end_time`            DATETIME     NOT NULL COMMENT '结束时间',
    `create_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_point_exchange_item_status_time` (`status`, `start_time`, `end_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='积分兑换项表';

CREATE TABLE IF NOT EXISTS `point_exchange_order` (
    `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id`          BIGINT       NOT NULL COMMENT '用户ID',
    `item_id`          BIGINT       NOT NULL COMMENT '兑换项ID',
    `item_name`        VARCHAR(100) NOT NULL COMMENT '兑换项名称快照',
    `item_type`        VARCHAR(20)  NOT NULL COMMENT '兑换项类型',
    `points_cost`      INT          NOT NULL COMMENT '消耗积分',
    `coupon_user_id`   BIGINT       DEFAULT NULL COMMENT '发放的用户优惠券ID',
    `status`           VARCHAR(20)  NOT NULL DEFAULT 'SUCCESS' COMMENT '状态：SUCCESS/CANCELLED',
    `receiver_name`    VARCHAR(50)  DEFAULT NULL COMMENT '收货人',
    `receiver_phone`   VARCHAR(20)  DEFAULT NULL COMMENT '收货电话',
    `receiver_address` VARCHAR(300) DEFAULT NULL COMMENT '收货地址',
    `create_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_point_exchange_order_user_time` (`user_id`, `create_time`),
    KEY `idx_point_exchange_order_item` (`item_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='积分兑换订单表';

SET @coupon_source_column_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'coupon'
      AND COLUMN_NAME = 'source'
);
SET @coupon_source_column_sql := IF(
    @coupon_source_column_exists = 0,
    'ALTER TABLE `coupon` ADD COLUMN `source` VARCHAR(30) NOT NULL DEFAULT ''NORMAL'' COMMENT ''来源：NORMAL-普通优惠券 POINT_EXCHANGE-积分兑换券'' AFTER `each_limit`',
    'SELECT 1'
);
PREPARE coupon_source_column_stmt FROM @coupon_source_column_sql;
EXECUTE coupon_source_column_stmt;
DEALLOCATE PREPARE coupon_source_column_stmt;

SET @coupon_merchant_column_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'coupon'
      AND COLUMN_NAME = 'merchant_id'
);
SET @coupon_merchant_column_sql := IF(
    @coupon_merchant_column_exists = 0,
    'ALTER TABLE `coupon` ADD COLUMN `merchant_id` BIGINT DEFAULT NULL COMMENT ''商户ID，NULL表示平台优惠券'' AFTER `id`',
    'SELECT 1'
);
PREPARE coupon_merchant_column_stmt FROM @coupon_merchant_column_sql;
EXECUTE coupon_merchant_column_stmt;
DEALLOCATE PREPARE coupon_merchant_column_stmt;

SET @coupon_merchant_index_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'coupon'
      AND INDEX_NAME = 'idx_coupon_merchant_id'
);
SET @coupon_merchant_index_sql := IF(
    @coupon_merchant_index_exists = 0,
    'ALTER TABLE `coupon` ADD INDEX `idx_coupon_merchant_id` (`merchant_id`)',
    'SELECT 1'
);
PREPARE coupon_merchant_index_stmt FROM @coupon_merchant_index_sql;
EXECUTE coupon_merchant_index_stmt;
DEALLOCATE PREPARE coupon_merchant_index_stmt;

SET @coupon_merchant_status_index_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'coupon'
      AND INDEX_NAME = 'idx_coupon_merchant_status_time'
);
SET @coupon_merchant_status_index_sql := IF(
    @coupon_merchant_status_index_exists = 0,
    'ALTER TABLE `coupon` ADD INDEX `idx_coupon_merchant_status_time` (`merchant_id`, `status`, `start_time`, `end_time`)',
    'SELECT 1'
);
PREPARE coupon_merchant_status_index_stmt FROM @coupon_merchant_status_index_sql;
EXECUTE coupon_merchant_status_index_stmt;
DEALLOCATE PREPARE coupon_merchant_status_index_stmt;

SET @coupon_source_index_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'coupon'
      AND INDEX_NAME = 'idx_coupon_source'
);
SET @coupon_source_index_sql := IF(
    @coupon_source_index_exists = 0,
    'ALTER TABLE `coupon` ADD INDEX `idx_coupon_source` (`source`)',
    'SELECT 1'
);
PREPARE coupon_source_index_stmt FROM @coupon_source_index_sql;
EXECUTE coupon_source_index_stmt;
DEALLOCATE PREPARE coupon_source_index_stmt;

UPDATE `coupon` c
JOIN `point_exchange_item` pei ON pei.`coupon_id` = c.`id`
SET c.`source` = 'POINT_EXCHANGE'
WHERE c.`source` = 'NORMAL';

SET FOREIGN_KEY_CHECKS = 1;
