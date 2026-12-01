package com.foodorder.seckill.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.foodorder.seckill.constant.SeckillMaterializeStatus;
import com.foodorder.seckill.constant.SeckillStatus;
import com.foodorder.seckill.entity.SeckillActivity;
import com.foodorder.seckill.entity.SeckillOrder;
import com.foodorder.seckill.exception.SeckillDbStockMismatchException;
import com.foodorder.seckill.exception.SeckillOrderMessageValidationException;
import com.foodorder.seckill.mapper.SeckillActivityMapper;
import com.foodorder.seckill.mapper.SeckillOrderMapper;
import com.foodorder.seckill.mq.SeckillOrderMessage;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
public class SeckillOrderPersistenceService {
    private static final String RELEASE_NONE = "NONE";

    private final SeckillActivityMapper activityMapper;
    private final SeckillOrderMapper orderMapper;

    public SeckillOrderPersistenceService(
            SeckillActivityMapper activityMapper,
            SeckillOrderMapper orderMapper) {
        this.activityMapper = activityMapper;
        this.orderMapper = orderMapper;
    }

    @Transactional(rollbackFor = Exception.class)
    public void persistOrder(SeckillOrderMessage message) {
        if (message != null
                && isTextWithin(message.getSeckillNo(), 50)
                && findBySeckillNo(message.getSeckillNo()) != null) {
            return;
        }
        requireCompleteMessage(message);

        SeckillActivity activity = activityMapper.selectByIdForUpdate(message.getActivityId());
        if (activity == null || activity.getEndTime() == null
                || "CLOSED".equals(activity.getTerminalFenceStatus())) {
            throw new SeckillDbStockMismatchException(
                    message.getActivityId(), message.getQuantity());
        }

        // (activity_id, user_id) is intentionally a non-unique index so cancelled
        // orders remain auditable. Keep the active-order fence under the activity
        // row lock, allowing a new attempt only after the prior order is cancelled.
        SeckillOrder existingOrder = findByActivityAndUser(
                message.getActivityId(), message.getUserId());
        if (existingOrder != null
                && !SeckillStatus.ORDER_CANCELLED.equals(existingOrder.getStatus())) {
            throw new DuplicateKeyException("同一活动同一用户已有未取消秒杀订单");
        }

        int updated = activityMapper.deductStockIfEnough(
                message.getActivityId(),
                message.getQuantity());
        if (updated != 1) {
            throw new SeckillDbStockMismatchException(
                    message.getActivityId(),
                    message.getQuantity());
        }

        SeckillOrder order = new SeckillOrder();
        order.setSeckillNo(message.getSeckillNo());
        order.setActivityId(message.getActivityId());
        order.setActivityEndTime(activity.getEndTime().withNano(0));
        order.setDishId(message.getDishId());
        order.setMerchantId(message.getMerchantId());
        order.setUserId(message.getUserId());
        order.setAddressId(message.getAddressId());
        order.setContactName(message.getContactName());
        order.setContactPhone(message.getContactPhone());
        order.setDeliveryAddress(message.getDeliveryAddress());
        order.setRemark(message.getRemark());
        order.setMerchantNameSnapshot(message.getMerchantName());
        order.setDishNameSnapshot(message.getDishName());
        order.setDishImageSnapshot(message.getDishImage());
        order.setOriginalPriceSnapshot(message.getOriginalPrice());
        order.setQuantity(message.getQuantity());
        order.setSeckillPrice(message.getSeckillPrice());
        order.setAmount(message.getAmount());
        order.setStatus(SeckillStatus.ORDER_CREATED);
        order.setMaterializeStatus(SeckillMaterializeStatus.PENDING);
        order.setMaterializeRetryCount(0);
        order.setReleaseStatus("NONE");
        order.setReleaseRetryCount(0);
        LocalDateTime now = LocalDateTime.now();
        order.setCreateTime(now);
        order.setUpdateTime(now);
        orderMapper.insert(order);
    }

    public SeckillOrder findBySeckillNo(String seckillNo) {
        return orderMapper.selectOne(new LambdaQueryWrapper<SeckillOrder>()
                .eq(SeckillOrder::getSeckillNo, seckillNo));
    }

