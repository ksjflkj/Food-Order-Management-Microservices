package com.foodorder.order.client.dto;

import java.math.BigDecimal;

public record MerchantSettlementHoldDTO(
        Long merchantId,
        Long orderId,
        String afterSaleNo,
        String requestNo,
        String ruleVersion,
        BigDecimal baseline,
        BigDecimal amount) {}
