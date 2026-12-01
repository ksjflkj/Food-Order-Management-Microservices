package com.foodorder.marketing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.marketing.entity.PointRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PointRecordMapper extends BaseMapper<PointRecord> {
    // 调用方先锁账户，再当前读订单流水，避免 RR 的旧快照漏掉已经提交的取消记录。
    @Select("""
            SELECT * FROM point_record
            WHERE user_id = #{userId} AND change_type = #{changeType}
              AND biz_type = 'ORDER' AND biz_id = #{orderId}
            FOR UPDATE
            """)
    PointRecord selectOrderRecordForUpdate(@Param("userId") Long userId,
                                           @Param("orderId") Long orderId,
                                           @Param("changeType") String changeType);
}
