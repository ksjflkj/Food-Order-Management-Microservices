package com.foodorder.payment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.payment.client.WalletInternalClient;
import com.foodorder.payment.client.dto.WalletRefundRequestDTO;
import com.foodorder.payment.client.dto.WalletTransactionDTO;
import com.foodorder.payment.entity.PaymentCallbackLog;
import com.foodorder.payment.entity.PaymentOrder;
import com.foodorder.payment.entity.PaymentReversalTask;
import com.foodorder.payment.mapper.PaymentCallbackLogMapper;
import com.foodorder.payment.mapper.PaymentReversalTaskMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 支付冲正服务：从 PaymentServiceImpl 拆出的自洽领域
 * （docs/2026-08-16-全面代码审查报告.md 代码质量-中等：1410 行准上帝类，冲正约 300 行独立成服务）。
 *
 * <p>冲正解决的问题是：支付单已 CLOSED 而钱包扣款已发生时，CLOSED 单走不了退款流程，
 * 必须以独立幂等键（WALLET_REVERSAL_ORDER_{orderId}_ATTEMPT_{n}）把钱原路退回，否则就是实打实的资损。
 * 生命周期：PENDING →（CAS 领取）PROCESSING → SUCCESS / FAILED（指数退避后由补偿任务重试）。
 */
@Slf4j
@Service
public class PaymentReversalService {
    private static final int MAX_COMPENSATION_BATCH_SIZE = 500;
    private static final long REVERSAL_PROCESSING_TIMEOUT_MINUTES = 10;
    private static final String WALLET_BIZ_PAYMENT_REVERSAL = "PAYMENT_REVERSAL";
    private static final String CALLBACK_SUCCESS = "SUCCESS";
    private static final String CALLBACK_FAILED = "FAILED";
    private static final String REVERSAL_PENDING = "PENDING";
    private static final String REVERSAL_PROCESSING = "PROCESSING";
    private static final String REVERSAL_SUCCESS = "SUCCESS";
    private static final String REVERSAL_FAILED = "FAILED";

    private final PaymentReversalTaskMapper reversalTaskMapper;
    private final PaymentCallbackLogMapper callbackLogMapper;
    private final WalletInternalClient walletInternalClient;

    public PaymentReversalService(
            PaymentReversalTaskMapper reversalTaskMapper,
            WalletInternalClient walletInternalClient,
            PaymentCallbackLogMapper callbackLogMapper
    ) {
        this.reversalTaskMapper = reversalTaskMapper;
        this.walletInternalClient = walletInternalClient;
        this.callbackLogMapper = callbackLogMapper;
    }

    /**
     * 补偿任务入口：领取到期的 PENDING/FAILED 与超时的 PROCESSING 任务并执行。
     */
    public int retryReversals(int batchSize) {
        int normalizedBatchSize = normalizeBatchSize(batchSize);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime staleBefore = now.minusMinutes(REVERSAL_PROCESSING_TIMEOUT_MINUTES);
        Page<PaymentReversalTask> page = new Page<>(1, normalizedBatchSize, false);
        List<PaymentReversalTask> tasks = reversalTaskMapper.selectPage(page,
                new LambdaQueryWrapper<PaymentReversalTask>()
                        .and(w -> w.and(due -> due
                                        .in(PaymentReversalTask::getStatus, REVERSAL_PENDING, REVERSAL_FAILED)
                                        .and(time -> time.isNull(PaymentReversalTask::getNextRetryTime)
                                                .or().le(PaymentReversalTask::getNextRetryTime, now)))
                                .or(stale -> stale.eq(PaymentReversalTask::getStatus, REVERSAL_PROCESSING)
                                        .lt(PaymentReversalTask::getUpdateTime, staleBefore)))
                        .orderByAsc(PaymentReversalTask::getCreateTime)).getRecords();

        int successCount = 0;
        for (PaymentReversalTask task : tasks) {
            try {
                if (claimReversalTask(task, LocalDateTime.now()) && executeReversalTask(task)) {
                    successCount++;
                }
            } catch (RuntimeException ex) {
                // 单条任务的数据库或远程异常不应阻断整批，其原状态会在后续扫描中再次命中。
                log.warn("支付冲正重试任务处理失败：requestNo={}, reason={}",
                        task.getRequestNo(), ex.getMessage());
            }
        }
        return successCount;
    }

    /**
     * 冲正本轮尝试的扣款：支付单已 CLOSED 而钱已扣时，CLOSED 单走不了退款流程，
     * 必须以独立幂等键把钱原路退回，否则就是实打实的资损。
     */
    public void reverseWalletDebit(PaymentOrder paymentOrder, String reason) {
        PaymentReversalTask task = getOrCreateReversalTask(paymentOrder, reason);
        if (REVERSAL_SUCCESS.equals(task.getStatus())) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        if (claimReversalTask(task, now)) {
            executeReversalTask(task);
        }
    }

