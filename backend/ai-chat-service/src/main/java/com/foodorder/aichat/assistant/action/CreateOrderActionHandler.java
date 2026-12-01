package com.foodorder.aichat.assistant.action;

import com.foodorder.aichat.assistant.AssistantRemoteCall;
import com.foodorder.aichat.client.OrderActionClient;
import com.foodorder.aichat.client.dto.AssistantOrderCreateCommand;
import com.foodorder.aichat.client.dto.AssistantOrderCreatedDTO;
import com.foodorder.common.exception.BusinessException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class CreateOrderActionHandler implements AssistantActionHandler {
    private final OrderActionClient client;

    public CreateOrderActionHandler(OrderActionClient client) {
        this.client = client;
    }

    @Override
    public AssistantActionType type() {
        return AssistantActionType.CREATE_ORDER;
    }

    @Override
    public Map<String, Object> execute(PendingAction action) {
        Map<String, Object> summary = action.summary();
        AssistantOrderCreatedDTO created = AssistantRemoteCall.requireData(
                () -> client.createOrder(
                        action.userId(),
                        new AssistantOrderCreateCommand(
                                action.actionId(),
                                requiredString(summary, "previewVersion"),
                                requiredAmount(summary, "payableAmount"),
                                requiredLong(summary, "addressId"),
                                optionalLong(summary, "couponId"),
                                optionalString(summary, "remark"),
                                optionalString(summary, "fulfillmentMode"),
                                optionalString(summary, "quoteNo")
                        )
                ),
                "订单创建服务暂时不可用"
        );
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderId", created.orderId());
        result.put("orderNo", created.orderNo());
        result.put("totalAmount", created.totalAmount());
        result.put("orderStatus", created.status());
        result.put("orderPath", "/app/orders/" + created.orderId());
        return result;
    }

    private String requiredString(Map<String, Object> summary, String field) {
        String value = optionalString(summary, field);
        if (value == null || value.isBlank()) {
            throw new BusinessException(409, "订单预览缺少必要字段，请重新预览");
        }
        return value;
    }

    private String optionalString(Map<String, Object> summary, String field) {
        Object value = summary.get(field);
        return value == null ? null : value.toString();
    }

    private Long requiredLong(Map<String, Object> summary, String field) {
        Long value = optionalLong(summary, field);
        if (value == null) {
            throw new BusinessException(409, "订单预览缺少必要字段，请重新预览");
        }
        return value;
    }

    private Long optionalLong(Map<String, Object> summary, String field) {
        Object value = summary.get(field);
        return value == null ? null : Long.valueOf(value.toString());
    }

    private BigDecimal requiredAmount(Map<String, Object> summary, String field) {
        Object value = summary.get(field);
        if (value == null) {
            throw new BusinessException(409, "订单预览缺少必要字段，请重新预览");
        }
        return new BigDecimal(value.toString());
    }
}
