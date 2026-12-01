package com.foodorder.seckill.service;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.seckill.config.SeckillProperties;
import com.foodorder.seckill.entity.*;
import com.foodorder.seckill.mapper.*;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.*;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class SeckillTerminationIntentProcessor {
    private final SeckillTerminationIntentMapper intents; private final SeckillActivityMapper activities;
    private final SeckillActivityCacheService cache; private final SeckillTerminationIntentTransactionService transactions;
    private final SeckillProperties properties;
    public SeckillTerminationIntentProcessor(SeckillTerminationIntentMapper intents,SeckillActivityMapper activities,
            SeckillActivityCacheService cache,SeckillTerminationIntentTransactionService transactions,SeckillProperties properties){
        this.intents=intents;this.activities=activities;this.cache=cache;this.transactions=transactions;this.properties=properties;}
    public void processPendingBatch(){java.util.List<SeckillTerminationIntent> pending=intents.selectPending(properties.scheduleBatchSize());if(pending!=null)for(SeckillTerminationIntent i:pending)processQuietly(i);}
    public void processNow(SeckillTerminationIntent intent){
        try{
            if("DONE".equals(intent.getStatus())) { cache.forceStatus(intent.getActivityId(),"TERMINATED"); return; }
            cache.forceStatus(intent.getActivityId(),"TERMINATED");
            String result=transactions.finalizeIntent(intent.getId());
            if("DONE".equals(result)) cache.forceStatus(intent.getActivityId(),"TERMINATED");
            if("INVALID".equals(result)){reconcile(intent.getActivityId());transactions.fail(intent.getId(),"活动状态不可终止");throw new BusinessException(409,"活动状态已变化，请刷新后重试");}
            if("CONFLICT".equals(result)){reconcile(intent.getActivityId());throw new BusinessException(503,"终止处理中，请稍后重试");}
        }catch(BusinessException ex){throw ex;}catch(RuntimeException ex){
            log.error("Termination intent processing failed intentId={} activityId={}",intent.getId(),intent.getActivityId(),ex);
            throw new BusinessException(503,"终止处理中，请稍后重试");
        }
    }
    private void processQuietly(SeckillTerminationIntent intent){try{processNow(intent);}catch(RuntimeException ex){log.warn("Pending termination retry failed intentId={}",intent.getId(),ex);}}
    private void reconcile(Long id){SeckillActivity latest=activities.selectById(id);if(latest!=null)cache.restoreStatus(id,latest.getStatus());}
}
