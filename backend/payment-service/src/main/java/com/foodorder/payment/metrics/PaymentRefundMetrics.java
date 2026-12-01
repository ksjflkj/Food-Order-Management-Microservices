package com.foodorder.payment.metrics;

import com.foodorder.payment.mapper.PaymentRefundMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * Exposes the current UNKNOWN refund backlog without turning it into a business decision.
 * A scrape reads the indexed status column; a failed read is reported as NaN rather than zero.
 */
@Component
public class PaymentRefundMetrics {
    static final String UNKNOWN_BACKLOG_METRIC = "foodorder.payment.refund.unknown.backlog";
    static final String MANUAL_REVIEW_BACKLOG_METRIC = "foodorder.payment.refund.manual_review.backlog";
    static final String UNKNOWN_EVENTS_METRIC = "foodorder.payment.refund.unknown.events";
    static final String MANUAL_REVIEW_EVENTS_METRIC = "foodorder.payment.refund.manual_review.events";
    static final String AUDIT_FAILURES_METRIC = "foodorder.payment.refund.audit.failures";

    private static final String[] UNKNOWN_SOURCES = {"synchronous", "compensation"};
    private static final String[] MANUAL_REVIEW_REASONS = {
            "unsupported_channel", "evidence_mismatch", "replay_exhausted"
    };
    private static final String[] AUDIT_EVENT_TYPES = {
            "REFUND_RECONCILE_UNKNOWN",
            "REFUND_RECONCILE_MISMATCH",
            "REFUND_RECONCILE_SUCCESS",
            "REFUND_RECONCILE_ZERO",
            "REFUND_RECONCILE_MOCK",
            "MOCK_REFUND",
            "REFUND_RESULT_MISMATCH",
            "BALANCE_REFUND"
    };

    private final PaymentRefundMapper paymentRefundMapper;

    public PaymentRefundMetrics(PaymentRefundMapper paymentRefundMapper, MeterRegistry meterRegistry) {
        this.paymentRefundMapper = paymentRefundMapper;
        Gauge.builder(UNKNOWN_BACKLOG_METRIC, this, PaymentRefundMetrics::readUnknownBacklog)
                .description("Current payment refund records awaiting UNKNOWN reconciliation")
                .register(meterRegistry);
        Gauge.builder(MANUAL_REVIEW_BACKLOG_METRIC, this, PaymentRefundMetrics::readManualReviewBacklog)
                .description("Current payment refund records awaiting manual review")
                .register(meterRegistry);
        registerFixedCounters(meterRegistry);
    }

    private double readUnknownBacklog() {
        try {
            Long count = paymentRefundMapper.countUnknownRefunds();
            return count == null ? 0D : count.doubleValue();
        } catch (RuntimeException ignoredException) {
            return Double.NaN;
        }
    }

    private double readManualReviewBacklog() {
        try {
            Long count = paymentRefundMapper.countManualReviewRefunds();
            return count == null ? 0D : count.doubleValue();
        } catch (RuntimeException ignoredException) {
            return Double.NaN;
        }
    }

    private static void registerFixedCounters(MeterRegistry meterRegistry) {
        for (String source : UNKNOWN_SOURCES) {
            counter(meterRegistry, UNKNOWN_EVENTS_METRIC, "source", source);
        }
        for (String reason : MANUAL_REVIEW_REASONS) {
            counter(meterRegistry, MANUAL_REVIEW_EVENTS_METRIC, "reason", reason);
        }
        for (String eventType : AUDIT_EVENT_TYPES) {
            counter(meterRegistry, AUDIT_FAILURES_METRIC, "event_type", eventType);
        }
    }

    private static void counter(MeterRegistry meterRegistry, String name, String tagName, String tagValue) {
        Counter.builder(name).tag(tagName, tagValue).register(meterRegistry);
    }
}
