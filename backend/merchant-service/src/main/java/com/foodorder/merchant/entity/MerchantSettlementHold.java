package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("merchant_settlement_hold")
public class MerchantSettlementHold {
    @TableId(type = IdType.INPUT)
    private String holdNo;
    private Long orderId;
    private Long merchantId;
    private Long riskCents;
    private Long frozenCents;
    private String status;
    private String freezeRequestNo;
    private String releaseRequestNo;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
