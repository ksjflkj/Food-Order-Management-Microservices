package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class AdminOrderDetailDTO {
    private Long id;
    private String orderNo;
    private String shopName;
    private BigDecimal totalAmount;
    private String status;
    private String refundStatus;
    private String refundMode;
    private String refundOriginStatus;
    private String refundReason;
    private String refundRejectReason;
    private LocalDateTime createTime;
    private boolean canArbitrate;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getOrderNo() { return orderNo; }
    public void setOrderNo(String orderNo) { this.orderNo = orderNo; }
    public String getShopName() { return shopName; }
    public void setShopName(String shopName) { this.shopName = shopName; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public void setTotalAmount(BigDecimal totalAmount) { this.totalAmount = totalAmount; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getRefundStatus() { return refundStatus; }
    public void setRefundStatus(String refundStatus) { this.refundStatus = refundStatus; }
    public String getRefundMode() { return refundMode; }
    public void setRefundMode(String refundMode) { this.refundMode = refundMode; }
    public String getRefundOriginStatus() { return refundOriginStatus; }
    public void setRefundOriginStatus(String refundOriginStatus) { this.refundOriginStatus = refundOriginStatus; }
    public String getRefundReason() { return refundReason; }
    public void setRefundReason(String refundReason) { this.refundReason = refundReason; }
    public String getRefundRejectReason() { return refundRejectReason; }
    public void setRefundRejectReason(String refundRejectReason) { this.refundRejectReason = refundRejectReason; }
    public LocalDateTime getCreateTime() { return createTime; }
    public void setCreateTime(LocalDateTime createTime) { this.createTime = createTime; }
    public boolean isCanArbitrate() { return canArbitrate; }
    public void setCanArbitrate(boolean canArbitrate) { this.canArbitrate = canArbitrate; }
}
