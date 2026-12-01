package com.foodorder.common.resilience;

import com.alibaba.csp.sentinel.Entry;
import com.alibaba.csp.sentinel.context.Context;
import com.alibaba.csp.sentinel.context.ContextUtil;
import com.alibaba.csp.sentinel.slots.statistic.StatisticSlotCallbackRegistry;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps business rate-limit responses out of Sentinel's RT circuit-breaker sample.
 *
 * <p>Sentinel records the ordinary response-time metric before invoking exit callbacks,
 * while its RT breaker reads the entry completion timestamp after those callbacks. This
 * lets us preserve the real latency metric and adjust only the breaker classification.</p>
 */
public final class FoodOrderSentinelCircuitBreakerStats {
    private static final String EXIT_CALLBACK_KEY = FoodOrderSentinelCircuitBreakerStats.class.getName();
    private static final Map<Entry, Boolean> RATE_LIMITED_ENTRIES = new ConcurrentHashMap<>();

    static {
        StatisticSlotCallbackRegistry.addExitCallback(EXIT_CALLBACK_KEY,
                (context, resourceWrapper, count, args) -> {
                    Entry entry = context == null ? null : context.getCurEntry();
                    if (entry != null && RATE_LIMITED_ENTRIES.remove(entry) != null) {
                        entry.setCompleteTimestamp(entry.getCreateTimestamp());
                    }
                });
    }

    private FoodOrderSentinelCircuitBreakerStats() {
    }

    public static void markCurrentEntryRateLimited() {
        markRateLimited(ContextUtil.getContext());
    }

    public static void markRateLimited(Context context) {
        if (context == null || context.getCurEntry() == null) {
            return;
        }
        markRateLimited(context.getCurEntry());
    }

    public static void markRateLimited(Entry entry) {
        if (entry != null) {
            RATE_LIMITED_ENTRIES.put(entry, Boolean.TRUE);
        }
    }
}
