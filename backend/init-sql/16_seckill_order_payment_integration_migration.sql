-- Add product stock reservation state and order/payment materialization state to seckill data.
SET NAMES utf8mb4;
USE `seckill_db`;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'merchant_name_snapshot'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `merchant_name_snapshot` VARCHAR(100) DEFAULT NULL COMMENT ''商户名称快照'' AFTER `title`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'dish_name_snapshot'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `dish_name_snapshot` VARCHAR(100) DEFAULT NULL COMMENT ''菜品名称快照'' AFTER `merchant_name_snapshot`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'dish_image_snapshot'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `dish_image_snapshot` VARCHAR(500) DEFAULT NULL COMMENT ''菜品图片快照'' AFTER `dish_name_snapshot`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'original_price_snapshot'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `original_price_snapshot` DECIMAL(10,2) DEFAULT NULL COMMENT ''菜品原价快照'' AFTER `dish_image_snapshot`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'stock_reservation_no'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `stock_reservation_no` VARCHAR(80) DEFAULT NULL COMMENT ''商品库存预占单号'' AFTER `warmup_error`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'stock_reservation_status'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `stock_reservation_status` VARCHAR(20) NOT NULL DEFAULT ''PENDING'' COMMENT ''商品库存预占状态'' AFTER `stock_reservation_no`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'stock_reservation_retry_count'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `stock_reservation_retry_count` INT NOT NULL DEFAULT 0 COMMENT ''商品库存预占重试次数'' AFTER `stock_reservation_status`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'stock_reservation_next_retry_time'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `stock_reservation_next_retry_time` DATETIME DEFAULT NULL COMMENT ''商品库存预占下次重试时间'' AFTER `stock_reservation_retry_count`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'stock_reservation_error'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `stock_reservation_error` VARCHAR(500) DEFAULT NULL COMMENT ''商品库存预占最近错误'' AFTER `stock_reservation_next_retry_time`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'stock_reserved_quantity'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `stock_reserved_quantity` INT NOT NULL DEFAULT 0 COMMENT ''商品库存已预占数量'' AFTER `stock_reservation_error`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'stock_released_quantity'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `stock_released_quantity` INT NOT NULL DEFAULT 0 COMMENT ''商品库存已释放数量'' AFTER `stock_reserved_quantity`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'terminal_fence_status'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `terminal_fence_status` VARCHAR(20) NOT NULL DEFAULT ''OPEN'' COMMENT ''终态围栏状态'' AFTER `stock_released_quantity`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_activity' AND COLUMN_NAME = 'terminal_fence_time'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_activity` ADD COLUMN `terminal_fence_time` DATETIME DEFAULT NULL COMMENT ''终态围栏时间'' AFTER `terminal_fence_status`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'address_id'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `address_id` BIGINT DEFAULT NULL COMMENT ''地址ID'' AFTER `user_id`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'contact_name'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `contact_name` VARCHAR(50) DEFAULT NULL COMMENT ''联系人姓名快照'' AFTER `address_id`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'contact_phone'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `contact_phone` VARCHAR(20) DEFAULT NULL COMMENT ''联系人电话快照'' AFTER `contact_name`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'delivery_address'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `delivery_address` VARCHAR(255) DEFAULT NULL COMMENT ''配送地址快照'' AFTER `contact_phone`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'remark'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `remark` VARCHAR(200) DEFAULT NULL COMMENT ''订单备注'' AFTER `delivery_address`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'merchant_name_snapshot'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `merchant_name_snapshot` VARCHAR(100) DEFAULT NULL COMMENT ''商户名称快照'' AFTER `remark`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'dish_name_snapshot'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `dish_name_snapshot` VARCHAR(100) DEFAULT NULL COMMENT ''菜品名称快照'' AFTER `merchant_name_snapshot`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'dish_image_snapshot'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `dish_image_snapshot` VARCHAR(500) DEFAULT NULL COMMENT ''菜品图片快照'' AFTER `dish_name_snapshot`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'original_price_snapshot'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `original_price_snapshot` DECIMAL(10,2) DEFAULT NULL COMMENT ''菜品原价快照'' AFTER `dish_image_snapshot`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'order_id'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `order_id` BIGINT DEFAULT NULL COMMENT ''业务订单ID'' AFTER `amount`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'order_no'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `order_no` VARCHAR(50) DEFAULT NULL COMMENT ''业务订单号'' AFTER `order_id`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'expire_time'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `expire_time` DATETIME DEFAULT NULL COMMENT ''支付过期时间'' AFTER `order_no`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'materialize_status'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `materialize_status` VARCHAR(20) DEFAULT NULL COMMENT ''业务订单物化状态'' AFTER `expire_time`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;

UPDATE `seckill_order`
SET `materialize_status` = 'LEGACY'
WHERE `materialize_status` IS NULL;

ALTER TABLE `seckill_order`
    MODIFY COLUMN `materialize_status` VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT '业务订单物化状态';
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'materialize_retry_count'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `materialize_retry_count` INT NOT NULL DEFAULT 0 COMMENT ''业务订单物化重试次数'' AFTER `materialize_status`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'materialize_next_retry_time'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `materialize_next_retry_time` DATETIME DEFAULT NULL COMMENT ''业务订单物化下次重试时间'' AFTER `materialize_retry_count`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'materialize_error'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `materialize_error` VARCHAR(500) DEFAULT NULL COMMENT ''业务订单物化最近错误'' AFTER `materialize_next_retry_time`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'release_status'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `release_status` VARCHAR(20) NOT NULL DEFAULT ''NONE'' COMMENT ''库存释放状态'' AFTER `materialize_error`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'release_retry_count'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `release_retry_count` INT NOT NULL DEFAULT 0 COMMENT ''库存释放重试次数'' AFTER `release_status`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'release_next_retry_time'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `release_next_retry_time` DATETIME DEFAULT NULL COMMENT ''库存释放下次重试时间'' AFTER `release_retry_count`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'release_error'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_column_exists = 0,
    'ALTER TABLE `seckill_order` ADD COLUMN `release_error` VARCHAR(500) DEFAULT NULL COMMENT ''库存释放最近错误'' AFTER `release_next_retry_time`',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_index_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order'
      AND INDEX_NAME = 'idx_materialize_claim'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_index_exists = 0,
    'ALTER TABLE `seckill_order` ADD INDEX `idx_materialize_claim` (`release_status`, `materialize_status`, `materialize_next_retry_time`, `id`)',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
SET @seckill_integration_index_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order'
      AND INDEX_NAME = 'idx_release_claim'
);
SET @seckill_integration_sql := IF(
    @seckill_integration_index_exists = 0,
    'ALTER TABLE `seckill_order` ADD INDEX `idx_release_claim` (`release_status`, `release_next_retry_time`, `id`)',
    'SELECT 1'
);
PREPARE seckill_integration_stmt FROM @seckill_integration_sql;
EXECUTE seckill_integration_stmt;
DEALLOCATE PREPARE seckill_integration_stmt;
CREATE TABLE IF NOT EXISTS `seckill_schema_migration` (
    `version`      VARCHAR(100) NOT NULL COMMENT '迁移版本',
    `applied_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '应用时间',
    PRIMARY KEY (`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='秒杀库迁移版本';

INSERT IGNORE INTO `seckill_schema_migration` (`version`)
VALUES ('2026-07-19-seckill-order-payment-integration-v1');
