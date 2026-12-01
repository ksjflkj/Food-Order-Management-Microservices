package com.foodorder.payment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.payment.client.dto.OrderPaymentSnapshotDTO;
import com.foodorder.payment.client.dto.WalletTransactionDTO;
import com.foodorder.payment.dto.InternalPaymentPayDTO;
import com.foodorder.payment.dto.PaymentPayDTO;
import com.foodorder.payment.entity.PaymentOrder;
import com.foodorder.payment.mapper.PaymentOrderMapper;
import com.foodorder.payment.vo.PaymentPayVO;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

import static com.foodorder.payment.service.impl.PaymentNotifyService.CALLBACK_FAILED;
import static com.foodorder.payment.service.impl.PaymentNotifyService.CALLBACK_SUCCESS;

/** 支付创建、确认与超时恢复；钱包调用在本地短事务之外执行。 */
final class PaymentExecutionCoordinator {
    private static final long PAYMENT_TIMEOUT_MINUTES = 30;
    private static final int TIMEOUT_CLOSE_BATCH_SIZE = 50;
    private static final String CHANNEL_MOCK = "MOCK";
    private static final String CHANNEL_BALANCE = "BALANCE";
    private static final String STATUS_PENDING_PAYMENT = "PENDING_PAYMENT";
    private static final String STATUS_PAYING = "PAYING";
    private static final String STATUS_PAID = "PAID";
    private static final String STATUS_CLOSED = "CLOSED";
    private static final DateTimeFormatter NO_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final PaymentOrderMapper paymentOrderMapper;
    private final PaymentRemoteGateway remoteGateway;
    private final PaymentReversalService reversalService;
    private final PaymentNotifyService notifyService;
    private final TransactionTemplate transactionTemplate;
    private final boolean mockPaymentEnabled;
    private final Consumer<PaymentOrder> terminalRejectionHandler;

    PaymentExecutionCoordinator(
            PaymentOrderMapper paymentOrderMapper,
            PaymentRemoteGateway remoteGateway,
            PaymentReversalService reversalService,
            PaymentNotifyService notifyService,
            TransactionTemplate transactionTemplate,
            boolean mockPaymentEnabled,
            Consumer<PaymentOrder> terminalRejectionHandler
    ) {
        this.paymentOrderMapper = paymentOrderMapper;
        this.remoteGateway = remoteGateway;
        this.reversalService = reversalService;
        this.notifyService = notifyService;
        this.transactionTemplate = transactionTemplate;
        this.mockPaymentEnabled = mockPaymentEnabled;
        this.terminalRejectionHandler = terminalRejectionHandler;
    }

    PaymentPayVO pay(Long userId, PaymentPayDTO dto) {
        String channel = normalizeChannel(dto.getChannel());
        ensureMockPaymentEnabled(channel);
        return payWithSnapshot(userId, dto, remoteGateway.requirePaymentSnapshot(userId, dto.getOrderId()));
    }

    PaymentPayVO payFromOrder(Long userId, InternalPaymentPayDTO dto) {
        return payWithSnapshot(userId, dto, remoteGateway.requireTrustedPaymentSnapshot(userId, dto));
    }

