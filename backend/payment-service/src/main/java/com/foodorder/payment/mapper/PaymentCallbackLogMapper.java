package com.foodorder.payment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.payment.entity.PaymentCallbackLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PaymentCallbackLogMapper extends BaseMapper<PaymentCallbackLog> {
}
