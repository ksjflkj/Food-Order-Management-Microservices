package com.foodorder.order.vo;

import java.time.LocalDateTime;

@lombok.Getter @lombok.Setter
public class OrderLifecycleVO {
    private FulfillmentPromiseVO fulfillmentPromise;
    private Boolean fulfillmentExceptionEnrolled;
    private java.util.List<String> allowedFulfillmentActions;
    private Integer fulfillmentVersion;
    private PickupCaseVO pickupCase;
    private FulfillmentResolutionVO fulfillmentResolution;
    private Long fulfillmentRowVersion;
    private String preparationStatus;
    private String deliveryStatus;
    private LocalDateTime estimatedReadyTime;
    private LocalDateTime preparationStartedTime;
    private LocalDateTime dispatchedTime;
    private LocalDateTime deliveredTime;
    private LocalDateTime pickedUpTime;
    private Integer openIssueCount;
    private String refundStatus;
    private String refundOriginStatus;
    private String refundMode;
    private LocalDateTime readyTime;
    private LocalDateTime completedTime;
    private LocalDateTime afterSalesDeadline;
    private boolean canCancel;
    private boolean canApplyRefund;
    private boolean canConfirmReceived;
    private boolean canEscalate;
    private boolean canReview;
    private boolean canAccept;
    private boolean canMarkReady;
    private boolean canReviewRefund;
    private boolean canArbitrate;
    private String resourceCompensationDescription;

    public String getRefundStatus() { return refundStatus; }
    public void setRefundStatus(String refundStatus) { this.refundStatus = refundStatus; }
    public String getRefundOriginStatus() { return refundOriginStatus; }
    public void setRefundOriginStatus(String refundOriginStatus) { this.refundOriginStatus = refundOriginStatus; }
    public String getRefundMode() { return refundMode; }
    public void setRefundMode(String refundMode) { this.refundMode = refundMode; }
    public LocalDateTime getReadyTime() { return readyTime; }
    public void setReadyTime(LocalDateTime readyTime) { this.readyTime = readyTime; }
    public LocalDateTime getCompletedTime() { return completedTime; }
    public void setCompletedTime(LocalDateTime completedTime) { this.completedTime = completedTime; }
    public LocalDateTime getAfterSalesDeadline() { return afterSalesDeadline; }
    public void setAfterSalesDeadline(LocalDateTime afterSalesDeadline) { this.afterSalesDeadline = afterSalesDeadline; }
    public boolean isCanCancel() { return canCancel; }
    public void setCanCancel(boolean canCancel) { this.canCancel = canCancel; }
    public boolean isCanApplyRefund() { return canApplyRefund; }
    public void setCanApplyRefund(boolean canApplyRefund) { this.canApplyRefund = canApplyRefund; }
    public boolean isCanConfirmReceived() { return canConfirmReceived; }
    public void setCanConfirmReceived(boolean canConfirmReceived) { this.canConfirmReceived = canConfirmReceived; }
    public boolean isCanEscalate() { return canEscalate; }
    public void setCanEscalate(boolean canEscalate) { this.canEscalate = canEscalate; }
    public boolean isCanReview() { return canReview; }
    public void setCanReview(boolean canReview) { this.canReview = canReview; }
    public boolean isCanAccept() { return canAccept; }
    public void setCanAccept(boolean canAccept) { this.canAccept = canAccept; }
    public boolean isCanMarkReady() { return canMarkReady; }
    public void setCanMarkReady(boolean canMarkReady) { this.canMarkReady = canMarkReady; }
    public boolean isCanReviewRefund() { return canReviewRefund; }
    public void setCanReviewRefund(boolean canReviewRefund) { this.canReviewRefund = canReviewRefund; }
    public boolean isCanArbitrate() { return canArbitrate; }
    public void setCanArbitrate(boolean canArbitrate) { this.canArbitrate = canArbitrate; }
    public String getResourceCompensationDescription() { return resourceCompensationDescription; }
    public void setResourceCompensationDescription(String value) { this.resourceCompensationDescription = value; }
}
