package com.foodorder.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.order.dto.OrderDailySalesRowDTO;
import com.foodorder.order.dto.AssistantMerchantDailySalesRowDTO;
import com.foodorder.order.dto.AssistantMerchantSalesAggregateDTO;
import com.foodorder.order.dto.AdminAssistantRefundAggregateDTO;
import com.foodorder.order.dto.OrderStatisticsAggregateDTO;
import com.foodorder.order.dto.OrderWorkloadAggregateDTO;
import com.foodorder.order.entity.Order;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

@Mapper
public interface OrderMapper extends BaseMapper<Order> {

    int ORDER_QUERY_TIMEOUT_SECONDS = 2;

    @Select("SELECT * FROM orders WHERE id=#{id} FOR UPDATE")
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    Order lockById(@Param("id") Long id);

    @Update("""
            UPDATE orders SET pricing_finalized = 1, update_time = #{now}
            WHERE id = #{orderId} AND pricing_version = 2 AND pricing_finalized = 0
                AND status = 'PENDING_PAYMENT' AND (refund_status IS NULL OR refund_status = 'NONE')
                AND expire_time > #{now}
            """)
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    int finalizeQuotedPricing(@Param("orderId") Long orderId, @Param("now") LocalDateTime now);

    @Select("SELECT id FROM orders WHERE quote_no = #{quoteNo} LIMIT 1 FOR UPDATE")
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    Long findQuoteReferenceForUpdate(@Param("quoteNo") String quoteNo);

    @Select("""
            <script>
            SELECT COUNT(*) AS total,
                   COALESCE(SUM(CASE WHEN refund_status = 'PENDING' THEN 1 ELSE 0 END), 0) AS pending_count,
                   COALESCE(SUM(CASE WHEN refund_status = 'REJECTED' THEN 1 ELSE 0 END), 0) AS rejected_count,
                   COALESCE(SUM(CASE WHEN refund_status = 'ARBITRATING' THEN 1 ELSE 0 END), 0) AS arbitrating_count,
                   COALESCE(SUM(CASE WHEN refund_status = 'PROCESSING' THEN 1 ELSE 0 END), 0) AS processing_count,
                   COALESCE(SUM(CASE WHEN refund_status = 'REFUNDED' THEN 1 ELSE 0 END), 0) AS refunded_count,
                   COALESCE(SUM(CASE WHEN refund_status IN
                       <foreach item='s' collection='activeStatuses' open='(' separator=',' close=')'>#{s}</foreach>
                       THEN total_amount ELSE 0 END), 0) AS pending_amount,
                   MIN(CASE WHEN refund_status IN
                       <foreach item='s' collection='activeStatuses' open='(' separator=',' close=')'>#{s}</foreach>
                       THEN COALESCE(refund_time, update_time, create_time) ELSE NULL END) AS oldest_pending_time
            FROM orders
            WHERE refund_status IN
            <foreach item='s' collection='statuses' open='(' separator=',' close=')'>#{s}</foreach>
              <if test='merchantId != null'>AND merchant_id = #{merchantId}</if>
              <if test='from != null'>AND COALESCE(refund_time, update_time, create_time) &gt;= #{from}</if>
              <if test='to != null'>AND COALESCE(refund_time, update_time, create_time) &lt;= #{to}</if>
              <if test='minAmount != null'>AND total_amount &gt;= #{minAmount}</if>
              <if test='maxAmount != null'>AND total_amount &lt;= #{maxAmount}</if>
            </script>
            """)
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    AdminAssistantRefundAggregateDTO aggregateAdminAssistantRefundQueue(
            @Param("statuses") Collection<String> statuses,
            @Param("merchantId") Long merchantId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            @Param("minAmount") BigDecimal minAmount,
            @Param("maxAmount") BigDecimal maxAmount,
            @Param("activeStatuses") Collection<String> activeStatuses
    );

