package com.foodorder.marketing.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;

/**
 * 优惠券保存时的业务边界。
 *
 * <p>{@code minDiscountValue} 是折扣券面值下限。面值是顾客实付的百分比（85 = 8.5 折），
 * 默认 50 即最低 5 折：商家表单只写「面值」，想设 8.5 折却填 8.5 时，实际是 0.85 折，
 * 几乎免单。商家券由商家自己承担，下限防的是这种误填，也挡住接近免单的折扣券。
 */
@ConfigurationProperties(prefix = "foodorder.coupon-limits")
public record CouponLimitProperties(
        @DefaultValue("10000") BigDecimal maxValue,
        @DefaultValue("100000") int maxTotalCount,
        @DefaultValue("100") int maxEachLimit,
        @DefaultValue("50") BigDecimal minDiscountValue) {
    private static final BigDecimal FULL_PRICE_PERCENT = BigDecimal.valueOf(100);

    public CouponLimitProperties {
        if (maxValue == null || maxValue.signum() <= 0 || maxValue.scale() > 2
                || maxValue.compareTo(new BigDecimal("99999999.99")) > 0
                || maxTotalCount < 1 || maxEachLimit < 1
                || minDiscountValue == null || minDiscountValue.signum() <= 0 || minDiscountValue.scale() > 2
                || minDiscountValue.compareTo(FULL_PRICE_PERCENT) > 0) {
            throw new IllegalArgumentException("Invalid coupon limits");
        }
    }

    public static CouponLimitProperties defaults() {
        return new CouponLimitProperties(new BigDecimal("10000"), 100000, 100, new BigDecimal("50"));
    }
}
