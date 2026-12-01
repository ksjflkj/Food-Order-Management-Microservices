package com.foodorder.order.vo;

import java.time.LocalDateTime;

public record AfterSaleEffectVO(
        Long id,
        Long afterSaleId,
        String effectKind,
        String requestNo,
        String status,
        Integer retryCount,
        LocalDateTime claimUntil,
        LocalDateTime nextRetryTime,
        String lastError,
        LocalDateTime createTime,
        LocalDateTime updateTime) {}
