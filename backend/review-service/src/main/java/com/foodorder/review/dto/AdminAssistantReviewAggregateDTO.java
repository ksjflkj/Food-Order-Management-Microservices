package com.foodorder.review.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminAssistantReviewAggregateDTO {
    private Long lowRatingCount;
    private Long pendingReplyCount;
}
