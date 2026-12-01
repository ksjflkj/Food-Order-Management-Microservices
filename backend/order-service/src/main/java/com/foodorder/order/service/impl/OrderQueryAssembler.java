package com.foodorder.order.service.impl;

import com.foodorder.order.mapper.OrderChargeSnapshotMapper;
import com.foodorder.order.vo.OrderChargeVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.web.PageSupport;
import com.foodorder.order.dto.AdminOrderQueryDTO;
import com.foodorder.order.dto.AssistantMerchantOrderQueryDTO;
import com.foodorder.order.dto.AssistantMerchantOrderWorkbenchQueryDTO;
import com.foodorder.order.dto.AssistantMerchantSalesTrendQueryDTO;
import com.foodorder.order.config.OrderProperties;
import com.foodorder.order.dto.MerchantOrderQueryDTO;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderItem;
import com.foodorder.order.mapper.OrderItemMapper;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.vo.AdminOrderDetailVO;
import com.foodorder.order.vo.AdminOrderVO;
import com.foodorder.order.vo.AssistantMerchantOrderDetailVO;
import com.foodorder.order.vo.AssistantMerchantOrderSearchVO;
import com.foodorder.order.vo.AssistantMerchantOrderWorkbenchVO;
import com.foodorder.order.vo.AssistantMerchantSalesTrendVO;
import com.foodorder.order.vo.MerchantOrderDetailVO;
import com.foodorder.order.vo.MerchantOrderVO;
import com.foodorder.order.vo.OrderDetailVO;
import com.foodorder.order.vo.OrderListVO;
import com.foodorder.order.vo.OrderLifecycleVO;
import com.foodorder.order.vo.OrderPaymentSnapshotVO;
import com.foodorder.order.vo.OrderReviewableVO;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 普通订单查询与生命周期展示；助手的受限查询由独立协作者处理，保留既有服务入口。 */
final class OrderQueryAssembler {
    /** 订单号前缀搜索返回的 ID 上限，防止短前缀把无界 ID 列表交给调用方拼 IN 子句。 */
    private static final int ORDER_NO_SEARCH_LIMIT = 500;
    private static final String USER_AFTER_SALES_FILTER = "AFTER_SALES";
    private static final Set<String> USER_ACTIVE_REFUND_STATUSES = Set.of(
            RefundStatus.PENDING, RefundStatus.REJECTED,
            RefundStatus.ARBITRATING, RefundStatus.PROCESSING
    );

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final OrderRemoteGateway remoteGateway;
    private final OrderLifecyclePolicy policy;
    private final AssistantMerchantOrderQuery assistantOrders;
    private final AssistantMerchantSalesQuery assistantSales;
    private final OrderChargeSnapshotMapper chargeMapper;
    private final OrderFulfillmentReader fulfillmentReader;
    private final AfterSaleGuard afterSaleGuard;

    OrderQueryAssembler(OrderMapper orderMapper, OrderItemMapper orderItemMapper, OrderRemoteGateway remoteGateway) {
        this(orderMapper, orderItemMapper, remoteGateway,
                new OrderProperties(Duration.ofMinutes(15), Duration.ofMinutes(5)), Clock.systemDefaultZone());
    }

    OrderQueryAssembler(
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            OrderRemoteGateway remoteGateway,
            OrderProperties properties,
            Clock clock
    ) {
        this(orderMapper, orderItemMapper, remoteGateway, properties, clock, null);
    }

    OrderQueryAssembler(OrderMapper orderMapper, OrderItemMapper orderItemMapper, OrderRemoteGateway remoteGateway,
                        OrderProperties properties, Clock clock,
                        OrderChargeSnapshotMapper chargeMapper) {
        this(orderMapper, orderItemMapper, remoteGateway, properties, clock, chargeMapper, null);
    }

