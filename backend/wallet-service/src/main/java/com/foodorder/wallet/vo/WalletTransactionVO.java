package com.foodorder.wallet.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class WalletTransactionVO {
    private Long id;
    private Long userId;
    private String transactionNo;
    private String type;
    private BigDecimal amount;
    private BigDecimal balanceBefore;
    private BigDecimal balanceAfter;
    private String bizType;
    private String bizNo;
    private String requestNo;
    private String remark;
    private LocalDateTime createTime;

}
