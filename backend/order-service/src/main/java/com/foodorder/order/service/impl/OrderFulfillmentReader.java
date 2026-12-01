package com.foodorder.order.service.impl;

import com.foodorder.order.entity.Order;
import com.foodorder.order.mapper.OrderFulfillmentMapper;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;

@Component
public class OrderFulfillmentReader {
    private final OrderFulfillmentMapper states;
    private final FulfillmentPromiseService promises;
    private final FulfillmentExceptionService exceptions;
    private final PickupCaseService pickups;
    private final FulfillmentResolutionService resolutions;

    public OrderFulfillmentReader(OrderFulfillmentMapper states) {
        this(states, null);
    }

    public OrderFulfillmentReader(
            OrderFulfillmentMapper states, FulfillmentPromiseService promises) {
        this(states, promises, null);
    }

    public OrderFulfillmentReader(
            OrderFulfillmentMapper states,
            FulfillmentPromiseService promises,
            FulfillmentExceptionService exceptions) {
        this(states, promises, exceptions, null);
    }

    public OrderFulfillmentReader(
            OrderFulfillmentMapper states,
            FulfillmentPromiseService promises,
            FulfillmentExceptionService exceptions,
            PickupCaseService pickups) {
        this(states, promises, exceptions, pickups, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public OrderFulfillmentReader(
            OrderFulfillmentMapper states,
            FulfillmentPromiseService promises,
            FulfillmentExceptionService exceptions,
            PickupCaseService pickups,
            FulfillmentResolutionService resolutions) {
        this.states = states;
        this.promises = promises;
        this.exceptions = exceptions;
        this.pickups = pickups;
        this.resolutions = resolutions;
    }

    public com.foodorder.order.vo.FulfillmentPromiseVO promise(Order order) {
        return promises == null || order == null ? null : promises.summary(order);
    }

    public boolean exceptionEnrolled(Order order) {
        return order != null && exceptions != null && exceptions.enrolled(order.getId());
    }

    public java.util.List<String> actions(
            Order order, String role, java.util.List<String> original) {
        var actions = exceptions == null ? original : exceptions.allowed(order, role, original);
        var pickupActions = pickups == null ? actions : pickups.allowed(order, role, actions);
        return resolutions == null
                ? pickupActions
                : resolutions.allowed(order, role, pickupActions);
    }

    public com.foodorder.order.vo.FulfillmentResolutionVO resolution(Order order) {
        return resolutions == null || order == null ? null : resolutions.view(order.getId());
    }

    public com.foodorder.order.vo.PickupCaseVO pickup(Order order) {
        return pickups == null || order == null ? null : pickups.view(order.getId(), false);
    }

    public com.foodorder.order.vo.FulfillmentSummaryVO assistantSummary(Order order) {
        return com.foodorder.order.vo.FulfillmentSummaryVO.from(
                order.getFulfillmentMode(),
                order.getFulfillmentVersion(),
                order.getPreparationStatus(),
                order.getDeliveryStatus(),
                order.getDeliveredTime(),
                order.getPickedUpTime(),
                order.getOpenIssueCount(),
                promise(order),
                pickup(order),
                resolution(order));
    }

    public void attach(Order order) {
        if (order == null || !Integer.valueOf(2).equals(order.getPricingVersion())) {
            return;
        }
        var state = states.selectById(order.getId());
        if (state != null) {
            OrderFulfillmentVoMapper.INSTANCE.attach(state, order);
        }
    }

    public void advance(Order order, LocalDateTime now) {
        if (!Integer.valueOf(1).equals(order.getFulfillmentVersion())) {
            return;
        }
        if (states.advanceVersion(order.getId(), order.getFulfillmentRowVersion(), now) != 1) {
            // 主状态已更新但履约版本过时：让同一本地事务回滚，禁止按旧制作阶段退资源。
            throw new FulfillmentVersionConflictException();
        }
        order.setFulfillmentRowVersion(order.getFulfillmentRowVersion() + 1);
    }
}
