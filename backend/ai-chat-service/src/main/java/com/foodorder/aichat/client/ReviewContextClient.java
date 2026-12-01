package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.AssistantReviewDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

@FeignClient(name = "review-service", contextId = "chatReviewContextClient")
public interface ReviewContextClient {
    @GetMapping("/internal/review/context/merchants/{merchantId}/reviews")
    Result<List<AssistantReviewDTO>> merchantReviews(@PathVariable("merchantId") Long merchantId);
}
