-- 前置脚本：14_seckill_db.sql、17_seckill_cancellation_reopen_migration.sql。
-- 存量迁移先允许 NULL 以便回填，但最终约束必须与新建库一致。
SET NAMES utf8mb4;
USE `seckill_db`;

UPDATE `seckill_order` so
JOIN `seckill_activity` sa ON sa.id = so.activity_id
SET so.activity_end_time = sa.end_time
WHERE so.activity_end_time IS NULL;

-- 缺少原活动时不能猜测历史截止时间；保留记录和可空结构，交由人工核对后重跑。
SET @missing_activity_end_time := (SELECT COUNT(*) FROM `seckill_order` WHERE `activity_end_time` IS NULL);
DROP PROCEDURE IF EXISTS `__seckill_end_time_guard`;
CREATE PROCEDURE `__seckill_end_time_guard`()
SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Missing legacy activity end time; reconcile orphan seckill orders before retrying';
SET @end_time_guard_sql := IF(@missing_activity_end_time > 0, 'CALL `__seckill_end_time_guard`()', 'SELECT 1');
PREPARE end_time_guard_stmt FROM @end_time_guard_sql;
EXECUTE end_time_guard_stmt;
DEALLOCATE PREPARE end_time_guard_stmt;
DROP PROCEDURE IF EXISTS `__seckill_end_time_guard`;

SET @activity_end_time_nullable := (
    SELECT IS_NULLABLE FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'seckill_order' AND COLUMN_NAME = 'activity_end_time'
);
SET @end_time_constraint_sql := IF(@activity_end_time_nullable = 'YES',
    'ALTER TABLE `seckill_order` MODIFY COLUMN `activity_end_time` DATETIME NOT NULL COMMENT ''抢购时固化的活动结束时间''',
    'SELECT 1');
PREPARE end_time_constraint_stmt FROM @end_time_constraint_sql;
EXECUTE end_time_constraint_stmt;
DEALLOCATE PREPARE end_time_constraint_stmt;

-- 幂等：可重复执行；已固化的历史时间不被活动当前值覆盖。
