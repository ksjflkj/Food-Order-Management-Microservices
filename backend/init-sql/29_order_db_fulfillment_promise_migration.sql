-- 依赖 V7 履约事实及 V28 后的版本序列；本增量不回填历史订单、不修改旧迁移。
USE order_db;
CREATE TABLE IF NOT EXISTS order_fulfillment_agreement (
 order_id BIGINT NOT NULL COMMENT '原订单身份，创建时纳管',
 agreement_version INT NOT NULL COMMENT '承诺附属协议，与履约版本独立',
 merchant_id BIGINT NOT NULL COMMENT '原所属门店',
 user_id BIGINT NOT NULL COMMENT '原下单用户',
 fulfillment_mode VARCHAR(16) NOT NULL COMMENT 'DELIVERY/PICKUP',
 rule_version VARCHAR(64) NOT NULL COMMENT '原批准规则版本',
 source_zone VARCHAR(64) NOT NULL COMMENT '旧LocalDateTime解释时区',
 max_ready_seconds BIGINT NOT NULL COMMENT '接单起允许出餐时间上限秒数',
 max_delivery_seconds BIGINT NOT NULL COMMENT '接单起允许送达时间上限秒数',
 enrolled_at_utc DATETIME(6) NOT NULL COMMENT '纳管事实UTC',
 PRIMARY KEY (order_id),
 KEY idx_fulfillment_agreement_merchant (merchant_id, order_id),
 CONSTRAINT chk_fulfillment_agreement_version CHECK (agreement_version = 1),
 CONSTRAINT chk_fulfillment_agreement_mode CHECK (fulfillment_mode IN ('DELIVERY','PICKUP')),
 CONSTRAINT chk_fulfillment_agreement_limits CHECK (max_ready_seconds > 0 AND max_delivery_seconds >= max_ready_seconds AND max_delivery_seconds <= 86400)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='原履约承诺协议及规则快照';

CREATE TABLE IF NOT EXISTS order_fulfillment_promise (
 order_id BIGINT NOT NULL COMMENT '每订单唯一原承诺',
 request_no VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT '原接单请求号',
 source VARCHAR(32) NOT NULL COMMENT 'MERCHANT_ACCEPT，不伪造下单前公示',
 accepted_by BIGINT NOT NULL COMMENT '认证接单商家账号',
 accepted_at_utc DATETIME(6) NOT NULL COMMENT '原接单时间UTC',
 promised_ready_at_utc DATETIME(6) NOT NULL COMMENT '不可覆盖的原出餐承诺UTC',
 promised_delivery_at_utc DATETIME(6) NULL COMMENT '配送原送达承诺UTC，自提为空',
 PRIMARY KEY (order_id),
 KEY idx_fulfillment_promise_ready (promised_ready_at_utc, order_id),
 KEY idx_fulfillment_promise_delivery (promised_delivery_at_utc, order_id),
 CONSTRAINT chk_fulfillment_promise_source CHECK (source = 'MERCHANT_ACCEPT'),
 CONSTRAINT chk_fulfillment_promise_times CHECK (promised_ready_at_utc > accepted_at_utc AND (promised_delivery_at_utc IS NULL OR promised_delivery_at_utc >= promised_ready_at_utc))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商家接单原承诺，仅首次插入';

CREATE TABLE IF NOT EXISTS order_fulfillment_estimate (
 order_id BIGINT NOT NULL COMMENT '原订单身份',
 estimate_version BIGINT NOT NULL COMMENT '预计版本，接单初始为0',
 ready_at_utc DATETIME(6) NOT NULL COMMENT '当前预计出餐UTC',
 delivery_at_utc DATETIME(6) NULL COMMENT '当前预计送达UTC',
 updated_at_utc DATETIME(6) NOT NULL COMMENT '最近调整时间UTC',
 PRIMARY KEY (order_id),
 CONSTRAINT chk_fulfillment_estimate_version CHECK (estimate_version >= 0),
 CONSTRAINT chk_fulfillment_estimate_times CHECK (delivery_at_utc IS NULL OR delivery_at_utc >= ready_at_utc)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='可变预计，原承诺另表保存';

CREATE TABLE IF NOT EXISTS order_fulfillment_estimate_change (
 id BIGINT NOT NULL AUTO_INCREMENT COMMENT '追加变更身份',
 order_id BIGINT NOT NULL COMMENT '原订单身份',
 request_no VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT '原履约请求号',
 estimate_version BIGINT NOT NULL COMMENT '本次变更后预计版本',
 actor_type VARCHAR(16) NOT NULL COMMENT '认证操作者类型',
 actor_id BIGINT NOT NULL COMMENT '认证操作者身份',
 reason VARCHAR(500) NOT NULL COMMENT '调整原因，不代表用户同意或争议解决',
 previous_ready_at_utc DATETIME(6) NOT NULL COMMENT '变更前预计出餐UTC',
 previous_delivery_at_utc DATETIME(6) NULL COMMENT '变更前预计送达UTC',
 ready_at_utc DATETIME(6) NOT NULL COMMENT '变更后预计出餐UTC',
 delivery_at_utc DATETIME(6) NULL COMMENT '变更后预计送达UTC',
 created_at_utc DATETIME(6) NOT NULL COMMENT '变更事实UTC',
 PRIMARY KEY (id),
 UNIQUE KEY uk_fulfillment_estimate_request (order_id, request_no),
 UNIQUE KEY uk_fulfillment_estimate_version (order_id, estimate_version),
 CONSTRAINT chk_fulfillment_estimate_change_version CHECK (estimate_version > 0),
 CONSTRAINT chk_fulfillment_estimate_actor CHECK (actor_type = 'MERCHANT'),
 CONSTRAINT chk_fulfillment_estimate_change_times CHECK (delivery_at_utc IS NULL OR delivery_at_utc >= ready_at_utc)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='履约预计调整追加历史';
-- 幂等：可重复执行；部分结构不会自动修补，由能力探测拒绝启用并保留现场。
