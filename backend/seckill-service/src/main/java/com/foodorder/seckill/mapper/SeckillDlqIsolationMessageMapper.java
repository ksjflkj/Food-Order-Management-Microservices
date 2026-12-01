package com.foodorder.seckill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.seckill.entity.SeckillDlqIsolationMessage;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface SeckillDlqIsolationMessageMapper
        extends BaseMapper<SeckillDlqIsolationMessage> {
    int METRICS_QUERY_TIMEOUT_SECONDS = 2;

    @Insert("""
            INSERT INTO seckill_dlq_isolation_message
                (broker_message_id, origin_message_id, origin_topic, seckill_no,
                 activity_id, broker_name, queue_id, queue_offset, reconsume_times,
                 payload, status, replay_batch_id, replay_operator_id, replay_reason,
                 replay_error, store_time, create_time, update_time)
            VALUES
                (#{brokerMessageId}, #{originMessageId}, #{originTopic}, #{seckillNo},
                 #{activityId}, #{brokerName}, #{queueId}, #{queueOffset}, #{reconsumeTimes},
                 #{payload}, #{status}, #{replayBatchId}, #{replayOperatorId}, #{replayReason},
                 #{replayError}, #{storeTime}, #{createTime}, #{updateTime})
            ON DUPLICATE KEY UPDATE broker_message_id = VALUES(broker_message_id)
            """)
    int insertIfAbsent(SeckillDlqIsolationMessage message);

    @Select("""
            SELECT COUNT(*)
            FROM seckill_dlq_isolation_message
            WHERE status = #{status}
            """)
    @Options(timeout = METRICS_QUERY_TIMEOUT_SECONDS)
    Long countByStatus(@Param("status") String status);

    @Select("""
            SELECT MIN(store_time)
            FROM seckill_dlq_isolation_message
            WHERE status = #{status}
            """)
    @Options(timeout = METRICS_QUERY_TIMEOUT_SECONDS)
    LocalDateTime oldestStoreTimeByStatus(@Param("status") String status);

    @Update("""
            UPDATE seckill_dlq_isolation_message
            SET status='REPLAYING', replay_batch_id=#{batchId}, replay_operator_id=#{operatorId},
                replay_reason=#{reason}, replay_error=NULL, update_time=#{now}
            WHERE id=#{id} AND (status IN ('PENDING','REPLAY_FAILED')
                OR (status='REPLAYING' AND update_time <= #{staleBefore}))
            """)
    int claimForReplay(@Param("id") Long id, @Param("batchId") String batchId,
                       @Param("operatorId") Long operatorId, @Param("reason") String reason,
                       @Param("now") LocalDateTime now,
                       @Param("staleBefore") LocalDateTime staleBefore);

    @Update("""
            UPDATE seckill_dlq_isolation_message
            SET status='REPLAYED', replay_error=NULL, update_time=#{now}
            WHERE id=#{id} AND status='REPLAYING' AND replay_batch_id=#{batchId}
            """)
    int markReplayed(@Param("id") Long id, @Param("batchId") String batchId,
                     @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_dlq_isolation_message
            SET status='REPLAY_FAILED', replay_error=#{error}, update_time=#{now}
            WHERE id=#{id} AND status='REPLAYING' AND replay_batch_id=#{batchId}
            """)
    int markReplayFailed(@Param("id") Long id, @Param("batchId") String batchId,
                         @Param("error") String error, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_dlq_isolation_message
            SET status='PENDING', replay_batch_id=NULL, replay_operator_id=NULL,
                replay_reason=NULL, replay_error=#{error}, update_time=#{now}
            WHERE status='REPLAYING' AND replay_batch_id=#{batchId}
            """)
    int releaseReplayBatch(@Param("batchId") String batchId,
                           @Param("error") String error,
                           @Param("now") LocalDateTime now);
}
