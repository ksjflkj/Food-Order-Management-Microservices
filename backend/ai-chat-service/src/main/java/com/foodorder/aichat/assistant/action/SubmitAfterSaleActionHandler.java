package com.foodorder.aichat.assistant.action;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.aichat.assistant.AssistantRemoteCall;
import com.foodorder.aichat.client.OrderActionClient;
import com.foodorder.aichat.client.dto.AfterSaleApplyCommand;
import com.foodorder.common.constant.RefundReasonCode;
import com.foodorder.common.exception.BusinessException;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.util.*;

@Component
public class SubmitAfterSaleActionHandler implements AssistantActionHandler {
    private final OrderActionClient client;
    private final ObjectMapper json;
    public SubmitAfterSaleActionHandler(OrderActionClient client,ObjectMapper json) { this.client=client; this.json=json; }
    public AssistantActionType type() { return AssistantActionType.SUBMIT_AFTER_SALE_REQUEST; }
    public Map<String,Object> execute(PendingAction action) {
        var summary=action.summary(); final AfterSaleApplyCommand command; final Long orderId;
        try {
            orderId=Long.valueOf(required(summary,"orderId"));
            command=new AfterSaleApplyCommand(action.actionId(),Long.valueOf(required(summary,"expectedVersion")),Long.valueOf(required(summary,"expectedFulfillmentVersion")),
                    json.convertValue(summary.get("items"),new TypeReference<List<AfterSaleApplyCommand.ItemQuantity>>() {}),
                    new BigDecimal(required(summary,"packagingRefund")),new BigDecimal(required(summary,"deliveryRefund")),
                    RefundReasonCode.valueOf(required(summary,"reasonCode")),Objects.toString(summary.get("reasonDetails"),null),List.of(),required(summary,"previewDigest"));
        } catch (RuntimeException invalid) { throw new BusinessException(409,"售后方案不完整，请重新生成并确认"); }
        // 原动作号用于正式申请的幂等；状态变化由正式业务拒绝，不能自动改金额后继续执行。
        var result=AssistantRemoteCall.requireData(() -> client.applyAfterSale(action.userId(),orderId,command),"售后申请结果暂未确认");
        String message="REQUESTED".equals(result.status()) ? "售后申请已提交，等待审核，尚未退款到账"
                : "售后申请已按原规则受理，请在售后记录中查看退款进度";
        return Map.of("orderId",orderId,"orderPath","/app/orders/"+orderId,"afterSaleId",result.afterSaleId(),"afterSaleNo",result.afterSaleNo(),
                "afterSaleStatus",result.status(),"message",message);
    }
    private static String required(Map<String,Object> summary,String field) {
        Object value=summary.get(field); if (value==null || value.toString().isBlank()) throw new IllegalArgumentException(field); return value.toString();
    }
}
