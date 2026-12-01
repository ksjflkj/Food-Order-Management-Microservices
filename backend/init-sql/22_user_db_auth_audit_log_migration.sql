-- 认证审计日志表
-- 依赖：01_user_db.sql（user 表必须存在）
-- 幂等：可重复执行

USE `user_db`;

CREATE TABLE IF NOT EXISTS `auth_audit_log` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id`       BIGINT       DEFAULT NULL COMMENT '用户ID（注册时为空，登录失败时可能为空）',
    `action`        VARCHAR(30)  NOT NULL COMMENT '操作：LOGIN/REGISTER/LOGOUT/LOGOUT_ALL/PASSWORD_CHANGE/PASSWORD_RESET/LOGIN_FAILED/REFRESH_TOKEN',
    `account`       VARCHAR(50)  DEFAULT NULL COMMENT '登录账号（手机号已脱敏 138****1234）',
    `ip`            VARCHAR(50)  NOT NULL COMMENT '客户端IP',
    `user_agent`    VARCHAR(500) DEFAULT NULL COMMENT 'User-Agent',
    `result`        VARCHAR(20)  NOT NULL COMMENT '结果：SUCCESS/FAILED',
    `reason`        VARCHAR(200) DEFAULT NULL COMMENT '失败原因或补充说明',
    `session_id`    VARCHAR(64)  DEFAULT NULL COMMENT '会话ID',
    `create_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_id_create_time` (`user_id`, `create_time`),
    KEY `idx_create_time` (`create_time`),
    KEY `idx_ip_create_time` (`ip`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='认证审计日志表';