    private PaymentPayVO payWithSnapshot(Long userId, PaymentPayDTO dto, OrderPaymentSnapshotDTO snapshot) {
        String channel = normalizeChannel(dto.getChannel());
        ensureMockPaymentEnabled(channel);
        String requestNo = normalizeRequestNo(dto.getRequestNo(), userId, dto.getOrderId(), channel);

        // 窄事务：幂等检查 + 落库初始支付状态。正金额提交 PAYING 后再做远程钱包调用；
        // 零金额无需资金动作，直接提交 PAID，后续复用同一套订单通知补偿。
        // 避免"钱包已扣款但本地事务回滚"的孤儿扣款。
        PaymentOrder paymentOrder = transactionTemplate.execute(status -> {
            PaymentOrder existing = findByRequestNo(requestNo);
            if (existing != null) {
                ensureSamePaymentRequest(existing, snapshot, requestNo);
                return completeZeroAmountPaymentIfNeeded(existing, snapshot);
            }

            existing = findByOrderId(dto.getOrderId());
            if (existing != null) {
                ensureSamePaymentRequest(existing, snapshot, requestNo);
                return completeZeroAmountPaymentIfNeeded(existing, snapshot);
            }

            if (!STATUS_PENDING_PAYMENT.equals(snapshot.getStatus())) {
                throw new BusinessException("当前订单状态不可支付");
            }

            PaymentOrder newOrder = buildPaymentOrder(snapshot, channel, requestNo);
            try {
                paymentOrderMapper.insert(newOrder);
            } catch (DuplicateKeyException ex) {
                // 上面两次存在性预检在并发下会同时通过（TOCTOU），uk_request_no/uk_order_id 才是最终防线。
                // 未捕获时以 500 暴露给调用方；这里收敛到对手事务刚建的那条支付单继续走。
                PaymentOrder concurrent = findConcurrentPaymentOrder(requestNo, dto.getOrderId());
                if (concurrent == null) {
                    throw ex;
                }
                ensureSamePaymentRequest(concurrent, snapshot, requestNo);
                return completeZeroAmountPaymentIfNeeded(concurrent, snapshot);
            }
            return newOrder;
        });

        // 事务已提交，正金额 PAYING 记录已持久化。远程扣款置于事务外：
        // - 扣款成功 + 本地 CAS 成功 → 正常完成
        // - 扣款成功 + 本地 CAS 失败 → 重查状态决定幂等收敛还是冲正（见 settlePaidCasFailure）
        // - 扣款失败 → 支付单留在 PAYING，closeTimeoutPayments 兜底关单
        // 命中已关单的支付单：uk_order_id 使得无法新建，必须原地重开，否则
        // 「余额不足 → 超时关单 → 充值 → 再付」永远无路可走。
        if (STATUS_CLOSED.equals(paymentOrder.getStatus())) {
            paymentOrder = reopenClosedPayment(paymentOrder, snapshot, channel);
        }
        if (STATUS_PAYING.equals(paymentOrder.getStatus())) {
            return confirmPayment(paymentOrder);
        }
        return toPayVO(paymentOrder);
    }

    /**
     * CLOSED → PAYING 重开：仅当订单侧仍处于待支付时才允许，避免把已取消/已完成订单的支付单重新激活。
     * pay_attempt 随重开 +1，使本轮的钱包幂等键与上一轮隔离——否则钱包会把新请求识别为
     * 上一轮已完成的请求并返回旧流水，造成「未真实扣款却标记 PAID」。
     */
    private PaymentOrder reopenClosedPayment(PaymentOrder paymentOrder, OrderPaymentSnapshotDTO snapshot, String channel) {
        if (!STATUS_PENDING_PAYMENT.equals(snapshot.getStatus())) {
            throw new BusinessException("当前订单状态不可支付");
        }
        LocalDateTime now = LocalDateTime.now();
        int nextAttempt = currentAttempt(paymentOrder) + 1;
        PaymentOrder update = new PaymentOrder();
        update.setId(paymentOrder.getId());
        update.setStatus(STATUS_PAYING);
        update.setPayAttempt(nextAttempt);
        update.setChannel(channel);
        // 重置超时窗口：closeTimeoutPayments 以 create_time 判定超时，不重置会被立刻再次关单。
        update.setCreateTime(now);
        update.setUpdateTime(now);
        boolean reopened = paymentOrderMapper.update(update, new LambdaQueryWrapper<PaymentOrder>()
                .eq(PaymentOrder::getId, paymentOrder.getId())
                .eq(PaymentOrder::getPayAttempt, currentAttempt(paymentOrder))
                .eq(PaymentOrder::getStatus, STATUS_CLOSED)) > 0;
        if (!reopened) {
            // 并发下已被他人重开或推进，重查以最新状态继续。
            PaymentOrder latest = paymentOrderMapper.selectById(paymentOrder.getId());
            return latest == null ? paymentOrder : latest;
        }
        paymentOrder.setStatus(STATUS_PAYING);
        paymentOrder.setPayAttempt(nextAttempt);
        paymentOrder.setChannel(channel);
        paymentOrder.setCreateTime(now);
        paymentOrder.setUpdateTime(now);
        notifyService.recordPaymentEvent(paymentOrder, "PAY_REOPEN", CALLBACK_SUCCESS, "支付单重开，尝试序号：" + nextAttempt);
        return paymentOrder;
    }

