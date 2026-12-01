package com.foodorder.payment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.result.Result;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.payment.client.OrderInternalClient;
import com.foodorder.payment.client.dto.OrderPaymentSnapshotDTO;
import com.foodorder.payment.entity.PaymentCallbackLog;
import com.foodorder.payment.entity.PaymentOrder;
import com.foodorder.payment.entity.PaymentRefund;
import com.foodorder.payment.mapper.PaymentCallbackLogMapper;
import com.foodorder.payment.mapper.PaymentOrderMapper;
import com.foodorder.payment.mapper.PaymentRefundMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import static com.foodorder.payment.config.PaymentNotificationConfig.REFUND_NOTIFY_EXECUTOR;

@Service
@Slf4j
public class PaymentNotifyService {
    private static final int MAX_COMPENSATION_BATCH_SIZE = 500;
    private static final String STATUS_PAID = "PAID";
    private static final String STATUS_REFUNDED = "REFUNDED";
    private static final String ORDER_STATUS_CANCELLED = "CANCELLED";
    private static final String NOTIFY_SUCCESS = "SUCCESS";
    private static final String NOTIFY_TERMINAL = "TERMINAL";
    static final String CALLBACK_SUCCESS = "SUCCESS";
    static final String CALLBACK_FAILED = "FAILED";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final PaymentOrderMapper paymentOrderMapper;
    private final PaymentRefundMapper paymentRefundMapper;
    private final PaymentCallbackLogMapper callbackLogMapper;
    private final OrderInternalClient orderInternalClient;
    private final Executor refundNotifyExecutor;
    private final Set<Long> refundsInFlight = ConcurrentHashMap.newKeySet();

    public PaymentNotifyService(
            PaymentOrderMapper paymentOrderMapper,
            PaymentRefundMapper paymentRefundMapper,
            PaymentCallbackLogMapper callbackLogMapper,
            OrderInternalClient orderInternalClient
    ) {
        this(paymentOrderMapper, paymentRefundMapper, callbackLogMapper, orderInternalClient, Runnable::run);
    }

    @Autowired
    public PaymentNotifyService(
            PaymentOrderMapper paymentOrderMapper,
            PaymentRefundMapper paymentRefundMapper,
            PaymentCallbackLogMapper callbackLogMapper,
            OrderInternalClient orderInternalClient,
            @Qualifier(REFUND_NOTIFY_EXECUTOR) Executor refundNotifyExecutor
    ) {
        this.paymentOrderMapper = paymentOrderMapper;
        this.paymentRefundMapper = paymentRefundMapper;
        this.callbackLogMapper = callbackLogMapper;
        this.orderInternalClient = orderInternalClient;
        this.refundNotifyExecutor = refundNotifyExecutor;
    }

