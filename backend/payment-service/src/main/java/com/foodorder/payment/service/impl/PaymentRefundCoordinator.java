package com.foodorder.payment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.payment.client.dto.WalletTransactionDTO;
import com.foodorder.payment.dto.PaymentRefundDTO;
import com.foodorder.payment.entity.PaymentOrder;
import com.foodorder.payment.entity.PaymentRefund;
import com.foodorder.payment.mapper.PaymentOrderMapper;
import com.foodorder.payment.mapper.PaymentRefundMapper;
import com.foodorder.payment.vo.PaymentRefundVO;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static com.foodorder.payment.service.impl.PaymentNotifyService.CALLBACK_FAILED;
import static com.foodorder.payment.service.impl.PaymentNotifyService.CALLBACK_SUCCESS;

/** 同步退款与补偿共用同一套终态收敛、领取租约和审计规则。 */
@Slf4j
final class PaymentRefundCoordinator {
    private static final String CHANNEL_MOCK = "MOCK";
    private static final String CHANNEL_BALANCE = "BALANCE";
    private static final String STATUS_PAID = "PAID";
    private static final String STATUS_REFUNDING = "REFUNDING";
    private static final String STATUS_UNKNOWN = "UNKNOWN";
    private static final String STATUS_MANUAL_REVIEW = "MANUAL_REVIEW";
    private static final String STATUS_FAILED = "FAILED";
    private static final String STATUS_REFUNDED = "REFUNDED";
    private static final int REFUND_COMPENSATION_BATCH_SIZE = 500;
    private static final int REFUND_MAX_REPLAY_COUNT = 5;
    private static final long REFUND_CLAIM_LEASE_MINUTES = 10;
    private static final long REFUND_RETRY_BASE_MINUTES = 2;
    private static final String REFUND_UNKNOWN_METRIC = "foodorder.payment.refund.unknown.events";
    private static final String REFUND_MANUAL_REVIEW_METRIC = "foodorder.payment.refund.manual_review.events";
    private static final String REFUND_AUDIT_FAILURE_METRIC = "foodorder.payment.refund.audit.failures";
    private static final String UNKNOWN_SOURCE_SYNCHRONOUS = "synchronous";
    private static final String UNKNOWN_SOURCE_COMPENSATION = "compensation";
    private static final DateTimeFormatter NO_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final PaymentOrderMapper paymentOrderMapper;
    private final PaymentRefundMapper paymentRefundMapper;
    private final PaymentRemoteGateway remoteGateway;
    private final PaymentNotifyService notifyService;
    private final TransactionTemplate transactionTemplate;
    private final boolean mockPaymentEnabled;
    private final MeterRegistry meterRegistry;

    PaymentRefundCoordinator(
            PaymentOrderMapper paymentOrderMapper,
            PaymentRefundMapper paymentRefundMapper,
            PaymentRemoteGateway remoteGateway,
            PaymentNotifyService notifyService,
            TransactionTemplate transactionTemplate,
            boolean mockPaymentEnabled,
            MeterRegistry meterRegistry
    ) {
        this.paymentOrderMapper = paymentOrderMapper;
        this.paymentRefundMapper = paymentRefundMapper;
        this.remoteGateway = remoteGateway;
        this.notifyService = notifyService;
        this.transactionTemplate = transactionTemplate;
        this.mockPaymentEnabled = mockPaymentEnabled;
        this.meterRegistry = meterRegistry;
    }

