package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.config.FulfillmentPromiseCapabilities;
import com.foodorder.order.config.FulfillmentPromiseProperties;
import com.foodorder.order.config.OrderFulfillmentProperties;
import com.foodorder.order.dto.FulfillmentCommand;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderFulfillment;
import com.foodorder.order.entity.OrderFulfillmentAgreement;
import com.foodorder.order.entity.OrderFulfillmentEstimate;
import com.foodorder.order.entity.OrderFulfillmentEstimateChange;
import com.foodorder.order.entity.OrderFulfillmentPromise;
import com.foodorder.order.mapper.OrderFulfillmentAgreementMapper;
import com.foodorder.order.mapper.OrderFulfillmentEstimateChangeMapper;
import com.foodorder.order.mapper.OrderFulfillmentEstimateMapper;
import com.foodorder.order.mapper.OrderFulfillmentPromiseMapper;
import com.foodorder.order.vo.FulfillmentEstimateChangeVO;
import com.foodorder.order.vo.FulfillmentPromiseVO;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

/** 写入由履约协调器持有订单、履约锁并管理事务；本服务不在锁内调用远程服务。 */
@Service
@EnableConfigurationProperties(FulfillmentPromiseProperties.class)
public class FulfillmentPromiseService {
    private final OrderFulfillmentAgreementMapper agreements;
    private final OrderFulfillmentPromiseMapper promises;
    private final OrderFulfillmentEstimateMapper estimates;
    private final OrderFulfillmentEstimateChangeMapper changes;
    private final FulfillmentPromiseProperties properties;
    private final FulfillmentPromiseCapabilities capabilities;
    private final OrderFulfillmentProperties fulfillment;
    private final Clock clock;

    public FulfillmentPromiseService(
            OrderFulfillmentAgreementMapper agreements,
            OrderFulfillmentPromiseMapper promises,
            OrderFulfillmentEstimateMapper estimates,
            OrderFulfillmentEstimateChangeMapper changes,
            FulfillmentPromiseProperties properties,
            FulfillmentPromiseCapabilities capabilities,
            OrderFulfillmentProperties fulfillment,
            Clock clock) {
        this.agreements = agreements;
        this.promises = promises;
        this.estimates = estimates;
        this.changes = changes;
        this.properties = properties;
        this.capabilities = capabilities;
        this.fulfillment = fulfillment;
        this.clock = clock;
        if (properties.enrollmentEnabled()
                && (!fulfillment.enabled()
                        || !fulfillment.merchantIds().containsAll(properties.merchantIds()))) {
            throw new IllegalArgumentException(
                    "Fulfillment promise merchants require existing fulfillment enrollment");
        }
    }

    void initialize(Order order) {
        if (!properties.canEnroll(order.getMerchantId())) return;
        require(capabilities.ready(), "履约承诺结构尚未完整迁移");
        require(Integer.valueOf(1).equals(order.getFulfillmentVersion()), "履约承诺需要原履约协议");
        require(
                !"PICKUP".equals(order.getFulfillmentMode())
                        || fulfillment.canCreatePickup(order.getMerchantId()),
                "该门店尚未开放自提");
        var agreement = new OrderFulfillmentAgreement();
        agreement.setOrderId(order.getId());
        agreement.setAgreementVersion(1);
        agreement.setMerchantId(order.getMerchantId());
        agreement.setUserId(order.getUserId());
        agreement.setFulfillmentMode(order.getFulfillmentMode());
        agreement.setRuleVersion(properties.ruleVersion());
        agreement.setSourceZone(clock.getZone().getId());
        agreement.setMaxReadySeconds(properties.maxReadyWait().getSeconds());
        agreement.setMaxDeliverySeconds(properties.maxDeliveryWait().getSeconds());
        agreement.setEnrolledAtUtc(nowUtc());
        require(agreements.insert(agreement) == 1, "履约承诺协议保存失败");
    }

    boolean enrolled(Long orderId) {
        return capabilities.ready() && agreements.selectById(orderId) != null;
    }

