package com.foodorder.order.vo;

import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Getter
@Setter
public class OrderQuoteVO {
    private String quoteNo;
    private Long merchantId;
    private String merchantName;
    private String fulfillmentMode;
    private Long addressId;
    private Long couponId;
    private Long ruleVersion;
    private Integer pricingVersion;
    private BigDecimal goodsAmount;
    private BigDecimal merchantDiscount;
    private BigDecimal platformDiscount;
    private BigDecimal packagingFee;
    private BigDecimal deliveryFee;
    private BigDecimal totalAmount;
    private Instant expiresAt;
    private boolean canCreate;
    private String reason;
    private List<QuoteItemVO> items;
    private List<QuotePromotionVO> promotions;

    public record QuoteItemVO(int itemNo, Long cartId, Long dishId, Long skuId, String name, String skuName,
                              Long priceVersion, int quantity, BigDecimal unitPrice, BigDecimal unitPackagingFee,
                              BigDecimal grossAmount, BigDecimal merchantDiscount, BigDecimal platformDiscount,
                              BigDecimal packagingFee, BigDecimal payableAmount, List<UnitAllocationVO> units) { }

    /** 每段连续单元采用相同的每件金额，避免大数量购物车膨胀成百万条 JSON 明细。 */
    public record UnitAllocationVO(int firstUnitNo, int quantity, BigDecimal merchantDiscount,
                                   BigDecimal platformDiscount, BigDecimal packagingFee, BigDecimal payableAmount) { }

    public record QuotePromotionVO(String kind, Long referenceId, String bearer, BigDecimal sourceDiscount,
                                    BigDecimal appliedDiscount, String ruleDigest) { }
}
