package com.foodorder.aichat.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown=true)
public record AfterSaleWorkbenchDTO(long total,Map<String,Long> counts,OffsetDateTime queriedAt,String source,List<Item> records) {
    @JsonIgnoreProperties(ignoreUnknown=true)
    public record Item(Long id,Long orderId,String orderNo,String afterSaleNo,String status,String phase,BigDecimal userRefund,
            boolean overdue,List<String> pendingEffects) {}
}
