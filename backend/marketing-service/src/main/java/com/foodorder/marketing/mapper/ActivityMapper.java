package com.foodorder.marketing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.marketing.entity.Activity;
import com.foodorder.marketing.mapper.projection.MerchantMarketingHealthAggregate;
import com.foodorder.marketing.mapper.projection.MerchantMarketingHealthItem;
import com.foodorder.marketing.mapper.projection.MerchantPromotionCount;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Mapper
public interface ActivityMapper extends BaseMapper<Activity> {
    int HEALTH_QUERY_TIMEOUT_SECONDS = 2;
    int ACTIVE_QUERY_TIMEOUT_SECONDS = 2;
    int PROMOTION_SUMMARY_QUERY_TIMEOUT_SECONDS = 2;

    @Select("""
            <script>
            SELECT merchant_id AS merchantId, COUNT(*) AS promotionCount
            FROM activity
            WHERE status = 'ACTIVE'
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
            SELECT merchant_id AS merchantId, rules
            FROM (
                SELECT merchant_id, rules, create_time, id,
                       ROW_NUMBER() OVER (
                           PARTITION BY merchant_id
                           ORDER BY create_time DESC, id DESC
                       ) AS row_num
                FROM activity
                WHERE status = 'ACTIVE'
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
    List<Activity> selectActiveMerchantPromotionTags(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("now") LocalDateTime now,
            @Param("perMerchantLimit") int perMerchantLimit
    );

    @Select("""
            <script>
            SELECT id, name, description, rules, start_time, end_time,
                   merchant_id, status
            FROM activity
            WHERE status = 'ACTIVE'
              AND start_time &lt;= #{now}
              AND end_time &gt;= #{now}
              <choose>
                <when test='merchantId == null'>
                  AND merchant_id IS NULL
                </when>
                <otherwise>
                  AND merchant_id = #{merchantId}
                </otherwise>
              </choose>
            ORDER BY create_time DESC, id DESC
            LIMIT #{limit}
            </script>
            """)
    @Options(timeout = ACTIVE_QUERY_TIMEOUT_SECONDS)
    List<Activity> selectActiveActivities(
            @Param("merchantId") Long merchantId,
            @Param("now") LocalDateTime now,
            @Param("limit") int limit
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
                   0 AS exhausted,
                   COALESCE(SUM(CASE
                       WHEN status = 'ACTIVE' AND end_time IS NOT NULL
                        AND end_time &gt;= #{now} AND end_time &lt;= #{expiringDeadline}
                       THEN 1 ELSE 0 END), 0) AS expiringSoon
            FROM activity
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
            SELECT id, merchant_id AS merchantId, name, status, NULL AS remainCount,
                   start_time AS startTime, end_time AS endTime
            FROM activity
            WHERE merchant_id IN
            <foreach item='merchantId' collection='merchantIds' open='(' separator=',' close=')'>
                #{merchantId}
            </foreach>
            <choose>
                <when test='issue == "EXHAUSTED"'>
                    AND 1 = 0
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
}
