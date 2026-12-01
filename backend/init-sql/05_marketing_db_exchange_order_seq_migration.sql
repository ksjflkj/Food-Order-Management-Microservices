-- Add per-user exchange sequence + unique constraint to enforce eachLimit atomically.
-- 背景：积分兑换"每人限兑"原先靠"先 selectCount 再 insert"实现（TOCTOU），
-- point_exchange_order 上没有任何唯一约束兜底，并发下单用户可突破限额把高价值兑换品扫空。
-- 修复方案与优惠券限领（uk_coupon_user_user_coupon_seq）保持一致：引入 seq
-- （该用户对同一兑换项的第几次成功兑换，从 1 递增），对 (user_id, item_id, seq) 建唯一索引；
-- 并发请求会推导出相同 seq 而触发唯一键冲突，由数据库兜底保证限兑，
-- 代码侧捕获 DuplicateKeyException 转为"已达到兑换上限"。
-- 前置脚本：05_marketing_db.sql（提供 point_exchange_order）。
SET NAMES utf8mb4;
USE `marketing_db`;

-- 1. 新增 seq 列（幂等：列已存在则跳过）。
SET @exchange_order_seq_column_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'point_exchange_order'
      AND COLUMN_NAME = 'seq'
);
SET @exchange_order_seq_column_sql := IF(
    @exchange_order_seq_column_exists = 0,
    'ALTER TABLE `point_exchange_order` ADD COLUMN `seq` BIGINT NOT NULL DEFAULT 1 COMMENT ''该用户对同一兑换项的兑换序号，从1递增，用于每人限兑唯一约束'' AFTER `item_id`',
    'SELECT 1'
);
PREPARE exchange_order_seq_column_stmt FROM @exchange_order_seq_column_sql;
EXECUTE exchange_order_seq_column_stmt;
DEALLOCATE PREPARE exchange_order_seq_column_stmt;

SET @exchange_order_uk_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'point_exchange_order'
      AND INDEX_NAME = 'uk_point_exchange_order_user_item_seq'
);

-- 2. 只在唯一约束建立前回填；已上线的 SUCCESS/CANCELLED 序号和空缺必须保留。
SET @exchange_order_backfill_sql := IF(@exchange_order_uk_exists = 0,
    'UPDATE `point_exchange_order` peo
     JOIN (
         SELECT `id`, ROW_NUMBER() OVER (PARTITION BY `user_id`, `item_id`, `status` ORDER BY `id`) AS rn
         FROM `point_exchange_order`
     ) ranked ON ranked.`id` = peo.`id`
     SET peo.`seq` = ranked.rn',
    'SELECT 1');
PREPARE exchange_order_backfill_stmt FROM @exchange_order_backfill_sql;
EXECUTE exchange_order_backfill_stmt;
DEALLOCATE PREPARE exchange_order_backfill_stmt;

-- 3. 状态也参与唯一约束，使已取消的订单不占用成功兑换的序号空间。
SET @exchange_order_uk_sql := IF(
    @exchange_order_uk_exists = 0,
    'ALTER TABLE `point_exchange_order` ADD UNIQUE KEY `uk_point_exchange_order_user_item_seq` (`user_id`, `item_id`, `status`, `seq`)',
    'SELECT 1'
);
PREPARE exchange_order_uk_stmt FROM @exchange_order_uk_sql;
EXECUTE exchange_order_uk_stmt;
DEALLOCATE PREPARE exchange_order_uk_stmt;

-- 幂等：可重复执行；已有唯一约束时不重新编号。
