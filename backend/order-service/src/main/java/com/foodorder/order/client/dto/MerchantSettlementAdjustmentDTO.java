package com.foodorder.order.client.dto;

import java.math.BigDecimal;

public record MerchantSettlementAdjustmentDTO(
        Long merchantId,
        Long orderId,
        String afterSaleNo,
        String requestNo,
        String ruleVersion,
        BigDecimal baseline,
        BigDecimal userRefund,
        BigDecimal platformSubsidyWithdrawal,
        BigDecimal goodsRefundBase) {
    public MerchantSettlementAdjustmentDTO(
            Long merchantId,
            Long orderId,
            String afterSaleNo,
            String requestNo,
            String ruleVersion,
            BigDecimal baseline,
            BigDecimal userRefund,
            BigDecimal platformSubsidyWithdrawal) {
        this(
                merchantId,
                orderId,
                afterSaleNo,
                requestNo,
                ruleVersion,
                baseline,
                userRefund,
                platformSubsidyWithdrawal,
                null);
    }
}
