package com.foodorder.marketing.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CouponVO {
    private Long id;
    private Long merchantId;
    private String merchantName;
    private String name;
    private String type;
    private BigDecimal value;
    private BigDecimal minAmount;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Integer totalCount;
    private Integer remainCount;
    private Integer eachLimit;
    private String status;
    private String runtimeStatus;
    private Boolean received;
    private Long ownedCount;

}
