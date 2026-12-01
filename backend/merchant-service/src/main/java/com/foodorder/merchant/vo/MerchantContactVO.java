package com.foodorder.merchant.vo;

public record MerchantContactVO(Long merchantId, String shopName, String phone,
                                boolean chatAvailable, String chatUnavailableReason) { }
