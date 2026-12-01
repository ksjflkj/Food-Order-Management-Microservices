package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.client.dto.ProductDishSnapshotDTO;
import com.foodorder.order.client.dto.ProductDishSkuSnapshotDTO;
import com.foodorder.order.config.OrderProperties;
import com.foodorder.order.constant.OrderSourceType;
import com.foodorder.order.dto.OrderCreateDTO;
import com.foodorder.order.entity.Cart;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderItem;
import com.foodorder.order.mapper.CartMapper;
import com.foodorder.order.mapper.OrderItemMapper;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.util.OrderNoGenerator;
import com.foodorder.order.vo.OrderCreateVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Slf4j
final class OrderCreationCoordinator {
    private static final OrderProperties DEFAULT_PROPERTIES =
            new OrderProperties(Duration.ofMinutes(15), Duration.ofMinutes(5));
    // 与 SeckillOrderMaterializationServiceImpl.MAX_INSERT_ATTEMPTS 对齐。
    private static final int MAX_ORDER_NO_ATTEMPTS = 5;

    private final CartMapper cartMapper;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final OrderRemoteGateway remoteGateway;
    private final TransactionTemplate transactionTemplate;
    private final OrderNoGenerator orderNoGenerator;
    private final OrderProperties properties;
    private final Clock clock;
    private final QuotedOrderCreationCoordinator quotedOrders;

    OrderCreationCoordinator(
            CartMapper cartMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            OrderRemoteGateway remoteGateway,
            TransactionTemplate transactionTemplate
    ) {
        this(cartMapper, orderMapper, orderItemMapper, remoteGateway, transactionTemplate,
                new OrderNoGenerator(), DEFAULT_PROPERTIES, Clock.systemDefaultZone());
    }

    OrderCreationCoordinator(
            CartMapper cartMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            OrderRemoteGateway remoteGateway,
            TransactionTemplate transactionTemplate,
            OrderNoGenerator orderNoGenerator
    ) {
        this(cartMapper, orderMapper, orderItemMapper, remoteGateway, transactionTemplate,
                orderNoGenerator, DEFAULT_PROPERTIES, Clock.systemDefaultZone());
    }

    OrderCreationCoordinator(
            CartMapper cartMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            OrderRemoteGateway remoteGateway,
            TransactionTemplate transactionTemplate,
            OrderNoGenerator orderNoGenerator,
            OrderProperties properties,
            Clock clock
    ) {
        this(cartMapper, orderMapper, orderItemMapper, remoteGateway, transactionTemplate, orderNoGenerator, properties, clock, null);
    }

    OrderCreationCoordinator(CartMapper cartMapper, OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                             OrderRemoteGateway remoteGateway, TransactionTemplate transactionTemplate,
                             OrderNoGenerator orderNoGenerator, OrderProperties properties, Clock clock,
                             QuotedOrderCreationCoordinator quotedOrders) {
        this.cartMapper = cartMapper;
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.remoteGateway = remoteGateway;
        this.transactionTemplate = transactionTemplate;
        this.orderNoGenerator = orderNoGenerator;
        this.properties = properties == null ? DEFAULT_PROPERTIES : properties;
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
        this.quotedOrders = quotedOrders;
    }

    // 关键：所有远程调用（扣库存/算折扣/核销券/发通知）都在事务之外执行，本地事务只裹订单与订单项两次写库，
    // 避免行锁跨远程调用持有导致连接池雪崩。订单先落库以拿到 orderId（券核销与库存回补幂等键都需要它），
    // 若后续远程步骤失败则通过补偿删除订单并回滚库存/券；即便进程崩溃遗留 PENDING_PAYMENT 订单，
    // 也会被 cancelTimeoutPendingOrders 兜底取消并回补资源。
    OrderCreateVO createOrder(Long userId, OrderCreateDTO dto) {
        return createOrder(userId, dto, OrderSourceType.NORMAL, null, null, null);
    }

