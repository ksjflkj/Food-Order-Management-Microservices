package com.foodorder.order.vo;

import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;

@Getter
@Setter
public class AfterSaleItemVO {
    private Long orderItemId;
    private Integer firstUnitNo;
    private Integer quantity;
    private BigDecimal goodsRefund;
    private BigDecimal platformSubsidyWithdrawal;
    private BigDecimal merchantDiscount;
}
