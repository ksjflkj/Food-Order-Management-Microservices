package com.foodorder.order.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;

/** 类型/目标和跟进版本都进入原履约请求摘要，不能以另一问题重放原请求。 */
public record FulfillmentExceptionInput(
        @Size(max = 32) String issueType,
        @Positive Long relatedDelayId,
        @Pattern(regexp = "DELAY|ISSUE") String targetType,
        @Positive Long targetId,
        @PositiveOrZero Long expectedVersion,
        OffsetDateTime nextFollowupAt,
        @Size(max = 32) String resultCode,
        @Size(max = 16) String liabilityType,
        @Size(max = 500) String responsibilityBasis) {}
