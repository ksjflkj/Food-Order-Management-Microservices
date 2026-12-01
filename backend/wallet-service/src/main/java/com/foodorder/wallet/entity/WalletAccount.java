package com.foodorder.wallet.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("wallet_account")
@Getter
@Setter
public class WalletAccount {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private BigDecimal balance;
    private BigDecimal totalRecharged;
    private BigDecimal totalPaid;
    private BigDecimal totalRefunded;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