    private PaymentReversalTask getOrCreateReversalTask(PaymentOrder paymentOrder, String reason) {
        int attempt = currentAttempt(paymentOrder);
        PaymentReversalTask existing = findReversalTask(paymentOrder.getOrderId(), attempt);
        if (existing != null) {
            requireSameReversalTask(existing, paymentOrder, attempt);
            return existing;
        }

        LocalDateTime now = LocalDateTime.now();
        PaymentReversalTask task = new PaymentReversalTask();
        task.setOrderId(paymentOrder.getOrderId());
        task.setPayNo(paymentOrder.getPayNo());
        task.setUserId(paymentOrder.getUserId());
        task.setAmount(paymentOrder.getAmount());
        task.setChannel(paymentOrder.getChannel());
        task.setPayAttempt(attempt);
        task.setRequestNo(reversalRequestNo(paymentOrder.getOrderId(), attempt));
        task.setReason(reason);
        task.setStatus(REVERSAL_PENDING);
        task.setRetryCount(0);
        // DATETIME(0) must not round a new task's due time into the next second.
        task.setNextRetryTime(now.truncatedTo(ChronoUnit.SECONDS));
        task.setCreateTime(now);
        task.setUpdateTime(now);
        try {
            reversalTaskMapper.insert(task);
            return task;
        } catch (DuplicateKeyException ex) {
            PaymentReversalTask concurrent = findReversalTask(paymentOrder.getOrderId(), attempt);
            if (concurrent == null) {
                throw ex;
            }
            requireSameReversalTask(concurrent, paymentOrder, attempt);
            return concurrent;
        }
    }

    private PaymentReversalTask findReversalTask(Long orderId, int payAttempt) {
        return reversalTaskMapper.selectOne(new LambdaQueryWrapper<PaymentReversalTask>()
                .eq(PaymentReversalTask::getOrderId, orderId)
                .eq(PaymentReversalTask::getPayAttempt, payAttempt));
    }

    private void requireSameReversalTask(PaymentReversalTask task, PaymentOrder paymentOrder, int attempt) {
        boolean amountMatches = task.getAmount() != null && paymentOrder.getAmount() != null
                && task.getAmount().compareTo(paymentOrder.getAmount()) == 0;
        if (!Objects.equals(task.getUserId(), paymentOrder.getUserId())
                || !Objects.equals(task.getPayNo(), paymentOrder.getPayNo())
                || !Objects.equals(task.getPayAttempt(), attempt)
                || !Objects.equals(task.getRequestNo(), reversalRequestNo(paymentOrder.getOrderId(), attempt))
                || !amountMatches) {
            throw new BusinessException("支付冲正幂等键参数冲突");
        }
    }

    private boolean claimReversalTask(PaymentReversalTask task, LocalDateTime now) {
        if (!List.of(REVERSAL_PENDING, REVERSAL_FAILED, REVERSAL_PROCESSING).contains(task.getStatus())) {
            return false;
        }
        if (REVERSAL_PROCESSING.equals(task.getStatus())
                && (task.getUpdateTime() == null
                || !task.getUpdateTime().isBefore(now.minusMinutes(REVERSAL_PROCESSING_TIMEOUT_MINUTES)))) {
            return false;
        }
        if (!REVERSAL_PROCESSING.equals(task.getStatus()) && task.getNextRetryTime() != null
                && task.getNextRetryTime().isAfter(now)) {
            return false;
        }
        String claimToken = UUID.randomUUID().toString();
        PaymentReversalTask update = new PaymentReversalTask();
        update.setId(task.getId());
        update.setStatus(REVERSAL_PROCESSING);
        update.setClaimToken(claimToken);
        update.setUpdateTime(now);
        LambdaQueryWrapper<PaymentReversalTask> condition = new LambdaQueryWrapper<PaymentReversalTask>()
                .eq(PaymentReversalTask::getId, task.getId())
                .eq(PaymentReversalTask::getStatus, task.getStatus());
        // Match the previous claim even when the seconds-precision update_time repeats.
        if (task.getClaimToken() == null) {
            condition.isNull(PaymentReversalTask::getClaimToken);
        } else {
            condition.eq(PaymentReversalTask::getClaimToken, task.getClaimToken());
        }
        if (REVERSAL_PROCESSING.equals(task.getStatus()) && task.getUpdateTime() != null) {
            condition.eq(PaymentReversalTask::getUpdateTime, task.getUpdateTime());
        } else {
            condition.and(w -> w.isNull(PaymentReversalTask::getNextRetryTime)
                    .or().le(PaymentReversalTask::getNextRetryTime, now));
        }
        boolean claimed = reversalTaskMapper.update(update, condition) > 0;
        if (claimed) {
            task.setStatus(REVERSAL_PROCESSING);
            task.setClaimToken(claimToken);
            task.setUpdateTime(now);
        }
        return claimed;
    }

