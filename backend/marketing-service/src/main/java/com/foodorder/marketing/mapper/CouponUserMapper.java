package com.foodorder.marketing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.marketing.entity.CouponUser;
import com.foodorder.marketing.mapper.projection.CouponOwnedCount;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface CouponUserMapper extends BaseMapper<CouponUser> {

    /**
     * 查询助手使用的当前可用券：先在关联查询中完成资格过滤，再限制返回数量，
     * 避免过期券占满分页结果后把较早领取的有效券挤掉。
     */
    @Select("""
            SELECT cu.*
            FROM coupon_user cu
            INNER JOIN coupon c ON c.id = cu.coupon_id
            WHERE cu.user_id = #{userId}
              AND cu.status = 'UNUSED'
              AND c.status = 'ACTIVE'
              AND c.start_time <= #{now}
              AND c.end_time >= #{now}
            ORDER BY cu.receive_time DESC, cu.id DESC
            LIMIT #{limit}
            """)
    List<CouponUser> selectAvailable(
            @Param("userId") Long userId,
            @Param("now") LocalDateTime now,
            @Param("limit") int limit
    );

    /**
     * 只聚合当前优惠券页的持有数量，避免扫描并加载用户的全部历史持券记录。
     */
    @Select("""
            <script>
            SELECT coupon_id AS couponId, COUNT(*) AS ownedCount
            FROM coupon_user
            WHERE user_id = #{userId}
              AND coupon_id IN
              <foreach collection="couponIds" item="couponId" open="(" separator="," close=")">
                #{couponId}
              </foreach>
            GROUP BY coupon_id
            </script>
            """)
    List<CouponOwnedCount> countOwnedByCouponIds(
            @Param("userId") Long userId,
            @Param("couponIds") List<Long> couponIds
    );

    /**
     * 原子核销优惠券：仅当该券仍为 UNUSED 时才置为 USED，返回影响行数用于判断是否核销成功，
     * 防止并发下同一张券被重复抵扣。
     */
    @Update("UPDATE coupon_user SET status = 'USED', use_time = #{useTime}, order_id = #{orderId} "
            + "WHERE id = #{id} AND status = 'UNUSED'")
    int consume(@Param("id") Long id, @Param("orderId") Long orderId, @Param("useTime") LocalDateTime useTime);

    /**
     * 原子退回优惠券：仅当该券仍为 USED 时才置回 UNUSED，并清空使用痕迹。
     *
     * <p>必须走 SQL 而非 {@code updateById}：MyBatis-Plus 默认忽略实体的 null 字段，
     * 把 useTime/orderId 设为 null 再 updateById 不会生成 SET 子句，退回的券会残留
     * 已作废订单的关联（前端显示"已用于订单X"、对账时无法区分未用与已用）。
     * 必须绑定原用户和原订单：券可能已被另一次回退释放、又被新订单核销，
     * 此时只检查 USED 会把新订单的核销撤销。返回 0 表示原核销已不再占用该券。
     */
    @Update("UPDATE coupon_user SET status = 'UNUSED', use_time = NULL, order_id = NULL "
            + "WHERE id = #{id} AND user_id = #{userId} AND order_id = #{orderId} AND status = 'USED'")
    int release(@Param("id") Long id, @Param("userId") Long userId, @Param("orderId") Long orderId);

    // 订单取消后回退该订单的全部核销（兼容旧版重试曾核销多张券的记录），保留用户/订单条件。
    @Update("""
            UPDATE coupon_user SET status = 'UNUSED', use_time = NULL, order_id = NULL
            WHERE user_id = #{userId} AND order_id = #{orderId} AND status = 'USED'
            """)
    int releaseForOrder(@Param("userId") Long userId, @Param("orderId") Long orderId);
}
