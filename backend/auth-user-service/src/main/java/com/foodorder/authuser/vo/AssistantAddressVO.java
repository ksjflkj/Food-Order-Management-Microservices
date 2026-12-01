package com.foodorder.authuser.vo;

import com.foodorder.authuser.entity.Address;

import java.util.stream.Collectors;
import java.util.stream.Stream;

public record AssistantAddressVO(
        Long addressId,
        boolean isDefault,
        String maskedContactName,
        String maskedContactPhone,
        String areaSummary,
        String detailSummary
) {
    public static AssistantAddressVO from(Address address) {
        return new AssistantAddressVO(
                address.getId(),
                Integer.valueOf(1).equals(address.getIsDefault()),
                maskName(address.getContactName()),
                maskPhone(address.getContactPhone()),
                joinArea(address.getProvince(), address.getCity(), address.getDistrict()),
                maskDetail(address.getDetailAddress())
        );
    }

    private static String maskName(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.substring(0, 1) + "**";
    }

    private static String maskPhone(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (value.length() >= 7) {
            return value.substring(0, 3) + "****" + value.substring(value.length() - 4);
        }
        return value.substring(0, Math.min(2, value.length())) + "***";
    }

    private static String joinArea(String... parts) {
        String value = Stream.of(parts)
                .filter(part -> part != null && !part.isBlank())
                .collect(Collectors.joining());
        return value.isBlank() ? null : value;
    }

    private static String maskDetail(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.substring(0, Math.min(2, value.length())) + "***";
    }
}