    PaymentRefundVO refund(PaymentRefundDTO dto) {
        // 窄事务：正金额落 REFUNDING 后调用钱包；零金额原子落 REFUNDED 并关闭支付单。
        PaymentOrder[] paymentOrderHolder = new PaymentOrder[1];
        PaymentRefund refundRecord = transactionTemplate.execute(status -> {
            PaymentOrder paymentOrder = requirePaidPaymentOrder(dto.getOrderId());
            paymentOrderHolder[0] = paymentOrder;
            String requestNo = normalizeRefundRequestNo(dto.getRequestNo(), dto.getOrderId());
            if (paymentRefundMapper.selectCount(new LambdaQueryWrapper<PaymentRefund>()
                    .eq(PaymentRefund::getOrderId, dto.getOrderId())
                    .apply("LEFT(request_no,5) = 'ASV2_'")) > 0) {
                throw new BusinessException("该订单已使用独立售后，请按售后单处理");
            }

            PaymentRefund existing = findRefundByRequestNo(requestNo);
            if (existing != null) {
                ensureSameRefundRequest(existing, paymentOrder, requestNo);
                return convergeExistingRefund(existing, paymentOrder);
            }

            existing = findRefundByOrderId(dto.getOrderId());
            if (existing != null) {
                ensureSameRefundOrder(existing, paymentOrder);
                return convergeExistingRefund(existing, paymentOrder);
            }

            PaymentRefund refund = buildPaymentRefund(paymentOrder, requestNo, dto.getReason());
            try {
                paymentRefundMapper.insert(refund);
            } catch (DuplicateKeyException ex) {
                // 与 pay 同理：预检可被并发穿透，uk_request_no/uk_order_id 兜底后收敛到已存在的退款单。
                PaymentRefund concurrent = findConcurrentRefund(requestNo, dto.getOrderId());
                if (concurrent == null) {
                    throw ex;
                }
                // 只校验「归属同一支付单」这一层：撞的是哪个唯一键无从得知，
                // 若命中的是 uk_order_id，其 requestNo 本就与本次不同，不能按请求号维度比对。
                ensureSameRefundOrder(concurrent, paymentOrder);
                return convergeExistingRefund(concurrent, paymentOrder);
            }
            if (isZeroAmount(paymentOrder.getAmount())) {
                ensurePaymentOrderRefunded(paymentOrder, refund.getRefundedTime());
            }
            return refund;
        });

        // 事务已提交，只有正金额 REFUNDING 记录需要在事务外调用钱包。
        PaymentOrder paymentOrder = paymentOrderHolder[0];
        if (STATUS_REFUNDING.equals(refundRecord.getStatus())) {
            PaymentRefundVO result;
            try {
                result = confirmRefund(refundRecord, paymentOrder);
            } catch (RuntimeException ex) {
                // The wallet may have committed before the response or local CAS was lost.
                // Persist UNKNOWN first, then keep the original 503/business error for the caller.
                if (shouldPersistRefundUnknown(ex)) {
                    markRefundUnknown(refundRecord, ex.getMessage(), false, UNKNOWN_SOURCE_SYNCHRONOUS);
                }
                throw ex;
            }
            notifyService.requestRefundNotification(refundRecord.getId());
            return result;
        }
        if (STATUS_MANUAL_REVIEW.equals(refundRecord.getStatus())) {
            throw new BusinessException(503, "退款需人工核查", OutcomeStatus.UNKNOWN);
        }
        if (STATUS_UNKNOWN.equals(refundRecord.getStatus()) || STATUS_FAILED.equals(refundRecord.getStatus())) {
            throw new BusinessException(503, "退款结果确认中，请稍后查询", OutcomeStatus.UNKNOWN);
        }
        notifyService.requestRefundNotification(refundRecord.getId());
        return toRefundVO(refundRecord);
    }

    int retryRefunds(int batchSize) {
        int normalizedBatchSize = normalizeRefundBatchSize(batchSize);
        LocalDateTime now = LocalDateTime.now();
        Page<PaymentRefund> page = new Page<>(1, normalizedBatchSize, false);
        List<PaymentRefund> candidates = paymentRefundMapper.selectPage(page,
                new LambdaQueryWrapper<PaymentRefund>()
                        .in(PaymentRefund::getStatus, STATUS_REFUNDING, STATUS_UNKNOWN, STATUS_FAILED)
                        .apply("(request_no IS NULL OR LEFT(request_no,5) <> 'ASV2_')")
                        .and(w -> w.isNull(PaymentRefund::getNextRetryTime)
                                .or().le(PaymentRefund::getNextRetryTime, now))
                        .and(w -> w.isNull(PaymentRefund::getClaimUntil)
                                .or().lt(PaymentRefund::getClaimUntil, now))
                        .orderByAsc(PaymentRefund::getUpdateTime))
                .getRecords();

        int successCount = 0;
        for (PaymentRefund candidate : candidates) {
            String claimToken = UUID.randomUUID().toString();
            if (!claimRefund(candidate, claimToken, now)) {
                continue;
            }
            try {
                incrementRefundAttempt(candidate);
                if (reconcileRefund(candidate, claimToken)) {
                    successCount++;
                    notifyService.requestRefundNotification(candidate.getId());
                }
            } catch (RuntimeException ex) {
                // A failed lookup or replay is UNKNOWN, never a confirmed financial failure.
                markRefundUnknown(candidate, ex.getMessage(), true, UNKNOWN_SOURCE_COMPENSATION);
                recordRefundEventBestEffort(candidate, "REFUND_RECONCILE_UNKNOWN", CALLBACK_FAILED,
                        "退款回查结果未知：" + safeString(ex.getMessage()));
            }
        }
        return successCount;
    }

