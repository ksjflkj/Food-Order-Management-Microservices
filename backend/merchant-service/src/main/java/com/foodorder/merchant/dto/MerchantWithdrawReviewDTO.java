package com.foodorder.merchant.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantWithdrawReviewDTO {
    @NotNull(message = "提现申请ID不能为空")
    private Long id;
    @Size(max = 200, message = "拒绝原因不能超过200个字符")
    private String rejectReason;
    @Size(max = 80, message = "请求号不能超过80个字符")
    private String requestNo;
    private Long expectedVersion;
    @Size(max = 200, message = "审核原因不能超过200个字符")
    private String reason;

}
