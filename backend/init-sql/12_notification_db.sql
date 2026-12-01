CREATE DATABASE IF NOT EXISTS notification_db DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE notification_db;

CREATE TABLE IF NOT EXISTS notification (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  receiver_type VARCHAR(32) NOT NULL DEFAULT 'ADMIN',
  receiver_id BIGINT NULL,
  category VARCHAR(64) NOT NULL,
  title VARCHAR(128) NOT NULL,
  content VARCHAR(512) NULL,
  biz_type VARCHAR(64) NULL,
  biz_id BIGINT NULL,
  -- 通知幂等键：显式请求号，或由「接收人+业务对象+分类+标题」派生的签名。
  -- 上游 outbox 是 at-least-once 投递，没有这个唯一约束，事件每次重投都会插出一条重复通知。
  dedupe_key VARCHAR(191) NULL COMMENT '通知幂等键：显式请求号或派生签名',
  level VARCHAR(32) NOT NULL DEFAULT 'INFO',
  status VARCHAR(32) NOT NULL DEFAULT 'UNREAD',
  read_time DATETIME NULL,
  create_time DATETIME NOT NULL,
  update_time DATETIME NULL,
  INDEX idx_receiver_status_time (receiver_type, status, create_time),
  INDEX idx_receiver_scope_status_time (receiver_type, receiver_id, status, create_time),
  INDEX idx_category_time (category, create_time),
  INDEX idx_biz (biz_type, biz_id),
  UNIQUE KEY uk_notification_dedupe_key (dedupe_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
