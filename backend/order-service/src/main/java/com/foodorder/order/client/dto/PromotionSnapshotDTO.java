package com.foodorder.order.client.dto;

import java.math.BigDecimal;

public record PromotionSnapshotDTO(String kind, Long referenceId, String bearer, Long merchantId,
                                   BigDecimal discountAmount, String ruleDigest, String ruleSnapshot) { }
