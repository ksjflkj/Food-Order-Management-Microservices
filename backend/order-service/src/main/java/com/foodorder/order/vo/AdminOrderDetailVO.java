package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminOrderDetailVO extends OrderLifecycleVO {
    private Integer pricingVersion;
    private String fulfillmentMode;
    private Boolean pricingFinalized;
    private OrderChargeVO charges;
    private Long id;
    private Long merchantId;
    private String orderNo;
    private String username;
    private String shopName;
    private BigDecimal totalAmount;
    private String status;
    private String sourceType;
    private String remark;
    private String contactName;
    private String contactPhone;
    private String deliveryAddress;
    private String refundReason;
    private LocalDateTime refundTime;
    private String refundRejectReason;
    private LocalDateTime createTime;
    private List<OrderItemVO> items;

}
