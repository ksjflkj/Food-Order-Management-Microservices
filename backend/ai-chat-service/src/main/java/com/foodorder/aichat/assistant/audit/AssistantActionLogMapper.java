package com.foodorder.aichat.assistant.audit;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface AssistantActionLogMapper {
    @Insert("""
            INSERT INTO assistant_action_log (
                action_id, user_id, role, action_type, resource_type, resource_id,
                status, request_hash, summary_json, confirmation_time, execution_time,
                result_code, error_code, expires_at, created_at, updated_at
            ) VALUES (
                #{actionId}, #{userId}, #{role}, #{actionType}, #{resourceType}, #{resourceId},
                #{status}, #{requestHash}, #{summaryJson}, #{confirmationTime}, #{executionTime},
                #{resultCode}, #{errorCode}, #{expiresAt}, #{createdAt}, #{updatedAt}
            )
            """)
    int insert(AssistantActionLogEntity entity);

    @Select("""
            SELECT id,
                   action_id AS actionId,
                   user_id AS userId,
                   role,
                   action_type AS actionType,
                   resource_type AS resourceType,
                   resource_id AS resourceId,
                   status,
                   request_hash AS requestHash,
                   summary_json AS summaryJson,
                   confirmation_time AS confirmationTime,
                   execution_time AS executionTime,
                   result_code AS resultCode,
                   error_code AS errorCode,
                   expires_at AS expiresAt,
                   created_at AS createdAt,
                   updated_at AS updatedAt
            FROM assistant_action_log
            WHERE action_id = #{actionId}
            """)
    AssistantActionLogEntity selectByActionId(@Param("actionId") String actionId);

    @Update("""
            UPDATE assistant_action_log
            SET status = #{targetStatus},
                result_code = #{resultCode},
                error_code = #{errorCode},
                updated_at = #{updatedAt}
            WHERE action_id = #{actionId}
              AND user_id = #{userId}
              AND role = #{role}
              AND status = #{expectedStatus}
            """)
    int updateStatus(
            @Param("actionId") String actionId,
            @Param("userId") Long userId,
            @Param("role") String role,
            @Param("expectedStatus") String expectedStatus,
            @Param("targetStatus") String targetStatus,
            @Param("resultCode") String resultCode,
            @Param("errorCode") String errorCode,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Update("""
            UPDATE assistant_action_log
            SET status = #{targetStatus},
                summary_json = #{summaryJson},
                result_code = #{resultCode},
                error_code = #{errorCode},
                confirmation_time = CASE
                    WHEN #{targetStatus} = 'EXECUTING' THEN #{updatedAt}
                    ELSE confirmation_time
                END,
                execution_time = CASE
                    WHEN #{targetStatus} IN ('SUCCEEDED', 'FAILED', 'RETRYABLE') THEN #{updatedAt}
                    ELSE execution_time
                END,
                updated_at = #{updatedAt}
            WHERE action_id = #{actionId}
              AND user_id = #{userId}
              AND role = #{role}
              AND status = #{expectedStatus}
            """)
    int updateStatusAndSummary(
            @Param("actionId") String actionId,
            @Param("userId") Long userId,
            @Param("role") String role,
            @Param("expectedStatus") String expectedStatus,
            @Param("targetStatus") String targetStatus,
            @Param("resultCode") String resultCode,
            @Param("errorCode") String errorCode,
            @Param("summaryJson") String summaryJson,
            @Param("updatedAt") LocalDateTime updatedAt
    );
}
