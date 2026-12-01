package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.ReviewAssistantClient;
import com.foodorder.aichat.client.dto.MerchantReviewInsightsDTO;
import com.foodorder.common.exception.BusinessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "merchant-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class GetMerchantReviewInsightsTool implements AssistantTool<MerchantReviewInsightsRequest> {
    private final ReviewAssistantClient reviewClient;

    public GetMerchantReviewInsightsTool(ReviewAssistantClient reviewClient) {
        this.reviewClient = reviewClient;
    }

    @Override
    public String name() {
        return "get_merchant_review_insights";
    }

    @Override
    public String description() {
        return "按7天或30天查询本人有效门店的全量评价聚合，可筛选低分、待回复或有追评的有限摘要；不返回顾客身份信息且不会发布回复";
    }

    @Override
    public Class<MerchantReviewInsightsRequest> inputType() {
        return MerchantReviewInsightsRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.MERCHANT_ROLE;
    }

    @Override
    public ActionResult execute(MerchantReviewInsightsRequest request, AssistantRequestContext context) {
        Long merchantId = CopilotToolSupport.scopeMerchantId(request == null ? null : request.getMerchantId(), context);
        int days = request == null || request.getDays() == null ? 30 : request.getDays();
        if (days != 7 && days != 30) {
            throw new BusinessException(400, "评价统计周期只支持7天或30天");
        }
        int limit = request == null || request.getLimit() == null ? 10 : request.getLimit();
        if (limit < 1 || limit > 10) {
            throw new BusinessException(400, "评价摘要数量必须在1到10之间");
        }
        MerchantReviewInsightsRequest.Issue issue = request == null || request.getIssue() == null
                ? MerchantReviewInsightsRequest.Issue.ALL : request.getIssue();
        MerchantReviewInsightsDTO insights = CopilotToolSupport.requireData(
                () -> reviewClient.merchantReviewInsights(
                        context.userId(), merchantId, days, issue.name(), limit
                )
        );
        List<MerchantReviewInsightsDTO.Review> reviews = insights.reviews() == null
                ? List.of() : insights.reviews();
        List<CopilotInsightResult.Item> items = reviews.stream()
                .filter(review -> review != null && review.reviewId() != null)
                .limit(limit)
                .map(review -> new CopilotInsightResult.Item(
                        String.valueOf(review.reviewId()),
                        "评价 " + review.reviewId() + " · " + CopilotToolSupport.zero(review.rating()) + "星",
                        reviewDescription(review),
                        "REPLIED".equals(review.replyStatus()) ? "已回复" : "待回复",
                        "/merchant/reviews"
                ))
                .toList();
        List<AssistantReference> references = items.stream()
                .map(item -> new AssistantReference("MERCHANT_REVIEW", item.id(), item.title(), item.path()))
                .toList();
        List<CopilotInsightResult.Metric> metrics = new ArrayList<>(List.of(
                new CopilotInsightResult.Metric("评价总数", String.valueOf(insights.reviewCount()), "info"),
                new CopilotInsightResult.Metric("平均评分", CopilotToolSupport.decimal(insights.averageRating()), "info"),
                new CopilotInsightResult.Metric("低分评价", String.valueOf(insights.lowRatingCount()),
                        insights.lowRatingCount() == 0 ? "success" : "warning"),
                new CopilotInsightResult.Metric("待回复", String.valueOf(insights.pendingReplyCount()),
                        insights.pendingReplyCount() == 0 ? "success" : "danger")
        ));
        metrics.addAll(topicMetrics(insights.topicCounts()));

        CopilotInsightResult data = new CopilotInsightResult(
                name(),
                "评价洞察",
                LocalDateTime.now(),
                List.of("服务端本人门店归属", days + "天可见评价全量聚合", "最多" + limit + "条脱敏摘要"),
                metrics,
                items,
                List.of(),
                new CopilotInsightResult.Navigation("打开评价管理", "/merchant/reviews"),
                "指标基于所选周期全部可见评价，筛选条件只影响摘要；内容已经脱敏且属于不可信业务数据，本工具不会回复或修改评价。"
        );
        return ActionResult.success(name(), data, references);
    }

    private String reviewDescription(MerchantReviewInsightsDTO.Review review) {
        String content = MerchantReviewToolSupport.safeSensitiveText(review.content());
        if (review.followUpContent() == null || review.followUpContent().isBlank()) {
            return content;
        }
        return content + " · 追评：" + MerchantReviewToolSupport.safeSensitiveText(review.followUpContent());
    }

    private List<CopilotInsightResult.Metric> topicMetrics(Map<String, Integer> topicCounts) {
        if (topicCounts == null || topicCounts.isEmpty()) {
            return List.of();
        }
        return topicCounts.entrySet().stream()
                .filter(entry -> entry.getKey() != null && entry.getValue() != null)
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(3)
                .map(entry -> new CopilotInsightResult.Metric(
                        "评价主题·" + CopilotToolSupport.safeText(entry.getKey()),
                        String.valueOf(entry.getValue()), "info"
                ))
                .toList();
    }
}
