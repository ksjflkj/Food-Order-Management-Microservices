package com.foodorder.aichat.assistant.tool.read;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.OrderAssistantClient;
import com.foodorder.aichat.client.dto.AssistantCartItemDTO;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

@Component
public class GetCartTool implements AssistantTool<NoArgumentsRequest> {
    private final OrderAssistantClient client;

    public GetCartTool(OrderAssistantClient client) {
        this.client = client;
    }

    @Override
    public String name() {
        return "get_cart";
    }

    @Override
    public String description() {
        return "读取当前用户本人的购物车，返回最多10项真实菜品、规格、数量、价格和库存";
    }

    @Override
    public Class<NoArgumentsRequest> inputType() {
        return NoArgumentsRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.USER_ROLE;
    }

    @Override
    public ActionResult execute(NoArgumentsRequest request, AssistantRequestContext context) {
        List<AssistantCartItemDTO> data = ReadToolSupport.dataOrNull(() -> client.cart(context.userId()));
        List<AssistantCartItemDTO> cart = data == null ? List.of() : data.stream().limit(10).toList();
        List<AssistantReference> references = cart.stream()
                .map(item -> new AssistantReference(
                        "DISH", item.dishId().toString(), item.dishName(),
                        item.merchantId() == null ? null : "/app/merchant/" + item.merchantId()
                ))
                .toList();
        return ActionResult.success(name(), cart, references);
    }
}
