package com.foodorder.aichat.assistant.tool.refund;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.aichat.assistant.action.AssistantActionService;
import com.foodorder.aichat.assistant.action.AssistantActionType;
import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.dto.AssistantRefundPreviewDTO;
import com.foodorder.aichat.vo.ActionProposalVO;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class SubmitRefundRequestTool implements AssistantTool<RefundPreviewRequest> {
    private static final TypeReference<Map<String, Object>> SUMMARY_TYPE = new TypeReference<>() {
    };

    private final PreviewRefundTool previewTool;
    private final AssistantActionService actionService;
    private final ObjectMapper objectMapper;

    public SubmitRefundRequestTool(
            PreviewRefundTool previewTool,
            AssistantActionService actionService,
            ObjectMapper objectMapper
    ) {
        this.previewTool = previewTool;
        this.actionService = actionService;
        this.objectMapper = objectMapper;
    }

    @Override
    public String name() {
        return "submit_refund_request";
    }

    @Override
    public String description() {
        return "重新校验退款资格和原因，并生成必须由用户点击确认的退款申请动作；本工具不会直接提交、审核、仲裁或执行资金退款";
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
        AssistantRefundPreviewDTO preview = previewTool.preview(request, context);
        Map<String, Object> summary = new LinkedHashMap<>(
                objectMapper.convertValue(preview, SUMMARY_TYPE)
        );
        ActionProposalVO proposal = actionService.createPendingAction(
                context.userId(),
                context.role(),
                AssistantActionType.SUBMIT_REFUND_REQUEST,
                summary
        );
        return ActionResult.success(
                name(),
                "退款申请预览已生成，等待用户确认",
                proposal,
                List.of(RefundToolSupport.orderReference(
                        preview.orderId(), preview.orderNo(), preview.orderPath()
                ))
        );
    }
}
