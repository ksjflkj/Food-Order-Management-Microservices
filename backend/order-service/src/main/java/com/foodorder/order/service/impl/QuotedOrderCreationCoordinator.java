package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.order.client.MarketingInternalClient;
import com.foodorder.order.client.dto.CouponSnapshotUseDTO;
import com.foodorder.order.client.dto.PromotionSnapshotDTO;
import com.foodorder.order.config.OrderProperties;
import com.foodorder.order.constant.OrderSourceType;
import com.foodorder.order.dto.OrderCreateDTO;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderChargeSnapshot;
import com.foodorder.order.entity.OrderItem;
import com.foodorder.order.entity.OrderQuote;
import com.foodorder.order.mapper.CartMapper;
import com.foodorder.order.mapper.OrderChargeSnapshotMapper;
import com.foodorder.order.mapper.OrderEventOutboxMapper;
import com.foodorder.order.mapper.OrderItemAllocationMapper;
import com.foodorder.order.mapper.OrderItemMapper;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.mapper.OrderQuoteMapper;
import com.foodorder.order.util.OrderNoGenerator;
import com.foodorder.order.vo.OrderCreateVO;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@Component
public class QuotedOrderCreationCoordinator {
    private final CartMapper carts;
    private final OrderMapper orders;
    private final OrderItemMapper items;
    private final OrderQuoteMapper quotes;
    private final OrderChargeSnapshotMapper charges;
    private final OrderItemAllocationMapper allocations;
    private final OrderQuoteServiceImpl quoteService;
    private final MarketingInternalClient marketing;
    private final OrderProperties properties;
    private final Clock clock;
    private final ObjectMapper json;
    private final TransactionTemplate transactions;
    private final OrderFulfillmentCoordinator fulfillment;
    private final AfterSaleEnrollment afterSaleEnrollment;
    private final OrderEventPublisher events;
    private final OrderNoGenerator numbers = new OrderNoGenerator();

    public QuotedOrderCreationCoordinator(
            CartMapper carts,
            OrderMapper orders,
            OrderItemMapper items,
            OrderQuoteMapper quotes,
            OrderChargeSnapshotMapper charges,
            OrderItemAllocationMapper allocations,
            OrderQuoteServiceImpl quoteService,
            MarketingInternalClient marketing,
            OrderProperties properties,
            Clock clock,
            ObjectMapper json,
            PlatformTransactionManager transactionManager,
            OrderEventOutboxMapper outbox,
            OrderEventDispatchTrigger trigger) {
        this(
                carts,
                orders,
                items,
                quotes,
                charges,
                allocations,
                quoteService,
                marketing,
                properties,
                clock,
                json,
                transactionManager,
                outbox,
                trigger,
                null);
    }

    public QuotedOrderCreationCoordinator(
            CartMapper carts,
            OrderMapper orders,
            OrderItemMapper items,
            OrderQuoteMapper quotes,
            OrderChargeSnapshotMapper charges,
            OrderItemAllocationMapper allocations,
            OrderQuoteServiceImpl quoteService,
            MarketingInternalClient marketing,
            OrderProperties properties,
            Clock clock,
            ObjectMapper json,
            PlatformTransactionManager transactionManager,
            OrderEventOutboxMapper outbox,
            OrderEventDispatchTrigger trigger,
            OrderFulfillmentCoordinator fulfillment) {
        this(
                carts,
                orders,
                items,
                quotes,
                charges,
                allocations,
                quoteService,
                marketing,
                properties,
                clock,
                json,
                transactionManager,
                outbox,
                trigger,
                fulfillment,
                null);
    }

    @Autowired
    public QuotedOrderCreationCoordinator(
            CartMapper carts,
            OrderMapper orders,
            OrderItemMapper items,
            OrderQuoteMapper quotes,
            OrderChargeSnapshotMapper charges,
            OrderItemAllocationMapper allocations,
            OrderQuoteServiceImpl quoteService,
            MarketingInternalClient marketing,
            OrderProperties properties,
            Clock clock,
            ObjectMapper json,
            PlatformTransactionManager transactionManager,
            OrderEventOutboxMapper outbox,
            OrderEventDispatchTrigger trigger,
            OrderFulfillmentCoordinator fulfillment,
            AfterSaleEnrollment afterSaleEnrollment) {
        this.fulfillment = fulfillment;
        this.afterSaleEnrollment = afterSaleEnrollment;
        this.carts = carts;
        this.orders = orders;
        this.items = items;
        this.quotes = quotes;
        this.charges = charges;
        this.allocations = allocations;
        this.quoteService = quoteService;
        this.marketing = marketing;
        this.properties = properties;
        this.clock = clock;
        this.json = json;
        this.transactions = new TransactionTemplate(transactionManager);
        this.events = new OrderEventPublisher(outbox, trigger);
    }

