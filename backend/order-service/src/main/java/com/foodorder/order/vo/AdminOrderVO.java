package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminOrderVO extends OrderLifecycleVO {
    private Long id;
    private String orderNo;
    private String username;
    private String shopName;
    private BigDecimal totalAmount;
    private String status;
    private String sourceType;
    private String remark;
    private LocalDateTime createTime;

}
