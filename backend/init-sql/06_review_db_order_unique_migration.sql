-- Enforce one review per order for existing review_db.
-- 原 `idx_order_id` 是普通索引，saveReview 的「先查存在性再插入」在并发下会让同一订单落多条评价，
-- 且每条都会被 updateMerchantRating 计入均值 → 可定向刷高/刷低商家评分。改为唯一索引做最后防线。
SET NAMES utf8mb4;

USE `review_db`;

-- 幂等执行：仅当唯一索引尚不存在时才处理（重复初始化不报错）。
SET @uk_exists := (
    SELECT COUNT(*)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = 'review_db'
      AND TABLE_NAME = 'review'
      AND INDEX_NAME = 'uk_order_id'
);

-- 先清理存量重复数据：同一 order_id 仅保留 id 最小的一条，否则唯一索引无法建立。
SET @cleanup_sql := IF(@uk_exists = 0,
    'DELETE r FROM review r
       JOIN (SELECT order_id, MIN(id) AS keep_id
               FROM review
              GROUP BY order_id
             HAVING COUNT(*) > 1) dup
         ON r.order_id = dup.order_id
      WHERE r.id <> dup.keep_id',
    'DO 0');
PREPARE stmt FROM @cleanup_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 建唯一索引并回收被其前缀覆盖的普通索引。
SET @add_uk_sql := IF(@uk_exists = 0,
    'ALTER TABLE review ADD UNIQUE KEY `uk_order_id` (`order_id`)',
    'DO 0');
PREPARE stmt FROM @add_uk_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists := (
    SELECT COUNT(*)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = 'review_db'
      AND TABLE_NAME = 'review'
      AND INDEX_NAME = 'idx_order_id'
);
SET @drop_idx_sql := IF(@idx_exists > 0,
    'ALTER TABLE review DROP INDEX `idx_order_id`',
    'DO 0');
PREPARE stmt FROM @drop_idx_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