    boolean accept(Order order, OrderFulfillment state, Long actorId, FulfillmentCommand command) {
        var agreement = agreement(order);
        if (agreement == null) {
            require(!command.hasPromiseTimes(), "该订单未纳入新承诺规则，请使用原预计出餐时间");
            return false;
        }
        require(
                command.estimatedReadyTime() == null
                        && command.estimatedReadyAt() == null
                        && command.estimatedDeliveryAt() == null,
                "新协议接单请填写原出餐及送达承诺");
        LocalDateTime now = nowUtc();
        LocalDateTime ready = utc(command.promisedReadyAt());
        LocalDateTime delivery = utc(command.promisedDeliveryAt());
        validateTimes(agreement, ready, delivery, now, now);
        require(promises.selectById(order.getId()) == null, "原承诺已保存，不能覆盖");
        var promise = new OrderFulfillmentPromise();
        promise.setOrderId(order.getId());
        promise.setRequestNo(command.requestNo());
        promise.setSource("MERCHANT_ACCEPT");
        promise.setAcceptedBy(actorId);
        promise.setAcceptedAtUtc(now);
        promise.setPromisedReadyAtUtc(ready);
        promise.setPromisedDeliveryAtUtc(delivery);
        require(promises.insert(promise) == 1, "原履约承诺保存失败");
        var estimate = new OrderFulfillmentEstimate();
        estimate.setOrderId(order.getId());
        estimate.setEstimateVersion(0L);
        estimate.setReadyAtUtc(ready);
        estimate.setDeliveryAtUtc(delivery);
        estimate.setUpdatedAtUtc(now);
        require(estimates.insert(estimate) == 1, "当前预计保存失败");
        state.setEstimatedReadyTime(local(ready, agreement));
        return true;
    }

    void updateEstimate(
            Order order, OrderFulfillment state, Long actorId, FulfillmentCommand command) {
        var agreement = agreement(order);
        require(agreement != null, "该订单未纳入新承诺规则");
        require(command.reason() != null && !command.reason().isBlank(), "请填写预计时间调整原因");
        require(
                command.estimatedReadyTime() == null
                        && command.promisedReadyAt() == null
                        && command.promisedDeliveryAt() == null,
                "预计调整不能改写原承诺，请使用带偏移的当前预计时间");
        var promise = promises.selectById(order.getId());
        var estimate = estimates.selectById(order.getId());
        require(promise != null && estimate != null, "接单承诺尚未保存");
        LocalDateTime now = nowUtc();
        LocalDateTime ready = utc(command.estimatedReadyAt());
        LocalDateTime delivery = utc(command.estimatedDeliveryAt());
        // 时间上限沿用接单时的原边界，不允许每次调整都从当前时刻重新延长窗口。
        if ("READY".equals(state.getPreparationStatus())) {
            require(Objects.equals(ready, estimate.getReadyAtUtc()), "已备妥阶段不能再调整预计出餐时间");
            require(
                    "DELIVERY".equals(agreement.getFulfillmentMode())
                            && delivery != null
                            && delivery.isAfter(now)
                            && !delivery.isBefore(ready)
                            && !delivery.isAfter(
                                    promise.getAcceptedAtUtc()
                                            .plusSeconds(agreement.getMaxDeliverySeconds())),
                    "送达预计应在原规则允许的未来范围内");
        } else validateTimes(agreement, ready, delivery, now, promise.getAcceptedAtUtc());
        require(
                !Objects.equals(ready, estimate.getReadyAtUtc())
                        || !Objects.equals(delivery, estimate.getDeliveryAtUtc()),
                "预计时间没有变化");
        var change = new OrderFulfillmentEstimateChange();
        change.setOrderId(order.getId());
        change.setRequestNo(command.requestNo());
        change.setEstimateVersion(estimate.getEstimateVersion() + 1);
        change.setActorType("MERCHANT");
        change.setActorId(actorId);
        change.setReason(command.reason().trim());
        change.setPreviousReadyAtUtc(estimate.getReadyAtUtc());
        change.setPreviousDeliveryAtUtc(estimate.getDeliveryAtUtc());
        change.setReadyAtUtc(ready);
        change.setDeliveryAtUtc(delivery);
        change.setCreatedAtUtc(now);
        require(changes.insert(change) == 1, "预计调整历史保存失败");
        require(
                estimates.update(
                                null,
                                new LambdaUpdateWrapper<OrderFulfillmentEstimate>()
                                        .eq(OrderFulfillmentEstimate::getOrderId, order.getId())
                                        .eq(
                                                OrderFulfillmentEstimate::getEstimateVersion,
                                                estimate.getEstimateVersion())
                                        .set(
                                                OrderFulfillmentEstimate::getEstimateVersion,
                                                change.getEstimateVersion())
                                        .set(OrderFulfillmentEstimate::getReadyAtUtc, ready)
                                        .set(OrderFulfillmentEstimate::getDeliveryAtUtc, delivery)
                                        .set(OrderFulfillmentEstimate::getUpdatedAtUtc, now))
                        == 1,
                "预计版本已变化，请刷新后重试");
        state.setEstimatedReadyTime(local(ready, agreement));
    }

