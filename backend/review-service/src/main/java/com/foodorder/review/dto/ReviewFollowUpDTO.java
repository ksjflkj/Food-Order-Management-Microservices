package com.foodorder.review.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ReviewFollowUpDTO {
    @NotBlank(message = "追评内容不能为空")
    @Size(max = 500, message = "追评内容不能超过500个字符")
    private String content;

}
