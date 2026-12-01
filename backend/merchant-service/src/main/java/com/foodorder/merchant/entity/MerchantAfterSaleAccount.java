package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("merchant_after_sale_account")
public class MerchantAfterSaleAccount {
    @TableId(type = IdType.INPUT)
    private Long merchantId;
    private Long frozenCents;
    private Long debtCents;
    private LocalDateTime updateTime;
}
