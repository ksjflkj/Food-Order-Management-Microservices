package com.foodorder.order.client.dto;

public record InternalDeliveryAddressDTO(
        Long addressId,
        String contactName,
        String contactPhone,
        String province,
        String city,
        String district,
        String detailAddress,
        String serviceAreaCode
) {
    public InternalDeliveryAddressDTO(Long addressId, String contactName, String contactPhone,
                                      String province, String city, String district, String detailAddress) {
        this(addressId, contactName, contactPhone, province, city, district, detailAddress, null);
    }
}
