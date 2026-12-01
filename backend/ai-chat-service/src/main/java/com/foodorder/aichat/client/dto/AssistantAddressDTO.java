package com.foodorder.aichat.client.dto;

public record AssistantAddressDTO(
        Long addressId,
        boolean isDefault,
        String maskedContactName,
        String maskedContactPhone,
        String areaSummary,
        String detailSummary
) {
}
