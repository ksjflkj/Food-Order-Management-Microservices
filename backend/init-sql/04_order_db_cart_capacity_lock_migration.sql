-- Add the stable per-user cart-capacity lock for existing order_db installs.
-- Rows are materialized lazily by order-service, so this migration is safe for
-- databases that already contain cart rows and does not need a cart backfill.
SET NAMES utf8mb4;

USE `order_db`;

CREATE TABLE IF NOT EXISTS `cart_capacity_lock` (
    `user_id`     BIGINT NOT NULL COMMENT '用户ID',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '锁行创建时间',
    PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='购物车容量并发锁';

-- 幂等：可重复执行。CREATE TABLE IF NOT EXISTS，无存量回填。
