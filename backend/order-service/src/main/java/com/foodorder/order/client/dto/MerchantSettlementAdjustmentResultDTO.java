package com.foodorder.order.client.dto;

public record MerchantSettlementAdjustmentResultDTO(
        Long id,
        String afterSaleNo,
        Long adjustmentCents,
        Long availableDebitCents,
        Long frozenConsumedCents,
        Long debtAddedCents,
        Boolean beforeBaseline) {}
