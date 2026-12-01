package com.foodorder.merchant.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantSettlementRecordVO {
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
