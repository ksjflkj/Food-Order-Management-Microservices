package com.foodorder.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 操作身份/版本从确认意图提交，操作者从认证请求头取得。 */
public record FulfillmentCommand(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String requestNo,
        @NotNull @PositiveOrZero Long expectedVersion,
        @Size(max = 500) String reason,
        @Size(max = 32) String pickupCode,
        java.time.LocalDateTime estimatedReadyTime,
        Long issueId,
        java.time.OffsetDateTime promisedReadyAt,
        java.time.OffsetDateTime promisedDeliveryAt,
        java.time.OffsetDateTime estimatedReadyAt,
        java.time.OffsetDateTime estimatedDeliveryAt,
        @jakarta.validation.Valid FulfillmentExceptionInput exception,
        @jakarta.validation.Valid PickupCaseInput pickup,
        @jakarta.validation.Valid FulfillmentResolutionInput resolution) {
    public FulfillmentCommand(
            String requestNo,
            Long expectedVersion,
            String reason,
            String pickupCode,
            java.time.LocalDateTime estimatedReadyTime,
            Long issueId,
            java.time.OffsetDateTime promisedReadyAt,
            java.time.OffsetDateTime promisedDeliveryAt,
            java.time.OffsetDateTime estimatedReadyAt,
            java.time.OffsetDateTime estimatedDeliveryAt,
            FulfillmentExceptionInput exception,
            PickupCaseInput pickup) {
        this(
                requestNo,
                expectedVersion,
                reason,
                pickupCode,
                estimatedReadyTime,
                issueId,
                promisedReadyAt,
                promisedDeliveryAt,
                estimatedReadyAt,
                estimatedDeliveryAt,
                exception,
                pickup,
                null);
    }

    public FulfillmentCommand(
            String requestNo,
            Long expectedVersion,
            String reason,
            String pickupCode,
            java.time.LocalDateTime estimatedReadyTime,
            Long issueId,
            java.time.OffsetDateTime promisedReadyAt,
            java.time.OffsetDateTime promisedDeliveryAt,
            java.time.OffsetDateTime estimatedReadyAt,
            java.time.OffsetDateTime estimatedDeliveryAt,
            FulfillmentExceptionInput exception) {
        this(
                requestNo,
                expectedVersion,
                reason,
                pickupCode,
                estimatedReadyTime,
                issueId,
                promisedReadyAt,
                promisedDeliveryAt,
                estimatedReadyAt,
                estimatedDeliveryAt,
                exception,
                null);
    }

    public FulfillmentCommand(
            String requestNo,
            Long expectedVersion,
            String reason,
            String pickupCode,
            java.time.LocalDateTime estimatedReadyTime,
            Long issueId,
            java.time.OffsetDateTime promisedReadyAt,
            java.time.OffsetDateTime promisedDeliveryAt,
            java.time.OffsetDateTime estimatedReadyAt,
            java.time.OffsetDateTime estimatedDeliveryAt) {
        this(
                requestNo,
                expectedVersion,
                reason,
                pickupCode,
                estimatedReadyTime,
                issueId,
                promisedReadyAt,
                promisedDeliveryAt,
                estimatedReadyAt,
                estimatedDeliveryAt,
                null);
    }

    public FulfillmentCommand(
            String requestNo,
            Long expectedVersion,
            String reason,
            String pickupCode,
            java.time.LocalDateTime estimatedReadyTime,
            Long issueId) {
        this(
                requestNo,
                expectedVersion,
                reason,
                pickupCode,
                estimatedReadyTime,
                issueId,
                null,
                null,
                null,
                null,
                null);
    }

    public boolean hasPromiseTimes() {
        return promisedReadyAt != null
                || promisedDeliveryAt != null
                || estimatedReadyAt != null
                || estimatedDeliveryAt != null;
    }

    @Override
    public String toString() {
        return "FulfillmentCommand[requestNo="
                + requestNo
                + ", expectedVersion="
                + expectedVersion
                + "]";
    }
}
