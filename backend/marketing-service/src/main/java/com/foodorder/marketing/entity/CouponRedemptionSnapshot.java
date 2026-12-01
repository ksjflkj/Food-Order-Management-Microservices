package com.foodorder.marketing.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@TableName("coupon_redemption_snapshot")
public class CouponRedemptionSnapshot {
    @TableId(type = IdType.INPUT)
    private Long orderId;
    private Long userId;
    private Long couponId;
    private Long promotionMerchantId;
    private String bearer;
    private BigDecimal sourceDiscount;
    private BigDecimal appliedDiscount;
    private BigDecimal discountBudget;
    private String ruleDigest;
    private String ruleSnapshot;
    private LocalDateTime createTime;
}
