-- Migration: 钱包支付三方对账（台账 R-4：钱包对账「只认类型不认金额」，且无独立对账系统兜底）。
-- 背景：PaymentServiceImpl.findWalletDebit 刻意不校验金额——金额不符但类型为 PAY 说明钱确实扣了，
-- 那时按「未扣款」关单会让用户钱被扣却没有订单，比放行更糟。所以放行是正确的取舍，
-- 但它留下的窟窿是：异常金额流水（历史占位攻击残留、bug 写入）会被静默放行为有效支付，无人告警。
-- 本迁移为独立对账链路建表：payment_reconcile_record 既是对账结论的落库，也是对外的「对账报告」，
-- 差异行可直接用 verdict 过滤出来（验收口径：构造金额不符的 PAY 流水能在报告中显式暴露）。
--
-- 依赖：需先执行 07_payment_db_pay_attempt_migration.sql（对账按 pay_no + pay_attempt 粒度勾稽，
-- 每一轮支付尝试有各自独立的钱包幂等键，必须分开对账）。
-- 幂等：可重复执行。

SET NAMES utf8mb4;
USE `payment_db`;

-- 对账报告表。一行 = 一个（支付单, 支付尝试）的最新对账结论。
-- 用唯一键收敛而非追加流水：对账是可重复执行的读取动作，同一笔反复对账应当覆盖结论而不是刷屏；
-- 需要「差异何时第一次被发现」时看 create_time，需要「最近一次核对」时看 checked_time。
CREATE TABLE IF NOT EXISTS `payment_reconcile_record` (
    `id`                BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `pay_no`            VARCHAR(50)   NOT NULL COMMENT '支付单号',
    `pay_attempt`       INT           NOT NULL COMMENT '支付尝试序号，与钱包幂等键一一对应',
    `order_id`          BIGINT        NOT NULL COMMENT '订单ID',
    `user_id`           BIGINT        NOT NULL COMMENT '用户ID',
    `wallet_request_no` VARCHAR(120)  NOT NULL COMMENT '钱包扣款幂等请求号（对账入口键）',
    `verdict`           VARCHAR(40)   NOT NULL COMMENT '对账结论：MATCHED/AMOUNT_MISMATCH/WALLET_DEBIT_MISSING/WALLET_TYPE_MISMATCH/ORDER_AMOUNT_MISMATCH/ORDER_SNAPSHOT_MISSING/ORDER_NOT_PAID/UNKNOWN',
    `payment_amount`    DECIMAL(10,2) NOT NULL COMMENT '支付单金额',
    `wallet_amount`     DECIMAL(12,2) DEFAULT NULL COMMENT '钱包流水金额，未查到时为空',
    `order_amount`      DECIMAL(10,2) DEFAULT NULL COMMENT '订单快照金额，未查到时为空',
    `detail`            VARCHAR(500)  DEFAULT NULL COMMENT '差异说明',
    `checked_time`      DATETIME      NOT NULL COMMENT '最近一次对账时间',
    `create_time`       DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`       DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_pay_no_attempt` (`pay_no`, `pay_attempt`),
    KEY `idx_verdict_checked` (`verdict`, `checked_time`),
    KEY `idx_order_id` (`order_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='钱包支付三方对账报告表';

-- 对账扫描索引。取数条件是 status + channel + paid_time 区间：
-- payment_order 原有 idx_status 只能过滤状态，余额支付单在 PAID 里占比高，
-- 没有这个复合索引时对账扫描会退化成按 status 取一大片再回表过滤时间。
SET @reconcile_scan_index_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'payment_order'
      AND INDEX_NAME = 'idx_reconcile_scan'
);
SET @reconcile_scan_index_sql := IF(
    @reconcile_scan_index_exists = 0,
    'ALTER TABLE `payment_order` ADD INDEX `idx_reconcile_scan` (`status`, `channel`, `paid_time`)',
    'SELECT 1'
);
PREPARE _migration FROM @reconcile_scan_index_sql;
EXECUTE _migration;
DEALLOCATE PREPARE _migration;
