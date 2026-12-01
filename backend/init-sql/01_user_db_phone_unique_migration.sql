-- Promote user.phone from a plain index to a unique index.
-- 背景：注册/换绑手机号都是"先 selectOne 查重、再 insert/update"，并发下两个请求可同时通过查重各自落库，
-- 产生同手机号多账号。随后 login / sendResetCode / resetPassword 均按 phone 做 selectOne，
-- 会抛 TooManyResultsException 或命中错误账号——手机号找回密码对这批账号不可用，甚至给错误账号改密码。
-- 修复：把 idx_phone 提升为唯一索引，由数据库兜底；代码侧捕获 DuplicateKeyException 转友好提示。
-- 注意：phone 允许为 NULL，MySQL 唯一索引不约束 NULL（多行 NULL 合法），故不影响未填手机号的账号。
-- 前置脚本：01_user_db.sql（提供 user）。
SET NAMES utf8mb4;
USE `user_db`;

-- 1. 前置校验：存量若已有重复手机号，唯一索引无法建立。
--    这里主动中止并报错，而不是自动改数据——手机号是真实用户资产，
--    合并/清理哪一个账号属于业务决策，必须人工确认后再重跑本脚本。
SET @duplicate_phone_count := (
    SELECT COUNT(*)
    FROM (
        SELECT `phone`
        FROM `user`
        WHERE `phone` IS NOT NULL
        GROUP BY `phone`
        HAVING COUNT(*) > 1
    ) duplicated
);
-- MySQL 不支持 PREPARE SIGNAL；通过单语句过程保留明确的 45000 拒绝码。
-- 空字符串同样受唯一约束，不能绕过前置校验后才在 ADD INDEX 中失败。
DROP PROCEDURE IF EXISTS `__user_phone_duplicate_guard`;
CREATE PROCEDURE `__user_phone_duplicate_guard`()
SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Duplicate non-null phone values block uk_phone; resolve conflicts before retrying';
SET @duplicate_phone_guard_sql := IF(
    @duplicate_phone_count > 0,
    'CALL `__user_phone_duplicate_guard`()',
    'SELECT 1'
);
PREPARE duplicate_phone_guard_stmt FROM @duplicate_phone_guard_sql;
EXECUTE duplicate_phone_guard_stmt;
DEALLOCATE PREPARE duplicate_phone_guard_stmt;
DROP PROCEDURE IF EXISTS `__user_phone_duplicate_guard`;

-- 2. 先建唯一索引，成功后才删除旧查询索引，避免意外失败让旧库失去查询索引。
SET @uk_phone_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'user'
      AND INDEX_NAME = 'uk_phone'
);
SET @add_uk_phone_sql := IF(
    @uk_phone_exists = 0,
    'ALTER TABLE `user` ADD UNIQUE KEY `uk_phone` (`phone`)',
    'SELECT 1'
);
PREPARE add_uk_phone_stmt FROM @add_uk_phone_sql;
EXECUTE add_uk_phone_stmt;
DEALLOCATE PREPARE add_uk_phone_stmt;

-- 3. 唯一索引也支持手机号查询；确认建立后回收旧普通索引。
SET @idx_phone_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'user'
      AND INDEX_NAME = 'idx_phone'
);
SET @drop_idx_phone_sql := IF(
    @idx_phone_exists > 0,
    'ALTER TABLE `user` DROP INDEX `idx_phone`',
    'SELECT 1'
);
PREPARE drop_idx_phone_stmt FROM @drop_idx_phone_sql;
EXECUTE drop_idx_phone_stmt;
DEALLOCATE PREPARE drop_idx_phone_stmt;

-- 幂等：可重复执行；冲突不会自动合并账号或改写手机号。