    FulfillmentPromiseVO summary(Order order) {
        var agreement = agreement(order);
        if (agreement == null)
            return new FulfillmentPromiseVO(
                    false,
                    null,
                    null,
                    null,
                    "LEGACY_UNMANAGED",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);
        return FulfillmentPromiseVoMapper.INSTANCE.summary(
                agreement, promises.selectById(order.getId()), estimates.selectById(order.getId()));
    }

    List<FulfillmentEstimateChangeVO> history(Order order) {
        if (agreement(order) == null) return List.of();
        return changes
                .selectList(
                        new LambdaQueryWrapper<OrderFulfillmentEstimateChange>()
                                .eq(OrderFulfillmentEstimateChange::getOrderId, order.getId())
                                .orderByDesc(OrderFulfillmentEstimateChange::getEstimateVersion)
                                .last("LIMIT 100"))
                .stream()
                .map(FulfillmentPromiseVoMapper.INSTANCE::change)
                .toList();
    }

    private OrderFulfillmentAgreement agreement(Order order) {
        if (!capabilities.ready()) return null;
        var agreement = agreements.selectById(order.getId());
        if (agreement != null)
            require(
                    Objects.equals(agreement.getMerchantId(), order.getMerchantId())
                            && Objects.equals(agreement.getUserId(), order.getUserId())
                            && Objects.equals(
                                    agreement.getFulfillmentMode(), order.getFulfillmentMode()),
                    "履约承诺归属与订单不一致，请人工核查");
        return agreement;
    }

    private static void validateTimes(
            OrderFulfillmentAgreement agreement,
            LocalDateTime ready,
            LocalDateTime delivery,
            LocalDateTime now,
            LocalDateTime acceptedAt) {
        require(ready != null, "请明确填写带时区偏移的出餐承诺/预计时间");
        require(
                ready.isAfter(now)
                        && !ready.isAfter(acceptedAt.plusSeconds(agreement.getMaxReadySeconds())),
                "出餐时间应在原规则允许的未来范围内");
        if ("DELIVERY".equals(agreement.getFulfillmentMode())) {
            require(delivery != null, "配送订单必须明确填写带时区偏移的送达承诺/预计时间");
            require(
                    !delivery.isBefore(ready)
                            && !delivery.isAfter(
                                    acceptedAt.plusSeconds(agreement.getMaxDeliverySeconds())),
                    "送达时间不得早于出餐或超过原规则允许范围");
        } else require(delivery == null, "自提订单不能填写送达承诺");
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(
                clock.instant().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    }

    private static LocalDateTime utc(OffsetDateTime value) {
        require(value == null || value.getNano() % 1000 == 0, "承诺及预计时间最多支持微秒精度");
        return value == null ? null : LocalDateTime.ofInstant(value.toInstant(), ZoneOffset.UTC);
    }

    private static LocalDateTime local(LocalDateTime utc, OrderFulfillmentAgreement agreement) {
        return LocalDateTime.ofInstant(
                utc.toInstant(ZoneOffset.UTC), ZoneId.of(agreement.getSourceZone()));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new BusinessException(409, message);
    }
}