    OrderCreateVO createOrder(Long userId, OrderCreateDTO dto, String requestNo) {
        if (requestNo == null || requestNo.isBlank()) {
            throw new BusinessException(400, "Idempotency-Key 不能为空");
        }
        String requestFingerprint = fingerprintRequest(userId, dto);
        Order existing = findBySource(OrderSourceType.NORMAL, requestNo);
        if (existing != null) {
            return requireReusableNormalOrder(existing, userId, requestFingerprint);
        }
        try {
            return createOrder(
                    userId, dto, OrderSourceType.NORMAL, requestNo, null, requestFingerprint
            );
        } catch (ExistingOrderRequestException ex) {
            return requireReusableNormalOrder(ex.order(), userId, requestFingerprint);
        }
    }

    OrderCreateVO getOrderCreateResult(Long userId, String requestNo) {
        Order existing = findBySource(OrderSourceType.NORMAL, requestNo);
        if (existing == null) {
            throw new BusinessException(404, "未找到该下单请求的结果");
        }
        requireNormalOrderOwner(existing, userId);
        requireNormalOrderReady(existing);
        return toCreateVO(existing);
    }

    OrderCreateVO createAssistantOrder(
            Long userId,
            OrderCreateDTO dto,
            String actionId,
            BigDecimal expectedPayableAmount
    ) {
        String fingerprint = dto.getFulfillmentMode() == null ? null : fingerprintRequest(userId, dto);
        Order existing = findBySource(OrderSourceType.AI_ASSISTANT, actionId);
        if (existing != null) {
            return requireReusableAssistantOrder(existing, userId, expectedPayableAmount, fingerprint);
        }
        try {
            return createOrder(
                    userId, dto, OrderSourceType.AI_ASSISTANT, actionId, expectedPayableAmount, fingerprint
            );
        } catch (RuntimeException ex) {
            Order raced = findBySource(OrderSourceType.AI_ASSISTANT, actionId);
            if (raced != null) {
                return requireReusableAssistantOrder(raced, userId, expectedPayableAmount, fingerprint);
            }
            throw ex;
        }
    }

