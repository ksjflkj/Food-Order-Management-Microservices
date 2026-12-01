package com.foodorder.marketing.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PointExchangeRequestDTO {
    @Size(max = 50, message = "收货人不能超过50个字符")
    private String receiverName;
    @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "收货手机号格式不正确")
    private String receiverPhone;
    @Size(max = 255, message = "收货地址不能超过255个字符")
    private String receiverAddress;

}
