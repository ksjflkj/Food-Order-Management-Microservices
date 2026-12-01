package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.order.client.MarketingInternalClient;
import com.foodorder.order.client.MerchantSettlementClient;
import com.foodorder.order.client.NotificationInternalClient;
import com.foodorder.order.client.PaymentClient;
import com.foodorder.order.client.ProductInternalClient;
import com.foodorder.order.client.dto.MerchantSettlementAdjustmentDTO;
import com.foodorder.order.client.dto.MerchantSettlementBaselineDTO;
import com.foodorder.order.client.dto.MerchantSettlementHoldDTO;
import com.foodorder.order.client.dto.MerchantSettlementHoldResultDTO;
import com.foodorder.order.client.dto.NotificationCreateDTO;
import com.foodorder.order.client.dto.PointOrderRewardV2DTO;
import com.foodorder.order.client.dto.PointRefundV2DTO;
import com.foodorder.order.client.dto.ProductPartialStockRestoreDTO;
import com.foodorder.order.config.AfterSaleCapabilities;
import com.foodorder.order.dto.AfterSaleRefundCallbackDTO;
import com.foodorder.order.entity.OrderAfterSaleEffect;
import com.foodorder.order.mapper.OrderAfterSaleEffectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** 每次远程调用前先领取一条效果；各效果有自己的租约、幂等键和失败进度。 */
@Service
@Slf4j
public class AfterSaleEffectDispatcher {
    private final OrderAfterSaleEffectMapper effects;
    private final MerchantSettlementClient merchants;
    private final PaymentClient payments;
    private final MarketingInternalClient marketing;
    private final ProductInternalClient products;
    private final NotificationInternalClient notifications;
    private final AfterSaleRefundCoordinator coordinator;
    private final Clock clock;
    private final boolean ready;

    public AfterSaleEffectDispatcher(
            OrderAfterSaleEffectMapper effects,
            MerchantSettlementClient merchants,
            PaymentClient payments,
            MarketingInternalClient marketing,
            ProductInternalClient products,
            NotificationInternalClient notifications,
            AfterSaleRefundCoordinator coordinator,
            Clock clock,
            AfterSaleCapabilities capabilities) {
        this.effects = effects;
        this.merchants = merchants;
        this.payments = payments;
        this.marketing = marketing;
        this.products = products;
        this.notifications = notifications;
        this.coordinator = coordinator;
        this.clock = clock;
        ready = capabilities.ready();
    }

    public int dispatch(int limit) {
        if (!ready) return 0;
        int succeeded = 0;
        for (OrderAfterSaleEffect effect : effects.due(now(), Math.max(1, Math.min(500, limit)))) {
            String token = UUID.randomUUID().toString();
            try {
                if (!claim(effect, token)) continue;
                execute(effect, token);
                succeeded++;
            } catch (Exception failure) {
                try {
                    fail(effect, token, failure);
                } catch (Exception persistenceFailure) {
                    log.warn(
                            "After-sale effect retry could not be saved: effectId={}",
                            effect.getId());
                }
                log.warn(
                        "After-sale effect remains pending: effectId={}, kind={}, error={}",
                        effect.getId(),
                        effect.getEffectKind(),
                        failure.getClass().getSimpleName());
            }
        }
        return succeeded;
    }

    private boolean claim(OrderAfterSaleEffect effect, String token) {
        LocalDateTime now = now();
        UpdateWrapper<OrderAfterSaleEffect> condition =
                new UpdateWrapper<OrderAfterSaleEffect>()
                        .eq("id", effect.getId())
                        .eq("retry_count", effect.getRetryCount());
        if ("PROCESSING".equals(effect.getStatus()))
            condition
                    .eq("status", "PROCESSING")
                    .eq("claim_token", effect.getClaimToken())
                    .le("claim_until", now);
        else
            condition
                    .eq("status", "PENDING")
                    .and(w -> w.isNull("next_retry_time").or().le("next_retry_time", now));
        condition
                .set("status", "PROCESSING")
                .set("claim_token", token)
                .set("claim_until", now.plusMinutes(10))
                .set("update_time", now);
        return effects.update(null, condition) == 1;
    }

