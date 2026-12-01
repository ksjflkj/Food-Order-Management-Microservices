package com.foodorder.order.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.order.client.AddressInternalClient;
import com.foodorder.order.client.MarketingInternalClient;
import com.foodorder.order.client.MerchantInternalClient;
import com.foodorder.order.client.MerchantSettlementClient;
import com.foodorder.order.client.NotificationInternalClient;
import com.foodorder.order.client.PaymentClient;
import com.foodorder.order.client.ProductInternalClient;
import com.foodorder.order.client.SeckillInternalClient;
import com.foodorder.order.client.UserInternalClient;
import com.foodorder.order.client.dto.BusinessEligibilityDTO;
import com.foodorder.order.client.dto.InternalDeliveryAddressDTO;
import com.foodorder.order.client.dto.MerchantSettlementOrderDTO;
import com.foodorder.order.client.dto.MerchantSummaryDTO;
import com.foodorder.order.client.dto.NotificationCreateDTO;
import com.foodorder.order.client.dto.PaymentRefundRequestDTO;
import com.foodorder.order.client.dto.PaymentRefundResultDTO;
import com.foodorder.order.client.dto.ProductDishSnapshotDTO;
import com.foodorder.order.client.dto.ProductStockBatchItemDTO;
import com.foodorder.order.client.dto.ProductStockBatchRequestDTO;
import com.foodorder.order.client.dto.SeckillOrderReleaseRequestDTO;
import com.foodorder.order.client.dto.UserSummaryDTO;
import com.foodorder.order.dto.OrderCreateDTO;
import com.foodorder.order.entity.Cart;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderItem;
import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
final class OrderRemoteGateway {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final ProductInternalClient productInternalClient;
    private final MerchantInternalClient merchantInternalClient;
    private final MarketingInternalClient marketingInternalClient;
    private final PaymentClient paymentClient;
    private final MerchantSettlementClient merchantSettlementClient;
    private final NotificationInternalClient notificationClient;
    private final UserInternalClient userInternalClient;
    private final SeckillInternalClient seckillInternalClient;
    private final AddressInternalClient addressInternalClient;

    OrderRemoteGateway(
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient
    ) {
        this(productInternalClient, merchantInternalClient, marketingInternalClient, paymentClient,
                merchantSettlementClient, null, null, null);
    }

    OrderRemoteGateway(
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            NotificationInternalClient notificationClient
    ) {
        this(productInternalClient, merchantInternalClient, marketingInternalClient, paymentClient,
                merchantSettlementClient, notificationClient, null, null);
    }

    OrderRemoteGateway(
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            NotificationInternalClient notificationClient,
            UserInternalClient userInternalClient
    ) {
        this(productInternalClient, merchantInternalClient, marketingInternalClient, paymentClient,
                merchantSettlementClient, notificationClient, userInternalClient, null);
    }

    OrderRemoteGateway(
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            NotificationInternalClient notificationClient,
            UserInternalClient userInternalClient,
            SeckillInternalClient seckillInternalClient
    ) {
        this(productInternalClient, merchantInternalClient, marketingInternalClient, paymentClient,
                merchantSettlementClient, notificationClient, userInternalClient, seckillInternalClient, null);
    }

    OrderRemoteGateway(
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            NotificationInternalClient notificationClient,
            UserInternalClient userInternalClient,
            SeckillInternalClient seckillInternalClient,
            AddressInternalClient addressInternalClient
    ) {
        this.productInternalClient = productInternalClient;
        this.merchantInternalClient = merchantInternalClient;
        this.marketingInternalClient = marketingInternalClient;
        this.paymentClient = paymentClient;
        this.merchantSettlementClient = merchantSettlementClient;
        this.notificationClient = notificationClient;
        this.userInternalClient = userInternalClient;
        this.seckillInternalClient = seckillInternalClient;
        this.addressInternalClient = addressInternalClient;
    }

    Map<Long, String> loadUserDisplayNames(List<Long> userIds) {
        if (userInternalClient == null || userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = userIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            Result<List<UserSummaryDTO>> result = userInternalClient.summaries(ids);
            List<UserSummaryDTO> summaries = result == null || result.getData() == null
                    ? List.of()
                    : result.getData();
            Map<Long, String> names = new HashMap<>();
            for (UserSummaryDTO summary : summaries) {
                if (summary == null || summary.getId() == null) {
                    continue;
                }
                String displayName = userDisplayName(summary);
                if (displayName != null) {
                    names.putIfAbsent(summary.getId(), displayName);
                }
            }
            return names;
        } catch (RuntimeException e) {
            log.warn("加载用户展示名称失败，将使用用户ID降级展示，异常类型={}", e.getClass().getSimpleName());
            return Map.of();
        }
    }