    int closeTimeoutPayments(LocalDateTime now) {
        // 不加方法级事务：本方法内含对钱包的远程对账调用（每单一次），
        // 裹在单个事务里会让整批扫描持有同一连接并放大不一致窗口。
        // 每单仅将条件 UPDATE 与成功审计放在短事务内，避免进程退出留下缺少审计的终态。
        LocalDateTime deadline = now.minusMinutes(PAYMENT_TIMEOUT_MINUTES);
        Page<PaymentOrder> timeoutPage = new Page<>(1, TIMEOUT_CLOSE_BATCH_SIZE, false);
        List<PaymentOrder> payments = paymentOrderMapper.selectPage(timeoutPage,
                        new LambdaQueryWrapper<PaymentOrder>()
                                .eq(PaymentOrder::getStatus, STATUS_PAYING)
                                .le(PaymentOrder::getCreateTime, deadline)
                                .orderByAsc(PaymentOrder::getCreateTime)
                                .orderByAsc(PaymentOrder::getId))
                .getRecords();

        int closedCount = 0;
        for (PaymentOrder paymentOrder : payments) {
            try {
                if (closeOrSettleTimeoutPayment(paymentOrder, now)) {
                    closedCount++;
                }
            } catch (RuntimeException ex) {
                // 逐单隔离：一单对账失败（如钱包不可用）不应中断整批扫描，
                // 该单留在 PAYING，下一轮继续处理。
                notifyService.recordPaymentEvent(paymentOrder, "PAY_TIMEOUT_CLOSE", CALLBACK_FAILED,
                        truncate("超时关单处理失败：" + ex.getMessage(), 500));
            }
        }
        return closedCount;
    }

    /**
     * 关单前先与钱包对账，返回是否真的关掉了单。
     *
     * <p>只看支付单状态无法区分两种情况：① 用户从未扣款（余额不足/放弃支付）；
     * ② 钱已扣但进程在 CAS PAYING→PAID 之前崩溃。直接关单会让 ② 变成
     * 「钱扣了、单关了、订单还挂着」且 CLOSED 单无法退款，只能人工修数。
     * 故对余额渠道先按幂等键回查钱包流水：查到流水说明钱已扣，应把支付单推进 PAID 并补发通知，
     * 而不是关单。
     */
    private boolean closeOrSettleTimeoutPayment(PaymentOrder paymentOrder, LocalDateTime now) {
        if (isZeroAmount(paymentOrder.getAmount())) {
            PaymentOrder completed = completeZeroAmountPaymentIfNeeded(paymentOrder, null);
            if (STATUS_PAID.equals(completed.getStatus())) {
                notifyService.notifyOrderPaid(completed, "ZERO_PAY_TIMEOUT_RECOVERY",
                        terminalRejectionHandler);
            }
            return false;
        }
        if (CHANNEL_BALANCE.equals(paymentOrder.getChannel())) {
            WalletTransactionDTO debited = remoteGateway.findWalletDebit(paymentOrder);
            if (debited != null) {
                settleAlreadyDebitedPayment(paymentOrder, debited, now);
                return false;
            }
        }
        PaymentOrder update = new PaymentOrder();
        update.setId(paymentOrder.getId());
        update.setStatus(STATUS_CLOSED);
        update.setUpdateTime(now);
        Boolean updated = transactionTemplate.execute(status -> {
            boolean closed = paymentOrderMapper.update(update, new LambdaQueryWrapper<PaymentOrder>()
                    .eq(PaymentOrder::getId, paymentOrder.getId())
                    .eq(PaymentOrder::getPayAttempt, currentAttempt(paymentOrder))
                    .eq(PaymentOrder::getStatus, STATUS_PAYING)) > 0;
            if (closed) {
                notifyService.recordPaymentEvent(paymentOrder, "PAY_TIMEOUT_CLOSE", CALLBACK_SUCCESS, "支付超时关闭");
            }
            return closed;
        });
        if (Boolean.TRUE.equals(updated)) {
            paymentOrder.setStatus(STATUS_CLOSED);
            paymentOrder.setUpdateTime(now);
            return true;
        }
        return false;
    }

