package com.foodorder.payment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.payment.entity.PaymentRefundBudget;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PaymentRefundBudgetMapper extends BaseMapper<PaymentRefundBudget> {
    @Select("SELECT * FROM payment_refund_budget WHERE order_id=#{orderId} AND pay_attempt=#{attempt} FOR UPDATE")
    PaymentRefundBudget lockAttempt(@Param("orderId") Long orderId, @Param("attempt") int attempt);
    @Select("SELECT * FROM payment_refund_budget WHERE id=#{id} FOR UPDATE")
    PaymentRefundBudget lockById(@Param("id") Long id);
}
