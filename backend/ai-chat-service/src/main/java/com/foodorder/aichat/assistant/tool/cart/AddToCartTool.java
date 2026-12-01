package com.foodorder.aichat.assistant.tool.cart;

import com.foodorder.aichat.assistant.action.AssistantActionType;
import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.dto.AssistantCartPreviewCommand;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class AddToCartTool implements AssistantTool<AddToCartRequest> {
    private final CartActionProposalService proposalService;

    public AddToCartTool(CartActionProposalService proposalService) {
        this.proposalService = proposalService;
    }

    @Override
    public String name() {
        return "add_to_cart";
    }

    @Override
    public String description() {
        return "为明确的菜品和数量生成待确认加购动作；仅当菜品存在SKU或规格时填写skuId和selectedSpecs，"
                + "当菜品返回的skus为空时必须省略这两个字段；只生成确认卡片，不会立即修改购物车";
    }

    @Override
    public Class<AddToCartRequest> inputType() {
        return AddToCartRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.USER_ROLE;
    }

    @Override
    public ActionResult execute(AddToCartRequest request, AssistantRequestContext context) {
        return proposalService.propose(
                name(), AssistantActionType.ADD_TO_CART,
                new AssistantCartPreviewCommand(
                        "ADD", null, request.getDishId(), request.getSkuId(),
                        request.getQuantity(), request.getSelectedSpecs()
                ),
                context
        );
    }
}
