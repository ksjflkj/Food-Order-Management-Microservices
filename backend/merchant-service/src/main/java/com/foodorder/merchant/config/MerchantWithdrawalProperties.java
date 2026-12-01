package com.foodorder.merchant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import java.util.Set;

/** 名单独立于开关：关闭新建后，名单内门店不能退回 V1 再申请。 */
@ConfigurationProperties("foodorder.merchant.withdrawal-v2")
public record MerchantWithdrawalProperties(@DefaultValue("false") boolean createEnabled,
        @DefaultValue Set<Long> merchantIds) {
    public MerchantWithdrawalProperties {
        merchantIds = merchantIds == null ? Set.of() : Set.copyOf(merchantIds);
        if (merchantIds.stream().anyMatch(id -> id <= 0) || createEnabled && merchantIds.isEmpty())
            throw new IllegalArgumentException("Explicit withdrawal merchant allowlist required");
    }
    public boolean selected(Long merchantId) { return merchantIds.contains(merchantId); }
}
