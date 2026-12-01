package com.foodorder.merchant.vo;

public record SettlementHoldVO(String holdNo, String status, Long riskCents, Long frozenCents) {}
