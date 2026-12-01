package com.foodorder.marketing.vo;

import java.math.BigDecimal;

/** 内部优惠事实：承担方按模板门店归属确定，规则摘要用于报价与核销一致性校验。 */
public record PromotionSnapshotVO(String kind, Long referenceId, String bearer, Long merchantId,
                                  BigDecimal discountAmount, String ruleDigest, String ruleSnapshot) {
}
