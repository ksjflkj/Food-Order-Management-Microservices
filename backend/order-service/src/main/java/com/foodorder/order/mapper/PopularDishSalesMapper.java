package com.foodorder.order.mapper;

import com.foodorder.order.dto.PopularDishSalesRowDTO;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PopularDishSalesMapper {
    // 窗口以首次支付确认为准，派发重试不重复计数；退款余额在确认成功时落库，不依赖异步退库存。
    @Select(
            """
            <script>
            SELECT o.merchant_id, i.dish_id,
                   SUM(GREATEST(i.quantity - GREATEST(COALESCE(b.refunded_quantity, 0), 0), 0)) AS sales_quantity
            FROM (
                SELECT DISTINCT e.order_id
                FROM order_event_outbox e
                WHERE e.event_type = 'ORDER_PAID'
                  AND e.create_time &gt;= #{windowStart}
                  AND e.create_time &lt; #{windowEnd}
                  AND NOT EXISTS (
                      SELECT 1 FROM order_event_outbox earlier
                      WHERE earlier.order_id = e.order_id
                        AND earlier.event_type = 'ORDER_PAID'
                        AND earlier.create_time &lt; #{windowStart}
                  )
            ) paid
            JOIN orders o ON o.id = paid.order_id
            JOIN order_item i ON i.order_id = o.id
            LEFT JOIN order_after_sale_item_balance b ON b.order_item_id = i.id AND b.order_id = o.id
            WHERE o.merchant_id IS NOT NULL
              AND i.dish_id IS NOT NULL AND i.quantity &gt; 0
              AND o.status IN
              <foreach item='status' collection='paidStatuses' open='(' separator=',' close=')'>#{status}</foreach>
              AND COALESCE(o.refund_status, 'NONE') &lt;&gt; 'REFUNDED'
            GROUP BY o.merchant_id, i.dish_id
            HAVING sales_quantity &gt; 0
            ORDER BY sales_quantity DESC, o.merchant_id ASC, i.dish_id ASC
            LIMIT #{limit}
            </script>
            """)
    @Options(timeout = 2)
    List<PopularDishSalesRowDTO> selectLastSevenDays(
            @Param("windowStart") LocalDateTime windowStart,
            @Param("windowEnd") LocalDateTime windowEnd,
            @Param("paidStatuses") Collection<String> paidStatuses,
            @Param("limit") int limit);
}
