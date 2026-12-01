package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssistantMerchantDTO {
    private Long id;
    private String shopName;
    private String shopLogo;
    private String description;
    private Integer isOpen;
    private BigDecimal rating;

}
