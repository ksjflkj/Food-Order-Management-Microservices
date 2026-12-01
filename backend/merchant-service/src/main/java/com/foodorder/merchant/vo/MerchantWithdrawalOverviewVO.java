package com.foodorder.merchant.vo;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;

/** 审核、付款和证据队列分别统计；重叠队列不能相加作为总提现额。 */
public record MerchantWithdrawalOverviewVO(
        Map<String, Bucket> queues, BigDecimal attributedHoldAmount, OffsetDateTime queriedAt) {
    public record Bucket(long count, BigDecimal amount) {}
}
