package com.foodorder.aichat.assistant.tool.refund;

import com.foodorder.common.constant.RefundReasonCode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.ai.tool.annotation.ToolParam;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RefundPreviewRequest {
    @ToolParam(description = "用户本人订单ID")
    @NotNull
    private Long orderId;

    @ToolParam(description = "用户选择的标准退款原因代码")
    @NotNull
    private RefundReasonCode reasonCode;

    @ToolParam(required = false, description = "退款原因补充说明，最多120个字符；没有补充时省略")
    @Size(max = 120)
    private String details;

}
