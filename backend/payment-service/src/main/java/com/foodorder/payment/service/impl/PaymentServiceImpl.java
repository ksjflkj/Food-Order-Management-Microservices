package com.foodorder.payment.service.impl;

import com.foodorder.payment.client.OrderInternalClient;
import com.foodorder.payment.client.WalletInternalClient;
import com.foodorder.payment.dto.InternalPaymentPayDTO;
import com.foodorder.payment.dto.PaymentPayDTO;
import com.foodorder.payment.dto.PaymentRefundDTO;
import com.foodorder.payment.entity.PaymentOrder;
import com.foodorder.payment.mapper.PaymentCallbackLogMapper;
import com.foodorder.payment.mapper.PaymentOrderMapper;
import com.foodorder.payment.mapper.PaymentRefundMapper;
import com.foodorder.payment.service.PaymentService;
import com.foodorder.payment.vo.PaymentPayVO;
import com.foodorder.payment.vo.PaymentRefundVO;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;

import static com.foodorder.payment.service.impl.PaymentNotifyService.CALLBACK_FAILED;

/** 支付接口门面，按支付执行、退款和补偿职责组合内部协作者。 */
@Service
public class PaymentServiceImpl implements PaymentService {
    private final PaymentExecutionCoordinator executionCoordinator;
    private final PaymentRefundCoordinator refundCoordinator;
    private final PaymentReversalService reversalService;
    private final PaymentNotifyService notifyService;

    PaymentServiceImpl(
            PaymentOrderMapper paymentOrderMapper,
            PaymentRefundMapper paymentRefundMapper,
            PaymentCallbackLogMapper callbackLogMapper,
            OrderInternalClient orderInternalClient,
            WalletInternalClient walletInternalClient
    ) {
        this(paymentOrderMapper, paymentRefundMapper, callbackLogMapper, orderInternalClient,
                walletInternalClient, null, null, false);
    }

    public PaymentServiceImpl(
            PaymentOrderMapper paymentOrderMapper,
            PaymentRefundMapper paymentRefundMapper,
            PaymentCallbackLogMapper callbackLogMapper,
            OrderInternalClient orderInternalClient,
            WalletInternalClient walletInternalClient,
            TransactionTemplate transactionTemplate,
            @Value("${foodorder.payment.mock-enabled:false}") boolean mockPaymentEnabled
    ) {
        this(paymentOrderMapper, paymentRefundMapper, callbackLogMapper, orderInternalClient,
                walletInternalClient, null, transactionTemplate, mockPaymentEnabled);
    }

    public PaymentServiceImpl(
            PaymentOrderMapper paymentOrderMapper,
            PaymentRefundMapper paymentRefundMapper,
            PaymentCallbackLogMapper callbackLogMapper,
            OrderInternalClient orderInternalClient,
            WalletInternalClient walletInternalClient,
            PaymentReversalService reversalService,
            TransactionTemplate transactionTemplate,
            @Value("${foodorder.payment.mock-enabled:false}") boolean mockPaymentEnabled
    ) {
        this(paymentOrderMapper, paymentRefundMapper, orderInternalClient, walletInternalClient,
                reversalService, new PaymentNotifyService(
                        paymentOrderMapper, paymentRefundMapper, callbackLogMapper, orderInternalClient),
                transactionTemplate, mockPaymentEnabled, null);
    }

    public PaymentServiceImpl(
            PaymentOrderMapper paymentOrderMapper,
            PaymentRefundMapper paymentRefundMapper,
            OrderInternalClient orderInternalClient,
            WalletInternalClient walletInternalClient,
            PaymentReversalService reversalService,
            PaymentNotifyService notifyService,
            TransactionTemplate transactionTemplate,
            @Value("${foodorder.payment.mock-enabled:false}") boolean mockPaymentEnabled
    ) {
        this(paymentOrderMapper, paymentRefundMapper, orderInternalClient, walletInternalClient,
                reversalService, notifyService, transactionTemplate, mockPaymentEnabled, null);
    }

    @Autowired
    public PaymentServiceImpl(
            PaymentOrderMapper paymentOrderMapper,
            PaymentRefundMapper paymentRefundMapper,
            OrderInternalClient orderInternalClient,
            WalletInternalClient walletInternalClient,
            PaymentReversalService reversalService,
            PaymentNotifyService notifyService,
            TransactionTemplate transactionTemplate,
            @Value("${foodorder.payment.mock-enabled:false}") boolean mockPaymentEnabled,
            MeterRegistry meterRegistry
    ) {
        this.reversalService = reversalService;
        this.notifyService = notifyService;
        PaymentRemoteGateway remoteGateway = new PaymentRemoteGateway(
                orderInternalClient, walletInternalClient, notifyService);
        this.refundCoordinator = new PaymentRefundCoordinator(
                paymentOrderMapper, paymentRefundMapper, remoteGateway, notifyService,
                transactionTemplate, mockPaymentEnabled, meterRegistry);
        this.executionCoordinator = new PaymentExecutionCoordinator(
                paymentOrderMapper, remoteGateway, reversalService, notifyService,
                transactionTemplate, mockPaymentEnabled, this::autoRefundAfterTerminalRejection);
    }

    @Override
    public PaymentPayVO pay(Long userId, PaymentPayDTO dto) {
        return executionCoordinator.pay(userId, dto);
    }

    @Override
    public PaymentPayVO payFromOrder(Long userId, InternalPaymentPayDTO dto) {
        return executionCoordinator.payFromOrder(userId, dto);
    }

    @Override
    public PaymentRefundVO refund(PaymentRefundDTO dto) {
        return refundCoordinator.refund(dto);
    }

    @Override
    public int closeTimeoutPayments(LocalDateTime now) {
        return executionCoordinator.closeTimeoutPayments(now);
    }

    @Override
    public int compensateNotifications(int batchSize) {
        return notifyService.compensateNotifications(batchSize, this::autoRefundAfterTerminalRejection);
    }

    @Override
    public int retryRefunds(int batchSize) {
        return refundCoordinator.retryRefunds(batchSize);
    }

    @Override
    public int retryReversals(int batchSize) {
        return reversalService.retryReversals(batchSize);
    }

    /** 资金退款仍走支付门面的既有幂等流程；退款通知必须继续走可重试补偿。 */
    private void autoRefundAfterTerminalRejection(PaymentOrder paymentOrder) {
        try {
            PaymentRefundDTO refundDto = new PaymentRefundDTO();
            refundDto.setOrderId(paymentOrder.getOrderId());
            refundDto.setReason("订单已取消，支付自动退款");
            refund(refundDto);
        } catch (RuntimeException ex) {
            // Keep the payment PAID so the next compensation round can retry the refund.
            notifyService.recordPaymentEvent(paymentOrder, "PAY_AUTO_REFUND", CALLBACK_FAILED,
                    "自动退款失败需人工核查：" + ex.getMessage());
        }
    }
}
