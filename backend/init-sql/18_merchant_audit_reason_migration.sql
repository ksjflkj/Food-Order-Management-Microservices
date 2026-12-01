-- 为已有 merchant 表补充审核驳回理由。
-- 幂等：已存在该列时不重复执行 ALTER，适用于已初始化的 MySQL 数据卷。
SET NAMES utf8mb4;
USE `merchant_db`;

SET @merchant_reject_reason_column_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'merchant'
      AND COLUMN_NAME = 'reject_reason'
);
SET @merchant_reject_reason_column_sql := IF(
    @merchant_reject_reason_column_exists = 0,
    'ALTER TABLE `merchant` ADD COLUMN `reject_reason` VARCHAR(500) DEFAULT NULL COMMENT ''审核驳回理由'' AFTER `business_license`',
    'SELECT 1'
);
PREPARE _merchant_audit_reason_migration FROM @merchant_reject_reason_column_sql;
EXECUTE _merchant_audit_reason_migration;
DEALLOCATE PREPARE _merchant_audit_reason_migration;
