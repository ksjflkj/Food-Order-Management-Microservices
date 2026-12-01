package com.foodorder.authuser.vo;

import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
public class SessionVO {
    private String sessionId;
    private String deviceType;
    private String deviceName;
    private String osName;
    private String osVersion;
    private String browserName;
    private String browserVersion;
    private String ip;
    private Instant createdAt;
    private Instant lastActiveAt;
}