    private String userDisplayName(UserSummaryDTO summary) {
        if (StringUtils.hasText(summary.getNickname())) {
            return summary.getNickname().trim();
        }
        if (StringUtils.hasText(summary.getUsername())) {
            return summary.getUsername().trim();
        }
        return null;
    }

    Map<Long, ProductDishSnapshotDTO> loadDishMap(List<Cart> carts) {
        List<Long> dishIds = carts.stream()
                .map(Cart::getDishId)
                .distinct()
                .toList();
        Result<List<ProductDishSnapshotDTO>> result = productInternalClient.listDishes(dishIds);
        ensureRemoteSuccess(result, "菜品信息查询失败");
        List<ProductDishSnapshotDTO> dishes = result.getData() == null ? List.of() : result.getData();
        return dishes.stream()
                .collect(Collectors.toMap(ProductDishSnapshotDTO::getId, Function.identity(), (left, right) -> left));
    }

    // 扣减携带 orderId 作为幂等键（与回补对称）：Feign 超时时下游可能已扣成功，
    // 带幂等键后重试不会二次扣减，超时也不再意味着「账目必然对不上」。
    void deductStock(Long orderId, Long dishId, Integer quantity) {
        Result<String> result = productInternalClient.deductStock(orderId, dishId, quantity);
        ensureRemoteSuccess(result, "库存扣减失败");
    }

    /**
     * Deduct a complete order in one product-service command.  Keep the
     * one-dish path on the legacy endpoint for wire compatibility with older
     * product-service instances during a rolling deployment.
     */
    void deductStockQuantities(Long orderId, Map<Long, Integer> quantityByDish) {
        if (quantityByDish == null || quantityByDish.isEmpty()) {
            return;
        }
        if (quantityByDish.size() == 1) {
            Map.Entry<Long, Integer> entry = quantityByDish.entrySet().iterator().next();
            deductStock(orderId, entry.getKey(), entry.getValue());
            return;
        }
        try {
            Result<String> result = productInternalClient.deductStockBatch(
                    toStockBatchRequest(orderId, quantityByDish));
            ensureRemoteSuccess(result, "库存批量扣减失败");
        } catch (FeignException ex) {
            // During a rolling deployment an older product-service may not
            // expose the new URI yet.  A 404/405 has no batch side effect, so
            // fall back to the idempotent legacy commands.  Do not fall back
            // on timeout/5xx: the batch may already have committed.
            if (!isBatchEndpointUnavailable(ex)) {
                throw ex;
            }
            log.warn("product-service 不支持批量扣库存接口，降级为逐菜品调用");
            for (Map.Entry<Long, Integer> entry : quantityByDish.entrySet()) {
                deductStock(orderId, entry.getKey(), entry.getValue());
            }
        }
    }

    void restoreStock(Long orderId, List<OrderItem> items) {
        // 同一订单可能有多条订单项指向同一 dishId（不同 SKU），而回补幂等日志以 (orderId, dishId) 唯一，
        // 故先按 dishId 合并数量再回补，避免同一菜品的第二条订单项被唯一约束当作重复而漏补。
        Map<Long, Integer> quantityByDish = new HashMap<>();
        for (OrderItem item : items) {
            try {
                quantityByDish.merge(item.getDishId(), item.getQuantity(), Math::addExact);
            } catch (ArithmeticException ex) {
                throw new BusinessException("库存数量过大");
            }
        }
        restoreStockQuantities(orderId, quantityByDish);
    }

    void restoreStockQuantities(Long orderId, Map<Long, Integer> quantityByDish) {
        if (quantityByDish == null || quantityByDish.isEmpty()) {
            return;
        }
        if (quantityByDish.size() == 1) {
            Map.Entry<Long, Integer> entry = quantityByDish.entrySet().iterator().next();
            restoreStock(orderId, entry.getKey(), entry.getValue());
            return;
        }
        try {
            Result<String> result = productInternalClient.restoreStockBatch(
                    toStockBatchRequest(orderId, quantityByDish));
            ensureRemoteSuccess(result, "库存批量回补失败");
        } catch (FeignException ex) {
            if (!isBatchEndpointUnavailable(ex)) {
                throw ex;
            }
            log.warn("product-service 不支持批量回补接口，降级为逐菜品调用");
            for (Map.Entry<Long, Integer> entry : quantityByDish.entrySet()) {
                restoreStock(orderId, entry.getKey(), entry.getValue());
            }
        }
    }