    private boolean executeReversalTask(PaymentReversalTask task) {
        String failureMessage;
        try {
            Result<WalletTransactionDTO> result = walletInternalClient.refund(toWalletReversalRequest(task));
            if (isSuccess(result)) {
                boolean marked = markReversalSuccess(task);
                if (marked) {
                    recordReversalEventBestEffort(task, CALLBACK_SUCCESS, task.getReason());
                }
                return marked;
            }
            failureMessage = "冲正失败：" + (result == null ? "无响应" : safeString(result.getMessage()));
        } catch (RuntimeException ex) {
            failureMessage = "冲正异常：" + safeString(ex.getMessage());
            log.warn("支付冲正执行异常，将保留任务重试：requestNo={}, reason={}",
                    task.getRequestNo(), ex.getMessage());
        }
        if (markReversalFailed(task, failureMessage)) {
            recordReversalEventBestEffort(task, CALLBACK_FAILED, failureMessage);
        }
        return false;
    }

    private WalletRefundRequestDTO toWalletReversalRequest(PaymentReversalTask task) {
        WalletRefundRequestDTO request = new WalletRefundRequestDTO();
        request.setUserId(task.getUserId());
        request.setAmount(task.getAmount());
        request.setBizType(WALLET_BIZ_PAYMENT_REVERSAL);
        request.setBizNo("ORDER_" + task.getOrderId());
        request.setOriginalPayRequestNo("WALLET_PAY_ORDER_" + task.getOrderId() + "_ATTEMPT_"
                + (task.getPayAttempt() == null ? 1 : task.getPayAttempt()));
        request.setRequestNo(task.getRequestNo());
        request.setRemark(task.getReason());
        return request;
    }

    private boolean markReversalSuccess(PaymentReversalTask task) {
        boolean updated = reversalTaskMapper.update(null, new UpdateWrapper<PaymentReversalTask>()
                .set("status", REVERSAL_SUCCESS)
                .set("next_retry_time", null)
                .set("last_error", null)
                .set("claim_token", null)
                .set("update_time", LocalDateTime.now())
                .eq("id", task.getId())
                .eq("status", REVERSAL_PROCESSING)
                .eq("claim_token", task.getClaimToken())) > 0;
        if (updated) {
            task.setStatus(REVERSAL_SUCCESS);
        }
        return updated;
    }

    private boolean markReversalFailed(PaymentReversalTask task, String failureMessage) {
        int retryCount = task.getRetryCount() == null ? 1 : task.getRetryCount() + 1;
        LocalDateTime now = LocalDateTime.now();
        PaymentReversalTask update = new PaymentReversalTask();
        update.setId(task.getId());
        update.setStatus(REVERSAL_FAILED);
        update.setRetryCount(retryCount);
        update.setNextRetryTime(now.plusMinutes(Math.min(30, retryCount * 2L)));
        update.setLastError(truncate(failureMessage, 500));
        update.setUpdateTime(now);
        boolean updated = reversalTaskMapper.update(update, new UpdateWrapper<PaymentReversalTask>()
                .set("claim_token", null)
                .eq("id", task.getId())
                .eq("status", REVERSAL_PROCESSING)
                .eq("claim_token", task.getClaimToken())) > 0;
        if (updated) {
            task.setStatus(REVERSAL_FAILED);
            task.setRetryCount(retryCount);
            task.setUpdateTime(now);
        }
        return updated;
    }

    private void recordReversalEventBestEffort(PaymentReversalTask task, String status, String message) {
        try {
            PaymentCallbackLog callbackLog = new PaymentCallbackLog();
            callbackLog.setPayNo(task.getPayNo());
            callbackLog.setChannel(task.getChannel());
            callbackLog.setEventType("PAY_REVERSAL");
            callbackLog.setPayload(task.getRequestNo());
            callbackLog.setProcessStatus(status);
            callbackLog.setMessage(truncate(message, 500));
            callbackLog.setCreateTime(LocalDateTime.now());
            callbackLogMapper.insert(callbackLog);
        } catch (RuntimeException ex) {
            log.warn("记录支付冲正日志失败，任务状态已持久化：requestNo={}, reason={}",
                    task.getRequestNo(), ex.getMessage());
        }
    }

    private String reversalRequestNo(Long orderId, int attempt) {
        return "WALLET_REVERSAL_ORDER_" + orderId + "_ATTEMPT_" + attempt;
    }

    private int currentAttempt(PaymentOrder paymentOrder) {
        return paymentOrder.getPayAttempt() == null ? 1 : paymentOrder.getPayAttempt();
    }

    private int normalizeBatchSize(int batchSize) {
        if (batchSize < 1) {
            return 1;
        }
        return Math.min(batchSize, MAX_COMPENSATION_BATCH_SIZE);
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    private boolean isSuccess(Result<?> result) {
        return result != null
                && result.getCode() == 200
                && (result.getOutcome() == null || result.getOutcome() == OutcomeStatus.SUCCESS);
    }

    private String safeString(String value) {
        return value == null ? "" : value;
    }
}
