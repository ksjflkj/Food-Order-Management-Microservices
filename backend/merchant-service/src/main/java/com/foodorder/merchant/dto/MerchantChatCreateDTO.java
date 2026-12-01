package com.foodorder.merchant.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record MerchantChatCreateDTO(@NotNull @Positive Long merchantId, @Positive Long orderId) { }
