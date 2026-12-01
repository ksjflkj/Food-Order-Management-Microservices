-- Add ShedLock table for distributed scheduled-task locking in payment_db.
SET NAMES utf8mb4;

USE `payment_db`;

-- 表名与列名是 ShedLock JdbcTemplateLockProvider 的默认约定（name / lock_until / locked_at / locked_by），
-- 改名需要同时在 SchedulerLockConfig 里配 withTableName/withColumnNames，故保持默认。
--
-- 精度必须到毫秒：provider 在 usingDbTime 模式下用 UTC_TIMESTAMP(3) 取当前时间并与 lock_until 比较，
-- 列若只到秒，锁到期判断会被截断到秒边界。
--
-- 存的是 **UTC** 而不是 Asia/Shanghai：时间由 UTC_TIMESTAMP(3) 在库内生成、也只在库内比较，
-- 不经过应用时区。排查时按 UTC 读这两列，不要按本地时间理解。
CREATE TABLE IF NOT EXISTS `shedlock` (
    `name`       VARCHAR(64)  NOT NULL COMMENT '锁名，对应 @SchedulerLock 的 name',
    `lock_until` TIMESTAMP(3) NOT NULL COMMENT '锁到期时间（UTC，由库内 UTC_TIMESTAMP(3) 生成）',
    `locked_at`  TIMESTAMP(3) NOT NULL COMMENT '获取锁的时间（UTC）',
    `locked_by`  VARCHAR(255) NOT NULL COMMENT '持有者标识，仅用于排查',
    PRIMARY KEY (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='定时任务分布式锁';
