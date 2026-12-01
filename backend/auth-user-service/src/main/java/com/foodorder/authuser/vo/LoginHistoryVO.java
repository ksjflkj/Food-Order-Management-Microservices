package com.foodorder.authuser.vo;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class LoginHistoryVO {
    private Long id;
    private String action;
    private String account;
    private String ip;
    private String userAgent;
    private String result;
    private String reason;
    private String sessionId;
    private LocalDateTime createTime;
}
