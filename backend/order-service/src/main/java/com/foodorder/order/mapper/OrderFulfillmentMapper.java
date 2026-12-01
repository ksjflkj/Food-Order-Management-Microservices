package com.foodorder.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.order.entity.OrderFulfillment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OrderFulfillmentMapper extends BaseMapper<OrderFulfillment> {
    @org.apache.ibatis.annotations.Select(
            """
        SELECT f.* FROM order_fulfillment f JOIN orders o ON o.id=f.order_id
        WHERE o.status='READY_FOR_RECEIPT' AND (o.refund_status IS NULL OR o.refund_status IN ('NONE','REJECTED'))
          AND ((f.delivery_status='WAIT_PICKUP' AND f.pickup_reminded_time IS NULL AND o.ready_time <= #{pickupBefore})
            OR (#{autoConfirm}=TRUE AND f.delivery_status='DELIVERED' AND f.open_issue_count=0 AND f.delivered_time <= #{deliveryBefore}))
        ORDER BY f.order_id LIMIT #{limit}
        """)
    @org.apache.ibatis.annotations.Options(timeout = 3)
    java.util.List<OrderFulfillment> due(
            @Param("pickupBefore") LocalDateTime pickupBefore,
            @Param("deliveryBefore") LocalDateTime deliveryBefore,
            @Param("autoConfirm") boolean autoConfirm,
            @Param("limit") int limit);

    @Select(
            """
        SELECT f.* FROM order_fulfillment f JOIN orders o ON o.id=f.order_id
        WHERE o.status='READY_FOR_RECEIPT' AND (o.refund_status IS NULL OR o.refund_status IN ('NONE','REJECTED'))
          AND ((f.delivery_status='WAIT_PICKUP' AND f.pickup_reminded_time IS NULL AND o.ready_time <= #{pickupBefore})
            OR (#{autoConfirm}=TRUE AND f.delivery_status='DELIVERED' AND f.open_issue_count=0 AND f.delivered_time <= #{deliveryBefore}
              AND NOT EXISTS (SELECT 1 FROM order_operating_policy p WHERE p.order_id=f.order_id)))
        ORDER BY f.order_id LIMIT #{limit}
        """)
    @org.apache.ibatis.annotations.Options(timeout = 3)
    java.util.List<OrderFulfillment> dueLegacy(
            @Param("pickupBefore") LocalDateTime pickupBefore,
            @Param("deliveryBefore") LocalDateTime deliveryBefore,
            @Param("autoConfirm") boolean autoConfirm,
            @Param("limit") int limit);

    @Select("SELECT * FROM order_fulfillment WHERE order_id=#{id} FOR UPDATE")
    @org.apache.ibatis.annotations.Options(timeout = 3)
    OrderFulfillment lock(@Param("id") Long id);

    @Select(
            """
        <script>
        SELECT f.* FROM order_fulfillment f JOIN orders o ON o.id=f.order_id
        WHERE o.status='READY_FOR_RECEIPT' AND (o.refund_status IS NULL OR o.refund_status IN ('NONE','REJECTED'))
          AND ((f.delivery_status='WAIT_PICKUP' AND f.pickup_reminded_time IS NULL AND o.ready_time &lt;= #{pickupBefore}
                AND NOT EXISTS(SELECT 1 FROM order_pickup_policy p WHERE p.order_id=f.order_id))
            OR (#{autoConfirm}=TRUE AND f.delivery_status='DELIVERED' AND f.open_issue_count=0 AND f.delivered_time &lt;= #{deliveryBefore}
              <if test='operatingReady'>AND NOT EXISTS(SELECT 1 FROM order_operating_policy p WHERE p.order_id=f.order_id)</if>))
        ORDER BY f.order_id LIMIT #{limit}
        </script>
        """)
    @org.apache.ibatis.annotations.Options(timeout = 3)
    java.util.List<OrderFulfillment> dueWithoutPickupCases(
            @Param("pickupBefore") LocalDateTime pickupBefore,
            @Param("deliveryBefore") LocalDateTime deliveryBefore,
            @Param("autoConfirm") boolean autoConfirm,
            @Param("operatingReady") boolean operatingReady,
            @Param("limit") int limit);

    @Update(
            "UPDATE order_fulfillment SET row_version=row_version+1,update_time=#{now} WHERE order_id=#{id} AND row_version=#{version}")
    @org.apache.ibatis.annotations.Options(timeout = 3)
    int advanceVersion(
            @Param("id") Long id,
            @Param("version") Long version,
            @Param("now") java.time.LocalDateTime now);
}