    private boolean claimRefund(PaymentRefund refund, String claimToken, LocalDateTime now) {
        LocalDateTime claimUntil = now.plusMinutes(REFUND_CLAIM_LEASE_MINUTES);
        boolean claimed = paymentRefundMapper.update(null, new UpdateWrapper<PaymentRefund>()
                .set("status", STATUS_UNKNOWN)
                .set("claim_token", claimToken)
                .set("claim_until", claimUntil)
                .set("update_time", now)
                .eq("id", refund.getId())
                .eq("status", refund.getStatus())
                .and(w -> w.isNull("next_retry_time").or().le("next_retry_time", now))
                .and(w -> w.isNull("claim_until").or().lt("claim_until", now))) > 0;
        if (claimed) {
            refund.setStatus(STATUS_UNKNOWN);
            refund.setClaimToken(claimToken);
            refund.setClaimUntil(claimUntil);
            refund.setUpdateTime(now);
        }
        return claimed;
    }

    private boolean reconcileRefund(PaymentRefund refund, String claimToken) {
        if (isZeroAmount(refund.getAmount())) {
            return completeClaimedRefund(refund, claimToken, "ZERO-" + refund.getRefundNo(),
                    "REFUND_RECONCILE_ZERO", "零金额退款自动收敛");
        }
        if (CHANNEL_MOCK.equals(refund.getChannel())) {
            ensureMockPaymentEnabled(refund.getChannel());
            return completeClaimedRefund(refund, claimToken, "MOCK-" + refund.getRefundNo(),
                    "REFUND_RECONCILE_MOCK", "模拟退款自动收敛");
        }
        if (!CHANNEL_BALANCE.equals(refund.getChannel())) {
            parkRefundForManualReview(refund, claimToken,
                    "不支持自动回查的退款渠道：" + refund.getChannel(), "unsupported_channel");
            return false;
        }

        String walletRequestNo = remoteGateway.walletRefundRequestNo(refund);
        WalletTransactionDTO transaction = remoteGateway.findWalletRefund(walletRequestNo);
        if (transaction != null) {
            return settleWalletRefundEvidence(refund, claimToken, transaction);
        }
        if (refundRetryCount(refund) >= REFUND_MAX_REPLAY_COUNT) {
            parkRefundForManualReview(refund, claimToken,
                    "钱包未查到退款流水，已达到自动重放上限，保持 UNKNOWN 待人工核查",
                    "replay_exhausted");
            return false;
        }

        try {
            WalletTransactionDTO replayed = remoteGateway.refundWallet(refund);
            return settleWalletRefundEvidence(refund, claimToken, replayed);
        } catch (RuntimeException replayFailure) {
            // The replay may have committed in wallet-service before its response was lost.
            // Query once more before recording UNKNOWN; never infer failure from the exception.
            try {
                WalletTransactionDTO afterReplay = remoteGateway.findWalletRefund(walletRequestNo);
                if (afterReplay != null) {
                    return settleWalletRefundEvidence(refund, claimToken, afterReplay);
                }
            } catch (RuntimeException lookupFailure) {
                replayFailure.addSuppressed(lookupFailure);
            }
            throw replayFailure;
        }
    }

    private void incrementRefundAttempt(PaymentRefund refund) {
        int retryCount = refundRetryCount(refund) + 1;
        boolean updated = paymentRefundMapper.update(null, new UpdateWrapper<PaymentRefund>()
                .set("retry_count", retryCount)
                .eq("id", refund.getId())
                .eq("status", STATUS_UNKNOWN)
                .eq("claim_token", refund.getClaimToken())) > 0;
        if (!updated) {
            throw new BusinessException("退款补偿领取已失效");
        }
        refund.setRetryCount(retryCount);
    }

