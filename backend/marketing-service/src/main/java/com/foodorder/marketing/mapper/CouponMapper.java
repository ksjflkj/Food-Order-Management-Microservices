package com.foodorder.marketing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.marketing.entity.Coupon;
import com.foodorder.marketing.mapper.projection.MerchantMarketingHealthAggregate;
import com.foodorder.marketing.mapper.projection.MerchantMarketingHealthItem;
import com.foodorder.marketing.mapper.projection.MerchantPromotionCount;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Mapper
public interface CouponMapper extends BaseMapper<Coupon> {
    int HEALTH_QUERY_TIMEOUT_SECONDS = 2;
    int PROMOTION_SUMMARY_QUERY_TIMEOUT_SECONDS = 2;

    @Select("""
            <script>
            SELECT merchant_id AS merchantId, COUNT(*) AS promotionCount
            FROM coupon
            WHERE status = 'ACTIVE'
              AND source = 'NORMAL'
              AND start_time &lt;= #{now}
              AND end_time &gt;= #{now}
              AND merchant_id IN
              <foreach item='merchantId' collection='merchantIds' open='(' separator=',' close=')'>
                  #{merchantId}
              </foreach>
            GROUP BY merchant_id
            </script>
            """)
    @Options(timeout = PROMOTION_SUMMARY_QUERY_TIMEOUT_SECONDS)
    List<MerchantPromotionCount> countActiveMerchantPromotions(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("now") LocalDateTime now
    );

    @Select("""
            <script>
            SELECT merchant_id AS merchantId, type, value, min_amount AS minAmount
            FROM (
                SELECT merchant_id, type, value, min_amount, id,
                       ROW_NUMBER() OVER (
                           PARTITION BY merchant_id
                           ORDER BY min_amount ASC, value DESC, id ASC
                       ) AS row_num
                FROM coupon
                WHERE status = 'ACTIVE'
                  AND source = 'NORMAL'
                  AND start_time &lt;= #{now}
                  AND end_time &gt;= #{now}
                  AND merchant_id IN
                  <foreach item='merchantId' collection='merchantIds' open='(' separator=',' close=')'>
                      #{merchantId}
                  </foreach>
            ) ranked
            WHERE row_num &lt;= #{perMerchantLimit}
            ORDER BY merchant_id ASC, row_num ASC
            </script>
            """)
    @Options(timeout = PROMOTION_SUMMARY_QUERY_TIMEOUT_SECONDS)
    List<Coupon> selectActiveMerchantPromotionTags(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("now") LocalDateTime now,
            @Param("perMerchantLimit") int perMerchantLimit
    );

    @Select("""
            <script>
            SELECT COALESCE(SUM(CASE
                       WHEN status = 'ACTIVE'
                        AND (start_time IS NULL OR start_time &lt;= #{now})
                        AND (end_time IS NULL OR end_time &gt;= #{now})
                       THEN 1 ELSE 0 END), 0) AS running,
                   COALESCE(SUM(CASE
                       WHEN status = 'ACTIVE' AND start_time IS NOT NULL AND start_time &gt; #{now}
                       THEN 1 ELSE 0 END), 0) AS scheduled,
                   COALESCE(SUM(CASE
                       WHEN status = 'ACTIVE'
                        AND (start_time IS NULL OR start_time &lt;= #{now})
                        AND end_time IS NOT NULL AND end_time &lt; #{now}
                       THEN 1 ELSE 0 END), 0) AS ended,
                   COALESCE(SUM(CASE
                       WHEN status IS NULL OR status &lt;&gt; 'ACTIVE'
                       THEN 1 ELSE 0 END), 0) AS disabled,
                   COALESCE(SUM(CASE WHEN remain_count IS NOT NULL AND remain_count &lt;= 0
                       THEN 1 ELSE 0 END), 0) AS exhausted,
                   COALESCE(SUM(CASE
                       WHEN status = 'ACTIVE' AND end_time IS NOT NULL
                        AND end_time &gt;= #{now} AND end_time &lt;= #{expiringDeadline}
                       THEN 1 ELSE 0 END), 0) AS expiringSoon
            FROM coupon
            WHERE merchant_id IN
            <foreach item='merchantId' collection='merchantIds' open='(' separator=',' close=')'>
                #{merchantId}
            </foreach>
            </script>
            """)
    @Options(timeout = HEALTH_QUERY_TIMEOUT_SECONDS)
    MerchantMarketingHealthAggregate aggregateMerchantMarketingHealth(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("now") LocalDateTime now,
            @Param("expiringDeadline") LocalDateTime expiringDeadline
    );

