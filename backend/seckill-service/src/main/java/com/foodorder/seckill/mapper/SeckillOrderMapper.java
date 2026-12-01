package com.foodorder.seckill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.seckill.entity.SeckillActivity;
import com.foodorder.seckill.entity.SeckillOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface SeckillOrderMapper extends BaseMapper<SeckillOrder> {
    int MATERIALIZATION_STATS_QUERY_TIMEOUT_SECONDS = 2;

    @Select("SELECT COUNT(*) FROM seckill_order WHERE activity_id=#{activityId}")
    long countAcceptedByActivity(@Param("activityId") Long activityId);

    @Select("""
            SELECT * FROM seckill_order
            WHERE release_status='NONE'
              AND ((materialize_status='PENDING'
                    AND (materialize_next_retry_time IS NULL
                         OR materialize_next_retry_time <= #{now}))
                   OR (materialize_status='FAILED'
                       AND materialize_next_retry_time IS NOT NULL
                       AND materialize_next_retry_time <= #{now}))
            ORDER BY COALESCE(materialize_next_retry_time, create_time), id
            LIMIT #{limit}
            """)
    List<SeckillOrder> selectMaterializationCandidates(
            @Param("now") LocalDateTime now, @Param("limit") int limit);

    @Update("""
            UPDATE seckill_order
            SET materialize_next_retry_time=#{leaseUntil}, update_time=#{now}
            WHERE id=#{id} AND materialize_status=#{status}
              AND materialize_status IN ('PENDING','FAILED')
              AND materialize_retry_count=#{retryCount} AND release_status='NONE'
              AND ((materialize_next_retry_time IS NULL AND #{oldNextRetryTime} IS NULL)
                   OR materialize_next_retry_time=#{oldNextRetryTime})
            """)
    int claimMaterialization(
            @Param("id") Long id,
            @Param("status") String status,
            @Param("retryCount") Integer retryCount,
            @Param("oldNextRetryTime") LocalDateTime oldNextRetryTime,
            @Param("leaseUntil") LocalDateTime leaseUntil,
            @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_order
            SET order_id=#{orderId}, order_no=#{orderNo}, expire_time=#{expireTime},
              materialize_status='SUCCESS', materialize_retry_count=0,
              materialize_next_retry_time=NULL, materialize_error=NULL, update_time=#{now}
            WHERE seckill_no=#{seckillNo} AND materialize_status IN ('PENDING','FAILED')
              AND release_status='NONE'
              AND ((order_id IS NULL AND order_no IS NULL AND expire_time IS NULL)
                   OR (order_id=#{orderId} AND order_no=#{orderNo} AND expire_time=#{expireTime}))
            """)
    int markMaterialized(
            @Param("seckillNo") String seckillNo,
            @Param("orderId") Long orderId,
            @Param("orderNo") String orderNo,
            @Param("expireTime") LocalDateTime expireTime,
            @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_order
            SET materialize_status='FAILED', materialize_retry_count=materialize_retry_count+1,
              materialize_next_retry_time=#{nextRetryTime}, materialize_error=#{error},
              update_time=#{now}
            WHERE id=#{id} AND materialize_status IN ('PENDING','FAILED')
              AND materialize_retry_count=#{retryCount} AND release_status='NONE'
              AND materialize_next_retry_time=#{leaseUntil}
            """)
    int markMaterializationRetry(
            @Param("id") Long id,
            @Param("retryCount") Integer retryCount,
            @Param("leaseUntil") LocalDateTime leaseUntil,
            @Param("nextRetryTime") LocalDateTime nextRetryTime,
            @Param("error") String error,
            @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_order
            SET materialize_status='FAILED', materialize_retry_count=materialize_retry_count+1,
              materialize_next_retry_time=NULL, materialize_error=#{error}, update_time=#{now}
            WHERE id=#{id} AND materialize_status IN ('PENDING','FAILED')
              AND materialize_retry_count=#{retryCount} AND release_status='NONE'
              AND materialize_next_retry_time=#{leaseUntil}
            """)
    int markMaterializationBlocked(
            @Param("id") Long id,
            @Param("retryCount") Integer retryCount,
            @Param("leaseUntil") LocalDateTime leaseUntil,
            @Param("error") String error,
            @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_order
            SET materialize_status='FAILED', materialize_retry_count=materialize_retry_count+1,
              materialize_next_retry_time=NULL, materialize_error=#{error},
              release_status='PENDING', release_retry_count=0,
              release_reason='MATERIALIZATION_FAILED', release_mode='PERMANENT',
              release_next_retry_time=#{now}, release_error=NULL, update_time=#{now}
            WHERE id=#{id} AND materialize_status IN ('PENDING','FAILED')
              AND materialize_retry_count=#{retryCount} AND release_status='NONE'
              AND materialize_next_retry_time=#{leaseUntil}
            """)
    int markDeterministicFailure(
            @Param("id") Long id,
            @Param("retryCount") Integer retryCount,
            @Param("leaseUntil") LocalDateTime leaseUntil,
            @Param("error") String error,
            @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_order
            SET release_status='PENDING', release_retry_count=0,
              release_reason=#{reason}, release_mode=#{mode},
              release_next_retry_time=#{now}, release_error=NULL, update_time=#{now}
            WHERE seckill_no=#{seckillNo} AND materialize_status='SUCCESS'
              AND order_id=#{orderId} AND release_status='NONE'
            """)
    int requestRelease(
            @Param("seckillNo") String seckillNo,
            @Param("orderId") Long orderId,
            @Param("reason") String reason,
            @Param("mode") String mode,
            @Param("now") LocalDateTime now);

    @Select("""
            SELECT * FROM seckill_order
            WHERE (release_status='PENDING'
                    AND (release_next_retry_time IS NULL
                         OR release_next_retry_time <= #{now}))
               OR (release_status='FAILED'
                   AND release_next_retry_time IS NOT NULL
                   AND release_next_retry_time <= #{now})
            ORDER BY COALESCE(release_next_retry_time, create_time), id
            LIMIT #{limit}
            """)
    List<SeckillOrder> selectReleaseCandidates(
            @Param("now") LocalDateTime now, @Param("limit") int limit);

    @Update("""
            UPDATE seckill_order
            SET release_next_retry_time=#{leaseUntil}, update_time=#{now}
            WHERE id=#{id} AND release_status=#{status}
              AND release_status IN ('PENDING','FAILED')
              AND release_retry_count=#{retryCount}
              AND ((release_next_retry_time IS NULL AND #{oldNextRetryTime} IS NULL)
                   OR release_next_retry_time=#{oldNextRetryTime})
            """)
    int claimRelease(
            @Param("id") Long id,
            @Param("status") String status,
            @Param("retryCount") Integer retryCount,
            @Param("oldNextRetryTime") LocalDateTime oldNextRetryTime,
            @Param("leaseUntil") LocalDateTime leaseUntil,
            @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_order
            SET status='CANCELLED', release_status='SUCCESS', release_retry_count=0,
              release_mode=#{mode}, release_next_retry_time=NULL,
              release_error=NULL, update_time=#{now}
            WHERE id=#{id} AND release_status IN ('PENDING','FAILED')
              AND release_retry_count=#{retryCount}
              AND release_next_retry_time=#{leaseUntil}
            """)
    int markReleaseSuccess(
            @Param("id") Long id,
            @Param("retryCount") Integer retryCount,
            @Param("leaseUntil") LocalDateTime leaseUntil,
            @Param("mode") String mode,
            @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_order
            SET release_status='FAILED', release_retry_count=release_retry_count+1,
              release_next_retry_time=#{nextRetryTime}, release_error=#{error},
              update_time=#{now}
            WHERE id=#{id} AND release_status IN ('PENDING','FAILED')
              AND release_retry_count=#{retryCount}
              AND release_next_retry_time=#{leaseUntil}
            """)
    int markReleaseRetry(
            @Param("id") Long id,
            @Param("retryCount") Integer retryCount,
            @Param("leaseUntil") LocalDateTime leaseUntil,
            @Param("nextRetryTime") LocalDateTime nextRetryTime,
            @Param("error") String error,
            @Param("now") LocalDateTime now);

    @Select({
            "<script>",
            "SELECT grouped.activity_id AS id,",
            " SUM(CASE WHEN grouped.materialize_status='PENDING' THEN 1 ELSE 0 END)",
            "   AS pending_materialization_count,",
            " SUM(CASE WHEN grouped.materialize_status='FAILED' THEN 1 ELSE 0 END)",
            "   AS failed_materialization_count,",
            " (SELECT latest.materialize_error FROM seckill_order latest",
            "   WHERE latest.activity_id=grouped.activity_id",
            "     AND latest.materialize_error IS NOT NULL",
            "   ORDER BY latest.update_time DESC, latest.id DESC LIMIT 1)",
            "   AS latest_materialization_error",
            "FROM seckill_order grouped WHERE grouped.activity_id IN",
            "<foreach collection='activityIds' item='activityId' open='(' separator=',' close=')'>",
            "#{activityId}",
            "</foreach>",
            "GROUP BY grouped.activity_id",
            "</script>"
    })
    @Options(timeout = MATERIALIZATION_STATS_QUERY_TIMEOUT_SECONDS)
    List<SeckillActivity> selectMaterializationStats(
            @Param("activityIds") List<Long> activityIds);
}
