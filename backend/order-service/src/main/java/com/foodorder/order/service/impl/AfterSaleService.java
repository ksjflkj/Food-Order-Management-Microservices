package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.common.web.PageSupport;
import com.foodorder.order.client.MerchantInternalClient;
import com.foodorder.order.client.PaymentClient;
import com.foodorder.order.client.dto.PaymentRefundSourceDTO;
import com.foodorder.order.config.OrderAfterSaleProperties;
import com.foodorder.order.dto.AfterSaleActionCommand;
import com.foodorder.order.dto.AfterSaleApplyCommand;
import com.foodorder.order.dto.AfterSaleHandlingCommand;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderAfterSale;
import com.foodorder.order.entity.OrderAfterSaleAccount;
import com.foodorder.order.entity.OrderAfterSaleAction;
import com.foodorder.order.entity.OrderAfterSaleItem;
import com.foodorder.order.entity.OrderAfterSaleItemBalance;
import com.foodorder.order.entity.OrderChargeSnapshot;
import com.foodorder.order.entity.OrderFulfillment;
import com.foodorder.order.entity.OrderItem;
import com.foodorder.order.entity.OrderItemAllocation;
import com.foodorder.order.mapper.OrderAfterSaleAccountMapper;
import com.foodorder.order.mapper.OrderAfterSaleActionMapper;
import com.foodorder.order.mapper.OrderAfterSaleEffectMapper;
import com.foodorder.order.mapper.OrderAfterSaleItemBalanceMapper;
import com.foodorder.order.mapper.OrderAfterSaleItemMapper;
import com.foodorder.order.mapper.OrderAfterSaleMapper;
import com.foodorder.order.mapper.OrderChargeSnapshotMapper;
import com.foodorder.order.mapper.OrderFulfillmentMapper;
import com.foodorder.order.mapper.OrderItemAllocationMapper;
import com.foodorder.order.mapper.OrderItemMapper;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.service.RefundReasonPolicy;
import com.foodorder.order.vo.AfterSaleActionVO;
import com.foodorder.order.vo.AfterSaleOverviewVO;
import com.foodorder.order.vo.AfterSalePreviewVO;
import com.foodorder.order.vo.AfterSaleVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** 订单锚点串行化申请、数量与活跃槽位；审批只记录冻结任务，事务内不调用资金服务。 */
@Service
public class AfterSaleService {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final OrderMapper orders;
    private final OrderItemMapper orderItems;
    private final OrderItemAllocationMapper allocations;
    private final OrderChargeSnapshotMapper charges;
    private final OrderFulfillmentMapper fulfillment;
    private final OrderAfterSaleAccountMapper accounts;
    private final OrderAfterSaleItemBalanceMapper balances;
    private final OrderAfterSaleMapper sales;
    private final OrderAfterSaleItemMapper items;
    private final OrderAfterSaleActionMapper actions;
    private final OrderAfterSaleEffectMapper effects;
    private final MerchantInternalClient merchants;
    private final PaymentClient payments;
    private final OrderAfterSaleProperties properties;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final AfterSaleAllocationCalculator calculator = new AfterSaleAllocationCalculator();
    private final boolean ready;
    private final OrderEvidenceService evidence;
    private final AfterSaleHandlingCoordinator handling;

    public AfterSaleService(
            OrderMapper orders,
            OrderItemMapper orderItems,
            OrderItemAllocationMapper allocations,
            OrderChargeSnapshotMapper charges,
            OrderFulfillmentMapper fulfillment,
            OrderAfterSaleAccountMapper accounts,
            OrderAfterSaleItemBalanceMapper balances,
            OrderAfterSaleMapper sales,
            OrderAfterSaleItemMapper items,
            OrderAfterSaleActionMapper actions,
            OrderAfterSaleEffectMapper effects,
            MerchantInternalClient merchants,
            PaymentClient payments,
            OrderAfterSaleProperties properties,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this(
                orders,
                orderItems,
                allocations,
                charges,
                fulfillment,
                accounts,
                balances,
                sales,
                items,
                actions,
                effects,
                merchants,
                payments,
                properties,
                clock,
                transactionManager,
                properties.enabled(),
                null,
                null);
    }

    public AfterSaleService(
            OrderMapper orders,
            OrderItemMapper orderItems,
            OrderItemAllocationMapper allocations,
            OrderChargeSnapshotMapper charges,
            OrderFulfillmentMapper fulfillment,
            OrderAfterSaleAccountMapper accounts,
            OrderAfterSaleItemBalanceMapper balances,
            OrderAfterSaleMapper sales,
            OrderAfterSaleItemMapper items,
            OrderAfterSaleActionMapper actions,
            OrderAfterSaleEffectMapper effects,
            MerchantInternalClient merchants,
            PaymentClient payments,
            OrderAfterSaleProperties properties,
            Clock clock,
            PlatformTransactionManager transactionManager,
            com.foodorder.order.config.AfterSaleCapabilities capabilities) {
        this(
                orders,
                orderItems,
                allocations,
                charges,
                fulfillment,
                accounts,
                balances,
                sales,
                items,
                actions,
                effects,
                merchants,
                payments,
                properties,
                clock,
                transactionManager,
                capabilities.ready(),
                null,
                null);
    }

