package com.foodorder.aichat.assistant.audit;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssistantActionLogEntity {
    private Long id;
    private String actionId;
    private Long userId;
    private String role;
    private String actionType;
    private String resourceType;
    private String resourceId;
    private String status;
    private String requestHash;
    private String summaryJson;
    private LocalDateTime confirmationTime;
    private LocalDateTime executionTime;
    private String resultCode;
    private String errorCode;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

}
