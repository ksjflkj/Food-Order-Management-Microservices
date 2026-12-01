package com.foodorder.merchant.vo;

/** 只核对商家库已有事实；用户资金到账由支付及钱包另行核对。金额均为分。 */
public record AfterSaleSettlementCheckVO(Long orderId, Long merchantId, String ruleVersion, boolean baselineReceived,
        long baselineCents, long recordedAdjustmentCents, long actualAdjustmentCents,
        long userRefundCents, long subsidyWithdrawalCents, long logicalRemainingCents,
        long availableDebitCents, long frozenConsumedCents, long debtAddedCents, long orderRemainingDebtCents,
        long adjustmentMismatchCount, long debtSourceMismatchCount,
        long accountFrozenCents, long accountFrozenSourceCents, long accountDebtCents, long accountDebtSourceCents,
        boolean balanced) {}