    /** A committed REFUNDED row is the durable work item; rejection/restart falls back to the scanner. */
    void requestRefundNotification(Long refundId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    submitRefundNotification(refundId);
                }
            });
        } else {
            submitRefundNotification(refundId);
        }
    }

    private void submitRefundNotification(Long refundId) {
        if (refundId == null || !refundsInFlight.add(refundId)) {
            return;
        }
        try {
            refundNotifyExecutor.execute(() -> {
                try {
                    notifyPendingRefund(refundId, "REFUND_NOTIFY_IMMEDIATE");
                } catch (RuntimeException ex) {
                    log.warn("Immediate refund notification failed, refundId={}, scanner will retry", refundId, ex);
                } finally {
                    refundsInFlight.remove(refundId);
                }
            });
        } catch (RuntimeException ex) {
            refundsInFlight.remove(refundId);
            log.warn("Refund notification submission failed, refundId={}, scanner will retry", refundId, ex);
        }
    }

    private boolean compensateRefundNotification(Long refundId) {
        if (!refundsInFlight.add(refundId)) {
            return false;
        }
        try {
            return notifyPendingRefund(refundId, "REFUND_NOTIFY_COMPENSATION");
        } finally {
            refundsInFlight.remove(refundId);
        }
    }

    private boolean notifyPendingRefund(Long refundId, String eventType) {
        // Re-read after acquiring local ownership: a queued task or stale scan may already be complete.
        // Other instances can still retry; markRefunded remains idempotent by refundNo.
        PaymentRefund refund = paymentRefundMapper.selectById(refundId);
        if (refund == null || !STATUS_REFUNDED.equals(refund.getStatus()) || refund.getRefundedTime() == null
                || (refund.getRequestNo() != null && refund.getRequestNo().startsWith("ASV2_"))
                || NOTIFY_SUCCESS.equals(refund.getNotifyStatus()) || NOTIFY_TERMINAL.equals(refund.getNotifyStatus())) {
            return false;
        }
        return notifyOrderRefunded(refund, eventType);
    }

    int compensateNotifications(int batchSize, Consumer<PaymentOrder> terminalRejectionHandler) {
        // Do not wrap the batch in one transaction: every record includes a remote call and must fail independently.
        int normalizedBatchSize = normalizeBatchSize(batchSize);
        int successCount = 0;
        Page<PaymentOrder> paidPage = new Page<>(1, normalizedBatchSize, false);
        List<PaymentOrder> paidPayments = paymentOrderMapper.selectPage(paidPage,
                        new LambdaQueryWrapper<PaymentOrder>()
                                .eq(PaymentOrder::getStatus, STATUS_PAID)
                                .isNotNull(PaymentOrder::getPaidTime)
                                .and(w -> w.isNull(PaymentOrder::getNotifyStatus)
                                        .or().ne(PaymentOrder::getNotifyStatus, NOTIFY_SUCCESS))
                                .orderByAsc(PaymentOrder::getUpdateTime))
                .getRecords();
        for (PaymentOrder paymentOrder : paidPayments) {
            if (notifyOrderPaid(paymentOrder, "PAY_NOTIFY_COMPENSATION", terminalRejectionHandler)) {
                successCount++;
            }
        }

        Page<PaymentRefund> refundedPage = new Page<>(1, normalizedBatchSize, false);
        List<PaymentRefund> refundedPayments = paymentRefundMapper.selectPage(refundedPage,
                        new LambdaQueryWrapper<PaymentRefund>()
                                .eq(PaymentRefund::getStatus, STATUS_REFUNDED)
                                .apply("(request_no IS NULL OR LEFT(request_no,5) <> 'ASV2_')")
                                .isNotNull(PaymentRefund::getRefundedTime)
                                .and(w -> w.isNull(PaymentRefund::getNotifyStatus)
                                        .or(x -> x.ne(PaymentRefund::getNotifyStatus, NOTIFY_SUCCESS)
                                                .ne(PaymentRefund::getNotifyStatus, NOTIFY_TERMINAL)))
                                .orderByAsc(PaymentRefund::getUpdateTime))
                .getRecords();
        for (PaymentRefund refund : refundedPayments) {
            if (compensateRefundNotification(refund.getId())) {
                successCount++;
            }
        }
        return successCount;
    }

    boolean notifyOrderPaid(
            PaymentOrder paymentOrder,
            String eventType,
            Consumer<PaymentOrder> terminalRejectionHandler
    ) {
        try {
            Result<String> result = orderInternalClient.markPaid(
                    paymentOrder.getOrderId(), paymentOrder.getUserId(), paymentOrder.getPayNo());
            if (isSuccess(result)) {
                recordPaymentEvent(paymentOrder, eventType, CALLBACK_SUCCESS, "订单支付状态已确认");
                markPaymentNotifySuccess(paymentOrder);
                return true;
            }
            String message = result == null ? "订单支付状态确认失败" : result.getMessage();
            recordPaymentEvent(paymentOrder, eventType, CALLBACK_FAILED, message);
            handlePaidNotifyFailure(paymentOrder, message, terminalRejectionHandler);
            return false;
        } catch (RuntimeException ex) {
            // Feign also throws for business 4xx responses, so the exception path needs the same terminal check.
            recordPaymentEvent(paymentOrder, eventType, CALLBACK_FAILED, ex.getMessage());
            handlePaidNotifyFailure(paymentOrder, ex.getMessage(), terminalRejectionHandler);
            return false;
        }
    }

    void recordPaymentEvent(PaymentOrder paymentOrder, String eventType, String processStatus, String message) {
        PaymentCallbackLog log = new PaymentCallbackLog();
        log.setPayNo(paymentOrder.getPayNo());
        log.setChannel(paymentOrder.getChannel());
        log.setEventType(eventType);
        log.setPayload(toJson(Map.of("thirdTradeNo", safeString(paymentOrder.getThirdTradeNo()))));
        log.setProcessStatus(processStatus);
        log.setMessage(message);
        log.setCreateTime(LocalDateTime.now());
        callbackLogMapper.insert(log);
    }

    void recordRefundEvent(PaymentRefund refund, String eventType, String processStatus, String message) {
        PaymentCallbackLog log = new PaymentCallbackLog();
        log.setPayNo(refund.getPayNo());
        log.setChannel(refund.getChannel());
        log.setEventType(eventType);
        log.setPayload(toJson(Map.of(
                "refundNo", safeString(refund.getRefundNo()),
                "thirdRefundNo", safeString(refund.getThirdRefundNo())
        )));
        log.setProcessStatus(processStatus);
        log.setMessage(message);
        log.setCreateTime(LocalDateTime.now());
        callbackLogMapper.insert(log);
    }

    private void handlePaidNotifyFailure(
            PaymentOrder paymentOrder,
            String failureMessage,
            Consumer<PaymentOrder> terminalRejectionHandler
    ) {
        if (!isOrderCancelled(paymentOrder.getOrderId(), paymentOrder.getUserId())) {
            return;
        }
        recordPaymentEvent(paymentOrder, "PAY_NOTIFY_TERMINAL_REJECT", CALLBACK_FAILED,
                "订单已取消无法确认支付，转自动退款：" + safeString(failureMessage));
        terminalRejectionHandler.accept(paymentOrder);
    }

    void markRefundNotifyTerminal(Long orderId) {
        PaymentRefund update = new PaymentRefund();
        update.setNotifyStatus(NOTIFY_TERMINAL);
        update.setUpdateTime(LocalDateTime.now());
        paymentRefundMapper.update(update, new LambdaQueryWrapper<PaymentRefund>()
                .eq(PaymentRefund::getOrderId, orderId)
                .apply("(request_no IS NULL OR LEFT(request_no,5) <> 'ASV2_')")
                .eq(PaymentRefund::getStatus, STATUS_REFUNDED));
    }

    private boolean notifyOrderRefunded(PaymentRefund refund, String eventType) {
        try {
            Result<String> result = orderInternalClient.markRefunded(
                    refund.getOrderId(), refund.getUserId(), refund.getRefundNo());
            if (isSuccess(result)) {
                recordRefundEvent(refund, eventType, CALLBACK_SUCCESS, "订单退款状态已确认");
                markRefundNotifySuccess(refund);
                return true;
            }
            String message = result == null ? "订单退款状态确认失败" : result.getMessage();
            recordRefundEvent(refund, eventType, CALLBACK_FAILED, message);
            settleUnnotifiableRefund(refund, message);
            return false;
        } catch (RuntimeException ex) {
            recordRefundEvent(refund, eventType, CALLBACK_FAILED, ex.getMessage());
            settleUnnotifiableRefund(refund, ex.getMessage());
            return false;
        }
    }

    private void settleUnnotifiableRefund(PaymentRefund refund, String failureMessage) {
        if (!isOrderCancelled(refund.getOrderId(), refund.getUserId())) {
            return;
        }
        PaymentRefund update = new PaymentRefund();
        update.setId(refund.getId());
        update.setNotifyStatus(NOTIFY_TERMINAL);
        update.setUpdateTime(LocalDateTime.now());
        paymentRefundMapper.update(update, new LambdaQueryWrapper<PaymentRefund>()
                .eq(PaymentRefund::getId, refund.getId()));
        refund.setNotifyStatus(NOTIFY_TERMINAL);
        recordRefundEvent(refund, "REFUND_NOTIFY_TERMINAL", CALLBACK_FAILED,
                "订单已终态，退款通知无需继续重试：" + safeString(failureMessage));
    }

    private boolean isOrderCancelled(Long orderId, Long userId) {
        try {
            Result<OrderPaymentSnapshotDTO> result = orderInternalClient.paymentSnapshot(orderId, userId);
            if (!isSuccess(result) || result.getData() == null) {
                return false;
            }
            return ORDER_STATUS_CANCELLED.equals(result.getData().getStatus());
        } catch (RuntimeException ex) {
            // Uncertain results remain retryable; a false terminal decision could refund a valid order.
            return false;
        }
    }

    private void markPaymentNotifySuccess(PaymentOrder paymentOrder) {
        PaymentOrder update = new PaymentOrder();
        update.setId(paymentOrder.getId());
        update.setNotifyStatus(NOTIFY_SUCCESS);
        update.setUpdateTime(LocalDateTime.now());
        paymentOrderMapper.update(update, new LambdaQueryWrapper<PaymentOrder>()
                .eq(PaymentOrder::getId, paymentOrder.getId()));
    }

    private void markRefundNotifySuccess(PaymentRefund refund) {
        PaymentRefund update = new PaymentRefund();
        update.setId(refund.getId());
        update.setNotifyStatus(NOTIFY_SUCCESS);
        update.setUpdateTime(LocalDateTime.now());
        paymentRefundMapper.update(update, new LambdaQueryWrapper<PaymentRefund>()
                .eq(PaymentRefund::getId, refund.getId()));
    }

    private int normalizeBatchSize(int batchSize) {
        if (batchSize < 1) {
            return 1;
        }
        return Math.min(batchSize, MAX_COMPENSATION_BATCH_SIZE);
    }

    private boolean isSuccess(Result<?> result) {
        return result != null
                && result.getCode() == 200
                && (result.getOutcome() == null || result.getOutcome() == OutcomeStatus.SUCCESS);
    }

    private String toJson(Map<String, String> payload) {
        try {
            return OBJECT_MAPPER.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("支付回调日志序列化失败", e);
        }
    }

    private String safeString(String value) {
        return value == null ? "" : value;
    }
}
