package com.foodorder.seckill.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.seckill.config.SeckillDlqReplayProperties;
import com.foodorder.seckill.constant.SeckillMaterializeStatus;
import com.foodorder.seckill.constant.SeckillStatus;
import com.foodorder.seckill.dto.SeckillDlqReplayRequest;
import com.foodorder.seckill.entity.SeckillDlqIsolationMessage;
import com.foodorder.seckill.entity.SeckillOrder;
import com.foodorder.seckill.mapper.SeckillActivityMapper;
import com.foodorder.seckill.metrics.SeckillDlqReplayMetrics;
import com.foodorder.seckill.mq.SeckillDlqReplayBudget;
import com.foodorder.seckill.mq.SeckillDlqReplayProducer;
import com.foodorder.seckill.mq.SeckillOrderMessage;
import com.foodorder.seckill.vo.SeckillDlqReplayResultVO;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.HashSet;
import java.util.Objects;

@Service
public class SeckillDlqReplayService {
    private final SeckillDlqReplayProperties properties;
    private final SeckillDlqReplayBudget budget;
    private final SeckillDlqReplayTransactionService transaction;
    private final SeckillDlqReplayProducer producer;
    private final SeckillOrderPersistenceService persistence;
    private final SeckillStockService stock;
    private final SeckillActivityMapper activities;
    private final ObjectMapper objectMapper;
    private final SeckillDlqReplayMetrics metrics;

    public SeckillDlqReplayService(
            SeckillDlqReplayProperties properties,
            SeckillDlqReplayBudget budget,
            SeckillDlqReplayTransactionService transaction,
            SeckillDlqReplayProducer producer,
            SeckillOrderPersistenceService persistence,
            SeckillStockService stock,
            SeckillActivityMapper activities,
            ObjectMapper objectMapper,
            SeckillDlqReplayMetrics metrics) {
        this.properties = properties;
        this.budget = budget;
        this.transaction = transaction;
        this.producer = producer;
        this.persistence = persistence;
        this.stock = stock;
        this.activities = activities;
        this.objectMapper = objectMapper;
        this.metrics = metrics;
    }

    public SeckillDlqReplayResultVO replay(
            SeckillDlqReplayRequest request,
            Long operatorId) {
        int requested = request.messageIds().size();
        if (new HashSet<>(request.messageIds()).size() != requested) {
            throw new BusinessException(400, "回放消息 ID 不允许重复");
        }
        if (requested > properties.maxBatchSize()) {
            throw new BusinessException(400,
                    "单次回放数量超过上限 " + properties.maxBatchSize());
        }
        SeckillDlqReplayBudget.Decision decision = budget.tryAcquire(requested);
        if (decision == SeckillDlqReplayBudget.Decision.REJECTED) {
            throw new BusinessException(429, "二级死信回放速率已达上限", "1");
        }
        if (decision == SeckillDlqReplayBudget.Decision.UNAVAILABLE) {
            throw new BusinessException(503, "二级死信回放预算不可用", "1");
        }

        SeckillDlqReplayTransactionService.ClaimedBatch claimed =
                transaction.claim(request.messageIds(), request.ticketNo(), operatorId, request.reason());
        int replayed = 0;
        int failed = 0;
        String firstError = null;
        for (SeckillDlqIsolationMessage isolated : claimed.messages()) {
            try {
                SeckillOrderMessage payload = decode(isolated.getPayload());
                if (!alreadyAppliedOrValidateReplayPreconditions(isolated, payload)) {
                    producer.send(isolated.getId(), claimed.batchId(), payload);
                }
                transaction.markReplayed(isolated.getId(), claimed.batchId());
                replayed++;
            } catch (RuntimeException failure) {
                String error = failure.getMessage() == null
                        ? "回放前置检查或发送失败" : failure.getMessage();
                if (firstError == null) firstError = error;
                failed++;
                try {
                    transaction.markFailed(isolated.getId(), claimed.batchId(), error);
                } catch (RuntimeException recordingFailure) {
                    abortBatch(claimed, replayed, failed, recordingFailure);
                    metrics.recordAbortedBatch(replayed, failed);
                    throw recordingFailure;
                }
            }
        }
        try {
            transaction.completeAudit(
                    claimed.auditId(), claimed.batchId(), replayed, failed, firstError);
        } catch (RuntimeException completionFailure) {
            try {
                transaction.failAudit(
                        claimed.auditId(), claimed.batchId(), replayed, failed,
                        "审计完成状态写入失败: " + safeMessage(completionFailure));
            } catch (RuntimeException recoveryFailure) {
                completionFailure.addSuppressed(recoveryFailure);
            }
            metrics.recordAbortedBatch(replayed, failed);
            throw completionFailure;
        }
        metrics.recordCompletedBatch(replayed, failed);
        return new SeckillDlqReplayResultVO(
                claimed.batchId(), requested, replayed, failed);
    }

