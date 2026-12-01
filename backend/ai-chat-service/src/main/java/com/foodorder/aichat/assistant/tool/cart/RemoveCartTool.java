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
public class RemoveCartTool implements AssistantTool<RemoveCartRequest> {
    private final CartActionProposalService proposalService;

    public RemoveCartTool(CartActionProposalService proposalService) {
        this.proposalService = proposalService;
    }

    @Override
    public String name() {
        return "remove_cart";
    }

    @Override
    public String description() {
        return "按 get_cart 返回的 cartItemId 生成待确认删除动作；不会立即删除购物车商品";
    }

    @Override
    public Class<RemoveCartRequest> inputType() {
        return RemoveCartRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.USER_ROLE;
    }

    @Override
    public ActionResult execute(RemoveCartRequest request, AssistantRequestContext context) {
        return proposalService.propose(
                name(), AssistantActionType.REMOVE_CART,
                new AssistantCartPreviewCommand(
                        "REMOVE", request.getCartItemId(), null, null, null, null
                ),
                context
        );
    }
}