    @Select("""
            <script>
            SELECT id, order_no, merchant_id, merchant_name, total_amount,
                   refund_status, refund_time, create_time, update_time
            FROM orders
            WHERE refund_status IN
            <foreach item='s' collection='statuses' open='(' separator=',' close=')'>#{s}</foreach>
              <if test='merchantId != null'>AND merchant_id = #{merchantId}</if>
              <if test='from != null'>AND COALESCE(refund_time, update_time, create_time) &gt;= #{from}</if>
              <if test='to != null'>AND COALESCE(refund_time, update_time, create_time) &lt;= #{to}</if>
              <if test='minAmount != null'>AND total_amount &gt;= #{minAmount}</if>
              <if test='maxAmount != null'>AND total_amount &lt;= #{maxAmount}</if>
            ORDER BY CASE refund_status
                WHEN #{pendingStatus} THEN 0
                WHEN #{arbitratingStatus} THEN 1
                WHEN #{processingStatus} THEN 2
                WHEN #{rejectedStatus} THEN 3
                WHEN #{refundedStatus} THEN 4
                ELSE 5
            END,
            COALESCE(refund_time, update_time, create_time) ASC,
            id DESC
            LIMIT #{limit}
            </script>
            """)
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    List<Order> selectAdminAssistantRefundQueue(
            @Param("statuses") Collection<String> statuses,
            @Param("merchantId") Long merchantId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            @Param("minAmount") BigDecimal minAmount,
            @Param("maxAmount") BigDecimal maxAmount,
            @Param("limit") int limit,
            @Param("pendingStatus") String pendingStatus,
            @Param("arbitratingStatus") String arbitratingStatus,
            @Param("processingStatus") String processingStatus,
            @Param("rejectedStatus") String rejectedStatus,
            @Param("refundedStatus") String refundedStatus
    );

    /**
     * 一次查出统计所需的全部计数与金额。
     *
     * <p>替代原先的 {@code selectList(new LambdaQueryWrapper<>())} —— 那是**无条件全表加载进内存**，
     * 再用 Java 流算 12 个聚合。订单量随业务增长，这个后台看板查询迟早把实例堆吃光。
     *
     * <p>今日区间用调用方传入的 {@code [todayStart, tomorrowStart)} 半开区间，
     * **不写成 {@code DATE(create_time) = CURDATE()}**：把列包进函数会让 create_time 上的索引失效，
     * 那样只是换个写法继续全表扫。边界由 Java 侧决定，也便于测试固定「今天」。
     *
     * <p>状态集合一律由调用方以 {@code <foreach>} 传入，SQL 里不重写字面量：
     * {@code PAID_STATUSES}/{@code REFUNDED_STATUSES} 必须只有一处定义，
     * 否则两边各改一次就静默算错，这类偏差在 review 里几乎看不出来。
     */
    @Select("""
            <script>
            SELECT
                COUNT(*) AS order_count,
                COALESCE(SUM(CASE WHEN status IN
                    <foreach item='s' collection='paidStatuses' open='(' separator=',' close=')'>#{s}</foreach>
                    THEN 1 ELSE 0 END), 0) AS paid_order_count,
                COALESCE(SUM(CASE WHEN status IN
                    <foreach item='s' collection='refundedStatuses' open='(' separator=',' close=')'>#{s}</foreach>
                    THEN 1 ELSE 0 END), 0) AS refunded_order_count,
                COALESCE(SUM(CASE WHEN create_time &gt;= #{todayStart} AND create_time &lt; #{tomorrowStart}
                    THEN 1 ELSE 0 END), 0) AS today_order_count,
                COALESCE(SUM(CASE WHEN create_time &gt;= #{todayStart} AND create_time &lt; #{tomorrowStart}
                    AND status IN
                    <foreach item='s' collection='paidStatuses' open='(' separator=',' close=')'>#{s}</foreach>
                    THEN 1 ELSE 0 END), 0) AS today_paid_order_count,
                COALESCE(SUM(CASE WHEN status IN
                    <foreach item='s' collection='paidStatuses' open='(' separator=',' close=')'>#{s}</foreach>
                    THEN total_amount ELSE 0 END), 0) AS total_sales_amount,
                COALESCE(SUM(CASE WHEN status = #{refundedStatus} THEN total_amount ELSE 0 END), 0) AS refund_amount,
                COALESCE(SUM(CASE WHEN create_time &gt;= #{todayStart} AND create_time &lt; #{tomorrowStart}
                    AND status IN
                    <foreach item='s' collection='paidStatuses' open='(' separator=',' close=')'>#{s}</foreach>
                    THEN total_amount ELSE 0 END), 0) AS today_sales_amount,
                COALESCE(SUM(CASE WHEN create_time &gt;= #{todayStart} AND create_time &lt; #{tomorrowStart}
                    AND status = #{refundedStatus} THEN total_amount ELSE 0 END), 0) AS today_refund_amount
            FROM orders
            <where>
                <if test='merchantIds != null and !merchantIds.isEmpty()'>
                    merchant_id IN
                    <foreach item='m' collection='merchantIds' open='(' separator=',' close=')'>#{m}</foreach>
                </if>
            </where>
            </script>
            """)
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    OrderStatisticsAggregateDTO aggregateStatistics(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("paidStatuses") Collection<String> paidStatuses,
            @Param("refundedStatuses") Collection<String> refundedStatuses,
            @Param("refundedStatus") String refundedStatus,
            @Param("todayStart") LocalDateTime todayStart,
            @Param("tomorrowStart") LocalDateTime tomorrowStart
    );

