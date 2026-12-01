package com.foodorder.payment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.foodorder.common.constant.OrderFulfillmentStatus;
import com.foodorder.common.result.Result;
import com.foodorder.payment.client.OrderInternalClient;
import com.foodorder.payment.client.WalletInternalClient;
import com.foodorder.payment.client.dto.OrderPaymentSnapshotDTO;
import com.foodorder.payment.client.dto.WalletTransactionDTO;
import com.foodorder.payment.entity.PaymentCallbackLog;
import com.foodorder.payment.entity.PaymentOrder;
import com.foodorder.payment.entity.PaymentReconcileRecord;
import com.foodorder.payment.mapper.PaymentCallbackLogMapper;
import com.foodorder.payment.mapper.PaymentReconcileRecordMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * 钱包支付三方对账（台账 R-4）。
 *
 * <p>补的是这个洞：{@code PaymentServiceImpl.findWalletDebit} 只校验流水类型、<b>刻意不校验金额</b>。
 * 那个取舍本身是对的——金额不符但类型为 PAY 说明钱确实扣了，此时按「未扣款」关单会让用户钱被扣
 * 却拿不到订单，比放行更糟。但放行之后没有任何人再回头看一眼：金额异常的流水（历史占位残留、
 * 上游 bug 写入）就这样静默变成一笔有效支付，既不告警也不留痕。
 *
 * <p>所以对账必须是<b>独立</b>链路，而不是在支付主流程里多加一次判断：主流程的职责是
 * 「让这一单尽快收敛到正确终态」，它拿不到也不该等第三方核对结果；对账的职责是
 * 「事后勾稽 payment_order ↔ wallet_transaction ↔ orders 三方金额」，允许慢、允许重跑、允许拿不到结论。
 *
 * <p>勾稽粒度是（支付单, 支付尝试）：钱包幂等键按尝试隔离
 * （{@code WALLET_PAY_ORDER_{orderId}_ATTEMPT_{n}}，见 07_payment_db_pay_attempt_migration.sql），
 * 每轮尝试各有独立流水，混在一起对不出结论。
 *
 * <p>结论落 {@code payment_reconcile_record}（即对外的「对账报告」，差异行按 verdict 过滤即得），
 * 并对差异补一条高可见度审计事件到 {@code payment_callback_log}——沿用
 * {@code WALLET_RECONCILE_TYPE_MISMATCH} 的模式，让既有的回调日志排查路径能直接看到对账差异。
 *
 * <p>本服务只读不改业务状态。发现差异<b>不自动处置</b>：金额不符意味着钱与单已经错开，
 * 自动补扣或自动退都可能把小差异放大成资损，正确动作是先曝光、由人判断。
 */
@Slf4j
@Service
public class PaymentReconciliationService {
    private static final int MAX_RECONCILE_BATCH_SIZE = 500;

    /**
     * 静置期。订单侧的 {@code markPaid} 是异步补偿的（通知补偿任务每 5 秒一轮），
     * 刚 PAID 的支付单其订单可能仍停在 PENDING_PAYMENT——那是在途的正常态而非差异。
     * 不留静置期，对账报告会被这类噪声灌满，真差异反而看不见。
     */
    private static final long SETTLE_DELAY_MINUTES = 10;

    /** 非终态结论的复核间隔。UNKNOWN 多为下游抖动，下一轮通常就能出结论，不必高频重试。 */
    private static final long RECHECK_INTERVAL_MINUTES = 60;

    private static final String STATUS_PAID = "PAID";
    private static final String CHANNEL_BALANCE = "BALANCE";
    /** 钱包借记流水类型。只有这一种能证明「本轮尝试真的从用户账户扣到了钱」。 */
    private static final String WALLET_TYPE_PAY = "PAY";
    private static final String CALLBACK_FAILED = "FAILED";
    private static final String AUDIT_EVENT_PREFIX = "WALLET_RECONCILE_";
    private static final int DETAIL_MAX_LENGTH = 500;

    /**
     * 能证明「订单已承认这笔支付」的订单状态。取值与词表 {@link OrderFulfillmentStatus} 同源，
     * 不裸抄字符串。口径与 order-service 统计侧的「成交状态」一致（含历史值 RECEIVED，
     * 老数据仍以它落库，漏掉会把一批历史订单误报成未支付）；REFUNDED 也算，它必然先经过 PAID。
     * 其余状态（PENDING_PAYMENT / CANCELLED）与 PAID 支付单同时出现即为三方矛盾。
     */
    private static final Set<String> ORDER_PAYMENT_ACKNOWLEDGED_STATUSES = Set.of(
            OrderFulfillmentStatus.PAID,
            OrderFulfillmentStatus.ACCEPTED,
            OrderFulfillmentStatus.READY_FOR_RECEIPT,
            OrderFulfillmentStatus.COMPLETED,
            OrderFulfillmentStatus.RECEIVED,
            OrderFulfillmentStatus.REFUNDED);