    OrderQueryAssembler(OrderMapper orderMapper, OrderItemMapper orderItemMapper, OrderRemoteGateway remoteGateway,
                        OrderProperties properties, Clock clock, OrderChargeSnapshotMapper chargeMapper, OrderFulfillmentReader fulfillmentReader) {
        this(orderMapper,orderItemMapper,remoteGateway,properties,clock,chargeMapper,fulfillmentReader,null);
    }
    OrderQueryAssembler(OrderMapper orderMapper, OrderItemMapper orderItemMapper, OrderRemoteGateway remoteGateway,
                        OrderProperties properties, Clock clock, OrderChargeSnapshotMapper chargeMapper,
                        OrderFulfillmentReader fulfillmentReader,AfterSaleGuard afterSaleGuard) {
        this.fulfillmentReader = fulfillmentReader;
        this.afterSaleGuard = afterSaleGuard;
        this.orderMapper = orderMapper;
        this.chargeMapper = chargeMapper;
        this.orderItemMapper = orderItemMapper;
        this.remoteGateway = remoteGateway;
        this.policy = new OrderLifecyclePolicy(properties, clock);
        AssistantMerchantQueryScope assistantScope = new AssistantMerchantQueryScope(remoteGateway);
        this.assistantOrders = new AssistantMerchantOrderQuery(
                orderMapper, orderItemMapper, assistantScope, policy, clock, fulfillmentReader);
        this.assistantSales = new AssistantMerchantSalesQuery(orderMapper, orderItemMapper, assistantScope, clock);
    }

    /**
     * 我的订单，分页。
     *
     * <p>原实现是无 LIMIT 的 {@code selectList(eq(userId).orderByDesc(createTime))}，
     * 并且被 {@code @GetMapping} 直接返回 {@code List}：重度用户的全部历史订单会一次性
     * 出库、映射成 VO、再整体序列化成一个 JSON 响应。订单只增不减，这条路径没有上界。
     */
    Page<OrderListVO> pageMyOrders(Long userId, Long current, Long size, String status) {
        Page<Order> page = new Page<>(PageSupport.current(current), PageSupport.size(size));
        LambdaQueryWrapper<Order> wrapper = new LambdaQueryWrapper<Order>()
                .eq(Order::getUserId, userId);
        if (hasText(status)) {
            String normalizedStatus = status.trim();
            if (USER_AFTER_SALES_FILTER.equals(normalizedStatus)) {
                wrapper.in(Order::getRefundStatus, USER_ACTIVE_REFUND_STATUSES);
            } else {
                wrapper.eq(Order::getStatus, normalizedStatus);
            }
        }
        wrapper.orderByDesc(Order::getCreateTime);
        orderMapper.selectPage(page, wrapper);

        Page<OrderListVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(page.getRecords().stream()
                .map(this::toListVO)
                .toList());
        return voPage;
    }

    OrderDetailVO getOrderDetail(Long userId, Long id) {
        Order order = orderMapper.selectById(id);
        if (order == null || !userId.equals(order.getUserId())) {
            throw new BusinessException("订单不存在或无权查看");
        }
        return toDetailVO(order, listOrderItems(id));
    }