    @Select("""
            <script>
            SELECT
                COALESCE(SUM(CASE WHEN create_time &gt;= #{todayStart} AND create_time &lt; #{tomorrowStart}
                    THEN 1 ELSE 0 END), 0) AS today_order_count,
                COALESCE(SUM(CASE WHEN status = #{pendingAcceptanceStatus}
                    AND refund_status = #{refundNoneStatus} THEN 1 ELSE 0 END), 0)
                    AS pending_acceptance_count,
                COALESCE(SUM(CASE WHEN status = #{preparingStatus}
                    AND refund_status IN (#{refundNoneStatus}, #{refundRejectedStatus}) THEN 1 ELSE 0 END), 0)
                    AS preparing_count,
                COALESCE(SUM(CASE WHEN status = #{readyStatus}
                    AND refund_status IN (#{refundNoneStatus}, #{refundRejectedStatus}) THEN 1 ELSE 0 END), 0)
                    AS ready_count,
                COALESCE(SUM(CASE WHEN refund_status = #{refundPendingStatus} THEN 1 ELSE 0 END), 0)
                    AS refund_review_count,
                MIN(CASE WHEN refund_status = #{refundPendingStatus}
                    OR (status = #{pendingAcceptanceStatus} AND refund_status = #{refundNoneStatus})
                    OR (status = #{preparingStatus}
                        AND refund_status IN (#{refundNoneStatus}, #{refundRejectedStatus}))
                    OR (status = #{readyStatus}
                        AND refund_status IN (#{refundNoneStatus}, #{refundRejectedStatus}))
                    THEN create_time ELSE NULL END) AS oldest_pending_time
            FROM orders
            WHERE merchant_id IN
            <foreach item='m' collection='merchantIds' open='(' separator=',' close=')'>#{m}</foreach>
            </script>
            """)
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    OrderWorkloadAggregateDTO aggregateMerchantWorkload(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("todayStart") LocalDateTime todayStart,
            @Param("tomorrowStart") LocalDateTime tomorrowStart,
            @Param("pendingAcceptanceStatus") String pendingAcceptanceStatus,
            @Param("preparingStatus") String preparingStatus,
            @Param("readyStatus") String readyStatus,
            @Param("refundPendingStatus") String refundPendingStatus,
            @Param("refundNoneStatus") String refundNoneStatus,
            @Param("refundRejectedStatus") String refundRejectedStatus
    );

