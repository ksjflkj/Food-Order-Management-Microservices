package com.foodorder.merchant.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record MerchantAssistantSettlementRecordVO(
        Long id,
        Long merchantId,
        String merchantName,
        String type,
        BigDecimal amount,
        LocalDateTime createTime
) {
}
