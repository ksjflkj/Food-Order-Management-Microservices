-- Review service database
SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS `review_db`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE `review_db`;

CREATE TABLE IF NOT EXISTS `review` (
    `id`                  BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `order_id`            BIGINT        NOT NULL COMMENT '订单ID',
    `user_id`             BIGINT        NOT NULL COMMENT '用户ID',
    `merchant_id`         BIGINT        NOT NULL COMMENT '商户ID',
    `rating`              INT           NOT NULL DEFAULT 5 COMMENT '评分（1-5）',
    `content`             VARCHAR(1000) DEFAULT NULL COMMENT '评论内容',
    `merchant_reply`      VARCHAR(1000) DEFAULT NULL COMMENT '商家回复',
    `merchant_reply_time` DATETIME      DEFAULT NULL COMMENT '商家回复时间',
    `follow_up_content`   VARCHAR(1000) DEFAULT NULL COMMENT '用户追评',
    `follow_up_time`      DATETIME      DEFAULT NULL COMMENT '追评时间',
    `status`              INT           NOT NULL DEFAULT 1 COMMENT '状态：1正常 0屏蔽',
    `create_time`         DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`         DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_order_id` (`order_id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_merchant_status_created_id` (`merchant_id`, `status`, `create_time`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='评论表';