    private boolean settleWalletRefundEvidence(
            PaymentRefund refund,
            String claimToken,
            WalletTransactionDTO transaction
    ) {
        String mismatch = remoteGateway.walletRefundMismatch(refund, transaction);
        if (mismatch != null) {
            parkRefundForManualReview(refund, claimToken, mismatch, "evidence_mismatch");
            recordRefundEventBestEffort(refund, "REFUND_RECONCILE_MISMATCH", CALLBACK_FAILED, mismatch);
            return false;
        }
        return completeClaimedRefund(refund, claimToken, transaction.getTransactionNo(),
                "REFUND_RECONCILE_SUCCESS", "钱包退款流水已确认，退款终态自动收敛");
    }

    private boolean completeClaimedRefund(
            PaymentRefund refund,
            String claimToken,
            String thirdRefundNo,
            String eventType,
            String message
    ) {
        LocalDateTime now = LocalDateTime.now();
        Boolean completed = transactionTemplate.execute(status -> {
            boolean updated = paymentRefundMapper.update(null, new UpdateWrapper<PaymentRefund>()
                    .set("status", STATUS_REFUNDED)
                    .set("third_refund_no", thirdRefundNo)
                    .set("refunded_time", now)
                    .set("next_retry_time", null)
                    .set("last_error", null)
                    .set("claim_token", null)
                    .set("claim_until", null)
                    .set("update_time", now)
                    .eq("id", refund.getId())
                    .eq("status", STATUS_UNKNOWN)
                    .eq("claim_token", claimToken)) > 0;
            if (!updated) {
                PaymentRefund latest = paymentRefundMapper.selectById(refund.getId());
                if (latest == null || !STATUS_REFUNDED.equals(latest.getStatus())) {
                    return false;
                }
                convergePaymentOrderForRefund(latest, now);
                return true;
            }
            convergePaymentOrderForRefund(refund, now);
            return true;
        });
        if (Boolean.TRUE.equals(completed)) {
            // Mutate the in-memory object only after the transaction has committed. If payment-order
            // convergence throws, the refund CAS rolls back and the caller still needs the claim token
            // to release the UNKNOWN lease safely.
            refund.setStatus(STATUS_REFUNDED);
            refund.setThirdRefundNo(thirdRefundNo);
            refund.setRefundedTime(now);
            refund.setNextRetryTime(null);
            refund.setLastError(null);
            refund.setClaimToken(null);
            refund.setClaimUntil(null);
            refund.setUpdateTime(now);
            recordRefundEventBestEffort(refund, eventType, CALLBACK_SUCCESS, message);
            return true;
        }
        return false;
    }

    private void convergePaymentOrderForRefund(PaymentRefund refund, LocalDateTime now) {
        PaymentOrder paymentOrder = findByOrderId(refund.getOrderId());
        if (paymentOrder == null) {
            throw new BusinessException("退款对应支付单不存在");
        }
        ensurePaymentOrderRefunded(paymentOrder, now);
    }

    private void markRefundUnknown(
            PaymentRefund refund,
            String error,
            boolean attemptAlreadyCounted,
            String metricSource
    ) {
        LocalDateTime now = LocalDateTime.now();
        int retryCount = refundRetryCount(refund) + (attemptAlreadyCounted ? 0 : 1);
        LocalDateTime nextRetryTime = nextRefundRetryTime(now, retryCount);
        UpdateWrapper<PaymentRefund> update = new UpdateWrapper<PaymentRefund>()
                .set("status", STATUS_UNKNOWN)
                .set("retry_count", retryCount)
                .set("next_retry_time", nextRetryTime)
                .set("last_error", truncate(error, 500))
                .set("claim_token", null)
                .set("claim_until", null)
                .set("update_time", now)
                .eq("id", refund.getId());
        if (refund.getClaimToken() != null) {
            update.eq("status", STATUS_UNKNOWN).eq("claim_token", refund.getClaimToken());
        } else {
            update.eq("status", STATUS_REFUNDING);
        }
        if (paymentRefundMapper.update(null, update) > 0) {
            refund.setStatus(STATUS_UNKNOWN);
            refund.setRetryCount(retryCount);
            refund.setNextRetryTime(nextRetryTime);
            refund.setLastError(truncate(error, 500));
            refund.setClaimToken(null);
            refund.setClaimUntil(null);
            refund.setUpdateTime(now);
            incrementMetric(REFUND_UNKNOWN_METRIC, "source", metricSource);
        }
    }

