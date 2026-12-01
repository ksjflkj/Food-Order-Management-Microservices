package com.foodorder.seckill.service;

import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.seckill.client.OrderInternalClient;
import com.foodorder.seckill.client.ProductInternalClient;
import com.foodorder.seckill.client.dto.OrderSeckillMaterializationDTO;
import com.foodorder.seckill.client.dto.OrderSeckillMaterializeRequestDTO;
import com.foodorder.seckill.client.dto.ProductSeckillConsumptionDTO;
import com.foodorder.seckill.client.dto.SeckillStockReservationDTO;
import com.foodorder.seckill.config.SeckillProperties;
import com.foodorder.seckill.constant.SeckillMaterializeStatus;
import com.foodorder.seckill.entity.SeckillOrder;
import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;

@Service
@Slf4j
public class SeckillOrderMaterializationProcessor {
    private static final String RELEASE_NONE = "NONE";
    private static final String PENDING_PAYMENT = "PENDING_PAYMENT";

    private final SeckillOrderPersistenceService persistenceService;
    private final ProductInternalClient productClient;
    private final OrderInternalClient orderClient;
    private final SeckillStockService stockService;
    private final SeckillProperties properties;
    private final Clock clock;

    public SeckillOrderMaterializationProcessor(
            SeckillOrderPersistenceService persistenceService,
            ProductInternalClient productClient,
            OrderInternalClient orderClient,
            SeckillStockService stockService,
            SeckillProperties properties,
            Clock clock) {
        this.persistenceService = persistenceService;
        this.productClient = productClient;
        this.orderClient = orderClient;
        this.stockService = stockService;
        this.properties = properties;
        this.clock = clock;
    }

    public void process(SeckillOrder claimedOrder) {
        ClaimToken claim = claimToken(claimedOrder);
        if (claim == null) return;
        SeckillOrder order = persistenceService.findBySeckillNo(claim.seckillNo());
        if (!claim.equals(claimToken(order))) return;

        if (!isValidOrder(order)) {
            block(claim, "秒杀订单持久化事实不完整");
            return;
        }

        try {
            consumeProductReservation(order);
        } catch (RuntimeException failure) {
            retryAndThrow(claim, "商品库存消费结果未知");
            return;
        }

        Result<OrderSeckillMaterializationDTO> result;
        try {
            result = orderClient.materialize(toOrderRequest(order));
        } catch (FeignException failure) {
            if (isExplicitBusinessRejection(failure.status())) {
                recoverAfterBusinessRejection(order, claim);
            } else {
                recoverAfterUnknownPost(order, claim);
            }
            return;
        } catch (RuntimeException failure) {
            recoverAfterUnknownPost(order, claim);
            return;
        }
        if (isSuccess(result)) {
            try {
                writeMaterialized(order, claim, requireOrderResponse(result.getData(), order));
            } catch (ResponseContractException failure) {
                recoverAfterUnknownPost(order, claim);
            }
            return;
        }
        if (isExplicitBusinessRejection(result == null ? 0 : result.getCode())) {
            recoverAfterBusinessRejection(order, claim);
            return;
        }
        recoverAfterUnknownPost(order, claim);
    }

    private void consumeProductReservation(SeckillOrder order) {
        ProductSeckillConsumptionDTO request = new ProductSeckillConsumptionDTO();
        request.setSeckillNo(order.getSeckillNo());
        request.setQuantity(order.getQuantity());
        request.setOrderId(null);
        String reservationNo = "SECKILL_ACTIVITY_RESERVE_" + order.getActivityId();
        Result<SeckillStockReservationDTO> result =
                productClient.consumeSeckillReservation(reservationNo, request);
        if (!isSuccess(result)) throw new IllegalStateException("商品库存消费响应失败");
        SeckillStockReservationDTO response = result.getData();
        if (response == null || !isPositive(response.getId())
                || !reservationNo.equals(response.getReservationNo())
                || !order.getActivityId().equals(response.getActivityId())
                || !order.getDishId().equals(response.getDishId())
                || response.getReservedQuantity() == null || response.getReservedQuantity() <= 0
                || response.getConsumedQuantity() == null
                || response.getConsumedQuantity() < order.getQuantity()
                || response.getReleasedQuantity() == null || response.getReleasedQuantity() < 0
                || (long) response.getConsumedQuantity() + response.getReleasedQuantity()
                    > response.getReservedQuantity()
                || !("ACTIVE".equals(response.getStatus()) || "CLOSED".equals(response.getStatus()))
                || response.getUnlimitedStock() == null) {
            throw new IllegalStateException("商品库存消费响应不匹配");
        }
    }

