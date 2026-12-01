package com.foodorder.aichat.assistant.tool.cart;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.ai.tool.annotation.ToolParam;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AddToCartRequest {
    @ToolParam(description = "菜品ID")
    @NotNull
    @Positive
    private Long dishId;

    @ToolParam(required = false, description = "仅当菜品存在SKU时填写；无SKU时省略，禁止填写0")
    @Positive
    private Long skuId;

    @ToolParam(description = "加购数量，范围1到99")
    @NotNull
    @Min(1)
    @Max(99)
    private Integer quantity;

    @ToolParam(required = false, description = "仅当菜品存在规格时填写已选择的规格；无规格时省略")
    @Size(max = 200)
    private String selectedSpecs;

}
