-- 依赖 04_order_db.sql；业务启用前还须安装 V9 独立售后和 V19 处理协议。
CREATE TABLE IF NOT EXISTS order_db.order_settlement_release_authorization (
    order_id BIGINT NOT NULL COMMENT '与售后申请共用订单锁的永久释放授权',
    merchant_id BIGINT NOT NULL COMMENT '原订单商家',
    rule_version VARCHAR(64) NOT NULL COMMENT '原冻结结算规则',
    account_version BIGINT NOT NULL COMMENT '授权时的售后账户版本',
    authorized_at DATETIME(6) NOT NULL COMMENT '授权持久化时间，UTC；不是到账时间',
    PRIMARY KEY (order_id),
    KEY idx_release_authorization_merchant (merchant_id, order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='售后与仲裁关闭后的结算释放许可，不触发退款';
-- 幂等：可重复执行；不为历史订单补造释放授权。
