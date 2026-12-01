-- Add stock restore idempotency log table for existing product_db.
-- 库存回补幂等日志：以 (order_id, dish_id) 唯一约束保证同一订单同一菜品只回补一次，
-- 防止取消/退款补偿被重试时库存虚增。
SET NAMES utf8mb4;

USE `product_db`;

CREATE TABLE IF NOT EXISTS `stock_restore_log` (
    `id`          BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `order_id`    BIGINT   NOT NULL COMMENT '订单ID',
    `dish_id`     BIGINT   NOT NULL COMMENT '菜品ID',
    `quantity`    INT      NOT NULL COMMENT '回补数量（同一订单同一菜品的合计）',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_dish` (`order_id`, `dish_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='库存回补幂等日志表';