    OrderCreateVO create(
            Long userId,
            OrderCreateDTO dto,
            String requestNo,
            String fingerprint,
            OrderRemoteGateway remote) {
        return create(userId, dto, requestNo, fingerprint, OrderSourceType.NORMAL, null, remote);
    }

    OrderCreateVO create(
            Long userId,
            OrderCreateDTO dto,
            String requestNo,
            String fingerprint,
            String sourceType,
            BigDecimal expectedPayableAmount,
            OrderRemoteGateway remote) {
        if (requestNo == null || requestNo.isBlank()) {
            throw new BusinessException("新计价订单必须提供 Idempotency-Key");
        }
        var accepted = quoteService.verifyForCreation(userId, dto, sourceType);
        if (expectedPayableAmount != null
                && expectedPayableAmount.compareTo(accepted.quote().getTotalAmount()) != 0) {
            throw new BusinessException(409, "订单金额已变化，请重新报价并确认");
        }
        Order order = insertOrder(userId, dto, requestNo, fingerprint, sourceType, accepted);
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        accepted.items()
                .forEach(
                        item ->
                                quantities.merge(
                                        item.getDishId(), item.getQuantity(), Math::addExact));
        try {
            // 资源身份和全部恢复明细已提交；未知结果也使用原 orderId 取消/回补，不换键重试核销。
            remote.deductStockQuantities(order.getId(), quantities);
            verifyCoupon(order, accepted);
            transactions.executeWithoutResult(
                    status -> {
                        if (orders.finalizeQuotedPricing(order.getId(), now()) != 1) {
                            throw new BusinessException(409, "订单状态或支付期限已变化，不能确认金额");
                        }
                        for (var cart : accepted.carts()) {
                            if (carts.deleteQuotedItemIfUnchanged(cart) != 1) {
                                throw new BusinessException(409, "购物车已变化，请重新报价并确认");
                            }
                        }
                    });
            order.setPricingFinalized(true);
        } catch (RuntimeException failure) {
            // 取消与恢复事件先持久化。事件派发失败保留重试；进程在此之前崩溃则由既有超时关单兜底。
            transactions.executeWithoutResult(
                    status -> {
                        Order update = new Order();
                        update.setStatus(OrderStatus.CANCELLED);
                        update.setUpdateTime(now());
                        int cancelled =
                                orders.update(
                                        update,
                                        new LambdaQueryWrapper<Order>()
                                                .eq(Order::getId, order.getId())
                                                .eq(Order::getStatus, OrderStatus.PENDING_PAYMENT)
                                                .eq(Order::getPricingFinalized, false)
                                                .and(
                                                        refund ->
                                                                refund.isNull(
                                                                                Order
                                                                                        ::getRefundStatus)
                                                                        .or()
                                                                        .eq(
                                                                                Order
                                                                                        ::getRefundStatus,
                                                                                RefundStatus
                                                                                        .NONE)));
                        if (cancelled == 1) {
                            order.setStatus(OrderStatus.CANCELLED);
                            order.setUpdateTime(update.getUpdateTime());
                            events.publish(order, OrderEventType.ORDER_CANCELLED);
                        }
                    });
            throw failure;
        }
        remote.notifyOrderCreated(order);
        return OrderVoMapper.INSTANCE.toCreateVO(order);
    }

