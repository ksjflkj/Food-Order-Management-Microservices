package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("merchant_receivable")
public class MerchantReceivable {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long adjustmentId;
    private Long merchantId;
    private Long originalCents;
    private Long remainingCents;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
