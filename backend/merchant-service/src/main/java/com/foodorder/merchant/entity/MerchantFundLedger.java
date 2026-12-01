package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("merchant_fund_ledger")
public class MerchantFundLedger {
    @TableId(type=IdType.AUTO) private Long id;
    private Long merchantId;
    private String eventKey;
    private String eventType;
    private Long orderId;
    private Long originLedgerId;
    private Long pendingDelta;
    private Long availableDelta;
    private Long afterSaleDelta;
    private Long withdrawHoldDelta;
    private Long debtDelta;
    private Long withdrawnDelta;
    private Long earnedDelta;
    private String beforeJson;
    private String afterJson;
    private LocalDateTime createTime;
}

