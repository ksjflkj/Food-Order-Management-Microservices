-- Add stock deduct idempotency log table for existing product_db.
-- 库存扣减幂等日志：以 (order_id, dish_id) 唯一约束保证同一订单同一菜品只扣减一次。
-- 与 stock_restore_log 对称——原先 deductStock 不带 orderId，Feign 超时后调用方无法区分
-- 「下游已扣成功」与「确实没扣」：不重试则库存永久少记，重试则二次扣减。带幂等键后可安全重试。
SET NAMES utf8mb4;

USE `product_db`;

CREATE TABLE IF NOT EXISTS `stock_deduct_log` (
    `id`          BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `order_id`    BIGINT   NOT NULL COMMENT '订单ID',
    `dish_id`     BIGINT   NOT NULL COMMENT '菜品ID',
    `quantity`    INT      NOT NULL COMMENT '扣减数量',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_dish` (`order_id`, `dish_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='库存扣减幂等日志表';
