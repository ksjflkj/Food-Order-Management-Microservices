package com.foodorder.order.client.dto;

import java.math.BigDecimal;

public record MerchantSettlementHoldResultDTO(String holdNo, String status, Long riskCents, Long frozenCents) {}
