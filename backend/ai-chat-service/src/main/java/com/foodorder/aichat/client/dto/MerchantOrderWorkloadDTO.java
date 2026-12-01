package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantOrderWorkloadDTO {
    private Long todayOrderCount = 0L;
    private Long pendingAcceptanceCount = 0L;
    private Long preparingCount = 0L;
    private Long readyCount = 0L;
    private Long refundReviewCount = 0L;
    private List<AttentionOrderDTO> attentionOrders = new ArrayList<>();

    @Getter
    @Setter
    public static class AttentionOrderDTO {
        private Long id;
        private String orderNo;
        private BigDecimal totalAmount;
        private String status;
        private String refundStatus;
        private LocalDateTime createTime;

    }
}