    @Select("""
            <script>
            SELECT id, order_no, total_amount, status, refund_status, create_time
            FROM orders
            WHERE merchant_id IN
            <foreach item='m' collection='merchantIds' open='(' separator=',' close=')'>#{m}</foreach>
              AND (refund_status = #{refundPendingStatus}
                   OR (status = #{pendingAcceptanceStatus} AND refund_status = #{refundNoneStatus})
                   OR (status = #{preparingStatus}
                       AND refund_status IN (#{refundNoneStatus}, #{refundRejectedStatus}))
                   OR (status = #{readyStatus}
                       AND refund_status IN (#{refundNoneStatus}, #{refundRejectedStatus})))
            ORDER BY CASE
                WHEN refund_status = #{refundPendingStatus} THEN 0
                WHEN status = #{pendingAcceptanceStatus} AND refund_status = #{refundNoneStatus} THEN 1
                WHEN status = #{preparingStatus}
                    AND refund_status IN (#{refundNoneStatus}, #{refundRejectedStatus}) THEN 2
                WHEN status = #{readyStatus}
                    AND refund_status IN (#{refundNoneStatus}, #{refundRejectedStatus}) THEN 3
                ELSE 4
            END,
            create_time DESC,
            id DESC
            LIMIT #{limit}
            </script>
            """)
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    List<Order> selectMerchantAttentionOrders(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("pendingAcceptanceStatus") String pendingAcceptanceStatus,
            @Param("preparingStatus") String preparingStatus,
            @Param("readyStatus") String readyStatus,
            @Param("refundPendingStatus") String refundPendingStatus,
            @Param("refundNoneStatus") String refundNoneStatus,
            @Param("refundRejectedStatus") String refundRejectedStatus,
            @Param("limit") int limit
    );

    @Select("""
            <script>
            SELECT id, order_no, merchant_id, merchant_name, total_amount,
                   status, refund_status, create_time
            FROM orders
            WHERE merchant_id IN
            <foreach item='m' collection='merchantIds' open='(' separator=',' close=')'>#{m}</foreach>
              <choose>
                <when test='focus == "PENDING_ACCEPTANCE"'>
                  AND status = #{pendingAcceptanceStatus} AND refund_status = #{refundNoneStatus}
                </when>
                <when test='focus == "PREPARING"'>
                  AND status = #{preparingStatus}
                  AND refund_status IN (#{refundNoneStatus}, #{refundRejectedStatus})
                </when>
                <when test='focus == "READY"'>
                  AND status = #{readyStatus}
                  AND refund_status IN (#{refundNoneStatus}, #{refundRejectedStatus})
                </when>
                <when test='focus == "REFUND_REVIEW"'>
                  AND refund_status = #{refundPendingStatus}
                </when>
                <otherwise>
                  AND (refund_status = #{refundPendingStatus}
                       OR (status = #{pendingAcceptanceStatus} AND refund_status = #{refundNoneStatus})
                       OR (status = #{preparingStatus}
                           AND refund_status IN (#{refundNoneStatus}, #{refundRejectedStatus}))
                       OR (status = #{readyStatus}
                           AND refund_status IN (#{refundNoneStatus}, #{refundRejectedStatus})))
                </otherwise>
              </choose>
            ORDER BY CASE
                WHEN refund_status = #{refundPendingStatus} THEN 0
                WHEN status = #{pendingAcceptanceStatus} AND refund_status = #{refundNoneStatus} THEN 1
                WHEN status = #{preparingStatus}
                    AND refund_status IN (#{refundNoneStatus}, #{refundRejectedStatus}) THEN 2
                WHEN status = #{readyStatus}
                    AND refund_status IN (#{refundNoneStatus}, #{refundRejectedStatus}) THEN 3
                ELSE 4
            END,
            create_time ASC,
            id DESC
            LIMIT #{limit}
            </script>
            """)
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    List<Order> selectAssistantMerchantWorkbenchOrders(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("focus") String focus,
            @Param("pendingAcceptanceStatus") String pendingAcceptanceStatus,
            @Param("preparingStatus") String preparingStatus,
            @Param("readyStatus") String readyStatus,
            @Param("refundPendingStatus") String refundPendingStatus,
            @Param("refundNoneStatus") String refundNoneStatus,
            @Param("refundRejectedStatus") String refundRejectedStatus,
            @Param("limit") int limit
    );