    private void recoverAfterUnknownPost(SeckillOrder order, ClaimToken claim) {
        Lookup lookup = lookup(order);
        if (lookup.response() != null) {
            writeMaterialized(order, claim, lookup.response());
            return;
        }
        retryAndThrow(claim, lookup.missing()
                ? "订单创建结果未知，查询暂未找到订单"
                : "订单创建和查询结果未知");
    }

    private void recoverAfterBusinessRejection(SeckillOrder order, ClaimToken claim) {
        Lookup lookup = lookup(order);
        if (lookup.missing()) {
            if (!persistenceService.markDeterministicFailure(
                    claim.id(), claim.retryCount(), claim.leaseUntil(),
                    "订单服务明确拒绝且确认订单不存在", now())) {
                throw new IllegalStateException("物化租约已失效");
            }
            return;
        }
        if (lookup.response() != null) {
            block(claim, "订单服务报告业务冲突且已存在同源订单");
            return;
        }
        retryAndThrow(claim, "订单服务拒绝后的查询结果未知");
    }

    private Lookup lookup(SeckillOrder order) {
        try {
            Result<OrderSeckillMaterializationDTO> result =
                    orderClient.getBySeckillNo(order.getSeckillNo());
            if (isSuccess(result)) {
                return new Lookup(requireOrderResponse(result.getData(), order), false);
            }
            return new Lookup(null, result != null && result.getCode() == 404);
        } catch (FeignException failure) {
            return new Lookup(null, failure.status() == 404);
        } catch (RuntimeException failure) {
            return new Lookup(null, false);
        }
    }

    private void writeMaterialized(
            SeckillOrder order, ClaimToken claim,
            OrderSeckillMaterializationDTO response) {
        boolean completed;
        try {
            completed = persistenceService.markMaterialized(
                    order.getSeckillNo(), response.orderId(), response.orderNo(),
                    response.expireTime().withNano(0));
        } catch (RuntimeException failure) {
            retryAndThrow(claim, "标准订单已创建但本地回写失败");
            return;
        }
        if (!completed) {
            retryAndThrow(claim, "标准订单已创建但本地回写未确认");
            return;
        }
        try {
            if (!stockService.markSuccess(
                    order.getActivityId(), order.getUserId(), order.getSeckillNo(),
                    order.getQuantity(), response.orderId(), response.orderNo(),
                    response.expireTime().withNano(0))) {
                log.warn("MySQL 秒杀成功结果暂未回写 Redis: {}", order.getSeckillNo());
            }
        } catch (RuntimeException failure) {
            log.warn("MySQL 秒杀成功结果暂未回写 Redis: {}", order.getSeckillNo());
        }
    }

    private OrderSeckillMaterializationDTO requireOrderResponse(
            OrderSeckillMaterializationDTO response, SeckillOrder order) {
        if (response == null || !isPositive(response.orderId())
                || !isTextWithin(response.orderNo(), 50)
                || response.totalAmount() == null || response.totalAmount().signum() <= 0
                || response.totalAmount().compareTo(order.getAmount()) != 0
                || !PENDING_PAYMENT.equals(response.status())
                || response.expireTime() == null) {
            throw new ResponseContractException();
        }
        return response;
    }

    private OrderSeckillMaterializeRequestDTO toOrderRequest(SeckillOrder order) {
        return new OrderSeckillMaterializeRequestDTO(
                order.getSeckillNo(), order.getActivityId(), order.getActivityEndTime(),
                order.getUserId(),
                order.getMerchantId(), order.getDishId(), order.getMerchantNameSnapshot(),
                order.getDishNameSnapshot(), order.getDishImageSnapshot(), order.getQuantity(),
                order.getOriginalPriceSnapshot(), order.getSeckillPrice(), order.getAmount(),
                order.getAddressId(), order.getContactName(), order.getContactPhone(),
                order.getDeliveryAddress(), order.getRemark());
    }

    private void retryAndThrow(ClaimToken claim, String error) {
        Duration delay = retryDelay(claim.retryCount());
        LocalDateTime finishedAt = now();
        boolean recorded = persistenceService.markMaterializationRetry(
                claim.id(), claim.retryCount(), claim.leaseUntil(),
                finishedAt.plus(delay), error, finishedAt);
        if (!recorded) throw new IllegalStateException("物化租约已失效");
        throw new IllegalStateException(error);
    }

