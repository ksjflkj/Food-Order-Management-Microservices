package com.foodorder.review.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ReviewSaveDTO {
    @NotNull(message = "订单ID不能为空")
    private Long orderId;

    @NotNull(message = "评分不能为空")
    @Min(value = 1, message = "评分最少为1分")
    @Max(value = 5, message = "评分最多为5分")
    private Integer rating;

    // 首评内容原先没有长度上限，而 review.content 是 VARCHAR(1000)：
    // 超长内容会一路走到 INSERT 才被 MySQL 拒绝，用户看到的是 500 而不是「太长了」。
    // 上限取 500 与追评/商家回复保持一致（两者同为 VARCHAR(1000) 列、@Size(max = 500)）。
    // 不加 @NotBlank：允许只打分不写评语。
    @Size(max = 500, message = "评价内容不能超过500个字符")
    private String content;

}