    private OrderCreateVO createOrder(
            Long userId,
            OrderCreateDTO dto,
            String sourceType,
            String sourceNo,
            BigDecimal expectedPayableAmount,
            String requestFingerprint
    ) {
        // 报价冻结及履约状态尚未落地时，明确的新模式不能降级成只存商品价的旧订单。
        // 已有请求在外层先回放，后续关停新建能力也不会阻断在途订单的幂等查询。
        if (dto.getFulfillmentMode() != null) {
            if (quotedOrders == null || !(OrderSourceType.NORMAL.equals(sourceType) || OrderSourceType.AI_ASSISTANT.equals(sourceType))) {
                throw new BusinessException(409, "新计价下单尚未开放，请使用现有下单流程");
            }
            return quotedOrders.create(userId, dto, sourceNo, requestFingerprint, sourceType, expectedPayableAmount, remoteGateway);
        }
        if (dto.getQuoteNo() != null) { throw new BusinessException("报价订单必须明确履约方式"); }
        List<Cart> carts = loadCartsForOrder(userId);
        if (carts.isEmpty()) {
            throw new BusinessException("购物车为空");
        }

        Long merchantId = requireSingleMerchant(carts);
        String merchantName = remoteGateway.loadMerchantName(merchantId);
        Map<Long, ProductDishSnapshotDTO> dishMap = remoteGateway.loadDishMap(carts);
        List<OrderItem> items = carts.stream()
                .map(cart -> buildOrderItem(cart, requireAvailableDish(dishMap.get(cart.getDishId()), cart)))
                .toList();
        // 先用同一套“分”级计算器生成商品基数；折扣仍在后续远程营销阶段取得，
        // 因此这里不提前猜测承担方，只把基础金额的舍入和数量校验统一起来。
        BigDecimal totalAmount = OrderPricingCalculator.fromOrderItems(items).goodsAmount();

        // 事务1：订单 + 订单项一并落库。订单项内容只依赖购物车与菜品快照（均已在上面算好），不依赖任何远程结果，
        // 因此必须与订单同事务提交：否则「扣库存成功、order_items 尚未落库」的崩溃窗口里，
        // 超时兜底取消会因 listOrderItems 为空而拿不到回补明细，库存永久漏补。
        Order order = insertOrderWithItems(
                userId, merchantId, merchantName, totalAmount, dto, items,
                sourceType, sourceNo, requestFingerprint
        );

        Map<Long, Integer> attemptedQuantities = new LinkedHashMap<>();
        // 「是否指定了券」而非「核销是否返回成功」：useCoupon 超时/失败时下游可能已核销，
        // 用返回值判断会漏补，把券永久锁在这张作废订单上。restoreCoupon 以 orderId 幂等且
        // 未核销时为 no-op，宁可多调一次也不能漏调。
        boolean couponAttempted = dto.getCouponId() != null;
        boolean discountApplied = false;
        try {
            // 远程阶段（无事务）：同步扣库存做前置校验，随后算活动折扣、核销优惠券。
            deductStock(order.getId(), items, attemptedQuantities);

            BigDecimal activityDiscount = remoteGateway.calculateActivityDiscount(totalAmount, merchantId);
            BigDecimal couponDiscount = remoteGateway.useCouponIfPresent(userId, order.getId(), totalAmount, merchantId, dto);
            BigDecimal discountAmount = activityDiscount.add(couponDiscount).min(totalAmount);
            if (discountAmount.compareTo(BigDecimal.ZERO) > 0) {
                discountApplied = true;
                order.setOriginalAmount(totalAmount);
                order.setDiscountAmount(discountAmount);
                order.setTotalAmount(totalAmount.subtract(discountAmount).max(BigDecimal.ZERO));
            }
            if (expectedPayableAmount != null
                    && order.getTotalAmount().compareTo(expectedPayableAmount) != 0) {
                throw new BusinessException(409, "订单金额已变化，请重新预览并确认");
            }

            // 事务2：定价定格并删除本次捕获的购物车项。无论有无折扣都必须执行：
            // 事务1提交后订单即对外可见，pricing_finalized=0 期间支付快照拒发（getPaymentSnapshot
            // 的定价闸门），否则「折扣尚未回写」的窗口内用户会按折扣前金额真实扣款。
            // 走到此处的订单若进程崩溃遗留 0，超时关单会兜底取消，不会产生可支付的错误金额订单。
            // 购物车删除必须与 finalized 同事务；否则两者之间宕机会让重放返回旧订单但购物车仍可再次下单。
            final boolean discountToWrite = discountApplied;
            runInTransaction(() -> {
                finalizePricing(order, discountToWrite);
                deletePurchasedCartItems(userId, carts);
            });
        } catch (RuntimeException ex) {
            compensateCreatedOrder(userId, order.getId(), attemptedQuantities, couponAttempted);
            throw ex;
        }

        // 提交后（无事务）：发送通知。通知失败不影响下单结果。
        remoteGateway.notifyOrderCreated(order);
        return toCreateVO(order);
    }

    private List<Cart> loadCartsForOrder(Long userId) {
        List<Cart> carts = cartMapper.selectByUserIdForOrder(
                userId, CartMapper.MAX_ITEMS_PER_USER + 1
        );
        if (carts == null) {
            return List.of();
        }
        if (carts.size() > CartMapper.MAX_ITEMS_PER_USER) {
            throw new BusinessException("购物车商品种类超过上限，请先删除部分商品");
        }
        return carts;
    }

