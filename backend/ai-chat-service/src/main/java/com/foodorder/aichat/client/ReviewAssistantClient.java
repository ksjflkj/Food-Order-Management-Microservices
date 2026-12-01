package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.AssistantReviewDTO;
import com.foodorder.aichat.client.dto.MerchantReviewInsightsDTO;
import com.foodorder.aichat.client.dto.MerchantReviewReplyDraftContextDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "review-service", contextId = "assistantReviewClient")
public interface ReviewAssistantClient {
    @GetMapping("/internal/review/assistant/merchants/{merchantId}")
    Result<List<AssistantReviewDTO>> merchantReviews(
            @PathVariable("merchantId") Long merchantId,
            @RequestParam("limit") Integer limit
    );

    @GetMapping("/internal/review/assistant/merchants/insights")
    Result<MerchantReviewInsightsDTO> merchantReviewInsights(
            @RequestParam("actorId") Long actorId,
            @RequestParam(value = "merchantId", required = false) Long merchantId,
            @RequestParam("days") Integer days,
            @RequestParam("issue") String issue,
            @RequestParam("limit") Integer limit
    );

    @GetMapping("/internal/review/assistant/merchants/reviews/{reviewId}/reply-draft-context")
    Result<MerchantReviewReplyDraftContextDTO> merchantReviewReplyDraftContext(
            @RequestParam("actorId") Long actorId,
            @RequestParam(value = "merchantId", required = false) Long merchantId,
            @PathVariable("reviewId") Long reviewId
    );
}
