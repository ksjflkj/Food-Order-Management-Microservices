package com.foodorder.review.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.review.dto.MerchantReviewInsightAggregateDTO;
import com.foodorder.review.dto.MerchantReviewTopicCountDTO;
import com.foodorder.review.dto.AdminAssistantReviewAggregateDTO;
import com.foodorder.review.entity.Review;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface ReviewMapper extends BaseMapper<Review> {

    int READ_QUERY_TIMEOUT_SECONDS = 2;

    @Select("""
            SELECT COALESCE(SUM(CASE WHEN rating BETWEEN 1 AND 3 THEN 1 ELSE 0 END), 0)
                       AS low_rating_count,
                   COALESCE(SUM(CASE WHEN merchant_reply IS NULL OR TRIM(merchant_reply) = ''
                       THEN 1 ELSE 0 END), 0) AS pending_reply_count
            FROM review
            WHERE status = 1
              AND create_time >= #{periodStart}
              AND create_time < #{periodEnd}
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    AdminAssistantReviewAggregateDTO aggregateAdminAssistantModerationQueue(
            @Param("periodStart") LocalDateTime periodStart,
            @Param("periodEnd") LocalDateTime periodEnd
    );

    @Select("""
            SELECT id, merchant_id, rating, content, merchant_reply, create_time
            FROM review
            WHERE status = 1
              AND create_time >= #{periodStart}
              AND create_time < #{periodEnd}
              AND (rating BETWEEN 1 AND 3
                   OR merchant_reply IS NULL OR TRIM(merchant_reply) = '')
            ORDER BY CASE
                WHEN rating BETWEEN 1 AND 3
                  AND (merchant_reply IS NULL OR TRIM(merchant_reply) = '') THEN 0
                WHEN rating BETWEEN 1 AND 3 THEN 1
                ELSE 2
            END,
            create_time DESC,
            id DESC
            LIMIT #{limit}
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    List<Review> selectAdminAssistantModerationQueue(
            @Param("periodStart") LocalDateTime periodStart,
            @Param("periodEnd") LocalDateTime periodEnd,
            @Param("limit") int limit
    );

    @Select("""
            <script>
            SELECT COUNT(*) AS review_count,
                   COALESCE(ROUND(AVG(rating), 2), 0) AS average_rating,
                   COALESCE(SUM(rating), 0) AS rating_sum,
                   COALESCE(SUM(CASE WHEN rating BETWEEN 1 AND 3 THEN 1 ELSE 0 END), 0)
                       AS low_rating_count,
                   COALESCE(SUM(CASE WHEN merchant_reply IS NULL OR TRIM(merchant_reply) = ''
                       THEN 1 ELSE 0 END), 0) AS pending_reply_count
            FROM review
            WHERE status = 1
              AND create_time &gt;= #{periodStart}
              AND create_time &lt; #{periodEnd}
              AND merchant_id IN
              <foreach collection='merchantIds' item='merchantId' open='(' separator=',' close=')'>
                  #{merchantId}
              </foreach>
            </script>
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    MerchantReviewInsightAggregateDTO aggregateAssistantInsights(
            @Param("merchantIds") List<Long> merchantIds,
            @Param("periodStart") LocalDateTime periodStart,
            @Param("periodEnd") LocalDateTime periodEnd
    );

    @Select("""
            <script>
            SELECT topic, COUNT(*) AS topic_count
            FROM (
                SELECT CASE
                    WHEN CONCAT_WS(' ', content, follow_up_content)
                        REGEXP '慢|等|配送|骑手|超时' THEN '履约时效'
                    WHEN CONCAT_WS(' ', content, follow_up_content)
                        REGEXP '冷|味|咸|辣|难吃|口感' THEN '口味'
                    WHEN CONCAT_WS(' ', content, follow_up_content)
                        REGEXP '包装|漏|洒' THEN '包装'
                    WHEN CONCAT_WS(' ', content, follow_up_content)
                        REGEXP '少|分量' THEN '分量'
                    WHEN CONCAT_WS(' ', content, follow_up_content)
                        REGEXP '态度|服务' THEN '服务'
                    ELSE '其他'
                END AS topic
                FROM review
                WHERE status = 1
                  AND rating BETWEEN 1 AND 3
                  AND create_time &gt;= #{periodStart}
                  AND create_time &lt; #{periodEnd}
                  AND merchant_id IN
                  <foreach collection='merchantIds' item='merchantId' open='(' separator=',' close=')'>
                      #{merchantId}
                  </foreach>
            ) classified
            GROUP BY topic
            ORDER BY topic_count DESC,
                     FIELD(topic, '履约时效', '口味', '包装', '分量', '服务', '其他')
            </script>
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    List<MerchantReviewTopicCountDTO> selectAssistantTopicCounts(
            @Param("merchantIds") List<Long> merchantIds,
            @Param("periodStart") LocalDateTime periodStart,
            @Param("periodEnd") LocalDateTime periodEnd
    );

    @Select("""
            <script>
            SELECT id, merchant_id, rating, content, merchant_reply, follow_up_content, create_time
            FROM review
            WHERE status = 1
              AND create_time &gt;= #{periodStart}
              AND create_time &lt; #{periodEnd}
              AND merchant_id IN
              <foreach collection='merchantIds' item='merchantId' open='(' separator=',' close=')'>
                  #{merchantId}
              </foreach>
              <choose>
                <when test='issue == "LOW_RATING"'>
                  AND rating BETWEEN 1 AND 3
                </when>
                <when test='issue == "PENDING_REPLY"'>
                  AND (merchant_reply IS NULL OR TRIM(merchant_reply) = '')
                </when>
                <when test='issue == "FOLLOW_UP"'>
                  AND follow_up_content IS NOT NULL AND TRIM(follow_up_content) &lt;&gt; ''
                </when>
              </choose>
            ORDER BY CASE
                WHEN rating BETWEEN 1 AND 3
                  AND (merchant_reply IS NULL OR TRIM(merchant_reply) = '') THEN 0
                ELSE 1
            END,
            create_time DESC,
            id DESC
            LIMIT #{limit}
            </script>
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    List<Review> selectAssistantInsightDetails(
            @Param("merchantIds") List<Long> merchantIds,
            @Param("periodStart") LocalDateTime periodStart,
            @Param("periodEnd") LocalDateTime periodEnd,
            @Param("issue") String issue,
            @Param("limit") int limit
    );

    @Select("<script>SELECT id, merchant_id, rating, content, merchant_reply, follow_up_content, create_time "
            + "FROM review WHERE status = 1 AND id = #{reviewId} AND merchant_id IN "
            + "<foreach collection='merchantIds' item='merchantId' open='(' separator=',' close=')'>#{merchantId}</foreach> "
            + "LIMIT 1</script>")
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    Review selectAssistantReviewByOwnerScope(@Param("reviewId") Long reviewId,
                                              @Param("merchantIds") List<Long> merchantIds);

    @Select("SELECT id, merchant_id, rating, content, merchant_reply, follow_up_content, create_time "
            + "FROM review WHERE status = 1 AND id = #{reviewId} LIMIT 1")
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    Review selectAssistantReviewById(@Param("reviewId") Long reviewId);

    @Select("SELECT * FROM review "
            + "WHERE merchant_id = #{merchantId} AND status = #{status} "
            + "ORDER BY create_time DESC, id DESC LIMIT #{limit}")
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    List<Review> selectRecentByMerchantAndStatus(@Param("merchantId") Long merchantId,
                                                  @Param("status") Integer status,
                                                  @Param("limit") Integer limit);

    /**
     * 写入商家回复，仅当评价仍可见时生效。
     *
     * <p>不能用 {@code updateById} 回写整行：管理员屏蔽（status→0）与商家回复是两条并发路径，
     * 「读整行 → 改回复 → 写回整行」会把读取时的旧 status=1 一并写回，
     * 把刚被屏蔽的违规评价重新"复活"到用户可见列表。
     * {@code status = 1} 的条件同时让"评价是否可回复"的判断与写入变成一步原子操作。
     */
    @Update("UPDATE review SET merchant_reply = #{reply}, merchant_reply_time = #{replyTime}, update_time = NOW() "
            + "WHERE id = #{id} AND status = 1")
    int replyIfVisible(@Param("id") Long id,
                       @Param("reply") String reply,
                       @Param("replyTime") LocalDateTime replyTime);

    /**
     * 写入用户追评，仅当评价仍可见且尚未追评时生效。
     *
     * <p>除与 {@link #replyIfVisible} 相同的"整行回写会复活被屏蔽评价"问题外，
     * {@code follow_up_content IS NULL} 还把原先"先查有无追评、再写入"的 TOCTOU 收敛为
     * 单条条件更新：并发双击不会产生两次追评覆盖。
     */
    @Update("UPDATE review SET follow_up_content = #{content}, follow_up_time = #{followUpTime}, update_time = NOW() "
            + "WHERE id = #{id} AND status = 1 AND (follow_up_content IS NULL OR follow_up_content = '')")
    int followUpIfAbsent(@Param("id") Long id,
                         @Param("content") String content,
                         @Param("followUpTime") LocalDateTime followUpTime);

    /**
     * 只更新状态列，仅当状态确实发生变化时生效，返回影响行数。
     * 同样避免整行回写覆盖并发写入的商家回复/用户追评。
     */
    @Update("UPDATE review SET status = #{status}, update_time = NOW() "
            + "WHERE id = #{id} AND status <> #{status}")
    int updateStatusById(@Param("id") Long id, @Param("status") Integer status);

    /**
     * 在库内算该商家可见评价的平均分，保留两位小数。
     *
     * <p>取代原先「{@code selectList} 拉全部可见评价 → Java 流求均值」的读-算-写：
     * 老店铺几万条评价会整批进内存，且两个并发评价各自读到一份旧集合、算出各自的均值再互相覆盖。
     * 聚合下推后并发只剩「谁后写谁生效」，而两者算的都是提交后的真实全量均值。
     *
     * <p>走 {@code idx_merchant_status_created_id} 的最左两列 {@code (merchant_id, status)}，
     * 不回表。无可见评价时 {@code AVG} 返回 NULL，由调用方转成 0。
     *
     * <p>{@code ROUND} 是四舍五入，与原 Java 侧 {@code RoundingMode.HALF_UP} 一致；
     * 换成 {@code TRUNCATE} 会让评分整体偏低，别顺手改。
     */
    @Select("SELECT ROUND(AVG(rating), 2) FROM review "
            + "WHERE merchant_id = #{merchantId} AND status = #{status}")
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    BigDecimal averageRatingByMerchantAndStatus(@Param("merchantId") Long merchantId,
                                                @Param("status") Integer status);
}