    /** 对账发现钱已扣：把支付单补推进 PAID 并补发订单通知，替代错误的关单。 */
    private void settleAlreadyDebitedPayment(PaymentOrder paymentOrder, WalletTransactionDTO debited, LocalDateTime now) {
        PaymentOrder update = new PaymentOrder();
        update.setId(paymentOrder.getId());
        update.setStatus(STATUS_PAID);
        update.setThirdTradeNo(debited.getTransactionNo());
        update.setPaidTime(now);
        update.setUpdateTime(now);
        Boolean settled = transactionTemplate.execute(status -> {
            boolean paid = paymentOrderMapper.update(update, new LambdaQueryWrapper<PaymentOrder>()
                    .eq(PaymentOrder::getId, paymentOrder.getId())
                    .eq(PaymentOrder::getPayAttempt, currentAttempt(paymentOrder))
                    .eq(PaymentOrder::getStatus, STATUS_PAYING)) > 0;
            if (paid) {
                // 审计使用本次流水号，提交后再更新调用方对象并通知订单。
                update.setPayNo(paymentOrder.getPayNo());
                update.setChannel(paymentOrder.getChannel());
                notifyService.recordPaymentEvent(update, "PAY_TIMEOUT_RECONCILE", CALLBACK_SUCCESS,
                        "超时扫描对账发现钱包已扣款，支付单补推进已支付");
            }
            return paid;
        });
        if (!Boolean.TRUE.equals(settled)) {
            // A stale lookup cannot confirm a closed payment or a later attempt.
            settlePaidCasFailure(paymentOrder, debited, "PAY_TIMEOUT_RECONCILE");
            return;
        }
        paymentOrder.setStatus(STATUS_PAID);
        paymentOrder.setThirdTradeNo(debited.getTransactionNo());
        paymentOrder.setPaidTime(now);
        paymentOrder.setUpdateTime(now);
        notifyService.notifyOrderPaid(paymentOrder, "PAY_NOTIFY_RECONCILE",
                terminalRejectionHandler);
    }

    private PaymentPayVO confirmPayment(PaymentOrder paymentOrder) {
        if (CHANNEL_BALANCE.equals(paymentOrder.getChannel())) {
            return confirmBalancePayment(paymentOrder);
        }
        return confirmMockPayment(paymentOrder);
    }

