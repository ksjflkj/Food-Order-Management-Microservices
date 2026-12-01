package com.foodorder.merchant.vo;

/** 稳定动作回放结果，不含收款账号。 */
public record MerchantWithdrawReviewResult(
        Long withdrawId,
        int protocolVersion,
        long version,
        String auditStatus,
        String payoutNo,
        String payoutStatus,
        Long handlerId,
        Long evidenceId,
        String evidenceVerdict,
        String holdOutcome,
        Long offsetCents,
        Long reservedCents,
        Long reconciliationVersion,
        String reconciliationConclusion,
        Long accountRestrictionVersion) {
    public MerchantWithdrawReviewResult(
            Long withdrawId,
            int protocolVersion,
            long version,
            String auditStatus,
            String payoutNo,
            String payoutStatus,
            Long handlerId,
            Long evidenceId,
            String evidenceVerdict,
            String holdOutcome,
            Long offsetCents,
            Long reservedCents) {
        this(
                withdrawId,
                protocolVersion,
                version,
                auditStatus,
                payoutNo,
                payoutStatus,
                handlerId,
                evidenceId,
                evidenceVerdict,
                holdOutcome,
                offsetCents,
                reservedCents,
                null,
                null,
                null);
    }

    public MerchantWithdrawReviewResult(
            Long withdrawId,
            int protocolVersion,
            long version,
            String auditStatus,
            String payoutNo,
            String payoutStatus) {
        this(
                withdrawId,
                protocolVersion,
                version,
                auditStatus,
                payoutNo,
                payoutStatus,
                null,
                null,
                null,
                null,
                null,
                null);
    }
}