    private void block(ClaimToken claim, String error) {
        if (!persistenceService.markMaterializationBlocked(
                claim.id(), claim.retryCount(), claim.leaseUntil(), error, now())) {
            throw new IllegalStateException("物化租约已失效");
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).withNano(0);
    }

    private Duration retryDelay(int retryCount) {
        long base = properties.materializeRetryBase().toMillis();
        long max = properties.materializeRetryMax().toMillis();
        long delay = base;
        for (int i = 0; i < retryCount && delay < max; i++) {
            delay = delay > max / 2 ? max : delay * 2;
        }
        return Duration.ofMillis(Math.min(delay, max));
    }

    private static boolean isClaimedNonTerminal(SeckillOrder order) {
        if (order == null || !RELEASE_NONE.equals(order.getReleaseStatus())) return false;
        return SeckillMaterializeStatus.PENDING.equals(order.getMaterializeStatus())
                || SeckillMaterializeStatus.FAILED.equals(order.getMaterializeStatus());
    }

    private static ClaimToken claimToken(SeckillOrder order) {
        if (!isClaimedNonTerminal(order) || !isPositive(order.getId())
                || !isTextWithin(order.getSeckillNo(), 50)
                || order.getMaterializeRetryCount() == null
                || order.getMaterializeRetryCount() < 0
                || order.getMaterializeNextRetryTime() == null) {
            return null;
        }
        return new ClaimToken(
                order.getId(), order.getSeckillNo(), order.getMaterializeStatus(),
                order.getMaterializeRetryCount(),
                order.getMaterializeNextRetryTime().withNano(0));
    }

    private static boolean isValidOrder(SeckillOrder order) {
        if (!isPositive(order.getId()) || !isPositive(order.getActivityId())
                || !isPositive(order.getDishId()) || !isPositive(order.getMerchantId())
                || !isPositive(order.getUserId()) || !isPositive(order.getAddressId())
                || order.getActivityEndTime() == null
                || !isTextWithin(order.getSeckillNo(), 50)
                || !order.getSeckillNo().startsWith("SK-" + order.getActivityId() + "-")
                || !isTextWithin(order.getMerchantNameSnapshot(), 100)
                || !isTextWithin(order.getDishNameSnapshot(), 100)
                || order.getDishImageSnapshot() != null
                    && order.getDishImageSnapshot().length() > 500
                || !Integer.valueOf(1).equals(order.getQuantity())
                || !validMoney(order.getOriginalPriceSnapshot())
                || !validMoney(order.getSeckillPrice()) || !validMoney(order.getAmount())
                || order.getOriginalPriceSnapshot().compareTo(order.getSeckillPrice()) < 0
                || order.getAmount().compareTo(order.getSeckillPrice()
                    .multiply(BigDecimal.valueOf(order.getQuantity()))) != 0
                || !isTextWithin(order.getContactName(), 50)
                || order.getContactPhone() == null
                    || !order.getContactPhone().matches("^1[3-9]\\d{9}$")
                || !isTextWithin(order.getDeliveryAddress(), 255)
                || order.getRemark() != null && order.getRemark().length() > 200
                || order.getMaterializeRetryCount() == null
                    || order.getMaterializeRetryCount() < 0
                || order.getMaterializeNextRetryTime() == null) {
            return false;
        }
        String prefix = "SK-" + order.getActivityId() + "-";
        return order.getSeckillNo().length() > prefix.length()
                && !order.getSeckillNo().substring(prefix.length()).isBlank();
    }

    private static boolean validMoney(BigDecimal value) {
        if (value == null || value.signum() <= 0
                || value.compareTo(new BigDecimal("99999999.99")) > 0) return false;
        try {
            value.setScale(2, RoundingMode.UNNECESSARY);
            return true;
        } catch (ArithmeticException ignored) {
            return false;
        }
    }

    private static boolean isSuccess(Result<?> result) {
        return result != null && result.getCode() >= 200 && result.getCode() < 300
                && result.getData() != null
                && result.getOutcome() != OutcomeStatus.UNKNOWN;
    }

    private static boolean isExplicitBusinessRejection(int status) {
        return status == 400 || status == 409 || status == 422;
    }

    private static boolean isPositive(Long value) {
        return value != null && value > 0;
    }

    private static boolean isTextWithin(String value, int maxLength) {
        return value != null && !value.isBlank() && value.length() <= maxLength;
    }

    private record Lookup(OrderSeckillMaterializationDTO response, boolean missing) {
    }

    private record ClaimToken(
            Long id, String seckillNo, String status,
            int retryCount, LocalDateTime leaseUntil) {
    }

    private static final class ResponseContractException extends RuntimeException {
    }
}
