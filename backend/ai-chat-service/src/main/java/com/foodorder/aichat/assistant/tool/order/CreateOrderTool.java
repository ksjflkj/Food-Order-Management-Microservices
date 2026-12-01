package com.foodorder.aichat.assistant.tool.order;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.aichat.assistant.action.AssistantActionService;
import com.foodorder.aichat.assistant.AssistantRemoteCall;
import com.foodorder.aichat.assistant.action.AssistantActionType;
import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.OrderActionClient;
import com.foodorder.aichat.client.dto.AssistantOrderPreviewCommand;
import com.foodorder.aichat.client.dto.AssistantOrderPreviewDTO;
import com.foodorder.aichat.vo.ActionProposalVO;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class CreateOrderTool implements AssistantTool<OrderPreviewRequest> {
    private static final TypeReference<Map<String, Object>> SUMMARY_TYPE = new TypeReference<>() {
    };

    private final OrderActionClient client;
    private final AssistantActionService actionService;
    private final ObjectMapper objectMapper;

    public CreateOrderTool(
            OrderActionClient client,
            AssistantActionService actionService,
            ObjectMapper objectMapper
    ) {
        this.client = client;
        this.actionService = actionService;
        this.objectMapper = objectMapper;
    }

    @Override
    public String name() {
        return "create_order";
    }

    @Override
    public String description() {
        return "重新校验当前购物车、地址、优惠和金额，并生成需要用户点击确认的下单动作；本工具本身不会创建订单或支付";
    }

    @Override
    public Class<OrderPreviewRequest> inputType() {
        return OrderPreviewRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.USER_ROLE;
    }

    @Override
    public ActionResult execute(OrderPreviewRequest request, AssistantRequestContext context) {
        AssistantOrderPreviewDTO preview = AssistantRemoteCall.requireData(
                () -> client.previewOrder(
                        context.userId(),
                        new AssistantOrderPreviewCommand(
                                request.getAddressId(), request.getCouponId(), request.getRemark(), request.getFulfillmentMode()
                        )
                ),
                "订单预览服务暂时不可用"
        );
        if (Boolean.FALSE.equals(preview.canCreate())) {
            return ActionResult.failure(name(), "ORDER_CREATE_DISABLED", preview.reason() == null ? "当前报价暂不可下单" : preview.reason());
        }
        if (context.proposalActionId() != null && (!Boolean.TRUE.equals(preview.canCreate())
                || !"DELIVERY".equals(preview.fulfillmentMode()) || preview.quoteNo() == null || preview.quoteNo().isBlank())) {
            return ActionResult.failure(name(), "ORDER_CREATE_DISABLED", "报价下单当前不可用，请在订单页面核实");
        }
        Map<String, Object> summary = new LinkedHashMap<>(
                objectMapper.convertValue(preview, SUMMARY_TYPE)
        );
        ActionProposalVO proposal = context.proposalActionId() == null
                ? actionService.createPendingAction(context.userId(), context.role(), AssistantActionType.CREATE_ORDER, summary)
                : actionService.createPendingAction(context.userId(), context.role(), AssistantActionType.CREATE_ORDER, summary, context.proposalActionId());
        AssistantReference merchant = new AssistantReference(
                "MERCHANT",
                preview.merchantId().toString(),
                preview.merchantName(),
                "/app/merchant/" + preview.merchantId()
        );
        return ActionResult.success(
                name(), "订单预览已生成，等待用户确认", proposal, List.of(merchant)
        );
    }
}
