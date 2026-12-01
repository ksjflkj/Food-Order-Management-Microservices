package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.client.MerchantInternalClient;
import com.foodorder.order.config.OrderFulfillmentProperties;
import com.foodorder.order.dto.FulfillmentCommand;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderFulfillment;
import com.foodorder.order.entity.OrderFulfillmentAction;
import com.foodorder.order.entity.OrderFulfillmentIssue;
import com.foodorder.order.entity.OrderPickupCredential;
import com.foodorder.order.mapper.OrderEventOutboxMapper;
import com.foodorder.order.mapper.OrderFulfillmentActionMapper;
import com.foodorder.order.mapper.OrderFulfillmentIssueMapper;
import com.foodorder.order.mapper.OrderFulfillmentMapper;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.mapper.OrderPickupCredentialMapper;
import com.foodorder.order.vo.FulfillmentActionVO;
import com.foodorder.order.vo.FulfillmentHistoryVO;
import com.foodorder.order.vo.FulfillmentRemainingRefundPreviewVO;
import com.foodorder.order.vo.PickupCodeVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Set;

/** 本地状态、动作审计、核销凭据与 Outbox 在同一事务中提交。远程结算由既有 Outbox 恢复。 */
@Service
@Slf4j
public class OrderFulfillmentCoordinator {
    private static final Set<String> MERCHANT_ACTIONS =
            Set.of(
                    "ACCEPT",
                    "UPDATE_ESTIMATE",
                    "START",
                    "READY",
                    "DISPATCH",
                    "DELIVER",
                    "PICKUP",
                    "REJECT",
                    "REPORT_ISSUE",
                    "FOLLOW_UP_EXCEPTION");
    private static final Set<String> USER_ACTIONS =
            Set.of("CONFIRM", "REISSUE_CODE", "REPORT_ISSUE");
    private final OrderMapper orders;
    private final OrderFulfillmentMapper states;
    private final OrderFulfillmentActionMapper actions;
    private final OrderFulfillmentIssueMapper issues;
    private final OrderPickupCredentialMapper credentials;
    private final MerchantInternalClient merchants;
    private final OrderFulfillmentProperties properties;
    private final PickupCodeCodec codes;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final OrderEventPublisher events;
    private final AfterSaleGuard afterSaleGuard;
    private final AfterSaleService afterSales;
    private final OrderOperatingPolicyService operating;
    private final FulfillmentPromiseService promises;
    private final FulfillmentExceptionService exceptions;
    private final PickupCaseService pickups;
    private final FulfillmentResolutionService resolutions;

    public OrderFulfillmentCoordinator(
            OrderMapper orders,
            OrderFulfillmentMapper states,
            OrderFulfillmentActionMapper actions,
            OrderFulfillmentIssueMapper issues,
            OrderPickupCredentialMapper credentials,
            MerchantInternalClient merchants,
            OrderFulfillmentProperties properties,
            PickupCodeCodec codes,
            Clock clock,
            PlatformTransactionManager transactionManager,
            OrderEventOutboxMapper outbox,
            OrderEventDispatchTrigger trigger) {
        this(
                orders,
                states,
                actions,
                issues,
                credentials,
                merchants,
                properties,
                codes,
                clock,
                transactionManager,
                outbox,
                trigger,
                null);
    }

    public OrderFulfillmentCoordinator(
            OrderMapper orders,
            OrderFulfillmentMapper states,
            OrderFulfillmentActionMapper actions,
            OrderFulfillmentIssueMapper issues,
            OrderPickupCredentialMapper credentials,
            MerchantInternalClient merchants,
            OrderFulfillmentProperties properties,
            PickupCodeCodec codes,
            Clock clock,
            PlatformTransactionManager transactionManager,
            OrderEventOutboxMapper outbox,
            OrderEventDispatchTrigger trigger,
            AfterSaleGuard afterSaleGuard) {
        this(
                orders,
                states,
                actions,
                issues,
                credentials,
                merchants,
                properties,
                codes,
                clock,
                transactionManager,
                outbox,
                trigger,
                afterSaleGuard,
                null);
    }

    public OrderFulfillmentCoordinator(
            OrderMapper orders,
            OrderFulfillmentMapper states,
            OrderFulfillmentActionMapper actions,
            OrderFulfillmentIssueMapper issues,
            OrderPickupCredentialMapper credentials,
            MerchantInternalClient merchants,
            OrderFulfillmentProperties properties,
            PickupCodeCodec codes,
            Clock clock,
            PlatformTransactionManager transactionManager,
            OrderEventOutboxMapper outbox,
            OrderEventDispatchTrigger trigger,
            AfterSaleGuard afterSaleGuard,
            AfterSaleService afterSales) {
        this(
                orders,
                states,
                actions,
                issues,
                credentials,
                merchants,
                properties,
                codes,
                clock,
                transactionManager,
                outbox,
                trigger,
                afterSaleGuard,
                afterSales,
                null);
    }

    public OrderFulfillmentCoordinator(
            OrderMapper orders,
            OrderFulfillmentMapper states,
            OrderFulfillmentActionMapper actions,
            OrderFulfillmentIssueMapper issues,
            OrderPickupCredentialMapper credentials,
            MerchantInternalClient merchants,
            OrderFulfillmentProperties properties,
            PickupCodeCodec codes,
            Clock clock,
            PlatformTransactionManager transactionManager,
            OrderEventOutboxMapper outbox,
            OrderEventDispatchTrigger trigger,
            AfterSaleGuard afterSaleGuard,
            AfterSaleService afterSales,
            OrderOperatingPolicyService operating) {
        this(
                orders,
                states,
                actions,
                issues,
                credentials,
                merchants,
                properties,
                codes,
                clock,
                transactionManager,
                outbox,
                trigger,
                afterSaleGuard,
                afterSales,
                operating,
                null);
    }

    public OrderFulfillmentCoordinator(
            OrderMapper orders,
            OrderFulfillmentMapper states,
            OrderFulfillmentActionMapper actions,
            OrderFulfillmentIssueMapper issues,
            OrderPickupCredentialMapper credentials,
            MerchantInternalClient merchants,
            OrderFulfillmentProperties properties,
            PickupCodeCodec codes,
            Clock clock,
            PlatformTransactionManager transactionManager,
            OrderEventOutboxMapper outbox,
            OrderEventDispatchTrigger trigger,
            AfterSaleGuard afterSaleGuard,
            AfterSaleService afterSales,
            OrderOperatingPolicyService operating,
            FulfillmentPromiseService promises) {
        this(
                orders,
                states,
                actions,
                issues,
                credentials,
                merchants,
                properties,
                codes,
                clock,
                transactionManager,
                outbox,
                trigger,
                afterSaleGuard,
                afterSales,
                operating,
                promises,
                null);
    }

