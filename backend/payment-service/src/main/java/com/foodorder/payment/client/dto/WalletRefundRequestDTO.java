package com.foodorder.payment.client.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class WalletRefundRequestDTO {
    private Integer protocolVersion;
    private String originalPayRequestNo;
    private Long userId;
    private BigDecimal amount;
    private String bizType;
    private String bizNo;
    private String requestNo;
    private String remark;

}
