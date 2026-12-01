package com.foodorder.notification.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.web.PageSupport;
import com.foodorder.notification.dto.NotificationCreateDTO;
import com.foodorder.notification.dto.NotificationQueryDTO;
import com.foodorder.notification.entity.Notification;
import com.foodorder.notification.mapper.NotificationMapper;
import com.foodorder.notification.service.NotificationService;
import com.foodorder.notification.sse.NotificationStreamPublisher;
import com.foodorder.notification.vo.NotificationVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.List;

@Service
@Slf4j
public class NotificationServiceImpl implements NotificationService {
    private static final String RECEIVER_ADMIN = "ADMIN";
    private static final String STATUS_UNREAD = "UNREAD";
    private static final String STATUS_READ = "READ";
    private static final String LEVEL_INFO = "INFO";

    private final NotificationMapper notificationMapper;
    private final NotificationStreamPublisher streamPublisher;

    public NotificationServiceImpl(NotificationMapper notificationMapper, NotificationStreamPublisher streamPublisher) {
        this.notificationMapper = notificationMapper;
        this.streamPublisher = streamPublisher;
    }

    @Override
    public NotificationVO create(NotificationCreateDTO dto) {
        LocalDateTime now = LocalDateTime.now();
        Notification notification = new Notification();
        notification.setReceiverType(defaultString(dto.getReceiverType(), RECEIVER_ADMIN));
        notification.setReceiverId(dto.getReceiverId());
        notification.setCategory(dto.getCategory());
        notification.setTitle(dto.getTitle());
        notification.setContent(dto.getContent());
        notification.setBizType(dto.getBizType());
        notification.setBizId(dto.getBizId());
        notification.setDedupeKey(resolveDedupeKey(dto, notification));
        notification.setLevel(defaultString(dto.getLevel(), LEVEL_INFO));
        notification.setStatus(STATUS_UNREAD);
        notification.setCreateTime(now);
        notification.setUpdateTime(now);
        try {
            notificationMapper.insert(notification);
        } catch (DuplicateKeyException ex) {
            // 上游 outbox 是 at-least-once 投递：同一事件重投必然再次调到这里。
            // 唯一键挡下重复后收敛为「幂等成功」并返回首次那条，既不产生重复通知，
            // 也不让调用方看到 500 而误判为失败去重试。
            Notification existing = findByDedupeKey(notification.getDedupeKey());
            if (existing != null) {
                return toVO(existing);
            }
            throw ex;
        }
        NotificationVO vo = toVO(notification);
        // 写库成功后广播到 Redis，由持有该接收人 SSE 连接的实例实时推送。
        // best-effort：即便 publisher 内部已吞异常，这里再兜一层，确保广播失败绝不影响通知落库与接口返回。
        try {
            streamPublisher.publish(vo);
        } catch (Exception ex) {
            log.warn("Failed to publish notification to SSE stream, notificationId={}, reason={}",
                    vo.getId(), ex.getMessage());
        }
        return vo;
    }

    @Override
    public Page<NotificationVO> pageAdminNotifications(NotificationQueryDTO query) {
        return pageReceiverNotifications(RECEIVER_ADMIN, null, query);
    }

    @Override
    public Page<NotificationVO> pageReceiverNotifications(String receiverType, Long receiverId, NotificationQueryDTO query) {
        long current = PageSupport.current(query.getCurrent());
        long size = PageSupport.size(query.getSize());
        LambdaQueryWrapper<Notification> wrapper = receiverWrapper(receiverType, receiverId)
                .eq(StringUtils.hasText(query.getStatus()), Notification::getStatus, query.getStatus())
                .eq(StringUtils.hasText(query.getCategory()), Notification::getCategory, query.getCategory())
                .orderByDesc(Notification::getCreateTime)
                .orderByDesc(Notification::getId);
        Page<Notification> page = notificationMapper.selectPage(new Page<>(current, size), wrapper);

        Page<NotificationVO> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        List<NotificationVO> records = page.getRecords().stream()
                .map(NotificationServiceImpl::toVO)
                .toList();
        result.setRecords(records);
        return result;
    }

    @Override
    public long unreadAdminCount() {
        return unreadCount(RECEIVER_ADMIN, null);
    }

    @Override
    public long unreadCount(String receiverType, Long receiverId) {
        return notificationMapper.countUnread(receiverType, receiverId);
    }

    @Override
    public void markRead(Long id) {
        markRead(RECEIVER_ADMIN, null, id);
    }

