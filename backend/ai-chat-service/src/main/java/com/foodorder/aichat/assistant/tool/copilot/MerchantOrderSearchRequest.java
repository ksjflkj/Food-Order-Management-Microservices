package com.foodorder.aichat.assistant.tool.copilot;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.ai.tool.annotation.ToolParam;

public class MerchantOrderSearchRequest {
    public enum Status {
        PENDING_PAYMENT, PAID, ACCEPTED, READY_FOR_RECEIPT, COMPLETED, RECEIVED, CANCELLED,
        REFUND_PENDING, REFUND_REJECTED, REFUND_ARBITRATING, REFUNDED
    }

    public enum RefundStatus {
        NONE, PENDING, REJECTED, ARBITRATING, PROCESSING, REFUNDED
    }

    @ToolParam(required = false, description = "限定本人名下的门店ID；省略时使用当前选择范围或全部门店")
    @Positive
    private Long merchantId;

    @ToolParam(required = false, description = "订单履约状态；不限定时省略")
    private Status status;

    @ToolParam(required = false, description = "退款状态；不限定时省略")
    private RefundStatus refundStatus;

    @ToolParam(required = false, description = "订单号关键词，最多64个字符")
    @Size(max = 64)
    private String keyword;

    @ToolParam(required = false, description = "创建时间下界，ISO-8601格式，例如2026-08-01T00:00:00；必须与上界同时提供")
    @Size(max = 30)
    private String createdFrom;

    @ToolParam(required = false, description = "创建时间上界，ISO-8601格式；必须与下界同时提供且跨度不得超过31天")
    @Size(max = 30)
    private String createdTo;

    @ToolParam(required = false, description = "返回条数，范围1到10，省略时为10")
    @Min(1)
    @Max(10)
    private Integer limit = 10;

    public Long getMerchantId() { return merchantId; }
    public void setMerchantId(Long merchantId) { this.merchantId = merchantId; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public RefundStatus getRefundStatus() { return refundStatus; }
    public void setRefundStatus(RefundStatus refundStatus) { this.refundStatus = refundStatus; }
    public String getKeyword() { return keyword; }
    public void setKeyword(String keyword) { this.keyword = keyword; }
    public String getCreatedFrom() { return createdFrom; }
    public void setCreatedFrom(String createdFrom) { this.createdFrom = createdFrom; }
    public String getCreatedTo() { return createdTo; }
    public void setCreatedTo(String createdTo) { this.createdTo = createdTo; }
    public Integer getLimit() { return limit; }
    public void setLimit(Integer limit) { this.limit = limit; }
}