    /**
     * 落库订单与订单项，撞 {@code uk_order_no} 时换一个订单号重试。
     *
     * <p>orderNo 是毫秒时间戳 + 6 位随机数，同毫秒内两笔下单有约百万分之一的碰撞概率。
     * 这里没有任何"先查后插"——碰撞纯粹来自生成器，且换个号重试必然能成功，
     * 因此重试是唯一正确的处置（收敛到对手那一行是错的：那是【别人】的订单）。
     * 兄弟路径 {@code SeckillOrderMaterializationServiceImpl} 用的也是同一套重试。
     *
     * <p>普通接口下单会携带非空 sourceNo；若撞 {@code uk_order_source}，说明同一幂等请求并发，
     * catch 分支会读取对手订单并终止本请求。测试辅助路径仍允许 sourceNo 为 NULL，此时唯一索引不会冲突。
     */
    private Order insertOrderWithItems(
            Long userId,
            Long merchantId,
            String merchantName,
            BigDecimal totalAmount,
            OrderCreateDTO dto,
            List<OrderItem> items,
            String sourceType,
            String sourceNo,
            String requestFingerprint
    ) {
        for (int attempt = 0; attempt < MAX_ORDER_NO_ATTEMPTS; attempt++) {
            Order order = buildOrder(
                    userId, merchantId, merchantName, totalAmount, dto,
                    sourceType, sourceNo, requestFingerprint
            );
            try {
                runInTransaction(() -> {
                    orderMapper.insert(order);
                    for (OrderItem item : items) {
                        item.setOrderId(order.getId());
                        orderItemMapper.insert(item);
                    }
                });
                return order;
            } catch (DuplicateKeyException ex) {
                Order raced = findBySource(sourceType, sourceNo);
                if (raced != null) {
                    // uk_order_source 的输家必须停在远程阶段之前；由调用方决定返回既有结果还是提示处理中。
                    throw new ExistingOrderRequestException(raced);
                }
                // uk_order_no 碰撞：换号重试；连续 5 次都撞则耗尽后报错。
            }
        }
        throw new BusinessException(503, "订单号生成冲突，请重试");
    }

    private void runInTransaction(Runnable action) {
        if (transactionTemplate == null) {
            action.run();
            return;
        }
        transactionTemplate.executeWithoutResult(status -> action.run());
    }

    private <T> T runInTransactionReturning(java.util.function.Supplier<T> action) {
        if (transactionTemplate == null) {
            return action.get();
        }
        return transactionTemplate.execute(status -> action.get());
    }

    private Long requireSingleMerchant(List<Cart> carts) {
        Long merchantId = carts.get(0).getMerchantId();
        boolean hasOtherMerchant = carts.stream()
                .anyMatch(cart -> !Objects.equals(merchantId, cart.getMerchantId()));
        if (hasOtherMerchant) {
            throw new BusinessException("暂不支持跨商家下单");
        }
        return merchantId;
    }

    private ProductDishSnapshotDTO requireAvailableDish(ProductDishSnapshotDTO dish, Cart cart) {
        if (dish == null) {
            throw new BusinessException("菜品不存在");
        }
        if (dish.getStatus() == null || dish.getStatus() != 1) {
            throw new BusinessException("菜品已下架");
        }
        requireSkuIfPresent(dish, cart.getSkuId());
        Integer stock = availableStock(dish);
        if (stock == null || stock < cart.getQuantity()) {
            throw new BusinessException("库存不足");
        }
        return dish;
    }

    private OrderItem buildOrderItem(Cart cart, ProductDishSnapshotDTO dish) {
        ProductDishSkuSnapshotDTO sku = requireSkuIfPresent(dish, cart.getSkuId());
        OrderItem item = new OrderItem();
        item.setDishId(cart.getDishId());
        item.setSkuId(cart.getSkuId());
        item.setDishName(dish.getName());
        item.setDishImage(dish.getImage());
        item.setSkuName(sku == null ? null : sku.getSkuName());
        BigDecimal finalPrice = requireSnapshotPrice(sku == null ? dish.getPrice() : sku.getPrice(), dish);
        item.setPrice(finalPrice);
        item.setQuantity(cart.getQuantity());
        item.setAmount(finalPrice.multiply(BigDecimal.valueOf(cart.getQuantity())));
        item.setDishTags(sku == null ? cart.getDishTags() : sku.getSkuName());
        item.setSpecKey(cart.getSpecKey());
        return item;
    }

