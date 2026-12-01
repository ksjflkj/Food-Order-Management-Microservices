package com.foodorder.marketing.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Resource boundary for the legacy active-activity list endpoint.
 *
 * <p>The endpoint returns a plain list, so a cold-cache read must be bounded
 * before its result is assembled into a response or discount calculation.
 * The limit applies independently to the platform and merchant layers; rows
 * beyond the cap are neither returned nor considered for discount calculation.
 * Operators should keep active activities within the cap or deliberately raise
 * it, up to the hard maximum of 500.
 */
@ConfigurationProperties(prefix = "foodorder.activity-browse")
public record ActivityBrowseProperties(
        @DefaultValue("100") int publicLimit) {

    private static final int MAX_PUBLIC_LIMIT = 500;

    public ActivityBrowseProperties {
        if (publicLimit < 1 || publicLimit > MAX_PUBLIC_LIMIT) {
            throw new IllegalArgumentException(
                    "publicLimit must be between 1 and " + MAX_PUBLIC_LIMIT);
        }
    }
}
