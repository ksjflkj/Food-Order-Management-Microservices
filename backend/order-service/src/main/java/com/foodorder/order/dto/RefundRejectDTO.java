package com.foodorder.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RefundRejectDTO {
    @NotBlank(message = "拒绝原因不能为空")
    @Size(max = 200, message = "拒绝原因不能超过200个字符")
    private String rejectReason;

}
