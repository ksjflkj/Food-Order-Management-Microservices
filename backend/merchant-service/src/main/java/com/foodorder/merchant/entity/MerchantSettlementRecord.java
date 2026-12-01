package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("merchant_settlement_record")
@Getter
@Setter
public class MerchantSettlementRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long merchantId;
    private String type;
    private BigDecimal amount;
    private BigDecimal balanceAfter;
    private String bizType;
    private Long bizId;
    private String requestNo;
    private String remark;
    private LocalDateTime createTime;

}
