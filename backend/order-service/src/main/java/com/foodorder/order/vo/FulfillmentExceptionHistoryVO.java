package com.foodorder.order.vo;

import java.time.OffsetDateTime;
import java.util.List;

public record FulfillmentExceptionHistoryVO(
        List<Delay> delays, List<Issue> issues, List<Followup> followups, List<Notice> notices) {
    public record Delay(
            Long id,
            Long orderId,
            String phase,
            OffsetDateTime originalDueAt,
            OffsetDateTime detectedAt,
            OffsetDateTime endedAt,
            String trackingStatus,
            String handlingStatus,
            Long rowVersion,
            Long claimedBy,
            Long responsibleId,
            OffsetDateTime nextFollowupAt,
            Integer reminderSequence,
            OffsetDateTime escalatedAt,
            String lastNote) {}

    public record Issue(
            Long issueId,
            Long orderId,
            String issueType,
            Long relatedDelayId,
            Long rowVersion,
            String handlingStatus,
            Long claimedBy,
            OffsetDateTime nextFollowupAt,
            String resultCode,
            String liabilityType,
            String responsibilityBasis) {}

    public record Followup(
            Long id,
            String targetType,
            Long targetId,
            String requestNo,
            String action,
            String actorType,
            Long actorId,
            String reason,
            OffsetDateTime nextFollowupAt,
            OffsetDateTime createdAt) {}

    public record Notice(
            Long id,
            String targetType,
            Long targetId,
            String phase,
            Integer sequenceNo,
            String status,
            Integer retryCount,
            OffsetDateTime createdAt,
            OffsetDateTime persistedAt) {}
}