    @Select("""
            <script>
            SELECT COUNT(*)
            FROM orders
            <where>
                merchant_id IN
                <foreach item='m' collection='merchantIds' open='(' separator=',' close=')'>#{m}</foreach>
                <if test='status != null'>AND status = #{status}</if>
                <if test='refundStatus != null'>AND refund_status = #{refundStatus}</if>
                <if test='keywordPattern != null'>
                    AND order_no LIKE #{keywordPattern} ESCAPE '!'
                </if>
                <if test='createdFrom != null'>AND create_time &gt;= #{createdFrom}</if>
                <if test='createdTo != null'>AND create_time &lt;= #{createdTo}</if>
            </where>
            </script>
            """)
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    Long countAssistantMerchantOrders(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("status") String status,
            @Param("refundStatus") String refundStatus,
            @Param("keywordPattern") String keywordPattern,
            @Param("createdFrom") LocalDateTime createdFrom,
            @Param("createdTo") LocalDateTime createdTo
    );

    @Select("""
            <script>
            SELECT id, order_no, merchant_id, merchant_name, total_amount,
                   status, refund_status, source_type, create_time
            FROM orders
            <where>
                merchant_id IN
                <foreach item='m' collection='merchantIds' open='(' separator=',' close=')'>#{m}</foreach>
                <if test='status != null'>AND status = #{status}</if>
                <if test='refundStatus != null'>AND refund_status = #{refundStatus}</if>
                <if test='keywordPattern != null'>
                    AND order_no LIKE #{keywordPattern} ESCAPE '!'
                </if>
                <if test='createdFrom != null'>AND create_time &gt;= #{createdFrom}</if>
                <if test='createdTo != null'>AND create_time &lt;= #{createdTo}</if>
            </where>
            ORDER BY create_time DESC, id DESC
            LIMIT #{limit}
            </script>
            """)
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    List<Order> selectAssistantMerchantOrders(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("status") String status,
            @Param("refundStatus") String refundStatus,
            @Param("keywordPattern") String keywordPattern,
            @Param("createdFrom") LocalDateTime createdFrom,
            @Param("createdTo") LocalDateTime createdTo,
            @Param("limit") int limit
    );

    @Select("""
            <script>
            SELECT id, order_no, user_id, merchant_id, merchant_name, original_amount,
                   discount_amount, total_amount, status, refund_status,
                   refund_origin_status, source_type, refund_reason, refund_time,
                   refund_reject_reason, ready_time, completed_time, create_time, pricing_version, fulfillment_mode
            FROM orders
            WHERE id = #{orderId}
              AND merchant_id IN
              <foreach item='m' collection='merchantIds' open='(' separator=',' close=')'>#{m}</foreach>
            LIMIT 1
            </script>
            """)
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    Order selectAssistantMerchantOrderDetail(
            @Param("orderId") Long orderId,
            @Param("merchantIds") Collection<Long> merchantIds
    );

