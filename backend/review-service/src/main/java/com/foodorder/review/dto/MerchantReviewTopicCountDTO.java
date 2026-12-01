package com.foodorder.review.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantReviewTopicCountDTO {
    private String topic;
    private Integer topicCount = 0;

}
