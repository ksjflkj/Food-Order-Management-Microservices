package com.foodorder.order.vo;

import java.time.OffsetDateTime;
import java.util.List;

public record PickupCaseVO(
        Case detail,
        Rule rule,
        List<Contact> contacts,
        List<Proposal> proposals,
        List<Event> events) {
    public record Case(
            Long orderId,
            Long merchantId,
            OffsetDateTime readyAt,
            OffsetDateTime originalDeadline,
            OffsetDateTime effectiveDeadline,
            String stage,
            Long rowVersion,
            Long claimedBy,
            Integer reminderSequence,
            OffsetDateTime nextReminderAt,
            Integer contactCount,
            Long currentProposalId,
            String foodStatus,
            String manualReason,
            OffsetDateTime manualAt,
            String closedReason,
            OffsetDateTime closedAt) {}

    public record Rule(
            String ruleVersion,
            Long retentionSeconds,
            Long reminderSeconds,
            Integer maxReminders,
            Integer maxContacts,
            Long maxRetentionSeconds,
            Long proposalTtlSeconds) {}

    public record Contact(
            Long id,
            Long orderId,
            String requestNo,
            String actorType,
            Long actorId,
            String channel,
            String contactResult,
            OffsetDateTime contactedAt,
            Long conversationId,
            Long messageId,
            String verificationStatus,
            OffsetDateTime verifiedAt,
            String note,
            OffsetDateTime createdAt) {}

    public record Proposal(
            Long id,
            Long orderId,
            String requestNo,
            String proposedByType,
            Long proposedBy,
            OffsetDateTime proposedDeadline,
            OffsetDateTime expiresAt,
            String status,
            Long rowVersion,
            String reason,
            OffsetDateTime createdAt,
            Long decidedBy,
            OffsetDateTime decidedAt) {}

    public record Event(
            Long id,
            Long orderId,
            String requestNo,
            String action,
            String actorType,
            Long actorId,
            String reason,
            String basis,
            Long contactId,
            Long proposalId,
            String verificationStatus,
            OffsetDateTime inspectedAt,
            OffsetDateTime previousDeadline,
            OffsetDateTime newDeadline,
            OffsetDateTime createdAt) {}
}
