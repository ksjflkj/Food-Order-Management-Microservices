package com.foodorder.authuser.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.authuser.entity.AuthAuditLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface AuthAuditLogMapper extends BaseMapper<AuthAuditLog> {
    @Select("""
            SELECT *
            FROM auth_audit_log
            WHERE user_id = #{userId}
              AND action IN ('LOGIN', 'LOGIN_FAILED')
            ORDER BY create_time DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<AuthAuditLog> selectLoginHistory(@Param("userId") Long userId,
                                          @Param("offset") int offset,
                                          @Param("limit") int limit);

    @Select("""
            SELECT COUNT(*)
            FROM auth_audit_log
            WHERE user_id = #{userId}
              AND action IN ('LOGIN', 'LOGIN_FAILED')
            """)
    long countByUserId(@Param("userId") Long userId);
}