    private void abortBatch(
            SeckillDlqReplayTransactionService.ClaimedBatch claimed,
            int replayed,
            int failed,
            RuntimeException cause) {
        try {
            transaction.releaseClaimedBatch(
                    claimed.batchId(), "回放状态写入失败，已释放批次: " + safeMessage(cause));
        } catch (RuntimeException releaseFailure) {
            cause.addSuppressed(releaseFailure);
        }
        try {
            transaction.failAudit(
                    claimed.auditId(), claimed.batchId(), replayed, failed,
                    "回放状态写入失败: " + safeMessage(cause));
        } catch (RuntimeException auditFailure) {
            cause.addSuppressed(auditFailure);
        }
    }

    private static String safeMessage(RuntimeException failure) {
        return failure.getMessage() == null
                ? failure.getClass().getSimpleName()
                : failure.getMessage();
    }

    private SeckillOrderMessage decode(byte[] payload) {
        if (payload == null || payload.length == 0) {
            throw new BusinessException(422, "隔离消息体为空，无法回放");
        }
        try {
            return objectMapper.readValue(payload, SeckillOrderMessage.class);
        } catch (Exception ex) {
            throw new BusinessException(422, "隔离消息体格式非法，无法回放");
        }
    }

    private boolean alreadyAppliedOrValidateReplayPreconditions(
            SeckillDlqIsolationMessage isolated,
            SeckillOrderMessage payload) {
        if (!com.foodorder.seckill.mq.SeckillOrderMessageIdentity.isValid(payload)
                || !java.util.Objects.equals(isolated.getSeckillNo(), payload.getSeckillNo())
                || !java.util.Objects.equals(isolated.getActivityId(), payload.getActivityId())) {
            throw new BusinessException(422, "隔离消息身份校验失败，禁止回放");
        }
        requireCompletePayload(payload);
        SeckillOrder existing = persistence.findBySeckillNo(payload.getSeckillNo());
        if (existing != null) {
            if (!Objects.equals(existing.getActivityId(), payload.getActivityId())
                    || !Objects.equals(existing.getUserId(), payload.getUserId())
                    || !Objects.equals(existing.getQuantity(), payload.getQuantity())) {
                throw new BusinessException(409, "秒杀幂等键与已有订单事实冲突");
            }
            if (persistence.isCompleteMaterializedOrder(existing)) return true;
            if (SeckillStatus.ORDER_CANCELLED.equals(existing.getStatus())
                    || !"NONE".equals(existing.getReleaseStatus())
                    || !(SeckillMaterializeStatus.PENDING.equals(existing.getMaterializeStatus())
                    || SeckillMaterializeStatus.FAILED.equals(existing.getMaterializeStatus()))) {
                throw new BusinessException(409, "已有秒杀订单状态不允许继续回放");
            }
            requireQueuedReservation(payload);
            return false;
        }
        var activity = activities.selectById(payload.getActivityId());
        if (activity == null || "CLOSED".equals(activity.getTerminalFenceStatus())
                || activity.getAvailableStock() == null
                || activity.getAvailableStock() < payload.getQuantity()) {
            throw new BusinessException(409, "秒杀数据库库存状态不允许回放");
        }
        requireQueuedReservation(payload);
        return false;
    }

    private void requireQueuedReservation(SeckillOrderMessage payload) {
        String resultStatus = stock.findResultStatus(
                payload.getActivityId(), payload.getSeckillNo());
        if (SeckillStatus.RESULT_FAILED.equals(resultStatus)
                || SeckillStatus.RESULT_CANCELLED.equals(resultStatus)) {
            throw new BusinessException(409, "秒杀预留已失败或取消，禁止回放");
        }
        if (SeckillStatus.RESULT_SUCCESS.equals(resultStatus)) {
            throw new BusinessException(409, "秒杀结果已成功但订单事实不完整，禁止盲目回放");
        }
        if (!SeckillStatus.RESULT_QUEUING.equals(resultStatus)) {
            throw new BusinessException(409, "秒杀预留状态不可确认，禁止回放");
        }
    }

    private static void requireCompletePayload(SeckillOrderMessage message) {
        if (message.getDishId() == null || message.getDishId() <= 0
                || message.getMerchantId() == null || message.getMerchantId() <= 0
                || message.getAddressId() == null || message.getAddressId() <= 0
                || !isTextWithin(message.getContactName(), 50)
                || message.getContactPhone() == null
                || !message.getContactPhone().matches("^1[3-9]\\d{9}$")
                || !isTextWithin(message.getDeliveryAddress(), 255)
                || message.getRemark() != null && message.getRemark().length() > 200
                || !isTextWithin(message.getMerchantName(), 100)
                || !isTextWithin(message.getDishName(), 100)
                || message.getDishImage() != null && message.getDishImage().length() > 500
                || message.getSeckillPrice() == null || message.getSeckillPrice().signum() <= 0
                || message.getAmount() == null || message.getAmount().signum() <= 0
                || message.getOriginalPrice() == null || message.getOriginalPrice().signum() <= 0
                || message.getOriginalPrice().compareTo(message.getSeckillPrice()) < 0
                || message.getAmount().compareTo(message.getSeckillPrice()) != 0) {
            throw new BusinessException(422, "隔离消息业务字段不完整，禁止回放");
        }
    }

    private static boolean isTextWithin(String value, int maxLength) {
        return value != null && !value.isBlank() && value.length() <= maxLength;
    }
}
