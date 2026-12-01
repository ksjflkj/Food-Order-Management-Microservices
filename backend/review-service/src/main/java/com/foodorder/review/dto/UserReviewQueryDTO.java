package com.foodorder.review.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UserReviewQueryDTO {
    private String shopName;
    private Integer current = 1;
    private Integer size = 10;

}
