package com.foodorder.aichat.assistant.tool.refund;

import com.foodorder.aichat.assistant.AssistantRemoteCall;
import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.OrderActionClient;
import com.foodorder.aichat.client.dto.AssistantRefundPreviewCommand;
import com.foodorder.aichat.client.dto.AssistantRefundPreviewDTO;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

@Component
public class PreviewRefundTool implements AssistantTool<RefundPreviewRequest> {
    private final OrderActionClient client;

    public PreviewRefundTool(OrderActionClient client) {
        this.client = client;
    }

    @Override
    public String name() {
        return "preview_refund";
    }

    @Override
    public String description() {
        return "使用用户选择的标准退款原因重新校验本人订单并生成退款申请预览；不会提交申请、审核或退款到账";
    }

    @Override
    public Class<RefundPreviewRequest> inputType() {
        return RefundPreviewRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.USER_ROLE;
    }

    @Override
    public ActionResult execute(RefundPreviewRequest request, AssistantRequestContext context) {
        AssistantRefundPreviewDTO preview = preview(request, context);
        return ActionResult.success(
                name(),
                "退款申请预览已生成，尚未提交",
                preview,
                List.of(RefundToolSupport.orderReference(
                        preview.orderId(), preview.orderNo(), preview.orderPath()
                ))
        );
    }

    AssistantRefundPreviewDTO preview(
            RefundPreviewRequest request,
            AssistantRequestContext context
    ) {
        return AssistantRemoteCall.requireData(
                () -> client.previewRefund(
                        context.userId(),
                        request.getOrderId(),
                        new AssistantRefundPreviewCommand(
                                request.getReasonCode(), request.getDetails()
                        )
                ),
                "退款申请预览服务暂时不可用"
        );
    }
}
