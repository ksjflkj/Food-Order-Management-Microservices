package com.foodorder.review.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminReviewQueryDTO {
    private String orderNo;
    private String shopName;
    private Long current = 1L;
    private Long size = 10L;

}
