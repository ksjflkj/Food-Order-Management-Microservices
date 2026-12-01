package com.foodorder.payment.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.payment.client.OrderInternalClient;
import com.foodorder.payment.client.WalletInternalClient;
import com.foodorder.payment.client.dto.OrderPaymentSnapshotDTO;
import com.foodorder.payment.client.dto.WalletPayRequestDTO;
import com.foodorder.payment.client.dto.WalletRefundRequestDTO;
import com.foodorder.payment.client.dto.WalletTransactionDTO;
import com.foodorder.payment.dto.InternalPaymentPayDTO;
import com.foodorder.payment.entity.PaymentOrder;
import com.foodorder.payment.entity.PaymentRefund;
import lombok.extern.slf4j.Slf4j;

import java.util.Objects;

import static com.foodorder.payment.service.impl.PaymentNotifyService.CALLBACK_FAILED;

/** 订单快照与钱包调用边界：保留远端结果语义、稳定幂等键及资金流水校验。 */
@Slf4j
final class PaymentRemoteGateway {
    private static final String WALLET_BIZ_PAYMENT = "PAYMENT";
    private static final String WALLET_BIZ_PAYMENT_REFUND = "PAYMENT_REFUND";
    private static final String WALLET_TYPE_PAY = "PAY";
    private static final String WALLET_TYPE_REFUND = "REFUND";

    private final OrderInternalClient orderInternalClient;
    private final WalletInternalClient walletInternalClient;
    private final PaymentNotifyService notifyService;

    PaymentRemoteGateway(
            OrderInternalClient orderInternalClient,
            WalletInternalClient walletInternalClient,
            PaymentNotifyService notifyService
    ) {
        this.orderInternalClient = orderInternalClient;
        this.walletInternalClient = walletInternalClient;
        this.notifyService = notifyService;
    }

    OrderPaymentSnapshotDTO requirePaymentSnapshot(Long userId, Long orderId) {
        Result<OrderPaymentSnapshotDTO> result = orderInternalClient.paymentSnapshot(orderId, userId);
        if (!isSuccess(result)) {
            throw BusinessException.fromResult(result, "查询订单支付信息失败");
        }
        OrderPaymentSnapshotDTO snapshot = result.getData();
        if (snapshot == null) {
            throw new BusinessException("订单不存在");
        }
        if (!Objects.equals(userId, snapshot.getUserId())) {
            throw new BusinessException("无权支付该订单");
        }
        if (snapshot.getAmount() == null || snapshot.getAmount().signum() < 0) {
            throw new BusinessException("订单金额异常");
        }
        return snapshot;
    }

    OrderPaymentSnapshotDTO requireTrustedPaymentSnapshot(Long userId, InternalPaymentPayDTO dto) {
        // 信任边界收口：金额/订单号不再采信请求体，回源 order-service 快照复核。
        // 读侧 Sentinel 规则 [order-service#paymentSnapshot(Long,Long)] 已配置，
        // FallbackFactory 以 503/UNKNOWN fail-closed。
        OrderPaymentSnapshotDTO snapshot = requirePaymentSnapshot(userId, dto.getOrderId());
        if (dto.getAmount() == null || dto.getAmount().signum() < 0
                || dto.getAmount().compareTo(snapshot.getAmount()) != 0) {
            throw new BusinessException("支付金额与订单不一致");
        }
        if (!Objects.equals(dto.getOrderNo(), snapshot.getOrderNo())) {
            throw new BusinessException("支付订单号与订单不一致");
        }
        if (snapshot.getStatus() != null && !snapshot.getStatus().equals(dto.getOrderStatus())) {
            log.warn("内部支付请求的订单状态与快照不一致：orderId={}, requestStatus={}, snapshotStatus={}",
                    dto.getOrderId(), dto.getOrderStatus(), snapshot.getStatus());
        }
        return snapshot;
    }

