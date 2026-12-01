package com.foodorder.authuser.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("auth_audit_log")
public class AuthAuditLog {
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String action;

    private String account;

    private String ip;

    private String userAgent;

    private String result;

    private String reason;

    private String sessionId;

    private LocalDateTime createTime;
}
