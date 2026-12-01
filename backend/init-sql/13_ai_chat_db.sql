CREATE DATABASE IF NOT EXISTS `ai_chat_db`
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_unicode_ci;

USE `ai_chat_db`;

CREATE TABLE IF NOT EXISTS `assistant_action_log` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `action_id` VARCHAR(64) NOT NULL,
  `user_id` BIGINT NOT NULL,
  `role` VARCHAR(32) NOT NULL,
  `action_type` VARCHAR(64) NOT NULL,
  `resource_type` VARCHAR(32) NULL,
  `resource_id` VARCHAR(64) NULL,
  `status` VARCHAR(32) NOT NULL,
  `request_hash` CHAR(64) NOT NULL,
  `summary_json` JSON NULL,
  `confirmation_time` DATETIME(6) NULL,
  `execution_time` DATETIME(6) NULL,
  `result_code` VARCHAR(64) NULL,
  `error_code` VARCHAR(64) NULL,
  `expires_at` DATETIME(6) NOT NULL,
  `created_at` DATETIME(6) NOT NULL,
  `updated_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_assistant_action_id` (`action_id`),
  KEY `idx_assistant_action_owner_time` (`user_id`, `role`, `created_at`),
  KEY `idx_assistant_action_status_expiry` (`status`, `expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
