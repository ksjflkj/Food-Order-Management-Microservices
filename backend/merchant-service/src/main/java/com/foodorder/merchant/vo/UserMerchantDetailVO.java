package com.foodorder.merchant.vo;

import java.math.BigDecimal;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UserMerchantDetailVO {
    private Long id;
    private String shopName;
    private String shopLogo;
    private String address;
    private BigDecimal longitude;
    private BigDecimal latitude;
    private String coordinateSystem;
    @JsonIgnore
    private String phone;
    private String description;
    private BigDecimal rating;
    private Integer isOpen;

    public UserMerchantDetailVO() {
    }

    public UserMerchantDetailVO(
            Long id,
            String shopName,
            String shopLogo,
            String address,
            String phone,
            String description,
            BigDecimal rating,
            Integer isOpen
    ) {
        this.id = id;
        this.shopName = shopName;
        this.shopLogo = shopLogo;
        this.address = address;
        this.phone = phone;
        this.description = description;
        this.rating = rating;
        this.isOpen = isOpen;
    }

}
