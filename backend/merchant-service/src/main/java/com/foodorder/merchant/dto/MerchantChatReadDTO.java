package com.foodorder.merchant.dto;

import jakarta.validation.constraints.PositiveOrZero;

public record MerchantChatReadDTO(@PositiveOrZero long seq) { }
