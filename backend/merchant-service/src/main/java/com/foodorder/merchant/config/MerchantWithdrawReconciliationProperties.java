package com.foodorder.merchant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import java.util.Set;

@ConfigurationProperties("foodorder.merchant.withdrawal-reconciliation")
public record MerchantWithdrawReconciliationProperties(
        @DefaultValue("false") boolean caseEnabled,
        @DefaultValue("false") boolean adoptPendingEnabled,
        @DefaultValue("false") boolean reclassifyEnabled,
        @DefaultValue Set<Long> merchantIds,
        String batchRef,
        String backupRestoreRef,
        String targetServerUuid) {
    public MerchantWithdrawReconciliationProperties {
        merchantIds = merchantIds == null ? Set.of() : Set.copyOf(merchantIds);
        if (merchantIds.stream().anyMatch(id -> id <= 0)
                || (caseEnabled || adoptPendingEnabled || reclassifyEnabled)
                        && (merchantIds.isEmpty()
                                || !valid(batchRef, 100)
                                || !valid(backupRestoreRef, 200)
                                || !valid(targetServerUuid, 64)))
            throw new IllegalArgumentException(
                    "Explicit reconciliation scope, approved batch, restore proof and target identity required");
    }

    private static boolean valid(String value, int length) {
        return value != null && !value.isBlank() && value.length() <= length;
    }
}