    static final String VERDICT_MATCHED = "MATCHED";
    static final String VERDICT_AMOUNT_MISMATCH = "AMOUNT_MISMATCH";
    static final String VERDICT_WALLET_DEBIT_MISSING = "WALLET_DEBIT_MISSING";
    static final String VERDICT_WALLET_TYPE_MISMATCH = "WALLET_TYPE_MISMATCH";
    static final String VERDICT_ORDER_AMOUNT_MISMATCH = "ORDER_AMOUNT_MISMATCH";
    static final String VERDICT_ORDER_SNAPSHOT_MISSING = "ORDER_SNAPSHOT_MISSING";
    static final String VERDICT_ORDER_NOT_PAID = "ORDER_NOT_PAID";
    /** 下游不可用时的占位结论：不能据此断言有差异，也不能当成对平，必须留待复核。 */
    static final String VERDICT_UNKNOWN = "UNKNOWN";

    /**
     * 「确有差异」的结论全集，即对账报告里需要有人处置的行。
     *
     * <p>把这个分类抽成常量而不是就地写 {@code !MATCHED && !UNKNOWN}：判定它的地方有两处——
     * 审计事件要不要补（本类）、待处置积压量怎么数（{@code PaymentReconcileRecordMapper} 的
     * 计数 SQL）。两处用反向条件各写一遍，新增一个 verdict 时极易只改一处，
     * 表现是差异静默逃出告警口径——正是 R-4 本来要消灭的那种「无人知晓」。
     * {@code PaymentReconciliationServiceTest.backlogQueryCountsExactlyTheVerdictsTreatedAsDifferences}
     * 用这个集合与 SQL 字面量对撞，把两处钉在一起。
     */
    static final Set<String> DIFFERENCE_VERDICTS = Set.of(
            VERDICT_AMOUNT_MISMATCH,
            VERDICT_WALLET_DEBIT_MISSING,
            VERDICT_WALLET_TYPE_MISMATCH,
            VERDICT_ORDER_AMOUNT_MISMATCH,
            VERDICT_ORDER_SNAPSHOT_MISSING,
            VERDICT_ORDER_NOT_PAID);

    private final PaymentReconcileRecordMapper reconcileRecordMapper;
    private final PaymentCallbackLogMapper callbackLogMapper;
    private final WalletInternalClient walletInternalClient;
    private final OrderInternalClient orderInternalClient;

    public PaymentReconciliationService(
            PaymentReconcileRecordMapper reconcileRecordMapper,
            PaymentCallbackLogMapper callbackLogMapper,
            WalletInternalClient walletInternalClient,
            OrderInternalClient orderInternalClient
    ) {
        this.reconcileRecordMapper = reconcileRecordMapper;
        this.callbackLogMapper = callbackLogMapper;
        this.walletInternalClient = walletInternalClient;
        this.orderInternalClient = orderInternalClient;
    }

    /** 一轮对账的统计口径。unresolved 是「这轮没能出结论」，与 mismatched（确有差异）必须分开看。 */
    public record ReconcileSummary(int scanned, int matched, int mismatched, int unresolved) {
    }

    /**
     * 对账入口：取一批已静置的余额支付单逐笔三方勾稽，结论落库并对差异补审计事件。
     *
     * <p>批量有上限（{@value #MAX_RECONCILE_BATCH_SIZE}）：每笔都要打两次远程调用，
     * 积压量若能直接放大成调用量，对账自己就成了下游的故障源。
     *
     * <p>整批<b>不</b>包在一个事务里：每笔都含远程调用，必须各自独立失败。
     * 单笔炸掉只丢这一笔的结论，下一轮复核会再取到它。
     */
    public ReconcileSummary reconcileWalletPayments(int batchSize) {
        LocalDateTime now = LocalDateTime.now();
        List<PaymentOrder> candidates = reconcileRecordMapper.selectReconcileCandidates(
                STATUS_PAID,
                CHANNEL_BALANCE,
                VERDICT_MATCHED,
                now.minusMinutes(SETTLE_DELAY_MINUTES),
                now.minusMinutes(RECHECK_INTERVAL_MINUTES),
                normalizeBatchSize(batchSize));

        int matched = 0;
        int mismatched = 0;
        int unresolved = 0;
        for (PaymentOrder paymentOrder : candidates) {
            try {
                ReconcileOutcome outcome = reconcileOne(paymentOrder);
                recordVerdict(paymentOrder, outcome, LocalDateTime.now());
                if (VERDICT_MATCHED.equals(outcome.verdict())) {
                    matched++;
                } else if (VERDICT_UNKNOWN.equals(outcome.verdict())) {
                    unresolved++;
                } else {
                    mismatched++;
                }
            } catch (RuntimeException ex) {
                unresolved++;
                log.warn("钱包支付对账单笔失败，留待下轮复核：payNo={}, reason={}",
                        paymentOrder.getPayNo(), ex.getMessage());
            }
        }
        if (mismatched > 0) {
            log.warn("钱包支付对账发现差异：scanned={}, matched={}, mismatched={}, unresolved={}",
                    candidates.size(), matched, mismatched, unresolved);
        }
        return new ReconcileSummary(candidates.size(), matched, mismatched, unresolved);
    }