    private void parkRefundForManualReview(
            PaymentRefund refund,
            String claimToken,
            String error,
            String metricReason
    ) {
        LocalDateTime now = LocalDateTime.now();
        int retryCount = Math.max(REFUND_MAX_REPLAY_COUNT, refundRetryCount(refund));
        int updated = paymentRefundMapper.update(null, new UpdateWrapper<PaymentRefund>()
                .set("status", STATUS_MANUAL_REVIEW)
                .set("retry_count", retryCount)
                .set("next_retry_time", null)
                .set("last_error", truncate(error, 500))
                .set("claim_token", null)
                .set("claim_until", null)
                .set("update_time", now)
                .eq("id", refund.getId())
                .eq("status", STATUS_UNKNOWN)
                .eq("claim_token", claimToken));
        if (updated > 0) {
            incrementMetric(REFUND_MANUAL_REVIEW_METRIC, "reason", metricReason);
            refund.setStatus(STATUS_MANUAL_REVIEW);
            refund.setRetryCount(retryCount);
            refund.setNextRetryTime(null);
            refund.setLastError(truncate(error, 500));
            refund.setClaimToken(null);
            refund.setClaimUntil(null);
            refund.setUpdateTime(now);
            log.error("退款自动补偿已停止重放，需人工核查：refundNo={}, requestNo={}, reason={}",
                    refund.getRefundNo(), remoteGateway.walletRefundRequestNo(refund), error);
        }
    }

    private void recordRefundEventBestEffort(
            PaymentRefund refund,
            String eventType,
            String status,
            String message
    ) {
        try {
            notifyService.recordRefundEvent(refund, eventType, status, truncate(message, 500));
        } catch (RuntimeException ex) {
            incrementMetric(REFUND_AUDIT_FAILURE_METRIC, "event_type", eventType);
            log.warn("记录退款回查审计失败：refundNo={}, eventType={}, reason={}",
                    refund.getRefundNo(), eventType, ex.getMessage());
        }
    }

    private void incrementMetric(String metricName, String tagName, String tagValue) {
        if (meterRegistry != null) {
            meterRegistry.counter(metricName, tagName, tagValue).increment();
        }
    }

    private int refundRetryCount(PaymentRefund refund) {
        return refund.getRetryCount() == null ? 0 : refund.getRetryCount();
    }

    private LocalDateTime nextRefundRetryTime(LocalDateTime now, int retryCount) {
        long multiplier = Math.max(1, retryCount + 1L);
        return now.plusMinutes(Math.min(30, REFUND_RETRY_BASE_MINUTES * multiplier));
    }

    private int normalizeRefundBatchSize(int batchSize) {
        if (batchSize < 1) {
            return 1;
        }
        return Math.min(batchSize, REFUND_COMPENSATION_BATCH_SIZE);
    }

    private PaymentRefundVO confirmRefund(PaymentRefund refund, PaymentOrder paymentOrder) {
        if (CHANNEL_BALANCE.equals(refund.getChannel())) {
            return confirmBalanceRefund(refund, paymentOrder);
        }
        return confirmMockRefund(refund, paymentOrder);
    }

