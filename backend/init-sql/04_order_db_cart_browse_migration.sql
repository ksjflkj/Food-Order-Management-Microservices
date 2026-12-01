-- Bound cart browse/order queries by the user's creation order.
-- Safe to run after 04_order_db.sql on existing installations.
USE `order_db`;

SET @cart_browse_index_rows := (
    SELECT COUNT(*)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'cart'
      AND index_name = 'idx_cart_user_create'
);

SET @cart_browse_index_matching_rows := (
    SELECT COUNT(*)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'cart'
      AND index_name = 'idx_cart_user_create'
      AND (
          (seq_in_index = 1 AND column_name = 'user_id')
          OR (seq_in_index = 2 AND column_name = 'create_time')
          OR (seq_in_index = 3 AND column_name = 'id')
      )
);

SET @cart_browse_index_valid := IF(
    @cart_browse_index_rows = 3
    AND @cart_browse_index_matching_rows = 3,
    1,
    0
);

-- A same-named index with a different column order is not sufficient: the
-- browse/order LIMIT queries depend on this exact left-prefix ordering.
SET @cart_browse_index_sql := IF(
    @cart_browse_index_valid = 1,
    'SELECT 1',
    IF(
        @cart_browse_index_rows = 0,
        'ALTER TABLE `cart` ADD KEY `idx_cart_user_create` (`user_id`, `create_time`, `id`)',
        'ALTER TABLE `cart` DROP INDEX `idx_cart_user_create`, ADD KEY `idx_cart_user_create` (`user_id`, `create_time`, `id`)'
    )
);

PREPARE cart_browse_index_stmt FROM @cart_browse_index_sql;
EXECUTE cart_browse_index_stmt;
DEALLOCATE PREPARE cart_browse_index_stmt;

-- 幂等：可重复执行。索引存在性经 information_schema 探测，且额外校验列顺序
-- （同名但列序不同会先 DROP 再重建），重复执行不会报错也不会留下错误索引。
