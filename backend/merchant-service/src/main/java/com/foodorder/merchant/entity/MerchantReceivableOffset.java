package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("merchant_receivable_offset")
public class MerchantReceivableOffset {
    @TableId(type=IdType.AUTO) private Long id;
    private Long merchantId;
    private Long receivableId;
    private String creditKey;
    private Long amountCents;
    private LocalDateTime createTime;
}

