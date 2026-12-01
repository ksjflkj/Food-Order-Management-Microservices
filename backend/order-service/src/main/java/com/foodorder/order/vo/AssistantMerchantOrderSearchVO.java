package com.foodorder.order.vo;

import java.util.List;

public record AssistantMerchantOrderSearchVO(
        long total,
        List<AssistantMerchantOrderSummaryVO> items
) {
    public AssistantMerchantOrderSearchVO {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
