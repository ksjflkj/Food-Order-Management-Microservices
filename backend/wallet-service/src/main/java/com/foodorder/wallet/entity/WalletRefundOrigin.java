package com.foodorder.wallet.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@TableName("wallet_refund_origin")
@Getter
@Setter
public class WalletRefundOrigin {
    @TableId(type = IdType.INPUT) private Long refundTransactionId;
    private Long originalPayTransactionId;
    private String originalPayRequestNo;
    private LocalDateTime createTime;
}
