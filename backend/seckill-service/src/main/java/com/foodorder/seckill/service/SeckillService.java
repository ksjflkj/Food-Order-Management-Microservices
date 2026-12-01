package com.foodorder.seckill.service;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.seckill.constant.SeckillStatus;
import com.foodorder.seckill.dto.SeckillActivitySnapshot;
import com.foodorder.seckill.dto.SeckillPurchaseDTO;
import com.foodorder.seckill.dto.SeckillResultRecord;
import com.foodorder.seckill.entity.SeckillOrder;
import com.foodorder.seckill.mq.SeckillOrderMessage;
import com.foodorder.seckill.mq.SeckillOrderProducer;
import com.foodorder.seckill.mq.SeckillTransactionSendResult;
import com.foodorder.seckill.support.SeckillNoCodec;
import com.foodorder.seckill.vo.SeckillResultVO;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.producer.LocalTransactionState;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

@Service
@Slf4j
public class SeckillService {
    private final SeckillActivityCacheService activityCacheService;
    private final SeckillStockService stockService;
    private final SeckillOrderProducer orderProducer;
    private final SeckillNoCodec noCodec;
    private final SeckillOrderPersistenceService persistenceService;

    public SeckillService(
            SeckillActivityCacheService activityCacheService,
            SeckillStockService stockService,
            SeckillOrderProducer orderProducer,
            SeckillNoCodec noCodec,
            SeckillOrderPersistenceService persistenceService) {
        this.activityCacheService = activityCacheService;
        this.stockService = stockService;
        this.orderProducer = orderProducer;
        this.noCodec = noCodec;
        this.persistenceService = persistenceService;
    }

    public SeckillResultVO seckill(Long userId, Long activityId, SeckillPurchaseDTO dto) {
        if (userId == null || userId <= 0 || activityId == null || activityId <= 0) {
            throw new BusinessException("秒杀请求参数不完整");
        }
        requireCompletePurchase(dto);
        SeckillActivitySnapshot activity = activityCacheService.find(activityId);
        if (activity == null) {
            throw new BusinessException("活动未预热或已结束");
        }
        if (!Objects.equals(activityId, activity.id())) {
            throw new BusinessException("活动商品快照不匹配");
        }
        if (!SeckillStatus.ACTIVITY_RUNNING.equals(activity.status())) {
            throw new BusinessException(409, "活动当前不可抢购");
        }

        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(activity.startTime())) {
            throw new BusinessException("活动未开始");
        }
        if (now.isAfter(activity.endTime())) {
            throw new BusinessException("活动已结束");
        }
        requireCompleteSaleSnapshot(activity);

        int quantity = 1;
        String seckillNo = noCodec.generate(activity.id());
        SeckillOrderMessage message = new SeckillOrderMessage();
        message.setSeckillNo(seckillNo);
        message.setActivityId(activity.id());
        message.setDishId(activity.dishId());
        message.setMerchantId(activity.merchantId());
        message.setUserId(userId);
        message.setAddressId(dto.addressId());
        message.setContactName(dto.contactName());
        message.setContactPhone(dto.contactPhone());
        message.setDeliveryAddress(dto.deliveryAddress());
        message.setRemark(dto.remark());
        message.setMerchantName(activity.merchantName());
        message.setDishName(activity.dishName());
        message.setDishImage(activity.dishImage());
        message.setOriginalPrice(activity.originalPrice());
        message.setQuantity(quantity);
        message.setSeckillPrice(activity.seckillPrice());
        message.setAmount(activity.seckillPrice().multiply(BigDecimal.valueOf(quantity)));

        SeckillTransactionSendResult sendResult;
        try {
            sendResult = orderProducer.sendOrderMessage(message);
        } catch (RuntimeException ex) {
            throw busy();
        }

        if (sendResult == null || sendResult.localTransactionState() == null) {
            throw busy();
        }
        LocalTransactionState state = sendResult.localTransactionState();
        if (state == LocalTransactionState.COMMIT_MESSAGE
                || state == LocalTransactionState.UNKNOW) {
            return new SeckillResultVO(
                    seckillNo,
                    SeckillStatus.RESULT_QUEUING,
                    "排队中");
        }
        if (state != LocalTransactionState.ROLLBACK_MESSAGE) {
            throw busy();
        }

