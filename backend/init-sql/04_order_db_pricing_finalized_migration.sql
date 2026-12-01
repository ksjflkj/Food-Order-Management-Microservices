-- Add pricing_finalized gate on existing order_db installations.
-- 背景（docs/2026-08-16-全面代码审查报告.md 三-1）：下单两阶段流程事务1先提交未含折扣的金额，
-- 折扣计算（多次 Feign）完成前的窗口内用户可按折扣前金额建支付单并真实扣款。
-- 新列让支付快照在定价定格前拒发。默认 1：存量行与不经两阶段流程的写入路径（秒杀物化）不受影响。
SET NAMES utf8mb4;
USE `order_db`;

SET @column_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'pricing_finalized'
);
SET @migration_sql := IF(@column_exists = 0,
    'ALTER TABLE `orders` ADD COLUMN `pricing_finalized` TINYINT(1) NOT NULL DEFAULT 1 COMMENT ''定价是否定格：0=折扣未回写，支付快照拒发；1=金额已确认'' AFTER `discount_amount`',
    'SELECT 1');
PREPARE migration_stmt FROM @migration_sql; EXECUTE migration_stmt; DEALLOCATE PREPARE migration_stmt;

INSERT IGNORE INTO `order_schema_migration` (`version`)
VALUES ('2026-08-16-pricing-finalized-v1');
