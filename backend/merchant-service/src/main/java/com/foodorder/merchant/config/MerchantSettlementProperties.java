package com.foodorder.merchant.config;

import com.foodorder.common.settlement.SettlementRule;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import java.time.Duration;
import java.util.Set;

@ConfigurationProperties("foodorder.merchant.settlement-v2")
public record MerchantSettlementProperties(
        @DefaultValue("false") boolean createEnabled,
        @DefaultValue Set<Long> merchantIds,
        Duration waitPeriod,
        @DefaultValue("0") int commissionBps,
        @DefaultValue("false") boolean statementsEnabled,
        @DefaultValue("false") boolean goodsCommissionEnabled) {
    public MerchantSettlementProperties(
            boolean createEnabled,
            Set<Long> merchantIds,
            Duration waitPeriod,
            int commissionBps,
            boolean statementsEnabled) {
        this(createEnabled, merchantIds, waitPeriod, commissionBps, statementsEnabled, false);
    }

    public MerchantSettlementProperties(
            boolean createEnabled, Set<Long> merchantIds, Duration waitPeriod, int commissionBps) {
        this(createEnabled, merchantIds, waitPeriod, commissionBps, false, false);
    }

    @ConstructorBinding
    public MerchantSettlementProperties {
        merchantIds = merchantIds == null ? Set.of() : Set.copyOf(merchantIds);
        if (merchantIds.stream().anyMatch(id -> id == null || id <= 0)
                || commissionBps < 0
                || commissionBps > 10000
                || waitPeriod != null
                        && (waitPeriod.isNegative()
                                || waitPeriod.compareTo(Duration.ofDays(30)) > 0
                                || waitPeriod.getNano() != 0)
                || createEnabled && (waitPeriod == null || merchantIds.isEmpty())
                || createEnabled
                        && goodsCommissionEnabled
                        && !Duration.ofHours(24).equals(waitPeriod))
            throw new IllegalArgumentException(
                    "Explicit settlement wait and merchants required before enabling creation");
    }

    public String ruleFor(Long merchantId) {
        return createEnabled && merchantIds.contains(merchantId)
                ? new SettlementRule(
                                waitPeriod.toSeconds(),
                                commissionBps,
                                goodsCommissionEnabled ? 0L : null)
                        .version()
                : null;
    }
}