    public SeckillOrder findByActivityAndUser(Long activityId, Long userId) {
        List<SeckillOrder> orders = orderMapper.selectList(
                new LambdaQueryWrapper<SeckillOrder>()
                        .eq(SeckillOrder::getActivityId, activityId)
                        .eq(SeckillOrder::getUserId, userId)
                        .orderByDesc(SeckillOrder::getId)
                        .last("LIMIT 1"));
        return orders.isEmpty() ? null : orders.get(0);
    }

    public long countAcceptedByActivity(Long activityId) {
        if (activityId == null || activityId <= 0) {
            throw new IllegalArgumentException("activityId must be positive");
        }
        return orderMapper.countAcceptedByActivity(activityId);
    }

    public boolean isCompleteMaterializedOrder(SeckillOrder order) {
        return order != null
                && SeckillMaterializeStatus.SUCCESS.equals(order.getMaterializeStatus())
                && !SeckillStatus.ORDER_CANCELLED.equals(order.getStatus())
                && RELEASE_NONE.equals(order.getReleaseStatus())
                && isPositive(order.getOrderId())
                && isTextWithin(order.getOrderNo(), 50)
                && order.getExpireTime() != null;
    }

    @Transactional(rollbackFor = Exception.class)
    public List<SeckillOrder> claimMaterializationBatch(
            LocalDateTime now, LocalDateTime leaseUntil, int limit) {
        LocalDateTime normalizedNow = normalizeTime(now);
        LocalDateTime normalizedLease = normalizeTime(leaseUntil);
        if (limit <= 0 || !normalizedLease.isAfter(normalizedNow)) {
            throw new IllegalArgumentException("Invalid materialization claim window");
        }
        List<SeckillOrder> candidates = orderMapper.selectMaterializationCandidates(
                normalizedNow, limit);
        if (candidates == null || candidates.isEmpty()) return List.of();

        List<SeckillOrder> claimed = new ArrayList<>(candidates.size());
        for (SeckillOrder candidate : candidates) {
            if (candidate == null || candidate.getId() == null
                    || candidate.getMaterializeStatus() == null
                    || candidate.getMaterializeRetryCount() == null
                    || candidate.getMaterializeRetryCount() < 0) {
                continue;
            }
            LocalDateTime oldNextRetryTime = normalizeNullableTime(
                    candidate.getMaterializeNextRetryTime());
            if (orderMapper.claimMaterialization(
                    candidate.getId(), candidate.getMaterializeStatus(),
                    candidate.getMaterializeRetryCount(), oldNextRetryTime,
                    normalizedLease, normalizedNow) == 1) {
                candidate.setMaterializeNextRetryTime(normalizedLease);
                claimed.add(candidate);
            }
        }
        return List.copyOf(claimed);
    }

    public boolean markMaterialized(
            String seckillNo, Long orderId, String orderNo, LocalDateTime expireTime) {
        if (!isTextWithin(seckillNo, 50) || !isPositive(orderId)
                || !isTextWithin(orderNo, 50) || expireTime == null) {
            throw new IllegalArgumentException("Invalid materialization result");
        }
        LocalDateTime normalizedExpireTime = normalizeTime(expireTime);
        int updated = orderMapper.markMaterialized(
                seckillNo, orderId, orderNo, normalizedExpireTime,
                LocalDateTime.now().withNano(0));
        if (updated == 1) return true;
        if (updated > 1) throw new IllegalStateException("秒杀订单物化回写影响多行");

        SeckillOrder existing = findBySeckillNo(seckillNo);
        if (existing == null) return false;
        if (SeckillMaterializeStatus.SUCCESS.equals(existing.getMaterializeStatus())
                && Objects.equals(orderId, existing.getOrderId())
                && Objects.equals(orderNo, existing.getOrderNo())
                && Objects.equals(normalizedExpireTime,
                        normalizeNullableTime(existing.getExpireTime()))) {
            return true;
        }
        if ((SeckillMaterializeStatus.PENDING.equals(existing.getMaterializeStatus())
                || SeckillMaterializeStatus.FAILED.equals(existing.getMaterializeStatus()))
                && "NONE".equals(existing.getReleaseStatus())) {
            if (existing.getOrderId() != null || existing.getOrderNo() != null
                    || existing.getExpireTime() != null) {
                throw new IllegalStateException("秒杀订单物化关联冲突");
            }
            return false;
        }
        throw new IllegalStateException("秒杀订单物化关联冲突");
    }