    private PaymentRefundVO confirmMockRefund(PaymentRefund refund, PaymentOrder paymentOrder) {
        ensureMockPaymentEnabled(refund.getChannel());
        LocalDateTime now = LocalDateTime.now();
        if (STATUS_REFUNDED.equals(refund.getStatus())) {
            ensurePaymentOrderRefunded(paymentOrder,
                    refund.getRefundedTime() == null ? now : refund.getRefundedTime());
            return toRefundVO(refund);
        }
        PaymentRefund update = new PaymentRefund();
        update.setId(refund.getId());
        update.setStatus(STATUS_REFUNDED);
        update.setThirdRefundNo("MOCK-" + refund.getRefundNo());
        update.setRefundedTime(now);
        update.setUpdateTime(now);

        PaymentRefund concurrent = transactionTemplate.execute(status -> {
            boolean updated = paymentRefundMapper.update(update, new LambdaQueryWrapper<PaymentRefund>()
                    .eq(PaymentRefund::getId, refund.getId())
                    .eq(PaymentRefund::getStatus, STATUS_REFUNDING)) > 0;
            if (!updated) {
                PaymentRefund latest = requireRefundedAfterCasMiss(refund.getId());
                ensurePaymentOrderRefunded(paymentOrder,
                        latest.getRefundedTime() == null ? now : latest.getRefundedTime());
                return latest;
            }
            // Keep both local terminal writes in one transaction. If payment-order
            // convergence fails, the refund CAS must roll back so the caller can
            // persist UNKNOWN and the compensator can retry it.
            ensurePaymentOrderRefunded(paymentOrder, now);
            return null;
        });
        if (concurrent != null) {
            return toRefundVO(concurrent);
        }

        refund.setStatus(STATUS_REFUNDED);
        refund.setThirdRefundNo(update.getThirdRefundNo());
        refund.setRefundedTime(now);
        refund.setUpdateTime(now);
        recordRefundEventBestEffort(refund, "MOCK_REFUND", CALLBACK_SUCCESS, "模拟退款成功");
        return toRefundVO(refund);
    }

    private PaymentRefundVO confirmBalanceRefund(PaymentRefund refund, PaymentOrder paymentOrder) {
        LocalDateTime now = LocalDateTime.now();
        if (STATUS_REFUNDED.equals(refund.getStatus())) {
            ensurePaymentOrderRefunded(paymentOrder,
                    refund.getRefundedTime() == null ? now : refund.getRefundedTime());
            return toRefundVO(refund);
        }
        WalletTransactionDTO walletTransaction = remoteGateway.refundWallet(refund);
        String mismatch = remoteGateway.walletRefundMismatch(refund, walletTransaction);
        if (mismatch != null) {
            recordRefundEventBestEffort(refund, "REFUND_RESULT_MISMATCH", CALLBACK_FAILED, mismatch);
            throw new BusinessException(503, "钱包退款结果异常，请人工核查", OutcomeStatus.UNKNOWN);
        }
        PaymentRefund update = new PaymentRefund();
        update.setId(refund.getId());
        update.setStatus(STATUS_REFUNDED);
        update.setThirdRefundNo(walletTransaction.getTransactionNo());
        update.setRefundedTime(now);
        update.setUpdateTime(now);

        PaymentRefund concurrent = transactionTemplate.execute(status -> {
            boolean updated = paymentRefundMapper.update(update, new LambdaQueryWrapper<PaymentRefund>()
                    .eq(PaymentRefund::getId, refund.getId())
                    .eq(PaymentRefund::getStatus, STATUS_REFUNDING)) > 0;
            if (!updated) {
                PaymentRefund latest = requireRefundedAfterCasMiss(refund.getId());
                ensurePaymentOrderRefunded(paymentOrder,
                        latest.getRefundedTime() == null ? now : latest.getRefundedTime());
                return latest;
            }
            // Keep both local terminal writes in one transaction. If payment-order
            // convergence fails, the refund CAS must roll back so the caller can
            // persist UNKNOWN and the compensator can retry it.
            ensurePaymentOrderRefunded(paymentOrder, now);
            return null;
        });
        if (concurrent != null) {
            return toRefundVO(concurrent);
        }

        refund.setStatus(STATUS_REFUNDED);
        refund.setThirdRefundNo(update.getThirdRefundNo());
        refund.setRefundedTime(now);
        refund.setUpdateTime(now);
        recordRefundEventBestEffort(refund, "BALANCE_REFUND", CALLBACK_SUCCESS, "余额退款成功");
        return toRefundVO(refund);
    }

    private PaymentRefund requireRefundedAfterCasMiss(Long refundId) {
        PaymentRefund latest = paymentRefundMapper.selectById(refundId);
        if (latest != null && STATUS_REFUNDED.equals(latest.getStatus())) {
            return latest;
        }
        throw new BusinessException("退款状态已变更，请重试");
    }

    private boolean shouldPersistRefundUnknown(RuntimeException ex) {
        if (!(ex instanceof BusinessException businessException)) {
            return true;
        }
        return businessException.getOutcome() != OutcomeStatus.CONFIRMED_FAILURE;
    }

