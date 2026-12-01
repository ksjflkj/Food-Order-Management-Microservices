-- Add per-user coupon-hold sequence + unique constraint to enforce eachLimit atomically.
-- 背景：优惠券"每人限领"原先靠"先 count 再 insert"实现，并发下存在 TOCTOU 竞态可突破限领。
-- 修复方案在 coupon_user 上引入 seq（该用户持有同一 coupon 的第几张，从 1 递增），
-- 并对 (user_id, coupon_id, seq) 建唯一索引：并发领取会推导出相同的 seq 而触发唯一键冲突，
-- 由数据库兜底保证限领，代码侧捕获 DuplicateKeyException 转为友好提示。
-- 前置脚本：05_marketing_db.sql（提供 coupon_user）。
SET NAMES utf8mb4;
USE `marketing_db`;

-- 1. 新增 seq 列（幂等：列已存在则跳过）。存量数据统一回填为 1。
SET @coupon_user_seq_column_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'coupon_user'
      AND COLUMN_NAME = 'seq'
);
SET @coupon_user_seq_column_sql := IF(
    @coupon_user_seq_column_exists = 0,
    'ALTER TABLE `coupon_user` ADD COLUMN `seq` BIGINT NOT NULL DEFAULT 1 COMMENT ''该用户持有同一优惠券的序号，从1递增，用于每人限领唯一约束'' AFTER `coupon_id`',
    'SELECT 1'
);
PREPARE coupon_user_seq_column_stmt FROM @coupon_user_seq_column_sql;
EXECUTE coupon_user_seq_column_stmt;
DEALLOCATE PREPARE coupon_user_seq_column_stmt;

SET @coupon_user_uk_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'coupon_user'
      AND INDEX_NAME = 'uk_coupon_user_user_coupon_seq'
);

-- 2. 只在唯一约束建立前回填。上线后的序号可能有合法空缺，重跑不能改写业务事实。
SET @coupon_user_backfill_sql := IF(@coupon_user_uk_exists = 0,
    'UPDATE `coupon_user` cu
     JOIN (
         SELECT `id`, ROW_NUMBER() OVER (PARTITION BY `user_id`, `coupon_id` ORDER BY `id`) AS rn
         FROM `coupon_user`
     ) ranked ON ranked.`id` = cu.`id`
     SET cu.`seq` = ranked.rn',
    'SELECT 1');
PREPARE coupon_user_backfill_stmt FROM @coupon_user_backfill_sql;
EXECUTE coupon_user_backfill_stmt;
DEALLOCATE PREPARE coupon_user_backfill_stmt;

-- 3. 建立 (user_id, coupon_id, seq) 唯一索引（幂等：索引已存在则跳过）。
SET @coupon_user_uk_sql := IF(
    @coupon_user_uk_exists = 0,
    'ALTER TABLE `coupon_user` ADD UNIQUE KEY `uk_coupon_user_user_coupon_seq` (`user_id`, `coupon_id`, `seq`)',
    'SELECT 1'
);
PREPARE coupon_user_uk_stmt FROM @coupon_user_uk_sql;
EXECUTE coupon_user_uk_stmt;
DEALLOCATE PREPARE coupon_user_uk_stmt;

-- 幂等：可重复执行；已有唯一约束时不重新编号。
