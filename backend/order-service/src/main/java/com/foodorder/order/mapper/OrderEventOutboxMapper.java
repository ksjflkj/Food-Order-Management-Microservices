package com.foodorder.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.order.entity.OrderEventOutbox;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OrderEventOutboxMapper extends BaseMapper<OrderEventOutbox> {
}