    public boolean markMaterializationRetry(
            Long id, int retryCount, LocalDateTime leaseUntil,
            LocalDateTime nextRetryTime, String error, LocalDateTime now) {
        return orderMapper.markMaterializationRetry(
                requirePositive(id, "id"), requireRetryCount(retryCount),
                normalizeTime(leaseUntil), normalizeTime(nextRetryTime),
                sanitizeError(error), normalizeTime(now)) == 1;
    }

    public boolean markMaterializationBlocked(
            Long id, int retryCount, LocalDateTime leaseUntil,
            String error, LocalDateTime now) {
        return orderMapper.markMaterializationBlocked(
                requirePositive(id, "id"), requireRetryCount(retryCount),
                normalizeTime(leaseUntil), sanitizeError(error), normalizeTime(now)) == 1;
    }

    public boolean markDeterministicFailure(
            Long id, int retryCount, LocalDateTime leaseUntil,
            String error, LocalDateTime now) {
        return orderMapper.markDeterministicFailure(
                requirePositive(id, "id"), requireRetryCount(retryCount),
                normalizeTime(leaseUntil), sanitizeError(error), normalizeTime(now)) == 1;
    }

    public boolean requestRelease(
            String seckillNo, Long orderId, String reason,
            String mode, LocalDateTime now) {
        if (!isTextWithin(seckillNo, 50) || !isPositive(orderId)
                || !isTextWithin(reason, 50) || !isTextWithin(mode, 20)) {
            throw new IllegalArgumentException("Invalid release identity");
        }
        int updated = orderMapper.requestRelease(
                seckillNo, orderId, reason, mode, normalizeTime(now));
        if (updated > 1) {
            throw new IllegalStateException("秒杀释放意图写入影响多行");
        }
        return updated == 1;
    }

    public boolean requestRelease(
            String seckillNo, Long orderId, LocalDateTime now) {
        return requestRelease(seckillNo, orderId, "ORDER_CANCELLED", "REOPEN", now);
    }

    @Transactional(rollbackFor = Exception.class)
    public List<SeckillOrder> claimReleaseBatch(
            LocalDateTime now, LocalDateTime leaseUntil, int limit) {
        LocalDateTime normalizedNow = normalizeTime(now);
        LocalDateTime normalizedLease = normalizeTime(leaseUntil);
        if (limit <= 0 || !normalizedLease.isAfter(normalizedNow)) {
            throw new IllegalArgumentException("Invalid release claim window");
        }
        List<SeckillOrder> candidates = orderMapper.selectReleaseCandidates(
                normalizedNow, limit);
        if (candidates == null || candidates.isEmpty()) return List.of();

        List<SeckillOrder> claimed = new ArrayList<>(candidates.size());
        for (SeckillOrder candidate : candidates) {
            if (candidate == null || candidate.getId() == null
                    || candidate.getReleaseStatus() == null
                    || candidate.getReleaseRetryCount() == null
                    || candidate.getReleaseRetryCount() < 0) {
                continue;
            }
            LocalDateTime oldNextRetryTime = normalizeNullableTime(
                    candidate.getReleaseNextRetryTime());
            if (orderMapper.claimRelease(
                    candidate.getId(), candidate.getReleaseStatus(),
                    candidate.getReleaseRetryCount(), oldNextRetryTime,
                    normalizedLease, normalizedNow) == 1) {
                candidate.setReleaseNextRetryTime(normalizedLease);
                claimed.add(candidate);
            }
        }
        return List.copyOf(claimed);
    }

