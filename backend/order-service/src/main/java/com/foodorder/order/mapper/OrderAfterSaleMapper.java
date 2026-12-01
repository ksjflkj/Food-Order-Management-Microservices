package com.foodorder.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.order.entity.OrderAfterSale;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface OrderAfterSaleMapper extends BaseMapper<OrderAfterSale> {
    @Select("SELECT * FROM order_after_sale WHERE id=#{id} FOR UPDATE")
    OrderAfterSale lock(@Param("id") Long id);
}
