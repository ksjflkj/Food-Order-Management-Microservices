package com.foodorder.marketing.vo;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PointAccountVO {
    private Long userId;
    private Integer balance;
    private Integer totalEarned;
    private Integer totalSpent;
    private Integer pendingDeduction = 0;
    private Long pendingCredit = 0L;

}
