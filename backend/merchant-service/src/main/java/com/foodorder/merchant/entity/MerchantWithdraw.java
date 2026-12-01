package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("merchant_withdraw")
@Getter
@Setter
public class MerchantWithdraw {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long merchantId;
    private String requestNo;
    private BigDecimal amount;
    private String accountName;
    private String accountNo;
    private String bankName;
    private String status;
    private String rejectReason;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
