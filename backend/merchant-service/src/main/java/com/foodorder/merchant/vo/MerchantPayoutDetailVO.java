package com.foodorder.merchant.vo;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

public record MerchantPayoutDetailVO(
        MerchantWithdrawVO withdraw,
        Long handlerId,
        String channel,
        String payerAccountRef,
        OffsetDateTime startedTime,
        OffsetDateTime unknownSince,
        OffsetDateTime confirmedTime,
        OffsetDateTime paidTime,
        String holdOutcome,
        long offsetCents,
        long reservedCents,
        long openExceptionCount,
        List<String> allowedActions,
        Map<String, Set<String>> startAccounts,
        List<Evidence> evidence,
        boolean hasMoreEvidence,
        OffsetDateTime queriedAt) {
    public record Evidence(
            Long id,
            long version,
            String claim,
            String channelResult,
            String channel,
            String payerAccountRef,
            String channelTransactionNo,
            BigDecimal amount,
            String currency,
            String recipientDigest,
            OffsetDateTime paidTime,
            String sourceRef,
            Long registeredBy,
            Long verifiedBy,
            String verdict,
            String verdictReason,
            boolean canVerify) {}
}
