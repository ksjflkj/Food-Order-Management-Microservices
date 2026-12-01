package com.foodorder.aichat.assistant.tool.read;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.OrderAssistantClient;
import com.foodorder.aichat.client.dto.AssistantOrderSummaryDTO;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

@Component
public class GetUserOrdersTool implements AssistantTool<UserOrdersRequest> {
    private final OrderAssistantClient client;

    public GetUserOrdersTool(OrderAssistantClient client) {
        this.client = client;
    }

    @Override
    public String name() {
        return "get_user_orders";
    }

    @Override
    public String description() {
        return "查询当前用户本人最近订单，可按真实订单状态筛选，最多返回10条";
    }

    @Override
    public Class<UserOrdersRequest> inputType() {
        return UserOrdersRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.USER_ROLE;
    }

    @Override
    public ActionResult execute(UserOrdersRequest request, AssistantRequestContext context) {
        List<AssistantOrderSummaryDTO> data = ReadToolSupport.dataOrNull(
                () -> client.orders(context.userId(), request.getStatus(), request.getLimit())
        );
        List<AssistantOrderSummaryDTO> orders = data == null ? List.of() : data.stream().limit(10).toList();
        List<AssistantReference> references = orders.stream()
                .map(order -> new AssistantReference(
                        "ORDER", order.id().toString(), order.merchantName() + " " + order.orderNo(),
                        "/app/orders/" + order.id()
                ))
                .toList();
        return ActionResult.success(name(), orders, references);
    }
}