    private PaymentPayVO confirmMockPayment(PaymentOrder paymentOrder) {
        ensureMockPaymentEnabled(paymentOrder.getChannel());
        if (STATUS_PAID.equals(paymentOrder.getStatus())) {
            return toPayVO(paymentOrder);
        }
        if (!STATUS_PAYING.equals(paymentOrder.getStatus())) {
            return toPayVO(paymentOrder);
        }

        LocalDateTime now = LocalDateTime.now();
        PaymentOrder update = new PaymentOrder();
        update.setId(paymentOrder.getId());
        update.setStatus(STATUS_PAID);
        update.setThirdTradeNo("MOCK-" + paymentOrder.getPayNo());
        update.setPaidTime(now);
        update.setUpdateTime(now);

        boolean updated = paymentOrderMapper.update(update, new LambdaQueryWrapper<PaymentOrder>()
                .eq(PaymentOrder::getId, paymentOrder.getId())
                .eq(PaymentOrder::getPayAttempt, currentAttempt(paymentOrder))
                .eq(PaymentOrder::getStatus, STATUS_PAYING)) > 0;
        if (!updated) {
            // CAS 失败说明状态已被他人改写（并发支付完成，或超时任务关单）。
            // 不能继续记"支付成功"并通知订单已支付——模拟渠道无真实资金，
            // 直接以最新状态收敛即可。
            return settlePaidCasFailure(paymentOrder, null, "MOCK_PAY");
        }
        paymentOrder.setStatus(STATUS_PAID);
        paymentOrder.setThirdTradeNo(update.getThirdTradeNo());
        paymentOrder.setPaidTime(now);
        paymentOrder.setUpdateTime(now);

        notifyService.recordPaymentEvent(paymentOrder, "MOCK_PAY", CALLBACK_SUCCESS, "模拟支付成功");
        return toPayVO(paymentOrder);
    }

    private PaymentPayVO confirmBalancePayment(PaymentOrder paymentOrder) {
        if (STATUS_PAID.equals(paymentOrder.getStatus())) {
            return toPayVO(paymentOrder);
        }
        if (!STATUS_PAYING.equals(paymentOrder.getStatus())) {
            return toPayVO(paymentOrder);
        }

        WalletTransactionDTO walletTransaction = remoteGateway.debitWallet(paymentOrder);
        LocalDateTime now = LocalDateTime.now();
        PaymentOrder update = new PaymentOrder();
        update.setId(paymentOrder.getId());
        update.setStatus(STATUS_PAID);
        update.setThirdTradeNo(walletTransaction.getTransactionNo());
        update.setPaidTime(now);
        update.setUpdateTime(now);

        boolean updated = paymentOrderMapper.update(update, new LambdaQueryWrapper<PaymentOrder>()
                .eq(PaymentOrder::getId, paymentOrder.getId())
                .eq(PaymentOrder::getPayAttempt, currentAttempt(paymentOrder))
                .eq(PaymentOrder::getStatus, STATUS_PAYING)) > 0;
        if (!updated) {
            // 钱已经扣了，但支付单状态被他人改写。绝不能继续按"支付成功"通知订单——
            // 若改写方是超时关单任务，会形成「钱包已扣 / 支付单 CLOSED / 订单 PAID」三方矛盾，
            // 且 CLOSED 单无法走退款，资金彻底卡死。交由 settlePaidCasFailure 按真实状态处置。
            return settlePaidCasFailure(paymentOrder, walletTransaction, "BALANCE_PAY");
        }
        paymentOrder.setStatus(STATUS_PAID);
        paymentOrder.setThirdTradeNo(update.getThirdTradeNo());
        paymentOrder.setPaidTime(now);
        paymentOrder.setUpdateTime(now);

        notifyService.recordPaymentEvent(paymentOrder, "BALANCE_PAY", CALLBACK_SUCCESS, "余额支付成功");
        return toPayVO(paymentOrder);
    }

