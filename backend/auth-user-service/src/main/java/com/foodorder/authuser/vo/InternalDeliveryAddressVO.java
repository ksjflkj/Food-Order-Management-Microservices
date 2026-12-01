package com.foodorder.authuser.vo;

import com.foodorder.authuser.entity.Address;

public record InternalDeliveryAddressVO(
        Long addressId,
        String contactName,
        String contactPhone,
        String province,
        String city,
        String district,
        String detailAddress,
        String serviceAreaCode
) {
    public InternalDeliveryAddressVO(Long addressId, String contactName, String contactPhone,
                                     String province, String city, String district, String detailAddress) {
        this(addressId, contactName, contactPhone, province, city, district, detailAddress, null);
    }
    public static InternalDeliveryAddressVO from(Address address) {
        return new InternalDeliveryAddressVO(
                address.getId(),
                address.getContactName(),
                address.getContactPhone(),
                address.getProvince(),
                address.getCity(),
                address.getDistrict(),
                address.getDetailAddress(),
                address.getServiceAreaCode()
        );
    }
}