    Order requirePaymentOrder(Long userId, Long id) {
        Order order = orderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("订单不存在");
        }
        if (!userId.equals(order.getUserId())) {
            throw new BusinessException("无权支付该订单");
        }
        return order;
    }

    OrderPaymentSnapshotVO toPaymentSnapshot(Order order) {
        return OrderVoMapper.INSTANCE.toPaymentSnapshot(order);
    }

    /**
     * 商家订单，分页。原实现同样是无 LIMIT 的 selectList 直接返回 List：
     * 老店铺的历史订单会全量出库，并且每页都要为其中的 userId 批量回查用户名。
     */
    Page<MerchantOrderVO> pageMerchantOrders(Long merchantUserId, Long current, Long size) {
        MerchantOrderQueryDTO query = new MerchantOrderQueryDTO();
        query.setCurrent(current);
        query.setSize(size);
        return pageMerchantOrders(merchantUserId, query);
    }

    Page<MerchantOrderVO> pageMerchantOrders(Long merchantUserId, MerchantOrderQueryDTO query) {
        MerchantOrderQueryDTO safeQuery = query == null ? new MerchantOrderQueryDTO() : query;
        Page<MerchantOrderVO> voPage = new Page<>(
                PageSupport.current(safeQuery.getCurrent()),
                PageSupport.size(safeQuery.getSize())
        );
        List<Long> merchantIds = remoteGateway.requireActiveMerchantIds(merchantUserId);
        if (merchantIds.isEmpty()) {
            // 没有已生效店铺时直接回空页：不能落到 SQL，否则 merchant_id IN () 是语法错误。
            voPage.setRecords(List.of());
            voPage.setTotal(0);
            return voPage;
        }
        Page<Order> page = new Page<>(voPage.getCurrent(), voPage.getSize());
        LambdaQueryWrapper<Order> wrapper = new LambdaQueryWrapper<Order>()
                .in(Order::getMerchantId, merchantIds);
        if (hasText(safeQuery.getStatus())) {
            wrapper.eq(Order::getStatus, safeQuery.getStatus().trim());
        }
        if (hasText(safeQuery.getRefundStatus())) {
            wrapper.eq(Order::getRefundStatus, safeQuery.getRefundStatus().trim());
        }
        if (hasText(safeQuery.getKeyword())) {
            String keyword = safeQuery.getKeyword().trim();
            wrapper.and(search -> search
                    .like(Order::getOrderNo, keyword)
                    .or()
                    .like(Order::getRemark, keyword));
        }
        wrapper.orderByDesc(Order::getCreateTime);
        orderMapper.selectPage(page, wrapper);

        // 用户名只为当页记录回查，不再为全量订单回查。
        Map<Long, String> usernames = loadUserDisplayNames(page.getRecords());
        voPage.setTotal(page.getTotal());
        voPage.setRecords(page.getRecords().stream()
                .map(order -> toMerchantOrderVO(order, usernames))
                .toList());
        return voPage;
    }

    MerchantOrderDetailVO getMerchantOrderDetail(Long merchantUserId, Long id) {
        Order order = orderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("订单不存在");
        }
        if (!ownsOrder(merchantUserId, order)) {
            throw new BusinessException("无权查看该订单");
        }
        Map<Long, String> usernames = loadUserDisplayNames(List.of(order));
        return toMerchantOrderDetailVO(order, listOrderItems(id), usernames);
    }

    AssistantMerchantOrderSearchVO searchAssistantMerchantOrders(
            Long merchantUserId,
            AssistantMerchantOrderQueryDTO query
    ) {
        return assistantOrders.search(merchantUserId, query);
    }

    AssistantMerchantOrderDetailVO getAssistantMerchantOrderDetail(Long merchantUserId, Long id) {
        return assistantOrders.detail(merchantUserId, id);
    }

    AssistantMerchantOrderWorkbenchVO getAssistantMerchantOrderWorkbench(
            Long merchantUserId,
            AssistantMerchantOrderWorkbenchQueryDTO query
    ) {
        return assistantOrders.workbench(merchantUserId, query);
    }

    AssistantMerchantSalesTrendVO getAssistantMerchantSalesTrend(
            Long merchantUserId,
            AssistantMerchantSalesTrendQueryDTO query
    ) {
        return assistantSales.trend(merchantUserId, query);
    }

    Page<AdminOrderVO> pageAdminOrders(AdminOrderQueryDTO dto) {
        Page<Order> page = new Page<>(PageSupport.current(dto.getCurrent()), PageSupport.size(dto.getSize()));
        LambdaQueryWrapper<Order> wrapper = new LambdaQueryWrapper<>();
        if (hasText(dto.getOrderNo())) {
            // likeRight 而非 like：前后模糊（%值%）用不上 order_no 的索引，每次搜索都是全表扫描。
            // 订单号是「ORD + 时间戳 + 随机位」的前缀结构，按前缀查既能命中索引，
            // 也覆盖了实际用法（粘贴完整单号、或用 ORD+日期查某天的单）。
            // 行为变化：不再支持只输入单号中段/尾段来搜索。
            wrapper.likeRight(Order::getOrderNo, dto.getOrderNo());
        }
        if (hasText(dto.getStatus())) {
            wrapper.eq(Order::getStatus, dto.getStatus());
        }
        if (hasText(dto.getRefundStatus())) {
            wrapper.eq(Order::getRefundStatus, dto.getRefundStatus());
        }
        wrapper.orderByDesc(Order::getCreateTime);

        orderMapper.selectPage(page, wrapper);

        Map<Long, String> usernames = loadUserDisplayNames(page.getRecords());
        Page<AdminOrderVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(page.getRecords().stream()
                .map(order -> toAdminOrderVO(order, usernames))
                .toList());
        return voPage;
    }

    AdminOrderDetailVO getAdminOrderDetail(Long id) {
        Order order = orderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("订单不存在");
        }
        Map<Long, String> usernames = loadUserDisplayNames(List.of(order));
        return toAdminOrderDetailVO(order, listOrderItems(id), usernames);
    }

    OrderReviewableVO getReviewableOrder(Long userId, Long id) {
        Order order = orderMapper.selectById(id);
        if (order == null || !Objects.equals(userId, order.getUserId())) {
            throw new BusinessException("订单不存在或无权评价");
        }
        OrderReviewableVO vo = new OrderReviewableVO();
        vo.setOrderId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setUserId(order.getUserId());
        vo.setMerchantId(order.getMerchantId());
        vo.setMerchantName(formatShopName(order));
        vo.setStatus(order.getStatus());
        boolean reviewable = policy.canReview(order);
        boolean goodsRemain = afterSaleGuard == null || afterSaleGuard.eligibility(id,true).canReview();
        reviewable &= goodsRemain;
        vo.setReviewable(reviewable);
        vo.setMessage(reviewable ? null : !goodsRemain ? "原商品已全部售后处理，不能新增评价" : "只有已完成订单才可以评价");
        return vo;
    }

    /**
     * 按订单号前缀查订单 ID，供 review-service 的后台评价搜索用。
     *
     * <p>likeRight 的理由同 {@link #pageAdminOrders}：前后模糊用不上索引。
     *
     * <p>另加了 LIMIT：调用方拿到这批 ID 后直接塞进 {@code IN (...)}，
     * 而这里原先无上界 —— 一个「ORD2026」这样的短前缀能匹配全年订单，
     * 生成含数万个 ID 的 IN 子句，在 max_allowed_packet / SQL 解析层面就会失败
     * （与 P2-8 里热销菜那处无界 IN 是同一类问题）。搜索场景下截断比打爆连接合理。
     */
    List<Long> listOrderIdsByOrderNo(String orderNo) {
        if (!hasText(orderNo)) {
            return List.of();
        }
        return orderMapper.selectList(new LambdaQueryWrapper<Order>()
                        .likeRight(Order::getOrderNo, orderNo)
                        .orderByDesc(Order::getCreateTime)
                        .last("LIMIT " + ORDER_NO_SEARCH_LIMIT))
                .stream()
                .map(Order::getId)
                .toList();
    }

    boolean ownsOrder(Long merchantUserId, Order order) {
        return remoteGateway.requireActiveMerchantIds(merchantUserId).contains(order.getMerchantId());
    }

    Order requireOperableMerchantOrder(Long merchantUserId, Long id) {
        Order order = orderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("订单不存在");
        }
        if (!ownsOrder(merchantUserId, order)) {
            throw new BusinessException("无权操作该订单");
        }
        return order;
    }

    Order requireAuthorizedMerchantOrder(Long id, Long authorizedMerchantId) {
        Order order = orderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("订单不存在");
        }
        if (!authorizedMerchantId.equals(order.getMerchantId())) {
            throw new BusinessException("无权操作该订单");
        }
        return order;
    }

    List<OrderItem> listOrderItems(Long orderId) {
        return orderItemMapper.selectList(new LambdaQueryWrapper<OrderItem>()
                .eq(OrderItem::getOrderId, orderId)
                .orderByAsc(OrderItem::getId));
    }

    OrderListVO toListVO(Order order) {
        OrderListVO vo = OrderVoMapper.INSTANCE.toListVO(order);
        applyLifecycle(vo, order);
        return vo;
    }

    private OrderDetailVO toDetailVO(Order order, List<OrderItem> items) {
        OrderDetailVO vo = OrderVoMapper.INSTANCE.toDetailVO(order);
        vo.setCharges(readCharges(order));
        vo.setItems(items.stream().map(OrderVoMapper.INSTANCE::toItemVO).toList());
        applyLifecycle(vo, order);
        return vo;
    }

    private AdminOrderVO toAdminOrderVO(Order order, Map<Long, String> usernames) {
        AdminOrderVO vo = OrderVoMapper.INSTANCE.toAdminOrderVO(order);
        vo.setUsername(formatUsername(order.getUserId(), usernames));
        vo.setShopName(formatShopName(order));
        applyLifecycle(vo, order);
        return vo;
    }

    private AdminOrderDetailVO toAdminOrderDetailVO(
            Order order,
            List<OrderItem> items,
            Map<Long, String> usernames
    ) {
        AdminOrderDetailVO vo = OrderVoMapper.INSTANCE.toAdminOrderDetailVO(order);
        vo.setCharges(readCharges(order));
        vo.setUsername(formatUsername(order.getUserId(), usernames));
        vo.setShopName(formatShopName(order));
        vo.setItems(items.stream().map(OrderVoMapper.INSTANCE::toItemVO).toList());
        applyLifecycle(vo, order);
        return vo;
    }

    private MerchantOrderVO toMerchantOrderVO(Order order, Map<Long, String> usernames) {
        MerchantOrderVO vo = OrderVoMapper.INSTANCE.toMerchantOrderVO(order);
        vo.setUsername(formatUsername(order.getUserId(), usernames));
        applyLifecycle(vo, order);
        return vo;
    }

    private MerchantOrderDetailVO toMerchantOrderDetailVO(
            Order order,
            List<OrderItem> items,
            Map<Long, String> usernames
    ) {
        MerchantOrderDetailVO vo = OrderVoMapper.INSTANCE.toMerchantOrderDetailVO(order);
        vo.setCharges(readCharges(order));
        vo.setUsername(formatUsername(order.getUserId(), usernames));
        vo.setItems(items.stream().map(OrderVoMapper.INSTANCE::toItemVO).toList());
        applyLifecycle(vo, order);
        return vo;
    }

    private OrderChargeVO readCharges(Order order) {
        if (!Integer.valueOf(2).equals(order.getPricingVersion()) || chargeMapper == null) { return null; }
        return OrderPricingSnapshotMapper.INSTANCE.toChargeVO(chargeMapper.selectById(order.getId()));
    }

    private void applyLifecycle(OrderLifecycleVO vo, Order order) {
        if (fulfillmentReader != null) { fulfillmentReader.attach(order); }
        OrderFulfillmentVoMapper.INSTANCE.attachLifecycle(order, vo);
        String role = vo instanceof MerchantOrderVO || vo instanceof MerchantOrderDetailVO ? "MERCHANT"
                : vo instanceof AdminOrderVO || vo instanceof AdminOrderDetailVO ? "ADMIN" : "USER";
        var promise = fulfillmentReader == null ? null : fulfillmentReader.promise(order);
        vo.setFulfillmentPromise(promise);
        vo.setFulfillmentExceptionEnrolled(fulfillmentReader!=null && fulfillmentReader.exceptionEnrolled(order));
        vo.setPickupCase(fulfillmentReader==null?null:fulfillmentReader.pickup(order));
        vo.setFulfillmentResolution(fulfillmentReader==null?null:fulfillmentReader.resolution(order));
        var actions=OrderFulfillmentPolicy.allowed(order, role, promise != null && promise.enrolled());
        vo.setAllowedFulfillmentActions(fulfillmentReader==null?actions:fulfillmentReader.actions(order,role,actions));
        vo.setRefundStatus(policy.refundStatus(order));
        vo.setRefundOriginStatus(order.getRefundOriginStatus());
        vo.setRefundMode(policy.refundMode(order));
        vo.setReadyTime(order.getReadyTime());
        vo.setCompletedTime(order.getCompletedTime());
        AfterSaleGuard.Eligibility afterSale = afterSaleGuard == null ? new AfterSaleGuard.Eligibility(false,false,true)
                : afterSaleGuard.eligibility(order.getId(),policy.canReview(order));
        vo.setAfterSalesDeadline(AfterSaleGuard.afterSalesDeadline(order,afterSale,policy.afterSalesDeadline(order)));
        vo.setCanCancel(policy.canCancel(order) && !afterSale.history());
        vo.setCanApplyRefund(policy.canApplyRefund(order) && !afterSale.enrolled());
        vo.setCanConfirmReceived(policy.canConfirmReceived(order));
        vo.setCanEscalate(policy.canEscalate(order) && !afterSale.enrolled());
        vo.setCanReview(policy.canReview(order) && afterSale.canReview());
        vo.setCanAccept(policy.canAccept(order));
        vo.setCanMarkReady(policy.canMarkReady(order));
        vo.setCanReviewRefund(policy.canReviewRefund(order));
        vo.setCanArbitrate(policy.canArbitrate(order));
        vo.setResourceCompensationDescription(policy.resourceCompensationDescription(order));
    }

    private Map<Long, String> loadUserDisplayNames(List<Order> orders) {
        List<Long> userIds = orders.stream()
                .map(Order::getUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return remoteGateway.loadUserDisplayNames(userIds);
    }

    private String formatUsername(Long userId, Map<Long, String> usernames) {
        String username = userId == null ? null : usernames.get(userId);
        return hasText(username) ? username : "用户#" + userId;
    }

    private String formatShopName(Order order) {
        if (hasText(order.getMerchantName())) {
            return order.getMerchantName();
        }
        return "商家#" + order.getMerchantId();
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
