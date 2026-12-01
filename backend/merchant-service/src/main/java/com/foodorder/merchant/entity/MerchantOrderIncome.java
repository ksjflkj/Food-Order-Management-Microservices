package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("merchant_order_income")
public class MerchantOrderIncome {
    @TableId(type = IdType.INPUT)
    private Long orderId;
    private Long merchantId;
    private String ruleVersion;
    private Long baselineCents;
    private Long adjustedCents;
    private Boolean baselineReceived;
    private String baselineRequestNo;
    private String baselineDigest;
    private Long cashCreditCents;
    private Long frozenCreditCents;
    private Long debtOffsetCents;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
