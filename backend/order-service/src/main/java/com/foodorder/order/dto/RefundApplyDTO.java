package com.foodorder.order.dto;

import com.foodorder.common.constant.RefundReasonCode;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RefundApplyDTO {
    private RefundReasonCode reasonCode;

    @Size(max = 120, message = "补充说明不能超过120个字符")
    private String details;

    // Compatibility for older clients. New clients should send reasonCode + details.
    @Size(max = 200, message = "退款原因不能超过200个字符")
    private String reason;

}