    private PaymentOrder requirePaidPaymentOrder(Long orderId) {
        PaymentOrder paymentOrder = findByOrderId(orderId);
        if (paymentOrder == null) {
            throw new BusinessException("支付单不存在");
        }
        if (STATUS_REFUNDED.equals(paymentOrder.getStatus())) {
            PaymentRefund existing = findRefundByOrderId(orderId);
            if (existing != null) {
                return paymentOrder;
            }
            throw new BusinessException("订单已退款");
        }
        if (!STATUS_PAID.equals(paymentOrder.getStatus())) {
            throw new BusinessException("当前支付状态不可退款");
        }
        return paymentOrder;
    }

    private PaymentOrder findByOrderId(Long orderId) {
        return paymentOrderMapper.selectOne(new LambdaQueryWrapper<PaymentOrder>()
                .eq(PaymentOrder::getOrderId, orderId).last("FOR UPDATE"));
    }

    private PaymentRefund findRefundByRequestNo(String requestNo) {
        return paymentRefundMapper.selectOne(new LambdaQueryWrapper<PaymentRefund>()
                .eq(PaymentRefund::getRequestNo, requestNo));
    }

    private PaymentRefund findRefundByOrderId(Long orderId) {
        return paymentRefundMapper.selectOne(new LambdaQueryWrapper<PaymentRefund>()
                .eq(PaymentRefund::getOrderId, orderId)
                .apply("(request_no IS NULL OR LEFT(request_no,5) <> 'ASV2_')"));
    }

    /** 退款并发插入冲突后，通过当前读获取已存在的退款单。 */
    private PaymentRefund findConcurrentRefund(String requestNo, Long orderId) {
        return paymentRefundMapper.selectByRequestNoOrOrderIdForUpdate(requestNo, orderId);
    }

    private void ensureSameRefundRequest(PaymentRefund existing, PaymentOrder paymentOrder, String requestNo) {
        ensureSameRefundOrder(existing, paymentOrder);
        if (!Objects.equals(existing.getRequestNo(), requestNo)) {
            throw new BusinessException("退款请求与支付单不一致");
        }
    }

    private void ensureSameRefundOrder(PaymentRefund existing, PaymentOrder paymentOrder) {
        if (!Objects.equals(existing.getOrderId(), paymentOrder.getOrderId())
                || !Objects.equals(existing.getUserId(), paymentOrder.getUserId())
                || !Objects.equals(existing.getPayNo(), paymentOrder.getPayNo())
                || existing.getAmount().compareTo(paymentOrder.getAmount()) != 0) {
            throw new BusinessException("退款请求与支付单不一致");
        }
    }

    private PaymentRefund buildPaymentRefund(PaymentOrder paymentOrder, String requestNo, String reason) {
        LocalDateTime now = LocalDateTime.now();
        PaymentRefund refund = new PaymentRefund();
        refund.setRefundNo(generateNo("REF"));
        refund.setPayNo(paymentOrder.getPayNo());
        refund.setOrderId(paymentOrder.getOrderId());
        refund.setUserId(paymentOrder.getUserId());
        refund.setAmount(paymentOrder.getAmount());
        refund.setChannel(paymentOrder.getChannel());
        if (isZeroAmount(paymentOrder.getAmount())) {
            refund.setStatus(STATUS_REFUNDED);
            refund.setThirdRefundNo("ZERO-" + refund.getRefundNo());
            refund.setRefundedTime(now);
        } else {
            refund.setStatus(STATUS_REFUNDING);
            refund.setRetryCount(0);
            refund.setNextRetryTime(now.plusMinutes(1));
        }
        refund.setRequestNo(requestNo);
        refund.setReason(reason);
        refund.setCreateTime(now);
        refund.setUpdateTime(now);
        return refund;
    }

