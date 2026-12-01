package com.foodorder.payment.client.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class WalletTransactionDTO {
    private Long userId;
    private String transactionNo;
    /**
     * 流水类型（RECHARGE / PAY / REFUND）。
     *
     * <p>对账必须能判别贷记与借记：{@code uk_wallet_request_no} 是钱包侧全表全类型共享的
     * 唯一键，仅凭「按幂等键查到了一行」并不能推出「这笔钱被扣了」——查到的可能是一条入账。
     * 钱包 VO 一直返回该字段，此前本 DTO 没有对应属性而被 Jackson 丢弃，
     * 导致 {@code PaymentServiceImpl.findWalletDebit} 类型盲。
     */
    private String type;
    private BigDecimal amount;
    private String bizNo;
    private String requestNo;
    private BigDecimal balanceAfter;

}