    /**
     * 处理「扣款已完成，但 PAYING→PAID 的 CAS 未命中」这一竞态（P1-1）。
     * 按数据库里的真实状态分流，而不是想当然地记成功：
     * - 尝试号已变化：旧扣款只按原尝试号冲正，不改写新尝试或将其当作旧请求的成功；
     * - PAID：并发的另一路已完成，幂等收敛，订单通知交给补偿任务；
     * - CLOSED：超时任务抢先关单。此时若已真实扣款，必须把钱冲正回去——
     *   CLOSED 单不能退款，不冲正就是资损；
     * - 其他：状态异常，记failed 事件留痕，交由人工/补偿处理。
     */
    private PaymentPayVO settlePaidCasFailure(PaymentOrder paymentOrder, WalletTransactionDTO walletTransaction, String payEventType) {
        PaymentOrder latest = paymentOrderMapper.selectById(paymentOrder.getId());
        if (latest == null) {
            notifyService.recordPaymentEvent(paymentOrder, payEventType, CALLBACK_FAILED, "支付单已不存在，无法确认支付结果");
            return toPayVO(paymentOrder);
        }

        if (currentAttempt(latest) != currentAttempt(paymentOrder)) {
            // Reverse the debit identity captured before the remote call, never the new attempt.
            if (walletTransaction != null) {
                reversalService.reverseWalletDebit(paymentOrder, "支付尝试已变更，冲正原尝试扣款");
            }
            notifyService.recordPaymentEvent(paymentOrder, payEventType, CALLBACK_FAILED,
                    "支付尝试已变更，原尝试：" + currentAttempt(paymentOrder));
            throw new BusinessException("支付尝试已变更，请查询最新支付状态");
        }

        if (STATUS_PAID.equals(latest.getStatus())) {
            notifyService.recordPaymentEvent(latest, payEventType, CALLBACK_SUCCESS, "支付已由并发请求完成，幂等收敛");
            return toPayVO(latest);
        }

        if (STATUS_CLOSED.equals(latest.getStatus())) {
            if (walletTransaction != null) {
                reversalService.reverseWalletDebit(paymentOrder, "支付单已超时关闭，冲正扣款");
            }
            notifyService.recordPaymentEvent(latest, payEventType, CALLBACK_FAILED, "支付单已超时关闭，本次支付未生效");
            throw new BusinessException("支付超时已关闭，请重新发起支付");
        }

        notifyService.recordPaymentEvent(latest, payEventType, CALLBACK_FAILED, "支付单状态异常：" + latest.getStatus());
        return toPayVO(latest);
    }

    private PaymentOrder findByRequestNo(String requestNo) {
        return paymentOrderMapper.selectOne(new LambdaQueryWrapper<PaymentOrder>()
                .eq(PaymentOrder::getRequestNo, requestNo));
    }

    private PaymentOrder findByOrderId(Long orderId) {
        return paymentOrderMapper.selectOne(new LambdaQueryWrapper<PaymentOrder>()
                .eq(PaymentOrder::getOrderId, orderId));
    }

    /**
     * insert 撞唯一键后回查对手事务刚建的支付单。
     * 必须走 FOR UPDATE 当前读：本方法在事务内被调用，REPEATABLE READ 的快照建立于冲突之前，
     * 普通 select 看不到那一行，收敛会静默退化成「看着幂等，实则仍抛 500」。
     */
    private PaymentOrder findConcurrentPaymentOrder(String requestNo, Long orderId) {
        return paymentOrderMapper.selectByRequestNoOrOrderIdForUpdate(requestNo, orderId);
    }

    private void ensureSamePaymentRequest(PaymentOrder existing, OrderPaymentSnapshotDTO snapshot, String requestNo) {
        if (!Objects.equals(existing.getOrderId(), snapshot.getOrderId())) {
            throw new BusinessException("支付请求号已被其他订单使用");
        }
        if (!Objects.equals(existing.getUserId(), snapshot.getUserId())
                || existing.getAmount().compareTo(snapshot.getAmount()) != 0
                || !Objects.equals(existing.getRequestNo(), requestNo)) {
            throw new BusinessException("支付请求与订单不一致");
        }
    }

    private PaymentOrder buildPaymentOrder(OrderPaymentSnapshotDTO snapshot, String channel, String requestNo) {
        LocalDateTime now = LocalDateTime.now();
        PaymentOrder paymentOrder = new PaymentOrder();
        paymentOrder.setPayNo(generateNo("PAY"));
        paymentOrder.setOrderId(snapshot.getOrderId());
        paymentOrder.setUserId(snapshot.getUserId());
        paymentOrder.setAmount(snapshot.getAmount());
        paymentOrder.setChannel(channel);
        if (isZeroAmount(snapshot.getAmount())) {
            paymentOrder.setStatus(STATUS_PAID);
            paymentOrder.setThirdTradeNo("ZERO-" + paymentOrder.getPayNo());
            paymentOrder.setPaidTime(now);
        } else {
            paymentOrder.setStatus(STATUS_PAYING);
        }
        // 首轮尝试显式置 1，不依赖 DB 默认值：insert 后内存对象若 payAttempt 为 null，
        // 后续钱包幂等键的推导就会与库中实际值脱节。
        paymentOrder.setPayAttempt(1);
        paymentOrder.setRequestNo(requestNo);
        paymentOrder.setCreateTime(now);
        paymentOrder.setUpdateTime(now);
        return paymentOrder;
    }

