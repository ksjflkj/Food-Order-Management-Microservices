package com.foodorder.aichat.assistant.tool.copilot;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import org.springframework.ai.tool.annotation.ToolParam;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class AdminRefundQueueRequest {
    @ToolParam(required = false, description = "退款状态：PENDING、REJECTED、ARBITRATING、PROCESSING 或 REFUNDED")
    @Pattern(regexp = "(?i)^(PENDING|REJECTED|ARBITRATING|PROCESSING|REFUNDED)$")
    private String status;
    @ToolParam(required = false, description = "按商家ID筛选")
    @Positive private Long merchantId;
    @ToolParam(required = false, description = "开始时间，必须和to同时提供")
    private LocalDateTime from;
    @ToolParam(required = false, description = "结束时间，必须和from同时提供，跨度不超过31天")
    private LocalDateTime to;
    @ToolParam(required = false, description = "最小订单金额")
    @DecimalMin("0.00") private BigDecimal minAmount;
    @ToolParam(required = false, description = "最大订单金额")
    @DecimalMin("0.00") private BigDecimal maxAmount;
    @ToolParam(required = false, description = "最多返回10条，默认10")
    @Min(1) @Max(10) private Integer limit = 10;

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getMerchantId() { return merchantId; }
    public void setMerchantId(Long merchantId) { this.merchantId = merchantId; }
    public LocalDateTime getFrom() { return from; }
    public void setFrom(LocalDateTime from) { this.from = from; }
    public LocalDateTime getTo() { return to; }
    public void setTo(LocalDateTime to) { this.to = to; }
    public BigDecimal getMinAmount() { return minAmount; }
    public void setMinAmount(BigDecimal minAmount) { this.minAmount = minAmount; }
    public BigDecimal getMaxAmount() { return maxAmount; }
    public void setMaxAmount(BigDecimal maxAmount) { this.maxAmount = maxAmount; }
    public Integer getLimit() { return limit; }
    public void setLimit(Integer limit) { this.limit = limit; }
}
