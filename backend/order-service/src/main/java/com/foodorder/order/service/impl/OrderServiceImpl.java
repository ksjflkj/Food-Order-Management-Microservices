package com.foodorder.order.service.impl;

import com.foodorder.order.mapper.OrderChargeSnapshotMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.RefundReasonCode;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.client.AddressInternalClient;
import com.foodorder.order.client.MarketingInternalClient;
import com.foodorder.order.client.MerchantInternalClient;
import com.foodorder.order.client.MerchantSettlementClient;
import com.foodorder.order.client.NotificationInternalClient;
import com.foodorder.order.client.PaymentClient;
import com.foodorder.order.client.ProductInternalClient;
import com.foodorder.order.client.SeckillInternalClient;
import com.foodorder.order.client.UserInternalClient;
import com.foodorder.order.config.OrderProperties;
import com.foodorder.order.dto.AdminOrderQueryDTO;
import com.foodorder.order.dto.AssistantMerchantOrderQueryDTO;
import com.foodorder.order.dto.AssistantMerchantOrderWorkbenchQueryDTO;
import com.foodorder.order.dto.AssistantMerchantSalesTrendQueryDTO;
import com.foodorder.order.dto.MerchantOrderQueryDTO;
import com.foodorder.order.dto.OrderCreateDTO;
import com.foodorder.order.mapper.CartMapper;
import com.foodorder.order.mapper.OrderEventOutboxMapper;
import com.foodorder.order.mapper.OrderItemMapper;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.service.OrderService;
import com.foodorder.order.util.OrderNoGenerator;
import com.foodorder.order.vo.AdminOrderDetailVO;
import com.foodorder.order.vo.AdminOrderVO;
import com.foodorder.order.vo.AssistantMerchantOrderDetailVO;
import com.foodorder.order.vo.AssistantMerchantOrderSearchVO;
import com.foodorder.order.vo.AssistantMerchantOrderWorkbenchVO;
import com.foodorder.order.vo.AssistantMerchantSalesTrendVO;
import com.foodorder.order.vo.MerchantOrderDetailVO;
import com.foodorder.order.vo.MerchantOrderVO;
import com.foodorder.order.vo.OrderCreateVO;
import com.foodorder.order.vo.OrderDetailVO;
import com.foodorder.order.vo.OrderListVO;
import com.foodorder.order.vo.OrderPaymentSnapshotVO;
import com.foodorder.order.vo.OrderReviewableVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class OrderServiceImpl implements OrderService {
    private static final OrderProperties DEFAULT_PROPERTIES =
            new OrderProperties(Duration.ofMinutes(15), Duration.ofMinutes(5));

    private final OrderCreationCoordinator creationCoordinator;
    private final OrderQueryAssembler queryAssembler;
    private final OrderLifecycleManager lifecycleManager;

    public OrderServiceImpl(
            CartMapper cartMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient
    ) {
        this(cartMapper, orderMapper, orderItemMapper, productInternalClient, merchantInternalClient, marketingInternalClient, null, null, null, null);
    }

    public OrderServiceImpl(
            CartMapper cartMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient
    ) {
        this(cartMapper, orderMapper, orderItemMapper, productInternalClient, merchantInternalClient, marketingInternalClient, paymentClient, null, null, null);
    }

    public OrderServiceImpl(
            CartMapper cartMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient
    ) {
        this(cartMapper, orderMapper, orderItemMapper, productInternalClient, merchantInternalClient, marketingInternalClient, paymentClient, merchantSettlementClient, null, null);
    }

    public OrderServiceImpl(
            CartMapper cartMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            OrderEventOutboxMapper orderEventOutboxMapper
    ) {
        this(cartMapper, orderMapper, orderItemMapper, productInternalClient, merchantInternalClient, marketingInternalClient,
                paymentClient, merchantSettlementClient, orderEventOutboxMapper, null);
    }

    public OrderServiceImpl(
            CartMapper cartMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            OrderEventOutboxMapper orderEventOutboxMapper,
            NotificationInternalClient notificationInternalClient
    ) {
        this(cartMapper, orderMapper, orderItemMapper, productInternalClient, merchantInternalClient, marketingInternalClient,
                paymentClient, merchantSettlementClient, orderEventOutboxMapper, notificationInternalClient, null);
    }

    public OrderServiceImpl(
            CartMapper cartMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            OrderEventOutboxMapper orderEventOutboxMapper,
            NotificationInternalClient notificationInternalClient,
            PlatformTransactionManager transactionManager
    ) {
        this(cartMapper, orderMapper, orderItemMapper, productInternalClient, merchantInternalClient, marketingInternalClient,
                paymentClient, merchantSettlementClient, orderEventOutboxMapper, notificationInternalClient, transactionManager, null);
    }

    public OrderServiceImpl(
            CartMapper cartMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            OrderEventOutboxMapper orderEventOutboxMapper,
            NotificationInternalClient notificationInternalClient,
            PlatformTransactionManager transactionManager,
            OrderEventDispatchTrigger dispatchTrigger
    ) {
        this(cartMapper, orderMapper, orderItemMapper, productInternalClient, merchantInternalClient, marketingInternalClient,
                paymentClient, merchantSettlementClient, orderEventOutboxMapper, notificationInternalClient,
                transactionManager, dispatchTrigger, null);
    }

    public OrderServiceImpl(
            CartMapper cartMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            OrderEventOutboxMapper orderEventOutboxMapper,
            NotificationInternalClient notificationInternalClient,
            PlatformTransactionManager transactionManager,
            OrderEventDispatchTrigger dispatchTrigger,
            UserInternalClient userInternalClient
    ) {
        this(cartMapper, orderMapper, orderItemMapper, productInternalClient, merchantInternalClient,
                marketingInternalClient, paymentClient, merchantSettlementClient, orderEventOutboxMapper,
                notificationInternalClient, transactionManager, dispatchTrigger, userInternalClient, null, null);
    }

    public OrderServiceImpl(
            CartMapper cartMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            OrderEventOutboxMapper orderEventOutboxMapper,
            NotificationInternalClient notificationInternalClient,
            PlatformTransactionManager transactionManager,
            OrderEventDispatchTrigger dispatchTrigger,
            UserInternalClient userInternalClient,
            OrderProperties properties,
            Clock clock
    ) {
        this(cartMapper, orderMapper, orderItemMapper, productInternalClient,
                merchantInternalClient, marketingInternalClient, paymentClient,
                merchantSettlementClient, orderEventOutboxMapper, notificationInternalClient,
                transactionManager, dispatchTrigger, userInternalClient, properties, clock, null);
    }

    public OrderServiceImpl(
            CartMapper cartMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            OrderEventOutboxMapper orderEventOutboxMapper,
            NotificationInternalClient notificationInternalClient,
            PlatformTransactionManager transactionManager,
            OrderEventDispatchTrigger dispatchTrigger,
            UserInternalClient userInternalClient,
            OrderProperties properties,
            Clock clock,
            SeckillInternalClient seckillInternalClient
    ) {
        this(cartMapper, orderMapper, orderItemMapper, productInternalClient, merchantInternalClient,
                marketingInternalClient, paymentClient, merchantSettlementClient, orderEventOutboxMapper,
                notificationInternalClient, transactionManager, dispatchTrigger, userInternalClient,
                properties, clock, seckillInternalClient, null);
    }

    public OrderServiceImpl(
            CartMapper cartMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            OrderEventOutboxMapper orderEventOutboxMapper,
            NotificationInternalClient notificationInternalClient,
            PlatformTransactionManager transactionManager,
            OrderEventDispatchTrigger dispatchTrigger,
            UserInternalClient userInternalClient,
            OrderProperties properties,
            Clock clock,
            SeckillInternalClient seckillInternalClient,
            AddressInternalClient addressInternalClient
    ) {
        this(cartMapper, orderMapper, orderItemMapper, productInternalClient, merchantInternalClient, marketingInternalClient,
                paymentClient, merchantSettlementClient, orderEventOutboxMapper, notificationInternalClient, transactionManager,
                dispatchTrigger, userInternalClient, properties, clock, seckillInternalClient, addressInternalClient, null);
    }

    public OrderServiceImpl(CartMapper cartMapper, OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                            ProductInternalClient productInternalClient, MerchantInternalClient merchantInternalClient,
                            MarketingInternalClient marketingInternalClient, PaymentClient paymentClient,
                            MerchantSettlementClient merchantSettlementClient, OrderEventOutboxMapper orderEventOutboxMapper,
                            NotificationInternalClient notificationInternalClient, PlatformTransactionManager transactionManager,
                            OrderEventDispatchTrigger dispatchTrigger, UserInternalClient userInternalClient,
                            OrderProperties properties, Clock clock, SeckillInternalClient seckillInternalClient,
                            AddressInternalClient addressInternalClient, QuotedOrderCreationCoordinator quotedOrders) {
        this(cartMapper, orderMapper, orderItemMapper, productInternalClient, merchantInternalClient, marketingInternalClient,
                paymentClient, merchantSettlementClient, orderEventOutboxMapper, notificationInternalClient, transactionManager,
                dispatchTrigger, userInternalClient, properties, clock, seckillInternalClient, addressInternalClient, quotedOrders, null);
    }

    public OrderServiceImpl(CartMapper cartMapper, OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                            ProductInternalClient productInternalClient, MerchantInternalClient merchantInternalClient,
                            MarketingInternalClient marketingInternalClient, PaymentClient paymentClient,
                            MerchantSettlementClient merchantSettlementClient, OrderEventOutboxMapper orderEventOutboxMapper,
                            NotificationInternalClient notificationInternalClient, PlatformTransactionManager transactionManager,
                            OrderEventDispatchTrigger dispatchTrigger, UserInternalClient userInternalClient,
                            OrderProperties properties, Clock clock, SeckillInternalClient seckillInternalClient,
                            AddressInternalClient addressInternalClient, QuotedOrderCreationCoordinator quotedOrders,
                            OrderChargeSnapshotMapper chargeMapper) {
        this(cartMapper, orderMapper, orderItemMapper, productInternalClient, merchantInternalClient, marketingInternalClient, paymentClient, merchantSettlementClient, orderEventOutboxMapper, notificationInternalClient, transactionManager, dispatchTrigger, userInternalClient, properties, clock, seckillInternalClient, addressInternalClient, quotedOrders, chargeMapper, null, null);
    }

    public OrderServiceImpl(CartMapper cartMapper, OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                            ProductInternalClient productInternalClient, MerchantInternalClient merchantInternalClient,
                            MarketingInternalClient marketingInternalClient, PaymentClient paymentClient,
                            MerchantSettlementClient merchantSettlementClient, OrderEventOutboxMapper orderEventOutboxMapper,
                            NotificationInternalClient notificationInternalClient, PlatformTransactionManager transactionManager,
                            OrderEventDispatchTrigger dispatchTrigger, UserInternalClient userInternalClient,
                            OrderProperties properties, Clock clock, SeckillInternalClient seckillInternalClient,
                            AddressInternalClient addressInternalClient, QuotedOrderCreationCoordinator quotedOrders,
                            OrderChargeSnapshotMapper chargeMapper, OrderFulfillmentReader fulfillmentReader, OrderFulfillmentCoordinator fulfillment) {
        this(cartMapper, orderMapper, orderItemMapper, productInternalClient, merchantInternalClient,
                marketingInternalClient, paymentClient, merchantSettlementClient, orderEventOutboxMapper,
                notificationInternalClient, transactionManager, dispatchTrigger, userInternalClient, properties,
                clock, seckillInternalClient, addressInternalClient, quotedOrders, chargeMapper, fulfillmentReader, fulfillment, null);
    }

    @Autowired
    public OrderServiceImpl(CartMapper cartMapper, OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                            ProductInternalClient productInternalClient, MerchantInternalClient merchantInternalClient,
                            MarketingInternalClient marketingInternalClient, PaymentClient paymentClient,
                            MerchantSettlementClient merchantSettlementClient, OrderEventOutboxMapper orderEventOutboxMapper,
                            NotificationInternalClient notificationInternalClient, PlatformTransactionManager transactionManager,
                            OrderEventDispatchTrigger dispatchTrigger, UserInternalClient userInternalClient,
                            OrderProperties properties, Clock clock, SeckillInternalClient seckillInternalClient,
                            AddressInternalClient addressInternalClient, QuotedOrderCreationCoordinator quotedOrders,
                            OrderChargeSnapshotMapper chargeMapper, OrderFulfillmentReader fulfillmentReader,
                            OrderFulfillmentCoordinator fulfillment, AfterSaleGuard afterSaleGuard) {
        OrderProperties effectiveProperties = properties == null ? DEFAULT_PROPERTIES : properties;
        Clock effectiveClock = clock == null ? Clock.systemDefaultZone() : clock;
        OrderRemoteGateway remoteGateway = new OrderRemoteGateway(
                productInternalClient,
                merchantInternalClient,
                marketingInternalClient,
                paymentClient,
                merchantSettlementClient,
                notificationInternalClient,
                userInternalClient,
                seckillInternalClient,
                addressInternalClient
        );
        OrderEventPublisher eventPublisher = orderEventOutboxMapper == null
                ? null
                : new OrderEventPublisher(orderEventOutboxMapper, dispatchTrigger);
        TransactionTemplate transactionTemplate = transactionManager == null ? null : new TransactionTemplate(transactionManager);
        this.queryAssembler = new OrderQueryAssembler(
                orderMapper, orderItemMapper, remoteGateway, effectiveProperties, effectiveClock, chargeMapper, fulfillmentReader, afterSaleGuard);
        this.creationCoordinator = new OrderCreationCoordinator(
                cartMapper, orderMapper, orderItemMapper, remoteGateway, transactionTemplate,
                new OrderNoGenerator(), effectiveProperties, effectiveClock, quotedOrders);
        this.lifecycleManager = new OrderLifecycleManager(
                orderMapper, queryAssembler, remoteGateway, eventPublisher, transactionTemplate,
                effectiveProperties, effectiveClock, quotedOrders, fulfillmentReader, fulfillment, afterSaleGuard);
    }

    OrderCreateVO createOrder(Long userId, OrderCreateDTO dto) {
        // 事务边界已下沉到 OrderCreationCoordinator：本地写库用 TransactionTemplate 分段窄事务，
        // 所有远程调用置于事务之外，故此处不再套方法级 @Transactional（否则又会把远程调用裹回长事务）。
        return creationCoordinator.createOrder(userId, dto);
    }

    @Override
    public OrderCreateVO createOrder(Long userId, OrderCreateDTO dto, String requestNo) {
        return creationCoordinator.createOrder(userId, dto, requestNo);
    }

    @Override
    public OrderCreateVO getOrderCreateResult(Long userId, String requestNo) {
        return creationCoordinator.getOrderCreateResult(userId, requestNo);
    }

    @Override
    public OrderCreateVO createAssistantOrder(
            Long userId,
            OrderCreateDTO dto,
            String actionId,
            java.math.BigDecimal expectedPayableAmount
    ) {
        return creationCoordinator.createAssistantOrder(userId, dto, actionId, expectedPayableAmount);
    }

    @Override
    public Page<OrderListVO> pageMyOrders(Long userId, Long current, Long size) {
        return pageMyOrders(userId, current, size, null);
    }

    @Override
    public Page<OrderListVO> pageMyOrders(Long userId, Long current, Long size, String status) {
        return queryAssembler.pageMyOrders(userId, current, size, status);
    }

    @Override
    public OrderDetailVO getOrderDetail(Long userId, Long id) {
        return queryAssembler.getOrderDetail(userId, id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelOrder(Long userId, Long id) {
        lifecycleManager.cancelOrder(userId, id);
    }

    @Override
    @Transactional(noRollbackFor = BusinessException.class, rollbackFor = FulfillmentVersionConflictException.class)
    public OrderPaymentSnapshotVO getPaymentSnapshot(Long userId, Long id) {
        return lifecycleManager.getPaymentSnapshot(userId, id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markPaidByPayment(Long userId, Long id, String payNo) {
        lifecycleManager.markPaidByPayment(userId, id, payNo);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markRefundedByPayment(Long userId, Long id, String refundNo) {
        lifecycleManager.markRefundedByPayment(userId, id, refundNo);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void confirmReceived(Long userId, Long id) {
        lifecycleManager.confirmReceived(userId, id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void applyRefund(Long userId, Long id, String reason) {
        lifecycleManager.applyRefund(userId, id, reason);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void applyRefund(Long userId, Long id, RefundReasonCode reasonCode, String details) {
        lifecycleManager.applyRefund(userId, id, reasonCode, details);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void applyAssistantRefund(
            Long userId,
            Long id,
            RefundReasonCode reasonCode,
            String details,
            String actionId
    ) {
        lifecycleManager.applyAssistantRefund(userId, id, reasonCode, details, actionId);
    }

    @Override
    public Page<MerchantOrderVO> pageMerchantOrders(Long merchantUserId, Long current, Long size) {
        return queryAssembler.pageMerchantOrders(merchantUserId, current, size);
    }

    @Override
    public Page<MerchantOrderVO> pageMerchantOrders(Long merchantUserId, MerchantOrderQueryDTO query) {
        return queryAssembler.pageMerchantOrders(merchantUserId, query);
    }

    @Override
    public MerchantOrderDetailVO getMerchantOrderDetail(Long merchantUserId, Long id) {
        return queryAssembler.getMerchantOrderDetail(merchantUserId, id);
    }

    @Override
    public AssistantMerchantOrderSearchVO searchAssistantMerchantOrders(
            Long merchantUserId,
            AssistantMerchantOrderQueryDTO query
    ) {
        return queryAssembler.searchAssistantMerchantOrders(merchantUserId, query);
    }

    @Override
    public AssistantMerchantOrderDetailVO getAssistantMerchantOrderDetail(Long merchantUserId, Long id) {
        return queryAssembler.getAssistantMerchantOrderDetail(merchantUserId, id);
    }

    @Override
    public AssistantMerchantOrderWorkbenchVO getAssistantMerchantOrderWorkbench(
            Long merchantUserId,
            AssistantMerchantOrderWorkbenchQueryDTO query
    ) {
        return queryAssembler.getAssistantMerchantOrderWorkbench(merchantUserId, query);
    }

    @Override
    public AssistantMerchantSalesTrendVO getAssistantMerchantSalesTrend(
            Long merchantUserId,
            AssistantMerchantSalesTrendQueryDTO query
    ) {
        return queryAssembler.getAssistantMerchantSalesTrend(merchantUserId, query);
    }

    @Override
    public void acceptOrder(Long merchantUserId, Long id) {
        lifecycleManager.acceptOrder(merchantUserId, id);
    }

    @Override
    public void completeOrder(Long merchantUserId, Long id) {
        lifecycleManager.completeOrder(merchantUserId, id);
    }

    @Override
    public void agreeRefund(Long merchantUserId, Long id) {
        lifecycleManager.agreeRefund(merchantUserId, id);
    }

    @Override
    public void rejectRefund(Long merchantUserId, Long id, String rejectReason) {
        lifecycleManager.rejectRefund(merchantUserId, id, rejectReason);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void escalateToArbitration(Long userId, Long id) {
        lifecycleManager.escalateToArbitration(userId, id);
    }

    @Override
    public Page<AdminOrderVO> pageAdminOrders(AdminOrderQueryDTO dto) {
        return queryAssembler.pageAdminOrders(dto);
    }

    @Override
    public AdminOrderDetailVO getAdminOrderDetail(Long id) {
        return queryAssembler.getAdminOrderDetail(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resolveArbitration(Long id, boolean approve, String note) {
        lifecycleManager.resolveArbitration(id, approve, note);
    }

    @Override
    public OrderReviewableVO getReviewableOrder(Long userId, Long id) {
        return queryAssembler.getReviewableOrder(userId, id);
    }

    @Override
    public List<Long> listOrderIdsByOrderNo(String orderNo) {
        return queryAssembler.listOrderIdsByOrderNo(orderNo);
    }

    @Override
    public int cancelTimeoutPendingOrders(LocalDateTime now) {
        return lifecycleManager.cancelTimeoutPendingOrders(now);
    }

    @Override
    public int autoCompleteReadyOrders(LocalDateTime now) {
        return lifecycleManager.autoCompleteReadyOrders(now);
    }
}