    @Select("""
            <script>
            SELECT COUNT(*) AS order_count,
                   COALESCE(SUM(CASE WHEN status IN
                       <foreach item='s' collection='paidStatuses' open='(' separator=',' close=')'>#{s}</foreach>
                       THEN 1 ELSE 0 END), 0) AS paid_order_count,
                   COALESCE(SUM(CASE WHEN status IN
                       <foreach item='s' collection='completedStatuses' open='(' separator=',' close=')'>#{s}</foreach>
                       OR (status = #{refundedStatus} AND refund_origin_status IN
                           <foreach item='s' collection='completedStatuses' open='(' separator=',' close=')'>#{s}</foreach>)
                       THEN 1 ELSE 0 END), 0) AS completed_order_count,
                   COALESCE(SUM(CASE WHEN status = #{refundedStatus}
                       OR refund_status = #{refundedStatus} THEN 1 ELSE 0 END), 0) AS refund_order_count,
                   COALESCE(SUM(CASE WHEN status IN
                       <foreach item='s' collection='paidStatuses' open='(' separator=',' close=')'>#{s}</foreach>
                       THEN total_amount ELSE 0 END), 0) AS gross_sales_amount,
                   COALESCE(SUM(CASE WHEN status = #{refundedStatus}
                       OR refund_status = #{refundedStatus} THEN total_amount ELSE 0 END), 0) AS refund_amount
            FROM orders
            WHERE merchant_id IN
            <foreach item='m' collection='merchantIds' open='(' separator=',' close=')'>#{m}</foreach>
              AND create_time &gt;= #{periodStart}
              AND create_time &lt; #{periodEnd}
            </script>
            """)
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    AssistantMerchantSalesAggregateDTO aggregateAssistantMerchantSales(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("paidStatuses") Collection<String> paidStatuses,
            @Param("completedStatuses") Collection<String> completedStatuses,
            @Param("refundedStatus") String refundedStatus,
            @Param("periodStart") LocalDateTime periodStart,
            @Param("periodEnd") LocalDateTime periodEnd
    );

    @Select("""
            <script>
            SELECT DATE(create_time) AS sales_date,
                   COALESCE(SUM(CASE WHEN status IN
                       <foreach item='s' collection='paidStatuses' open='(' separator=',' close=')'>#{s}</foreach>
                       THEN 1 ELSE 0 END), 0) AS paid_order_count,
                   COALESCE(SUM(CASE WHEN status IN
                       <foreach item='s' collection='paidStatuses' open='(' separator=',' close=')'>#{s}</foreach>
                       THEN total_amount ELSE 0 END), 0) AS gross_sales_amount,
                   COALESCE(SUM(CASE WHEN status = #{refundedStatus}
                       OR refund_status = #{refundedStatus} THEN total_amount ELSE 0 END), 0) AS refund_amount
            FROM orders
            WHERE merchant_id IN
            <foreach item='m' collection='merchantIds' open='(' separator=',' close=')'>#{m}</foreach>
              AND create_time &gt;= #{periodStart}
              AND create_time &lt; #{periodEnd}
            GROUP BY DATE(create_time)
            ORDER BY sales_date ASC
            </script>
            """)
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    List<AssistantMerchantDailySalesRowDTO> selectAssistantMerchantDailySales(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("paidStatuses") Collection<String> paidStatuses,
            @Param("refundedStatus") String refundedStatus,
            @Param("periodStart") LocalDateTime periodStart,
            @Param("periodEnd") LocalDateTime periodEnd
    );

    /**
     * 近 N 天已成交订单按日汇总。只回有数据的日子，缺的天由 Java 补零。
     *
     * <p>原实现是「全量加载 → 在 Java 里过滤最近 7 天」：为了一张 7 天折线图读整张表。
     * 这里把范围下推到 {@code create_time >= #{since}}，能吃到 create_time 索引。
     */
    @Select("""
            <script>
            SELECT DATE(create_time) AS sales_date,
                   COUNT(*) AS order_count,
                   COALESCE(SUM(total_amount), 0) AS total_amount
            FROM orders
            WHERE create_time &gt;= #{since}
              AND status IN
              <foreach item='s' collection='paidStatuses' open='(' separator=',' close=')'>#{s}</foreach>
                <if test='merchantIds != null and !merchantIds.isEmpty()'>
                    AND merchant_id IN
                    <foreach item='m' collection='merchantIds' open='(' separator=',' close=')'>#{m}</foreach>
                </if>
            GROUP BY DATE(create_time)
            ORDER BY sales_date
            </script>
            """)
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    List<OrderDailySalesRowDTO> selectDailySales(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("paidStatuses") Collection<String> paidStatuses,
            @Param("since") LocalDateTime since
    );
}
