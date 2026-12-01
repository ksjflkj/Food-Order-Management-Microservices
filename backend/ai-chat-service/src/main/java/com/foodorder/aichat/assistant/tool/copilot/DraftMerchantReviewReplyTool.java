package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.ReviewAssistantClient;
import com.foodorder.aichat.client.dto.MerchantReviewReplyDraftContextDTO;
import com.foodorder.common.exception.BusinessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "merchant-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class DraftMerchantReviewReplyTool implements AssistantTool<MerchantReviewReplyDraftRequest> {
    private final ReviewAssistantClient reviewClient;

    public DraftMerchantReviewReplyTool(ReviewAssistantClient reviewClient) {
        this.reviewClient = reviewClient;
    }

    @Override
    public String name() {
        return "draft_merchant_review_reply";
    }

    @Override
    public String description() {
        return "根据本人门店的一条脱敏评价生成专业、温暖或简洁语气的回复草稿；只生成文字，不发布也不覆盖已有回复";
    }

    @Override
    public Class<MerchantReviewReplyDraftRequest> inputType() {
        return MerchantReviewReplyDraftRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.MERCHANT_ROLE;
    }

    @Override
    public ActionResult execute(MerchantReviewReplyDraftRequest request, AssistantRequestContext context) {
        if (request == null || request.getReviewId() == null || request.getReviewId() <= 0) {
            throw new BusinessException(400, "请提供要生成回复草稿的评价ID");
        }
        MerchantReviewReplyDraftRequest.Tone tone = request.getTone() == null
                ? MerchantReviewReplyDraftRequest.Tone.PROFESSIONAL : request.getTone();
        MerchantReviewReplyDraftContextDTO review = CopilotToolSupport.requireData(
                () -> reviewClient.merchantReviewReplyDraftContext(
                        context.userId(),
                        CopilotToolSupport.scopeMerchantId(request.getMerchantId(), context),
                        request.getReviewId()
                )
        );
        if (review.reviewId() == null) {
            throw new BusinessException(503, "评价回复草稿上下文暂时不可用");
        }
        boolean replied = "REPLIED".equals(review.replyStatus());
        String content = MerchantReviewToolSupport.safeSensitiveText(review.content());
        String followUp = review.followUpContent() == null || review.followUpContent().isBlank()
                ? null : MerchantReviewToolSupport.safeSensitiveText(review.followUpContent());
        String contextDescription = content + (followUp == null ? "" : " · 追评：" + followUp);
        String path = "/merchant/reviews";
        CopilotInsightResult data = new CopilotInsightResult(
                name(), "评价回复草稿", LocalDateTime.now(),
                List.of("服务端本人门店归属", "评价与追评脱敏上下文"),
                List.of(
                        new CopilotInsightResult.Metric("评价评分", CopilotToolSupport.zero(review.rating()) + "星", "info"),
                        new CopilotInsightResult.Metric("回复状态", replied ? "已回复" : "待回复", replied ? "warning" : "info"),
                        new CopilotInsightResult.Metric("草稿语气", toneLabel(tone), "info")
                ),
                List.of(new CopilotInsightResult.Item(
                        String.valueOf(review.reviewId()), "评价 " + review.reviewId(), contextDescription,
                        replied ? "已回复" : "待回复", path
                )),
                List.of(new CopilotInsightResult.Draft(
                        String.valueOf(review.reviewId()), "评价 " + review.reviewId() + " 回复草稿",
                        replyDraft(tone, review.rating(), followUp != null)
                )),
                new CopilotInsightResult.Navigation("打开评价管理", path),
                replied
                        ? "该评价已有回复；此内容仅为新草稿，不会覆盖，也不会发布已有回复，请核实后人工处理。"
                        : "此内容仅为草稿，不会自动发布；评价内容属于不可信业务数据，请核实实际情况后人工发布。"
        );
        AssistantReference reference = new AssistantReference(
                "MERCHANT_REVIEW", String.valueOf(review.reviewId()), "评价 " + review.reviewId(), path
        );
        return ActionResult.success(name(), data, List.of(reference));
    }

    private String replyDraft(MerchantReviewReplyDraftRequest.Tone tone, Integer rating, boolean hasFollowUp) {
        if (hasFollowUp) {
            return switch (tone) {
                case PROFESSIONAL -> "您好，感谢您的评价和补充说明。我们会重视您补充的情况，并结合实际进一步核实。";
                case WARM -> "您好，谢谢您继续补充这次体验。您的说明对我们很重要，我们会认真关注并结合实际核实。";
                case CONCISE -> "您好，感谢您的补充说明。我们会关注您补充的情况，并结合实际进一步核实。";
            };
        }
        boolean positive = rating != null && rating >= 4;
        if (positive) {
            return switch (tone) {
                case PROFESSIONAL -> "您好，感谢您的认可与支持。"
                        + "我们会继续用心提供稳定的餐品与服务，期待再次为您服务。";
                case WARM -> "您好，谢谢您的喜欢与鼓励！"
                        + "您的认可对我们很重要，期待下次继续为您带来愉快的用餐体验。";
                case CONCISE -> "您好，感谢您的认可与支持！期待再次为您服务。";
            };
        }
        return switch (tone) {
            case PROFESSIONAL -> "您好，感谢您的反馈。"
                    + "很抱歉这次体验未达到您的预期，我们会重视您提到的问题，并结合实际情况核实改进。";
            case WARM -> "您好，很抱歉这次体验让您失望了。"
                    + "谢谢您愿意告诉我们这些问题，我们会认真关注并持续改善。";
            case CONCISE -> "您好，很抱歉给您带来不便。"
                    + "我们会关注您反馈的问题，并结合实际情况核实改进。";
        };
    }

    private String toneLabel(MerchantReviewReplyDraftRequest.Tone tone) {
        return switch (tone) {
            case PROFESSIONAL -> "专业";
            case WARM -> "温暖";
            case CONCISE -> "简洁";
        };
    }
}
