-- User and auth service database
SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

CREATE DATABASE IF NOT EXISTS `user_db`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE `user_db`;

CREATE TABLE IF NOT EXISTS `user` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `username`    VARCHAR(50)  NOT NULL COMMENT '用户名',
    `password`    VARCHAR(200) NOT NULL COMMENT '密码（BCrypt加密）',
    `phone`       VARCHAR(20)  DEFAULT NULL COMMENT '手机号',
    `email`       VARCHAR(100) DEFAULT NULL COMMENT '邮箱',
    `nickname`    VARCHAR(50)  DEFAULT NULL COMMENT '昵称',
    `avatar`      VARCHAR(500) DEFAULT NULL COMMENT '头像URL',
    `role`        VARCHAR(20)  NOT NULL DEFAULT 'USER' COMMENT '角色：USER/MERCHANT/ADMIN',
    `status`      INT          NOT NULL DEFAULT 1 COMMENT '状态：1正常 0禁用',
    `create_time` DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_username` (`username`),
    -- 手机号唯一：注册/换绑是"先查后插"，并发下同一手机号可各自通过存在性检查而落库多条；
    -- 之后按 phone 查用户（登录、找回密码）会抛 TooManyResults 或命中错误账号。NULL 不参与唯一性约束，
    -- 因此未填手机号的账户（如初始管理员）不受影响。
    UNIQUE KEY `uk_phone` (`phone`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户表';

CREATE TABLE IF NOT EXISTS `address` (
    `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id`        BIGINT       NOT NULL COMMENT '用户ID',
    `contact_name`   VARCHAR(50)  NOT NULL COMMENT '收件人姓名',
    `contact_phone`  VARCHAR(20)  NOT NULL COMMENT '手机号',
    `province`       VARCHAR(50)  DEFAULT NULL COMMENT '省',
    `city`           VARCHAR(50)  DEFAULT NULL COMMENT '市',
    `district`       VARCHAR(50)  DEFAULT NULL COMMENT '区',
    `detail_address` VARCHAR(200) NOT NULL COMMENT '详细地址',
    `is_default`     INT          DEFAULT 0 COMMENT '是否默认：1是 0否',
    `create_time`    DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`    DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='收货地址表';

-- 初始管理员【不再】由 SQL 种子提供：原先写死的 admin/admin123 BCrypt 哈希已随 Git 历史公开，
-- 等于把 ADMIN 凭证发布给所有能看到仓库的人（docs/2026-08-16-全面代码审查报告.md H-1）。
-- 现由 auth-user-service 启动时按环境变量初始化（AdminAccountSeeder）：
--   设置 ADMIN_SEED_USERNAME / ADMIN_SEED_PASSWORD（口令至少 8 位）即可在首次启动时创建管理员；
--   两者均未设置则跳过。已用旧种子部署过的环境请立即修改该账号口令。

SET FOREIGN_KEY_CHECKS = 1;
