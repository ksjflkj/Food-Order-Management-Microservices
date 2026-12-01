-- Add SKU/spec tables for existing product_db.
SET NAMES utf8mb4;
USE `product_db`;

CREATE TABLE IF NOT EXISTS `dish_spec_group` (
    `id`          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `dish_id`     BIGINT      NOT NULL COMMENT '菜品ID',
    `name`        VARCHAR(50) NOT NULL COMMENT '规格组名称',
    `sort_order`  INT         DEFAULT 0 COMMENT '排序',
    `create_time` DATETIME    DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME    DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_dish_id` (`dish_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='菜品规格组表';

CREATE TABLE IF NOT EXISTS `dish_spec_option` (
    `id`          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `group_id`    BIGINT      NOT NULL COMMENT '规格组ID',
    `dish_id`     BIGINT      NOT NULL COMMENT '菜品ID',
    `name`        VARCHAR(50) NOT NULL COMMENT '规格项名称',
    `sort_order`  INT         DEFAULT 0 COMMENT '排序',
    `create_time` DATETIME    DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME    DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_group_id` (`group_id`),
    KEY `idx_dish_id` (`dish_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='菜品规格项表';

CREATE TABLE IF NOT EXISTS `dish_sku` (
    `id`             BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `dish_id`        BIGINT        NOT NULL COMMENT '菜品ID',
    `sku_key`        VARCHAR(255)  NOT NULL COMMENT '规格组合唯一键',
    `sku_name`       VARCHAR(255)  NOT NULL COMMENT '规格组合展示名',
    `price`          DECIMAL(10,2) NOT NULL COMMENT 'SKU售价',
    `original_price` DECIMAL(10,2) DEFAULT NULL COMMENT 'SKU原价',
    `status`         INT           NOT NULL DEFAULT 1 COMMENT '状态：1启用 0停用',
    `create_time`    DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`    DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_dish_sku_key` (`dish_id`, `sku_key`),
    KEY `idx_dish_status` (`dish_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='菜品SKU表';
