package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.OrderContextClient;
import com.foodorder.aichat.client.dto.MerchantOrderWorkbenchDTO;
import com.foodorder.common.constant.OrderRefundStatus;
import com.foodorder.common.exception.BusinessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "merchant-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class GetMerchantOrderWorkloadTool implements AssistantTool<MerchantOrderWorkbenchRequest> {
    private final OrderContextClient orderClient;

    public GetMerchantOrderWorkloadTool(OrderContextClient orderClient) {
        this.orderClient = orderClient;
    }

    @Override
    public String name() {
        return "get_merchant_order_workload";
    }

    @Override
    public String description() {
        return "查询本人有效门店的订单工作台，可限定本人门店、待接单、制作中、已出餐或退款待审核队列；"
                + "返回队列总量、最老等待时长和最多10条脱敏订单摘要，只读且不会处理订单";
    }

    @Override
    public Class<MerchantOrderWorkbenchRequest> inputType() {
        return MerchantOrderWorkbenchRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.MERCHANT_ROLE;
    }

    @Override
    public ActionResult execute(MerchantOrderWorkbenchRequest request, AssistantRequestContext context) {
        MerchantOrderWorkbenchRequest safeRequest = request == null
                ? new MerchantOrderWorkbenchRequest() : request;
        int limit = safeRequest.getLimit() == null ? 5 : safeRequest.getLimit();
        if (limit < 1 || limit > 10) {
            throw new BusinessException(400, "订单工作台明细数量必须在1到10之间");
        }
        MerchantOrderWorkbenchRequest.Focus focus = safeRequest.getFocus() == null
                ? MerchantOrderWorkbenchRequest.Focus.ALL : safeRequest.getFocus();
        Long merchantId = CopilotToolSupport.scopeMerchantId(safeRequest.getMerchantId(), context);
        MerchantOrderWorkbenchDTO workload = CopilotToolSupport.requireData(
                () -> orderClient.assistantMerchantOrderWorkbench(
                        context.userId(), merchantId, focus.name(), limit
                )
        );

        List<MerchantOrderWorkbenchDTO.Item> orders = workload.items() == null
                ? List.of() : workload.items().stream()
                        .filter(order -> order != null && order.id() != null)
                        .limit(limit)
                        .toList();
        List<CopilotInsightResult.Item> items = orders.stream().map(this::toItem).toList();
        List<AssistantReference> references = orders.stream().map(this::toReference).toList();
        List<CopilotInsightResult.Metric> metrics = new ArrayList<>(List.of(
                new CopilotInsightResult.Metric("今日新订单", String.valueOf(workload.todayOrderCount()), "info"),
                new CopilotInsightResult.Metric("待接单", String.valueOf(workload.pendingAcceptanceCount()), "warning"),
                new CopilotInsightResult.Metric("制作中", String.valueOf(workload.preparingCount()), "info"),
                new CopilotInsightResult.Metric("已出餐", String.valueOf(workload.readyCount()), "success"),
                new CopilotInsightResult.Metric("退款待审核", String.valueOf(workload.refundReviewCount()), "danger")
        ));
        if (workload.oldestPendingMinutes() != null) {
            metrics.add(new CopilotInsightResult.Metric(
                    "最久待处理", workload.oldestPendingMinutes() + "分钟", "warning"
            ));
        }
        CopilotInsightResult data = new CopilotInsightResult(
                name(), focus == MerchantOrderWorkbenchRequest.Focus.ALL
                        ? "订单工作台" : focusLabel(focus),
                workload.queriedAt() == null ? LocalDateTime.now() : workload.queriedAt(),
                List.of("服务端本人门店归属", "订单待处理队列全量聚合", "最多" + limit + "条脱敏摘要"),
                metrics, items, List.of(),
                new CopilotInsightResult.Navigation("打开订单管理", "/merchant/orders"),
                "仅查询本人有效门店，不包含顾客身份、电话、地址、订单备注或退款原因；"
                        + "不会处理订单，接单、出餐和退款审核仍需在订单管理页由商家人工操作。"
        );
        return ActionResult.success(name(), data, references);
    }

    private CopilotInsightResult.Item toItem(MerchantOrderWorkbenchDTO.Item order) {
        String badge = OrderRefundStatus.PENDING.equals(order.refundStatus())
                ? CopilotToolSupport.refundStatus(order.refundStatus())
                : attentionLabel(order.attentionType(), order.status());
        String merchant = order.merchantName() == null || order.merchantName().isBlank()
                ? "" : CopilotToolSupport.safeText(order.merchantName()) + " · ";
        String waiting = order.waitingMinutes() == null ? "" : " · 等待 " + order.waitingMinutes() + " 分钟";
        return new CopilotInsightResult.Item(
                String.valueOf(order.id()),
                "订单 " + CopilotToolSupport.safeText(order.orderNo()),
                merchant + CopilotToolSupport.money(order.totalAmount()) + " · "
                        + CopilotToolSupport.time(order.createdAt()) + waiting,
                badge,
                orderPath(order.id())
        );
    }

    private AssistantReference toReference(MerchantOrderWorkbenchDTO.Item order) {
        return new AssistantReference(
                "MERCHANT_ORDER", String.valueOf(order.id()),
                "订单 " + CopilotToolSupport.safeText(order.orderNo()), orderPath(order.id())
        );
    }

    private String attentionLabel(String attentionType, String status) {
        if (attentionType == null) {
            return CopilotToolSupport.orderStatus(status);
        }
        return switch (attentionType) {
            case "PENDING_ACCEPTANCE" -> "待接单";
            case "PREPARING" -> "制作中";
            case "READY" -> "已出餐/待收货";
            case "REFUND_REVIEW" -> "退款待审核";
            default -> CopilotToolSupport.orderStatus(status);
        };
    }

    private String focusLabel(MerchantOrderWorkbenchRequest.Focus focus) {
        return switch (focus) {
            case PENDING_ACCEPTANCE -> "待接单队列";
            case PREPARING -> "制作中队列";
            case READY -> "已出餐队列";
            case REFUND_REVIEW -> "退款待审核队列";
            case ALL -> "订单工作台";
        };
    }

    private String orderPath(Long orderId) {
        return "/merchant/orders/" + orderId;
    }
}
