package com.foodorder.seckill.service;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.seckill.config.SeckillDlqReplayProperties;
import com.foodorder.seckill.entity.SeckillDlqIsolationMessage;
import com.foodorder.seckill.entity.SeckillDlqReplayAudit;
import com.foodorder.seckill.mapper.SeckillDlqIsolationMessageMapper;
import com.foodorder.seckill.mapper.SeckillDlqReplayAuditMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class SeckillDlqReplayTransactionService {
    public record ClaimedBatch(
            Long auditId,
            String batchId,
            List<SeckillDlqIsolationMessage> messages) {
    }

    private final SeckillDlqIsolationMessageMapper messages;
    private final SeckillDlqReplayAuditMapper audits;
    private final SeckillDlqReplayProperties properties;
    private final Clock clock;

    public SeckillDlqReplayTransactionService(
            SeckillDlqIsolationMessageMapper messages,
            SeckillDlqReplayAuditMapper audits,
            SeckillDlqReplayProperties properties,
            Clock clock) {
        this.messages = messages;
        this.audits = audits;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(rollbackFor = Exception.class)
    public ClaimedBatch claim(
            List<Long> messageIds,
            String ticketNo,
            Long operatorId,
            String reason) {
        List<SeckillDlqIsolationMessage> candidates = new ArrayList<>(
                messages.selectBatchIds(messageIds));
        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        LocalDateTime staleBefore = now.minus(properties.claimTimeout());
        Set<Long> foundIds = candidates.stream()
                .map(SeckillDlqIsolationMessage::getId)
                .collect(Collectors.toSet());
        if (foundIds.size() != messageIds.size()
                || candidates.stream().anyMatch(message ->
                    !claimable(message, staleBefore))) {
            throw new BusinessException(409,
                    "回放消息必须全部存在且处于 PENDING、REPLAY_FAILED 或已超时的 REPLAYING 状态");
        }

        candidates.sort(Comparator
                .comparing(SeckillDlqIsolationMessage::getStoreTime)
                .thenComparing(SeckillDlqIsolationMessage::getId));
        String batchId = UUID.randomUUID().toString();

        SeckillDlqReplayAudit audit = new SeckillDlqReplayAudit();
        audit.setBatchId(batchId);
        audit.setTicketNo(ticketNo);
        audit.setOperatorId(operatorId);
        audit.setReason(reason);
        audit.setRequestedCount(candidates.size());
        audit.setReplayedCount(0);
        audit.setFailedCount(0);
        audit.setStatus("PROCESSING");
        audit.setCreateTime(now);
        audit.setUpdateTime(now);
        if (audits.insert(audit) != 1 || audit.getId() == null) {
            throw new IllegalStateException("二级死信回放审计单创建失败");
        }

        candidates.stream()
                .filter(message -> "REPLAYING".equals(message.getStatus()))
                .map(SeckillDlqIsolationMessage::getReplayBatchId)
                .filter(batch -> batch != null && !batch.isBlank())
                .distinct()
                .forEach(abandonedBatch -> audits.markAbandoned(
                        abandonedBatch, "回放处理超时，已由新批次接管", now));

        for (SeckillDlqIsolationMessage candidate : candidates) {
            if (messages.claimForReplay(
                    candidate.getId(), batchId, operatorId, reason, now, staleBefore) != 1) {
                throw new BusinessException(409, "回放消息状态已变化，请刷新后重试");
            }
            candidate.setStatus("REPLAYING");
            candidate.setReplayBatchId(batchId);
            candidate.setReplayOperatorId(operatorId);
            candidate.setReplayReason(reason);
        }
        return new ClaimedBatch(audit.getId(), batchId, List.copyOf(candidates));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void markReplayed(Long messageId, String batchId) {
        if (messages.markReplayed(
                messageId, batchId, LocalDateTime.now(clock).withNano(0)) != 1) {
            throw new IllegalStateException("二级死信回放成功状态写入失败");
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void markFailed(Long messageId, String batchId, String error) {
        if (messages.markReplayFailed(
                messageId, batchId, sanitize(error),
                LocalDateTime.now(clock).withNano(0)) != 1) {
            throw new IllegalStateException("二级死信回放失败状态写入失败");
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void completeAudit(
            Long auditId,
            String batchId,
            int replayedCount,
            int failedCount,
            String error) {
        String status = failedCount == 0
                ? "COMPLETED"
                : replayedCount == 0 ? "FAILED" : "PARTIAL_FAILED";
        if (audits.complete(
                auditId, batchId, replayedCount, failedCount, status,
                error == null ? null : sanitize(error),
                LocalDateTime.now(clock).withNano(0)) != 1) {
            throw new IllegalStateException("二级死信回放审计单完成状态写入失败");
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void releaseClaimedBatch(String batchId, String error) {
        messages.releaseReplayBatch(
                batchId, sanitize(error), LocalDateTime.now(clock).withNano(0));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void failAudit(
            Long auditId,
            String batchId,
            int replayedCount,
            int failedCount,
            String error) {
        if (audits.failCompletion(
                auditId, batchId, replayedCount, failedCount, sanitize(error),
                LocalDateTime.now(clock).withNano(0)) != 1) {
            throw new IllegalStateException("二级死信回放审计单失败状态写入失败");
        }
    }

    private static boolean claimable(
            SeckillDlqIsolationMessage message,
            LocalDateTime staleBefore) {
        if ("PENDING".equals(message.getStatus())
                || "REPLAY_FAILED".equals(message.getStatus())) return true;
        return "REPLAYING".equals(message.getStatus())
                && message.getUpdateTime() != null
                && !message.getUpdateTime().isAfter(staleBefore);
    }

    private static String sanitize(String error) {
        String value = error == null || error.isBlank()
                ? "回放失败"
                : error.replaceAll("[\\p{Cntrl}\\r\\n\\t]+", " ").trim();
        return value.length() <= 500 ? value : value.substring(0, 500);
    }
}
