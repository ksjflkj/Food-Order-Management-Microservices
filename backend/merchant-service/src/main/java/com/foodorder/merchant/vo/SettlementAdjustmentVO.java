package com.foodorder.merchant.vo;

public record SettlementAdjustmentVO(Long id, String afterSaleNo, Long adjustmentCents, Long availableDebitCents,
        Long frozenConsumedCents, Long debtAddedCents, Boolean beforeBaseline) {}
