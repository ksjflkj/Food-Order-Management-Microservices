-- Seckill service database
SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS `seckill_db`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE `seckill_db`;

-- 秒杀活动表：一个活动锁定一个菜品的一部分库存，限时限量。
CREATE TABLE IF NOT EXISTS `seckill_activity` (
    `id`              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `dish_id`         BIGINT        NOT NULL COMMENT '关联菜品ID（product_db.dish）',
    `merchant_id`     BIGINT        NOT NULL COMMENT '商户ID',
    `title`           VARCHAR(100)  NOT NULL COMMENT '活动标题',
    `merchant_name_snapshot` VARCHAR(100)  DEFAULT NULL COMMENT '商户名称快照',
    `dish_name_snapshot`     VARCHAR(100)  DEFAULT NULL COMMENT '菜品名称快照',
    `dish_image_snapshot`    VARCHAR(500)  DEFAULT NULL COMMENT '菜品图片快照',
    `original_price_snapshot` DECIMAL(10,2) DEFAULT NULL COMMENT '菜品原价快照',
    `seckill_price`   DECIMAL(10,2) NOT NULL COMMENT '秒杀价',
    `total_stock`     INT           NOT NULL COMMENT '秒杀总库存',
    `available_stock` INT           NOT NULL COMMENT '剩余库存（DB兜底，Redis为准）',
    `per_user_limit`  INT           NOT NULL DEFAULT 1 COMMENT '每用户限购数量',
    `start_time`      DATETIME      NOT NULL COMMENT '活动开始时间',
    `end_time`        DATETIME      NOT NULL COMMENT '活动结束时间',
    `status`          VARCHAR(20)   NOT NULL DEFAULT 'DRAFT' COMMENT '活动状态',
    `submit_time`     DATETIME      DEFAULT NULL COMMENT '提交审核时间',
    `reviewer_id`     BIGINT        DEFAULT NULL COMMENT '审核人ID',
    `review_time`     DATETIME      DEFAULT NULL COMMENT '审核时间',
    `review_reason`   VARCHAR(500)  DEFAULT NULL COMMENT '审核原因',
    `warmed_up`       TINYINT       NOT NULL DEFAULT 0 COMMENT '库存是否已预热到Redis：0否 1是',
    `warmup_status`   VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT '预热状态：PENDING / SUCCESS / FAILED / MANUAL_REQUIRED',
    `warmup_retry_count` INT        NOT NULL DEFAULT 0 COMMENT '预热失败尝试次数（含首次）',
    `warmup_error`    VARCHAR(1000) DEFAULT NULL COMMENT '最近一次预热错误',
    `stock_reservation_no`              VARCHAR(80)  DEFAULT NULL COMMENT '商品库存预占单号',
    `stock_reservation_status`          VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT '商品库存预占状态',
    `stock_reservation_retry_count`     INT          NOT NULL DEFAULT 0 COMMENT '商品库存预占重试次数',
    `stock_reservation_next_retry_time` DATETIME     DEFAULT NULL COMMENT '商品库存预占下次重试时间',
    `stock_reservation_claim_token`     VARCHAR(64)  DEFAULT NULL COMMENT '商品库存预占处理令牌',
    `stock_reservation_claim_until`     DATETIME     DEFAULT NULL COMMENT '商品库存预占处理租约截止时间',
    `stock_reservation_error`           VARCHAR(500) DEFAULT NULL COMMENT '商品库存预占最近错误',
    `stock_reserved_quantity`           INT          NOT NULL DEFAULT 0 COMMENT '商品库存已预占数量',
    `stock_released_quantity`           INT          NOT NULL DEFAULT 0 COMMENT '商品库存已释放数量',
    `terminal_fence_status`             VARCHAR(20)  NOT NULL DEFAULT 'OPEN' COMMENT '终态围栏状态',
    `terminal_fence_time`               DATETIME     DEFAULT NULL COMMENT '终态围栏时间',
    `version`         INT           NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    `create_time`     DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`     DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_dish_id` (`dish_id`),
    KEY `idx_merchant_id` (`merchant_id`),
    KEY `idx_status_time` (`status`, `start_time`, `end_time`),
    KEY `idx_status_warmup_update` (`status`, `warmup_status`, `update_time`, `id`),
    KEY `idx_stock_reservation_retry` (`status`, `stock_reservation_status`, `stock_reservation_next_retry_time`, `id`),
    KEY `idx_stock_reservation_claim` (`status`, `stock_reservation_status`, `stock_reservation_claim_until`, `id`),
    KEY `idx_status_end` (`status`, `end_time`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀活动表';

-- 秒杀活动审计表：记录活动状态流转和运营动作。
CREATE TABLE IF NOT EXISTS `seckill_activity_audit` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `activity_id`   BIGINT       NOT NULL COMMENT '秒杀活动ID',
    `action`        VARCHAR(30)  NOT NULL COMMENT '审计动作',
    `from_status`   VARCHAR(20)  DEFAULT NULL COMMENT '变更前状态',
    `to_status`     VARCHAR(20)  DEFAULT NULL COMMENT '变更后状态',
    `operator_id`   BIGINT       DEFAULT NULL COMMENT '操作人ID',
    `operator_role` VARCHAR(30)  DEFAULT NULL COMMENT '操作人角色',
    `reason`        VARCHAR(500) DEFAULT NULL COMMENT '操作原因',
    `create_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_activity_create_time` (`activity_id`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀活动审计表';

CREATE TABLE IF NOT EXISTS `seckill_termination_intent` (
    `id` BIGINT NOT NULL AUTO_INCREMENT, `activity_id` BIGINT NOT NULL,
    `request_version` INT NOT NULL, `operator_id` BIGINT NOT NULL,
    `reason` VARCHAR(500) NOT NULL, `status` VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    `error` VARCHAR(500) DEFAULT NULL, `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`), UNIQUE KEY `uk_activity_version` (`activity_id`,`request_version`),
    KEY `idx_intent_status_update` (`status`,`update_time`,`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀终止意图';

-- 秒杀订单表：MQ 消费者异步落库。取消重抢会保留多条审计记录，seckill_no 是单次请求幂等键。
CREATE TABLE IF NOT EXISTS `seckill_order` (
    `id`              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `seckill_no`      VARCHAR(50)   NOT NULL COMMENT '秒杀单号（幂等键，来自预扣阶段生成）',
    `activity_id`     BIGINT        NOT NULL COMMENT '秒杀活动ID',
    `activity_end_time` DATETIME    NOT NULL COMMENT '抢购时固化的活动结束时间',
    `dish_id`         BIGINT        NOT NULL COMMENT '菜品ID',
    `merchant_id`     BIGINT        NOT NULL COMMENT '商户ID',
    `user_id`         BIGINT        NOT NULL COMMENT '用户ID',
    `address_id`              BIGINT        DEFAULT NULL COMMENT '地址ID',
    `contact_name`            VARCHAR(50)   DEFAULT NULL COMMENT '联系人姓名快照',
    `contact_phone`           VARCHAR(20)   DEFAULT NULL COMMENT '联系人电话快照',
    `delivery_address`        VARCHAR(255)  DEFAULT NULL COMMENT '配送地址快照',
    `remark`                  VARCHAR(200)  DEFAULT NULL COMMENT '订单备注',
    `merchant_name_snapshot`  VARCHAR(100)  DEFAULT NULL COMMENT '商户名称快照',
    `dish_name_snapshot`      VARCHAR(100)  DEFAULT NULL COMMENT '菜品名称快照',
    `dish_image_snapshot`     VARCHAR(500)  DEFAULT NULL COMMENT '菜品图片快照',
    `original_price_snapshot` DECIMAL(10,2) DEFAULT NULL COMMENT '菜品原价快照',
    `quantity`        INT           NOT NULL DEFAULT 1 COMMENT '购买数量',
    `seckill_price`   DECIMAL(10,2) NOT NULL COMMENT '秒杀成交价',
    `amount`          DECIMAL(10,2) NOT NULL COMMENT '成交总金额',
    `order_id`                    BIGINT       DEFAULT NULL COMMENT '业务订单ID',
    `order_no`                    VARCHAR(50)  DEFAULT NULL COMMENT '业务订单号',
    `expire_time`                 DATETIME     DEFAULT NULL COMMENT '支付过期时间',
    `materialize_status`          VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT '业务订单物化状态',
    `materialize_retry_count`     INT          NOT NULL DEFAULT 0 COMMENT '业务订单物化重试次数',
    `materialize_next_retry_time` DATETIME     DEFAULT NULL COMMENT '业务订单物化下次重试时间',
    `materialize_error`           VARCHAR(500) DEFAULT NULL COMMENT '业务订单物化最近错误',
    `release_status`              VARCHAR(20)  NOT NULL DEFAULT 'NONE' COMMENT '库存释放状态',
    `release_reason`              VARCHAR(50)  DEFAULT NULL COMMENT '库存释放业务原因',
    `release_mode`                VARCHAR(20)  DEFAULT NULL COMMENT '库存释放模式：REOPEN/PERMANENT',
    `release_retry_count`         INT          NOT NULL DEFAULT 0 COMMENT '库存释放重试次数',
    `release_next_retry_time`     DATETIME     DEFAULT NULL COMMENT '库存释放下次重试时间',
    `release_error`               VARCHAR(500) DEFAULT NULL COMMENT '库存释放最近错误',
    `status`          VARCHAR(20)   NOT NULL DEFAULT 'CREATED' COMMENT '状态：CREATED 已创建待支付 / CANCELLED 已取消',
    `create_time`     DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`     DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_seckill_no` (`seckill_no`),
    KEY `idx_activity_user` (`activity_id`, `user_id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_activity_id` (`activity_id`),
    KEY `idx_materialize_claim` (`release_status`, `materialize_status`, `materialize_next_retry_time`, `id`),
    KEY `idx_release_claim` (`release_status`, `release_next_retry_time`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀订单表';

-- 二级 DLQ 隔离表：终点消费者只持久化，不自动回投主 Topic。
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
    `status`            VARCHAR(20)  NOT NULL COMMENT 'PENDING / QUARANTINED / REPLAYING / REPLAYED / REPLAY_FAILED',
    `replay_batch_id`   VARCHAR(64)  DEFAULT NULL COMMENT '回放批次ID',
    `replay_operator_id` BIGINT      DEFAULT NULL COMMENT '回放操作者ID',
    `replay_reason`     VARCHAR(500) DEFAULT NULL COMMENT '回放原因',
    `replay_error`      VARCHAR(500) DEFAULT NULL COMMENT '回放错误',
    `store_time`        DATETIME     NOT NULL COMMENT 'Broker 存储时间',
    `create_time`       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '隔离时间',
    `update_time`       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_dlq_broker_message_id` (`broker_message_id`),
    KEY `idx_dlq_status_store` (`status`, `store_time`, `id`),
    KEY `idx_dlq_replay_batch` (`replay_batch_id`, `id`),
    KEY `idx_dlq_seckill_no` (`seckill_no`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀二级DLQ隔离消息';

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
