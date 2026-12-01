package com.foodorder.aichat.assistant.tool.copilot;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.ai.tool.annotation.ToolParam;

public class MerchantReviewReplyDraftRequest {
    public enum Tone {
        PROFESSIONAL, WARM, CONCISE
    }

    @ToolParam(description = "本人门店评价ID")
    @NotNull
    @Positive
    private Long reviewId;

    @ToolParam(required = false, description = "限定本人门店ID；省略时按评价ID在本人门店范围内校验")
    @Positive
    private Long merchantId;

    @ToolParam(required = false, description = "回复语气；省略时为PROFESSIONAL")
    private Tone tone = Tone.PROFESSIONAL;

    public Long getReviewId() { return reviewId; }
    public void setReviewId(Long reviewId) { this.reviewId = reviewId; }
    public Long getMerchantId() { return merchantId; }
    public void setMerchantId(Long merchantId) { this.merchantId = merchantId; }
    public Tone getTone() { return tone; }
    public void setTone(Tone tone) { this.tone = tone; }
}
