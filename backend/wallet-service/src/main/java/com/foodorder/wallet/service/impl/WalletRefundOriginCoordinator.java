package com.foodorder.wallet.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.wallet.dto.WalletRefundDTO;
import com.foodorder.wallet.entity.WalletRefundOrigin;
import com.foodorder.wallet.entity.WalletTransaction;
import com.foodorder.wallet.mapper.WalletRefundOriginMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/** 在钱包账户锁内检查原扣款并绑定退款，资金与关联必须同事务提交。 */
@Service
public class WalletRefundOriginCoordinator {
    private final WalletRefundOriginMapper mapper;
    private final boolean enabled;

    public WalletRefundOriginCoordinator(WalletRefundOriginMapper mapper,
            @Value("${foodorder.wallet.refund-origin-enabled:false}") boolean enabled) {
        this.mapper = mapper;
        this.enabled = enabled;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public WalletRefundOriginCoordinator(WalletRefundOriginMapper mapper,
            com.foodorder.wallet.config.WalletRefundOriginCapabilities capabilities) {
        this(mapper,capabilities.ready());
    }

    boolean usesOrigin(WalletRefundDTO dto) {
        if (dto.getProtocolVersion() != null && !Objects.equals(dto.getProtocolVersion(), 2)) {
            throw new BusinessException("钱包退款协议版本不支持");
        }
        if (Objects.equals(dto.getProtocolVersion(), 2) && !enabled) {
            throw new BusinessException("钱包原扣款退款协议未启用");
        }
        boolean uses = enabled && (dto.getOriginalPayRequestNo() != null || dto.getProtocolVersion() != null);
        if (uses && (dto.getOriginalPayRequestNo() == null || dto.getOriginalPayRequestNo().isBlank())) {
            throw new BusinessException("原扣款请求号不能为空");
        }
        return uses;
    }

    void validateReplay(WalletRefundDTO dto, WalletTransaction existing) {
        if (!usesOrigin(dto)) return;
        WalletRefundOrigin origin = mapper.selectById(existing.getId());
        if (origin != null && Objects.equals(origin.getOriginalPayRequestNo(), dto.getOriginalPayRequestNo())) return;
        // 旧冲正键直接含尝试号，才允许按其原始键确认；普通旧退款不猜测关联。
        if (origin == null && existing.getRequestNo().equals(legacyReversal(dto.getOriginalPayRequestNo()))) return;
        throw new BusinessException("退款请求与原扣款关联不一致，需核查历史流水");
    }

    WalletTransaction requireCapacity(WalletRefundDTO dto, BigDecimal amount) {
        WalletTransaction original = mapper.lockOriginal(dto.getOriginalPayRequestNo());
        if (original == null || !"PAY".equals(original.getType())
                || !Objects.equals(original.getUserId(), dto.getUserId())
                || !Objects.equals(original.getBizNo(), dto.getBizNo())) {
            throw new BusinessException("原扣款身份不匹配");
        }
        if (mapper.countAmbiguousLegacyRefunds(dto.getUserId(), dto.getBizNo()) > 0) {
            throw new BusinessException("历史退款的支付尝试未确认，需核查后退款");
        }
        BigDecimal refunded = mapper.refunded(dto.getUserId(), original.getId(), legacyReversal(dto.getOriginalPayRequestNo()));
        if (refunded.add(amount).compareTo(original.getAmount()) > 0) {
            throw new BusinessException("退款累计金额超过原扣款金额");
        }
        return original;
    }

    void bind(WalletTransaction refund, WalletTransaction original) {
        WalletRefundOrigin origin = new WalletRefundOrigin();
        origin.setRefundTransactionId(refund.getId());
        origin.setOriginalPayTransactionId(original.getId());
        origin.setOriginalPayRequestNo(original.getRequestNo());
        origin.setCreateTime(LocalDateTime.now());
        mapper.insert(origin);
    }

    private String legacyReversal(String payRequestNo) {
        if (!payRequestNo.matches("WALLET_PAY_ORDER_[0-9]+_ATTEMPT_[0-9]+")) {
            throw new BusinessException("原扣款请求号格式不匹配");
        }
        return payRequestNo.replace("WALLET_PAY_ORDER_", "WALLET_REVERSAL_ORDER_");
    }
}
