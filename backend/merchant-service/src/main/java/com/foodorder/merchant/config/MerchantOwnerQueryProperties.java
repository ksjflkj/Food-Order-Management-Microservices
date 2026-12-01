package com.foodorder.merchant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Bounds every owner-scoped merchant list response and keyset page. */
@ConfigurationProperties(prefix = "foodorder.merchant-owner-query")
public record MerchantOwnerQueryProperties(
        @DefaultValue("100") int responseLimit
) {
    private static final int MIN_RESPONSE_LIMIT = 100;
    private static final int MAX_RESPONSE_LIMIT = 500;

    public MerchantOwnerQueryProperties {
        if (responseLimit < MIN_RESPONSE_LIMIT || responseLimit > MAX_RESPONSE_LIMIT) {
            throw new IllegalArgumentException(
                    "responseLimit must be between " + MIN_RESPONSE_LIMIT + " and " + MAX_RESPONSE_LIMIT
            );
        }
    }
}
