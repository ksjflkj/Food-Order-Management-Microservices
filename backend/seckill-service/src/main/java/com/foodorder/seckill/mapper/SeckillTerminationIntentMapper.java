package com.foodorder.seckill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.seckill.entity.SeckillTerminationIntent;
import org.apache.ibatis.annotations.*;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface SeckillTerminationIntentMapper extends BaseMapper<SeckillTerminationIntent> {
    @Select("SELECT * FROM seckill_termination_intent WHERE activity_id=#{activityId} AND request_version=#{version}")
    SeckillTerminationIntent selectByKey(@Param("activityId") Long activityId, @Param("version") Integer version);

    @Select("SELECT * FROM seckill_termination_intent WHERE id=#{id} FOR UPDATE")
    SeckillTerminationIntent selectByIdForUpdate(@Param("id") Long id);

    @Select("SELECT * FROM seckill_termination_intent WHERE status='PENDING' ORDER BY update_time,id LIMIT #{limit}")
    List<SeckillTerminationIntent> selectPending(@Param("limit") int limit);

    @Update("UPDATE seckill_termination_intent SET status=#{status},error=#{error},update_time=#{now} WHERE id=#{id} AND status='PENDING'")
    int finish(@Param("id") Long id, @Param("status") String status,
               @Param("error") String error, @Param("now") LocalDateTime now);
}
