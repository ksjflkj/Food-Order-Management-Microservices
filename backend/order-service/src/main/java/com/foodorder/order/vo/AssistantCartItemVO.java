package com.foodorder.order.vo;

import java.math.BigDecimal;

public record AssistantCartItemVO(
        Long cartItemId,
        Long dishId,
        Long skuId,
        Long merchantId,
        String merchantName,
        String dishName,
        String dishImage,
        BigDecimal price,
        Integer quantity,
        Integer stock,
        String selectedSpecs
) {
    public static AssistantCartItemVO from(CartVO cart) {
        return new AssistantCartItemVO(
                cart.getId(),
                cart.getDishId(),
                cart.getSkuId(),
                cart.getMerchantId(),
                cart.getShopName(),
                cart.getDishName(),
                cart.getDishImage(),
                cart.getPrice(),
                cart.getQuantity(),
                cart.getStock(),
                cart.getDishTags()
        );
    }
}
