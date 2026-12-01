package com.foodorder.notification.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.notification.dto.AdminAssistantNotificationCategoryDTO;
import com.foodorder.notification.entity.Notification;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface NotificationMapper extends BaseMapper<Notification> {

    int READ_QUERY_TIMEOUT_SECONDS = 2;

    @Select("""
            <script>
            SELECT COUNT(*)
            FROM notification
            WHERE receiver_type = #{receiverType}
              <if test="receiverId == null">
                AND receiver_id IS NULL
              </if>
              <if test="receiverId != null">
                AND receiver_id = #{receiverId}
              </if>
              AND status = 'UNREAD'
            </script>
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    long countUnread(@Param("receiverType") String receiverType,
                     @Param("receiverId") Long receiverId);

    @Select("""
            SELECT COUNT(*) FROM notification
            WHERE receiver_type = 'ADMIN' AND receiver_id IS NULL AND status = 'UNREAD'
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    long countAdminAssistantUnread();

    @Select("""
            SELECT category, COUNT(*) AS count
            FROM notification
            WHERE receiver_type = 'ADMIN' AND receiver_id IS NULL AND status = 'UNREAD'
            GROUP BY category
            ORDER BY count DESC, category ASC
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    List<AdminAssistantNotificationCategoryDTO> aggregateAdminAssistantUnreadCategories();

    @Select("""
            SELECT id, category, title, biz_type, biz_id, level, create_time
            FROM notification
            WHERE receiver_type = 'ADMIN' AND receiver_id IS NULL AND status = 'UNREAD'
            ORDER BY create_time DESC, id DESC
            LIMIT #{limit}
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    List<Notification> selectAdminAssistantUnread(@Param("limit") int limit);
}
