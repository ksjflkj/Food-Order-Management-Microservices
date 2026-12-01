package com.foodorder.payment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.payment.entity.PaymentRefundProtocol;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface PaymentRefundProtocolMapper extends BaseMapper<PaymentRefundProtocol> {
    @Select("SELECT * FROM payment_refund_protocol WHERE refund_id=#{id} FOR UPDATE")
    PaymentRefundProtocol lockById(@Param("id") Long id);
    @Select("SELECT * FROM payment_refund_protocol WHERE request_no=#{requestNo} FOR UPDATE")
    PaymentRefundProtocol lockByRequestNo(@Param("requestNo") String requestNo);
    @Select("""
            SELECT * FROM payment_refund_protocol
            WHERE (status IN ('REFUNDING','UNKNOWN') OR (status='REFUNDED' AND notify_status<>'SUCCESS'))
              AND (next_retry_time IS NULL OR next_retry_time<=#{now})
              AND (claim_until IS NULL OR claim_until<#{now})
            ORDER BY update_time, refund_id LIMIT #{limit}
            """)
    List<PaymentRefundProtocol> due(@Param("limit") int limit,@Param("now") LocalDateTime now);
}
