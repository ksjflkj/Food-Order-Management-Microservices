package com.foodorder.aichat.assistant.tool.cart;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.aichat.assistant.AssistantRemoteCall;
import com.foodorder.aichat.assistant.action.AssistantActionService;
import com.foodorder.aichat.assistant.action.AssistantActionType;
import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.client.OrderActionClient;
import com.foodorder.aichat.client.dto.AssistantCartPreviewCommand;
import com.foodorder.aichat.client.dto.AssistantCartPreviewDTO;
import com.foodorder.aichat.vo.ActionProposalVO;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class CartActionProposalService {
    private static final TypeReference<Map<String, Object>> SUMMARY_TYPE = new TypeReference<>() {
    };

    private final OrderActionClient client;
    private final AssistantActionService actionService;
    private final ObjectMapper objectMapper;

    public CartActionProposalService(
            OrderActionClient client,
            AssistantActionService actionService,
            ObjectMapper objectMapper
    ) {
        this.client = client;
        this.actionService = actionService;
        this.objectMapper = objectMapper;
    }

    public ActionResult propose(
            String toolName,
            AssistantActionType actionType,
            AssistantCartPreviewCommand command,
            AssistantRequestContext context
    ) {
        AssistantCartPreviewDTO preview = AssistantRemoteCall.requireData(
                () -> client.previewCart(context.userId(), command),
                "购物车预览服务暂时不可用"
        );
        Map<String, Object> summary = new LinkedHashMap<>(
                objectMapper.convertValue(preview, SUMMARY_TYPE)
        );
        ActionProposalVO proposal = context.proposalActionId() == null
                ? actionService.createPendingAction(context.userId(), context.role(), actionType, summary)
                : actionService.createPendingAction(context.userId(), context.role(), actionType, summary, context.proposalActionId());
        AssistantReference reference = new AssistantReference(
                "DISH", preview.dishId().toString(), preview.dishName(),
                "/app/merchant/" + preview.merchantId()
        );
        return ActionResult.success(
                toolName, "购物车变更已生成，等待用户确认", proposal, List.of(reference)
        );
    }

}