    public boolean markReleaseSuccess(
            Long id, int retryCount, LocalDateTime leaseUntil,
            String mode, LocalDateTime now) {
        if (!isTextWithin(mode, 20)) {
            throw new IllegalArgumentException("Invalid release mode");
        }
        return orderMapper.markReleaseSuccess(
                requirePositive(id, "id"), requireRetryCount(retryCount),
                normalizeTime(leaseUntil), mode, normalizeTime(now)) == 1;
    }

    public boolean markReleaseSuccess(
            Long id, int retryCount, LocalDateTime leaseUntil, LocalDateTime now) {
        return markReleaseSuccess(id, retryCount, leaseUntil, "PERMANENT", now);
    }

    public boolean markReleaseRetry(
            Long id, int retryCount, LocalDateTime leaseUntil,
            LocalDateTime nextRetryTime, String error, LocalDateTime now) {
        return orderMapper.markReleaseRetry(
                requirePositive(id, "id"), requireRetryCount(retryCount),
                normalizeTime(leaseUntil), normalizeTime(nextRetryTime),
                sanitizeReleaseError(error), normalizeTime(now)) == 1;
    }

    private static void requireCompleteMessage(SeckillOrderMessage message) {
        if (message == null
                || !isTextWithin(message.getSeckillNo(), 50)
                || !isPositive(message.getActivityId())
                || !isPositive(message.getDishId())
                || !isPositive(message.getMerchantId())
                || !isPositive(message.getUserId())
                || !isPositive(message.getAddressId())
                || !isTextWithin(message.getContactName(), 50)
                || message.getContactPhone() == null
                || !message.getContactPhone().matches("^1[3-9]\\d{9}$")
                || !isTextWithin(message.getDeliveryAddress(), 255)
                || message.getRemark() != null && message.getRemark().length() > 200
                || !isTextWithin(message.getMerchantName(), 100)
                || !isTextWithin(message.getDishName(), 100)
                || message.getDishImage() != null && message.getDishImage().length() > 500
                || message.getQuantity() == null || message.getQuantity() != 1
                || message.getSeckillPrice() == null || message.getSeckillPrice().signum() <= 0
                || message.getAmount() == null || message.getAmount().signum() <= 0
                || message.getOriginalPrice() == null || message.getOriginalPrice().signum() <= 0
                || message.getOriginalPrice().compareTo(message.getSeckillPrice()) < 0
                || message.getAmount().compareTo(
                        message.getSeckillPrice().multiply(java.math.BigDecimal.valueOf(message.getQuantity()))) != 0) {
            throw new SeckillOrderMessageValidationException();
        }
    }

    private static boolean isPositive(Long value) {
        return value != null && value > 0;
    }

    private static boolean isTextWithin(String value, int maxLength) {
        return value != null && !value.isBlank() && value.length() <= maxLength;
    }

    private static Long requirePositive(Long value, String name) {
        if (!isPositive(value)) throw new IllegalArgumentException(name + " must be positive");
        return value;
    }

    private static int requireRetryCount(int retryCount) {
        if (retryCount < 0) throw new IllegalArgumentException("retryCount must not be negative");
        return retryCount;
    }

    private static LocalDateTime normalizeTime(LocalDateTime value) {
        if (value == null) throw new IllegalArgumentException("time must not be null");
        return value.withNano(0);
    }

    private static LocalDateTime normalizeNullableTime(LocalDateTime value) {
        return value == null ? null : value.withNano(0);
    }

    private static String sanitizeError(String value) {
        String sanitized = value == null || value.isBlank()
                ? "物化处理失败"
                : value.replaceAll("[\\p{Cntrl}\\r\\n\\t]+", " ").trim();
        return sanitized.length() <= 500 ? sanitized : sanitized.substring(0, 500);
    }

    private static String sanitizeReleaseError(String value) {
        String sanitized = value == null || value.isBlank()
                ? "库存释放处理失败"
                : value.replaceAll("[\\p{Cntrl}\\r\\n\\t]+", " ").trim();
        return sanitized.length() <= 500 ? sanitized : sanitized.substring(0, 500);
    }
}