    private Order insertOrder(
            Long userId,
            OrderCreateDTO dto,
            String requestNo,
            String fingerprint,
            String sourceType,
            OrderQuoteServiceImpl.PreparedQuote accepted) {
        for (int attempt = 0; attempt < 5; attempt++) {
            Order order = buildOrder(userId, dto, requestNo, fingerprint, sourceType, accepted);
            try {
                transactions.executeWithoutResult(
                        status -> {
                            OrderQuote quote =
                                    quotes.selectOwnedForUpdate(dto.getQuoteNo(), userId);
                            if (quote == null
                                    || !LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)
                                            .isBefore(quote.getExpiresAt())) {
                                throw new BusinessException(409, "报价已过期，请重新报价");
                            }
                            Order existing = findByRequest(sourceType, requestNo);
                            if (existing != null) {
                                throw new OrderCreationCoordinator.ExistingOrderRequestException(
                                        existing);
                            }
                            carts.ensureCapacityLockRow(userId);
                            carts.lockCapacityRowForUpdate(userId);
                            var current =
                                    carts.selectByUserIdForOrderForUpdate(
                                            userId, CartMapper.MAX_ITEMS_PER_USER + 1);
                            if (!accepted.quote()
                                    .getCartDigest()
                                    .equals(
                                            quoteService.cartDigest(
                                                    userId,
                                                    dto.getFulfillmentMode(),
                                                    dto.getAddressId(),
                                                    dto.getCouponId(),
                                                    current))) {
                                throw new BusinessException(409, "购物车已变化，请重新报价并确认");
                            }
                            if (orders.insert(order) != 1 || order.getId() == null) {
                                throw new BusinessException(503, "订单保存失败");
                            }
                            if (fulfillment != null) {
                                fulfillment.initialize(order);
                            }
                            if (afterSaleEnrollment != null) {
                                afterSaleEnrollment.initialize(
                                        order, accepted.facts().business().settlementRuleVersion());
                            }
                            OrderChargeSnapshot charge =
                                    OrderPricingSnapshotMapper.INSTANCE.toCharge(
                                            accepted.quote(), order.getId());
                            if (charges.insert(charge) != 1) {
                                throw new BusinessException(503, "订单费用保存失败");
                            }
                            for (int i = 0; i < accepted.items().size(); i++) {
                                OrderItem item = accepted.items().get(i);
                                item.setOrderId(order.getId());
                                if (items.insert(item) != 1 || item.getId() == null) {
                                    throw new BusinessException(503, "订单明细保存失败");
                                }
                                var allocation =
                                        OrderPricingSnapshotMapper.INSTANCE.toAllocation(
                                                accepted.facts().items().get(i),
                                                item.getId(),
                                                order.getId(),
                                                write(accepted.facts().items().get(i).units()));
                                if (allocations.insert(allocation) != 1) {
                                    throw new BusinessException(503, "订单分摊保存失败");
                                }
                            }
                        });
                return order;
            } catch (DuplicateKeyException collision) {
                Order raced = findByRequest(sourceType, requestNo);
                if (raced != null) {
                    throw new OrderCreationCoordinator.ExistingOrderRequestException(raced);
                }
                if (orders.selectOne(
                                new LambdaQueryWrapper<Order>()
                                        .eq(Order::getQuoteNo, dto.getQuoteNo()))
                        != null) {
                    throw new BusinessException(409, "该报价已用于其他下单请求，请查询原结果");
                }
            }
        }
        throw new BusinessException(503, "订单号生成冲突，请重试");
    }

    private Order buildOrder(
            Long userId,
            OrderCreateDTO dto,
            String requestNo,
            String fingerprint,
            String sourceType,
            OrderQuoteServiceImpl.PreparedQuote accepted) {
        OrderQuote quote = accepted.quote();
        Order order = new Order();
        order.setOrderNo(numbers.generate());
        order.setUserId(userId);
        order.setSourceType(sourceType);
        order.setSourceNo(requestNo);
        order.setRequestFingerprint(fingerprint);
        order.setMerchantId(quote.getMerchantId());
        order.setMerchantName(quote.getMerchantName());
        order.setQuoteNo(quote.getQuoteNo());
        order.setPricingVersion(2);
        order.setFulfillmentMode(quote.getFulfillmentMode());
        order.setOriginalAmount(
                quote.getGoodsAmount().add(quote.getPackagingFee()).add(quote.getDeliveryFee()));
        order.setDiscountAmount(quote.getMerchantDiscount().add(quote.getPlatformDiscount()));
        order.setTotalAmount(quote.getTotalAmount());
        order.setPricingFinalized(false);
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setRefundStatus(RefundStatus.NONE);
        order.setRemark(dto.getRemark());
        var address = accepted.facts().address();
        if (address != null) {
            order.setAddressId(address.addressId());
            order.setContactName(address.contactName());
            order.setContactPhone(address.contactPhone());
            order.setDeliveryAddress(
                    joinAddress(
                            address.province(),
                            address.city(),
                            address.district(),
                            address.detailAddress()));
        } else {
            if (dto.getContactName() == null
                    || dto.getContactName().isBlank()
                    || dto.getContactName().length() > 50
                    || dto.getContactPhone() == null
                    || !dto.getContactPhone().matches("^1[3-9]\\d{9}$")) {
                throw new BusinessException(400, "自提订单必须提供有效联系人及手机号");
            }
            order.setContactName(dto.getContactName());
            order.setContactPhone(dto.getContactPhone());
            order.setDeliveryAddress("门店自提");
        }
        order.setCreateTime(now());
        order.setUpdateTime(now());
        order.setExpireTime(now().plus(properties.normalPaymentTimeout()));
        return order;
    }

    private String joinAddress(String... parts) {
        StringBuilder value = new StringBuilder();
        for (String part : parts) {
            if (part != null) {
                value.append(part);
            }
        }
        if (value.length() > 300) {
            throw new BusinessException(409, "地址过长，请修改地址后重新报价");
        }
        return value.toString();
    }

    private void verifyCoupon(Order order, OrderQuoteServiceImpl.PreparedQuote accepted) {
        var expected = accepted.facts().coupon();
        if (expected == null) {
            return;
        }
        BigDecimal activity = accepted.facts().promotions().get(0).appliedDiscount();
        BigDecimal budget = accepted.quote().getGoodsAmount().subtract(activity);
        var request =
                new CouponSnapshotUseDTO(
                        order.getUserId(),
                        expected.referenceId(),
                        order.getId(),
                        order.getMerchantId(),
                        accepted.quote().getGoodsAmount(),
                        budget,
                        expected.ruleDigest());
        Result<PromotionSnapshotDTO> result = marketing.useCouponSnapshot(request);
        if (result == null) {
            throw new BusinessException(503, "优惠券核销结果未知", OutcomeStatus.UNKNOWN);
        }
        if (result.getCode() != 200 || result.getOutcome() == OutcomeStatus.UNKNOWN) {
            throw BusinessException.fromResult(result, "优惠券核销失败");
        }
        var actual = result.getData();
        BigDecimal confirmed = accepted.facts().promotions().get(1).appliedDiscount();
        if (actual == null
                || !Objects.equals(actual.kind(), expected.kind())
                || !Objects.equals(actual.referenceId(), expected.referenceId())
                || !Objects.equals(actual.bearer(), expected.bearer())
                || !Objects.equals(actual.merchantId(), expected.merchantId())
                || !Objects.equals(actual.ruleDigest(), expected.ruleDigest())
                || actual.discountAmount() == null
                || confirmed.compareTo(actual.discountAmount()) != 0) {
            throw new BusinessException(409, "实际优惠与确认报价不一致，订单已取消，请重新报价");
        }
    }

    void requirePaymentFacts(Order order) {
        if (!Integer.valueOf(2).equals(order.getPricingVersion())) {
            return;
        }
        OrderChargeSnapshot charge = charges.selectById(order.getId());
        if (!Boolean.TRUE.equals(order.getPricingFinalized())
                || charge == null
                || !Integer.valueOf(2).equals(charge.getPricingVersion())
                || !Objects.equals(order.getQuoteNo(), charge.getQuoteNo())
                || charge.getTotalAmount().compareTo(order.getTotalAmount()) != 0
                || charge.getGoodsAmount()
                                .add(charge.getPackagingFee())
                                .add(charge.getDeliveryFee())
                                .compareTo(order.getOriginalAmount())
                        != 0
                || charge.getMerchantDiscount()
                                .add(charge.getPlatformDiscount())
                                .compareTo(order.getDiscountAmount())
                        != 0) {
            throw new BusinessException(409, "订单完整费用尚未确认，不能支付");
        }
    }

    private Order findByRequest(String sourceType, String requestNo) {
        return orders.selectOne(
                new LambdaQueryWrapper<Order>()
                        .eq(Order::getSourceType, sourceType)
                        .eq(Order::getSourceNo, requestNo));
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), clock.getZone());
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("订单分摊序列化失败", exception);
        }
    }
}
