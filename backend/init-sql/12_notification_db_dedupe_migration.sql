-- Migration: add dedupe_key unique constraint to notification (P2-30 通知重复投递).
-- 背景：通知创建原先是「直接 insert」，idx_biz 只是普通索引，没有任何幂等约束。
-- 而订单侧的通知已改为走 outbox 事件驱动（P1-7/P1-8），outbox 语义是 at-least-once：
-- 事件重投、PROCESSING 陈旧回收、通知远程调用超时后重试，都会让同一业务事件
-- 再次调用 /internal/notifications —— 每一次都会插出一条新通知。
-- 结果是用户/商家看到重复的「订单已取消」「新订单待接单」，且未读数虚高。
--
-- 方案：新增 dedupe_key 列 + 唯一索引，由服务端按「显式 requestNo 优先，否则由
-- (receiver_type, receiver_id, biz_type, biz_id, category, title) 派生签名」计算。
-- 派生方案的好处是两个调用方（order-service / merchant-service）无需改动即可获得幂等，
-- 不必给十余个 notifyXxx 方法逐一穿透传参。
-- 服务端捕获 DuplicateKeyException 后视为「该通知已创建」返回既有记录（幂等成功），
-- 而不是报错——否则 outbox 会把「重复」当失败而无限重试。
--
-- 幂等：可重复执行。
-- 前置脚本：12_notification_db.sql（提供 notification）。

SET NAMES utf8mb4;
USE `notification_db`;

-- 1. 新增 dedupe_key 列。
SET @notification_dedupe_column_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'notification'
      AND COLUMN_NAME = 'dedupe_key'
);
SET @notification_dedupe_column_sql := IF(
    @notification_dedupe_column_exists = 0,
    'ALTER TABLE `notification` ADD COLUMN `dedupe_key` VARCHAR(191) NULL COMMENT ''通知幂等键：显式请求号或按接收人+业务+类别+标题派生的签名'' AFTER `biz_id`',
    'SELECT 1'
);
PREPARE _migration FROM @notification_dedupe_column_sql;
EXECUTE _migration;
DEALLOCATE PREPARE _migration;

-- 2. 回填存量数据的 dedupe_key。
--    存量里可能本就有重复通知（这正是本次要修的问题），若直接按派生规则回填会撞唯一键。
--    故回填时对同一签名的多行追加 id 后缀，保留全部历史数据不做删除——
--    通知是用户可见的历史记录，静默删除会让用户的消息列表凭空少条目。
--    唯一约束只对「今后新建」生效，这是有意的取舍。
UPDATE `notification`
-- 所有原字段都可能达到各自合法上限；先哈希签名，避免拼接后超过 191 字符而中断迁移。
SET `dedupe_key` = CONCAT('LEGACY:', SHA2(CONCAT_WS('|',
        COALESCE(`receiver_type`, ''),
        COALESCE(CAST(`receiver_id` AS CHAR), 'ALL'),
        COALESCE(`biz_type`, ''),
        COALESCE(CAST(`biz_id` AS CHAR), ''),
        COALESCE(`category`, ''),
        COALESCE(`title`, '')), 256), ':', CAST(`id` AS CHAR))
WHERE `dedupe_key` IS NULL;

-- 3. 建唯一索引。NULL 不参与唯一约束，故未来若有刻意不做幂等的通知可传 NULL。
SET @notification_dedupe_uk_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'notification'
      AND INDEX_NAME = 'uk_notification_dedupe_key'
);
SET @notification_dedupe_uk_sql := IF(
    @notification_dedupe_uk_exists = 0,
    'ALTER TABLE `notification` ADD UNIQUE KEY `uk_notification_dedupe_key` (`dedupe_key`)',
    'SELECT 1'
);
PREPARE _migration FROM @notification_dedupe_uk_sql;
EXECUTE _migration;
DEALLOCATE PREPARE _migration;

-- 幂等：可重复执行；已有业务/历史幂等键保持原值。