    /**
     * 校验快照价可用。价格来自 product-service 的远程响应，字段缺失或反序列化异常都会让它是 null，
     * 而紧接着的 {@code multiply} 会在下单链路中段抛 NPE —— 落到用户那里是 500，
     * 排障时也看不出是上游数据问题。这里改成明确的业务错误，在写库之前就拒单。
     *
     * <p>负价一并拒掉：它不会抛异常，而是把订单金额直接算成负数，
     * 后续支付与退款都会按这个负数走，属于比 NPE 更难发现的一类问题。
     */
    private BigDecimal requireSnapshotPrice(BigDecimal price, ProductDishSnapshotDTO dish) {
        if (price == null || price.signum() < 0) {
            throw new BusinessException("菜品「" + dish.getName() + "」价格异常，暂时无法下单");
        }
        return price;
    }

    private Order buildOrder(
            Long userId,
            Long merchantId,
            String merchantName,
            BigDecimal totalAmount,
            OrderCreateDTO dto,
            String sourceType,
            String sourceNo,
            String requestFingerprint
    ) {
        Order order = new Order();
        LocalDateTime now = currentTime();
        order.setOrderNo(orderNoGenerator.generate());
        order.setSourceType(sourceType);
        order.setSourceNo(sourceNo);
        order.setRequestFingerprint(requestFingerprint);
        order.setUserId(userId);
        order.setMerchantId(merchantId);
        order.setMerchantName(merchantName);
        order.setTotalAmount(totalAmount);
        order.setOriginalAmount(totalAmount);
        order.setDiscountAmount(BigDecimal.ZERO);
        // 定价未定格：活动折扣/券核销在事务2回写，期间支付快照拒发（定价闸门）。
        order.setPricingFinalized(false);
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setRemark(dto.getRemark());
        order.setContactName(dto.getContactName());
        order.setContactPhone(dto.getContactPhone());
        order.setDeliveryAddress(dto.getDeliveryAddress());
        order.setAddressId(dto.getAddressId());
        order.setExpireTime(now.plus(properties.normalPaymentTimeout()));
        order.setCreateTime(now);
        order.setUpdateTime(now);
        return order;
    }

    private Order findBySource(String sourceType, String sourceNo) {
        if (sourceNo == null || sourceNo.isBlank()) {
            return null;
        }
        return orderMapper.selectOne(new LambdaQueryWrapper<Order>()
                .eq(Order::getSourceType, sourceType)
                .eq(Order::getSourceNo, sourceNo));
    }

    private OrderCreateVO requireReusableAssistantOrder(
            Order order,
            Long userId,
            BigDecimal expectedPayableAmount,
            String fingerprint
    ) {
        if (!Objects.equals(order.getUserId(), userId)) {
            throw new BusinessException(403, "无权访问该助手订单");
        }
        if ((fingerprint != null || Integer.valueOf(2).equals(order.getPricingVersion()))
                && !Objects.equals(fingerprint, order.getRequestFingerprint())) {
            throw new BusinessException(409, "该助手动作已用于不同的报价或下单参数");
        }
        if (Boolean.FALSE.equals(order.getPricingFinalized()) && !OrderStatus.CANCELLED.equals(order.getStatus())) {
            throw new BusinessException(425, "订单正在创建，请使用相同动作重试");
        }
        if (OrderStatus.CANCELLED.equals(order.getStatus())) {
            throw new BusinessException(409, "此前下单已失败，请重新生成订单预览");
        }
        if (expectedPayableAmount != null
                && order.getTotalAmount().compareTo(expectedPayableAmount) != 0) {
            throw new BusinessException(409, "订单金额已变化，请重新预览并确认");
        }
        return toCreateVO(order);
    }

    private OrderCreateVO requireReusableNormalOrder(
            Order order,
            Long userId,
            String requestFingerprint
    ) {
        requireNormalOrderOwner(order, userId);
        if (!Objects.equals(order.getRequestFingerprint(), requestFingerprint)) {
            throw new BusinessException(409, "Idempotency-Key 已用于不同的下单参数");
        }
        requireNormalOrderReady(order);
        return toCreateVO(order);
    }