    private void restoreStock(Long orderId, Long dishId, Integer quantity) {
        Result<String> result = productInternalClient.restoreStock(orderId, dishId, quantity);
        ensureRemoteSuccess(result, "库存回补失败");
    }

    private ProductStockBatchRequestDTO toStockBatchRequest(
            Long orderId,
            Map<Long, Integer> quantityByDish
    ) {
        List<ProductStockBatchItemDTO> items = quantityByDish.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> new ProductStockBatchItemDTO(entry.getKey(), entry.getValue()))
                .toList();
        return new ProductStockBatchRequestDTO(orderId, items);
    }

    private boolean isBatchEndpointUnavailable(FeignException ex) {
        return ex.status() == 404 || ex.status() == 405;
    }

    String loadMerchantName(Long merchantId) {
        Result<MerchantSummaryDTO> result = merchantInternalClient.getMerchantSummary(merchantId);
        MerchantSummaryDTO summary = result == null ? null : result.getData();
        return summary == null ? null : summary.getShopName();
    }

    BusinessEligibilityDTO requireBusinessEligibility(Long userId, Long merchantId, String mode,
                                                       Long addressId, BigDecimal goodsAmount) {
        String areaCode = null;
        if ("DELIVERY".equals(mode)) {
            if (addressInternalClient == null) {
                throw new BusinessException(503, "经营规则校验服务未配置");
            }
            InternalDeliveryAddressDTO address = requireAddress(addressInternalClient.deliveryAddress(userId, addressId));
            areaCode = address.serviceAreaCode();
        }
        Result<BusinessEligibilityDTO> result = merchantInternalClient.businessEligibility(
                merchantId, mode, areaCode, goodsAmount);
        ensureRemoteSuccess(result, "门店经营规则校验失败");
        BusinessEligibilityDTO eligibility = result.getData();
        if (eligibility == null || !eligibility.allowed()) {
            throw new BusinessException(409, eligibility == null ? "当前订单不满足门店接单条件" : eligibility.reason());
        }
        return eligibility;
    }

    private InternalDeliveryAddressDTO requireAddress(Result<InternalDeliveryAddressDTO> result) {
        ensureRemoteSuccess(result, "收货地址查询失败");
        if (result.getData() == null) {
            throw new BusinessException(404, "收货地址不存在或无权使用");
        }
        return result.getData();
    }

    BigDecimal calculateActivityDiscount(BigDecimal totalAmount, Long merchantId) {
        Result<BigDecimal> result = marketingInternalClient.calculateActivityDiscount(totalAmount, merchantId);
        ensureRemoteSuccess(result, "活动优惠计算失败");
        if (result.getData() == null) {
            return BigDecimal.ZERO;
        }
        return result.getData();
    }

    BigDecimal useCouponIfPresent(Long userId, Long orderId, BigDecimal totalAmount, Long merchantId, OrderCreateDTO dto) {
        if (dto.getCouponId() == null) {
            return BigDecimal.ZERO;
        }
        Result<BigDecimal> result;
        try {
            result = marketingInternalClient.useCoupon(userId, dto.getCouponId(), orderId, totalAmount, merchantId);
        } catch (FeignException e) {
            throw toBusinessException(e, "优惠券不可用");
        }
        ensureRemoteSuccess(result, "优惠券核销失败");
        if (result.getData() == null) {
            return BigDecimal.ZERO;
        }
        return result.getData();
    }

    void restoreCoupon(Long userId, Long orderId) {
        Result<String> result = marketingInternalClient.restoreCoupon(userId, orderId);
        ensureRemoteSuccess(result, "优惠券退回失败");
    }

    void grantOrderReward(Long userId, Long orderId, BigDecimal paidAmount) {
        Result<String> result = marketingInternalClient.grantOrderReward(userId, orderId, paidAmount);
        ensureRemoteSuccess(result, "订单积分发放失败");
    }

    void deductRefundedOrderPoints(Long userId, Long orderId) {
        Result<String> result = marketingInternalClient.deductRefundedOrderPoints(userId, orderId);
        ensureRemoteSuccess(result, "退款积分扣回失败");
    }

    void releaseSeckillOrder(Order order, String reason) {
        if (seckillInternalClient == null) {
            throw new BusinessException("秒杀释放服务未配置");
        }
        if (order == null || order.getId() == null
                || !StringUtils.hasText(order.getSourceNo())) {
            throw new BusinessException("秒杀订单来源信息不完整");
        }
        String seckillNo = order.getSourceNo().trim();
        SeckillOrderReleaseRequestDTO request = new SeckillOrderReleaseRequestDTO(
                order.getId(),
                "SECKILL_ORDER_RELEASE_" + seckillNo,
                reason);
        Result<String> result = seckillInternalClient.releaseOrder(seckillNo, request);
        ensureRemoteSuccess(result, "秒杀订单释放失败");
    }

    boolean hasPaymentClient() {
        return paymentClient != null;
    }

    void requestPaymentRefund(Order order, String reason) {
        PaymentRefundRequestDTO dto = new PaymentRefundRequestDTO();
        dto.setOrderId(order.getId());
        dto.setRequestNo("ORDER_REFUND_" + order.getId());
        dto.setReason(reason);
        Result<PaymentRefundResultDTO> result = paymentClient.refund(dto);
        if (result == null || result.getCode() != 200
                || (result.getOutcome() != null && result.getOutcome() != OutcomeStatus.SUCCESS)) {
            throw BusinessException.fromResult(result, "发起退款失败");
        }
    }

    void settleMerchantOrder(Order order) {
        if (merchantSettlementClient == null) {
            return;
        }
        Result<String> result = merchantSettlementClient.settleOrder(settlementDto(order, "ORDER_SETTLE_" + order.getId()));
        ensureRemoteSuccess(result, "商家结算失败");
    }

    void reverseMerchantSettlement(Order order) {
        if (merchantSettlementClient == null) {
            return;
        }
        Result<String> result = merchantSettlementClient.reverseOrder(settlementDto(order, "ORDER_REFUND_" + order.getId()));
        ensureRemoteSuccess(result, "商家退款冲回失败");
    }

    // 下单创建通知是唯一的同步调用（在下单事务提交后直接发，不走 outbox、无重试兜底），
    // 因此必须 best-effort 吞异常——否则通知下游不可用会连带下单失败。其余通知走 outbox，失败可重试。
    void notifyOrderCreated(Order order) {
        try {
            sendUserNotification(order, "ORDER", "订单创建成功",
                    "你在「" + shopName(order) + "」的订单已创建，请及时完成支付。", "INFO");
        } catch (Exception ex) {
            log.warn("Best-effort order-created notification failed, orderId={}, reason={}",
                    order.getId(), ex.getMessage());
        }
    }

    // 支付成功后通知商家有新订单待接单。这是外卖场景最核心的通知。
    void notifyOrderPaidToMerchant(Order order) {
        sendMerchantNotification(order, "ORDER", "新订单待接单",
                "订单「" + order.getOrderNo() + "」已支付 ¥" + amount(order) + "，请及时接单。", "INFO");
    }
    void notifyOrderAcceptanceReminderToMerchant(Order order) {
        sendMerchantNotification(order,"ORDER","订单接单提醒",
                "订单「"+order.getOrderNo()+"」支付后5分钟尚未接单；满10分钟仍未接单将关闭并退款。","WARNING");
    }

    // 商家接单后通知用户。
    void notifyOrderAcceptedToUser(Order order) {
        sendUserNotification(order, "ORDER", "商家已接单",
                "「" + shopName(order) + "」已接单，正在为你备餐。", "INFO");
    }

    void notifyOrderReadyToUser(Order order) {
        sendUserNotification(order, "ORDER", "商家已出餐",
                Integer.valueOf(1).equals(order.getFulfillmentVersion())
                        ? "你在「" + shopName(order) + "」的订单已出餐，请打开订单详情查看履约进度。"
                        : "你在「" + shopName(order) + "」的订单已出餐，请确认收货。", "INFO");
    }

    void notifyFulfillmentToUser(Order order, String eventType) {
        String title = switch (eventType) {
            case OrderEventType.ORDER_PREPARATION_STARTED -> "订单开始制作";
            case OrderEventType.ORDER_DISPATCHED -> "订单开始配送";
            case OrderEventType.ORDER_DELIVERED -> "订单已送达";
            case OrderEventType.ORDER_PICKUP_REMINDER -> "订单等待自提";
            default -> "履约争议有更新";
        };
        sendUserNotification(order, "ORDER", title, "订单「" + order.getOrderNo() + "」：" + title + "，请打开订单详情查看。", "INFO");
    }

    // 订单完成后通知用户。
    void notifyOrderCompletedToUser(Order order) {
        sendUserNotification(order, "ORDER", "订单已完成",
                "你在「" + shopName(order) + "」的订单已完成，欢迎评价。", "INFO");
    }

    // 订单取消/超时取消后通知用户。
    void notifyOrderCancelledToUser(Order order) {
        sendUserNotification(order, "ORDER", "订单已取消",
                "你在「" + shopName(order) + "」的订单「" + order.getOrderNo() + "」已取消。", "INFO");
    }

    // 用户申请退款后通知商家。
    void notifyRefundRequestedToMerchant(Order order) {
        boolean afterSales = OrderStatus.COMPLETED.equals(order.getRefundOriginStatus())
                || OrderStatus.RECEIVED.equals(order.getRefundOriginStatus());
        String title = afterSales ? "用户申请售后" : "用户申请退款";
        String action = afterSales ? "售后申请" : "退款申请";
        sendMerchantNotification(order, "REFUND", title,
                "订单「" + order.getOrderNo() + "」发起" + action + "，请及时处理。", "WARNING");
    }

    void notifyRefundProcessingToUser(Order order) {
        sendUserNotification(order, "REFUND", "退款处理中",
                "你在「" + shopName(order) + "」的订单退款已获批准，款项正在原路退回。", "INFO");
    }

    // 商家拒绝退款后通知用户。
    void notifyRefundRejectedToUser(Order order) {
        sendUserNotification(order, "REFUND", "退款申请被拒绝",
                "你在「" + shopName(order) + "」的退款申请被拒绝，如有异议可申请平台介入。", "WARNING");
    }

    // 用户申请平台介入后通知管理员（receiverId 为 null 表示全体管理员）。
    void notifyArbitrationRequestedToAdmin(Order order) {
        sendNotification("ADMIN", null, order, "ARBITRATION", "待处理仲裁",
                "订单「" + order.getOrderNo() + "」用户申请平台介入，请及时仲裁。", "WARNING");
    }

    // 平台仲裁结果通知用户。
    void notifyArbitrationResolvedToUser(Order order) {
        sendUserNotification(order, "ARBITRATION", "平台仲裁结果",
                "你在「" + shopName(order) + "」的订单「" + order.getOrderNo() + "」仲裁已处理，请查看订单详情。", "INFO");
    }

    // 退款到账后通知用户。
    void notifyOrderRefundedToUser(Order order) {
        sendUserNotification(order, "REFUND", "退款已到账",
                "你在「" + shopName(order) + "」的订单「" + order.getOrderNo() + "」退款 ¥" + amount(order) + " 已到账。", "INFO");
    }

    private void sendUserNotification(Order order, String category, String title, String content, String level) {
        sendNotification("USER", order.getUserId(), order, category, title, content, level);
    }

    // 商家通知需要把 merchantId 解析成商家登录 userId（通知按 userId 投递）。解析失败会抛出，
    // 让上层（outbox dispatcher）按事件重试机制最终补发，而不是静默丢弃。
    private void sendMerchantNotification(Order order, String category, String title, String content, String level) {
        Long merchantUserId = resolveMerchantOwnerUserId(order.getMerchantId());
        sendNotification("MERCHANT", merchantUserId, order, category, title, content, level);
    }

    // 通知发送失败会抛出。是否重试由调用方决定：纯通知事件应重试直至送达；
    // 混合了结算/积分等非幂等副作用的事件（COMPLETED/REFUNDED）需由 dispatcher 包 best-effort，避免重复结算。
    private void sendNotification(String receiverType, Long receiverId, Order order,
                                  String category, String title, String content, String level) {
        if (notificationClient == null) {
            return;
        }
        NotificationCreateDTO notification = new NotificationCreateDTO();
        notification.setReceiverType(receiverType);
        notification.setReceiverId(receiverId);
        notification.setCategory(category);
        notification.setTitle(title);
        notification.setContent(content);
        notification.setBizType("ORDER");
        notification.setBizId(order.getId());
        notification.setLevel(level);
        Result<?> result = notificationClient.create(notification);
        if (result == null || result.getCode() != 200) {
            throw new BusinessException(result == null
                    ? "创建通知失败: orderId=" + order.getId()
                    : "创建通知失败: " + result.getMessage());
        }
    }

    // 解析商家登录 userId；解析不到时抛出（可能是 merchant-service 暂不可用或版本不一致），交给事件重试补发。
    private Long resolveMerchantOwnerUserId(Long merchantId) {
        if (merchantId == null) {
            throw new BusinessException("订单缺少商家ID，无法解析商家通知接收人");
        }
        Result<MerchantSummaryDTO> result = merchantInternalClient.getMerchantSummary(merchantId);
        MerchantSummaryDTO summary = result == null ? null : result.getData();
        Long merchantUserId = summary == null ? null : summary.getUserId();
        if (merchantUserId == null) {
            throw new BusinessException("无法解析商家登录用户，merchantId=" + merchantId
                    + "（请确认 merchant-service 已返回 userId）");
        }
        return merchantUserId;
    }

    private String shopName(Order order) {
        return order.getMerchantName() == null ? "商家#" + order.getMerchantId() : order.getMerchantName();
    }

    private String amount(Order order) {
        return order.getTotalAmount() == null ? "0.00" : order.getTotalAmount().toPlainString();
    }

    List<Long> requireActiveMerchantIds(Long merchantUserId) {
        Result<List<Long>> result;
        try {
            result = merchantInternalClient.listActiveMerchantIds(merchantUserId);
        } catch (RuntimeException ex) {
            throw new BusinessException(503, "店铺归属查询暂时不可用");
        }
        if (result != null && result.getCode() == 413) {
            throw BusinessException.fromResult(result, "名下门店数量超过分页收集上限");
        }
        if (result == null || result.getCode() != 200 || result.getData() == null) {
            throw new BusinessException(503, "店铺归属查询暂时不可用");
        }
        return normalize(result.getData());
    }

    private List<Long> normalize(List<Long> merchantIds) {
        return merchantIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    private BusinessException toBusinessException(FeignException e, String defaultMessage) {
        if (e.status() < 400 || e.status() >= 500) {
            throw e;
        }
        Result<?> result = extractDownstreamResult(e.contentUTF8(), e.status(), defaultMessage);
        return BusinessException.fromResult(result, defaultMessage);
    }

    private Result<?> extractDownstreamResult(String body, int fallbackCode, String fallbackMessage) {
        if (!StringUtils.hasText(body)) {
            return Result.fail(fallbackCode, fallbackMessage);
        }
        try {
            JsonNode root = OBJECT_MAPPER.readTree(body);
            int code = root.path("code").asInt(fallbackCode);
            String message = root.path("message").asText(fallbackMessage);
            OutcomeStatus outcome = parseOutcome(root.get("outcome"));
            return Result.fail(code >= 400 && code < 600 ? code : fallbackCode,
                    StringUtils.hasText(message) ? message : fallbackMessage, outcome);
        } catch (JsonProcessingException ignored) {
            return Result.fail(fallbackCode, fallbackMessage);
        }
    }

    private OutcomeStatus parseOutcome(JsonNode node) {
        if (node == null || !node.isTextual() || !StringUtils.hasText(node.asText())) {
            return null;
        }
        try {
            return OutcomeStatus.valueOf(node.asText().trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private MerchantSettlementOrderDTO settlementDto(Order order, String requestNo) {
        MerchantSettlementOrderDTO dto = new MerchantSettlementOrderDTO();
        dto.setRequestNo(requestNo);
        dto.setMerchantId(order.getMerchantId());
        dto.setOrderId(order.getId());
        dto.setOrderNo(order.getOrderNo());
        dto.setAmount(order.getTotalAmount());
        return dto;
    }

    private void ensureRemoteSuccess(Result<?> result, String defaultMessage) {
        if (result == null || result.getCode() != 200
                || (result.getOutcome() != null && result.getOutcome() != OutcomeStatus.SUCCESS)) {
            throw BusinessException.fromResult(result, defaultMessage);
        }
    }
}
