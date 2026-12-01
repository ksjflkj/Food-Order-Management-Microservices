package com.foodorder.marketing.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PointExchangeItemVO {
    private Long id;
    private String name;
    private String type;
    private Long couponId;
    private String couponType;
    private BigDecimal couponValue;
    private BigDecimal couponMinAmount;
    private String productName;
    private String productImage;
    private String productDescription;
    private Integer pointsCost;
    private Integer stock;
    private Integer eachLimit;
    private String status;
    private String runtimeStatus;
    private LocalDateTime startTime;
    private LocalDateTime endTime;

}
