package com.foodorder.marketing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.marketing.entity.PointCreditReserve;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface PointCreditReserveMapper extends BaseMapper<PointCreditReserve> {
    @Select("""
            SELECT * FROM point_credit_reserve
            WHERE remaining_points > 0 AND next_check_at <= #{now}
            ORDER BY next_check_at, id LIMIT #{limit}
            """)
    List<PointCreditReserve> selectDue(@Param("now") LocalDateTime now, @Param("limit") int limit);

    // 领取窗口独立提交，失败来源不会持续占满首批；实际金额仍在账户锁内重新读取。
    @Update("""
            UPDATE point_credit_reserve SET next_check_at = #{nextCheckAt}
            WHERE id = #{id} AND remaining_points > 0 AND next_check_at <= #{now}
            """)
    int claim(@Param("id") Long id, @Param("now") LocalDateTime now,
              @Param("nextCheckAt") LocalDateTime nextCheckAt);

    @Select("SELECT * FROM point_credit_reserve WHERE id = #{id} FOR UPDATE")
    PointCreditReserve lock(@Param("id") Long id);

    @Select("SELECT COALESCE(SUM(remaining_points), 0) FROM point_credit_reserve WHERE user_id = #{userId}")
    long pendingPoints(@Param("userId") Long userId);
}
