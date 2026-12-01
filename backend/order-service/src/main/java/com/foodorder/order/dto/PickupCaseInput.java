package com.foodorder.order.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;

/** 身份由认证头取得，联系结果不等于用户同意。 */
public record PickupCaseInput(
        @NotNull @PositiveOrZero Long expectedVersion,
        @Pattern(regexp = "PHONE|CHAT") String channel,
        @Pattern(regexp = "NOT_REACHED|INFORMED|WAITING_REPLY|USER_REQUESTED_RESCHEDULE")
                String contactResult,
        OffsetDateTime contactedAt,
        @Positive Long conversationId,
        @Positive Long messageId,
        @Positive Long contactId,
        OffsetDateTime proposedDeadline,
        @Positive Long proposalId,
        @PositiveOrZero Long proposalVersion,
        @Pattern(regexp = "UNDELIVERABLE") String foodDisposition,
        OffsetDateTime inspectedAt,
        @Size(max = 500) String basis) {}