    /**
     * 单笔三方勾稽。判定顺序按「资金腿优先」：钱包腿的差异直接对应资损，
     * 订单腿的差异只是状态或口径不一致，先报前者更符合处置优先级。
     */
    private ReconcileOutcome reconcileOne(PaymentOrder paymentOrder) {
        String walletRequestNo = walletDebitRequestNo(paymentOrder);
        WalletTransactionDTO walletTransaction;
        try {
            Result<WalletTransactionDTO> walletResult = walletInternalClient.findTransaction(walletRequestNo);
            if (!isSuccess(walletResult)) {
                // 查询本身失败不能推出任何结论：既不是「没扣款」也不是「对平了」。
                return unknown("钱包流水查询失败：" + describe(walletResult), null, null);
            }
            walletTransaction = walletResult.getData();
        } catch (RuntimeException ex) {
            return unknown("钱包流水查询异常：" + safeString(ex.getMessage()), null, null);
        }

        // 订单腿单独取、失败单独记：钱包腿一旦有差异就该报出去，不能因为订单服务不可用而被降级成 UNKNOWN。
        OrderPaymentSnapshotDTO snapshot = null;
        String orderFailure = null;
        try {
            Result<OrderPaymentSnapshotDTO> orderResult = orderInternalClient.paymentSnapshot(
                    paymentOrder.getOrderId(), paymentOrder.getUserId());
            if (isSuccess(orderResult)) {
                snapshot = orderResult.getData();
            } else {
                orderFailure = "订单快照查询失败：" + describe(orderResult);
            }
        } catch (RuntimeException ex) {
            orderFailure = "订单快照查询异常：" + safeString(ex.getMessage());
        }

        BigDecimal paymentAmount = paymentOrder.getAmount();
        BigDecimal walletAmount = walletTransaction == null ? null : walletTransaction.getAmount();
        BigDecimal orderAmount = snapshot == null ? null : snapshot.getAmount();

        if (walletTransaction == null) {
            return new ReconcileOutcome(VERDICT_WALLET_DEBIT_MISSING, null, orderAmount,
                    "支付单已 PAID 但钱包查不到对应扣款流水，用户可能未付款即取得订单：requestNo="
                            + walletRequestNo);
        }
        if (!WALLET_TYPE_PAY.equals(walletTransaction.getType())) {
            // 与 findWalletDebit 的类型校验同源，但这里是事后视角：那边只需判断「本轮扣没扣」，
            // 这边要把「幂等键上坐着一条贷记流水」这件事本身记成差异。
            return new ReconcileOutcome(VERDICT_WALLET_TYPE_MISMATCH, walletAmount, orderAmount,
                    "钱包扣款键上命中非借记流水：type=" + safeString(walletTransaction.getType())
                            + ", requestNo=" + walletRequestNo);
        }
        if (!amountEquals(walletAmount, paymentAmount)) {
            return new ReconcileOutcome(VERDICT_AMOUNT_MISMATCH, walletAmount, orderAmount,
                    "钱包扣款金额与支付单不一致：wallet=" + display(walletAmount)
                            + ", payment=" + display(paymentAmount)
                            + ", order=" + display(orderAmount)
                            + ", requestNo=" + walletRequestNo);
        }
        if (orderFailure != null) {
            return unknown(orderFailure, walletAmount, null);
        }
        if (snapshot == null) {
            return new ReconcileOutcome(VERDICT_ORDER_SNAPSHOT_MISSING, walletAmount, null,
                    "钱包已扣款但订单快照不存在：orderId=" + paymentOrder.getOrderId());
        }
        if (!amountEquals(orderAmount, paymentAmount)) {
            return new ReconcileOutcome(VERDICT_ORDER_AMOUNT_MISMATCH, walletAmount, orderAmount,
                    "订单金额与支付单不一致：order=" + display(orderAmount)
                            + ", payment=" + display(paymentAmount));
        }
        if (!ORDER_PAYMENT_ACKNOWLEDGED_STATUSES.contains(safeString(snapshot.getStatus()))) {
            return new ReconcileOutcome(VERDICT_ORDER_NOT_PAID, walletAmount, orderAmount,
                    "钱款与支付单已对平但订单未承认支付：orderStatus=" + safeString(snapshot.getStatus()));
        }
        return new ReconcileOutcome(VERDICT_MATCHED, walletAmount, orderAmount, null);
    }

