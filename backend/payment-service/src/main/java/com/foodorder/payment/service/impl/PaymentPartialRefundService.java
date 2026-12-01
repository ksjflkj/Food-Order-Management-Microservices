package com.foodorder.payment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.payment.client.OrderInternalClient;
import com.foodorder.payment.client.WalletInternalClient;
import com.foodorder.payment.client.dto.AfterSaleRefundCallbackDTO;
import com.foodorder.payment.client.dto.WalletRefundRequestDTO;
import com.foodorder.payment.client.dto.WalletTransactionDTO;
import com.foodorder.payment.dto.PaymentPartialRefundDTO;
import com.foodorder.payment.entity.PaymentOrder;
import com.foodorder.payment.entity.PaymentRefund;
import com.foodorder.payment.entity.PaymentRefundBudget;
import com.foodorder.payment.entity.PaymentRefundProtocol;
import com.foodorder.payment.mapper.PaymentOrderMapper;
import com.foodorder.payment.mapper.PaymentRefundBudgetMapper;
import com.foodorder.payment.mapper.PaymentRefundMapper;
import com.foodorder.payment.mapper.PaymentRefundProtocolMapper;
import com.foodorder.payment.vo.PaymentRefundVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

/** V2 单笔退款：原扣款预算、钱包事实、单笔通知分别恢复，UNKNOWN 永不释放金额。 */
@Service
@Slf4j
public class PaymentPartialRefundService {
    private final PaymentOrderMapper payments;
    private final PaymentRefundMapper refunds;
    private final PaymentRefundBudgetMapper budgets;
    private final PaymentRefundProtocolMapper protocols;
    private final WalletInternalClient wallet;
    private final OrderInternalClient orders;
    private final TransactionTemplate transactions;
    private final boolean enabled;
    private final boolean mockEnabled;

