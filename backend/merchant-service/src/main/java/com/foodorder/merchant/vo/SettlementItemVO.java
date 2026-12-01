package com.foodorder.merchant.vo;

import java.time.LocalDateTime;

public record SettlementItemVO(
        Long orderId,
        Long merchantId,
        String ruleVersion,
        Long grossCents,
        Long commissionCents,
        Long goodsCents,
        Long merchantDiscountCents,
        Long platformDiscountCents,
        Long packagingCents,
        Long deliveryCents,
        Long netAdjustedCents,
        Long pendingCents,
        Boolean released,
        LocalDateTime dueAt,
        LocalDateTime createTime) {
    public Long getCommissionBaseCents() {
        return ruleVersion != null && ruleVersion.startsWith("D2_")
                ? com.foodorder.common.settlement.SettlementRule.parse(ruleVersion).goodsBaseCents()
                : grossCents;
    }
}
