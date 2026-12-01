package com.foodorder.order.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.Duration;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssistantMerchantOrderQueryDTO {
    @Positive(message = "商家ID必须大于0")
    private Long merchantId;
    @Pattern(
            regexp = "(?i)^\\s*(PENDING_PAYMENT|PAID|ACCEPTED|READY_FOR_RECEIPT|COMPLETED|RECEIVED|CANCELLED|REFUND_PENDING|REFUND_REJECTED|REFUND_ARBITRATING|REFUNDED)\\s*$",
            message = "订单状态参数非法"
    )
    private String status;
    @Pattern(
            regexp = "(?i)^\\s*(NONE|PENDING|REJECTED|ARBITRATING|PROCESSING|REFUNDED)\\s*$",
            message = "退款状态参数非法"
    )
    private String refundStatus;
    @Size(max = 64, message = "搜索关键词不能超过64个字符")
    private String keyword;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime createdFrom;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime createdTo;
    @Min(value = 1, message = "查询数量至少为1")
    @Max(value = 10, message = "查询数量不能超过10")
    private Integer limit = 10;

    @AssertTrue(message = "订单查询开始时间不能晚于结束时间")
    public boolean isCreatedRangeOrdered() {
        return createdFrom == null || createdTo == null || !createdFrom.isAfter(createdTo);
    }

    @AssertTrue(message = "订单查询开始时间和结束时间必须同时提供")
    public boolean isCreatedRangePaired() {
        return (createdFrom == null) == (createdTo == null);
    }

    @AssertTrue(message = "订单查询时间跨度不能超过31天")
    public boolean isCreatedRangeWithinLimit() {
        return createdFrom == null || createdTo == null || createdFrom.isAfter(createdTo)
                || Duration.between(createdFrom, createdTo).compareTo(Duration.ofDays(31)) <= 0;
    }
}
