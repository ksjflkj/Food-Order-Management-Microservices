package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("merchant_settlement_item")
public class MerchantSettlementItem {
    @TableId(type=IdType.INPUT) private Long orderId;
    private Long merchantId;
    private String ruleVersion;
    private Long grossCents;
    private Long commissionCents;
    private Long goodsCents;
    private Long merchantDiscountCents;
    private Long platformDiscountCents;
    private Long packagingCents;
    private Long deliveryCents;
    private Long netAdjustedCents;
    private Long pendingCents;
    private Boolean released;
    private LocalDateTime dueAt;
    private Long rowVersion;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}

