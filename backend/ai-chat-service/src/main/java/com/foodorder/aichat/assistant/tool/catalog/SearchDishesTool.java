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
public class SearchDishesTool implements AssistantTool<SearchDishesRequest> {
    private final ProductAssistantClient client;

    public SearchDishesTool(ProductAssistantClient client) {
        this.client = client;
    }

    @Override
    public String name() {
        return "search_dishes";
    }

    @Override
    public String description() {
        return "搜索在售菜品，默认按销量从高到低返回。仅支持可选字段 keyword、merchantId、categoryId、limit；"
                + "limit 必须为1-10，省略时为5。查询热销或热门菜品时只调用一次本工具并传空对象 {}，"
                + "不要先搜索商家或编造关键词。不支持 sort、sortBy、status 等额外字段。";
    }

    @Override
    public Class<SearchDishesRequest> inputType() {
        return SearchDishesRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.PUBLIC_ROLES;
    }

    @Override
    public ActionResult execute(SearchDishesRequest request, AssistantRequestContext context) {
        List<UserDishDTO> dishes = CatalogToolSupport.dataOrNull(() -> client.search(
                request.getKeyword(), request.getMerchantId(), request.getCategoryId(), request.getLimit()
        ));
        List<UserDishDTO> safeDishes = dishes == null ? List.of() : dishes.stream().limit(10).toList();
        List<AssistantReference> references = safeDishes.stream()
                .map(dish -> new AssistantReference(
                        "DISH", dish.getId().toString(), dish.getName(),
                        dish.getMerchantId() == null ? null : "/app/merchant/" + dish.getMerchantId()
                ))
                .toList();
        return ActionResult.success(name(), safeDishes, references);
    }
}
