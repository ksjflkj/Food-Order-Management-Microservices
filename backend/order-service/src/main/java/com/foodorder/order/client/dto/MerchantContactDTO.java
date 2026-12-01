package com.foodorder.order.client.dto;

public record MerchantContactDTO(Long merchantId, String shopName, String phone,
                                 boolean chatAvailable, String chatUnavailableReason) { }
