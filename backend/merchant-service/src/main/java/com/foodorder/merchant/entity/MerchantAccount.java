package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("merchant_account")
@Getter
@Setter
public class MerchantAccount {
    @TableId
    private Long merchantId;
    private BigDecimal availableBalance;
    private BigDecimal pendingBalance;
    private BigDecimal settledAmount;
    private BigDecimal withdrawnAmount;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