    public PaymentPartialRefundService(
            PaymentOrderMapper payments,
            PaymentRefundMapper refunds,
            PaymentRefundBudgetMapper budgets,
            PaymentRefundProtocolMapper protocols,
            WalletInternalClient wallet,
            OrderInternalClient orders,
            TransactionTemplate transactions,
            @Value("${foodorder.payment.refund-v2-enabled:false}") boolean enabled,
            @Value("${foodorder.payment.mock-enabled:false}") boolean mockEnabled) {
        this.payments = payments;
        this.refunds = refunds;
        this.budgets = budgets;
        this.protocols = protocols;
        this.wallet = wallet;
        this.orders = orders;
        this.transactions = transactions;
        this.enabled = enabled;
        this.mockEnabled = mockEnabled;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PaymentPartialRefundService(
            PaymentOrderMapper payments,
            PaymentRefundMapper refunds,
            PaymentRefundBudgetMapper budgets,
            PaymentRefundProtocolMapper protocols,
            WalletInternalClient wallet,
            OrderInternalClient orders,
            TransactionTemplate transactions,
            com.foodorder.payment.config.RefundProtocolCapabilities capabilities,
            @Value("${foodorder.payment.mock-enabled:false}") boolean mockEnabled) {
        this(
                payments,
                refunds,
                budgets,
                protocols,
                wallet,
                orders,
                transactions,
                capabilities.ready(),
                mockEnabled);
    }

    public PaymentRefundVO refund(Long userId, PaymentPartialRefundDTO dto) {
        requireEnabled();
        validate(userId, dto);
        String digest = digest(userId, dto);
        PaymentRefundProtocol existing = findProtocol(dto.getRequestNo());
        if (existing != null) {
            ensureDigest(existing, digest);
            process(existing);
            return view(existing.getRefundId());
        }
        // 查询原扣款在本地事务外；进入事务后再次校验当前支付尝试，防止查询期间重开。
        PaymentOrder payment =
                payments.selectOne(
                        new LambdaQueryWrapper<PaymentOrder>()
                                .eq(PaymentOrder::getOrderId, dto.getOrderId()));
        ensurePayment(payment, userId, dto);
        String originalRequestNo =
                "WALLET_PAY_ORDER_" + dto.getOrderId() + "_ATTEMPT_" + dto.getPayAttempt();
        String originalBizNo = "ORDER_" + dto.getOrderId();
        if ("BALANCE".equals(payment.getChannel())) {
            WalletTransactionDTO debit = walletTransaction(originalRequestNo);
            if (debit == null
                    || !"PAY".equals(debit.getType())
                    || !Objects.equals(userId, debit.getUserId())
                    || !Objects.equals(originalBizNo, debit.getBizNo())
                    || !Objects.equals(originalRequestNo, debit.getRequestNo())
                    || debit.getAmount() == null
                    || debit.getAmount().compareTo(payment.getAmount()) != 0
                    || debit.getTransactionNo() == null
                    || debit.getTransactionNo().isBlank()) {
                throw new BusinessException(503, "原扣款证据不一致，需人工核查", OutcomeStatus.UNKNOWN);
            }
        } else if (!"MOCK".equals(payment.getChannel()) || !mockEnabled) {
            throw new BusinessException("该渠道不支持独立售后退款");
        }
        PaymentRefundProtocol protocol;
        try {
            protocol =
                    transactions.execute(
                            status ->
                                    reserve(userId, dto, digest, originalRequestNo, originalBizNo));
        } catch (DuplicateKeyException conflict) {
            protocol = findProtocol(dto.getRequestNo());
            if (protocol == null) throw new BusinessException("售后已使用其他退款请求号");
            ensureDigest(protocol, digest);
        }
        process(protocol);
        return view(protocol.getRefundId());
    }

    public PaymentRefundVO query(Long userId, String requestNo) {
        requireEnabled();
        PaymentRefundProtocol protocol = findProtocol(requestNo);
        if (protocol == null) return null;
        PaymentRefund refund = refunds.selectById(protocol.getRefundId());
        if (refund == null || !Objects.equals(refund.getUserId(), userId)) {
            throw new BusinessException("无权查询该退款");
        }
        return view(protocol.getRefundId());
    }

    public com.foodorder.payment.vo.PaymentRefundSourceVO source(Long userId, Long orderId) {
        requireEnabled();
        PaymentOrder payment =
                payments.selectOne(
                        new LambdaQueryWrapper<PaymentOrder>()
                                .eq(PaymentOrder::getOrderId, orderId));
        if (payment == null
                || !Objects.equals(userId, payment.getUserId())
                || !("PAID".equals(payment.getStatus())
                        || "REFUNDED".equals(payment.getStatus()))) {
            throw new BusinessException("原成功支付不存在或无权查询");
        }
        var result = PaymentVoMapper.INSTANCE.toRefundSourceVO(payment);
        if (result.getPayAttempt() == null) result.setPayAttempt(1);
        return result;
    }

    public int recover(int batchSize) {
        if (!enabled) return 0;
        int count = 0;
        for (PaymentRefundProtocol protocol :
                protocols.due(Math.min(500, Math.max(1, batchSize)), LocalDateTime.now())) {
            try {
                process(protocol);
                count++;
            } catch (RuntimeException failure) {
                log.warn(
                        "V2退款恢复暂未完成：refundId={}, type={}",
                        protocol.getRefundId(),
                        failure.getClass().getSimpleName());
            }
        }
        return count;
    }

    private PaymentRefundProtocol reserve(
            Long userId,
            PaymentPartialRefundDTO dto,
            String digest,
            String originalRequestNo,
            String originalBizNo) {
        PaymentOrder payment = lockPayment(dto.getOrderId());
        ensurePayment(payment, userId, dto);
        PaymentRefundBudget budget = budgets.lockAttempt(dto.getOrderId(), dto.getPayAttempt());
        if (budget == null) {
            budget = new PaymentRefundBudget();
            budget.setOrderId(dto.getOrderId());
            budget.setPayNo(dto.getPayNo());
            budget.setPayAttempt(dto.getPayAttempt());
            budget.setUserId(userId);
            budget.setPaidCents(cents(payment.getAmount()));
            budget.setRefundedCents(0L);
            budget.setReservedCents(0L);
            budget.setOriginalPayRequestNo(originalRequestNo);
            budget.setOriginalBizNo(originalBizNo);
            budget.setCreateTime(LocalDateTime.now());
            budget.setUpdateTime(LocalDateTime.now());
            budgets.insert(budget);
        }
        if (!Objects.equals(budget.getPayNo(), dto.getPayNo())
                || !Objects.equals(budget.getUserId(), userId)
                || budget.getPaidCents() != cents(payment.getAmount())) {
            throw new BusinessException("退款预算与原支付不一致");
        }
        PaymentRefundProtocol existing = protocols.lockByRequestNo(dto.getRequestNo());
        if (existing != null) {
            ensureDigest(existing, digest);
            return existing;
        }
        // 历史记录没有可确认的尝试关联，不以当前尝试回填后继续退钱。
        if (refunds.selectCount(
                        new LambdaQueryWrapper<PaymentRefund>()
                                .eq(PaymentRefund::getOrderId, dto.getOrderId())
                                .apply("(request_no IS NULL OR LEFT(request_no,5) <> 'ASV2_')"))
                > 0) {
            throw new BusinessException("历史整单退款尚需核实，不可直接转为多笔退款");
        }
        long amount = cents(dto.getAmount());
        if (amount
                > budget.getPaidCents() - budget.getRefundedCents() - budget.getReservedCents()) {
            throw new BusinessException("退款金额超过原支付剩余额度");
        }
        budgets.update(
                null,
                new UpdateWrapper<PaymentRefundBudget>()
                        .set("reserved_cents", budget.getReservedCents() + amount)
                        .set("update_time", LocalDateTime.now())
                        .eq("id", budget.getId()));
        PaymentRefund refund = new PaymentRefund();
        refund.setRefundNo("REFV2_" + UUID.randomUUID().toString().replace("-", ""));
        refund.setPayNo(dto.getPayNo());
        refund.setOrderId(dto.getOrderId());
        refund.setUserId(userId);
        refund.setAmount(money(amount));
        refund.setChannel(payment.getChannel());
        refund.setStatus("REFUNDING");
        refund.setRequestNo(dto.getRequestNo());
        refund.setReason(dto.getReason());
        // 旧通知和扫描只处理旧空间，V2 的恢复事实保存在 protocol 表。
        refund.setNotifyStatus("V2_PENDING");
        refund.setRetryCount(0);
        refund.setCreateTime(LocalDateTime.now());
        refund.setUpdateTime(LocalDateTime.now());
        refunds.insert(refund);
        PaymentRefundProtocol protocol = new PaymentRefundProtocol();
        protocol.setRefundId(refund.getId());
        protocol.setBudgetId(budget.getId());
        protocol.setAfterSaleNo(dto.getAfterSaleNo());
        protocol.setRequestNo(dto.getRequestNo());
        protocol.setRequestDigest(digest);
        protocol.setAmountCents(amount);
        protocol.setStatus("REFUNDING");
        protocol.setNotifyStatus("PENDING");
        protocol.setRetryCount(0);
        protocol.setCreateTime(LocalDateTime.now());
        protocol.setUpdateTime(LocalDateTime.now());
        protocols.insert(protocol);
        return protocol;
    }

    private void process(PaymentRefundProtocol candidate) {
        String token = UUID.randomUUID().toString();
        PaymentRefundProtocol claimed =
                transactions.execute(
                        status -> {
                            lockPaymentAndBudget(candidate);
                            PaymentRefundProtocol latest =
                                    protocols.lockById(candidate.getRefundId());
                            LocalDateTime now = LocalDateTime.now();
                            if (latest == null
                                    || "MANUAL_REVIEW".equals(latest.getStatus())
                                    || ("REFUNDED".equals(latest.getStatus())
                                            && "SUCCESS".equals(latest.getNotifyStatus()))
                                    || (latest.getClaimUntil() != null
                                            && !latest.getClaimUntil().isBefore(now))) return null;
                            protocols.update(
                                    null,
                                    new UpdateWrapper<PaymentRefundProtocol>()
                                            .set("claim_token", token)
                                            .set("claim_until", now.plusMinutes(10))
                                            .set("update_time", now)
                                            .eq("refund_id", latest.getRefundId()));
                            latest.setClaimToken(token);
                            return latest;
                        });
        if (claimed == null) return;
        PaymentRefundBudget budget = budgets.selectById(claimed.getBudgetId());
        PaymentRefund refund = refunds.selectById(claimed.getRefundId());
        if (!"REFUNDED".equals(claimed.getStatus())) {
            try {
                String thirdRefundNo;
                if ("MOCK".equals(refund.getChannel()) && mockEnabled) {
                    thirdRefundNo = "MOCK-" + refund.getRefundNo();
                } else if ("BALANCE".equals(refund.getChannel())) {
                    String requestNo = walletRequestNo(refund);
                    WalletTransactionDTO evidence = walletTransaction(requestNo);
                    if (evidence == null) evidence = refundWallet(refund, budget);
                    if (!matches(refund, budget, evidence)) {
                        failClaim(claimed, token, true, "WALLET_EVIDENCE_MISMATCH");
                        return;
                    }
                    thirdRefundNo = evidence.getTransactionNo();
                } else {
                    failClaim(claimed, token, true, "UNSUPPORTED_CHANNEL");
                    return;
                }
                if (!complete(claimed, token, thirdRefundNo)) return;
            } catch (RuntimeException failure) {
                // 钱包可能先入账后断网，本次不释放预算；下一次先查原请求，禁止换号。
                failClaim(claimed, token, false, "WALLET_RESULT_UNKNOWN");
                return;
            }
        }
        notifyOne(claimed, refund, budget, token);
    }

    private boolean complete(PaymentRefundProtocol claimed, String token, String thirdRefundNo) {
        return Boolean.TRUE.equals(
                transactions.execute(
                        status -> {
                            PaymentRefundBudget budget = lockPaymentAndBudget(claimed);
                            PaymentRefundProtocol latest =
                                    protocols.lockById(claimed.getRefundId());
                            if (!Objects.equals(token, latest.getClaimToken())) return false;
                            if (!"REFUNDED".equals(latest.getStatus())) {
                                long total = budget.getRefundedCents() + latest.getAmountCents();
                                budgets.update(
                                        null,
                                        new UpdateWrapper<PaymentRefundBudget>()
                                                .set(
                                                        "reserved_cents",
                                                        budget.getReservedCents()
                                                                - latest.getAmountCents())
                                                .set("refunded_cents", total)
                                                .set("update_time", LocalDateTime.now())
                                                .eq("id", budget.getId()));
                                refunds.update(
                                        null,
                                        new UpdateWrapper<PaymentRefund>()
                                                .set("status", "REFUNDED")
                                                .set("third_refund_no", thirdRefundNo)
                                                .set("refunded_time", LocalDateTime.now())
                                                .set("last_error", null)
                                                .set("update_time", LocalDateTime.now())
                                                .eq("id", latest.getRefundId()));
                                protocols.update(
                                        null,
                                        new UpdateWrapper<PaymentRefundProtocol>()
                                                .set("status", "REFUNDED")
                                                .set("last_error", null)
                                                .set("next_retry_time", null)
                                                .set("update_time", LocalDateTime.now())
                                                .eq("refund_id", latest.getRefundId()));
                                if (total == budget.getPaidCents()) {
                                    payments.update(
                                            null,
                                            new UpdateWrapper<PaymentOrder>()
                                                    .set("status", "REFUNDED")
                                                    .set("update_time", LocalDateTime.now())
                                                    .eq("order_id", budget.getOrderId())
                                                    .eq("pay_no", budget.getPayNo())
                                                    .eq("pay_attempt", budget.getPayAttempt())
                                                    .eq("status", "PAID"));
                                }
                            }
                            return true;
                        }));
    }

    private void notifyOne(
            PaymentRefundProtocol claimed,
            PaymentRefund refund,
            PaymentRefundBudget budget,
            String token) {
        boolean success = false;
        try {
            AfterSaleRefundCallbackDTO dto = new AfterSaleRefundCallbackDTO();
            dto.setAfterSaleNo(claimed.getAfterSaleNo());
            dto.setRefundNo(refund.getRefundNo());
            dto.setRequestNo(refund.getRequestNo());
            dto.setPayNo(budget.getPayNo());
            dto.setPayAttempt(budget.getPayAttempt());
            dto.setAmount(refund.getAmount());
            success =
                    successful(
                            orders.markAfterSaleRefunded(
                                    refund.getOrderId(), refund.getUserId(), dto));
        } catch (RuntimeException failure) {
            log.warn(
                    "V2退款已到账，通知待恢复：refundId={}, type={}",
                    refund.getId(),
                    failure.getClass().getSimpleName());
        }
        boolean notified = success;
        transactions.executeWithoutResult(
                status -> {
                    lockPaymentAndBudget(claimed);
                    protocols.update(
                            null,
                            new UpdateWrapper<PaymentRefundProtocol>()
                                    .set("notify_status", notified ? "SUCCESS" : "PENDING")
                                    .set("claim_token", null)
                                    .set("claim_until", null)
                                    .set(
                                            "next_retry_time",
                                            notified ? null : LocalDateTime.now().plusSeconds(10))
                                    .set("update_time", LocalDateTime.now())
                                    .eq("refund_id", claimed.getRefundId())
                                    .eq("claim_token", token)
                                    .eq("status", "REFUNDED"));
                });
    }

    private void failClaim(
            PaymentRefundProtocol claimed, String token, boolean manual, String safeError) {
        transactions.executeWithoutResult(
                status -> {
                    lockPaymentAndBudget(claimed);
                    PaymentRefundProtocol latest = protocols.lockById(claimed.getRefundId());
                    if (latest == null
                            || "REFUNDED".equals(latest.getStatus())
                            || !Objects.equals(token, latest.getClaimToken())) return;
                    int retries = latest.getRetryCount() + 1;
                    boolean park = manual || retries >= 5;
                    String state = park ? "MANUAL_REVIEW" : "UNKNOWN";
                    protocols.update(
                            null,
                            new UpdateWrapper<PaymentRefundProtocol>()
                                    .set("status", state)
                                    .set("retry_count", retries)
                                    .set("last_error", safeError)
                                    .set("claim_token", null)
                                    .set("claim_until", null)
                                    .set(
                                            "next_retry_time",
                                            park ? null : LocalDateTime.now().plusSeconds(10))
                                    .set("update_time", LocalDateTime.now())
                                    .eq("refund_id", latest.getRefundId()));
                    refunds.update(
                            null,
                            new UpdateWrapper<PaymentRefund>()
                                    .set("status", state)
                                    .set("retry_count", retries)
                                    .set("last_error", safeError)
                                    .set("update_time", LocalDateTime.now())
                                    .eq("id", latest.getRefundId())
                                    .ne("status", "REFUNDED"));
                });
    }

    private PaymentRefundBudget lockPaymentAndBudget(PaymentRefundProtocol protocol) {
        PaymentRefundBudget budget = budgets.selectById(protocol.getBudgetId());
        if (budget == null) throw new BusinessException("原退款预算不存在");
        lockPayment(budget.getOrderId());
        return budgets.lockById(budget.getId());
    }

    private PaymentOrder lockPayment(Long orderId) {
        return payments.selectOne(
                new LambdaQueryWrapper<PaymentOrder>()
                        .eq(PaymentOrder::getOrderId, orderId)
                        .last("FOR UPDATE"));
    }

    private WalletTransactionDTO refundWallet(PaymentRefund refund, PaymentRefundBudget budget) {
        WalletRefundRequestDTO dto = new WalletRefundRequestDTO();
        dto.setProtocolVersion(2);
        dto.setOriginalPayRequestNo(budget.getOriginalPayRequestNo());
        dto.setUserId(refund.getUserId());
        dto.setAmount(refund.getAmount());
        dto.setBizType("PAYMENT_REFUND");
        dto.setBizNo(budget.getOriginalBizNo());
        dto.setRequestNo(walletRequestNo(refund));
        dto.setRemark("独立售后退款");
        Result<WalletTransactionDTO> result = wallet.refund(dto);
        if (!successful(result) || result.getData() == null) {
            throw BusinessException.fromResult(result, "钱包退款结果确认中");
        }
        return result.getData();
    }

    private WalletTransactionDTO walletTransaction(String requestNo) {
        Result<WalletTransactionDTO> result = wallet.findTransaction(requestNo);
        if (!successful(result)) throw BusinessException.fromResult(result, "钱包原流水查询结果未知");
        return result.getData();
    }

    private boolean matches(
            PaymentRefund refund, PaymentRefundBudget budget, WalletTransactionDTO evidence) {
        return evidence != null
                && "REFUND".equals(evidence.getType())
                && Objects.equals(refund.getUserId(), evidence.getUserId())
                && evidence.getAmount() != null
                && evidence.getAmount().compareTo(refund.getAmount()) == 0
                && Objects.equals(budget.getOriginalBizNo(), evidence.getBizNo())
                && Objects.equals(walletRequestNo(refund), evidence.getRequestNo())
                && evidence.getTransactionNo() != null
                && !evidence.getTransactionNo().isBlank();
    }

    private String walletRequestNo(PaymentRefund refund) {
        return "WALLET_REFUND_V2_" + refund.getRefundNo();
    }

    private PaymentRefundProtocol findProtocol(String requestNo) {
        return protocols.selectOne(
                new LambdaQueryWrapper<PaymentRefundProtocol>()
                        .eq(PaymentRefundProtocol::getRequestNo, requestNo));
    }

    private PaymentRefundVO view(Long id) {
        return PaymentVoMapper.INSTANCE.toRefundVO(refunds.selectById(id));
    }

    private boolean successful(Result<?> result) {
        return result != null
                && result.getCode() == 200
                && (result.getOutcome() == null || result.getOutcome() == OutcomeStatus.SUCCESS);
    }

    private void requireEnabled() {
        if (!enabled) throw new BusinessException("独立售后退款协议未启用");
    }

    private void ensureDigest(PaymentRefundProtocol protocol, String digest) {
        if (!Objects.equals(protocol.getRequestDigest(), digest))
            throw new BusinessException("同一退款请求号的参数不能改变");
    }

    private void ensurePayment(PaymentOrder payment, Long userId, PaymentPartialRefundDTO dto) {
        if (payment == null
                || !"PAID".equals(payment.getStatus())
                || !Objects.equals(payment.getUserId(), userId)
                || !Objects.equals(payment.getPayNo(), dto.getPayNo())
                || (payment.getPayAttempt() == null ? 1 : payment.getPayAttempt())
                        != dto.getPayAttempt()) {
            throw new BusinessException("退款原支付身份或支付尝试不匹配");
        }
    }

    private void validate(Long userId, PaymentPartialRefundDTO dto) {
        if (userId == null
                || userId <= 0
                || dto == null
                || dto.getOrderId() == null
                || dto.getOrderId() <= 0
                || dto.getPayNo() == null
                || !dto.getPayNo().matches("[A-Za-z0-9_-]{1,64}")
                || dto.getPayAttempt() == null
                || dto.getPayAttempt() < 1
                || dto.getAfterSaleNo() == null
                || !dto.getAfterSaleNo().matches("[A-Za-z0-9_-]{1,64}")
                || dto.getRequestNo() == null
                || !dto.getRequestNo().matches("ASV2_[A-Za-z0-9_-]{1,95}")
                || (dto.getReason() != null && dto.getReason().length() > 255)
                || dto.getAmount() == null
                || cents(dto.getAmount()) <= 0) throw new BusinessException("退款参数不合法");
    }

    private long cents(BigDecimal amount) {
        try {
            return amount.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
        } catch (ArithmeticException invalid) {
            throw new BusinessException("退款金额必须精确到分");
        }
    }

    private BigDecimal money(long cents) {
        return BigDecimal.valueOf(cents, 2);
    }

    private String digest(Long userId, PaymentPartialRefundDTO dto) {
        try {
            String input =
                    userId
                            + "\n"
                            + dto.getOrderId()
                            + "\n"
                            + dto.getPayNo()
                            + "\n"
                            + dto.getPayAttempt()
                            + "\n"
                            + dto.getAfterSaleNo()
                            + "\n"
                            + dto.getRequestNo()
                            + "\n"
                            + cents(dto.getAmount())
                            + "\n"
                            + Objects.toString(dto.getReason(), "");
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
