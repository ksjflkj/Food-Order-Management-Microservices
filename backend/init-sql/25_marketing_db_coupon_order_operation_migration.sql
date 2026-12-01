-- 前置脚本：05_marketing_db.sql。
-- 空退券也要保留订单取消终态；核销结果与请求参数一同保存，用于响应丢失后的重放。
SET NAMES utf8mb4;
USE `marketing_db`;

CREATE TABLE IF NOT EXISTS `coupon_order_operation` (
    `order_id`        BIGINT        NOT NULL COMMENT '订单ID，同时作为核销/退券的幂等键',
    `user_id`         BIGINT        NOT NULL COMMENT '订单所属用户ID',
    `status`          VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING-事务内待处理 USED-已核销 CANCELLED-已取消',
    `coupon_id`       BIGINT        DEFAULT NULL COMMENT '首次核销的优惠券模板ID',
    `coupon_user_id`  BIGINT        DEFAULT NULL COMMENT '首次核销的用户持券ID',
    `merchant_id`     BIGINT        DEFAULT NULL COMMENT '首次核销请求中的商家ID',
    `order_amount`    DECIMAL(10,2) DEFAULT NULL COMMENT '首次核销请求中的订单金额',
    `discount_amount` DECIMAL(10,2) DEFAULT NULL COMMENT '首次核销成功返回的优惠金额',
    `create_time`     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`order_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单优惠券操作及取消终态';

-- 幂等：可重复执行。历史已核销持券保留原状，原优惠金额无法从可变模板可靠回填。
