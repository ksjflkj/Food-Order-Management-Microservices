package com.foodorder.merchant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@ConfigurationProperties("foodorder.merchant.payout")
public record MerchantPayoutProperties(
        @DefaultValue("false") boolean startEnabled,
        @DefaultValue Map<String, Set<String>> payerAccounts) {
    public MerchantPayoutProperties {
        Map<String, Set<String>> copy = new HashMap<>();
        if (payerAccounts != null)
            payerAccounts.forEach(
                    (channel, accounts) -> {
                        if (channel == null
                                || !channel.matches("[A-Z][A-Z0-9_]{0,79}")
                                || accounts == null
                                || accounts.isEmpty()
                                || accounts.stream()
                                        .anyMatch(
                                                a ->
                                                        a == null
                                                                || !a.matches(
                                                                        "[A-Za-z0-9:_-]{1,100}")))
                            throw new IllegalArgumentException(
                                    "Canonical payout channel and payer account references required");
                        copy.put(channel, Set.copyOf(accounts));
                    });
        payerAccounts = Map.copyOf(copy);
        if (startEnabled && payerAccounts.isEmpty())
            throw new IllegalArgumentException(
                    "Explicit payer accounts required before starting payouts");
    }

    public boolean permits(String channel, String payer) {
        return startEnabled && payerAccounts.getOrDefault(channel, Set.of()).contains(payer);
    }
}
