package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CouponDTO {
    private String name;
    private String type;
    private BigDecimal value;
    private BigDecimal minAmount;
    private LocalDateTime endTime;

}
