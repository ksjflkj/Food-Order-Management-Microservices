package com.foodorder.merchant.vo;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public record MerchantWithdrawReconciliationVO(
        MerchantWithdrawVO withdraw,
        long version,
        String conclusion,
        boolean reclassified,
        Long caseOwnerId,
        Map<String, Object> originalApply,
        Map<String, Object> originalSuccess,
        Map<String, Object> originalSuccessLedger,
        BigDecimal attributedHold,
        BigDecimal actualHold,
        BigDecimal attributedWithdrawn,
        BigDecimal actualWithdrawn,
        boolean balanced,
        boolean restricted,
        boolean manualHold,
        long accountVersion,
        long unverifiedLegacyCount,
        String batchRef,
        String backupRestoreRef,
        String targetServerUuid,
        List<String> allowedActions,
        List<Map<String, Object>> evidence,
        List<Map<String, Object>> exceptions,
        boolean hasMoreEvidence,
        OffsetDateTime queriedAt) {}
