package com.foodorder.order.client.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantSettlementOrderDTO {
    private String requestNo;
    private Long merchantId;
    private Long orderId;
    private String orderNo;
    private BigDecimal amount;

}
