package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Getter
@Setter
@TableName("merchant_business_rule")
public class MerchantBusinessRule {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long merchantId;
    private Long ruleVersion;
    private String configuration;
    private Long operatorId;
    private LocalDateTime createTime;
}
