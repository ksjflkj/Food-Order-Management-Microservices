package com.foodorder.order.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import java.time.Duration;
import java.util.Set;

@ConfigurationProperties(prefix = "foodorder.order.pricing")
public record OrderPricingProperties(@DefaultValue("false") boolean quotePreviewEnabled,
                                     @DefaultValue Set<Long> previewMerchantIds,
                                     @DefaultValue("5m") Duration quoteTtl,
                                     @DefaultValue("false") boolean pricingV2Create,
                                     @DefaultValue Set<Long> createMerchantIds,
                                     @DefaultValue("false") boolean assistantV2Create) {
    public OrderPricingProperties(boolean quotePreviewEnabled, Set<Long> previewMerchantIds, Duration quoteTtl,
                                  boolean pricingV2Create, Set<Long> createMerchantIds) {
        this(quotePreviewEnabled, previewMerchantIds, quoteTtl, pricingV2Create, createMerchantIds, false);
    }
    public OrderPricingProperties(boolean quotePreviewEnabled, Set<Long> previewMerchantIds, Duration quoteTtl) {
        this(quotePreviewEnabled, previewMerchantIds, quoteTtl, false, Set.of());
    }

    @ConstructorBinding
    public OrderPricingProperties {
        previewMerchantIds = previewMerchantIds == null ? Set.of() : Set.copyOf(previewMerchantIds);
        createMerchantIds = createMerchantIds == null ? Set.of() : Set.copyOf(createMerchantIds);
        if (previewMerchantIds.stream().anyMatch(id -> id <= 0) || createMerchantIds.stream().anyMatch(id -> id <= 0)) {
            throw new IllegalArgumentException("previewMerchantIds must contain positive IDs");
        }
        if (quoteTtl == null || quoteTtl.isNegative() || quoteTtl.isZero() || quoteTtl.compareTo(Duration.ofMinutes(15)) > 0) {
            throw new IllegalArgumentException("quoteTtl must be positive and no more than 15 minutes");
        }
    }

    public boolean canCreateDelivery(Long merchantId) {
        return pricingV2Create && createMerchantIds.contains(merchantId);
    }

    public boolean canCreateAssistantDelivery(Long merchantId) {
        return assistantV2Create && canCreateDelivery(merchantId);
    }
}
