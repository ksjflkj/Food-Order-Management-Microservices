package com.foodorder.aichat.assistant.action;

import com.foodorder.aichat.assistant.AssistantRemoteCall;
import com.foodorder.aichat.client.OrderActionClient;
import com.foodorder.aichat.client.dto.AssistantRefundSubmitCommand;
import com.foodorder.aichat.client.dto.AssistantRefundSubmittedDTO;
import com.foodorder.common.constant.RefundReasonCode;
import com.foodorder.common.exception.BusinessException;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class SubmitRefundActionHandler implements AssistantActionHandler {
    private final OrderActionClient client;

    public SubmitRefundActionHandler(OrderActionClient client) {
        this.client = client;
    }

    @Override
    public AssistantActionType type() {
        return AssistantActionType.SUBMIT_REFUND_REQUEST;
    }

    @Override
    public Map<String, Object> execute(PendingAction action) {
        Map<String, Object> summary = action.summary();
        Long orderId = requiredLong(summary, "orderId");
        AssistantRefundSubmittedDTO submitted = AssistantRemoteCall.requireData(
                () -> client.submitRefund(
                        action.userId(),
                        orderId,
                        new AssistantRefundSubmitCommand(
                                action.actionId(),
                                requiredString(summary, "previewVersion"),
                                requiredReasonCode(summary),
                                optionalString(summary, "details")
                        )
                ),
                "退款申请服务暂时不可用"
        );
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderId", submitted.orderId());
        result.put("orderNo", submitted.orderNo());
        result.put("refundStatus", submitted.refundStatus());
        result.put("refundMode", submitted.refundMode());
        result.put("message", submitted.message());
        result.put("orderPath", submitted.orderPath());
        result.put("submittedAt", submitted.submittedAt());
        return result;
    }

    private String requiredString(Map<String, Object> summary, String field) {
        String value = optionalString(summary, field);
        if (value == null || value.isBlank()) {
            throw new BusinessException(409, "退款预览缺少必要字段，请重新预览");
        }
        return value;
    }

    private String optionalString(Map<String, Object> summary, String field) {
        Object value = summary.get(field);
        return value == null ? null : value.toString();
    }

    private Long requiredLong(Map<String, Object> summary, String field) {
        String value = requiredString(summary, field);
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException ex) {
            throw new BusinessException(409, "退款预览订单标识无效，请重新预览");
        }
    }

    private RefundReasonCode requiredReasonCode(Map<String, Object> summary) {
        try {
            return RefundReasonCode.valueOf(requiredString(summary, "reasonCode"));
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(409, "退款原因已失效，请重新预览");
        }
    }
}
