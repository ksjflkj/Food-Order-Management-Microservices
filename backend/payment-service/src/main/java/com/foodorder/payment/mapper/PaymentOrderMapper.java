package com.foodorder.payment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.payment.entity.PaymentOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PaymentOrderMapper extends BaseMapper<PaymentOrder> {

    /**
     * 按主键做当前读，供条件更新未命中后的并发终态确认使用。
     * 普通 {@code selectById} 在 REPEATABLE READ 事务中可能复用旧快照，不能证明最新状态。
     */
    @Select("SELECT * FROM payment_order WHERE id = #{id} FOR UPDATE")
    PaymentOrder selectByIdForUpdate(@Param("id") Long id);

    /**
     * 按请求号或订单号回查支付单，并对命中行加锁。
     *
     * <p>专供 insert 撞唯一键后的幂等收敛使用，必须是 {@code FOR UPDATE} 这样的「当前读」：
     * 事务运行在 REPEATABLE READ 下，冲突发生前已建立的快照里没有对手事务刚插入的那一行，
     * 普通 select 回查恒为 null，收敛逻辑会静默失效（看着幂等，实则仍抛 500）。
     *
     * <p>两个唯一键（uk_request_no / uk_order_id）任一冲突都可能发生，且 JDBC 异常里无法可靠
     * 区分是哪一个，故一次查询同时覆盖两个维度。
     */
    @Select("""
            SELECT *
            FROM payment_order
            WHERE request_no = #{requestNo} OR order_id = #{orderId}
            ORDER BY id
            LIMIT 1
            FOR UPDATE
            """)
    PaymentOrder selectByRequestNoOrOrderIdForUpdate(@Param("requestNo") String requestNo,
                                                     @Param("orderId") Long orderId);
}
