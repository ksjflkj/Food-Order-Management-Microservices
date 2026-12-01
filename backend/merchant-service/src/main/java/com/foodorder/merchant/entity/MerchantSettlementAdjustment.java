package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("merchant_settlement_adjustment")
public class MerchantSettlementAdjustment {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String afterSaleNo;
    private Long orderId;
    private Long merchantId;
    private String requestNo;
    private String requestDigest;
    private Long userRefundCents;
    private Long subsidyWithdrawalCents;
    private Long adjustmentCents;
    private Long availableDebitCents;
    private Long frozenConsumedCents;
    private Long debtAddedCents;
    private Boolean beforeBaseline;
    private LocalDateTime createTime;
}
