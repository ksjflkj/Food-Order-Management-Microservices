package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.AssistantRemoteFanout;
import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.OrderContextClient;
import com.foodorder.aichat.client.dto.AdminOrderDTO;
import com.foodorder.aichat.client.dto.AdminOrderDetailDTO;
import com.foodorder.aichat.client.dto.PageResponseDTO;
import com.foodorder.aichat.config.AiProperties;
import com.foodorder.common.constant.OrderFulfillmentStatus;
import com.foodorder.common.constant.OrderRefundStatus;
import com.foodorder.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "admin-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class GetAdminOrderRisksTool implements AssistantTool<CopilotNoArgumentsRequest> {
    /** 已支付但商家迟迟未接单的运营告警窗口，与支付关单无关。 */
    private static final Duration MERCHANT_ACCEPTANCE_RISK_AGE = Duration.ofMinutes(30);
    /** 商家已接单但长时间未出餐的运营告警窗口，与支付关单无关。 */
    private static final Duration PREPARATION_RISK_AGE = Duration.ofMinutes(60);
    private static final String REMOTE_BUSY_MESSAGE = "订单风险服务繁忙，请稍后重试";

    private final OrderContextClient orderClient;
    private final Duration orderPaymentTimeout;
    private final AssistantRemoteFanout remoteFanout;

    public GetAdminOrderRisksTool(OrderContextClient orderClient, AiProperties properties) {
        this(orderClient, properties, new AssistantRemoteFanout(Runnable::run));
    }

    public GetAdminOrderRisksTool(
            OrderContextClient orderClient,
            AiProperties properties,
            Executor remoteExecutor
    ) {
        this(orderClient, properties, new AssistantRemoteFanout(remoteExecutor));
    }

    @Autowired
    public GetAdminOrderRisksTool(
            OrderContextClient orderClient,
            AiProperties properties,
            AssistantRemoteFanout remoteFanout
    ) {
        this.orderClient = orderClient;
        this.orderPaymentTimeout = requirePositivePaymentTimeout(
                properties.getAssistant().getOrderPaymentTimeout());
        this.remoteFanout = remoteFanout;
    }

    @Override
    public String name() {
        return "get_admin_order_risks";
    }

    @Override
    public String description() {
        return "按当前管理员 RBAC 对最近最多20笔订单做只读规则筛选，并汇总待仲裁订单材料；异常标记和材料摘要都不是审核或仲裁结论";
    }

    @Override
    public Class<CopilotNoArgumentsRequest> inputType() {
        return CopilotNoArgumentsRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.ADMIN_ROLE;
    }

    @Override
    public ActionResult execute(CopilotNoArgumentsRequest request, AssistantRequestContext context) {
        LocalDateTime queriedAt = LocalDateTime.now();
        try (AssistantRemoteFanout.Scope scope = remoteFanout.openScope()) {
            FutureTask<PageResponseDTO<AdminOrderDTO>> recentOrdersFuture = scope.submit(() ->
                    CopilotToolSupport.requireData(() ->
                            orderClient.adminOrders(context.userId(), context.role(), 1L, 20L))
            );
            FutureTask<PageResponseDTO<AdminOrderDTO>> arbitrationOrdersFuture = scope.submit(() ->
                    CopilotToolSupport.requireData(() -> orderClient.adminOrdersByFilter(
                            context.userId(), context.role(), null, OrderRefundStatus.ARBITRATING, 1L, 5L
                    ))
            );
            scope.awaitAllSubmitted();
            List<AdminOrderDTO> recentOrders = records(scope.completedValue(recentOrdersFuture));
            List<AdminOrderDTO> arbitrationOrders = records(scope.completedValue(arbitrationOrdersFuture));

            Map<Long, RiskOrder> riskOrders = new LinkedHashMap<>();
            for (AdminOrderDTO order : recentOrders) {
                String reason = riskReason(order, queriedAt);
                if (reason != null && order.getId() != null) {
                    riskOrders.put(order.getId(), new RiskOrder(order, reason));
                }
            }
            for (AdminOrderDTO order : arbitrationOrders) {
                if (order.getId() != null) {
                    riskOrders.put(order.getId(), new RiskOrder(order, "平台仲裁待人工处理"));
                }
            }

            List<CopilotInsightResult.Item> items = riskOrders.values().stream()
                    .limit(10)
                    .map(this::toItem)
                    .toList();
            List<CopilotInsightResult.Draft> drafts = new ArrayList<>();
            List<FutureTask<AdminOrderDetailDTO>> detailFutures = new ArrayList<>();
            for (AdminOrderDTO order : arbitrationOrders.stream().limit(5).toList()) {
                if (order.getId() == null) {
                    continue;
                }
                detailFutures.add(scope.submit(() -> CopilotToolSupport.requireData(
                        () -> orderClient.adminOrderDetail(context.userId(), context.role(), order.getId())
                )));
            }
            scope.awaitAllSubmitted();
            for (FutureTask<AdminOrderDetailDTO> detailFuture : detailFutures) {
                AdminOrderDetailDTO detail = scope.completedValue(detailFuture);
                if (detail != null) {
                    drafts.add(materialDraft(detail));
                }
            }
            List<AssistantReference> references = items.stream()
                    .map(item -> new AssistantReference("ADMIN_ORDER", item.id(), item.title(), item.path()))
                    .toList();
            long affectedMerchants = riskOrders.values().stream()
                    .map(risk -> CopilotToolSupport.safeText(risk.order().getShopName()))
                    .distinct()
                    .count();

            CopilotInsightResult data = new CopilotInsightResult(
                    name(),
                    "订单风险与仲裁材料",
                    queriedAt,
                    List.of("管理员最近20笔订单", "待仲裁订单筛选", "待仲裁订单只读详情"),
                    List.of(
                            new CopilotInsightResult.Metric("扫描订单", String.valueOf(recentOrders.size()), "info"),
                            new CopilotInsightResult.Metric("规则命中", String.valueOf(riskOrders.size()),
                                    riskOrders.isEmpty() ? "success" : "warning"),
                            new CopilotInsightResult.Metric("涉及商家", String.valueOf(affectedMerchants), "info"),
                            new CopilotInsightResult.Metric("待仲裁", String.valueOf(arbitrationOrders.size()),
                                    arbitrationOrders.isEmpty() ? "success" : "danger")
                    ),
                    items,
                    drafts,
                    new CopilotInsightResult.Navigation("打开订单监管", "/admin/orders"),
                    "异常规则仅用于提示，需人工核验；材料草稿不代表审核或仲裁结论，未触发资金退款或任何写操作。"
            );
            return ActionResult.success(name(), data, references);
        } catch (ExecutionException failure) {
            throw propagate(failure.getCause());
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new BusinessException(503, REMOTE_BUSY_MESSAGE);
        } catch (RejectedExecutionException | TimeoutException failure) {
            throw new BusinessException(503, REMOTE_BUSY_MESSAGE);
        }
    }

    private List<AdminOrderDTO> records(PageResponseDTO<AdminOrderDTO> page) {
        return page == null || page.getRecords() == null ? List.of() : page.getRecords();
    }

    private String riskReason(AdminOrderDTO order, LocalDateTime queriedAt) {
        if (OrderRefundStatus.ARBITRATING.equals(order.getRefundStatus()) || order.isCanArbitrate()) {
            return "平台仲裁待人工处理";
        }
        if (OrderRefundStatus.PENDING.equals(order.getRefundStatus())) {
            return "退款申请待商家审核";
        }
        if (OrderRefundStatus.PROCESSING.equals(order.getRefundStatus())) {
            return "资金退款处理中，需关注异步结果";
        }
        if (order.getCreateTime() == null) {
            return null;
        }
        Duration age = Duration.between(order.getCreateTime(), queriedAt);
        if (age.isNegative()) {
            age = Duration.ZERO;
        }
        // 状态词表走 common 常量（审查报告代码质量-中等：ai-chat 不再裸抄状态字符串）
        if (OrderFulfillmentStatus.PENDING_PAYMENT.equals(order.getStatus())
                && age.compareTo(orderPaymentTimeout) >= 0) {
            return "待支付订单已超过支付期限（" + durationLabel(orderPaymentTimeout) + "），需核验超时任务";
        }
        if (OrderFulfillmentStatus.PAID.equals(order.getStatus())
                && age.compareTo(MERCHANT_ACCEPTANCE_RISK_AGE) >= 0) {
            return "待接单订单创建超过30分钟，需人工核验";
        }
        if (OrderFulfillmentStatus.ACCEPTED.equals(order.getStatus())
                && age.compareTo(PREPARATION_RISK_AGE) >= 0) {
            return "制作中订单创建超过60分钟，需人工核验";
        }
        return null;
    }

    private static Duration requirePositivePaymentTimeout(Duration timeout) {
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("ai.assistant.order-payment-timeout 必须大于0");
        }
        return timeout;
    }

    private static String durationLabel(Duration duration) {
        long seconds = duration.getSeconds();
        if (seconds % 60 == 0) {
            return (seconds / 60) + "分钟";
        }
        return seconds + "秒";
    }

    private CopilotInsightResult.Item toItem(RiskOrder risk) {
        AdminOrderDTO order = risk.order();
        return new CopilotInsightResult.Item(
                String.valueOf(order.getId()),
                "订单 " + CopilotToolSupport.safeText(order.getOrderNo()),
                CopilotToolSupport.safeText(order.getShopName()) + " · "
                        + CopilotToolSupport.money(order.getTotalAmount()) + " · "
                        + CopilotToolSupport.orderStatus(order.getStatus()),
                risk.reason(),
                "/admin/orders/" + order.getId()
        );
    }

    private CopilotInsightResult.Draft materialDraft(AdminOrderDetailDTO detail) {
        String content = "订单 " + CopilotToolSupport.safeText(detail.getOrderNo())
                + " 当前处于“" + CopilotToolSupport.refundStatus(detail.getRefundStatus()) + "”。"
                + "用户退款理由：" + CopilotToolSupport.safeText(detail.getRefundReason()) + "；"
                + "商家拒绝理由：" + CopilotToolSupport.safeText(detail.getRefundRejectReason()) + "。"
                + "请人工核验履约记录、双方举证和资金状态后，依据平台规则作出决定。"
                + "本草稿不代表已审核、已仲裁或已退款。";
        return new CopilotInsightResult.Draft(
                String.valueOf(detail.getId()),
                "订单 " + CopilotToolSupport.safeText(detail.getOrderNo()) + " 人工复核意见草稿",
                content + "建议结论：待人工确认。"
        );
    }

    private record RiskOrder(AdminOrderDTO order, String reason) {
    }

    private RuntimeException propagate(Throwable cause) {
        if (cause instanceof BusinessException business) {
            return business;
        }
        if (cause instanceof Error error) {
            throw error;
        }
        return new BusinessException(503, REMOTE_BUSY_MESSAGE);
    }

}
