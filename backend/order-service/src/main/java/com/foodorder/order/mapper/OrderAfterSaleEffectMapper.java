package com.foodorder.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.order.entity.OrderAfterSaleEffect;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface OrderAfterSaleEffectMapper extends BaseMapper<OrderAfterSaleEffect> {
    @Select("""
            SELECT * FROM order_after_sale_effect
            WHERE (status='PENDING' AND (next_retry_time IS NULL OR next_retry_time<=#{now}))
               OR (status='PROCESSING' AND claim_until<=#{now})
            ORDER BY CASE WHEN effect_kind IN ('FREEZE','REFUND') THEN 0 ELSE 1 END, id LIMIT #{limit}
            """)
    List<OrderAfterSaleEffect> due(@Param("now") LocalDateTime now,@Param("limit") int limit);

    @Select("SELECT * FROM order_after_sale_effect WHERE id=#{id} FOR UPDATE")
    OrderAfterSaleEffect lock(@Param("id") Long id);
}
