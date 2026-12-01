-- 依赖 05_marketing_db.sql；逐售后积分启用前须先安装 V12__partial_refund_points.sql。
-- 此文件用于首次建卷；已有环境使用 V21__point_credit_reserve.sql，不改写既有奖励或债务。
CREATE TABLE IF NOT EXISTS marketing_db.point_credit_reserve (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '暂存奖励身份',
    user_id BIGINT NOT NULL COMMENT '原积分账户锚点',
    credit_source VARCHAR(100) NOT NULL COMMENT '原订单或签到奖励来源，不生成新奖励',
    reserved_points INT NOT NULL COMMENT '该来源首次暂存积分',
    remaining_points INT NOT NULL COMMENT '尚未抵扣或释放的不可花积分',
    released_points INT NOT NULL DEFAULT 0 COMMENT '债务清零后转入余额的积分，不再增加累计获得',
    next_check_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '有界恢复领取及失败重试时间',
    create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '原暂存时间',
    update_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '恢复更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_point_credit_source (user_id, credit_source),
    KEY idx_point_credit_due (next_check_at, id),
    CONSTRAINT chk_point_credit_reserve CHECK (
        reserved_points > 0 AND remaining_points >= 0 AND released_points >= 0
        AND remaining_points + released_points <= reserved_points
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='追偿分页未完成时按原奖励来源暂存，不进入可兑换余额';
-- 幂等：可重复执行；不猜测回填历史可用积分的奖励来源。
