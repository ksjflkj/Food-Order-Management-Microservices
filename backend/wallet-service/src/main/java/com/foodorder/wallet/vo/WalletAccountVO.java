package com.foodorder.wallet.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class WalletAccountVO {
    private Long userId;
    private BigDecimal balance;
    private BigDecimal totalRecharged;
    private BigDecimal totalPaid;
    private BigDecimal totalRefunded;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