    private PaymentRefund completeZeroAmountRefundIfNeeded(
            PaymentRefund refund,
            PaymentOrder paymentOrder
    ) {
        if (!isZeroAmount(refund.getAmount()) || !STATUS_REFUNDING.equals(refund.getStatus())) {
            return refund;
        }
        LocalDateTime now = LocalDateTime.now();
        PaymentRefund update = new PaymentRefund();
        update.setId(refund.getId());
        update.setStatus(STATUS_REFUNDED);
        update.setThirdRefundNo("ZERO-" + refund.getRefundNo());
        update.setRefundedTime(now);
        update.setUpdateTime(now);
        boolean updated = paymentRefundMapper.update(update, new LambdaQueryWrapper<PaymentRefund>()
                .eq(PaymentRefund::getId, refund.getId())
                .eq(PaymentRefund::getStatus, STATUS_REFUNDING)) > 0;
        if (!updated) {
            PaymentRefund latest = paymentRefundMapper.selectById(refund.getId());
            if (latest != null && STATUS_REFUNDED.equals(latest.getStatus())) {
                return latest;
            }
            throw new BusinessException("退款状态已变更，请重试");
        }
        ensurePaymentOrderRefunded(paymentOrder, now);
        refund.setStatus(STATUS_REFUNDED);
        refund.setThirdRefundNo(update.getThirdRefundNo());
        refund.setRefundedTime(now);
        refund.setUpdateTime(now);
        return refund;
    }

    /**
     * 幂等命中已 REFUNDED 退款单时，补齐可能因进程崩溃而未同步的支付单终态。
     * 退款 CAS 与支付单更新分属两个写操作，不能假设历史记录一定已经完成双表收敛。
     */
    private PaymentRefund convergeExistingRefund(PaymentRefund refund, PaymentOrder paymentOrder) {
        PaymentRefund converged = completeZeroAmountRefundIfNeeded(refund, paymentOrder);
        if (STATUS_REFUNDED.equals(converged.getStatus())) {
            ensurePaymentOrderRefunded(paymentOrder,
                    converged.getRefundedTime() == null ? LocalDateTime.now() : converged.getRefundedTime());
        }
        return converged;
    }

    private void ensurePaymentOrderRefunded(PaymentOrder paymentOrder, LocalDateTime now) {
        if (STATUS_REFUNDED.equals(paymentOrder.getStatus())) {
            return;
        }
        if (markPaymentOrderRefunded(paymentOrder, now)) {
            return;
        }
        PaymentOrder latest = paymentOrderMapper.selectByIdForUpdate(paymentOrder.getId());
        if (latest != null && STATUS_REFUNDED.equals(latest.getStatus())) {
            paymentOrder.setStatus(STATUS_REFUNDED);
            paymentOrder.setUpdateTime(latest.getUpdateTime());
            return;
        }
        throw new BusinessException("退款状态已变更，请重试");
    }

    private boolean markPaymentOrderRefunded(PaymentOrder paymentOrder, LocalDateTime now) {
        PaymentOrder update = new PaymentOrder();
        update.setId(paymentOrder.getId());
        update.setStatus(STATUS_REFUNDED);
        update.setUpdateTime(now);
        boolean updated = paymentOrderMapper.update(update, new LambdaQueryWrapper<PaymentOrder>()
                .eq(PaymentOrder::getId, paymentOrder.getId())
                .eq(PaymentOrder::getStatus, STATUS_PAID)) > 0;
        if (updated) {
            paymentOrder.setStatus(STATUS_REFUNDED);
            paymentOrder.setUpdateTime(now);
        }
        return updated;
    }

    private boolean isZeroAmount(BigDecimal amount) {
        return amount != null && amount.signum() == 0;
    }

    private void ensureMockPaymentEnabled(String channel) {
        if (CHANNEL_MOCK.equals(channel) && !mockPaymentEnabled) {
            throw new BusinessException("模拟支付通道未启用");
        }
    }

    private String normalizeRefundRequestNo(String requestNo, Long orderId) {
        if (requestNo != null && !requestNo.isBlank()) {
            if (requestNo.trim().toUpperCase(java.util.Locale.ROOT).startsWith("ASV2_")) {
                throw new BusinessException("退款请求号属于独立售后保留空间");
            }
            return requestNo.trim();
        }
        return "ORDER_REFUND_" + orderId;
    }

    private String generateNo(String prefix) {
        return prefix + LocalDateTime.now().format(NO_TIME_FORMATTER)
                + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000));
    }

    private PaymentRefundVO toRefundVO(PaymentRefund refund) {
        return PaymentVoMapper.INSTANCE.toRefundVO(refund);
    }

    private String safeString(String value) {
        return value == null ? "" : value;
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