    public OrderFulfillmentCoordinator(
            OrderMapper orders,
            OrderFulfillmentMapper states,
            OrderFulfillmentActionMapper actions,
            OrderFulfillmentIssueMapper issues,
            OrderPickupCredentialMapper credentials,
            MerchantInternalClient merchants,
            OrderFulfillmentProperties properties,
            PickupCodeCodec codes,
            Clock clock,
            PlatformTransactionManager transactionManager,
            OrderEventOutboxMapper outbox,
            OrderEventDispatchTrigger trigger,
            AfterSaleGuard afterSaleGuard,
            AfterSaleService afterSales,
            OrderOperatingPolicyService operating,
            FulfillmentPromiseService promises,
            FulfillmentExceptionService exceptions) {
        this(
                orders,
                states,
                actions,
                issues,
                credentials,
                merchants,
                properties,
                codes,
                clock,
                transactionManager,
                outbox,
                trigger,
                afterSaleGuard,
                afterSales,
                operating,
                promises,
                exceptions,
                null);
    }

    public OrderFulfillmentCoordinator(
            OrderMapper orders,
            OrderFulfillmentMapper states,
            OrderFulfillmentActionMapper actions,
            OrderFulfillmentIssueMapper issues,
            OrderPickupCredentialMapper credentials,
            MerchantInternalClient merchants,
            OrderFulfillmentProperties properties,
            PickupCodeCodec codes,
            Clock clock,
            PlatformTransactionManager transactionManager,
            OrderEventOutboxMapper outbox,
            OrderEventDispatchTrigger trigger,
            AfterSaleGuard afterSaleGuard,
            AfterSaleService afterSales,
            OrderOperatingPolicyService operating,
            FulfillmentPromiseService promises,
            FulfillmentExceptionService exceptions,
            PickupCaseService pickups) {
        this(
                orders,
                states,
                actions,
                issues,
                credentials,
                merchants,
                properties,
                codes,
                clock,
                transactionManager,
                outbox,
                trigger,
                afterSaleGuard,
                afterSales,
                operating,
                promises,
                exceptions,
                pickups,
                null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public OrderFulfillmentCoordinator(
            OrderMapper orders,
            OrderFulfillmentMapper states,
            OrderFulfillmentActionMapper actions,
            OrderFulfillmentIssueMapper issues,
            OrderPickupCredentialMapper credentials,
            MerchantInternalClient merchants,
            OrderFulfillmentProperties properties,
            PickupCodeCodec codes,
            Clock clock,
            PlatformTransactionManager transactionManager,
            OrderEventOutboxMapper outbox,
            OrderEventDispatchTrigger trigger,
            AfterSaleGuard afterSaleGuard,
            AfterSaleService afterSales,
            OrderOperatingPolicyService operating,
            FulfillmentPromiseService promises,
            FulfillmentExceptionService exceptions,
            PickupCaseService pickups,
            FulfillmentResolutionService resolutions) {
        this.orders = orders;
        this.states = states;
        this.actions = actions;
        this.issues = issues;
        this.credentials = credentials;
        this.merchants = merchants;
        this.properties = properties;
        this.codes = codes;
        this.clock = clock;
        this.transactions = new TransactionTemplate(transactionManager);
        this.events = new OrderEventPublisher(outbox, trigger);
        this.afterSaleGuard = afterSaleGuard;
        this.afterSales = afterSales;
        this.operating = operating;
        this.promises = promises;
        this.exceptions = exceptions;
        this.pickups = pickups;
        this.resolutions = resolutions;
    }

    void initialize(Order order) {
        if (!properties.canCreate(order.getMerchantId())) {
            return;
        }
        if ("PICKUP".equals(order.getFulfillmentMode())
                && !properties.canCreatePickup(order.getMerchantId())) {
            throw new BusinessException(409, "该门店尚未开放自提");
        }
        OrderFulfillment state = new OrderFulfillment();
        state.setOrderId(order.getId());
        state.setFulfillmentVersion(1);
        state.setRowVersion(0L);
        state.setFulfillmentMode(order.getFulfillmentMode());
        state.setPreparationStatus("NOT_STARTED");
        state.setDeliveryStatus("NOT_READY");
        state.setOpenIssueCount(0);
        state.setCreateTime(now());
        state.setUpdateTime(now());
        require(states.insert(state) == 1, "履约记录保存失败");
        OrderFulfillmentVoMapper.INSTANCE.attach(state, order);
        if (promises != null) {
            promises.initialize(order);
        }
        if (exceptions != null) {
            exceptions.initialize(order);
        }
        if (pickups != null) {
            pickups.initialize(order);
        }
    }

    public FulfillmentActionVO execute(
            String actorType,
            Long actorId,
            Long orderId,
            String action,
            FulfillmentCommand command) {
        return execute(actorType, actorId, orderId, action, command, false);
    }

    void compatibility(String actorType, Long actorId, Long orderId, String action) {
        execute(
                actorType,
                actorId,
                orderId,
                action,
                new FulfillmentCommand(
                        "compat-" + action.toLowerCase(), null, null, null, null, null),
                true);
    }

    private FulfillmentActionVO execute(
            String actorType,
            Long actorId,
            Long orderId,
            String action,
            FulfillmentCommand command,
            boolean compatibility) {
        validateCommand(command, compatibility);
        require(
                !command.hasPromiseTimes() || Set.of("ACCEPT", "UPDATE_ESTIMATE").contains(action),
                "该动作不接受承诺或预计时间参数");
        boolean followup = FulfillmentExceptionService.ACTIONS.contains(action);
        boolean pickupAction = PickupCaseService.action(action);
        boolean resolutionAction = FulfillmentResolutionService.ACTIONS.contains(action);
        require(command.resolution() == null || resolutionAction, "该动作不接受售后处置参数");
        require(command.pickup() == null || pickupAction, "该动作不接受自提案件参数");
        require(
                command.exception() == null
                        || followup
                        || Set.of("REPORT_ISSUE", "RESOLVE_ISSUE").contains(action),
                "该动作不接受异常处理参数");
        require(
                ("MERCHANT".equals(actorType) && MERCHANT_ACTIONS.contains(action))
                        || ("USER".equals(actorType) && USER_ACTIONS.contains(action))
                        || ("ADMIN".equals(actorType)
                                && (followup
                                        || Set.of("REPORT_ISSUE", "RESOLVE_ISSUE")
                                                .contains(action)))
                        || pickupAction && PickupCaseService.permitted(actorType, action)
                        || resolutionAction
                                && ("ADMIN".equals(actorType)
                                        || Set.of("USER", "MERCHANT").contains(actorType)
                                                && !"REFUND_FULFILLMENT_REMAINING".equals(action)),
                "无权执行该履约动作");
        Order authorized = authorize(actorType, actorId, orderId);
        // 原请求已提交时不重新解释远程聊天事实；摘要和身份仍在锁内核验。
        boolean replay =
                pickupAction
                        && actions.selectCount(
                                        new LambdaQueryWrapper<OrderFulfillmentAction>()
                                                .eq(OrderFulfillmentAction::getOrderId, orderId)
                                                .eq(
                                                        OrderFulfillmentAction::getRequestNo,
                                                        command.requestNo()))
                                > 0;
        String verification =
                pickups == null || replay
                        ? null
                        : pickups.preflight(
                                authorized, actorType, actorId, action, command.pickup());
        return transactions.execute(
                tx -> {
                    Order order = orders.lockById(orderId);
                    require(
                            order != null
                                    && Objects.equals(
                                            order.getMerchantId(), authorized.getMerchantId())
                                    && Objects.equals(order.getUserId(), authorized.getUserId()),
                            "订单归属已变化");
                    OrderFulfillment state = states.lock(orderId);
                    require(state != null, "该订单使用历史履约流程");
                    OrderFulfillmentAction previous =
                            actions.selectOne(
                                    new LambdaQueryWrapper<OrderFulfillmentAction>()
                                            .eq(OrderFulfillmentAction::getOrderId, orderId)
                                            .eq(
                                                    OrderFulfillmentAction::getRequestNo,
                                                    command.requestNo()));
                    String keyVersion =
                            command.pickupCode() == null
                                    ? null
                                    : previous == null
                                            ? codes.activeVersion()
                                            : previous.getRequestKeyVersion();
                    String digest =
                            fingerprint(actorType, actorId, action, command, order, keyVersion);
                    if (previous != null) {
                        require(previous.getRequestDigest().equals(digest), "同一请求标识不能改变动作或参数");
                        return OrderFulfillmentVoMapper.INSTANCE.action(previous);
                    }
                    require(
                            compatibility
                                    || Objects.equals(
                                            command.expectedVersion(), state.getRowVersion()),
                            "履约版本已变化，请刷新后重试");
                    OrderFulfillmentVoMapper.INSTANCE.attach(state, order);
                    boolean resolveExisting =
                            "RESOLVE_ISSUE".equals(action)
                                    && "ADMIN".equals(actorType)
                                    && command.issueId() != null;
                    if ("REPORT_ISSUE".equals(action)
                            && FulfillmentExceptionService.terminal(order.getStatus()))
                        throw new BusinessException(409, "订单已结束，请通过原售后或人工渠道提交诉求");
                    require(
                            resolutionAction
                                    || pickupAction
                                    || followup
                                    || resolveExisting
                                    || OrderFulfillmentPolicy.allowed(
                                                    order,
                                                    actorType,
                                                    promises != null && promises.enrolled(orderId))
                                            .contains(action),
                            "当前订单不可执行该履约动作");
                    require(
                            resolutionAction
                                    || pickupAction
                                    || followup
                                    || resolveExisting
                                    || !FulfillmentExceptionService.terminal(order.getStatus()),
                            "订单已结束");
                    if (Set.of(
                                    "REPORT_ISSUE",
                                    "RESOLVE_ISSUE",
                                    "CONFIRM",
                                    "PICKUP",
                                    "RESTORE_PICKUP",
                                    "REISSUE_CODE",
                                    "REFUND_FULFILLMENT_REMAINING")
                            .contains(action)) requireBlockingConsistent(state);
                    String eventType = null;
                    String denial = null;
                    Instant actionInstant = clock.instant();
                    LocalDateTime now = LocalDateTime.ofInstant(actionInstant, clock.getZone());
                    // 争议记录允许与退款并存，其他履约动作必须通过退款阻断检查。
                    if (!resolutionAction
                            && (!pickupAction
                                    || Set.of(
                                                    "RESTORE_PICKUP",
                                                    "PROPOSE_PICKUP_RESCHEDULE",
                                                    "CONFIRM_PICKUP_RESCHEDULE")
                                            .contains(action))
                            && !followup
                            && !Set.of("REPORT_ISSUE", "RESOLVE_ISSUE").contains(action)) {
                        require(!RefundStatus.isBlocking(order.getRefundStatus()), "退款处理中，不能继续履约");
                        require(
                                afterSaleGuard == null || !afterSaleGuard.active(orderId),
                                "独立售后处理中，不能继续履约");
                    }
                    switch (action) {
                        case "ACCEPT" -> {
                            require(
                                    OrderStatus.PAID.equals(order.getStatus())
                                            && RefundStatus.NONE.equals(
                                                    RefundStatus.normalize(
                                                            order.getRefundStatus())),
                                    "当前订单不可接单");
                            if (promises == null
                                    || !promises.accept(order, state, actorId, command)) {
                                require(!command.hasPromiseTimes(), "新承诺能力尚未安装");
                                LocalDateTime estimate =
                                        command.estimatedReadyTime() == null
                                                ? now.plusMinutes(30)
                                                : command.estimatedReadyTime();
                                require(
                                        estimate.isAfter(now)
                                                && !estimate.isAfter(now.plusHours(24)),
                                        "预计出餐时间应在未来 24 小时内");
                                state.setEstimatedReadyTime(estimate);
                            }
                            order.setStatus(OrderStatus.ACCEPTED);
                            eventType = OrderEventType.ORDER_ACCEPTED;
                        }
                        case "UPDATE_ESTIMATE" -> {
                            require(promises != null, "新承诺能力尚未安装");
                            promises.updateEstimate(order, state, actorId, command);
                        }
                        case "START" -> {
                            require(
                                    OrderStatus.ACCEPTED.equals(order.getStatus())
                                            && "NOT_STARTED".equals(state.getPreparationStatus()),
                                    "当前订单不可开始制作");
                            state.setPreparationStatus("PREPARING");
                            state.setPreparationStartedTime(now);
                            eventType = OrderEventType.ORDER_PREPARATION_STARTED;
                        }
                        case "READY" -> {
                            require(
                                    OrderStatus.ACCEPTED.equals(order.getStatus())
                                            && "PREPARING".equals(state.getPreparationStatus()),
                                    "开始制作后才能完成出餐");
                            state.setPreparationStatus("READY");
                            order.setStatus(OrderStatus.READY_FOR_RECEIPT);
                            order.setReadyTime(now);
                            state.setDeliveryStatus(
                                    "PICKUP".equals(state.getFulfillmentMode())
                                            ? "WAIT_PICKUP"
                                            : "WAIT_DISPATCH");
                            if ("PICKUP".equals(state.getFulfillmentMode())) {
                                issueCode(order, 1, now);
                            }
                            eventType = OrderEventType.ORDER_READY_FOR_RECEIPT;
                        }
                        case "DISPATCH" -> {
                            require(
                                    OrderStatus.READY_FOR_RECEIPT.equals(order.getStatus())
                                            && "WAIT_DISPATCH".equals(state.getDeliveryStatus()),
                                    "当前订单不可配送");
                            state.setDeliveryStatus("DELIVERING");
                            state.setDispatchedTime(now);
                            eventType = OrderEventType.ORDER_DISPATCHED;
                        }
                        case "DELIVER" -> {
                            require(
                                    OrderStatus.READY_FOR_RECEIPT.equals(order.getStatus())
                                            && "DELIVERING".equals(state.getDeliveryStatus()),
                                    "当前订单不可标记送达");
                            state.setDeliveryStatus("DELIVERED");
                            state.setDeliveredTime(now);
                            eventType = OrderEventType.ORDER_DELIVERED;
                        }
                        case "CONFIRM" -> {
                            require(
                                    "DELIVERY".equals(state.getFulfillmentMode())
                                            && "DELIVERED".equals(state.getDeliveryStatus()),
                                    "送达后才能确认收货");
                            require(state.getOpenIssueCount() == 0, "存在未解决的履约争议");
                            require(
                                    exceptions == null || exceptions.completionAllowed(orderId),
                                    "存在未完成的结构化争议处理");
                            complete(order, now);
                            eventType = OrderEventType.ORDER_COMPLETED;
                        }
                        case "PICKUP" -> {
                            require(
                                    "WAIT_PICKUP".equals(state.getDeliveryStatus())
                                            && OrderStatus.READY_FOR_RECEIPT.equals(
                                                    order.getStatus()),
                                    "当前订单不可自提核销");
                            require(state.getOpenIssueCount() == 0, "存在未解决的履约争议");
                            require(
                                    exceptions == null || exceptions.completionAllowed(orderId),
                                    "存在未完成的结构化争议处理");
                            OrderPickupCredential credential = credentials.selectById(orderId);
                            require(
                                    credential != null && credential.getConsumedAt() == null,
                                    "自提凭据不可用");
                            denial = pickups == null ? null : pickups.deliveryDenial(order, state);
                            if (denial != null) {
                                /* 原保留期判断与凭据消耗共用订单锁。 */
                            } else if (!now.isBefore(credential.getExpiresAt())) {
                                denial = "自提码已过期，请让用户重新签发";
                            } else if (credential.getLockedUntil() != null
                                    && now.isBefore(credential.getLockedUntil())) {
                                denial = "自提码校验已锁定，请稍后再试";
                            } else if (!codes.matches(
                                    orderId,
                                    order.getMerchantId(),
                                    credential,
                                    command.pickupCode())) {
                                if (credential.getLockedUntil() != null) {
                                    credential.setFailureCount(0);
                                    credential.setLockedUntil(null);
                                }
                                credential.setFailureCount(credential.getFailureCount() + 1);
                                if (credential.getFailureCount()
                                        >= properties.pickupMaxAttempts()) {
                                    credential.setLockedUntil(
                                            now.plus(properties.pickupLockDuration()));
                                }
                                require(
                                        credentials.update(
                                                        credential,
                                                        new com.baomidou.mybatisplus.core.conditions
                                                                                .update
                                                                                .LambdaUpdateWrapper<
                                                                        OrderPickupCredential>()
                                                                .eq(
                                                                        OrderPickupCredential
                                                                                ::getOrderId,
                                                                        orderId)
                                                                .set(
                                                                        OrderPickupCredential
                                                                                ::getLockedUntil,
                                                                        credential
                                                                                .getLockedUntil()))
                                                == 1,
                                        "核销尝试保存失败");
                                denial = "自提码错误";
                            } else {
                                credential.setConsumedAt(now);
                                require(credentials.updateById(credential) == 1, "自提核销保存失败");
                                state.setDeliveryStatus("PICKED_UP");
                                state.setPickedUpTime(now);
                                complete(order, now);
                                eventType = OrderEventType.ORDER_COMPLETED;
                            }
                        }
                        case "REISSUE_CODE" -> {
                            require(
                                    "WAIT_PICKUP".equals(state.getDeliveryStatus()),
                                    "当前订单不可重新签发自提码");
                            OrderPickupCredential old = credentials.selectById(orderId);
                            require(old != null && old.getConsumedAt() == null, "自提凭据不可用");
                            require(
                                    state.getOpenIssueCount() == 0
                                            && (exceptions == null
                                                    || exceptions.completionAllowed(orderId)),
                                    "存在未解决的履约争议");
                            denial = pickups == null ? null : pickups.deliveryDenial(order, state);
                            if (denial == null)
                                issueCode(order, Math.addExact(old.getGeneration(), 1), now);
                        }
                        case "REJECT" -> {
                            require(
                                    (OrderStatus.PAID.equals(order.getStatus())
                                                    || OrderStatus.ACCEPTED.equals(
                                                            order.getStatus()))
                                            && "NOT_STARTED".equals(state.getPreparationStatus()),
                                    "开始制作后不能拒单");
                            requireReason(command.reason());
                            if (afterSaleGuard != null
                                    && afterSaleGuard.eligibility(orderId, false).enrolled()) {
                                require(afterSales != null, "独立售后拒单能力未安装");
                                // 拒单及剩余方案同事务保存；支付离线时由独立效果取得原支付身份并恢复。
                                afterSales.rejectRemaining(
                                        order,
                                        state,
                                        actorId,
                                        command.requestNo(),
                                        digest,
                                        command.reason().trim());
                                order.setRefundReason(command.reason().trim());
                            } else {
                                order.setRefundOriginStatus(order.getStatus());
                                order.setRefundStatus(RefundStatus.PROCESSING);
                                order.setRefundReason(command.reason().trim());
                                order.setRefundTime(now);
                                eventType = OrderEventType.ORDER_PAYMENT_REFUND_REQUESTED;
                            }
                        }
                        case "REPORT_ISSUE" -> {
                            if (exceptions != null) exceptions.assertCanReport(orderId);
                            requireReason(command.reason());
                            require(state.getOpenIssueCount() < 10, "未解决争议数量已达上限");
                            OrderFulfillmentIssue issue = new OrderFulfillmentIssue();
                            issue.setOrderId(orderId);
                            issue.setReporterType(actorType);
                            issue.setReporterId(actorId);
                            issue.setReason(command.reason().trim());
                            issue.setStatus("OPEN");
                            issue.setResponsibleType("MERCHANT");
                            issue.setResponsibleId(order.getMerchantId());
                            issue.setCreateTime(now);
                            require(issues.insert(issue) == 1, "争议记录保存失败");
                            if (exceptions != null) exceptions.reported(order, issue, command);
                            else require(command.exception() == null, "结构化异常能力尚未安装");
                            state.setOpenIssueCount(state.getOpenIssueCount() + 1);
                            eventType = OrderEventType.ORDER_FULFILLMENT_ISSUE;
                        }
                        case "RESOLVE_ISSUE" -> {
                            requireReason(command.reason());
                            OrderFulfillmentIssue issue =
                                    command.issueId() == null
                                            ? null
                                            : issues.selectById(command.issueId());
                            require(
                                    issue != null
                                            && orderId.equals(issue.getOrderId())
                                            && "OPEN".equals(issue.getStatus()),
                                    "该争议不存在或已解决");
                            if (exceptions != null)
                                exceptions.resolving(order, issue, actorId, command);
                            else require(command.exception() == null, "结构化异常能力尚未安装");
                            issue.setStatus("RESOLVED");
                            issue.setResolution(command.reason().trim());
                            issue.setResolvedBy(actorId);
                            issue.setResolvedTime(now);
                            require(issues.updateById(issue) == 1, "争议处理保存失败");
                            state.setOpenIssueCount(state.getOpenIssueCount() - 1);
                            eventType = OrderEventType.ORDER_FULFILLMENT_ISSUE;
                        }
                        case "CLAIM_EXCEPTION",
                                "RELEASE_EXCEPTION",
                                "TAKEOVER_EXCEPTION",
                                "FOLLOW_UP_EXCEPTION" -> {
                            require(exceptions != null, "异常跟进能力尚未安装");
                            exceptions.handle(order, actorType, actorId, action, command);
                        }
                        case "CONTACT_PICKUP",
                                "VERIFY_PICKUP_CONTACT",
                                "PROPOSE_PICKUP_RESCHEDULE",
                                "CONFIRM_PICKUP_RESCHEDULE",
                                "REJECT_PICKUP_RESCHEDULE",
                                "RECORD_PICKUP_DISPOSITION",
                                "RESTORE_PICKUP",
                                "CLAIM_PICKUP_CASE",
                                "RELEASE_PICKUP_CASE",
                                "TAKEOVER_PICKUP_CASE" -> {
                            require(pickups != null, "自提案件能力尚未安装");
                            pickups.handle(
                                    order,
                                    state,
                                    actorType,
                                    actorId,
                                    action,
                                    command,
                                    verification);
                        }
                        case "LINK_FULFILLMENT_AFTER_SALE",
                                "REFUND_FULFILLMENT_REMAINING",
                                "RECORD_FULFILLMENT_COMPENSATION" -> {
                            require(resolutions != null, "履约售后处置能力尚未安装");
                            resolutions.handle(
                                    order, state, actorType, actorId, action, command, digest);
                        }
                        default -> throw new BusinessException(400, "不支持的履约动作");
                    }
                    // 错码也是已确认结果；提交计数和审计，不能抛异常回滚猜码预算。
                    if (exceptions != null)
                        exceptions.afterAction(
                                order, state, action, actorId, command, actionInstant);
                    if (pickups != null) pickups.afterAction(order, state, action, actorId);
                    persist(order, state, now);
                    OrderFulfillmentAction audit = new OrderFulfillmentAction();
                    audit.setOrderId(orderId);
                    audit.setRequestNo(command.requestNo());
                    audit.setAction(action);
                    audit.setActorType(actorType);
                    audit.setActorId(actorId);
                    audit.setRequestDigest(digest);
                    audit.setRequestKeyVersion(keyVersion);
                    audit.setResultingVersion(state.getRowVersion());
                    audit.setResultStatus(denial == null ? "APPLIED" : "DENIED");
                    audit.setResultMessage(denial);
                    audit.setCreateTime(now);
                    require(actions.insert(audit) == 1, "动作审计保存失败");
                    if (eventType != null) {
                        events.publish(order, eventType);
                    }
                    // 首次响应也使用数据库实际保存的时间精度，与原请求回查/回放一致。
                    return OrderFulfillmentVoMapper.INSTANCE.action(
                            actions.selectById(audit.getId()));
                });
    }

    public PickupCodeVO pickupCode(Long userId, Long orderId) {
        authorize("USER", userId, orderId);
        return transactions.execute(
                tx -> {
                    Order order = orders.lockById(orderId);
                    OrderFulfillment state = states.lock(orderId);
                    require(
                            state != null
                                    && "WAIT_PICKUP".equals(state.getDeliveryStatus())
                                    && OrderStatus.READY_FOR_RECEIPT.equals(order.getStatus())
                                    && !RefundStatus.isBlocking(order.getRefundStatus()),
                            "当前订单不可查看自提码");
                    requireBlockingConsistent(state);
                    require(
                            state.getOpenIssueCount() == 0
                                    && (exceptions == null || exceptions.completionAllowed(orderId))
                                    && (afterSaleGuard == null || !afterSaleGuard.active(orderId)),
                            "履约争议或售后处理中，不能查看自提码");
                    require(
                            pickups == null || pickups.deliveryDenial(order, state) == null,
                            "餐品保留期已届满或不可交付，请平台核查");
                    OrderPickupCredential credential = credentials.selectById(orderId);
                    require(
                            credential != null
                                    && credential.getConsumedAt() == null
                                    && now().isBefore(credential.getExpiresAt()),
                            "自提码已过期，请重新签发");
                    return new PickupCodeVO(
                            orderId,
                            codes.code(orderId, order.getMerchantId(), credential),
                            credential.getExpiresAt(),
                            credential.getGeneration());
                });
    }

    public FulfillmentHistoryVO history(String actorType, Long actorId, Long orderId) {
        Order order = authorize(actorType, actorId, orderId);
        return new FulfillmentHistoryVO(
                actions
                        .selectList(
                                new LambdaQueryWrapper<OrderFulfillmentAction>()
                                        .eq(OrderFulfillmentAction::getOrderId, orderId)
                                        .orderByDesc(OrderFulfillmentAction::getId)
                                        .last("LIMIT 100"))
                        .stream()
                        .map(OrderFulfillmentVoMapper.INSTANCE::action)
                        .toList(),
                issues
                        .selectList(
                                new LambdaQueryWrapper<OrderFulfillmentIssue>()
                                        .eq(OrderFulfillmentIssue::getOrderId, orderId)
                                        .orderByDesc(OrderFulfillmentIssue::getId)
                                        .last("LIMIT 100"))
                        .stream()
                        .map(OrderFulfillmentVoMapper.INSTANCE::issue)
                        .toList(),
                promises == null ? null : promises.summary(order),
                promises == null ? java.util.List.of() : promises.history(order),
                exceptions == null ? null : exceptions.history(order, actorType, actorId),
                pickups == null ? null : pickups.view(orderId, true),
                resolutions == null ? null : resolutions.view(orderId));
    }

    public FulfillmentActionVO requestResult(
            String actorType, Long actorId, Long orderId, String requestNo) {
        authorize(actorType, actorId, orderId);
        require(requestNo != null && requestNo.matches("[A-Za-z0-9_-]{1,64}"), "请求标识无效");
        OrderFulfillmentAction action =
                actions.selectOne(
                        new LambdaQueryWrapper<OrderFulfillmentAction>()
                                .eq(OrderFulfillmentAction::getOrderId, orderId)
                                .eq(OrderFulfillmentAction::getRequestNo, requestNo)
                                .eq(OrderFulfillmentAction::getActorType, actorType)
                                .eq(OrderFulfillmentAction::getActorId, actorId));
        return action == null ? null : OrderFulfillmentVoMapper.INSTANCE.action(action);
    }

    public FulfillmentRemainingRefundPreviewVO previewRemainingRefund(
            Long actorId, Long orderId, com.foodorder.order.dto.FulfillmentResolutionInput input) {
        var authorized = authorize("ADMIN", actorId, orderId);
        require(resolutions != null, "履约售后处置能力尚未安装");
        return transactions.execute(
                tx -> {
                    var order = orders.lockById(orderId);
                    var state = states.lock(orderId);
                    require(state != null, "原履约协议不存在");
                    requireBlockingConsistent(state);
                    require(
                            order != null
                                    && Objects.equals(
                                            order.getMerchantId(), authorized.getMerchantId())
                                    && Objects.equals(order.getUserId(), authorized.getUserId()),
                            "订单归属已变化");
                    return resolutions.preview(order, actorId, input);
                });
    }

    public int runTimers(LocalDateTime now) {
        int changed = runAcceptTimers(now);
        var candidates =
                pickups != null && pickups.ready()
                        ? new java.util.ArrayList<>(
                                states.dueWithoutPickupCases(
                                        now.minus(properties.pickupWaitTimeout()),
                                        now.minus(properties.deliveredConfirmTimeout()),
                                        properties.autoConfirmEnabled(),
                                        operating != null && operating.ready(),
                                        properties.batchSize()))
                        : operating != null && operating.ready()
                                ? new java.util.ArrayList<>(
                                        states.dueLegacy(
                                                now.minus(properties.pickupWaitTimeout()),
                                                now.minus(properties.deliveredConfirmTimeout()),
                                                properties.autoConfirmEnabled(),
                                                properties.batchSize()))
                                : new java.util.ArrayList<>(
                                        states.due(
                                                now.minus(properties.pickupWaitTimeout()),
                                                now.minus(properties.deliveredConfirmTimeout()),
                                                properties.autoConfirmEnabled(),
                                                properties.batchSize()));
        if (operating != null && properties.autoConfirmEnabled()) {
            for (Long id : operating.deliveredCandidates(now, properties.batchSize())) {
                var state = states.selectById(id);
                if (state != null) candidates.add(state);
            }
        }
        for (var candidate : candidates) {
            try {
                Boolean applied =
                        transactions.execute(
                                tx -> {
                                    Order order = orders.lockById(candidate.getOrderId());
                                    OrderFulfillment state = states.lock(candidate.getOrderId());
                                    if (order == null
                                            || state == null
                                            || !OrderStatus.READY_FOR_RECEIPT.equals(
                                                    order.getStatus())
                                            || RefundStatus.isBlocking(order.getRefundStatus())
                                            || afterSaleGuard != null
                                                    && afterSaleGuard.active(order.getId())) {
                                        return false;
                                    }
                                    String event;
                                    if ("WAIT_PICKUP".equals(state.getDeliveryStatus())
                                            && state.getPickupRemindedTime() == null
                                            && (pickups == null || !pickups.enrolled(order.getId()))
                                            && order.getReadyTime() != null
                                            && !order.getReadyTime()
                                                    .isAfter(
                                                            now.minus(
                                                                    properties
                                                                            .pickupWaitTimeout()))) {
                                        state.setPickupRemindedTime(now);
                                        event = OrderEventType.ORDER_PICKUP_REMINDER;
                                    } else if (properties.autoConfirmEnabled()
                                            && "DELIVERED".equals(state.getDeliveryStatus())
                                            && state.getOpenIssueCount() == 0
                                            && !state.getDeliveredTime()
                                                    .isAfter(
                                                            now.minus(
                                                                    operating != null
                                                                                    && operating
                                                                                            .enrolled(
                                                                                                    order
                                                                                                            .getId())
                                                                            ? java.time.Duration
                                                                                    .ofHours(24)
                                                                            : properties
                                                                                    .deliveredConfirmTimeout()))) {
                                        if (issues.selectCount(
                                                                new LambdaQueryWrapper<
                                                                                OrderFulfillmentIssue>()
                                                                        .eq(
                                                                                OrderFulfillmentIssue
                                                                                        ::getOrderId,
                                                                                order.getId())
                                                                        .eq(
                                                                                OrderFulfillmentIssue
                                                                                        ::getStatus,
                                                                                "OPEN"))
                                                        != 0
                                                || exceptions != null
                                                        && !exceptions.completionAllowed(
                                                                order.getId())) return false;
                                        if (operating != null
                                                && operating.enrolled(order.getId())
                                                && !operating.noticeSucceeded(
                                                        order.getId(),
                                                        OrderEventType.ORDER_DELIVERED))
                                            return false;
                                        complete(order, now);
                                        event = OrderEventType.ORDER_COMPLETED;
                                    } else {
                                        return false;
                                    }
                                    if (exceptions != null) exceptions.reconcile(order, state);
                                    persist(order, state, now);
                                    OrderFulfillmentAction audit = new OrderFulfillmentAction();
                                    audit.setOrderId(order.getId());
                                    audit.setRequestNo("timer-" + event);
                                    audit.setAction(
                                            OrderEventType.ORDER_COMPLETED.equals(event)
                                                    ? "AUTO_CONFIRM"
                                                    : "PICKUP_REMINDER");
                                    audit.setActorType("SYSTEM");
                                    audit.setActorId(0L);
                                    audit.setRequestDigest("0".repeat(64));
                                    audit.setResultingVersion(state.getRowVersion());
                                    audit.setResultStatus("APPLIED");
                                    audit.setCreateTime(now);
                                    require(actions.insert(audit) == 1, "超时动作审计保存失败");
                                    events.publish(order, event);
                                    return true;
                                });
                if (Boolean.TRUE.equals(applied)) {
                    changed++;
                }
            } catch (Exception failure) {
                log.warn("履约超时任务失败，orderId={}", candidate.getOrderId());
            }
        }
        return changed;
    }

    private int runAcceptTimers(LocalDateTime now) {
        if (operating == null || !operating.ready()) return 0;
        int changed = 0;
        for (Long id : operating.acceptCandidates(now, properties.batchSize())) {
            try {
                Boolean applied =
                        transactions.execute(
                                tx -> {
                                    Order order = orders.lockById(id);
                                    OrderFulfillment state = states.lock(id);
                                    if (order == null
                                            || state == null
                                            || !OrderStatus.PAID.equals(order.getStatus())
                                            || !"NOT_STARTED".equals(state.getPreparationStatus())
                                            || state.getOpenIssueCount() > 0
                                            || RefundStatus.isBlocking(order.getRefundStatus())
                                            || afterSaleGuard == null
                                            || afterSaleGuard.active(id)) return false;
                                    LocalDateTime paid = operating.paidAt(id);
                                    if (paid == null || paid.isAfter(now.minusMinutes(5)))
                                        return false;
                                    String action;
                                    if (!paid.isAfter(now.minusMinutes(10))
                                            && operating.noticeSucceeded(
                                                    id, OrderEventType.ORDER_PAID)) {
                                        require(afterSales != null, "经营超时退款能力未安装");
                                        afterSales.rejectRemaining(
                                                order,
                                                state,
                                                0L,
                                                "timer-accept-timeout",
                                                "0".repeat(64),
                                                "支付后10分钟未接单，系统关闭并退款");
                                        action = "ACCEPT_TIMEOUT";
                                    } else {
                                        if (!operating.remind(id, now)) return false;
                                        events.publish(order, OrderEventType.ORDER_ACCEPT_REMINDER);
                                        action = "ACCEPT_REMINDER";
                                    }
                                    persist(order, state, now);
                                    var audit = new OrderFulfillmentAction();
                                    audit.setOrderId(id);
                                    audit.setRequestNo("timer-" + action);
                                    audit.setAction(action);
                                    audit.setActorType("SYSTEM");
                                    audit.setActorId(0L);
                                    audit.setRequestDigest("0".repeat(64));
                                    audit.setResultingVersion(state.getRowVersion());
                                    audit.setResultStatus("APPLIED");
                                    audit.setCreateTime(now);
                                    require(actions.insert(audit) == 1, "经营超时动作保存失败");
                                    return true;
                                });
                if (Boolean.TRUE.equals(applied)) changed++;
            } catch (Exception failure) {
                log.warn("未接单超时处理失败，orderId={}", id);
            }
        }
        return changed;
    }

    private Order authorize(String actorType, Long actorId, Long id) {
        require(actorId != null && actorId > 0, "未登录");
        Order order = orders.selectById(id);
        require(order != null, "订单不存在");
        if ("USER".equals(actorType)) {
            if (!actorId.equals(order.getUserId())) {
                throw new BusinessException(403, "无权操作该订单");
            }
        } else if ("MERCHANT".equals(actorType)) {
            var response = merchants.listActiveMerchantIds(actorId);
            if (response == null
                    || response.getCode() != 200
                    || response.getData() == null
                    || response.getOutcome() != null
                            && response.getOutcome()
                                    != com.foodorder.common.result.OutcomeStatus.SUCCESS) {
                throw BusinessException.fromResult(response, "无法确认该订单的商家权限");
            }
            if (!response.getData().contains(order.getMerchantId())) {
                throw new BusinessException(403, "无权操作该订单");
            }
        } else {
            require("ADMIN".equals(actorType), "无权操作该订单");
        }
        return order;
    }

    private void persist(Order order, OrderFulfillment state, LocalDateTime now) {
        order.setUpdateTime(now);
        require(orders.updateById(order) == 1, "订单更新失败");
        Long previousVersion = state.getRowVersion();
        state.setRowVersion(previousVersion + 1);
        state.setUpdateTime(now);
        require(
                states.update(
                                state,
                                new LambdaQueryWrapper<OrderFulfillment>()
                                        .eq(OrderFulfillment::getOrderId, state.getOrderId())
                                        .eq(OrderFulfillment::getRowVersion, previousVersion))
                        == 1,
                "履约版本已变化");
        OrderFulfillmentVoMapper.INSTANCE.attach(state, order);
    }

    private void issueCode(Order order, int generation, LocalDateTime now) {
        OrderPickupCredential credential = new OrderPickupCredential();
        credential.setOrderId(order.getId());
        credential.setKeyVersion(codes.activeVersion());
        credential.setNonce(codes.nonce());
        credential.setGeneration(generation);
        credential.setFailureCount(0);
        credential.setExpiresAt(now.plus(properties.pickupCodeTtl()));
        credential.setCreateTime(now);
        credential.setVerificationDigest(
                codes.verification(
                        order.getId(),
                        order.getMerchantId(),
                        credential,
                        codes.code(order.getId(), order.getMerchantId(), credential)));
        if (generation == 1) {
            require(credentials.insert(credential) == 1, "自提凭据保存失败");
        } else {
            // 显式清空旧锁定窗口，MyBatis 默认忽略 null 字段。
            require(
                    credentials.deleteById(order.getId()) == 1
                            && credentials.insert(credential) == 1,
                    "自提凭据重新签发失败");
        }
    }

    private String fingerprint(
            String actorType,
            Long actorId,
            String action,
            FulfillmentCommand command,
            Order order,
            String keyVersion) {
        // 不将自提码写入审计或可离线枚举的摘要；使用请求级 HMAC，再散列其他参数。
        String proof =
                command.pickupCode() == null
                        ? ""
                        : codes.requestProof(
                                keyVersion,
                                order.getId(),
                                order.getMerchantId(),
                                command.requestNo(),
                                command.pickupCode());
        String input =
                actorType
                        + "|"
                        + actorId
                        + "|"
                        + action
                        + "|"
                        + command.expectedVersion()
                        + "|"
                        + encode(command.reason())
                        + "|"
                        + command.estimatedReadyTime()
                        + "|"
                        + command.issueId()
                        + "|"
                        + proof;
        // 旧请求的字节序列保持不变，已提交的历史请求仍能按原摘要回放。
        if (command.hasPromiseTimes()) {
            input +=
                    "|promise-v1|"
                            + instant(command.promisedReadyAt())
                            + "|"
                            + instant(command.promisedDeliveryAt())
                            + "|"
                            + instant(command.estimatedReadyAt())
                            + "|"
                            + instant(command.estimatedDeliveryAt());
        }
        if (command.exception() != null) {
            var extra = command.exception();
            input +=
                    "|exception-v1|"
                            + encode(extra.issueType())
                            + "|"
                            + extra.relatedDelayId()
                            + "|"
                            + encode(extra.targetType())
                            + "|"
                            + extra.targetId()
                            + "|"
                            + extra.expectedVersion()
                            + "|"
                            + instant(extra.nextFollowupAt())
                            + "|"
                            + encode(extra.resultCode())
                            + "|"
                            + encode(extra.liabilityType())
                            + "|"
                            + encode(extra.responsibilityBasis());
        }
        if (command.pickup() != null) {
            var extra = command.pickup();
            input +=
                    "|pickup-v1|"
                            + extra.expectedVersion()
                            + "|"
                            + encode(extra.channel())
                            + "|"
                            + encode(extra.contactResult())
                            + "|"
                            + instant(extra.contactedAt())
                            + "|"
                            + extra.conversationId()
                            + "|"
                            + extra.messageId()
                            + "|"
                            + extra.contactId()
                            + "|"
                            + instant(extra.proposedDeadline())
                            + "|"
                            + extra.proposalId()
                            + "|"
                            + extra.proposalVersion()
                            + "|"
                            + encode(extra.foodDisposition())
                            + "|"
                            + instant(extra.inspectedAt())
                            + "|"
                            + encode(extra.basis());
        }
        if (command.resolution() != null) {
            var extra = command.resolution();
            input +=
                    "|resolution-v1|"
                            + encode(extra.targetType())
                            + "|"
                            + extra.targetId()
                            + "|"
                            + extra.expectedVersion()
                            + "|"
                            + extra.afterSaleId()
                            + "|"
                            + extra.expectedAccountVersion()
                            + "|"
                            + encode(extra.previewDigest())
                            + "|"
                            + extra.compensationAmount()
                            + "|"
                            + encode(extra.borneBy())
                            + "|"
                            + encode(extra.compensationStatus())
                            + "|"
                            + encode(extra.basis());
        }
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String encode(String value) {
        return value == null
                ? "null"
                : java.util.Base64.getEncoder()
                        .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static java.time.Instant instant(java.time.OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }

    private static void validateCommand(FulfillmentCommand command, boolean compatibility) {
        require(
                command != null
                        && command.requestNo() != null
                        && command.requestNo().matches("[A-Za-z0-9_-]{1,64}")
                        && (compatibility
                                || command.expectedVersion() != null
                                        && command.expectedVersion() >= 0),
                "履约请求参数无效");
        require(command.reason() == null || command.reason().length() <= 500, "原因不能超过 500 字");
        require(command.pickupCode() == null || command.pickupCode().length() <= 32, "自提码格式无效");
        if (command.exception() != null) {
            var extra = command.exception();
            require(
                    (extra.relatedDelayId() == null || extra.relatedDelayId() > 0)
                            && (extra.targetId() == null || extra.targetId() > 0)
                            && (extra.expectedVersion() == null || extra.expectedVersion() >= 0)
                            && (extra.responsibilityBasis() == null
                                    || extra.responsibilityBasis().length() <= 500),
                    "异常处理参数无效");
        }
        if (command.pickup() != null) {
            var extra = command.pickup();
            require(
                    extra.expectedVersion() != null
                            && extra.expectedVersion() >= 0
                            && (extra.basis() == null || extra.basis().length() <= 500)
                            && (extra.conversationId() == null || extra.conversationId() > 0)
                            && (extra.messageId() == null || extra.messageId() > 0)
                            && (extra.contactId() == null || extra.contactId() > 0)
                            && (extra.proposalId() == null || extra.proposalId() > 0)
                            && (extra.proposalVersion() == null || extra.proposalVersion() >= 0),
                    "自提案件参数无效");
        }
        if (command.resolution() != null) {
            var extra = command.resolution();
            require(
                    extra.targetType() != null
                            && Set.of("PICKUP_CASE", "ISSUE", "DELAY").contains(extra.targetType())
                            && extra.targetId() != null
                            && extra.targetId() > 0
                            && extra.expectedVersion() != null
                            && extra.expectedVersion() >= 0
                            && (extra.afterSaleId() == null || extra.afterSaleId() > 0)
                            && (extra.expectedAccountVersion() == null
                                    || extra.expectedAccountVersion() >= 0)
                            && (extra.previewDigest() == null
                                    || extra.previewDigest().matches("[a-f0-9]{64}"))
                            && (extra.basis() == null || extra.basis().length() <= 500),
                    "履约售后处置参数无效");
        }
    }

    private void requireBlockingConsistent(OrderFulfillment state) {
        Long actual =
                issues.selectCount(
                        new LambdaQueryWrapper<OrderFulfillmentIssue>()
                                .eq(OrderFulfillmentIssue::getOrderId, state.getOrderId())
                                .eq(OrderFulfillmentIssue::getStatus, "OPEN"));
        require(
                actual != null
                        && Objects.equals(
                                actual.longValue(), state.getOpenIssueCount().longValue()),
                "履约争议计数不一致，请平台核查");
    }

    private static void requireReason(String reason) {
        require(reason != null && !reason.isBlank() && reason.length() <= 500, "请填写原因或处理结果");
    }

    private static void complete(Order order, LocalDateTime now) {
        order.setStatus(OrderStatus.COMPLETED);
        order.setCompletedTime(now);
        order.setReceivedTime(now);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new BusinessException(409, message);
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), clock.getZone());
    }
}
