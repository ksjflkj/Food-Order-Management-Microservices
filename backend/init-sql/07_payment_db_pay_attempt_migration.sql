-- Migration: add pay_attempt to payment_order (P1-2 CLOSED 支付单重开).
-- 背景：payment_order 上有 uk_order_id，一个订单只能有一条支付单；余额不足 → 超时关单（CLOSED）
-- 之后既无法新建支付单，也没有 CLOSED→PAYING 的重开路径，用户充值后再付进入死区。
-- 重开本身只是一次 CAS，但钱包幂等键原先是稳定的 WALLET_PAY_ORDER_{orderId}：
-- 若重开后仍复用同一幂等键，钱包会把新的支付请求当成上一次已完成的请求直接返回旧流水，
-- 结果是「没有真扣钱却把支付单标成 PAID」。故引入 pay_attempt（支付尝试序号，从 1 递增），
-- 每次重开 +1，钱包幂等键改为 WALLET_PAY_ORDER_{orderId}_ATTEMPT_{n}，让每一轮尝试各自独立幂等。
-- 幂等：可重复执行。

SET NAMES utf8mb4;
USE `payment_db`;

SET @pay_attempt_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'payment_order'
      AND COLUMN_NAME = 'pay_attempt'
);
SET @pay_attempt_sql := IF(
    @pay_attempt_exists = 0,
    'ALTER TABLE `payment_order` ADD COLUMN `pay_attempt` INT NOT NULL DEFAULT 1 COMMENT ''支付尝试序号，从1递增；关单重开时+1，用于隔离钱包幂等键'' AFTER `status`',
    'SELECT 1'
);
PREPARE _migration FROM @pay_attempt_sql;
EXECUTE _migration;
DEALLOCATE PREPARE _migration;

-- 存量数据：既有支付单都只经历过一轮尝试，DEFAULT 1 即为正确值；
-- 显式回填 NULL（历史上若曾允许 NULL）以保证列语义一致。
UPDATE `payment_order` SET `pay_attempt` = 1 WHERE `pay_attempt` IS NULL;
