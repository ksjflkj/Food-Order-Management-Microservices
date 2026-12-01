package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("merchant_settlement_hold_source")
public class MerchantSettlementHoldSource {
    @TableId(type=IdType.INPUT) private String holdNo;
    private Long pendingCents;
    private Long availableCents;
}

