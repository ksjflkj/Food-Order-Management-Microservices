package com.foodorder.review.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantReviewInsightAggregateDTO {
    private Integer reviewCount = 0;
    /** Exact rating sum used when owner-scoped results are merged across merchant batches. */
    private BigDecimal ratingSum;
    private BigDecimal averageRating = BigDecimal.ZERO;
    private Integer lowRatingCount = 0;
    private Integer pendingReplyCount = 0;

}
