package com.foodorder.wallet.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class WalletTransactionQueryDTO {
    private Long current;
    private Long size;
    private String type;

}
