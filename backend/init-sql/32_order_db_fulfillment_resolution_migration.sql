-- 依赖 V7/V9/V20/V29/V30/V31；只关联原售后和追加补偿处理记录，不扩张原支付额度。
USE order_db;
CREATE TABLE IF NOT EXISTS order_fulfillment_after_sale_link (
 id BIGINT NOT NULL AUTO_INCREMENT COMMENT '关联身份',
 order_id BIGINT NOT NULL COMMENT '原订单锚点',
 target_type VARCHAR(16) NOT NULL COMMENT 'PICKUP_CASE/ISSUE/DELAY',
 target_id BIGINT NOT NULL COMMENT '原同单案件/问题/延误身份',
 after_sale_id BIGINT NOT NULL COMMENT '原独立售后身份，不复制资金账本',
 source VARCHAR(32) NOT NULL COMMENT 'EXPLICIT/ADMIN_REMAINING/ORIGINAL_AFTER_SALE',
 actor_type VARCHAR(16) NOT NULL COMMENT '认证身份或系统发现原售后',
 actor_id BIGINT NOT NULL COMMENT '认证账号；SYSTEM为0',
 request_no VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT '关联来源请求号',
 basis VARCHAR(500) NOT NULL COMMENT '关联依据',
 created_at_utc DATETIME(6) NOT NULL COMMENT '关联UTC',
 PRIMARY KEY(id),
 UNIQUE KEY uk_resolution_link(order_id,target_type,target_id,after_sale_id),
 KEY idx_resolution_sale(after_sale_id,order_id),
 KEY idx_resolution_history(order_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='履约诉求引用原售后，不新建活动槽位';
CREATE TABLE IF NOT EXISTS order_fulfillment_compensation (
 id BIGINT NOT NULL AUTO_INCREMENT COMMENT '追加记录身份',
 order_id BIGINT NOT NULL COMMENT '原订单锚点',
 target_type VARCHAR(16) NOT NULL COMMENT '原目标类型',
 target_id BIGINT NOT NULL COMMENT '原同单目标身份',
 request_no VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT '原履约请求身份',
 actor_type VARCHAR(16) NOT NULL COMMENT '认证角色',
 actor_id BIGINT NOT NULL COMMENT '认证账号',
 requested_amount DECIMAL(10,2) NOT NULL COMMENT '额外补偿诉求人民币元，不是userRefund',
 borne_by VARCHAR(24) NOT NULL COMMENT 'UNDETERMINED/MERCHANT/PLATFORM',
 status VARCHAR(24) NOT NULL COMMENT 'REQUESTED/UNDER_REVIEW/DECLINED/REFERRED，不表示付款',
 basis VARCHAR(500) NOT NULL COMMENT '诉求、处理依据或线下移交说明',
 created_at_utc DATETIME(6) NOT NULL COMMENT '登记UTC',
 PRIMARY KEY(id),
 UNIQUE KEY uk_resolution_compensation_request(order_id,request_no),
 KEY idx_resolution_compensation_history(order_id,id),
 CONSTRAINT chk_resolution_compensation CHECK(requested_amount>0 AND borne_by IN ('UNDETERMINED','MERCHANT','PLATFORM') AND status IN ('REQUESTED','UNDER_REVIEW','DECLINED','REFERRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='额外补偿记录；不生成支付、扣款或提现';
CREATE TABLE IF NOT EXISTS order_fulfillment_resolution_watch (
 order_id BIGINT NOT NULL COMMENT '原订单锚点',
 next_scan_at_utc DATETIME(6) NULL COMMENT '恢复扫描UTC',
 scan_failures INT NOT NULL DEFAULT 0 COMMENT '连续失败数',
 PRIMARY KEY(order_id),
 KEY idx_resolution_scan(next_scan_at_utc,order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='原售后关联和案件收尾的恢复游标';
-- 幂等：可重复执行。
