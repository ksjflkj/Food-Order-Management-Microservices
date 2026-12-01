package com.foodorder.seckill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.seckill.entity.SeckillDlqReplayAudit;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface SeckillDlqReplayAuditMapper extends BaseMapper<SeckillDlqReplayAudit> {
    @Update("""
            UPDATE seckill_dlq_replay_audit
            SET replayed_count=#{replayedCount}, failed_count=#{failedCount}, status=#{status},
                error=#{error}, finish_time=#{now}, update_time=#{now}
            WHERE id=#{id} AND batch_id=#{batchId} AND status='PROCESSING'
            """)
    int complete(@Param("id") Long id, @Param("batchId") String batchId,
                 @Param("replayedCount") int replayedCount,
                 @Param("failedCount") int failedCount,
                 @Param("status") String status, @Param("error") String error,
                 @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_dlq_replay_audit
            SET status='FAILED', error=#{error}, finish_time=#{now}, update_time=#{now}
            WHERE batch_id=#{batchId} AND status='PROCESSING'
            """)
    int markAbandoned(@Param("batchId") String batchId,
                      @Param("error") String error,
                      @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_dlq_replay_audit
            SET replayed_count=#{replayedCount}, failed_count=#{failedCount}, status='FAILED',
                error=#{error}, finish_time=#{now}, update_time=#{now}
            WHERE id=#{id} AND batch_id=#{batchId} AND status='PROCESSING'
            """)
    int failCompletion(@Param("id") Long id, @Param("batchId") String batchId,
                       @Param("replayedCount") int replayedCount,
                       @Param("failedCount") int failedCount,
                       @Param("error") String error,
                       @Param("now") LocalDateTime now);
}
