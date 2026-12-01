package com.foodorder.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.order.entity.OrderAfterSaleItemBalance;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OrderAfterSaleItemBalanceMapper extends BaseMapper<OrderAfterSaleItemBalance> {
    @org.apache.ibatis.annotations.Select("""
            SELECT COUNT(*) FROM order_item i
            LEFT JOIN order_after_sale_item_balance b ON b.order_item_id=i.id
            WHERE i.order_id=#{orderId} AND COALESCE(b.refunded_quantity,0)<i.quantity
            """)
    long remainingItems(@org.apache.ibatis.annotations.Param("orderId") Long orderId);
}
