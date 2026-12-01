package com.foodorder.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.order.dto.OrderHotDishRowDTO;
import com.foodorder.order.dto.AssistantMerchantTopDishRowDTO;
import org.apache.ibatis.annotations.Mapper;
import com.foodorder.order.entity.OrderItem;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;
import java.time.LocalDateTime;

@Mapper
public interface OrderItemMapper extends BaseMapper<OrderItem> {

    int ORDER_QUERY_TIMEOUT_SECONDS = 2;

    /**
     * 热销菜 TOP N：{@code order_item JOIN orders} 后按 dish_id 分组、销量倒序。
     *
     * <p>替代原实现的两步走：先把所有已付订单的 ID 收集成 List，再
     * {@code selectList(in(OrderItem::getOrderId, 那一整串 ID))}。那串 ID **没有上界**——
     * 老店铺会生成含数万个占位符的 IN 子句，撞 {@code max_allowed_packet} 或拖死优化器。
     * 这是独立于「全表进内存」的另一个故障点，原报告未单独点出。
     *
     * <p>dish_name 取 {@code MAX(...)}：同一 dish_id 的历史快照名可能不同（菜品改过名），
     * 分组后必须给出确定值。原实现在循环里反复覆盖，结果取决于遍历顺序，等价于随机取一个。
     */
    @Select("""
            <script>
            SELECT i.dish_id AS dish_id,
                   MAX(i.dish_name) AS dish_name,
                   COALESCE(SUM(i.quantity), 0) AS sales_count
            FROM order_item i
            JOIN orders o ON o.id = i.order_id
            WHERE i.dish_id IS NOT NULL
              AND o.status IN
              <foreach item='s' collection='paidStatuses' open='(' separator=',' close=')'>#{s}</foreach>
                <if test='merchantIds != null and !merchantIds.isEmpty()'>
                    AND o.merchant_id IN
                    <foreach item='m' collection='merchantIds' open='(' separator=',' close=')'>#{m}</foreach>
                </if>
            GROUP BY i.dish_id
            ORDER BY sales_count DESC, i.dish_id ASC
            LIMIT #{limit}
            </script>
            """)
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    List<OrderHotDishRowDTO> selectHotDishes(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("paidStatuses") Collection<String> paidStatuses,
            @Param("limit") int limit
    );

    @Select("""
            <script>
            SELECT i.dish_id AS dish_id,
                   MAX(i.dish_name) AS dish_name,
                   COALESCE(SUM(i.quantity), 0) AS sales_count,
                   COALESCE(SUM(i.amount), 0) AS sales_amount
            FROM order_item i
            JOIN orders o ON o.id = i.order_id
            WHERE i.dish_id IS NOT NULL
              AND o.merchant_id IN
              <foreach item='m' collection='merchantIds' open='(' separator=',' close=')'>#{m}</foreach>
              AND o.create_time &gt;= #{periodStart}
              AND o.create_time &lt; #{periodEnd}
              AND o.refund_status &lt;&gt; #{refundedStatus}
              AND o.status IN
              <foreach item='s' collection='saleStatuses' open='(' separator=',' close=')'>#{s}</foreach>
            GROUP BY i.dish_id
            ORDER BY sales_count DESC, sales_amount DESC, i.dish_id DESC
            LIMIT #{limit}
            </script>
            """)
    @Options(timeout = ORDER_QUERY_TIMEOUT_SECONDS)
    List<AssistantMerchantTopDishRowDTO> selectAssistantMerchantTopDishes(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("saleStatuses") Collection<String> saleStatuses,
            @Param("periodStart") LocalDateTime periodStart,
            @Param("periodEnd") LocalDateTime periodEnd,
            @Param("refundedStatus") String refundedStatus,
            @Param("limit") int limit
    );
}
