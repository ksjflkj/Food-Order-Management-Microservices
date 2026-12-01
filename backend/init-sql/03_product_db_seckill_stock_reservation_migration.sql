-- Add durable seckill stock reservation, consumption, and release ledgers.
SET NAMES utf8mb4;
USE `product_db`;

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

CREATE TABLE IF NOT EXISTS `product_schema_migration` (
    `version`      VARCHAR(100) NOT NULL COMMENT '迁移版本',
    `applied_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '应用时间',
    PRIMARY KEY (`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品库迁移版本';

INSERT IGNORE INTO `product_schema_migration` (`version`)
VALUES ('2026-07-19-seckill-stock-reservation-v1');