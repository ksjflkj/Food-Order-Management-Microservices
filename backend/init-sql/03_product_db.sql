-- Product service database
SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS `product_db`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE `product_db`;

CREATE TABLE IF NOT EXISTS `dish_category` (
    `id`          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `merchant_id` BIGINT      NOT NULL COMMENT '商户ID',
    `name`        VARCHAR(50) NOT NULL COMMENT '分类名称',
    `sort_order`  INT         DEFAULT 0 COMMENT '排序',
    `create_time` DATETIME    DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME    DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_merchant_id` (`merchant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='菜品分类表';

CREATE TABLE IF NOT EXISTS `dish` (
    `id`             BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `merchant_id`    BIGINT        NOT NULL COMMENT '商户ID',
    `category_id`    BIGINT        DEFAULT NULL COMMENT '分类ID',
    `name`           VARCHAR(100)  NOT NULL COMMENT '菜品名称',
    `image`          VARCHAR(500)  DEFAULT NULL COMMENT '菜品图片',
    `price`          DECIMAL(10,2) NOT NULL COMMENT '售价',
    `original_price` DECIMAL(10,2) DEFAULT NULL COMMENT '原价',
    `description`    VARCHAR(500)  DEFAULT NULL COMMENT '描述',
    `status`         INT           NOT NULL DEFAULT 1 COMMENT '状态：1上架 0下架',
    `sales`          INT           DEFAULT 0 COMMENT '销量',
    `stock`          INT           DEFAULT -1 COMMENT '库存，-1表示不限',
    `create_time`    DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`    DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_merchant_id` (`merchant_id`),
    KEY `idx_category_id` (`category_id`),
    KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='菜品表';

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
CREATE TABLE IF NOT EXISTS `seckill_stock_reservation` (
    `id`                BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `reservation_no`    VARCHAR(80) NOT NULL COMMENT '秒杀库存预占单号',
    `activity_id`       BIGINT      NOT NULL COMMENT '秒杀活动ID',
    `dish_id`           BIGINT      NOT NULL COMMENT '菜品ID',
    `reserved_quantity` INT         NOT NULL COMMENT '预占数量',
    `consumed_quantity` INT         NOT NULL DEFAULT 0 COMMENT '已消费数量',
    `released_quantity` INT         NOT NULL DEFAULT 0 COMMENT '已释放数量',
    `unlimited_stock`   TINYINT     NOT NULL DEFAULT 0 COMMENT '是否为无限库存：0否 1是',
    `status`            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT '预占状态',
    `create_time`       DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`       DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_reservation_no` (`reservation_no`),
    KEY `idx_activity_id` (`activity_id`),
    CONSTRAINT `chk_seckill_reservation_quantities` CHECK (
        `reserved_quantity` >= 0
        AND `consumed_quantity` >= 0
        AND `released_quantity` >= 0
        AND `consumed_quantity` + `released_quantity` <= `reserved_quantity`
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀库存预占账本';

CREATE TABLE IF NOT EXISTS `seckill_stock_consumption` (
    `id`             BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `reservation_id` BIGINT      NOT NULL COMMENT '库存预占ID',
    `seckill_no`     VARCHAR(50) NOT NULL COMMENT '秒杀单号',
    `order_id`       BIGINT      DEFAULT NULL COMMENT '业务订单ID',
    `quantity`       INT         NOT NULL COMMENT '消费数量',
    `status`         VARCHAR(20) NOT NULL DEFAULT 'CONSUMED' COMMENT '消费状态',
    `create_time`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_consumption_seckill_no` (`seckill_no`),
    KEY `idx_reservation_id` (`reservation_id`),
    CONSTRAINT `chk_seckill_consumption_quantity` CHECK (`quantity` > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀库存消费账本';

CREATE TABLE IF NOT EXISTS `seckill_stock_release` (
    `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `reservation_id` BIGINT       NOT NULL COMMENT '库存预占ID',
    `release_no`     VARCHAR(100) NOT NULL COMMENT '库存释放幂等单号',
    `release_type`   VARCHAR(20)  NOT NULL COMMENT '释放类型',
    `quantity`       INT          NOT NULL COMMENT '释放数量',
    `create_time`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_release_no` (`release_no`),
    KEY `idx_reservation_id` (`reservation_id`),
    CONSTRAINT `chk_seckill_release_quantity` CHECK (`quantity` >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀库存释放账本';
