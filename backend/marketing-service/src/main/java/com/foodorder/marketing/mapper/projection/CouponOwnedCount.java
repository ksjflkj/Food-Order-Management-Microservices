package com.foodorder.marketing.mapper.projection;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CouponOwnedCount {
    private Long couponId;
    private Long ownedCount;

    public CouponOwnedCount() {
    }

    public CouponOwnedCount(Long couponId, Long ownedCount) {
        this.couponId = couponId;
        this.ownedCount = ownedCount;
    }
}
