-- Add ShedLock storage for order lifecycle scans to an existing order_db.
SET NAMES utf8mb4;

USE `order_db`;

-- Keep the default ShedLock names/columns so OrderSchedulerLockConfig can use the
-- provider without a custom table mapping. Millisecond precision is required by
-- usingDbTime(), which compares lock expiry using UTC_TIMESTAMP(3).
CREATE TABLE IF NOT EXISTS `shedlock` (
    `name`       VARCHAR(64)  NOT NULL COMMENT '锁名，对应 @SchedulerLock 的 name',
    `lock_until` TIMESTAMP(3) NOT NULL COMMENT '锁到期时间（UTC）',
    `locked_at`  TIMESTAMP(3) NOT NULL COMMENT '获取锁的时间（UTC）',
    `locked_by`  VARCHAR(255) NOT NULL COMMENT '持有者标识，仅用于排查',
    PRIMARY KEY (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单定时任务分布式锁';