    /**
     * 落库结论 + 必要时补审计事件。
     *
     * <p>先查后写而不是直接 upsert，为的是拿到<b>上一轮</b>的结论：审计事件只在结论发生变化时补，
     * 否则一笔长期未处置的差异会随每轮复核不断刷回调日志，把告警变成背景噪声。
     */
    private void recordVerdict(PaymentOrder paymentOrder, ReconcileOutcome outcome, LocalDateTime now) {
        int payAttempt = currentAttempt(paymentOrder);
        String walletRequestNo = walletDebitRequestNo(paymentOrder);
        PaymentReconcileRecord existing = findRecord(paymentOrder.getPayNo(), payAttempt);
        if (existing == null) {
            insertRecord(paymentOrder, payAttempt, walletRequestNo, outcome, now);
        } else {
            updateRecord(paymentOrder, payAttempt, walletRequestNo, outcome, now);
        }

        boolean verdictChanged = existing == null || !outcome.verdict().equals(existing.getVerdict());
        // MATCHED 无需告警；UNKNOWN 是下游不可用，属于运维信号而非对账差异，落库待复核即可。
        if (verdictChanged && DIFFERENCE_VERDICTS.contains(outcome.verdict())) {
            recordAuditEventBestEffort(paymentOrder, walletRequestNo, outcome);
        }
    }

    private PaymentReconcileRecord findRecord(String payNo, int payAttempt) {
        return reconcileRecordMapper.selectOne(new LambdaQueryWrapper<PaymentReconcileRecord>()
                .eq(PaymentReconcileRecord::getPayNo, payNo)
                .eq(PaymentReconcileRecord::getPayAttempt, payAttempt));
    }

    private void insertRecord(PaymentOrder paymentOrder, int payAttempt, String walletRequestNo,
                             ReconcileOutcome outcome, LocalDateTime now) {
        PaymentReconcileRecord reconcileRecord = new PaymentReconcileRecord();
        reconcileRecord.setPayNo(paymentOrder.getPayNo());
        reconcileRecord.setPayAttempt(payAttempt);
        reconcileRecord.setOrderId(paymentOrder.getOrderId());
        reconcileRecord.setUserId(paymentOrder.getUserId());
        reconcileRecord.setWalletRequestNo(walletRequestNo);
        reconcileRecord.setVerdict(outcome.verdict());
        reconcileRecord.setPaymentAmount(paymentOrder.getAmount());
        reconcileRecord.setWalletAmount(outcome.walletAmount());
        reconcileRecord.setOrderAmount(outcome.orderAmount());
        reconcileRecord.setDetail(truncate(outcome.detail(), DETAIL_MAX_LENGTH));
        reconcileRecord.setCheckedTime(now);
        reconcileRecord.setCreateTime(now);
        reconcileRecord.setUpdateTime(now);
        try {
            reconcileRecordMapper.insert(reconcileRecord);
        } catch (DuplicateKeyException ex) {
            // 另一实例（锁交接窗口）刚插进同一把 uk_pay_no_attempt：改写即可，结论本就该收敛到最新一次。
            updateRecord(paymentOrder, payAttempt, walletRequestNo, outcome, now);
        }
    }

