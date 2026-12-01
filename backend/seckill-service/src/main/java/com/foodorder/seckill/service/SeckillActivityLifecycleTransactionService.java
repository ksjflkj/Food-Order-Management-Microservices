package com.foodorder.seckill.service;

import com.foodorder.seckill.constant.SeckillAuditAction;
import com.foodorder.seckill.constant.SeckillStatus;
import com.foodorder.seckill.entity.SeckillActivityAudit;
import com.foodorder.seckill.mapper.SeckillActivityAuditMapper;
import com.foodorder.seckill.mapper.SeckillActivityMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class SeckillActivityLifecycleTransactionService {
    public enum MutationResult { CHANGED, CONFLICT }

    private final SeckillActivityMapper activityMapper;
    private final SeckillActivityAuditMapper auditMapper;

    public SeckillActivityLifecycleTransactionService(SeckillActivityMapper activityMapper,
                                                       SeckillActivityAuditMapper auditMapper) {
        this.activityMapper = activityMapper;
        this.auditMapper = auditMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public MutationResult markWarmupSuccessAndAudit(Long id, Integer version, LocalDateTime now) {
        return mutate(activityMapper.markWarmupSuccess(id, version, now), id,
                SeckillAuditAction.WARMUP_SUCCESS, SeckillStatus.ACTIVITY_APPROVED,
                SeckillStatus.ACTIVITY_READY, null, now);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public MutationResult markWarmupFailedAndAudit(
            Long id, Integer version, String error, LocalDateTime now, int maxAttempts) {
        return mutate(activityMapper.markWarmupFailed(id, version, error, now, maxAttempts), id,
                SeckillAuditAction.WARMUP_FAILED, SeckillStatus.ACTIVITY_APPROVED,
                SeckillStatus.ACTIVITY_APPROVED, error, now);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public MutationResult startAndAudit(Long id, Integer version, LocalDateTime now) {
        return mutate(activityMapper.startIfReady(id, version, now), id, SeckillAuditAction.START,
                SeckillStatus.ACTIVITY_READY, SeckillStatus.ACTIVITY_RUNNING, null, now);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public MutationResult endAndAudit(Long id, Integer version, LocalDateTime now) {
        return mutate(activityMapper.endIfRunning(id, version, now), id, SeckillAuditAction.END,
                SeckillStatus.ACTIVITY_RUNNING, SeckillStatus.ACTIVITY_ENDED, null, now);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public MutationResult terminateRunningOnCacheLoss(Long id, Integer version, LocalDateTime now) {
        return mutate(activityMapper.terminateRunningOnCacheLoss(id, version, now), id,
                SeckillAuditAction.TERMINATE, SeckillStatus.ACTIVITY_RUNNING,
                SeckillStatus.ACTIVITY_TERMINATED, "Redis库存丢失，系统终止活动", now);
    }

    private MutationResult mutate(int changed, Long id, String action, String from, String to,
                                  String reason, LocalDateTime now) {
        if (changed == 0) return MutationResult.CONFLICT;
        SeckillActivityAudit audit = new SeckillActivityAudit();
        audit.setActivityId(id);
        audit.setAction(action);
        audit.setFromStatus(from);
        audit.setToStatus(to);
        audit.setOperatorId(null);
        audit.setOperatorRole("SYSTEM");
        audit.setReason(reason);
        audit.setCreateTime(now);
        if (auditMapper.insert(audit) != 1) {
            throw new IllegalStateException("Lifecycle audit insert did not affect one row");
        }
        return MutationResult.CHANGED;
    }
}
