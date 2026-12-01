package com.foodorder.seckill.service;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.seckill.constant.SeckillAuditAction;
import com.foodorder.seckill.constant.SeckillStatus;
import com.foodorder.seckill.entity.*;
import com.foodorder.seckill.mapper.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Set;

@Service
public class SeckillTerminationIntentTransactionService {
    private static final Set<String> ALLOWED = Set.of("APPROVED", "READY", "RUNNING");
    private final SeckillActivityMapper activities;
    private final SeckillTerminationIntentMapper intents;
    private final SeckillActivityAuditMapper audits;
    private final Clock clock;
    public SeckillTerminationIntentTransactionService(SeckillActivityMapper activities,
            SeckillTerminationIntentMapper intents, SeckillActivityAuditMapper audits, Clock clock) {
        this.activities=activities; this.intents=intents; this.audits=audits; this.clock=clock;
    }

    @Transactional(propagation=Propagation.REQUIRES_NEW, rollbackFor=Exception.class)
    public SeckillTerminationIntent create(Long activityId, Integer version, Long operatorId, String reason) {
        SeckillTerminationIntent existing = intents.selectByKey(activityId, version);
        if (existing != null) {
            if (!java.util.Objects.equals(existing.getOperatorId(), operatorId)
                    || !java.util.Objects.equals(existing.getReason(), reason)) conflict();
            return existing;
        }
        SeckillActivity activity = activities.selectByIdForUpdate(activityId);
        if (activity == null) throw new BusinessException("活动不存在");
        if ("PROCESSING".equals(activity.getStockReservationStatus())) conflict();
        boolean already = SeckillStatus.ACTIVITY_TERMINATED.equals(activity.getStatus())
                && Integer.valueOf(version + 1).equals(activity.getVersion())
                && java.util.Objects.equals(activity.getReviewerId(), operatorId)
                && java.util.Objects.equals(activity.getReviewReason(), reason);
        if (!already && (!ALLOWED.contains(activity.getStatus()) || !java.util.Objects.equals(version, activity.getVersion()))) conflict();
        LocalDateTime now=LocalDateTime.now(clock);
        SeckillTerminationIntent intent=new SeckillTerminationIntent();
        intent.setActivityId(activityId); intent.setRequestVersion(version); intent.setOperatorId(operatorId);
        intent.setReason(reason); intent.setStatus(already?"DONE":"PENDING"); intent.setCreateTime(now); intent.setUpdateTime(now);
        try {
            intents.insert(intent);
            return intent;
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            SeckillTerminationIntent duplicate = intents.selectByKey(activityId, version);
            if (duplicate != null && java.util.Objects.equals(duplicate.getOperatorId(), operatorId)
                    && java.util.Objects.equals(duplicate.getReason(), reason)) return duplicate;
            conflict();
            throw ex;
        }
    }

    @Transactional(propagation=Propagation.REQUIRES_NEW, rollbackFor=Exception.class)
    public String finalizeIntent(Long intentId) {
        SeckillTerminationIntent intent=intents.selectByIdForUpdate(intentId);
        if (intent==null || "DONE".equals(intent.getStatus())) return "DONE";
        if (!"PENDING".equals(intent.getStatus())) return intent.getStatus();
        SeckillActivity activity=activities.selectByIdForUpdate(intent.getActivityId());
        if (activity==null || !ALLOWED.contains(activity.getStatus())) {
            return "INVALID";
        }
        if ("PROCESSING".equals(activity.getStockReservationStatus())) {
            return "INVALID";
        }
        LocalDateTime now=LocalDateTime.now(clock); String from=activity.getStatus();
        if (activities.terminate(activity.getId(),activity.getVersion(),intent.getOperatorId(),now,intent.getReason())!=1) return "CONFLICT";
        SeckillActivityAudit audit=new SeckillActivityAudit(); audit.setActivityId(activity.getId()); audit.setAction(SeckillAuditAction.TERMINATE);
        audit.setFromStatus(from); audit.setToStatus(SeckillStatus.ACTIVITY_TERMINATED); audit.setOperatorId(intent.getOperatorId());
        audit.setOperatorRole("ADMIN"); audit.setReason(intent.getReason()); audit.setCreateTime(now);
        if(audits.insert(audit)!=1) throw new IllegalStateException("Termination audit insert failed");
        if(intents.finish(intentId,"DONE",null,now)!=1) throw new IllegalStateException("Termination intent completion failed");
        return "DONE";
    }

    @Transactional(propagation=Propagation.REQUIRES_NEW, rollbackFor=Exception.class)
    public void fail(Long id,String error){intents.finish(id,"FAILED",error,LocalDateTime.now(clock));}
    private static void conflict(){throw new BusinessException(409,"活动状态已变化，请刷新后重试");}
}