        SeckillReservationResult reservation = sendResult.reservationResult();
        if (reservation == null || reservation.status() == null) {
            throw busy();
        }
        return switch (reservation.status()) {
            case ALREADY -> {
                if (reservation.existingSeckillNo() == null
                        || reservation.existingSeckillNo().isBlank()) {
                    throw busy();
                }
                yield queryResult(userId, reservation.existingSeckillNo());
            }
            case NOT_WARMED -> throw new BusinessException("活动未预热或已结束");
            case NOT_RUNNING -> throw new BusinessException(409, "活动当前不可抢购");
            case OUT_OF_STOCK -> throw new BusinessException("已售罄");
            case COOLDOWN -> {
                long retryAfterMillis = reservation.retryAfterMillis() == null
                        ? 1000L : Math.max(1L, reservation.retryAfterMillis());
                long retryAfterSeconds = (retryAfterMillis + 999L) / 1000L;
                throw new BusinessException(
                        429, "放弃抢购后需等待" + retryAfterSeconds + "秒再试");
            }
            case RETRY_LIMIT -> throw new BusinessException(
                    409, "本场活动取消次数已达上限");
            case OK, UNKNOWN -> throw busy();
        };
    }

    public SeckillResultVO queryResult(Long userId, String seckillNo) {
        Long activityId = noCodec.parseActivityId(seckillNo);
        SeckillResultRecord redisResult = findRedisResult(activityId, seckillNo);
        if (redisResult != null) {
            requireResultOwner(userId, activityId, redisResult.userId(), redisResult.activityId());
            if (SeckillStatus.RESULT_FAILED.equals(redisResult.status())) {
                return fromRedis(redisResult);
            }
            // 快路径（审查报告秒杀-中3）：削峰后每个排队用户秒级轮询，此前 QUEUING/SUCCESS
            // 也每次回源 MySQL，500 人轮询就是 500 QPS 读压——本为兜底修复的 DB 查询成了常态路径。
            // QUEUING 直接返回：DB 已成单而 Redis 未回写的崩溃缺口由 SeckillOrderMaterializationProcessor
            // / DLQ 消费者的 markSuccess 自愈，不依赖轮询兜底。
            if (SeckillStatus.RESULT_QUEUING.equals(redisResult.status())) {
                return fromRedis(redisResult);
            }
            // SUCCESS 仅在字段完整且未过支付时限内命中快路径；过期后仍回源，
            // 让取消/释放后的终态（CANCELLED/RELEASING）由 DB 判定。
            if (SeckillStatus.RESULT_SUCCESS.equals(redisResult.status())
                    && redisResult.orderId() != null
                    && redisResult.orderNo() != null
                    && redisResult.expireTime() != null
                    && redisResult.expireTime().isAfter(LocalDateTime.now())) {
                return fromRedis(redisResult);
            }
        }

        SeckillOrder order = persistenceService.findBySeckillNo(seckillNo);
        if (order == null) {
            if (redisResult != null
                    && SeckillStatus.RESULT_QUEUING.equals(redisResult.status())) {
                return fromRedis(redisResult);
            }
            if (redisResult != null
                    && SeckillStatus.RESULT_SUCCESS.equals(redisResult.status())) {
                return failed(seckillNo);
            }
            throw new BusinessException("秒杀结果不存在");
        }
        requireResultOwner(userId, activityId, order.getUserId(), order.getActivityId());

        if (isReleaseInProgress(order)) {
            return new SeckillResultVO(
                    seckillNo,
                    "RELEASING",
                    "正在取消订单并释放秒杀库存");
        }
        if (isReleased(order)) {
            if ("MATERIALIZATION_FAILED".equals(order.getReleaseReason())) {
                return failed(seckillNo);
            }
            return new SeckillResultVO(
                    seckillNo,
                    SeckillStatus.RESULT_CANCELLED,
                    "REOPEN".equals(order.getReleaseMode())
                            ? "已放弃抢购，库存资格已释放"
                            : "秒杀订单已取消");
        }
        if (persistenceService.isCompleteMaterializedOrder(order)) {
            if (!repairRedisResult(order)) return failed(seckillNo);
            return new SeckillResultVO(
                    seckillNo,
                    SeckillStatus.RESULT_SUCCESS,
                    "秒杀成功，请及时支付",
                    order.getOrderId(),
                    order.getOrderNo(),
                    order.getExpireTime());
        }
        if (isRetryableMaterialization(order)) {
            return new SeckillResultVO(
                    seckillNo,
                    SeckillStatus.RESULT_QUEUING,
                    "排队中");
        }
        return failed(seckillNo);
    }

    private SeckillResultRecord findRedisResult(Long activityId, String seckillNo) {
        try {
            return stockService.findResult(activityId, seckillNo);
        } catch (RuntimeException failure) {
            log.warn("读取 Redis 秒杀结果失败，转为查询 MySQL: {}", seckillNo);
            return null;
        }
    }

    private boolean repairRedisResult(SeckillOrder order) {
        try {
            if (stockService.markSuccess(
                    order.getActivityId(),
                    order.getUserId(),
                    order.getSeckillNo(),
                    order.getQuantity(),
                    order.getOrderId(),
                    order.getOrderNo(),
                    order.getExpireTime())) {
                return true;
            }
        } catch (RuntimeException failure) {
            log.warn("MySQL 秒杀成功结果暂未回写 Redis: {}", order.getSeckillNo());
            return true;
        }

        SeckillResultRecord refreshed = findRedisResult(
                order.getActivityId(), order.getSeckillNo());
        return isCompatibleWithMysqlSuccess(order, refreshed);
    }

    private static void requireResultOwner(
            Long userId, Long activityId, Long storedUserId, Long storedActivityId) {
        if (!Objects.equals(userId, storedUserId)
                || !Objects.equals(activityId, storedActivityId)) {
            throw new BusinessException("秒杀结果不存在");
        }
    }

    private static boolean isCompatibleWithMysqlSuccess(
            SeckillOrder order, SeckillResultRecord result) {
        if (result == null) return true;
        if (SeckillStatus.RESULT_FAILED.equals(result.status())) return false;
        return matchesWhenPresent(result.activityId(), order.getActivityId())
                && matchesWhenPresent(result.userId(), order.getUserId())
                && matchesWhenPresent(result.orderId(), order.getOrderId())
                && matchesWhenPresent(result.orderNo(), order.getOrderNo())
                && matchesTimeWhenPresent(result.expireTime(), order.getExpireTime());
    }

    private static boolean matchesWhenPresent(Object stored, Object expected) {
        return stored == null || Objects.equals(stored, expected);
    }

    private static boolean matchesTimeWhenPresent(
            LocalDateTime stored, LocalDateTime expected) {
        return stored == null
                || expected != null
                && stored.withNano(0).equals(expected.withNano(0));
    }

    private static boolean isRetryableMaterialization(SeckillOrder order) {
        if (isReleaseInProgress(order) || isReleased(order)) {
            return false;
        }
        if ("PENDING".equals(order.getMaterializeStatus())) return true;
        return "FAILED".equals(order.getMaterializeStatus())
                && order.getMaterializeNextRetryTime() != null;
    }

    private static boolean isReleaseInProgress(SeckillOrder order) {
        return "PENDING".equals(order.getReleaseStatus())
                || "FAILED".equals(order.getReleaseStatus());
    }

    private static boolean isReleased(SeckillOrder order) {
        return SeckillStatus.ORDER_CANCELLED.equals(order.getStatus())
                || "SUCCESS".equals(order.getReleaseStatus());
    }

    private static SeckillResultVO fromRedis(SeckillResultRecord result) {
        return new SeckillResultVO(
                result.seckillNo(),
                result.status(),
                result.message(),
                result.orderId(),
                result.orderNo(),
                result.expireTime());
    }

    private static SeckillResultVO failed(String seckillNo) {
        return new SeckillResultVO(
                seckillNo,
                SeckillStatus.RESULT_FAILED,
                "秒杀失败");
    }

    private static BusinessException busy() {
        return new BusinessException(429, "秒杀火爆，请稍后重试");
    }

    private static void requireCompleteSaleSnapshot(SeckillActivitySnapshot activity) {
        if (activity.id() == null || activity.id() <= 0
                || activity.dishId() == null || activity.dishId() <= 0
                || activity.merchantId() == null || activity.merchantId() <= 0
                || activity.seckillPrice() == null || activity.seckillPrice().signum() <= 0
                || !isTextWithin(activity.merchantName(), 100)
                || !isTextWithin(activity.dishName(), 100)
                || activity.dishImage() != null && activity.dishImage().length() > 500
                || activity.originalPrice() == null || activity.originalPrice().signum() <= 0
                || activity.originalPrice().compareTo(activity.seckillPrice()) < 0) {
            throw new BusinessException("活动商品快照不完整");
        }
    }

    private static void requireCompletePurchase(SeckillPurchaseDTO dto) {
        if (dto == null
                || dto.addressId() == null || dto.addressId() <= 0
                || !isTextWithin(dto.contactName(), 50)
                || dto.contactPhone() == null || !dto.contactPhone().matches("^1[3-9]\\d{9}$")
                || !isTextWithin(dto.deliveryAddress(), 255)
                || dto.remark() != null && dto.remark().length() > 200) {
            throw new BusinessException("配送信息不完整");
        }
    }

    private static boolean isTextWithin(String value, int maxLength) {
        return value != null && !value.isBlank() && value.length() <= maxLength;
    }
}
