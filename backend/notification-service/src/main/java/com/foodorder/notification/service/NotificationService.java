package com.foodorder.notification.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.notification.dto.NotificationCreateDTO;
import com.foodorder.notification.dto.NotificationQueryDTO;
import com.foodorder.notification.vo.NotificationVO;

public interface NotificationService {
    NotificationVO create(NotificationCreateDTO dto);

    Page<NotificationVO> pageAdminNotifications(NotificationQueryDTO query);

    Page<NotificationVO> pageReceiverNotifications(String receiverType, Long receiverId, NotificationQueryDTO query);

    long unreadAdminCount();

    long unreadCount(String receiverType, Long receiverId);

    void markRead(Long id);

    void markRead(String receiverType, Long receiverId, Long id);

    int markAllAdminRead();

    int markAllRead(String receiverType, Long receiverId);

    int deleteAllAdminRead();

    int deleteAllRead(String receiverType, Long receiverId);
}
