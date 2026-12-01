package com.foodorder.seckill.config;

import com.foodorder.common.resilience.IdempotentReadFeignRetryer;
import feign.Retryer;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.cloud.openfeign.FeignBuilderCustomizer;
import org.springframework.cloud.openfeign.FeignClientFactory;
import org.springframework.cloud.openfeign.FeignClientProperties;
import org.springframework.cloud.openfeign.clientconfig.FeignClientConfigurer;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;

/** Fails startup when the reservation claim lease can expire during remote work. */
@Component
public class SeckillStockReservationLeaseValidator implements InitializingBean {
    private static final String PRODUCT_CLIENT = "seckillProductInternalClient";
    private static final String MERCHANT_CLIENT = "seckillMerchantInternalClient";
    /** Product snapshot + reserve: one read (retryable) and one write (single attempt). */
    static final int PRODUCT_READ_CALLS = 1;
    static final int PRODUCT_WRITE_CALLS = 1;
    /** Merchant summary + compatibility fallback are both idempotent reads. */
    static final int MERCHANT_READ_CALLS = 2;
    /** Covers the local claim/finalize transactions and scheduling jitter. */
    static final Duration LOCAL_PROCESSING_MARGIN = Duration.ofSeconds(5);

    private final SeckillProperties seckillProperties;
    private final FeignClientProperties feignProperties;
    private final FeignClientFactory feignClientFactory;

    public SeckillStockReservationLeaseValidator(
            SeckillProperties seckillProperties,
            FeignClientProperties feignProperties,
            FeignClientFactory feignClientFactory) {
        this.seckillProperties = seckillProperties;
        this.feignProperties = feignProperties;
        this.feignClientFactory = feignClientFactory;
    }

    @Override
    public void afterPropertiesSet() {
        if (!feignProperties.isDefaultToProperties()) {
            throw new IllegalStateException(
                    "spring.cloud.openfeign.client.default-to-properties must remain true "
                            + "so Java configuration cannot override the validated timeout budget");
        }
        Duration requiredLease = requiredLease();
        Duration configuredLease = seckillProperties.stockReservationLeaseDuration();
        if (configuredLease.compareTo(requiredLease) <= 0) {
            throw new IllegalStateException(
                    "foodorder.seckill.stock-reservation-lease-duration must be greater than "
                            + requiredLease + " (worst-case Product/Merchant Feign budget plus "
                            + LOCAL_PROCESSING_MARGIN + " local processing margin), but was "
                            + configuredLease);
        }
    }

    Duration requiredLease() {
        IdempotentReadFeignRetryer productRetryer = requireBoundedReadRetry(
                PRODUCT_CLIENT, "product-service");
        IdempotentReadFeignRetryer merchantRetryer = requireBoundedReadRetry(
                MERCHANT_CLIENT, "merchant-service");
        long productBudget = ((long) PRODUCT_READ_CALLS * productRetryer.maxAttempts()
                + PRODUCT_WRITE_CALLS) * callBudgetMillis(PRODUCT_CLIENT, "product-service")
                + (long) PRODUCT_READ_CALLS * productRetryer.maxBackoff().toMillis();
        long merchantBudget = (long) MERCHANT_READ_CALLS * merchantRetryer.maxAttempts()
                * callBudgetMillis(MERCHANT_CLIENT, "merchant-service")
                + (long) MERCHANT_READ_CALLS * merchantRetryer.maxBackoff().toMillis();
        return Duration.ofMillis(productBudget + merchantBudget)
                .plus(LOCAL_PROCESSING_MARGIN);
    }

    private long callBudgetMillis(String contextId, String clientName) {
        FeignClientProperties.FeignClientConfiguration defaults =
                config(feignProperties.getDefaultConfig());
        FeignClientProperties.FeignClientConfiguration client = config(contextId);
        Integer connectTimeout = effectiveTimeout(
                client == null ? null : client.getConnectTimeout(),
                defaults == null ? null : defaults.getConnectTimeout());
        Integer readTimeout = effectiveTimeout(
                client == null ? null : client.getReadTimeout(),
                defaults == null ? null : defaults.getReadTimeout());
        if (connectTimeout == null || readTimeout == null) {
            throw new IllegalStateException(
                    "Feign connect/read timeout for " + clientName
                            + " must be explicitly configured through default or contextId properties");
        }
        if (connectTimeout <= 0 || readTimeout <= 0) {
            throw new IllegalStateException(
                    "Feign connect/read timeout for " + clientName + " must be positive");
        }
        return (long) connectTimeout + readTimeout;
    }

    private IdempotentReadFeignRetryer requireBoundedReadRetry(String contextId, String clientName) {
        FeignClientConfigurer clientConfigurer =
                feignClientFactory.getInstance(contextId, FeignClientConfigurer.class);
        if (clientConfigurer != null && !clientConfigurer.inheritParentConfiguration()) {
            throw new IllegalStateException(
                    "Feign client " + clientName
                            + " must inherit parent configuration because disabling it bypasses"
                            + " the validated timeout/retry budget");
        }
        Map<String, FeignBuilderCustomizer> customizers =
                feignClientFactory.getInstances(contextId, FeignBuilderCustomizer.class);
        if (customizers != null && !customizers.isEmpty()) {
            throw new IllegalStateException(
                    "FeignBuilderCustomizer for " + clientName
                            + " is not allowed because it can bypass the validated timeout/retry budget");
        }
        FeignClientProperties.FeignClientConfiguration defaults =
                config(feignProperties.getDefaultConfig());
        FeignClientProperties.FeignClientConfiguration client = config(contextId);
        if ((defaults != null && defaults.getRetryer() != null)
                || (client != null && client.getRetryer() != null)) {
            throw retryerNotAllowed(clientName);
        }
        Retryer effectiveRetryer = feignClientFactory.getInstance(contextId, Retryer.class);
        if (!(effectiveRetryer instanceof IdempotentReadFeignRetryer retryer)) {
            throw retryerNotAllowed(clientName);
        }
        return retryer;
    }

    private static IllegalStateException retryerNotAllowed(String clientName) {
        return new IllegalStateException(
                        "Feign retryer for " + clientName
                        + " must be the bounded idempotent-read policy; write calls remain"
                        + " single-attempt and the lease budget accounts for read retries");
    }

    private FeignClientProperties.FeignClientConfiguration config(String key) {
        Map<String, FeignClientProperties.FeignClientConfiguration> configs =
                feignProperties.getConfig();
        return key == null || configs == null ? null : configs.get(key);
    }

    private static Integer effectiveTimeout(Integer clientValue, Integer defaultValue) {
        if (clientValue != null) return clientValue;
        return defaultValue;
    }
}
