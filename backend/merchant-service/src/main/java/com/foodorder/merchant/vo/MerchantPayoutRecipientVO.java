package com.foodorder.merchant.vo;

import java.math.BigDecimal;

/** 仅向当前经办人返回，不写入动作结果、普通列表或通知。 */
public record MerchantPayoutRecipientVO(
        String payoutNo,
        BigDecimal amount,
        String currency,
        String accountName,
        String accountNo,
        String bankName,
        String recipientDigest) {}
