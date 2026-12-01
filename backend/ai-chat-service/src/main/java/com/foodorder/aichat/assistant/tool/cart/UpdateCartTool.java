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
public class UpdateCartTool implements AssistantTool<UpdateCartRequest> {
    private final CartActionProposalService proposalService;

    public UpdateCartTool(CartActionProposalService proposalService) {
        this.proposalService = proposalService;
    }

    @Override
    public String name() {
        return "update_cart";
    }

    @Override
    public String description() {
        return "按 get_cart 返回的 cartItemId 和目标数量生成待确认购物车更新动作；不会立即修改购物车";
    }

    @Override
    public Class<UpdateCartRequest> inputType() {
        return UpdateCartRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.USER_ROLE;
    }

    @Override
    public ActionResult execute(UpdateCartRequest request, AssistantRequestContext context) {
        return proposalService.propose(
                name(), AssistantActionType.UPDATE_CART,
                new AssistantCartPreviewCommand(
                        "UPDATE", request.getCartItemId(), null, null,
                        request.getQuantity(), null
                ),
                context
        );
    }
}
