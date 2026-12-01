package com.foodorder.merchant.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record SettlementStatementVO(
        Long id,
        Long merchantId,
        LocalDate periodDate,
        String timeZone,
        LocalDateTime startUtc,
        LocalDateTime endUtc,
        Long cutoffId,
        Long cursorId,
        String status,
        String openingJson,
        String closingJson,
        LocalDateTime createTime,
        LocalDateTime completedAt) {}
