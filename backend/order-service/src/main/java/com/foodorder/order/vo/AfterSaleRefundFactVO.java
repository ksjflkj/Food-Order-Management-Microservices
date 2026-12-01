package com.foodorder.order.vo;

import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;

/** 支付对账只读取资金身份及累计事实，不能取得凭证或个人地址。 */
@Getter @Setter
public class AfterSaleRefundFactVO {
    private Long orderId;
    private Long userId;
    private String afterSaleNo;
    private String paymentRequestNo;
    private String payNo;
    private Integer payAttempt;
    private String refundNo;
    private String status;
    private BigDecimal userRefund;
    private Long cumulativeRefundCents;
}