    @Select("""
            <script>
            SELECT id, merchant_id AS merchantId, name, status, remain_count AS remainCount,
                   start_time AS startTime, end_time AS endTime
            FROM coupon
            WHERE merchant_id IN
            <foreach item='merchantId' collection='merchantIds' open='(' separator=',' close=')'>
                #{merchantId}
            </foreach>
            <choose>
                <when test='issue == "EXHAUSTED"'>
                    AND remain_count IS NOT NULL AND remain_count &lt;= 0
                </when>
                <when test='issue == "ENDING_SOON"'>
                    AND status = 'ACTIVE' AND end_time IS NOT NULL
                    AND end_time &gt;= #{now} AND end_time &lt;= #{expiringDeadline}
                </when>
                <when test='issue == "SCHEDULED"'>
                    AND status = 'ACTIVE' AND start_time IS NOT NULL AND start_time &gt; #{now}
                </when>
                <when test='issue == "ENDED"'>
                    AND status = 'ACTIVE'
                    AND (start_time IS NULL OR start_time &lt;= #{now})
                    AND end_time IS NOT NULL AND end_time &lt; #{now}
                </when>
                <when test='issue == "DISABLED"'>
                    AND (status IS NULL OR status &lt;&gt; 'ACTIVE')
                </when>
            </choose>
            ORDER BY CASE
                WHEN remain_count IS NOT NULL AND remain_count &lt;= 0 THEN 0
                WHEN status = 'ACTIVE' AND end_time IS NOT NULL
                     AND end_time &gt;= #{now} AND end_time &lt;= #{expiringDeadline} THEN 1
                WHEN status IS NULL OR status &lt;&gt; 'ACTIVE' THEN 2
                WHEN status = 'ACTIVE'
                     AND (start_time IS NULL OR start_time &lt;= #{now})
                     AND end_time IS NOT NULL AND end_time &lt; #{now} THEN 3
                WHEN status = 'ACTIVE' AND start_time IS NOT NULL AND start_time &gt; #{now} THEN 4
                ELSE 5
            END,
            (end_time IS NULL) ASC, end_time ASC, id ASC
            LIMIT #{limit}
            </script>
            """)
    @Options(timeout = HEALTH_QUERY_TIMEOUT_SECONDS)
    List<MerchantMarketingHealthItem> selectMerchantMarketingHealthItems(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("issue") String issue,
            @Param("now") LocalDateTime now,
            @Param("expiringDeadline") LocalDateTime expiringDeadline,
            @Param("limit") int limit
    );

    /**
     * 写操作和核销按同一顺序锁定模板，读取最新规则并避免规则计算与持券记录变更之间被管理员修改。
     */
    @Select("SELECT * FROM coupon WHERE id = #{couponId} FOR UPDATE")
    Coupon selectByIdForUpdate(@Param("couponId") Long couponId);

    /**
     * 原子扣减剩余数量，仅当剩余数量足够时才扣减，返回影响行数用于判断是否领取成功。
     */
    @Update("UPDATE coupon SET remain_count = remain_count - 1, update_time = NOW() "
            + "WHERE id = #{couponId} AND remain_count > 0")
    int decreaseRemainCount(@Param("couponId") Long couponId);

    /**
     * 原子归还剩余数量，用于兑换/领取回滚补偿，不超过发放总量。
     */
    @Update("UPDATE coupon SET remain_count = remain_count + 1, update_time = NOW() "
            + "WHERE id = #{couponId} AND (total_count <= 0 OR remain_count < total_count)")
    int increaseRemainCount(@Param("couponId") Long couponId);

    /**
     * 管理端调整发放总量：把「总量改为 N」表达为增量，remain_count 同步增减同样的差值。
     * 必须原子增量而非回写快照——活动进行中管理员保存表单时，若把读取时的旧 remain_count 整行写回，
     * 期间已被用户领走的额度会被"复活"，造成优惠券超发。
     */
    @Update("""
            UPDATE coupon
            SET total_count = #{totalCount},
                remain_count = GREATEST(COALESCE(remain_count, 0) + #{remainDelta}, 0),
                update_time = NOW()
            WHERE id = #{couponId}
            """)
    int adjustTotalCount(@Param("couponId") Long couponId,
                         @Param("totalCount") Integer totalCount,
                         @Param("remainDelta") Integer remainDelta);
}
