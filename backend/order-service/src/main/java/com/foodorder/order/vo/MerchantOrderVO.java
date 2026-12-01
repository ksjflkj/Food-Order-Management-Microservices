package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantOrderVO extends OrderLifecycleVO {
    private Long id;
    private String orderNo;
    private Long userId;
    private String username;
    private BigDecimal totalAmount;
    private String status;
    private String sourceType;
    private String remark;
    private LocalDateTime createTime;

}
