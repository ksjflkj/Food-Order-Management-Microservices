package com.foodorder.merchant.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantAuditDTO {
    @NotNull(message = "商家ID不能为空")
    private Long id;

    @NotNull(message = "审核状态不能为空")
    private Integer status;

    @Size(max = 500, message = "驳回理由不能超过500个字符")
    private String rejectReason;

}
