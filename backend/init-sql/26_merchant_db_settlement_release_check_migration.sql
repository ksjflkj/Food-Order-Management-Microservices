-- 依赖 02_merchant_db.sql；业务启用前还须安装 V17 账期结算协议。
CREATE TABLE IF NOT EXISTS merchant_db.merchant_settlement_release_check (
    order_id BIGINT NOT NULL COMMENT '待释放订单身份',
    next_check_at DATETIME(6) NOT NULL COMMENT '订单授权查询的领取租约与下次重试时间，UTC',
    PRIMARY KEY (order_id),
    KEY idx_release_check_due (next_check_at, order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='先按行领取再远程核对，避免待审核订单占满释放扫描批次';
-- 幂等：可重复执行；此表不代表订单已授权或资金已释放。
