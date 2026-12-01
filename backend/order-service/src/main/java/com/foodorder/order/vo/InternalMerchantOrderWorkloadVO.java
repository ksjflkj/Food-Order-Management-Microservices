package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class InternalMerchantOrderWorkloadVO {
    private Long todayOrderCount = 0L;
    private Long pendingAcceptanceCount = 0L;
    private Long preparingCount = 0L;
    private Long readyCount = 0L;
    private Long refundReviewCount = 0L;
    private List<AttentionOrderVO> attentionOrders = new ArrayList<>();

    @Getter
    @Setter
    public static class AttentionOrderVO {
        private Long id;
        private String orderNo;
        private BigDecimal totalAmount;
        private String status;
        private String refundStatus;
        private LocalDateTime createTime;

    }
}