    public AfterSaleService(
            OrderMapper orders,
            OrderItemMapper orderItems,
            OrderItemAllocationMapper allocations,
            OrderChargeSnapshotMapper charges,
            OrderFulfillmentMapper fulfillment,
            OrderAfterSaleAccountMapper accounts,
            OrderAfterSaleItemBalanceMapper balances,
            OrderAfterSaleMapper sales,
            OrderAfterSaleItemMapper items,
            OrderAfterSaleActionMapper actions,
            OrderAfterSaleEffectMapper effects,
            MerchantInternalClient merchants,
            PaymentClient payments,
            OrderAfterSaleProperties properties,
            Clock clock,
            PlatformTransactionManager transactionManager,
            com.foodorder.order.config.AfterSaleCapabilities capabilities,
            OrderEvidenceService evidence) {
        this(
                orders,
                orderItems,
                allocations,
                charges,
                fulfillment,
                accounts,
                balances,
                sales,
                items,
                actions,
                effects,
                merchants,
                payments,
                properties,
                clock,
                transactionManager,
                capabilities.ready(),
                evidence,
                null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AfterSaleService(
            OrderMapper orders,
            OrderItemMapper orderItems,
            OrderItemAllocationMapper allocations,
            OrderChargeSnapshotMapper charges,
            OrderFulfillmentMapper fulfillment,
            OrderAfterSaleAccountMapper accounts,
            OrderAfterSaleItemBalanceMapper balances,
            OrderAfterSaleMapper sales,
            OrderAfterSaleItemMapper items,
            OrderAfterSaleActionMapper actions,
            OrderAfterSaleEffectMapper effects,
            MerchantInternalClient merchants,
            PaymentClient payments,
            OrderAfterSaleProperties properties,
            Clock clock,
            PlatformTransactionManager transactionManager,
            com.foodorder.order.config.AfterSaleCapabilities capabilities,
            OrderEvidenceService evidence,
            AfterSaleHandlingCoordinator handling) {
        this(
                orders,
                orderItems,
                allocations,
                charges,
                fulfillment,
                accounts,
                balances,
                sales,
                items,
                actions,
                effects,
                merchants,
                payments,
                properties,
                clock,
                transactionManager,
                capabilities.ready(),
                evidence,
                handling);
    }

    private AfterSaleService(
            OrderMapper orders,
            OrderItemMapper orderItems,
            OrderItemAllocationMapper allocations,
            OrderChargeSnapshotMapper charges,
            OrderFulfillmentMapper fulfillment,
            OrderAfterSaleAccountMapper accounts,
            OrderAfterSaleItemBalanceMapper balances,
            OrderAfterSaleMapper sales,
            OrderAfterSaleItemMapper items,
            OrderAfterSaleActionMapper actions,
            OrderAfterSaleEffectMapper effects,
            MerchantInternalClient merchants,
            PaymentClient payments,
            OrderAfterSaleProperties properties,
            Clock clock,
            PlatformTransactionManager transactionManager,
            boolean ready,
            OrderEvidenceService evidence,
            AfterSaleHandlingCoordinator handling) {
        this.orders = orders;
        this.orderItems = orderItems;
        this.allocations = allocations;
        this.charges = charges;
        this.fulfillment = fulfillment;
        this.accounts = accounts;
        this.balances = balances;
        this.sales = sales;
        this.items = items;
        this.actions = actions;
        this.effects = effects;
        this.merchants = merchants;
        this.payments = payments;
        this.properties = properties;
        this.clock = clock;
        this.transactions = new TransactionTemplate(transactionManager);
        this.ready = ready;
        this.evidence = evidence;
        this.handling = handling;
    }

    public AfterSalePreviewVO preview(Long userId, Long orderId, AfterSaleApplyCommand command) {
        requireEnabled();
        validate(command, false);
        Order authorized = authorize("USER", userId, orderId);
        return transactions.execute(
                tx -> {
                    Context context = context(authorized);
                    requireApplicable(context.order(), context.fulfillment());
                    validateEvidence(userId, orderId, command.evidenceFileIds());
                    require(
                            context.account() == null
                                    || context.account().getActiveAfterSaleId() == null,
                            "当前已有处理中的售后");
                    var plan = plan(context, command);
                    var result = AfterSaleVoMapper.INSTANCE.preview(plan);
                    result.setOrderId(orderId);
                    result.setVersion(version(context.account()));
                    result.setFulfillmentVersion(context.fulfillment().getRowVersion());
                    result.setResourceStage(context.fulfillment().getPreparationStatus());
                    result.setRestoreStock("NOT_STARTED".equals(result.getResourceStage()));
                    result.setPreviewDigest(previewDigest(context, plan, command));
                    return result;
                });
    }

    public AfterSaleOverviewVO overview(String actorType, Long actorId, Long orderId) {
        Order authorized = authorize(actorType, actorId, orderId);
        AfterSaleOverviewVO result = new AfterSaleOverviewVO();
        if (!ready || !Objects.equals(authorized.getPricingVersion(), 2)) return result;
        if (accounts.selectById(orderId) == null) return result;
        if (fulfillment.selectById(orderId) == null) return result;
        return transactions.execute(
                tx -> {
                    Context context = context(authorized);
                    result.setEnabled(true);
                    result.setVersion(version(context.account()));
                    result.setEvidenceUploadEnabled(evidence != null && evidence.uploadAvailable());
                    result.setAllowedReasons(
                            RefundReasonPolicy.allowedReasons(
                                    "NOT_STARTED"
                                                    .equals(
                                                            context.fulfillment()
                                                                    .getPreparationStatus())
                                            ? "REFUND"
                                            : "AFTER_SALES"));
                    result.setFulfillmentVersion(context.fulfillment().getRowVersion());
                    result.setActiveAfterSaleId(
                            context.account() == null
                                    ? null
                                    : context.account().getActiveAfterSaleId());
                    long goods =
                            context.account() == null
                                    ? 0
                                    : context.account().getRefundedGoodsCents();
                    long packaging =
                            context.account() == null
                                    ? 0
                                    : context.account().getRefundedPackagingCents();
                    long delivery =
                            context.account() == null
                                    ? 0
                                    : context.account().getRefundedDeliveryCents();
                    result.setRefundedAmount(money(goods + packaging + delivery));
                    result.setPackagingRemaining(
                            context.charge().getPackagingFee().subtract(money(packaging)));
                    result.setDeliveryRemaining(
                            context.charge().getDeliveryFee().subtract(money(delivery)));
                    List<AfterSaleOverviewVO.Item> options = new ArrayList<>();
                    for (var item :
                            orderItems.selectList(
                                    new LambdaQueryWrapper<OrderItem>()
                                            .eq(OrderItem::getOrderId, orderId)
                                            .orderByAsc(OrderItem::getId)
                                            .last("LIMIT 100"))) {
                        var balance = balances.selectById(item.getId());
                        int refunded = balance == null ? 0 : balance.getRefundedQuantity();
                        require(refunded <= item.getQuantity(), "售后数量累计异常，需核查");
                        options.add(
                                new AfterSaleOverviewVO.Item(
                                        item.getId(),
                                        item.getDishName(),
                                        item.getQuantity(),
                                        refunded,
                                        item.getQuantity() - refunded));
                    }
                    result.setItems(List.copyOf(options));
                    try {
                        requireApplicable(context.order(), context.fulfillment());
                        require(result.getActiveAfterSaleId() == null, "当前已有处理中的售后");
                        require(
                                options.stream().anyMatch(item -> item.remainingQuantity() > 0)
                                        || result.getPackagingRemaining().signum() > 0
                                        || result.getDeliveryRemaining().signum() > 0,
                                "原商品及费用已全部处理");
                        result.setCanApply(true);
                    } catch (BusinessException ineligible) {
                        result.setEligibilityMessage(ineligible.getMessage());
                    }
                    return result;
                });
    }

    public AfterSaleActionVO apply(Long userId, Long orderId, AfterSaleApplyCommand command) {
        requireEnabled();
        validate(command, true);
        Order authorized = authorize("USER", userId, orderId);
        String digest = hash(List.of("APPLY", userId, orderId, command));
        return transactions.execute(
                tx -> {
                    Context context = context(authorized);
                    AfterSaleActionVO replay = replay(orderId, command.requestNo(), digest);
                    if (replay != null) return replay;
                    requireApplicable(context.order(), context.fulfillment());
                    require(context.account().getActiveAfterSaleId() == null, "当前已有处理中的售后");
                    validateEvidence(userId, orderId, command.evidenceFileIds());
                    require(
                            Objects.equals(
                                            command.expectedVersion(),
                                            context.account().getRowVersion())
                                    && Objects.equals(
                                            command.expectedFulfillmentVersion(),
                                            context.fulfillment().getRowVersion()),
                            "售后或履约版本已变化，请重新预览确认");
                    var plan = plan(context, command);
                    require(
                            command.previewDigest().equals(previewDigest(context, plan, command)),
                            "退款方案已变化，请重新预览确认");
                    OrderAfterSale sale = new OrderAfterSale();
                    sale.setAfterSaleNo("AS_" + UUID.randomUUID().toString().replace("-", ""));
                    sale.setOrderId(orderId);
                    sale.setUserId(userId);
                    sale.setMerchantId(context.order().getMerchantId());
                    sale.setRowVersion(0L);
                    sale.setStatus("REQUESTED");
                    sale.setRequestNo(command.requestNo());
                    sale.setRequestDigest(digest);
                    sale.setReasonCode(command.reasonCode().name());
                    sale.setReasonDetails(command.reasonDetails());
                    sale.setEvidenceFileIdsJson(json(command.evidenceFileIds()));
                    sale.setGoodsRefund(plan.goodsRefund());
                    sale.setPackagingRefund(plan.packagingRefund());
                    sale.setDeliveryRefund(plan.deliveryRefund());
                    sale.setUserRefund(plan.userRefund());
                    sale.setPlatformSubsidyWithdrawal(plan.platformSubsidyWithdrawal());
                    sale.setMerchantAdjustment(plan.merchantAdjustment());
                    sale.setResourceStage(context.fulfillment().getPreparationStatus());
                    sale.setRestoreStock("NOT_STARTED".equals(sale.getResourceStage()));
                    sale.setResourceCompleted(false);
                    sale.setOriginalFulfillmentVersion(context.fulfillment().getRowVersion());
                    sale.setCreateTime(now());
                    sale.setUpdateTime(now());
                    boolean automatic =
                            goodsRule(context.account())
                                    && "NOT_STARTED".equals(sale.getResourceStage())
                                    && fullRemaining(context, plan);
                    if (automatic) {
                        sale.setStatus("REFUND_PENDING");
                        sale.setApprovedTime(now());
                        sale.setDecisionReason("未开始制作，按原确认方案全额退款");
                    }
                    require(sales.insert(sale) == 1, "售后申请保存失败");
                    if (handling != null && handling.enrollmentEnabled())
                        handling.enroll(sale, context.fulfillment(), handling.now(), "APPLICATION");
                    if (!command.evidenceFileIds().isEmpty())
                        evidence.validateAndBind(
                                userId, orderId, sale.getId(), command.evidenceFileIds());
                    for (var line : plan.items()) {
                        OrderAfterSaleItem item = AfterSaleVoMapper.INSTANCE.itemEntity(line);
                        item.setAfterSaleId(sale.getId());
                        require(items.insert(item) == 1, "售后明细保存失败");
                    }
                    updateAccount(context.account(), sale.getId());
                    if (automatic)
                        enqueue(
                                sale,
                                "FREEZE",
                                Map.of(
                                        "merchantId",
                                        sale.getMerchantId(),
                                        "orderId",
                                        orderId,
                                        "afterSaleNo",
                                        sale.getAfterSaleNo(),
                                        "amount",
                                        sale.getMerchantAdjustment(),
                                        "baseline",
                                        context.charge()
                                                .getTotalAmount()
                                                .add(context.charge().getPlatformDiscount()),
                                        "ruleVersion",
                                        context.account().getSettlementRuleVersion()));
                    return audit(
                            sale,
                            context.account(),
                            "USER",
                            userId,
                            "APPLY",
                            command.requestNo(),
                            digest,
                            null);
                });
    }

    public AfterSaleActionVO execute(
            String actorType,
            Long actorId,
            Long orderId,
            Long saleId,
            String action,
            AfterSaleActionCommand command) {
        requireEnabled();
        validate(command);
        Order authorized = authorize(actorType, actorId, orderId);
        require(Set.of("WITHDRAW", "REJECT", "ARBITRATE", "APPROVE").contains(action), "售后动作不支持");
        require(
                ("USER".equals(actorType) && Set.of("WITHDRAW", "ARBITRATE").contains(action))
                        || (Set.of("MERCHANT", "ADMIN").contains(actorType)
                                && Set.of("REJECT", "APPROVE").contains(action)),
                "无权执行该售后动作");
        String digest =
                hash(List.of(actorType, actorId, orderId, saleId, action, digestCommand(command)));
        // 原支付身份在本地事务外取得，UNKNOWN 不视为审批成功，也不提前创建资金指令。
        PaymentRefundSourceDTO source = null;
        OrderAfterSale prior = sales.selectById(saleId);
        require(prior != null && Objects.equals(prior.getOrderId(), orderId), "售后单不存在");
        if ("APPROVE".equals(action) && prior.getUserRefund().signum() > 0) {
            var previous =
                    actions.selectOne(
                            new LambdaQueryWrapper<OrderAfterSaleAction>()
                                    .eq(OrderAfterSaleAction::getOrderId, orderId)
                                    .eq(OrderAfterSaleAction::getRequestNo, command.requestNo()));
            if (previous == null) source = requireSource(authorized, prior);
        }
        PaymentRefundSourceDTO original = source;
        return transactions.execute(
                tx -> {
                    Context context = context(authorized);
                    AfterSaleActionVO replay = replay(orderId, command.requestNo(), digest);
                    if (replay != null) return replay;
                    require(context.account() != null, "售后额度不存在");
                    OrderAfterSale sale = sales.lock(saleId);
                    require(sale != null && Objects.equals(sale.getOrderId(), orderId), "售后单不存在");
                    var responsibility = handling == null ? null : handling.find(saleId, true);
                    if (responsibility != null) {
                        require(Objects.equals(responsibility.orderId(), orderId), "售后处理归属异常");
                        handling.requireVersion(responsibility, command.expectedHandlingVersion());
                        if ("ADMIN".equals(actorType))
                            handling.requireClaim(responsibility, actorId);
                    }
                    require(
                            Objects.equals(
                                            command.expectedVersion(),
                                            context.account().getRowVersion())
                                    && Objects.equals(
                                            command.expectedAfterSaleVersion(),
                                            sale.getRowVersion())
                                    && Objects.equals(
                                            command.expectedFulfillmentVersion(),
                                            context.fulfillment().getRowVersion()),
                            "售后或履约版本已变化，请刷新");
                    Long active = context.account().getActiveAfterSaleId();
                    switch (action) {
                        case "WITHDRAW" -> {
                            require(
                                    "USER".equals(actorType)
                                            && Set.of("REQUESTED", "ARBITRATING")
                                                    .contains(sale.getStatus()),
                                    "资金指令生效后不可撤销售后");
                            require(Objects.equals(active, saleId), "售后占用已变化");
                            sale.setStatus("WITHDRAWN");
                            updateAccount(context.account(), null);
                        }
                        case "REJECT" -> {
                            require(
                                    ("MERCHANT".equals(actorType)
                                                    && "REQUESTED".equals(sale.getStatus()))
                                            || ("ADMIN".equals(actorType)
                                                    && "ARBITRATING".equals(sale.getStatus())),
                                    "当前售后不可拒绝");
                            require(
                                    command.reason() != null && !command.reason().isBlank(),
                                    "请填写拒绝原因");
                            require(Objects.equals(active, saleId), "售后占用已变化");
                            sale.setStatus(
                                    "ADMIN".equals(actorType) ? "CLOSED_NO_REFUND" : "REJECTED");
                            updateAccount(context.account(), null);
                            sale.setDecisionReason(command.reason());
                        }
                        case "ARBITRATE" -> {
                            require(
                                    "USER".equals(actorType) && "REJECTED".equals(sale.getStatus()),
                                    "当前售后不可申请仲裁");
                            require(active == null, "已有新售后处理，不能重新占用原售后");
                            if (responsibility == null)
                                requireApplicable(context.order(), context.fulfillment());
                            else {
                                requireOriginalApplicable(context.order());
                                handling.requireArbitration(responsibility);
                            }
                            requireReacquire(context, sale);
                            sale.setStatus("ARBITRATING");
                            sale.setResourceStage(context.fulfillment().getPreparationStatus());
                            sale.setRestoreStock("NOT_STARTED".equals(sale.getResourceStage()));
                            sale.setOriginalFulfillmentVersion(
                                    context.fulfillment().getRowVersion());
                            updateAccount(context.account(), saleId);
                        }
                        case "APPROVE" -> {
                            require(
                                    ("MERCHANT".equals(actorType)
                                                    && "REQUESTED".equals(sale.getStatus()))
                                            || ("ADMIN".equals(actorType)
                                                    && "ARBITRATING".equals(sale.getStatus())),
                                    "当前售后不可批准");
                            require(Objects.equals(active, saleId), "售后占用已变化");
                            if (sale.getUserRefund().signum() > 0) {
                                require(original != null, "原支付身份未确认");
                                sale.setPayNo(original.getPayNo());
                                sale.setPayAttempt(original.getPayAttempt());
                                sale.setPaymentRequestNo("ASV2_" + sale.getAfterSaleNo());
                            }
                            sale.setStatus("REFUND_PENDING");
                            sale.setApprovedTime(now());
                            enqueue(
                                    sale,
                                    "FREEZE",
                                    Map.of(
                                            "merchantId",
                                            sale.getMerchantId(),
                                            "orderId",
                                            orderId,
                                            "afterSaleNo",
                                            sale.getAfterSaleNo(),
                                            "amount",
                                            sale.getMerchantAdjustment(),
                                            "baseline",
                                            context.charge()
                                                    .getTotalAmount()
                                                    .add(context.charge().getPlatformDiscount()),
                                            "ruleVersion",
                                            context.account().getSettlementRuleVersion()));
                            updateAccount(context.account(), saleId);
                        }
                        default -> throw new BusinessException("售后动作不支持");
                    }
                    sale.setRowVersion(sale.getRowVersion() + 1);
                    sale.setUpdateTime(now());
                    require(sales.updateById(sale) == 1, "售后更新失败");
                    if (responsibility != null) handling.afterAction(sale, action);
                    return audit(
                            sale,
                            context.account(),
                            actorType,
                            actorId,
                            action,
                            command.requestNo(),
                            digest,
                            command.reason());
                });
    }

    /** 履约协调器已完成权限、版本及未制作检查；必须随拒单动作在同一事务提交。 */
    void rejectRemaining(
            Order order,
            OrderFulfillment state,
            Long merchantActor,
            String fulfillmentRequest,
            String fulfillmentDigest,
            String reason) {
        requireEnabled();
        require(
                org.springframework.transaction.support.TransactionSynchronizationManager
                        .isActualTransactionActive(),
                "拒单方案必须与履约动作一起保存");
        Context context = context(order);
        require(
                "NOT_STARTED".equals(state.getPreparationStatus())
                        && Set.of("PAID", "ACCEPTED").contains(order.getStatus()),
                "开始制作后不能拒单");
        require(context.account().getActiveAfterSaleId() == null, "当前已有处理中的售后");
        List<AfterSaleAllocationCalculator.LineRequest> remaining = new ArrayList<>();
        for (var original :
                orderItems.selectList(
                        new LambdaQueryWrapper<OrderItem>()
                                .eq(OrderItem::getOrderId, order.getId())
                                .orderByAsc(OrderItem::getId)
                                .last("LIMIT 100"))) {
            var balance = balances.selectById(original.getId());
            int refunded = balance == null ? 0 : balance.getRefundedQuantity();
            require(refunded >= 0 && refunded <= original.getQuantity(), "售后数量累计异常，需核查");
            if (refunded < original.getQuantity()) {
                var allocation = allocations.selectById(original.getId());
                require(
                        allocation != null
                                && Objects.equals(allocation.getOrderId(), order.getId()),
                        "原商品分配不存在");
                remaining.add(
                        new AfterSaleAllocationCalculator.LineRequest(
                                allocation,
                                original.getQuantity(),
                                refunded,
                                original.getQuantity() - refunded));
            }
        }
        var packaging =
                context.charge()
                        .getPackagingFee()
                        .subtract(money(context.account().getRefundedPackagingCents()));
        var delivery =
                context.charge()
                        .getDeliveryFee()
                        .subtract(money(context.account().getRefundedDeliveryCents()));
        var plan = calculator.calculate(remaining, packaging, delivery, packaging, delivery);
        // 与用户自选的请求号分开命名；履约请求的完整原因和参数由原摘要绑定。
        String requestNo =
                "MR_" + hash(List.of(merchantActor, fulfillmentRequest)).substring(0, 56);
        OrderAfterSale sale = new OrderAfterSale();
        sale.setAfterSaleNo("AS_" + UUID.randomUUID().toString().replace("-", ""));
        sale.setOrderId(order.getId());
        sale.setUserId(order.getUserId());
        sale.setMerchantId(order.getMerchantId());
        sale.setRowVersion(0L);
        sale.setStatus("REFUND_PENDING");
        sale.setRequestNo(requestNo);
        sale.setRequestDigest(fulfillmentDigest);
        sale.setReasonCode("MERCHANT_REJECT");
        sale.setDecisionReason(reason.substring(0, Math.min(120, reason.length())));
        sale.setEvidenceFileIdsJson("[]");
        sale.setGoodsRefund(plan.goodsRefund());
        sale.setPackagingRefund(plan.packagingRefund());
        sale.setDeliveryRefund(plan.deliveryRefund());
        sale.setUserRefund(plan.userRefund());
        sale.setPlatformSubsidyWithdrawal(plan.platformSubsidyWithdrawal());
        sale.setMerchantAdjustment(plan.merchantAdjustment());
        sale.setResourceStage("NOT_STARTED");
        sale.setRestoreStock(true);
        sale.setResourceCompleted(false);
        sale.setOriginalFulfillmentVersion(state.getRowVersion());
        sale.setApprovedTime(now());
        sale.setCreateTime(now());
        sale.setUpdateTime(now());
        require(sales.insert(sale) == 1, "拒单售后保存失败");
        for (var line : plan.items()) {
            var item = AfterSaleVoMapper.INSTANCE.itemEntity(line);
            item.setAfterSaleId(sale.getId());
            require(items.insert(item) == 1, "拒单售后明细保存失败");
        }
        enqueue(
                sale,
                "FREEZE",
                Map.of(
                        "merchantId",
                        sale.getMerchantId(),
                        "orderId",
                        order.getId(),
                        "afterSaleNo",
                        sale.getAfterSaleNo(),
                        "amount",
                        sale.getMerchantAdjustment(),
                        "baseline",
                        context.charge()
                                .getTotalAmount()
                                .add(context.charge().getPlatformDiscount()),
                        "ruleVersion",
                        context.account().getSettlementRuleVersion()));
        updateAccount(context.account(), sale.getId());
        audit(
                sale,
                context.account(),
                merchantActor == 0L ? "SYSTEM" : "MERCHANT",
                merchantActor,
                merchantActor == 0L ? "ACCEPT_TIMEOUT" : "REJECT_ORDER",
                requestNo,
                fulfillmentDigest,
                sale.getDecisionReason());
    }

    /** 平台明确裁决的全剩余方案；沿原数量、费用和补贴分配，不在锁内调用支付。 */
    AfterSalePreviewVO previewRemaining(Order order) {
        requireEnabled();
        var context = context(order);
        requireApplicable(context.order(), context.fulfillment());
        require(context.account().getActiveAfterSaleId() == null, "已有活动售后，请关联并等待原处理，不得新建第二笔退款");
        require(
                !Set.of("COMPLETED", "RECEIVED").contains(context.order().getStatus()),
                "已完成订单使用原售后裁决入口");
        var plan = remainingPlan(context);
        var result = AfterSaleVoMapper.INSTANCE.preview(plan);
        result.setOrderId(order.getId());
        result.setVersion(context.account().getRowVersion());
        result.setFulfillmentVersion(context.fulfillment().getRowVersion());
        result.setResourceStage(context.fulfillment().getPreparationStatus());
        result.setRestoreStock("NOT_STARTED".equals(result.getResourceStage()));
        result.setPreviewDigest(
                hash(
                        Arrays.asList(
                                "ADMIN_REMAINING_V1",
                                order.getId(),
                                result.getVersion(),
                                result.getFulfillmentVersion(),
                                result.getResourceStage(),
                                plan)));
        return result;
    }

    Long refundRemainingByAdmin(
            Order order,
            Long actorId,
            String requestNo,
            String digest,
            String basis,
            Long expectedAccountVersion,
            String previewDigest) {
        require(
                org.springframework.transaction.support.TransactionSynchronizationManager
                        .isActualTransactionActive(),
                "人工退款须随原履约裁决事务提交");
        var preview = previewRemaining(order);
        require(
                Objects.equals(expectedAccountVersion, preview.getVersion())
                        && Objects.equals(previewDigest, preview.getPreviewDigest()),
                "剩余退款方案已变化，请重新预览确认");
        var context = context(order);
        var plan = remainingPlan(context);
        OrderAfterSale sale = new OrderAfterSale();
        sale.setAfterSaleNo("AS_" + UUID.randomUUID().toString().replace("-", ""));
        sale.setOrderId(order.getId());
        sale.setUserId(order.getUserId());
        sale.setMerchantId(order.getMerchantId());
        sale.setRowVersion(0L);
        sale.setStatus("REFUND_PENDING");
        sale.setRequestNo("FR_" + hash(Arrays.asList(actorId, requestNo)).substring(0, 56));
        sale.setRequestDigest(digest);
        sale.setReasonCode("OTHER");
        sale.setReasonDetails("平台履约裁决，全退原单剩余商品及费用");
        sale.setDecisionReason(basis.substring(0, Math.min(120, basis.length())));
        sale.setEvidenceFileIdsJson("[]");
        sale.setGoodsRefund(plan.goodsRefund());
        sale.setPackagingRefund(plan.packagingRefund());
        sale.setDeliveryRefund(plan.deliveryRefund());
        sale.setUserRefund(plan.userRefund());
        sale.setPlatformSubsidyWithdrawal(plan.platformSubsidyWithdrawal());
        sale.setMerchantAdjustment(plan.merchantAdjustment());
        sale.setResourceStage(preview.getResourceStage());
        sale.setRestoreStock(preview.getRestoreStock());
        sale.setResourceCompleted(false);
        sale.setOriginalFulfillmentVersion(context.fulfillment().getRowVersion());
        sale.setApprovedTime(now());
        sale.setCreateTime(now());
        sale.setUpdateTime(now());
        require(sales.insert(sale) == 1, "平台原售后方案保存失败");
        for (var line : plan.items()) {
            var item = AfterSaleVoMapper.INSTANCE.itemEntity(line);
            item.setAfterSaleId(sale.getId());
            require(items.insert(item) == 1, "平台原售后明细保存失败");
        }
        enqueue(
                sale,
                "FREEZE",
                Map.of(
                        "merchantId",
                        sale.getMerchantId(),
                        "orderId",
                        order.getId(),
                        "afterSaleNo",
                        sale.getAfterSaleNo(),
                        "amount",
                        sale.getMerchantAdjustment(),
                        "baseline",
                        context.charge()
                                .getTotalAmount()
                                .add(context.charge().getPlatformDiscount()),
                        "ruleVersion",
                        context.account().getSettlementRuleVersion()));
        updateAccount(context.account(), sale.getId());
        audit(
                sale,
                context.account(),
                "ADMIN",
                actorId,
                "FULFILLMENT_REMAINING",
                sale.getRequestNo(),
                digest,
                sale.getDecisionReason());
        return sale.getId();
    }

    private AfterSaleAllocationCalculator.Plan remainingPlan(Context context) {
        var remaining = new ArrayList<AfterSaleAllocationCalculator.LineRequest>();
        var originals =
                orderItems.selectList(
                        new LambdaQueryWrapper<OrderItem>()
                                .eq(OrderItem::getOrderId, context.order().getId())
                                .orderByAsc(OrderItem::getId)
                                .last("LIMIT 101"));
        require(!originals.isEmpty() && originals.size() <= 100, "原商品明细超出有界处理范围或缺失，请人工核查");
        for (var item : originals) {
            var balance = balances.selectById(item.getId());
            int refunded = balance == null ? 0 : balance.getRefundedQuantity();
            require(refunded >= 0 && refunded <= item.getQuantity(), "原售后数量累计异常");
            if (refunded < item.getQuantity()) {
                var allocation = allocations.selectById(item.getId());
                require(
                        allocation != null
                                && Objects.equals(allocation.getOrderId(), context.order().getId()),
                        "原商品分配不存在");
                remaining.add(
                        new AfterSaleAllocationCalculator.LineRequest(
                                allocation,
                                item.getQuantity(),
                                refunded,
                                item.getQuantity() - refunded));
            }
        }
        var packaging =
                context.charge()
                        .getPackagingFee()
                        .subtract(money(context.account().getRefundedPackagingCents()));
        var delivery =
                context.charge()
                        .getDeliveryFee()
                        .subtract(money(context.account().getRefundedDeliveryCents()));
        return calculator.calculate(remaining, packaging, delivery, packaging, delivery);
    }

    public Page<AfterSaleVO> history(
            String actorType, Long actorId, Long orderId, Long current, Long size) {
        return history(actorType, actorId, orderId, current, size, null);
    }

    public Page<AfterSaleVO> history(
            String actorType,
            Long actorId,
            Long orderId,
            Long current,
            Long size,
            Long focusAfterSaleId) {
        requireEnabled();
        var authorized = authorize(actorType, actorId, orderId);
        return transactions.execute(
                tx -> {
                    var context = context(authorized);
                    long page = PageSupport.current(current), pageSize = PageSupport.size(size);
                    if (focusAfterSaleId != null) {
                        var selected = sales.selectById(focusAfterSaleId);
                        require(
                                selected != null && Objects.equals(selected.getOrderId(), orderId),
                                "所选售后不属于该订单");
                        page =
                                1
                                        + sales.selectCount(
                                                        new LambdaQueryWrapper<OrderAfterSale>()
                                                                .eq(
                                                                        OrderAfterSale::getOrderId,
                                                                        orderId)
                                                                .gt(
                                                                        OrderAfterSale::getId,
                                                                        focusAfterSaleId))
                                                / pageSize;
                    }
                    Page<OrderAfterSale> records =
                            sales.selectPage(
                                    new Page<>(page, pageSize),
                                    new LambdaQueryWrapper<OrderAfterSale>()
                                            .eq(OrderAfterSale::getOrderId, orderId)
                                            .orderByDesc(OrderAfterSale::getId));
                    Page<AfterSaleVO> result =
                            new Page<>(records.getCurrent(), records.getSize(), records.getTotal());
                    result.setRecords(
                            records.getRecords().stream()
                                    .map(sale -> view(sale, context, actorType, actorId))
                                    .toList());
                    return result;
                });
    }

    public AfterSaleActionVO handlingAction(
            Long actorId,
            Long orderId,
            Long saleId,
            String action,
            AfterSaleHandlingCommand command) {
        requireEnabled();
        require(handling != null, "售后处理能力未安装");
        require(
                command != null
                        && command.requestNo() != null
                        && command.requestNo().matches("[A-Za-z0-9_-]{1,64}")
                        && command.expectedHandlingVersion() != null
                        && command.expectedHandlingVersion() >= 0
                        && (command.reason() == null || command.reason().length() <= 120)
                        && (command.source() == null || command.source().length() <= 120),
                "处理参数不合法");
        require(Set.of("CLAIM", "RELEASE", "TAKEOVER", "ADOPT").contains(action), "处理动作不支持");
        var authorized = authorize("ADMIN", actorId, orderId);
        String digest = hash(List.of("ADMIN", actorId, orderId, saleId, action, command));
        return transactions.execute(
                tx -> {
                    var context = context(authorized);
                    var previous = replay(orderId, command.requestNo(), digest);
                    if (previous != null) return previous;
                    var sale = sales.lock(saleId);
                    require(sale != null && Objects.equals(sale.getOrderId(), orderId), "售后单不存在");
                    var row = handling.find(saleId, true);
                    if ("ADOPT".equals(action)) {
                        require(handling.adoptionEnabled(), "历史售后纳管尚未开放");
                        require(
                                row == null && command.expectedHandlingVersion() == 0,
                                "该售后已纳管，请刷新");
                        require(
                                Objects.equals(
                                        command.expectedAfterSaleVersion(), sale.getRowVersion()),
                                "原售后版本已变化，请刷新后纳管");
                        require(
                                command.reason() != null
                                        && !command.reason().isBlank()
                                        && command.source() != null
                                        && !command.source().isBlank(),
                                "纳管必须填写来源和原因");
                        require(
                                Set.of("REQUESTED", "REJECTED", "ARBITRATING")
                                        .contains(sale.getStatus()),
                                "当前售后不能纳管");
                        requireOriginalApplicable(context.order());
                        requireReacquire(context, sale);
                        require(
                                "REJECTED".equals(sale.getStatus())
                                        ? context.account().getActiveAfterSaleId() == null
                                        : Objects.equals(
                                                context.account().getActiveAfterSaleId(), saleId),
                                "活动售后已变化，需人工核查");
                        var apply =
                                actions.selectOne(
                                        new LambdaQueryWrapper<OrderAfterSaleAction>()
                                                .eq(OrderAfterSaleAction::getOrderId, orderId)
                                                .eq(OrderAfterSaleAction::getAfterSaleId, saleId)
                                                .eq(OrderAfterSaleAction::getAction, "APPLY")
                                                .last("LIMIT 1"));
                        require(
                                apply != null
                                        && "USER".equals(apply.getActorType())
                                        && Objects.equals(apply.getActorId(), sale.getUserId())
                                        && apply.getCreateTime() != null,
                                "原申请受理来源不足，需人工核查");
                        var basis =
                                "PICKUP".equals(context.fulfillment().getFulfillmentMode())
                                        ? context.fulfillment().getPickedUpTime()
                                        : context.fulfillment().getDeliveredTime();
                        // C/D1 的合法受理由原 APPLY 审计证明，不能用当前参数或 D2 的窗口追溯否定。
                        if (goodsRule(context.account())) {
                            if ("COMPLETED".equals(context.order().getStatus()))
                                require(basis != null, "原送达或核销事实不足，需人工核查");
                            if (basis != null)
                                require(
                                        !apply.getCreateTime().isAfter(basis.plusHours(24)),
                                        "原申请不在受理窗口，需人工核查");
                        }
                        var acceptedUtc =
                                LocalDateTime.ofInstant(
                                        apply.getCreateTime().atZone(clock.getZone()).toInstant(),
                                        java.time.ZoneOffset.UTC);
                        OrderAfterSaleAction reject = null;
                        if ("REJECTED".equals(sale.getStatus())) {
                            reject =
                                    actions.selectOne(
                                            new LambdaQueryWrapper<OrderAfterSaleAction>()
                                                    .eq(OrderAfterSaleAction::getOrderId, orderId)
                                                    .eq(
                                                            OrderAfterSaleAction::getAfterSaleId,
                                                            saleId)
                                                    .eq(OrderAfterSaleAction::getAction, "REJECT")
                                                    .eq(
                                                            OrderAfterSaleAction::getActorType,
                                                            "MERCHANT")
                                                    .orderByAsc(OrderAfterSaleAction::getId)
                                                    .last("LIMIT 1"));
                            require(
                                    reject != null && reject.getCreateTime() != null,
                                    "原拒绝来源不足，需人工核查");
                        }
                        handling.enroll(sale, context.fulfillment(), acceptedUtc, command.source());
                        if (reject != null)
                            handling.historicalRejection(
                                    saleId,
                                    LocalDateTime.ofInstant(
                                            reject.getCreateTime()
                                                    .atZone(clock.getZone())
                                                    .toInstant(),
                                            java.time.ZoneOffset.UTC));
                    } else {
                        require(row != null && Objects.equals(row.orderId(), orderId), "该售后尚未纳管");
                        require(
                                "ARBITRATING".equals(sale.getStatus())
                                        && Objects.equals(
                                                context.account().getActiveAfterSaleId(), saleId),
                                "当前售后不在平台处理队列");
                        handling.requireVersion(row, command.expectedHandlingVersion());
                        handling.changeClaim(row, action, actorId, command.reason());
                    }
                    return audit(
                            sale,
                            context.account(),
                            "ADMIN",
                            actorId,
                            "HANDLING_" + action,
                            command.requestNo(),
                            digest,
                            command.reason());
                });
    }

    public AfterSaleActionVO requestResult(
            String actorType, Long actorId, Long orderId, String requestNo) {
        requireEnabled();
        authorize(actorType, actorId, orderId);
        OrderAfterSaleAction previous =
                actions.selectOne(
                        new LambdaQueryWrapper<OrderAfterSaleAction>()
                                .eq(OrderAfterSaleAction::getOrderId, orderId)
                                .eq(OrderAfterSaleAction::getRequestNo, requestNo));
        if (previous == null) return null;
        require(
                previous.getActorType().equals(actorType) && previous.getActorId().equals(actorId),
                "无权查询该动作");
        return result(previous);
    }

    private Context context(Order authorized) {
        Order order = orders.lockById(authorized.getId());
        require(
                order != null
                        && Objects.equals(order.getUserId(), authorized.getUserId())
                        && Objects.equals(order.getMerchantId(), authorized.getMerchantId()),
                "订单归属已变化");
        OrderFulfillment state = fulfillment.lock(order.getId());
        require(state != null && Objects.equals(order.getPricingVersion(), 2), "该订单使用历史售后流程");
        OrderChargeSnapshot charge = charges.selectById(order.getId());
        require(charge != null, "原计价快照不存在");
        OrderAfterSaleAccount account = accounts.lock(order.getId());
        require(
                account != null
                        && Objects.equals(account.getProtocolVersion(), 2)
                        && (AfterSaleEnrollment.SETTLEMENT_RULE.equals(
                                        account.getSettlementRuleVersion())
                                || com.foodorder.common.settlement.SettlementRule.isD(
                                        account.getSettlementRuleVersion())),
                "该订单使用历史售后流程");
        if (com.foodorder.common.settlement.SettlementRule.isD(account.getSettlementRuleVersion()))
            com.foodorder.common.settlement.SettlementRule.parse(
                    account.getSettlementRuleVersion());
        return new Context(order, state, charge, account);
    }

    private AfterSaleAllocationCalculator.Plan plan(
            Context context, AfterSaleApplyCommand command) {
        RefundReasonPolicy.resolve(
                "NOT_STARTED".equals(context.fulfillment().getPreparationStatus())
                        ? "REFUND"
                        : "AFTER_SALES",
                command.reasonCode(),
                command.reasonDetails());
        List<AfterSaleAllocationCalculator.LineRequest> selected = new ArrayList<>();
        for (var item : command.items()) {
            OrderItem original = orderItems.selectById(item.orderItemId());
            require(
                    original != null
                            && Objects.equals(original.getOrderId(), context.order().getId()),
                    "售后商品不属于该订单");
            OrderItemAllocation allocation = allocations.selectById(item.orderItemId());
            require(
                    allocation != null
                            && Objects.equals(allocation.getOrderId(), context.order().getId()),
                    "原商品分配不存在");
            OrderAfterSaleItemBalance balance = balances.selectById(item.orderItemId());
            selected.add(
                    new AfterSaleAllocationCalculator.LineRequest(
                            allocation,
                            original.getQuantity(),
                            balance == null ? 0 : balance.getRefundedQuantity(),
                            item.quantity()));
        }
        return calculator.calculate(
                selected,
                command.packagingRefund(),
                command.deliveryRefund(),
                context.charge()
                        .getPackagingFee()
                        .subtract(
                                money(
                                        context.account() == null
                                                ? 0
                                                : context.account().getRefundedPackagingCents())),
                context.charge()
                        .getDeliveryFee()
                        .subtract(
                                money(
                                        context.account() == null
                                                ? 0
                                                : context.account().getRefundedDeliveryCents())));
    }

    private void requireReacquire(Context context, OrderAfterSale sale) {
        requireSettlementNotAuthorized(context.account());
        for (OrderAfterSaleItem item : saleItems(sale.getId())) {
            var balance = balances.selectById(item.getOrderItemId());
            require(
                    (balance == null ? 0 : balance.getRefundedQuantity())
                            == item.getFirstUnitNo() - 1,
                    "原售后单元已被后续售后处理，需重新申请");
        }
        require(
                sale.getPackagingRefund()
                                        .add(money(context.account().getRefundedPackagingCents()))
                                        .compareTo(context.charge().getPackagingFee())
                                <= 0
                        && sale.getDeliveryRefund()
                                        .add(money(context.account().getRefundedDeliveryCents()))
                                        .compareTo(context.charge().getDeliveryFee())
                                <= 0,
                "原售后费用额度已被后续售后占用");
    }

    private void requireApplicable(Order order, OrderFulfillment state) {
        require(properties.canApply(order.getMerchantId()), "该门店尚未开放独立售后申请");
        requireOriginalApplicable(order);
        var account = accounts.selectById(order.getId());
        requireSettlementNotAuthorized(account);
        boolean goodsRule = goodsRule(account);
        if (goodsRule) {
            LocalDateTime start =
                    "PICKUP".equals(state.getFulfillmentMode())
                            ? state.getPickedUpTime()
                            : state.getDeliveredTime();
            if ("COMPLETED".equals(order.getStatus())) require(start != null, "原送达或核销时间缺失");
            if (start != null)
                require(!start.isBefore(now().minusHours(24)), "已超过送达或核销后的常规售后期限，请联系人工客服");
        } else if ("COMPLETED".equals(order.getStatus()))
            require(
                    order.getCompletedTime() != null
                            && !order.getCompletedTime()
                                    .isBefore(now().minus(properties.completedWindow())),
                    "已超过售后期限");
    }

    private void requireSettlementNotAuthorized(OrderAfterSaleAccount account) {
        if (account != null
                && com.foodorder.common.settlement.SettlementRule.isD(
                        account.getSettlementRuleVersion()))
            require(
                    !accounts.settlementReleaseAuthorized(account.getOrderId()),
                    "该订单已授权结算释放，不能重新开启售后或仲裁，请联系人工核查");
    }

    private void requireOriginalApplicable(Order order) {
        require(
                Boolean.TRUE.equals(order.getPricingFinalized())
                        && Set.of("PAID", "ACCEPTED", "READY_FOR_RECEIPT", "COMPLETED")
                                .contains(order.getStatus()),
                "当前订单不可申请售后");
        require(
                RefundStatus.NONE.equals(RefundStatus.normalize(order.getRefundStatus())),
                "请先处理原整单退款");
    }

    private static boolean goodsRule(OrderAfterSaleAccount account) {
        return account != null
                && com.foodorder.common.settlement.SettlementRule.isD(
                        account.getSettlementRuleVersion())
                && com.foodorder.common.settlement.SettlementRule.parse(
                                account.getSettlementRuleVersion())
                        .goodsOnly();
    }

    private boolean fullRemaining(Context context, AfterSaleAllocationCalculator.Plan plan) {
        if (plan.packagingRefund()
                                .compareTo(
                                        context.charge()
                                                .getPackagingFee()
                                                .subtract(
                                                        money(
                                                                context.account()
                                                                        .getRefundedPackagingCents())))
                        != 0
                || plan.deliveryRefund()
                                .compareTo(
                                        context.charge()
                                                .getDeliveryFee()
                                                .subtract(
                                                        money(
                                                                context.account()
                                                                        .getRefundedDeliveryCents())))
                        != 0) return false;
        for (var item :
                orderItems.selectList(
                        new LambdaQueryWrapper<OrderItem>()
                                .eq(OrderItem::getOrderId, context.order().getId())
                                .last("LIMIT 100"))) {
            var balance = balances.selectById(item.getId());
            int remaining =
                    item.getQuantity() - (balance == null ? 0 : balance.getRefundedQuantity());
            if (remaining > 0
                    && plan.items().stream()
                            .noneMatch(
                                    line ->
                                            line.orderItemId().equals(item.getId())
                                                    && line.quantity() == remaining)) return false;
        }
        return true;
    }

    private PaymentRefundSourceDTO requireSource(Order order, OrderAfterSale sale) {
        Result<PaymentRefundSourceDTO> response =
                payments.refundSource(order.getUserId(), order.getId());
        if (!success(response) || response.getData() == null)
            throw BusinessException.fromResult(response, "原支付身份尚未确认");
        PaymentRefundSourceDTO source = response.getData();
        require(
                Objects.equals(source.getOrderId(), order.getId())
                        && source.getPayNo() != null
                        && !source.getPayNo().isBlank()
                        && source.getPayAttempt() != null
                        && source.getPayAttempt() > 0
                        && "PAID".equals(source.getStatus())
                        && source.getAmount() != null
                        && source.getAmount().compareTo(order.getTotalAmount()) == 0
                        && source.getAmount().compareTo(sale.getUserRefund()) >= 0,
                "原成功支付与售后方案不一致");
        return source;
    }

    private Order authorize(String actorType, Long actorId, Long orderId) {
        require(actorId != null && actorId > 0, "未登录");
        Order order = orders.selectById(orderId);
        require(order != null, "订单不存在");
        if ("USER".equals(actorType))
            require(Objects.equals(actorId, order.getUserId()), "无权操作该订单");
        else if ("MERCHANT".equals(actorType)) {
            var response = merchants.listActiveMerchantIds(actorId);
            if (!success(response) || response.getData() == null)
                throw BusinessException.fromResult(response, "商家权限确认失败");
            require(response.getData().contains(order.getMerchantId()), "无权操作该订单");
        } else require("ADMIN".equals(actorType), "无权操作该订单");
        return order;
    }

    private void updateAccount(OrderAfterSaleAccount account, Long activeId) {
        long next = account.getRowVersion() + 1;
        require(
                accounts.update(
                                null,
                                new UpdateWrapper<OrderAfterSaleAccount>()
                                        .set("active_after_sale_id", activeId)
                                        .set("row_version", next)
                                        .set("update_time", now())
                                        .eq("order_id", account.getOrderId())
                                        .eq("row_version", account.getRowVersion()))
                        == 1,
                "售后额度版本已变化");
        account.setActiveAfterSaleId(activeId);
        account.setRowVersion(next);
    }

    private AfterSaleActionVO audit(
            OrderAfterSale sale,
            OrderAfterSaleAccount account,
            String actorType,
            Long actorId,
            String action,
            String requestNo,
            String digest,
            String reason) {
        var row = handling == null ? null : handling.find(sale.getId(), false);
        AfterSaleActionVO result =
                new AfterSaleActionVO(
                        sale.getId(),
                        sale.getAfterSaleNo(),
                        sale.getStatus(),
                        sale.getRowVersion(),
                        account.getRowVersion(),
                        row == null ? null : row.version());
        OrderAfterSaleAction audit = new OrderAfterSaleAction();
        audit.setOrderId(sale.getOrderId());
        audit.setAfterSaleId(sale.getId());
        audit.setActorType(actorType);
        audit.setActorId(actorId);
        audit.setAction(action);
        audit.setRequestNo(requestNo);
        audit.setRequestDigest(digest);
        audit.setReason(reason);
        audit.setResultJson(json(result));
        audit.setCreateTime(now());
        require(actions.insert(audit) == 1, "售后动作保存失败");
        return result;
    }

    private AfterSaleActionVO replay(Long orderId, String requestNo, String digest) {
        var previous =
                actions.selectOne(
                        new LambdaQueryWrapper<OrderAfterSaleAction>()
                                .eq(OrderAfterSaleAction::getOrderId, orderId)
                                .eq(OrderAfterSaleAction::getRequestNo, requestNo));
        if (previous == null) return null;
        require(previous.getRequestDigest().equals(digest), "同一售后请求号不能改变参数");
        return result(previous);
    }

    private AfterSaleActionVO result(OrderAfterSaleAction action) {
        try {
            return JSON.readValue(action.getResultJson(), AfterSaleActionVO.class);
        } catch (Exception invalid) {
            throw new BusinessException("售后原动作记录无法读取，需核查");
        }
    }

    private AfterSaleVO view(OrderAfterSale sale, Context context, String actorType, Long actorId) {
        AfterSaleVO vo = AfterSaleVoMapper.INSTANCE.sale(sale);
        vo.setItems(
                saleItems(sale.getId()).stream().map(AfterSaleVoMapper.INSTANCE::item).toList());
        var row = handling == null ? null : handling.find(sale.getId(), false);
        vo.setHandling(handling == null ? null : handling.view(row));
        List<String> allowed = new ArrayList<>();
        Map<String, String> unavailable = new LinkedHashMap<>();
        boolean active = Objects.equals(context.account().getActiveAfterSaleId(), sale.getId());
        if ("USER".equals(actorType)) {
            if (active && Set.of("REQUESTED", "ARBITRATING").contains(sale.getStatus()))
                allowed.add("WITHDRAW");
            if ("REJECTED".equals(sale.getStatus())) {
                try {
                    require(context.account().getActiveAfterSaleId() == null, "已有新售后处理，请联系平台核查");
                    if (row == null) requireApplicable(context.order(), context.fulfillment());
                    else {
                        requireOriginalApplicable(context.order());
                        handling.requireArbitration(row);
                    }
                    requireReacquire(context, sale);
                    allowed.add("ARBITRATE");
                } catch (BusinessException ineligible) {
                    unavailable.put("ARBITRATE", ineligible.getMessage());
                }
            }
        } else if (active && "MERCHANT".equals(actorType) && "REQUESTED".equals(sale.getStatus()))
            allowed.addAll(List.of("APPROVE", "REJECT"));
        else if (active && "ADMIN".equals(actorType) && "ARBITRATING".equals(sale.getStatus())) {
            if (row == null) allowed.addAll(List.of("APPROVE", "REJECT"));
            else if (row.claimedBy() == null) allowed.add("CLAIM");
            else if (row.claimedBy().equals(actorId))
                allowed.addAll(List.of("APPROVE", "REJECT", "RELEASE"));
            else {
                allowed.add("TAKEOVER");
                unavailable.put("APPROVE", "该售后由其他管理员处理");
            }
        }
        vo.setAllowedActions(List.copyOf(allowed));
        vo.setUnavailableReasons(Map.copyOf(unavailable));
        return vo;
    }

    private Object digestCommand(AfterSaleActionCommand command) {
        if (command.expectedHandlingVersion() != null) return command;
        // 旧动作摘要保持原五字段及顺序，新增可选字段不改变原号回放。
        Map<String, Object> legacy = new LinkedHashMap<>();
        legacy.put("requestNo", command.requestNo());
        legacy.put("expectedVersion", command.expectedVersion());
        legacy.put("expectedAfterSaleVersion", command.expectedAfterSaleVersion());
        legacy.put("expectedFulfillmentVersion", command.expectedFulfillmentVersion());
        legacy.put("reason", command.reason());
        return legacy;
    }

    private List<OrderAfterSaleItem> saleItems(Long saleId) {
        return items.selectList(
                new LambdaQueryWrapper<OrderAfterSaleItem>()
                        .eq(OrderAfterSaleItem::getAfterSaleId, saleId)
                        .orderByAsc(OrderAfterSaleItem::getOrderItemId)
                        .last("LIMIT 100"));
    }

    private void enqueue(OrderAfterSale sale, String kind, Map<String, Object> payload) {
        new AfterSaleEffectOutbox(effects)
                .enqueue(
                        sale.getOrderId(),
                        sale.getId(),
                        sale.getAfterSaleNo(),
                        kind,
                        payload,
                        now());
    }

    private void validate(AfterSaleApplyCommand command, boolean applying) {
        require(
                command != null
                        && command.requestNo() != null
                        && command.requestNo().matches("[A-Za-z0-9_-]{1,64}")
                        && command.expectedVersion() != null
                        && command.expectedVersion() >= 0
                        && command.expectedFulfillmentVersion() != null
                        && command.expectedFulfillmentVersion() >= 0
                        && command.items() != null
                        && command.items().size() <= 100
                        && command.reasonCode() != null
                        && (command.reasonDetails() == null
                                || command.reasonDetails().length() <= 120)
                        && command.evidenceFileIds() != null
                        && command.evidenceFileIds().size() <= 5
                        && command.evidenceFileIds().stream().allMatch(id -> id != null && id > 0),
                "售后参数不合法");
        require(
                command.items().stream()
                        .allMatch(
                                item ->
                                        item != null
                                                && item.orderItemId() != null
                                                && item.orderItemId() > 0
                                                && item.quantity() > 0),
                "售后商品参数不合法");
        require(command.evidenceFileIds().isEmpty() || evidence != null, "私有凭证访问能力未安装");
        if (applying)
            require(
                    command.previewDigest() != null
                            && command.previewDigest().matches("[a-f0-9]{64}"),
                    "请先预览并确认退款方案");
    }

    private void validate(AfterSaleActionCommand command) {
        require(
                command != null
                        && command.requestNo() != null
                        && command.requestNo().matches("[A-Za-z0-9_-]{1,64}")
                        && command.expectedVersion() != null
                        && command.expectedVersion() >= 0
                        && command.expectedAfterSaleVersion() != null
                        && command.expectedAfterSaleVersion() >= 0
                        && command.expectedFulfillmentVersion() != null
                        && command.expectedFulfillmentVersion() >= 0
                        && (command.reason() == null || command.reason().length() <= 120),
                "售后动作参数不合法");
    }

    private String previewDigest(
            Context context,
            AfterSaleAllocationCalculator.Plan plan,
            AfterSaleApplyCommand command) {
        return hash(
                Arrays.asList(
                        context.order().getId(),
                        version(context.account()),
                        context.fulfillment().getRowVersion(),
                        plan,
                        command.reasonCode(),
                        command.reasonDetails(),
                        command.evidenceFileIds()));
    }

    private void validateEvidence(Long userId, Long orderId, List<Long> ids) {
        if (!ids.isEmpty()) evidence.validate(userId, orderId, ids);
    }

    private long version(OrderAfterSaleAccount account) {
        return account == null ? 0L : account.getRowVersion();
    }

    private String hash(Object input) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(json(input).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private String json(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception invalid) {
            throw new BusinessException("售后参数无法保存");
        }
    }

    private BigDecimal money(long cents) {
        return BigDecimal.valueOf(cents, 2);
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), clock.getZone());
    }

    private void requireEnabled() {
        require(ready, "独立售后能力未安装");
    }

    private boolean success(Result<?> response) {
        return response != null
                && response.getCode() == 200
                && (response.getOutcome() == null
                        || response.getOutcome() == OutcomeStatus.SUCCESS);
    }

    private void require(boolean condition, String message) {
        if (!condition) throw new BusinessException(409, message);
    }

    private record Context(
            Order order,
            OrderFulfillment fulfillment,
            OrderChargeSnapshot charge,
            OrderAfterSaleAccount account) {}
}
