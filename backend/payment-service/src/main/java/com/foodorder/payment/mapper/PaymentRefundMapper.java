package com.foodorder.payment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.payment.entity.PaymentRefund;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PaymentRefundMapper extends BaseMapper<PaymentRefund> {

    int UNKNOWN_BACKLOG_QUERY_TIMEOUT_SECONDS = 2;

    @Select("SELECT COUNT(*) FROM payment_refund WHERE status = 'UNKNOWN'")
    @Options(timeout = UNKNOWN_BACKLOG_QUERY_TIMEOUT_SECONDS)
    Long countUnknownRefunds();

    @Select("SELECT COUNT(*) FROM payment_refund WHERE status = 'MANUAL_REVIEW'")
    @Options(timeout = UNKNOWN_BACKLOG_QUERY_TIMEOUT_SECONDS)
    Long countManualReviewRefunds();

    /**
     * 按请求号或订单号回查退款单，并对命中行加锁。
     * 与 {@code PaymentOrderMapper#selectByRequestNoOrOrderIdForUpdate} 同理：
     * REPEATABLE READ 下必须用当前读，普通 select 看不到对手事务刚提交的那一行。
     */
    @Select("""
            SELECT *
            FROM payment_refund
            WHERE request_no = #{requestNo} OR order_id = #{orderId}
            ORDER BY id
            LIMIT 1
            FOR UPDATE
            """)
    PaymentRefund selectByRequestNoOrOrderIdForUpdate(@Param("requestNo") String requestNo,
                                                      @Param("orderId") Long orderId);
}
