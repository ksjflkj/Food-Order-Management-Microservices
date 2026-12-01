package com.foodorder.notification.service;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.notification.dto.AdminAssistantNotificationCategoryDTO;
import com.foodorder.notification.entity.Notification;
import com.foodorder.notification.mapper.NotificationMapper;
import com.foodorder.notification.vo.AdminAssistantUnreadSummaryVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AdminAssistantNotificationQueryService {
    private static final String RECEIVER_ADMIN = "ADMIN";
    private static final String STATUS_UNREAD = "UNREAD";
    private static final int MAX_LIMIT = 10;
    private static final int TITLE_LIMIT = 160;

    private final NotificationMapper notificationMapper;

    public AdminAssistantNotificationQueryService(NotificationMapper notificationMapper) {
        this.notificationMapper = notificationMapper;
    }

    @Transactional(readOnly = true)
    public AdminAssistantUnreadSummaryVO unreadSummary(Integer requestedLimit) {
        int limit = normalizeLimit(requestedLimit);
        long unreadTotal = notificationMapper.countAdminAssistantUnread();
        List<AdminAssistantNotificationCategoryDTO> aggregates =
                notificationMapper.aggregateAdminAssistantUnreadCategories();
        Map<String, Long> categoryCounts = new LinkedHashMap<>();
        if (aggregates != null) {
            for (AdminAssistantNotificationCategoryDTO aggregate : aggregates) {
                if (aggregate != null && aggregate.getCategory() != null) {
                    categoryCounts.put(aggregate.getCategory(), zero(aggregate.getCount()));
                }
            }
        }
        List<Notification> notifications = notificationMapper.selectAdminAssistantUnread(limit);
        List<AdminAssistantUnreadSummaryVO.Item> items = notifications == null ? List.of() : notifications.stream()
                .filter(notification -> notification != null && notification.getId() != null)
                .limit(limit)
                .map(this::toItem)
                .toList();
        return new AdminAssistantUnreadSummaryVO(
                Math.max(0L, unreadTotal), categoryCounts, LocalDateTime.now(), items
        );
    }

    private AdminAssistantUnreadSummaryVO.Item toItem(Notification notification) {
        return new AdminAssistantUnreadSummaryVO.Item(
                notification.getId(), safeText(notification.getCategory()), safeText(notification.getTitle()),
                safeText(notification.getBizType()), notification.getBizId(), safeText(notification.getLevel()),
                notification.getCreateTime()
        );
    }

    private int normalizeLimit(Integer limit) {
        int normalized = limit == null ? MAX_LIMIT : limit;
        if (normalized < 1 || normalized > MAX_LIMIT) {
            throw new BusinessException(400, "查询数量必须在1到10之间");
        }
        return normalized;
    }

    private String safeText(String value) {
        if (value == null || value.isBlank()) return "无";
        String compact = value.replaceAll("[\\p{Cntrl}\\r\\n\\t]+", " ")
                .replace('`', '\'').trim();
        return compact.length() <= TITLE_LIMIT ? compact : compact.substring(0, TITLE_LIMIT - 1) + "…";
    }

    private long zero(Long value) {
        return value == null ? 0L : value;
    }
}
