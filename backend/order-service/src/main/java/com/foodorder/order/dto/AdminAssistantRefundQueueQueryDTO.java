package com.foodorder.order.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminAssistantRefundQueueQueryDTO {
    @Pattern(
            regexp = "(?i)^\\s*(PENDING|REJECTED|ARBITRATING|PROCESSING|REFUNDED)\\s*$",
            message = "退款状态参数非法"
    )
    private String status;

    @Positive(message = "商家ID必须大于0")
    private Long merchantId;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime from;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime to;

    @DecimalMin(value = "0.00", message = "最小金额不能小于0")
    private BigDecimal minAmount;

    @DecimalMin(value = "0.00", message = "最大金额不能小于0")
    private BigDecimal maxAmount;

    @Min(value = 1, message = "查询数量至少为1")
    @Max(value = 10, message = "查询数量不能超过10")
    private Integer limit = 10;

    @AssertTrue(message = "开始时间和结束时间必须同时提供")
    public boolean isTimeRangePaired() {
        return (from == null) == (to == null);
    }

    @AssertTrue(message = "开始时间不能晚于结束时间")
    public boolean isTimeRangeOrdered() {
        return from == null || to == null || !from.isAfter(to);
    }

    @AssertTrue(message = "查询时间跨度不能超过31天")
    public boolean isTimeRangeWithinLimit() {
        return from == null || to == null || from.isAfter(to)
                || Duration.between(from, to).compareTo(Duration.ofDays(31)) <= 0;
    }

    @AssertTrue(message = "最小金额不能大于最大金额")
    public boolean isAmountRangeOrdered() {
        return minAmount == null || maxAmount == null || minAmount.compareTo(maxAmount) <= 0;
    }
}
