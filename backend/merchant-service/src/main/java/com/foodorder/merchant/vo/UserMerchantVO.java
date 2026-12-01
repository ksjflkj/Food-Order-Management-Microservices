package com.foodorder.merchant.vo;

import java.math.BigDecimal;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UserMerchantVO {
    private Long id;
    private String shopName;
    private String shopLogo;
    private String address;
    @JsonIgnore
    private String phone;
    private String description;
    private Integer isOpen;
    private BigDecimal rating;

}
