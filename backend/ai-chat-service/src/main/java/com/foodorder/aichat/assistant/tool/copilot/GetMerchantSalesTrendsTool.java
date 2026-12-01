package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.OrderContextClient;
import com.foodorder.aichat.client.dto.MerchantSalesTrendDTO;
import com.foodorder.common.exception.BusinessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "merchant-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class GetMerchantSalesTrendsTool implements AssistantTool<MerchantSalesTrendsRequest> {
    private final OrderContextClient orderClient;

    public GetMerchantSalesTrendsTool(OrderContextClient orderClient) {
        this.orderClient = orderClient;
    }

    @Override
    public String name() {
        return "get_merchant_sales_trends";
    }

    @Override
    public String description() {
        return "查询本人有效门店最近7或30天的订单、净销售额、客单价、退款、每日趋势和热销菜品；"
                + "可与上一等长周期对比，只读且销售额不代表利润";
    }

    @Override
    public Class<MerchantSalesTrendsRequest> inputType() {
        return MerchantSalesTrendsRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.MERCHANT_ROLE;
    }

    @Override
    public ActionResult execute(MerchantSalesTrendsRequest request, AssistantRequestContext context) {
        MerchantSalesTrendsRequest safeRequest = request == null ? new MerchantSalesTrendsRequest() : request;
        int days = safeRequest.getDays() == null ? 7 : safeRequest.getDays();
        if (days != 7 && days != 30) {
            throw new BusinessException(400, "销售趋势周期仅支持7天或30天");
        }
        int topLimit = safeRequest.getTopLimit() == null ? 5 : safeRequest.getTopLimit();
        if (topLimit < 1 || topLimit > 5) {
            throw new BusinessException(400, "热销菜品数量必须在1到5之间");
        }
        boolean comparePrevious = safeRequest.getComparePrevious() == null || safeRequest.getComparePrevious();
        Long merchantId = CopilotToolSupport.scopeMerchantId(safeRequest.getMerchantId(), context);
        MerchantSalesTrendDTO trend = CopilotToolSupport.requireData(
                () -> orderClient.assistantMerchantSalesTrends(
                        context.userId(), merchantId, days, comparePrevious, topLimit
                )
        );

        List<CopilotInsightResult.Metric> metrics = new ArrayList<>(List.of(
                new CopilotInsightResult.Metric("周期订单", String.valueOf(trend.orderCount()), "info"),
                new CopilotInsightResult.Metric("支付订单", String.valueOf(trend.paidOrderCount()), "info"),
                new CopilotInsightResult.Metric("完成订单", String.valueOf(trend.completedOrderCount()), "info"),
                new CopilotInsightResult.Metric("净销售额", CopilotToolSupport.money(trend.netSalesAmount()), "success"),
                new CopilotInsightResult.Metric("客单价", CopilotToolSupport.money(trend.averageOrderAmount()), "info"),
                new CopilotInsightResult.Metric("退款额", CopilotToolSupport.money(trend.refundAmount()),
                        CopilotToolSupport.zero(trend.refundAmount()).signum() == 0 ? "success" : "warning"),
                new CopilotInsightResult.Metric("退款率", CopilotToolSupport.percent(trend.refundRate()), "warning")
        ));
        addComparison(metrics, trend.comparison());

        List<CopilotInsightResult.Item> items = new ArrayList<>();
        List<MerchantSalesTrendDTO.DailySales> dailySales = trend.dailySales() == null ? List.of() : trend.dailySales();
        for (MerchantSalesTrendDTO.DailySales day : dailySales) {
            if (day == null || day.date() == null) {
                continue;
            }
            items.add(new CopilotInsightResult.Item(
                    "day-" + day.date(), day.date().toString(),
                    "支付 " + day.paidOrderCount() + " 单 · 净销售 " + CopilotToolSupport.money(day.netSalesAmount())
                            + " · 退款 " + CopilotToolSupport.money(day.refundAmount()),
                    "日趋势", "/merchant/statistics"
            ));
        }
        List<MerchantSalesTrendDTO.TopDish> topDishes = trend.topDishes() == null ? List.of() : trend.topDishes();
        for (MerchantSalesTrendDTO.TopDish dish : topDishes) {
            if (dish == null || dish.dishId() == null) {
                continue;
            }
            items.add(new CopilotInsightResult.Item(
                    String.valueOf(dish.dishId()), CopilotToolSupport.safeText(dish.dishName()),
                    "销量 " + dish.salesCount() + " 份 · 销售额 " + CopilotToolSupport.money(dish.salesAmount()),
                    "周期热销", "/merchant/statistics"
            ));
        }
        CopilotInsightResult data = new CopilotInsightResult(
                name(), days + "天销售趋势", queriedAt(trend),
                List.of("服务端本人门店归属", "订单服务周期聚合", "已完成退款口径"),
                metrics, items, List.of(),
                new CopilotInsightResult.Navigation("打开经营统计", "/merchant/statistics"),
                "净销售额为成交销售额扣除已完成退款额，不代表利润；无上一周期样本时不展示环比，查询不会修改订单、菜品或活动。"
        );
        return ActionResult.success(name(), data, List.of());
    }

    private void addComparison(
            List<CopilotInsightResult.Metric> metrics,
            MerchantSalesTrendDTO.Comparison comparison
    ) {
        if (comparison == null) {
            return;
        }
        addRate(metrics, "支付订单环比", comparison.paidOrderCountChangeRate());
        addRate(metrics, "净销售额环比", comparison.netSalesAmountChangeRate());
        if (comparison.refundRateChangePoints() != null) {
            metrics.add(new CopilotInsightResult.Metric(
                    "退款率环比", signed(comparison.refundRateChangePoints()) + "个百分点", "info"
            ));
        }
    }

    private void addRate(List<CopilotInsightResult.Metric> metrics, String label, BigDecimal value) {
        if (value != null) {
            metrics.add(new CopilotInsightResult.Metric(label, signed(value) + "%", "info"));
        }
    }

    private String signed(BigDecimal value) {
        String number = CopilotToolSupport.decimal(value);
        return value.signum() > 0 ? "+" + number : number;
    }

    private LocalDateTime queriedAt(MerchantSalesTrendDTO trend) {
        return trend.queriedAt() == null ? LocalDateTime.now() : trend.queriedAt();
    }
}
