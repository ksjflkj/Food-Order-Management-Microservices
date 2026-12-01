-- Add the immutable pre-change balance snapshot to wallet ledger rows.
-- Safe to run repeatedly on existing wallet_db volumes.
USE `wallet_db`;

SET @wallet_balance_before_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'wallet_transaction'
      AND COLUMN_NAME = 'balance_before'
);
SET @wallet_balance_before_sql := IF(
    @wallet_balance_before_exists = 0,
    'ALTER TABLE `wallet_transaction` ADD COLUMN `balance_before` DECIMAL(12,2) NULL COMMENT ''变动前可用余额'' AFTER `amount`',
    'SELECT 1'
);
PREPARE wallet_balance_before_stmt FROM @wallet_balance_before_sql;
EXECUTE wallet_balance_before_stmt;
DEALLOCATE PREPARE wallet_balance_before_stmt;

-- Existing rows can be reconstructed from the signed movement and the recorded after-balance.
UPDATE `wallet_transaction`
SET `balance_before` = CASE
    WHEN `type` = 'PAY' THEN `balance_after` + `amount`
    WHEN `type` IN ('RECHARGE', 'REFUND') THEN `balance_after` - `amount`
    ELSE NULL
END
WHERE `balance_before` IS NULL;

CREATE TABLE IF NOT EXISTS `wallet_schema_migration` (
    `version` VARCHAR(128) PRIMARY KEY,
    `applied_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT IGNORE INTO `wallet_schema_migration` (`version`)
VALUES ('2026-08-18-wallet-balance-before-v1');
