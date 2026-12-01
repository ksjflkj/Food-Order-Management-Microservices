package com.foodorder.product.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * User-facing merchant menu resource boundary.
 *
 * <p>The legacy menu endpoint returns a plain list without pagination, so the
 * service must keep one cold-cache read and its assembled response bounded.
 */
@ConfigurationProperties(prefix = "foodorder.user-dish-browse")
public record UserDishBrowseProperties(
        @DefaultValue("100") int publicLimit) {

    private static final int MAX_PUBLIC_LIMIT = 500;

    public UserDishBrowseProperties {
        if (publicLimit < 1 || publicLimit > MAX_PUBLIC_LIMIT) {
            throw new IllegalArgumentException(
                    "publicLimit must be between 1 and " + MAX_PUBLIC_LIMIT);
        }
    }
}