    /**
     * 逐列显式 {@code set}，不走 {@code update(entity, wrapper)}。
     *
     * <p>MyBatis-Plus 默认的 NOT_NULL 字段策略会跳过 null 字段：上一轮记下过 wallet_amount，
     * 这一轮钱包查不到（金额为 null）时那个旧值会留在原地，与新结论拼成一行自相矛盾的报告。
     * 对账报告的每一列都必须属于同一次核对。
     */
    private void updateRecord(PaymentOrder paymentOrder, int payAttempt, String walletRequestNo,
                              ReconcileOutcome outcome, LocalDateTime now) {
        reconcileRecordMapper.update(null, new UpdateWrapper<PaymentReconcileRecord>()
                .set("order_id", paymentOrder.getOrderId())
                .set("user_id", paymentOrder.getUserId())
                .set("wallet_request_no", walletRequestNo)
                .set("verdict", outcome.verdict())
                .set("payment_amount", paymentOrder.getAmount())
                .set("wallet_amount", outcome.walletAmount())
                .set("order_amount", outcome.orderAmount())
                .set("detail", truncate(outcome.detail(), DETAIL_MAX_LENGTH))
                .set("checked_time", now)
                .set("update_time", now)
                .eq("pay_no", paymentOrder.getPayNo())
                .eq("pay_attempt", payAttempt));
    }

    /**
     * 差异的高可见度审计事件。写失败只告警不抛：报告行已经落库，那才是对账的第一手结论，
     * 不该因为附带的日志写不进去而让整笔对账回退重跑。
     */
    private void recordAuditEventBestEffort(PaymentOrder paymentOrder, String walletRequestNo,
                                            ReconcileOutcome outcome) {
        try {
            PaymentCallbackLog callbackLog = new PaymentCallbackLog();
            callbackLog.setPayNo(paymentOrder.getPayNo());
            callbackLog.setChannel(paymentOrder.getChannel());
            callbackLog.setEventType(AUDIT_EVENT_PREFIX + outcome.verdict());
            callbackLog.setPayload(walletRequestNo);
            callbackLog.setProcessStatus(CALLBACK_FAILED);
            callbackLog.setMessage(truncate(outcome.detail(), DETAIL_MAX_LENGTH));
            callbackLog.setCreateTime(LocalDateTime.now());
            callbackLogMapper.insert(callbackLog);
        } catch (RuntimeException ex) {
            log.warn("记录钱包对账差异事件失败，对账结论已落库：payNo={}, verdict={}, reason={}",
                    paymentOrder.getPayNo(), outcome.verdict(), ex.getMessage());
        }
    }

    /**
     * 重建钱包扣款幂等键。与 {@code PaymentServiceImpl.walletDebitRequestNo} 必须逐字一致：
     * 钱包侧只提供「按请求号查一行」的读接口，没有按用户或订单的批量查询，
     * 对账只能自己把这把钥匙拼出来。键格式一旦漂移，对账会整批报「钱包无扣款流水」，
     * 因此测试里用字面量把格式钉死。
     */
    private String walletDebitRequestNo(PaymentOrder paymentOrder) {
        return "WALLET_PAY_ORDER_" + paymentOrder.getOrderId() + "_ATTEMPT_" + currentAttempt(paymentOrder);
    }

    private int currentAttempt(PaymentOrder paymentOrder) {
        return paymentOrder.getPayAttempt() == null ? 1 : paymentOrder.getPayAttempt();
    }

    private ReconcileOutcome unknown(String detail, BigDecimal walletAmount, BigDecimal orderAmount) {
        return new ReconcileOutcome(VERDICT_UNKNOWN, walletAmount, orderAmount, detail);
    }

    /**
     * 金额比较取绝对值。类型已确认为 PAY（借记），此处只关心「这笔钱多少」；
     * 钱包侧 PAY 存正数（见 08_wallet_db.sql 的余额回填），但对账不该因为上游哪天改了符号约定
     * 就把每一笔余额支付都报成差异——那样报告立刻失去可用性，真差异反而被淹没。
     */
    private boolean amountEquals(BigDecimal left, BigDecimal right) {
        if (left == null || right == null) {
            return false;
        }
        return left.abs().compareTo(right.abs()) == 0;
    }

    private int normalizeBatchSize(int batchSize) {
        if (batchSize < 1) {
            return 1;
        }
        return Math.min(batchSize, MAX_RECONCILE_BATCH_SIZE);
    }

    private String describe(Result<?> result) {
        return result == null ? "无响应" : safeString(result.getMessage());
    }

    private String display(BigDecimal value) {
        return value == null ? "-" : value.toPlainString();
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    private boolean isSuccess(Result<?> result) {
        return result != null && result.getCode() == 200;
    }

    private String safeString(String value) {
        return value == null ? "" : value;
    }

    /** 单笔勾稽结论。三个金额腿里能取到几个就记几个，取不到的留 null 由报告如实呈现。 */
    private record ReconcileOutcome(String verdict, BigDecimal walletAmount, BigDecimal orderAmount, String detail) {
    }
}
