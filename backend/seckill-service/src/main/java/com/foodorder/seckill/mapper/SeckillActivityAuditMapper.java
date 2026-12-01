package com.foodorder.seckill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.seckill.entity.SeckillActivityAudit;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SeckillActivityAuditMapper extends BaseMapper<SeckillActivityAudit> {
    int DETAIL_QUERY_TIMEOUT_SECONDS = 2;
    int DETAIL_AUDIT_LIMIT = 100;

    @Select("""
            SELECT id, activity_id, action, from_status, to_status,
                   operator_id, operator_role, reason, create_time
            FROM seckill_activity_audit
            WHERE activity_id = #{activityId}
            ORDER BY create_time DESC, id DESC
            LIMIT #{limit}
            """)
    @Options(timeout = DETAIL_QUERY_TIMEOUT_SECONDS)
    List<SeckillActivityAudit> selectLatestByActivityId(
            @Param("activityId") Long activityId,
            @Param("limit") int limit);
}
