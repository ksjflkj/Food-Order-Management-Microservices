package com.foodorder.marketing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ActivitySaveDTO {
    @NotBlank(message = "活动名称不能为空")
    @Size(max = 80, message = "活动名称不能超过80个字符")
    private String name;
    @Size(max = 500, message = "活动描述不能超过500个字符")
    private String description;
    @Size(max = 2000, message = "活动规则不能超过2000个字符")
    private String rules;
    @NotNull(message = "开始时间不能为空")
    private LocalDateTime startTime;
    @NotNull(message = "结束时间不能为空")
    private LocalDateTime endTime;
    private Long merchantId;

}
