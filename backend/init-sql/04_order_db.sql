-- Order service database
SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS `order_db`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE `order_db`;

CREATE TABLE IF NOT EXISTS `cart` (
    `id`          BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id`     BIGINT NOT NULL COMMENT '用户ID',
    `merchant_id` BIGINT NOT NULL COMMENT '商户ID',
    `dish_id`     BIGINT NOT NULL COMMENT '菜品ID',
    `sku_id`      BIGINT DEFAULT NULL COMMENT 'SKU ID',
    `quantity`    INT    NOT NULL DEFAULT 1 COMMENT '数量',
    `dish_tags`   VARCHAR(200) DEFAULT NULL COMMENT '菜品规格标签',
    `spec_key`    VARCHAR(220) NOT NULL DEFAULT '__default__' COMMENT '菜品规格唯一键',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_dish_spec` (`user_id`, `dish_id`, `spec_key`),
    KEY `idx_user_merchant` (`user_id`, `merchant_id`),
    KEY `idx_cart_user_create` (`user_id`, `create_time`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='购物车表';

-- One stable row per user used to serialize new cart-item admission. The row
-- is created lazily by order-service as well, so existing users do not need a
-- data backfill before the capacity guard becomes effective.
CREATE TABLE IF NOT EXISTS `cart_capacity_lock` (
    `user_id`     BIGINT NOT NULL COMMENT '用户ID',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '锁行创建时间',
    PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='购物车容量并发锁';

CREATE TABLE IF NOT EXISTS `orders` (
    `id`                   BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `order_no`             VARCHAR(50)   NOT NULL COMMENT '订单编号',
    `user_id`              BIGINT        NOT NULL COMMENT '用户ID',
    `merchant_id`          BIGINT        NOT NULL COMMENT '商户ID',
    `merchant_name`        VARCHAR(100)  DEFAULT NULL COMMENT '商户名称（快照）',
    `total_amount`         DECIMAL(10,2) NOT NULL COMMENT '实付金额',
    `original_amount`      DECIMAL(10,2) DEFAULT 0 COMMENT '订单原价',
    `discount_amount`      DECIMAL(10,2) DEFAULT 0 COMMENT '优惠金额',
    -- 默认 1（已定格）：秒杀物化等不经 OrderCreationCoordinator 的写入路径与存量行保持可支付；
    -- 普通下单两阶段流程在事务1显式写 0，折扣回写完成的事务2再置 1。
    `pricing_finalized`    TINYINT(1)    NOT NULL DEFAULT 1 COMMENT '定价是否定格：0=折扣未回写，支付快照拒发；1=金额已确认',
    `status`               VARCHAR(30)   NOT NULL DEFAULT 'PENDING_PAYMENT' COMMENT '履约状态：PENDING_PAYMENT/PAID/ACCEPTED/READY_FOR_RECEIPT/COMPLETED/CANCELLED/REFUNDED',
    `refund_status`        VARCHAR(30)   NOT NULL DEFAULT 'NONE' COMMENT '退款状态：NONE/PENDING/REJECTED/ARBITRATING/PROCESSING/REFUNDED',
    `refund_origin_status` VARCHAR(30)   DEFAULT NULL COMMENT '发起退款时的履约状态快照',
    `remark`               VARCHAR(500)  DEFAULT NULL COMMENT '备注',
    `address_id`           BIGINT        DEFAULT NULL COMMENT '地址ID',
    `source_type`          VARCHAR(20)   NOT NULL DEFAULT 'NORMAL' COMMENT '订单来源类型',
    `source_no`            VARCHAR(50)   DEFAULT NULL COMMENT '来源业务单号',
    `request_fingerprint`  VARCHAR(64)   DEFAULT NULL COMMENT '下单请求参数SHA-256指纹',
    `source_activity_id`   BIGINT        DEFAULT NULL COMMENT '来源活动ID',
    `expire_time`          DATETIME      DEFAULT NULL COMMENT '支付过期时间',
    `contact_name`         VARCHAR(50)   DEFAULT NULL COMMENT '联系人姓名（快照）',
    `contact_phone`        VARCHAR(20)   DEFAULT NULL COMMENT '联系人电话（快照）',
    `delivery_address`     VARCHAR(300)  DEFAULT NULL COMMENT '配送地址（快照）',
    `refund_reason`        VARCHAR(500)  DEFAULT NULL COMMENT '退款原因',
    `refund_request_no`    VARCHAR(64)   DEFAULT NULL COMMENT '退款申请幂等请求号',
    `refund_time`          DATETIME      DEFAULT NULL COMMENT '申请退款时间',
    `ready_time`           DATETIME      DEFAULT NULL COMMENT '商家完成出餐时间',
    `received_time`        DATETIME      DEFAULT NULL COMMENT '用户确认收货时间',
    `completed_time`       DATETIME      DEFAULT NULL COMMENT '订单完成时间',
    `refund_reject_reason` VARCHAR(500)  DEFAULT NULL COMMENT '商家拒绝退款原因',
    `create_time`          DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`          DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_no` (`order_no`),
    UNIQUE KEY `uk_order_source` (`source_type`, `source_no`),
    UNIQUE KEY `uk_refund_request_no` (`refund_request_no`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_merchant_id` (`merchant_id`),
    KEY `idx_status` (`status`),
    KEY `idx_refund_status` (`refund_status`),
    KEY `idx_status_ready_time` (`status`, `ready_time`),
    KEY `idx_status_expire_time_id` (`status`, `expire_time`, `id`),
    KEY `idx_status_ready_time_id` (`status`, `ready_time`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单表';

CREATE TABLE IF NOT EXISTS `order_item` (
    `id`          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `order_id`    BIGINT        NOT NULL COMMENT '订单ID',
    `dish_id`     BIGINT        NOT NULL COMMENT '菜品ID',
    `sku_id`      BIGINT        DEFAULT NULL COMMENT 'SKU ID',
    `dish_name`   VARCHAR(100)  NOT NULL COMMENT '菜品名称（快照）',
    `dish_image`  VARCHAR(500)  DEFAULT NULL COMMENT '菜品图片（快照）',
    `sku_name`    VARCHAR(255)  DEFAULT NULL COMMENT 'SKU名称（快照）',
    `price`       DECIMAL(10,2) NOT NULL COMMENT '单价（快照）',
    `quantity`    INT           NOT NULL COMMENT '数量',
    `amount`      DECIMAL(10,2) DEFAULT 0 COMMENT '小计金额',
    `dish_tags`   VARCHAR(200)  DEFAULT NULL COMMENT '菜品规格标签',
    `spec_key`    VARCHAR(220)  DEFAULT NULL COMMENT '菜品规格唯一键',
    `create_time` DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_order_id` (`order_id`),
    KEY `idx_dish_id` (`dish_id`),
    KEY `idx_sku_id` (`sku_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单项表';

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

CREATE TABLE IF NOT EXISTS `shedlock` (
    `name`       VARCHAR(64)  NOT NULL COMMENT '锁名，对应 @SchedulerLock 的 name',
    `lock_until` TIMESTAMP(3) NOT NULL COMMENT '锁到期时间（UTC）',
    `locked_at`  TIMESTAMP(3) NOT NULL COMMENT '获取锁的时间（UTC）',
    `locked_by`  VARCHAR(255) NOT NULL COMMENT '持有者标识，仅用于排查',
    PRIMARY KEY (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单定时任务分布式锁';
