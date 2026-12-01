-- 依赖 merchant_db.merchant 及 merchant_notification_outbox；不回填历史聊天。
CREATE TABLE IF NOT EXISTS merchant_db.merchant_chat_conversation (
 id BIGINT NOT NULL AUTO_INCREMENT COMMENT '会话身份',
 customer_id BIGINT NOT NULL COMMENT '原咨询用户',
 merchant_id BIGINT NOT NULL COMMENT '门店锚点',
 merchant_owner_id BIGINT NOT NULL COMMENT '原接待账号，不自动转交历史',
 customer_receiver_type VARCHAR(16) NOT NULL COMMENT '用户通知身份',
 context_key VARCHAR(80) COLLATE utf8mb4_bin NOT NULL COMMENT 'GENERAL或ORDER加订单ID',
 order_id BIGINT NULL COMMENT '经订单服务验证的关联订单',
 order_no VARCHAR(64) NULL COMMENT '关联订单号',
 last_seq BIGINT NOT NULL DEFAULT 0 COMMENT '已提交会话序号',
 user_read_seq BIGINT NOT NULL DEFAULT 0 COMMENT '用户已读序号',
 merchant_read_seq BIGINT NOT NULL DEFAULT 0 COMMENT '商家已读序号',
 create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间',
 update_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '消息更新时间',
 PRIMARY KEY(id),
 UNIQUE KEY uk_chat_context(customer_id,merchant_id,merchant_owner_id,context_key),
 KEY idx_chat_merchant(merchant_owner_id,merchant_id,id),
 KEY idx_chat_shop_created(merchant_id,create_time),
 CONSTRAINT chk_chat_read CHECK(user_read_seq>=0 AND merchant_read_seq>=0 AND user_read_seq<=last_seq AND merchant_read_seq<=last_seq)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户与商家的受限咨询会话';
CREATE TABLE IF NOT EXISTS merchant_db.merchant_chat_message (
 id BIGINT NOT NULL AUTO_INCREMENT COMMENT '消息身份',
 conversation_id BIGINT NOT NULL COMMENT '所属会话',
 seq BIGINT NOT NULL COMMENT '会话锚点内递增序号',
 sender_side VARCHAR(16) NOT NULL COMMENT 'USER或MERCHANT',
 sender_user_id BIGINT NOT NULL COMMENT '真实发送账号',
 request_no VARCHAR(100) COLLATE utf8mb4_bin NOT NULL COMMENT '客户端原发送请求号',
 request_digest CHAR(64) NOT NULL COMMENT '原正文摘要',
 body VARCHAR(1000) NOT NULL COMMENT '纯文本正文',
 create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '服务器保存时间',
 PRIMARY KEY(id),
 UNIQUE KEY uk_chat_seq(conversation_id,seq),
 UNIQUE KEY uk_chat_request(conversation_id,sender_user_id,sender_side,request_no),
 KEY idx_chat_sender_time(sender_user_id,create_time),
 CONSTRAINT fk_chat_conversation FOREIGN KEY(conversation_id) REFERENCES merchant_db.merchant_chat_conversation(id),
 CONSTRAINT chk_chat_side CHECK(sender_side IN ('USER','MERCHANT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='持久化聊天消息，通知清理不删除正文';
-- 幂等：可重复执行。
