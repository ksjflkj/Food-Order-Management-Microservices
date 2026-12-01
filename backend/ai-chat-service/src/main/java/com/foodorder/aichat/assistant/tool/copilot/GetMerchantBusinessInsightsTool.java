package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.AssistantRemoteFanout;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.OrderContextClient;
import com.foodorder.aichat.client.ProductContextClient;
import com.foodorder.aichat.client.dto.MerchantCatalogHealthDTO;
import com.foodorder.aichat.client.dto.MerchantSalesTrendDTO;
import com.foodorder.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "merchant-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class GetMerchantBusinessInsightsTool implements AssistantTool<MerchantBusinessInsightsRequest> {
    private static final BigDecimal HIGH_REFUND_RATE = new BigDecimal("10");
    private static final String REMOTE_BUSY_MESSAGE = "经营分析服务繁忙，请稍后重试";

    private final OrderContextClient orderClient;
    private final ProductContextClient productClient;
    private final AssistantRemoteFanout remoteFanout;

    public GetMerchantBusinessInsightsTool(
            OrderContextClient orderClient,
            ProductContextClient productClient
    ) {
        this(orderClient, productClient, new AssistantRemoteFanout(Runnable::run));
    }

    public GetMerchantBusinessInsightsTool(
            OrderContextClient orderClient,
            ProductContextClient productClient,
            Executor remoteExecutor
    ) {
        this(orderClient, productClient, new AssistantRemoteFanout(remoteExecutor));
    }

    @Autowired
    public GetMerchantBusinessInsightsTool(
            OrderContextClient orderClient,
            ProductContextClient productClient,
            AssistantRemoteFanout remoteFanout
    ) {
        this.orderClient = orderClient;
        this.productClient = productClient;
        this.remoteFanout = remoteFanout;
    }

    @Override
    public String name() {
        return "get_merchant_business_insights";
    }

    @Override
    public String description() {
        return "查询本人有效门店的经营摘要。可限定本人门店和7或30天周期；"
                + "OVERVIEW返回销售、退款和目录摘要，DISHES返回热销与低库存，"
                + "ACTIVITY只生成不会执行的运营建议草稿";
    }

    @Override
    public Class<MerchantBusinessInsightsRequest> inputType() {
        return MerchantBusinessInsightsRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.MERCHANT_ROLE;
    }

    @Override
    public ActionResult execute(MerchantBusinessInsightsRequest request, AssistantRequestContext context) {
        MerchantBusinessInsightsRequest safeRequest = request == null
                ? new MerchantBusinessInsightsRequest() : request;
        MerchantBusinessInsightsRequest.Focus focus = safeRequest.getFocus() == null
                ? MerchantBusinessInsightsRequest.Focus.OVERVIEW : safeRequest.getFocus();
        int days = safeRequest.getDays() == null ? 7 : safeRequest.getDays();
        if (days != 7 && days != 30) {
            throw new BusinessException(400, "经营分析周期仅支持7天或30天");
        }
        Long merchantId = CopilotToolSupport.scopeMerchantId(safeRequest.getMerchantId(), context);
        try (AssistantRemoteFanout.Scope scope = remoteFanout.openScope()) {
            FutureTask<MerchantSalesTrendDTO> salesFuture = scope.submit(() ->
                    CopilotToolSupport.requireData(() -> orderClient.assistantMerchantSalesTrends(
                            context.userId(), merchantId, days, true, 5
                    ))
            );
            FutureTask<MerchantCatalogHealthDTO> catalogFuture = scope.submit(() ->
                    CopilotToolSupport.requireData(() -> productClient.merchantCatalogHealth(
                            context.userId(), merchantId,
                            focus == MerchantBusinessInsightsRequest.Focus.DISHES ? "LOW_STOCK" : null,
                            5
                    ))
            );
            scope.awaitAllSubmitted();
            MerchantSalesTrendDTO sales = scope.completedValue(salesFuture);
            MerchantCatalogHealthDTO catalog = scope.completedValue(catalogFuture);

            List<CopilotInsightResult.Item> items = focus == MerchantBusinessInsightsRequest.Focus.ACTIVITY
                    ? List.of() : items(sales, catalog, focus);
            List<CopilotInsightResult.Draft> drafts = focus == MerchantBusinessInsightsRequest.Focus.ACTIVITY
                    ? activityDrafts(sales, catalog) : List.of();
            CopilotInsightResult data = new CopilotInsightResult(
                    name(), title(focus), queriedAt(sales),
                    List.of("服务端本人门店归属", days + "天订单销售趋势", "在售菜品目录健康度"),
                    metrics(sales, catalog, focus),
                    items,
                    drafts,
                    navigation(focus),
                    boundaryNotice(focus, sales)
            );
            return ActionResult.success(name(), data, List.of());
        } catch (ExecutionException failure) {
            throw propagate(failure.getCause());
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new BusinessException(503, REMOTE_BUSY_MESSAGE);
        } catch (RejectedExecutionException | TimeoutException failure) {
            throw new BusinessException(503, REMOTE_BUSY_MESSAGE);
        }
    }

    private List<CopilotInsightResult.Metric> metrics(
            MerchantSalesTrendDTO sales,
            MerchantCatalogHealthDTO catalog,
            MerchantBusinessInsightsRequest.Focus focus
    ) {
        if (focus == MerchantBusinessInsightsRequest.Focus.DISHES) {
            return List.of(
                    new CopilotInsightResult.Metric("周期热销菜品", String.valueOf(size(sales.topDishes())), "info"),
                    lowStockMetric(catalog)
            );
        }
        if (focus == MerchantBusinessInsightsRequest.Focus.ACTIVITY && sales.paidOrderCount() == 0) {
            return List.of(new CopilotInsightResult.Metric("数据状态", "暂无订单样本", "warning"));
        }
        List<CopilotInsightResult.Metric> metrics = new ArrayList<>(List.of(
                new CopilotInsightResult.Metric("周期订单", String.valueOf(sales.orderCount()), "info"),
                new CopilotInsightResult.Metric("支付订单", String.valueOf(sales.paidOrderCount()), "info"),
                new CopilotInsightResult.Metric("净销售额", CopilotToolSupport.money(sales.netSalesAmount()), "success"),
                new CopilotInsightResult.Metric("客单价", CopilotToolSupport.money(sales.averageOrderAmount()), "info"),
                new CopilotInsightResult.Metric("退款额", CopilotToolSupport.money(sales.refundAmount()),
                        CopilotToolSupport.zero(sales.refundAmount()).signum() == 0 ? "success" : "warning"),
                new CopilotInsightResult.Metric("退款率", CopilotToolSupport.percent(sales.refundRate()),
                        CopilotToolSupport.zero(sales.refundRate()).compareTo(HIGH_REFUND_RATE) >= 0 ? "danger" : "success"),
                lowStockMetric(catalog)
        ));
        if (sales.comparison() != null && sales.comparison().netSalesAmountChangeRate() != null) {
            metrics.add(new CopilotInsightResult.Metric(
                    "净销售额环比", signedPercent(sales.comparison().netSalesAmountChangeRate()), "info"
            ));
        }
        return List.copyOf(metrics);
    }

    private List<CopilotInsightResult.Item> items(
            MerchantSalesTrendDTO sales,
            MerchantCatalogHealthDTO catalog,
            MerchantBusinessInsightsRequest.Focus focus
    ) {
        List<CopilotInsightResult.Item> items = new ArrayList<>();
        List<MerchantSalesTrendDTO.TopDish> topDishes = sales.topDishes() == null ? List.of() : sales.topDishes();
        for (MerchantSalesTrendDTO.TopDish dish : topDishes) {
            if (dish == null || dish.dishId() == null) {
                continue;
            }
            items.add(new CopilotInsightResult.Item(
                    String.valueOf(dish.dishId()),
                    CopilotToolSupport.safeText(dish.dishName()),
                    "周期销量 " + dish.salesCount() + " 份 · 销售额 " + CopilotToolSupport.money(dish.salesAmount()),
                    "周期热销",
                    "/merchant/statistics"
            ));
        }
        if (focus == MerchantBusinessInsightsRequest.Focus.DISHES) {
            List<MerchantCatalogHealthDTO.Issue> issues = catalog.items() == null ? List.of() : catalog.items();
            for (MerchantCatalogHealthDTO.Issue issue : issues) {
                if (issue == null || issue.dishId() == null) {
                    continue;
                }
                items.add(new CopilotInsightResult.Item(
                        String.valueOf(issue.dishId()),
                        CopilotToolSupport.safeText(issue.dishName()),
                        issue.stock() == null || issue.stock() < 0 ? "不限库存" : "当前库存 " + issue.stock(),
                        "低库存",
                        "/merchant/dish"
                ));
            }
        }
        return List.copyOf(items);
    }

    private List<CopilotInsightResult.Draft> activityDrafts(
            MerchantSalesTrendDTO sales,
            MerchantCatalogHealthDTO catalog
    ) {
        if (sales.paidOrderCount() == 0) {
            return List.of();
        }
        String suggestion;
        if (CopilotToolSupport.zero(sales.refundRate()).compareTo(HIGH_REFUND_RATE) >= 0) {
            suggestion = "当前退款率偏高，建议先核查履约和售后原因，再决定是否开展促销。";
        } else if (catalog.lowStock() > 0) {
            suggestion = "建议先确认低库存菜品的实际可售量，再围绕库存充足的周期热销菜品评估活动。";
        } else {
            suggestion = "可围绕周期热销菜品评估限时套餐，并由商家人工核算毛利、库存、优惠上限和活动周期。";
        }
        return List.of(new CopilotInsightResult.Draft(
                "activity-suggestion", "活动建议草稿",
                suggestion + "当前数据不含曝光、点击、核销、归因或毛利，草稿未创建任何活动。"
        ));
    }

    private CopilotInsightResult.Metric lowStockMetric(MerchantCatalogHealthDTO catalog) {
        return new CopilotInsightResult.Metric(
                "低库存菜品", String.valueOf(catalog.lowStock()), catalog.lowStock() == 0 ? "success" : "warning"
        );
    }

    private String title(MerchantBusinessInsightsRequest.Focus focus) {
        return switch (focus) {
            case DISHES -> "菜品经营分析";
            case ACTIVITY -> "活动建议";
            case OVERVIEW -> "经营健康度";
        };
    }

    private CopilotInsightResult.Navigation navigation(MerchantBusinessInsightsRequest.Focus focus) {
        return switch (focus) {
            case DISHES -> new CopilotInsightResult.Navigation("打开菜品管理", "/merchant/dish");
            case ACTIVITY -> new CopilotInsightResult.Navigation("打开营销管理", "/merchant/marketing");
            case OVERVIEW -> new CopilotInsightResult.Navigation("打开经营统计", "/merchant/statistics");
        };
    }

    private String boundaryNotice(
            MerchantBusinessInsightsRequest.Focus focus,
            MerchantSalesTrendDTO sales
    ) {
        if (focus == MerchantBusinessInsightsRequest.Focus.ACTIVITY && sales.paidOrderCount() == 0) {
            return "暂无有效订单样本，未生成活动建议；不会创建活动、发放优惠券或修改菜品。";
        }
        return "销售额是订单净销售口径，不代表利润；支付订单不是访问转化率。"
                + "分析与活动文案不会创建活动、发放优惠券、改价、改库存或改菜单。";
    }

    private LocalDateTime queriedAt(MerchantSalesTrendDTO sales) {
        return sales.queriedAt() == null ? LocalDateTime.now() : sales.queriedAt();
    }

    private int size(List<?> values) {
        return values == null ? 0 : values.size();
    }

    private String signedPercent(BigDecimal value) {
        return (value.signum() > 0 ? "+" : "") + CopilotToolSupport.percent(value);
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
