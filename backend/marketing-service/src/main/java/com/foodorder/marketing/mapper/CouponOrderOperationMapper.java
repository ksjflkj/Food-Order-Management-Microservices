package com.foodorder.marketing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.marketing.entity.CouponOrderOperation;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface CouponOrderOperationMapper extends BaseMapper<CouponOrderOperation> {
    // 不覆盖已有的用户、状态或结果；写入同时获得订单行锁，空退券和首次核销也能互斥。
    @Insert("""
            INSERT INTO coupon_order_operation (order_id, user_id, status)
            VALUES (#{orderId}, #{userId}, 'PENDING')
            ON DUPLICATE KEY UPDATE order_id = #{orderId}
            """)
    int ensureExists(@Param("orderId") Long orderId, @Param("userId") Long userId);

    @Select("SELECT * FROM coupon_order_operation WHERE order_id = #{orderId} FOR UPDATE")
    CouponOrderOperation selectByOrderIdForUpdate(@Param("orderId") Long orderId);

    @Update("""
            UPDATE coupon_order_operation
            SET status = 'USED', coupon_id = #{operation.couponId}, coupon_user_id = #{operation.couponUserId},
                merchant_id = #{operation.merchantId}, order_amount = #{operation.orderAmount},
                discount_amount = #{operation.discountAmount}, update_time = NOW()
            WHERE order_id = #{operation.orderId} AND user_id = #{operation.userId} AND status = 'PENDING'
            """)
    int completeUse(@Param("operation") CouponOrderOperation operation);

    @Update("""
            UPDATE coupon_order_operation SET status = 'CANCELLED', update_time = NOW()
            WHERE order_id = #{orderId} AND user_id = #{userId} AND status IN ('PENDING', 'USED')
            """)
    int cancel(@Param("orderId") Long orderId, @Param("userId") Long userId);
}