    WalletTransactionDTO debitWallet(PaymentOrder paymentOrder) {
        WalletPayRequestDTO request = new WalletPayRequestDTO();
        request.setUserId(paymentOrder.getUserId());
        request.setAmount(paymentOrder.getAmount());
        request.setBizType(WALLET_BIZ_PAYMENT);
        // bizNo 与 requestNo 均绑定稳定的业务键 orderId：支付单回滚重试会生成新的随机 payNo，
        // 若 bizNo 仍用 payNo，钱包幂等命中后的一致性校验（ensureSameWalletRequest 比对 bizNo）会失败而卡死。
        request.setBizNo("ORDER_" + paymentOrder.getOrderId());
        request.setRequestNo(walletDebitRequestNo(paymentOrder));
        request.setRemark("余额支付订单：" + paymentOrder.getOrderId());
        Result<WalletTransactionDTO> result = walletInternalClient.pay(request);
        return requireWalletSuccess(result, "余额支付失败");
    }

    /**
     * 按本轮尝试的幂等键回查钱包流水；不存在返回 null（表示确未扣款）。
     *
     * <p>【只认 PAY 类型】这个回查回答的是一个很窄的问题：「本轮尝试是否真的从用户账户扣到了钱」。
     * 只有 PAY（借记）流水能作为该问题的证据。{@code uk_wallet_request_no} 在钱包侧是
     * <b>全表全类型共享</b>的唯一键，因此同一把键上理论上可能坐着一条贷记流水
     * （RECHARGE / REFUND）——那不是扣款证据，反而是往用户账户<b>加</b>钱。
     *
     * <p>若不校验类型，攻击链是：用户拿 {@code WALLET_PAY_ORDER_{orderId}_ATTEMPT_1} 充值 0.01 元占位
     * → 下单不付 → {@code PaymentTimeoutTask} 关单前用同一把键回查、命中这条 RECHARGE 行
     * → 误判「钱已扣」让支付执行流程把支付单推进 PAID 并通知订单已支付
     * → 0.01 元换整单。钱包侧已把客户端充值请求号收进 {@code USER_RECHARGE_{userId}_} 命名空间
     * 从写入口阻断，这里是读侧的纵深防御：不依赖上游命名纪律，自己确认证据类型。
     *
     * <p>【命中非 PAY 时按"未扣款"处理而非抛异常】非 PAY 说明本轮尝试确实没有借记发生，
     * 按未扣款继续关单是财务上正确的结果（用户拿不到免费订单）。抛异常会让支付单永远留在
     * PAYING 被每分钟重试、永不收敛——与 P2-22 同类取舍。但这属于不该出现的状态，
     * 必须落一条高可见度审计事件供人工核查。
     *
     * <p>注意此处<b>刻意不</b>校验金额：金额不符但类型为 PAY 意味着钱<b>确实</b>扣了，
     * 那时按"未扣款"关单会让用户钱被扣却没有订单，比放行更糟，需要的是另一套对账处置。
     */
    WalletTransactionDTO findWalletDebit(PaymentOrder paymentOrder) {
        Result<WalletTransactionDTO> result = walletInternalClient.findTransaction(walletDebitRequestNo(paymentOrder));
        if (!isSuccess(result)) {
            // 对账查询本身失败：不能据此断言「未扣款」，抛出让本单留在 PAYING 下轮重试。
            throw BusinessException.fromResult(result, "钱包对账查询失败");
        }
        WalletTransactionDTO transaction = result.getData();
        if (transaction == null) {
            return null;
        }
        if (!WALLET_TYPE_PAY.equals(transaction.getType())) {
            notifyService.recordPaymentEvent(paymentOrder, "WALLET_RECONCILE_TYPE_MISMATCH", CALLBACK_FAILED,
                    "钱包扣款键上命中非 PAY 流水，按未扣款处理，请人工核查该请求号：type="
                            + safeString(transaction.getType())
                            + ", requestNo=" + walletDebitRequestNo(paymentOrder));
            return null;
        }
        return transaction;
    }

