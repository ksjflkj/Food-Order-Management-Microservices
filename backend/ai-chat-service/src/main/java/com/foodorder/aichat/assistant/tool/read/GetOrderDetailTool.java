package com.foodorder.aichat.assistant.tool.read;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.OrderAssistantClient;
import com.foodorder.aichat.client.dto.AssistantOrderDetailDTO;
import com.foodorder.common.exception.BusinessException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

@Component
public class GetOrderDetailTool implements AssistantTool<OrderDetailRequest> {
    private final OrderAssistantClient client;

    public GetOrderDetailTool(OrderAssistantClient client) {
        this.client = client;
    }

    @Override
    public String name() {
        return "get_order_detail";
    }

    @Override
    public String description() {
        return "按订单ID只读查询当前用户本人的订单详情、原承诺、最新预计、实际履约、自提保留截止及退款资源进度；未纳入新承诺规则不表示按时，下一步以订单页面为准；联系人和地址已脱敏，不返回自提码或联系原文，不代为确认改约或退款";
    }

    @Override
    public Class<OrderDetailRequest> inputType() {
        return OrderDetailRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.USER_ROLE;
    }

    @Override
    public ActionResult execute(OrderDetailRequest request, AssistantRequestContext context) {
        AssistantOrderDetailDTO order = ReadToolSupport.dataOrNull(
                () -> client.orderDetail(context.userId(), request.getOrderId())
        );
        if (order == null) {
            throw new BusinessException(404, "订单不存在或无权查看");
        }
        AssistantReference reference = new AssistantReference(
                "ORDER", order.id().toString(), order.merchantName() + " " + order.orderNo(),
                "/app/orders/" + order.id()
        );
        return ActionResult.success(name(), order, List.of(reference));
    }
}