    private void requireNormalOrderOwner(Order order, Long userId) {
        if (!Objects.equals(order.getUserId(), userId)) {
            throw new BusinessException(403, "该下单请求号已被占用");
        }
    }

    private void requireNormalOrderReady(Order order) {
        if (OrderStatus.CANCELLED.equals(order.getStatus())) {
            throw new BusinessException(409, "此前下单已失败，请重新提交");
        }
        if (Boolean.FALSE.equals(order.getPricingFinalized())) {
            throw new BusinessException(425, "订单正在创建，请使用相同 Idempotency-Key 重试");
        }
    }

    private String fingerprintRequest(Long userId, OrderCreateDTO dto) {
        StringBuilder canonical = new StringBuilder();
        appendFingerprintField(canonical, userId);
        appendFingerprintField(canonical, dto.getAddressId());
        appendFingerprintField(canonical, dto.getContactName());
        appendFingerprintField(canonical, dto.getContactPhone());
        appendFingerprintField(canonical, dto.getDeliveryAddress());
        appendFingerprintField(canonical, dto.getRemark());
        appendFingerprintField(canonical, dto.getCouponId());
        // 未显式传入履约方式时保持旧请求指纹格式，确保滚动发布期间历史普通订单可重放。
        if (dto.getFulfillmentMode() != null) {
            appendFingerprintField(canonical, dto.getFulfillmentMode());
        }
        if (dto.getQuoteNo() != null) { appendFingerprintField(canonical, dto.getQuoteNo()); }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private void appendFingerprintField(StringBuilder canonical, Object value) {
        String text = value == null ? "" : value.toString();
        canonical.append(text.length()).append(':').append(text).append('|');
    }

    // 定价定格：金额三列仅在发生折扣时回写（只 set 需要变更的列，避免整行回写覆盖并发的状态变更），
    // pricing_finalized 始终置 1。
    private void finalizePricing(Order order, boolean discountApplied) {
        Order update = new Order();
        update.setId(order.getId());
        if (discountApplied) {
            update.setOriginalAmount(order.getOriginalAmount());
            update.setDiscountAmount(order.getDiscountAmount());
            update.setTotalAmount(order.getTotalAmount());
        }
        update.setPricingFinalized(true);
        update.setUpdateTime(currentTime());
        orderMapper.updateById(update);
    }

    // 扣减带 orderId 幂等键，与回补对称。同一订单可能有多条订单项指向同一 dishId（不同 SKU），
    // 而幂等日志以 (orderId, dishId) 唯一，故先按 dishId 合并数量再扣：
    // 否则第二条订单项会被唯一约束当作「已扣减」跳过，导致少扣库存。
    private void deductStock(Long orderId, List<OrderItem> items, Map<Long, Integer> attemptedQuantities) {
        Map<Long, Integer> quantityByDish = new LinkedHashMap<>();
        for (OrderItem item : items) {
            try {
                quantityByDish.merge(item.getDishId(), item.getQuantity(), Math::addExact);
            } catch (ArithmeticException ex) {
                throw new BusinessException("库存数量过大");
            }
        }
        // Feign 抛错不代表下游未提交，因此必须在调用前记录本次尝试，由商品服务的恢复栅栏判定是否真回补。
        // The batch command is one transaction downstream; recording the full
        // attempted set before sending it also covers a lost response after a
        // successful commit and lets compensation write restore fences for all
        // dishes in one command.
        attemptedQuantities.putAll(quantityByDish);
        remoteGateway.deductStockQuantities(orderId, quantityByDish);
    }

    private void compensateCreatedOrder(Long userId, Long orderId, Map<Long, Integer> attemptedQuantities, boolean couponAttempted) {
        // 订单已在窄事务①中提交，前置阶段失败时无事务回滚可依赖，需显式回补资源并作废订单。
        if (!attemptedQuantities.isEmpty()) {
            remoteGateway.restoreStockQuantities(orderId, attemptedQuantities);
        }
        // 只要本单尝试过用券就无条件退回：核销超时时下游可能已成功，此处不敢假设「没成功就不用退」。
        if (couponAttempted) {
            remoteGateway.restoreCoupon(userId, orderId);
        }
        // 作废已落库订单：改为 CANCELLED 而非物理删除，保留下单轨迹，也与超时取消的终态一致。
        // 必须带 PENDING_PAYMENT 条件（与全链路 CAS 纪律一致，见 changeStateIfCurrent）：
        // 此时订单已对外可见，并发的超时关单可能已先一步改状态；无条件整列覆盖会把
        // 其他流程推进后的状态强写回 CANCELLED，只能靠支付服务终态拒收兜底掩盖状态机违例。
        Boolean cancelled = runInTransactionReturning(() -> {
            Order cancel = new Order();
            cancel.setId(orderId);
            cancel.setStatus(OrderStatus.CANCELLED);
            cancel.setUpdateTime(currentTime());
            return orderMapper.update(cancel, new LambdaQueryWrapper<Order>()
                    .eq(Order::getId, orderId)
                    .eq(Order::getStatus, OrderStatus.PENDING_PAYMENT)
                    .and(refund -> refund.isNull(Order::getRefundStatus)
                            .or().eq(Order::getRefundStatus, RefundStatus.NONE))) > 0;
        });
        if (!Boolean.TRUE.equals(cancelled)) {
            Order current = orderMapper.selectById(orderId);
            log.warn("下单补偿取消未命中，订单状态已被并发流程变更: orderId={}, currentStatus={}",
                    orderId, current == null ? "DELETED" : current.getStatus());
        }
    }

    private void deletePurchasedCartItems(Long userId, List<Cart> carts) {
        List<Long> cartIds = carts.stream().map(Cart::getId).toList();
        int deleted = cartMapper.delete(new LambdaQueryWrapper<Cart>()
                .eq(Cart::getUserId, userId)
                .in(Cart::getId, cartIds));
        if (deleted != cartIds.size()) {
            throw new BusinessException(409, "购物车已发生变化，请重新确认后下单");
        }
    }

    private OrderCreateVO toCreateVO(Order order) {
        OrderCreateVO vo = new OrderCreateVO();
        vo.setOrderId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setTotalAmount(order.getTotalAmount());
        return vo;
    }

    private ProductDishSkuSnapshotDTO requireSkuIfPresent(ProductDishSnapshotDTO dish, Long skuId) {
        if (skuId == null) {
            boolean hasActiveSku = dish != null
                    && dish.getSkus() != null
                    && dish.getSkus().stream()
                    .anyMatch(item -> item != null && Integer.valueOf(1).equals(item.getStatus()));
            if (hasActiveSku) {
                throw new BusinessException("请选择菜品规格");
            }
            return null;
        }
        ProductDishSkuSnapshotDTO sku = resolveSku(dish, skuId);
        if (sku == null || sku.getStatus() == null || sku.getStatus() != 1) {
            throw new BusinessException("SKU不存在或已下架");
        }
        return sku;
    }

    private ProductDishSkuSnapshotDTO resolveSku(ProductDishSnapshotDTO dish, Long skuId) {
        if (dish == null || skuId == null || dish.getSkus() == null) {
            return null;
        }
        return dish.getSkus().stream()
                .filter(item -> Objects.equals(item.getSkuId(), skuId))
                .findFirst()
                .orElse(null);
    }

    private Integer availableStock(ProductDishSnapshotDTO dish) {
        return dish.getStock();
    }

    private LocalDateTime currentTime() {
        return LocalDateTime.ofInstant(clock.instant(), clock.getZone());
    }

    static final class ExistingOrderRequestException extends RuntimeException {
        private final Order order;

        ExistingOrderRequestException(Order order) {
            this.order = order;
        }

        private Order order() {
            return order;
        }
    }

}