    private void execute(OrderAfterSaleEffect effect, String token) {
        String kind = effect.getEffectKind();
        switch (kind) {
            case "FREEZE" -> {
                FreezePayload payload = decode(effect, FreezePayload.class);
                var response =
                        merchants.freeze(
                                new MerchantSettlementHoldDTO(
                                        payload.merchantId(),
                                        payload.orderId(),
                                        payload.afterSaleNo(),
                                        effect.getRequestNo(),
                                        payload.ruleVersion(),
                                        payload.baseline(),
                                        payload.amount()));
                success(response);
                MerchantSettlementHoldResultDTO fact = response.getData();
                if (fact == null
                        || !Objects.equals(fact.holdNo(), payload.afterSaleNo())
                        || fact.riskCents() == null
                        || fact.riskCents() != payload.amount().movePointRight(2).longValueExact()
                        || fact.frozenCents() == null
                        || fact.frozenCents() < 0
                        || fact.frozenCents() > fact.riskCents()
                        || !Set.of("FROZEN", "SHORTFALL", "PENDING_BASELINE")
                                .contains(fact.status()))
                    throw new IllegalStateException("Freeze financial evidence mismatch");
                coordinator.frozen(effect.getId(), token);
                return;
            }
            case "PAYMENT_SOURCE" -> {
                var payload = decode(effect, AfterSaleRefundCoordinator.SourcePayload.class);
                var response = payments.refundSource(payload.userId(), payload.orderId());
                success(response);
                coordinator.paymentSource(effect.getId(), token, response.getData());
                return;
            }
            case "REFUND" -> {
                var payload = decode(effect, AfterSaleRefundCoordinator.RefundPayload.class);
                var response =
                        payments.queryPartialRefund(
                                payload.userId(), payload.request().getRequestNo());
                if (response == null || response.getCode() != 200)
                    throw BusinessException.fromResult(response, "单笔退款回查未知");
                if (response.getData() == null)
                    response = payments.refundPartial(payload.userId(), payload.request());
                success(response);
                var fact = response.getData();
                var request = payload.request();
                if (fact == null || !"REFUNDED".equals(fact.getStatus()))
                    throw new BusinessException(503, "单笔退款结果未决");
                if (!Objects.equals(fact.getOrderId(), request.getOrderId())
                        || !Objects.equals(fact.getPayNo(), request.getPayNo())
                        || fact.getAmount() == null
                        || fact.getAmount().compareTo(request.getAmount()) != 0)
                    throw new IllegalStateException("Refund financial evidence mismatch");
                coordinator.refunded(
                        payload.userId(),
                        request.getOrderId(),
                        new AfterSaleRefundCallbackDTO(
                                request.getAfterSaleNo(),
                                fact.getRefundNo(),
                                request.getRequestNo(),
                                request.getPayNo(),
                                request.getPayAttempt(),
                                fact.getAmount()));
                return;
            }
            case "BASELINE" ->
                    success(
                            merchants.baseline(
                                    decode(effect, MerchantSettlementBaselineDTO.class)));
            case "MERCHANT_ADJUSTMENT" -> {
                var payload = decode(effect, MerchantSettlementAdjustmentDTO.class);
                var response = merchants.adjust(payload);
                success(response);
                var fact = response.getData();
                if (fact == null
                        || !Objects.equals(fact.afterSaleNo(), payload.afterSaleNo())
                        || fact.adjustmentCents() == null
                        || fact.adjustmentCents()
                                != payload.userRefund()
                                        .add(payload.platformSubsidyWithdrawal())
                                        .movePointRight(2)
                                        .longValueExact())
                    throw new IllegalStateException("Adjustment financial evidence mismatch");
            }
            case "POINT_AWARD" ->
                    success(
                            marketing.grantOrderRewardV2(
                                    decode(effect, PointOrderRewardV2DTO.class)));
            case "POINT_REVERSE" ->
                    success(
                            marketing.deductRefundedOrderPointsV2(
                                    decode(effect, PointRefundV2DTO.class)));
            case "COUPON_RETURN" -> {
                var payload = decode(effect, AfterSaleRefundCoordinator.CouponPayload.class);
                success(marketing.restoreCoupon(payload.userId(), payload.orderId()));
            }
            case "NOTIFY" -> {
                var payload = decode(effect, AfterSaleRefundCoordinator.NoticePayload.class);
                NotificationCreateDTO notification = new NotificationCreateDTO();
                notification.setReceiverType("USER");
                notification.setReceiverId(payload.userId());
                notification.setCategory("AFTER_SALE");
                notification.setBizType("ORDER");
                notification.setRequestNo(effect.getRequestNo());
                notification.setBizId(payload.orderId());
                notification.setTitle(payload.title());
                notification.setContent(payload.content());
                notification.setLevel("INFO");
                success(notifications.create(notification));
            }
            default -> {
                if (!kind.matches("STOCK_[1-9][0-9]*"))
                    throw new IllegalStateException("Unsupported after-sale effect");
                success(
                        products.restorePartialStock(
                                decode(effect, ProductPartialStockRestoreDTO.class)));
            }
        }
        coordinator.effectSucceeded(effect.getId(), token);
    }

    private void fail(OrderAfterSaleEffect effect, String token, Exception failure) {
        int retry = effect.getRetryCount() + 1;
        // 不持久化远程异常正文，避免网关令牌或凭证明文被带进协调表。
        effects.update(
                null,
                new UpdateWrapper<OrderAfterSaleEffect>()
                        .eq("id", effect.getId())
                        .eq("status", "PROCESSING")
                        .eq("claim_token", token)
                        .set(
                                "status",
                                failure instanceof IllegalStateException || retry >= 20
                                        ? "MANUAL_REVIEW"
                                        : "PENDING")
                        .set("claim_token", null)
                        .set("claim_until", null)
                        .set("retry_count", retry)
                        .set("next_retry_time", now().plusSeconds(Math.min(300, 5L * retry)))
                        .set(
                                "last_error",
                                effect.getEffectKind() + ":" + failure.getClass().getSimpleName())
                        .set("update_time", now()));
    }

    private static <T> T decode(OrderAfterSaleEffect effect, Class<T> type) {
        return AfterSaleEffectOutbox.decode(effect.getPayloadJson(), type);
    }

    private static void success(Result<?> response) {
        if (response == null
                || response.getCode() != 200
                || response.getOutcome() != null && response.getOutcome() != OutcomeStatus.SUCCESS)
            throw BusinessException.fromResult(response, "售后效果结果未决");
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), clock.getZone());
    }

    public record FreezePayload(
            Long merchantId,
            Long orderId,
            String afterSaleNo,
            java.math.BigDecimal amount,
            java.math.BigDecimal baseline,
            String ruleVersion) {}
}
