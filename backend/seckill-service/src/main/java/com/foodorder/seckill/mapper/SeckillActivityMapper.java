package com.foodorder.seckill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.seckill.entity.SeckillActivity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface SeckillActivityMapper extends BaseMapper<SeckillActivity> {
    int USER_VISIBLE_QUERY_TIMEOUT_SECONDS = 2;
    int ADMIN_ASSISTANT_QUERY_TIMEOUT_SECONDS = 2;

    @Select("""
            SELECT COUNT(*) FROM seckill_activity
            WHERE status = 'PENDING_REVIEW'
            """)
    @Options(timeout = ADMIN_ASSISTANT_QUERY_TIMEOUT_SECONDS)
    long countAdminAssistantPendingReview();

    @Select("""
            SELECT COUNT(*) FROM seckill_activity
            WHERE warmup_status IN ('FAILED', 'MANUAL_REQUIRED')
               OR stock_reservation_status = 'FAILED'
            """)
    @Options(timeout = ADMIN_ASSISTANT_QUERY_TIMEOUT_SECONDS)
    long countAdminAssistantOperationalAlerts();

    @Select("""
            SELECT id, merchant_id, title, status, start_time, warmup_status, stock_reservation_status
            FROM seckill_activity
            WHERE status = 'PENDING_REVIEW'
               OR warmup_status IN ('FAILED', 'MANUAL_REQUIRED')
               OR stock_reservation_status = 'FAILED'
            ORDER BY CASE
                WHEN status = 'PENDING_REVIEW' THEN 0
                WHEN warmup_status = 'MANUAL_REQUIRED' THEN 1
                WHEN warmup_status = 'FAILED' THEN 2
                ELSE 3
            END,
            COALESCE(submit_time, update_time, create_time) ASC,
            id DESC
            LIMIT #{limit}
            """)
    @Options(timeout = ADMIN_ASSISTANT_QUERY_TIMEOUT_SECONDS)
    List<SeckillActivity> selectAdminAssistantReviewQueue(@Param("limit") int limit);

    @Select("""
            SELECT * FROM seckill_activity
            WHERE status='APPROVED' AND stock_reservation_status='SUCCESS'
              AND (warmup_status='PENDING'
                   OR (warmup_status='FAILED'
                       AND warmup_retry_count < #{maxAttempts}
                       AND TIMESTAMPDIFF(SECOND, update_time, #{now}) >=
                           LEAST(#{retryMaxSeconds},
                                 #{retryBaseSeconds} * POW(2, GREATEST(warmup_retry_count - 1, 0)))))
            ORDER BY CASE WHEN warmup_status='PENDING' THEN 0 ELSE 1 END, update_time, id
            LIMIT #{limit}
            """)
    List<SeckillActivity> selectWarmupCandidates(
            @Param("now") LocalDateTime now,
            @Param("limit") int limit,
            @Param("maxAttempts") int maxAttempts,
            @Param("retryBaseSeconds") long retryBaseSeconds,
            @Param("retryMaxSeconds") long retryMaxSeconds);

    @Select("""
            SELECT * FROM seckill_activity
            WHERE terminal_fence_status='OPEN' AND status='APPROVED' AND (
              (stock_reservation_status='PENDING'
                AND stock_reservation_retry_count < #{maxAttempts}
                AND (stock_reservation_next_retry_time IS NULL
                     OR stock_reservation_next_retry_time <= #{now}))
              OR (stock_reservation_status='FAILED'
                AND stock_reservation_retry_count < #{maxAttempts}
                AND stock_reservation_next_retry_time IS NOT NULL
                AND stock_reservation_next_retry_time <= #{now})
              OR (stock_reservation_status='PROCESSING'
                AND (stock_reservation_claim_until IS NULL
                     OR stock_reservation_claim_until <= #{now}))
            )
            ORDER BY CASE stock_reservation_status
                       WHEN 'PENDING' THEN 0 WHEN 'FAILED' THEN 1 ELSE 2 END,
              COALESCE(stock_reservation_next_retry_time, stock_reservation_claim_until, update_time), id
            LIMIT #{limit}
            """)
    List<SeckillActivity> selectStockReservationCandidates(
            @Param("now") LocalDateTime now, @Param("limit") int limit,
            @Param("maxAttempts") int maxAttempts);

    @Select("""
            SELECT * FROM seckill_activity
            WHERE status IN ('ENDED','TERMINATED')
              AND stock_reservation_status='SUCCESS'
              AND terminal_fence_status IN ('OPEN','CLOSED')
            ORDER BY CASE WHEN id > #{afterId} THEN 0 ELSE 1 END, id
            LIMIT #{limit}
            """)
    List<SeckillActivity> selectStockReleaseCandidates(
            @Param("afterId") long afterId, @Param("limit") int limit);

    @Select("""
            SELECT COUNT(*) FROM seckill_activity_audit
            WHERE activity_id=#{activityId} AND action='START' AND to_status='RUNNING'
            """)
    long countSuccessfulStarts(@Param("activityId") Long activityId);

    @Select("""
            SELECT * FROM seckill_activity WHERE status='READY' AND start_time <= #{now}
            ORDER BY start_time, id LIMIT #{limit}
            """)
    List<SeckillActivity> selectStartCandidates(@Param("now") LocalDateTime now, @Param("limit") int limit);

    @Select("""
            SELECT * FROM seckill_activity WHERE status='RUNNING' AND end_time <= #{now}
            ORDER BY end_time, id LIMIT #{limit}
            """)
    List<SeckillActivity> selectEndCandidates(@Param("now") LocalDateTime now, @Param("limit") int limit);

    @Select("""
            SELECT * FROM seckill_activity WHERE status='RUNNING'
            ORDER BY update_time, id LIMIT #{limit}
            """)
    List<SeckillActivity> selectRunningCacheCandidates(@Param("limit") int limit);

    @Update("""
            UPDATE seckill_activity SET update_time=#{now}
            WHERE id=#{id} AND status=#{status} AND version=#{version}
            """)
    int touchLifecycleScan(@Param("id") Long id, @Param("status") String status,
                           @Param("version") Integer version, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_activity SET status='READY', warmup_status='SUCCESS', warmed_up=1,
              warmup_error=NULL, version=version+1, update_time=#{now}
            WHERE id=#{id} AND status='APPROVED' AND stock_reservation_status='SUCCESS'
              AND version=#{version}
            """)
    int markWarmupSuccess(@Param("id") Long id, @Param("version") Integer version,
                          @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_activity SET
              warmup_status=CASE
                WHEN warmup_retry_count + 1 >= #{maxAttempts} THEN 'MANUAL_REQUIRED'
                ELSE 'FAILED'
              END,
              warmup_retry_count=warmup_retry_count+1,
              warmup_error=#{error}, version=version+1, update_time=#{now}
            WHERE id=#{id} AND status='APPROVED' AND stock_reservation_status='SUCCESS'
              AND version=#{version}
            """)
    int markWarmupFailed(@Param("id") Long id, @Param("version") Integer version,
                         @Param("error") String error, @Param("now") LocalDateTime now,
                         @Param("maxAttempts") int maxAttempts);

    @Update("""
            UPDATE seckill_activity SET status='RUNNING', version=version+1, update_time=#{now}
            WHERE id=#{id} AND status='READY' AND version=#{version}
            """)
    int startIfReady(@Param("id") Long id, @Param("version") Integer version,
                     @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_activity SET status='ENDED', version=version+1, update_time=#{now}
            WHERE id=#{id} AND status='RUNNING' AND version=#{version}
            """)
    int endIfRunning(@Param("id") Long id, @Param("version") Integer version,
                     @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_activity SET status='TERMINATED', version=version+1, update_time=#{now}
            WHERE id=#{id} AND status='RUNNING' AND version=#{version}
            """)
    int terminateRunningOnCacheLoss(@Param("id") Long id, @Param("version") Integer version,
                                    @Param("now") LocalDateTime now);

    @Select("SELECT * FROM seckill_activity WHERE id=#{id} FOR UPDATE")
    SeckillActivity selectByIdForUpdate(@Param("id") Long id);

    @Update("""
            UPDATE seckill_activity SET stock_reservation_status='PROCESSING',
              stock_reservation_claim_token=#{claimToken},
              stock_reservation_claim_until=#{claimUntil},
              stock_reservation_next_retry_time=NULL, version=version+1, update_time=#{now}
            WHERE id=#{id} AND status='APPROVED' AND terminal_fence_status='OPEN'
              AND version=#{version} AND (
                (stock_reservation_status='PENDING'
                  AND stock_reservation_retry_count < #{maxAttempts}
                  AND (stock_reservation_next_retry_time IS NULL
                       OR stock_reservation_next_retry_time <= #{now}))
                OR (stock_reservation_status='FAILED'
                  AND stock_reservation_retry_count < #{maxAttempts}
                  AND stock_reservation_next_retry_time IS NOT NULL
                  AND stock_reservation_next_retry_time <= #{now})
                OR (stock_reservation_status='PROCESSING'
                  AND (stock_reservation_claim_until IS NULL
                       OR stock_reservation_claim_until <= #{now}))
              )
            """)
    int claimStockReservation(
            @Param("id") Long id,
            @Param("version") Integer version,
            @Param("claimToken") String claimToken,
            @Param("claimUntil") LocalDateTime claimUntil,
            @Param("now") LocalDateTime now,
            @Param("maxAttempts") int maxAttempts);

    @Update("""
            UPDATE seckill_activity
            SET terminal_fence_status='CLOSED', terminal_fence_time=#{now},
              available_stock=#{quantity}, version=version+1, update_time=#{now}
            WHERE id=#{id} AND status IN ('ENDED','TERMINATED')
              AND stock_reservation_status='SUCCESS' AND terminal_fence_status='OPEN'
            """)
    int closeTerminalFence(@Param("id") Long id, @Param("quantity") Integer quantity,
                           @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_activity
            SET stock_reservation_status='RELEASED', stock_released_quantity=#{quantity},
              version=version+1, update_time=#{now}
            WHERE id=#{id} AND status IN ('ENDED','TERMINATED')
              AND stock_reservation_status='SUCCESS' AND terminal_fence_status='CLOSED'
              AND available_stock=#{quantity}
            """)
    int markStockReleased(@Param("id") Long id, @Param("quantity") Integer quantity,
                          @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_activity SET
              merchant_name_snapshot=#{snapshot.merchantNameSnapshot},
              dish_name_snapshot=#{snapshot.dishNameSnapshot},
              dish_image_snapshot=#{snapshot.dishImageSnapshot},
              original_price_snapshot=#{snapshot.originalPriceSnapshot},
              stock_reservation_no=#{reservationNo}, stock_reservation_status='SUCCESS',
              stock_reservation_claim_token=NULL, stock_reservation_claim_until=NULL,
              stock_reservation_next_retry_time=NULL, stock_reservation_error=NULL,
              stock_reserved_quantity=#{snapshot.totalStock}, stock_released_quantity=0,
              warmed_up=0, warmup_status='PENDING', warmup_error=NULL,
              version=version+1, update_time=#{now}
            WHERE id=#{id} AND status='APPROVED'
              AND terminal_fence_status='OPEN'
              AND stock_reservation_status='PROCESSING'
              AND stock_reservation_claim_token=#{claimToken} AND version=#{version}
            """)
    int markStockReservationSuccess(
            @Param("id") Long id,
            @Param("version") Integer version,
            @Param("claimToken") String claimToken,
            @Param("reservationNo") String reservationNo,
            @Param("snapshot") SeckillActivity snapshot,
            @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_activity SET stock_reservation_status='FAILED',
              stock_reservation_retry_count=stock_reservation_retry_count+1,
              stock_reservation_claim_token=NULL, stock_reservation_claim_until=NULL,
              stock_reservation_next_retry_time=#{nextRetryTime}, stock_reservation_error=#{error},
              version=version+1, update_time=#{now}
            WHERE id=#{id} AND status='APPROVED' AND terminal_fence_status='OPEN'
              AND stock_reservation_status='PROCESSING'
              AND stock_reservation_claim_token=#{claimToken} AND version=#{version}
            """)
    int markStockReservationFailed(
            @Param("id") Long id,
            @Param("version") Integer version,
            @Param("claimToken") String claimToken,
            @Param("error") String error,
            @Param("nextRetryTime") LocalDateTime nextRetryTime,
            @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_activity SET stock_reservation_error=#{error}, update_time=#{now}
            WHERE id=#{id} AND status='APPROVED' AND terminal_fence_status='OPEN'
              AND stock_reservation_status='PROCESSING'
              AND stock_reservation_claim_token=#{claimToken} AND version=#{version}
            """)
    int recordStockReservationUnknown(
            @Param("id") Long id,
            @Param("version") Integer version,
            @Param("claimToken") String claimToken,
            @Param("error") String error,
            @Param("now") LocalDateTime now);

    @Select("""
            SELECT * FROM seckill_activity
            WHERE status IN ('READY','RUNNING')
              AND end_time > #{now}
              AND (#{merchantName} IS NULL OR LOCATE(#{merchantName}, merchant_name_snapshot) > 0)
            ORDER BY start_time ASC, id DESC
            LIMIT #{limit}
            """)
    @Options(timeout = USER_VISIBLE_QUERY_TIMEOUT_SECONDS)
    java.util.List<SeckillActivity> selectUserVisibleActivities(
            @Param("merchantName") String merchantName,
            @Param("now") LocalDateTime now,
            @Param("limit") int limit);

    @Select("SELECT id FROM seckill_activity WHERE dish_id=#{dishId} ORDER BY id FOR UPDATE")
    java.util.List<Long> lockByDishId(@Param("dishId") Long dishId);

    /**
     * DB 兜底扣减：与 Redis 预扣对账。条件 available_stock >= quantity 靠行锁防止落库阶段超卖，
     * Redis 已是第一道防线，这里是最终一致性的兜底。
     */
    @Update("""
            UPDATE seckill_activity
            SET available_stock = available_stock - #{quantity}
            WHERE id = #{activityId}
              AND terminal_fence_status = 'OPEN'
              AND available_stock >= #{quantity}
            """)
    int deductStockIfEnough(@Param("activityId") Long activityId, @Param("quantity") Integer quantity);

    @Update("""
            UPDATE seckill_activity
            SET available_stock = available_stock + #{quantity}, update_time = #{now}
            WHERE id = #{activityId}
              AND status = 'RUNNING'
              AND end_time > #{now}
              AND terminal_fence_status = 'OPEN'
              AND stock_reservation_status = 'SUCCESS'
              AND available_stock + #{quantity} <= total_stock
            """)
    int restoreStockForCancellation(
            @Param("activityId") Long activityId,
            @Param("quantity") Integer quantity,
            @Param("now") LocalDateTime now);

    @Select("""
            SELECT COUNT(*)
            FROM seckill_activity
            WHERE dish_id = #{dishId}
              AND status IN ('PENDING_REVIEW', 'APPROVED', 'READY', 'RUNNING')
              AND start_time < #{endTime}
              AND end_time > #{startTime}
              AND (#{excludeActivityId} IS NULL OR id <> #{excludeActivityId})
            """)
    long countOverlappingActivities(
            @Param("dishId") Long dishId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("excludeActivityId") Long excludeActivityId
    );

    @Update("""
            UPDATE seckill_activity SET dish_id=#{dishId}, title=#{title}, seckill_price=#{seckillPrice},
              total_stock=#{totalStock}, available_stock=#{totalStock}, start_time=#{startTime}, end_time=#{endTime},
              version=version+1, update_time=#{now}
            WHERE id=#{id} AND merchant_id=#{merchantId} AND status IN ('DRAFT','REJECTED') AND version=#{version}
            """)
    int updateEditable(@Param("id") Long id, @Param("merchantId") Long merchantId,
                       @Param("dishId") Long dishId, @Param("title") String title,
                       @Param("seckillPrice") BigDecimal seckillPrice, @Param("totalStock") Integer totalStock,
                       @Param("startTime") LocalDateTime startTime, @Param("endTime") LocalDateTime endTime,
                       @Param("version") Integer version, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_activity SET status='PENDING_REVIEW', submit_time=#{now}, reviewer_id=NULL, warmed_up=0,
              review_time=NULL, review_reason=NULL, warmup_status='PENDING', warmup_retry_count=0,
              warmup_error=NULL, merchant_name_snapshot=NULL, dish_name_snapshot=NULL,
              dish_image_snapshot=NULL, original_price_snapshot=NULL, stock_reservation_no=NULL,
              stock_reservation_status='PENDING', stock_reservation_retry_count=0,
              stock_reservation_claim_token=NULL, stock_reservation_claim_until=NULL,
              stock_reservation_next_retry_time=NULL, stock_reservation_error=NULL,
              stock_reserved_quantity=0, stock_released_quantity=0,
              terminal_fence_status='OPEN', terminal_fence_time=NULL,
              version=version+1, update_time=#{now}
            WHERE id=#{id} AND status IN ('DRAFT','REJECTED') AND version=#{version}
            """)
    int submit(@Param("id") Long id, @Param("version") Integer version, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_activity SET status=#{targetStatus}, version=version+1, update_time=#{now}
            WHERE id=#{id} AND status=#{expectedStatus} AND version=#{version}
            """)
    int transition(@Param("id") Long id, @Param("expectedStatus") String expectedStatus,
                   @Param("targetStatus") String targetStatus, @Param("version") Integer version,
                   @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_activity SET status='CANCELLED', version=version+1, update_time=#{now}
            WHERE id=#{id} AND status IN ('DRAFT','REJECTED') AND version=#{version}
            """)
    int cancel(@Param("id") Long id, @Param("version") Integer version, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE seckill_activity SET status='APPROVED', reviewer_id=#{adminId}, review_time=#{now},
              review_reason=#{reason}, warmup_status='PENDING', warmup_retry_count=0, warmup_error=NULL,
              merchant_name_snapshot=NULL, dish_name_snapshot=NULL, dish_image_snapshot=NULL,
              original_price_snapshot=NULL,
              stock_reservation_no=CONCAT('SECKILL_ACTIVITY_RESERVE_', id),
              stock_reservation_status='PENDING', stock_reservation_retry_count=0,
              stock_reservation_claim_token=NULL, stock_reservation_claim_until=NULL,
              stock_reservation_next_retry_time=NULL, stock_reservation_error=NULL,
              stock_reserved_quantity=0, stock_released_quantity=0,
              terminal_fence_status='OPEN', terminal_fence_time=NULL,
              version=version+1, update_time=#{now}
            WHERE id=#{id} AND status='PENDING_REVIEW' AND version=#{version}
            """)
    int approve(@Param("id") Long id, @Param("version") Integer version, @Param("adminId") Long adminId,
                @Param("now") LocalDateTime now, @Param("reason") String reason);

    @Update("""
            UPDATE seckill_activity SET status='REJECTED', reviewer_id=#{adminId}, review_time=#{now},
              review_reason=#{reason}, version=version+1, update_time=#{now}
            WHERE id=#{id} AND status='PENDING_REVIEW' AND version=#{version}
            """)
    int reject(@Param("id") Long id, @Param("version") Integer version, @Param("adminId") Long adminId,
               @Param("now") LocalDateTime now, @Param("reason") String reason);

    @Update("""
            UPDATE seckill_activity SET status='TERMINATED', reviewer_id=#{adminId}, review_time=#{now},
              review_reason=#{reason}, version=version+1, update_time=#{now}
            WHERE id=#{id} AND status IN ('APPROVED','READY','RUNNING') AND version=#{version}
              AND stock_reservation_status<>'PROCESSING'
            """)
    int terminate(@Param("id") Long id, @Param("version") Integer version, @Param("adminId") Long adminId,
                  @Param("now") LocalDateTime now, @Param("reason") String reason);
}