    @Override
    public void markRead(String receiverType, Long receiverId, Long id) {
        Notification update = new Notification();
        update.setStatus(STATUS_READ);
        update.setReadTime(LocalDateTime.now());
        update.setUpdateTime(update.getReadTime());
        notificationMapper.update(update, receiverUpdateWrapper(receiverType, receiverId)
                .eq(Notification::getId, id)
                .eq(Notification::getStatus, STATUS_UNREAD));
    }

    @Override
    public int markAllAdminRead() {
        return markAllRead(RECEIVER_ADMIN, null);
    }

    @Override
    public int markAllRead(String receiverType, Long receiverId) {
        LocalDateTime now = LocalDateTime.now();
        Notification update = new Notification();
        update.setStatus(STATUS_READ);
        update.setReadTime(now);
        update.setUpdateTime(now);
        return notificationMapper.update(update, receiverUpdateWrapper(receiverType, receiverId)
                .eq(Notification::getStatus, STATUS_UNREAD));
    }

    @Override
    public int deleteAllAdminRead() {
        return deleteAllRead(RECEIVER_ADMIN, null);
    }

    @Override
    public int deleteAllRead(String receiverType, Long receiverId) {
        return notificationMapper.delete(receiverWrapper(receiverType, receiverId)
                .eq(Notification::getStatus, STATUS_READ));
    }

    private LambdaQueryWrapper<Notification> receiverWrapper(String receiverType, Long receiverId) {
        LambdaQueryWrapper<Notification> wrapper = new LambdaQueryWrapper<Notification>()
                .eq(Notification::getReceiverType, receiverType);
        if (receiverId == null) {
            wrapper.isNull(Notification::getReceiverId);
        } else {
            wrapper.eq(Notification::getReceiverId, receiverId);
        }
        return wrapper;
    }

    private LambdaUpdateWrapper<Notification> receiverUpdateWrapper(String receiverType, Long receiverId) {
        LambdaUpdateWrapper<Notification> wrapper = new LambdaUpdateWrapper<Notification>()
                .eq(Notification::getReceiverType, receiverType);
        if (receiverId == null) {
            wrapper.isNull(Notification::getReceiverId);
        } else {
            wrapper.eq(Notification::getReceiverId, receiverId);
        }
        return wrapper;
    }

    private Notification findByDedupeKey(String dedupeKey) {
        return notificationMapper.selectOne(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getDedupeKey, dedupeKey));
    }

    /**
     * 解析通知幂等键。
     *
     * <p>调用方显式传 requestNo 时以它为准（最精确）；未传时由「收件人 + 业务对象 + 分类 + 标题」
     * 派生一个稳定签名。派生方案的意义在于：order/merchant 两个调用方共有十余处 notifyXxx，
     * 逐一穿参既啰嗦又容易漏，而它们对同一业务事件重投时上述字段完全一致、不同事件又必然不同
     * （例如同一订单的 REFUND 分类下"申请退款"/"被拒绝"/"已到账"靠 title 区分），
     * 因此无需改动任何调用方即可获得幂等。
     *
     * <p>标题参与签名意味着「同一事件改了文案」会被视作新通知，这是可接受的：
     * 宁可极端情况下多一条，也不要把两个不同事件误判成同一条而漏发。
     */
    private static String resolveDedupeKey(NotificationCreateDTO dto, Notification notification) {
        if (StringUtils.hasText(dto.getRequestNo())) {
            return dto.getRequestNo().trim();
        }
        String signature = String.join("|",
                notification.getReceiverType(),
                notification.getReceiverId() == null ? "-" : notification.getReceiverId().toString(),
                defaultString(notification.getBizType(), "-"),
                notification.getBizId() == null ? "-" : notification.getBizId().toString(),
                defaultString(notification.getCategory(), "-"),
                defaultString(notification.getTitle(), "-"));
        return "AUTO:" + sha256Hex(signature);
    }

    /** 派生键取哈希而非原文：标题/分类为中文变长文本，直接拼接会超出列长且无法建唯一索引。 */
    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private static String defaultString(String value, String defaultValue) {
        return StringUtils.hasText(value) ? value : defaultValue;
    }

    private static NotificationVO toVO(Notification notification) {
        NotificationVO vo = new NotificationVO();
        vo.setId(notification.getId());
        vo.setReceiverType(notification.getReceiverType());
        vo.setReceiverId(notification.getReceiverId());
        vo.setCategory(notification.getCategory());
        vo.setTitle(notification.getTitle());
        vo.setContent(notification.getContent());
        vo.setBizType(notification.getBizType());
        vo.setBizId(notification.getBizId());
        vo.setLevel(notification.getLevel());
        vo.setStatus(notification.getStatus());
        vo.setReadTime(notification.getReadTime());
        vo.setCreateTime(notification.getCreateTime());
        return vo;
    }
}