    WalletTransactionDTO refundWallet(PaymentRefund refund) {
        WalletRefundRequestDTO request = new WalletRefundRequestDTO();
        request.setUserId(refund.getUserId());
        request.setAmount(refund.getAmount());
        request.setBizType(WALLET_BIZ_PAYMENT_REFUND);
        // bizNo 与 requestNo 均绑定稳定的业务键 orderId，理由同 debitWallet：
        // 退款单回滚重试会生成新 refundNo，bizNo 若用 refundNo 会导致钱包幂等一致性校验失败。
        request.setBizNo(walletBizNo(refund));
        // 幂等键绑定稳定的业务键 orderId，而非事务内随机生成的 refundNo，
        // 避免退款单回滚重试后用新 refundNo 触发钱包重复退款。
        request.setRequestNo(walletRefundRequestNo(refund));
        request.setRemark("余额退款订单：" + refund.getOrderId());
        Result<WalletTransactionDTO> result = walletInternalClient.refund(request);
        return requireWalletSuccess(result, "余额退款失败");
    }

    WalletTransactionDTO findWalletRefund(String requestNo) {
        Result<WalletTransactionDTO> result = walletInternalClient.findTransaction(requestNo);
        if (!isSuccess(result)) {
            throw BusinessException.fromResult(result, "钱包退款回查失败");
        }
        return result.getData();
    }

    String walletRefundMismatch(PaymentRefund refund, WalletTransactionDTO transaction) {
        if (transaction == null) {
            return "钱包退款流水为空";
        }
        String expectedRequestNo = walletRefundRequestNo(refund);
        String expectedBizNo = walletBizNo(refund);
        boolean amountMatches = transaction.getAmount() != null && refund.getAmount() != null
                && transaction.getAmount().compareTo(refund.getAmount()) == 0;
        if (!WALLET_TYPE_REFUND.equals(transaction.getType())
                || !Objects.equals(refund.getUserId(), transaction.getUserId())
                || !amountMatches
                || !Objects.equals(expectedBizNo, transaction.getBizNo())
                || !Objects.equals(expectedRequestNo, transaction.getRequestNo())
                || transaction.getTransactionNo() == null
                || transaction.getTransactionNo().isBlank()) {
            return "钱包退款流水与原请求不一致，停止自动重放：type=" + safeString(transaction.getType())
                    + ", userId=" + transaction.getUserId()
                    + ", amount=" + transaction.getAmount()
                    + ", bizNo=" + safeString(transaction.getBizNo())
                    + ", requestNo=" + safeString(transaction.getRequestNo());
        }
        return null;
    }

    /**
     * 钱包扣款幂等键：以稳定业务键 orderId 为主体（而非事务内随机生成的 payNo，
     * 否则支付单回滚重试会换键导致重复扣款），并追加 pay_attempt 区分每一轮支付尝试。
     *
     * <p>attempt 这一段是 CLOSED 重开（P1-2）的前提：关单时若已扣款会被冲正，
     * 重开后必须用一把新钥匙再次真实扣款；若沿用旧键，钱包会把新请求当成上一轮
     * 已完成的请求直接返回旧流水，结果是「没有真扣钱却把支付单标成 PAID」。
     */
    private String walletDebitRequestNo(PaymentOrder paymentOrder) {
        return "WALLET_PAY_ORDER_" + paymentOrder.getOrderId() + "_ATTEMPT_" + currentAttempt(paymentOrder);
    }

    private String walletBizNo(PaymentRefund refund) {
        return "ORDER_" + refund.getOrderId();
    }

    String walletRefundRequestNo(PaymentRefund refund) {
        return "WALLET_REFUND_ORDER_" + refund.getOrderId();
    }

    private int currentAttempt(PaymentOrder paymentOrder) {
        return paymentOrder.getPayAttempt() == null ? 1 : paymentOrder.getPayAttempt();
    }

    private WalletTransactionDTO requireWalletSuccess(Result<WalletTransactionDTO> result, String fallbackMessage) {
        if (!isSuccess(result) || result.getData() == null) {
            throw BusinessException.fromResult(result, fallbackMessage);
        }
        return result.getData();
    }

    private boolean isSuccess(Result<?> result) {
        return result != null
                && result.getCode() == 200
                && (result.getOutcome() == null || result.getOutcome() == OutcomeStatus.SUCCESS);
    }

    private String safeString(String value) {
        return value == null ? "" : value;
    }
}
