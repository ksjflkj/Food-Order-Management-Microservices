package com.foodorder.order.vo;

import java.time.OffsetDateTime;

public record AfterSaleHandlingVO(Long version, String ruleVersion, OffsetDateTime acceptedAt,
        OffsetDateTime merchantReplyDueAt, OffsetDateTime arbitrationDueAt, boolean rejectionNoticePending,
        OffsetDateTime platformEnteredAt, OffsetDateTime platformRemindAt, Long claimedBy,
        String escalationReason, String supportUrl) {}
