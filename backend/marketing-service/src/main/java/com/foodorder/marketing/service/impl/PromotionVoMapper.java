package com.foodorder.marketing.service.impl;

import com.foodorder.marketing.entity.CouponRedemptionSnapshot;
import com.foodorder.marketing.vo.PromotionSnapshotVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

@Mapper(unmappedTargetPolicy = ReportingPolicy.IGNORE)
interface PromotionVoMapper {
    PromotionVoMapper INSTANCE = Mappers.getMapper(PromotionVoMapper.class);

    @Mapping(target = "kind", constant = "COUPON")
    @Mapping(target = "referenceId", source = "couponId")
    @Mapping(target = "merchantId", source = "promotionMerchantId")
    @Mapping(target = "discountAmount", source = "appliedDiscount")
    @Mapping(target = "ruleSnapshot", expression = "java(PromotionSnapshotFactory.normalizeRules(snapshot.getRuleSnapshot()))")
    PromotionSnapshotVO toSnapshot(CouponRedemptionSnapshot snapshot);
}
