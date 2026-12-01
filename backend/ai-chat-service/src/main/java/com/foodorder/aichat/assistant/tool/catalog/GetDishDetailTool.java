package com.foodorder.aichat.assistant.tool.catalog;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.ProductAssistantClient;
import com.foodorder.aichat.client.dto.UserDishDTO;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

@Component
public class GetDishDetailTool implements AssistantTool<DishDetailRequest> {
    private final ProductAssistantClient client;

    public GetDishDetailTool(ProductAssistantClient client) {
        this.client = client;
    }

    @Override
    public String name() {
        return "get_dish_detail";
    }

    @Override
    public String description() {
        return "按菜品ID读取在售菜品的真实价格、库存、规格和SKU";
    }

    @Override
    public Class<DishDetailRequest> inputType() {
        return DishDetailRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.PUBLIC_ROLES;
    }

    @Override
    public ActionResult execute(DishDetailRequest request, AssistantRequestContext context) {
        UserDishDTO dish = CatalogToolSupport.dataOrNull(() -> client.detail(request.getDishId()));
        if (dish == null) {
            throw new com.foodorder.common.exception.BusinessException(404, "菜品不存在或已下架");
        }
        AssistantReference reference = new AssistantReference(
                "DISH", dish.getId().toString(), dish.getName(),
                dish.getMerchantId() == null ? null : "/app/merchant/" + dish.getMerchantId()
        );
        return ActionResult.success(name(), dish, List.of(reference));
    }
}