    private PaymentOrder completeZeroAmountPaymentIfNeeded(
            PaymentOrder paymentOrder,
            OrderPaymentSnapshotDTO snapshot
    ) {
        if (!isZeroAmount(paymentOrder.getAmount()) || STATUS_PAID.equals(paymentOrder.getStatus())) {
            return paymentOrder;
        }
        if (!STATUS_PAYING.equals(paymentOrder.getStatus()) && !STATUS_CLOSED.equals(paymentOrder.getStatus())) {
            return paymentOrder;
        }
        if (snapshot != null && !STATUS_PENDING_PAYMENT.equals(snapshot.getStatus())) {
            throw new BusinessException("当前订单状态不可支付");
        }

        LocalDateTime now = LocalDateTime.now();
        PaymentOrder update = new PaymentOrder();
        update.setId(paymentOrder.getId());
        update.setStatus(STATUS_PAID);
        update.setThirdTradeNo("ZERO-" + paymentOrder.getPayNo());
        update.setPaidTime(now);
        update.setUpdateTime(now);
        boolean updated = paymentOrderMapper.update(update, new LambdaQueryWrapper<PaymentOrder>()
                .eq(PaymentOrder::getId, paymentOrder.getId())
                .eq(PaymentOrder::getPayAttempt, currentAttempt(paymentOrder))
                .eq(PaymentOrder::getStatus, paymentOrder.getStatus())) > 0;
        if (!updated) {
            PaymentOrder latest = paymentOrderMapper.selectById(paymentOrder.getId());
            if (latest != null && STATUS_PAID.equals(latest.getStatus())) {
                return latest;
            }
            throw new BusinessException("支付状态已变更，请重试");
        }
        paymentOrder.setStatus(STATUS_PAID);
        paymentOrder.setThirdTradeNo(update.getThirdTradeNo());
        paymentOrder.setPaidTime(now);
        paymentOrder.setUpdateTime(now);
        return paymentOrder;
    }

    private int currentAttempt(PaymentOrder paymentOrder) {
        return paymentOrder.getPayAttempt() == null ? 1 : paymentOrder.getPayAttempt();
    }

    private boolean isZeroAmount(BigDecimal amount) {
        return amount != null && amount.signum() == 0;
    }

    private String normalizeChannel(String channel) {
        String normalized = channel == null || channel.isBlank() ? CHANNEL_BALANCE : channel.trim().toUpperCase();
        if (!CHANNEL_MOCK.equals(normalized) && !CHANNEL_BALANCE.equals(normalized)) {
            throw new BusinessException("暂不支持该支付渠道");
        }
        return normalized;
    }

    private void ensureMockPaymentEnabled(String channel) {
        if (CHANNEL_MOCK.equals(channel) && !mockPaymentEnabled) {
            throw new BusinessException("模拟支付通道未启用");
        }
    }

    private String normalizeRequestNo(String requestNo, Long userId, Long orderId, String channel) {
        if (requestNo != null && !requestNo.isBlank()) {
            return requestNo.trim();
        }
        return "ORDER_" + orderId + "_USER_" + userId + "_CHANNEL_" + channel;
    }

    private String generateNo(String prefix) {
        return prefix + LocalDateTime.now().format(NO_TIME_FORMATTER)
                + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000));
    }

    private PaymentPayVO toPayVO(PaymentOrder paymentOrder) {
        return PaymentVoMapper.INSTANCE.toPayVO(paymentOrder);
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
