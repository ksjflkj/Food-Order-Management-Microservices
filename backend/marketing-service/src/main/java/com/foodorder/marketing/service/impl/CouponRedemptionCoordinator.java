package com.foodorder.marketing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.marketing.entity.Coupon;
import com.foodorder.marketing.entity.CouponOrderOperation;
import com.foodorder.marketing.entity.CouponUser;
import com.foodorder.marketing.mapper.CouponMapper;
import com.foodorder.marketing.mapper.CouponOrderOperationMapper;
import com.foodorder.marketing.mapper.CouponUserMapper;
import com.foodorder.marketing.vo.PromotionSnapshotVO;
import com.foodorder.marketing.dto.CouponSnapshotUseDTO;
import com.foodorder.marketing.entity.CouponRedemptionSnapshot;
import com.foodorder.marketing.mapper.CouponRedemptionSnapshotMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Objects;

/** 核销与退回共用订单栅栏；事务仍由 CouponServiceImpl 的公开入口开启，避免改变代理边界。 */
final class CouponRedemptionCoordinator {
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String COUPON_USER_STATUS_UNUSED = "UNUSED";
    private static final String COUPON_USER_STATUS_USED = "USED";
    private static final String OPERATION_PENDING = "PENDING";
    private static final String OPERATION_USED = "USED";
    private static final String OPERATION_CANCELLED = "CANCELLED";
    private static final String COUPON_TYPE_DISCOUNT = "DISCOUNT";
    private static final int MONEY_SCALE = 2;

    private final CouponMapper couponMapper;
    private final CouponUserMapper couponUserMapper;
    private final CouponOrderOperationMapper couponOrderOperationMapper;
    private final CouponRedemptionSnapshotMapper snapshotMapper;

    CouponRedemptionCoordinator(
            CouponMapper couponMapper,
            CouponUserMapper couponUserMapper,
            CouponOrderOperationMapper couponOrderOperationMapper
    ) {
        this(couponMapper, couponUserMapper, couponOrderOperationMapper, null);
    }

    CouponRedemptionCoordinator(CouponMapper couponMapper, CouponUserMapper couponUserMapper,
                                CouponOrderOperationMapper couponOrderOperationMapper, CouponRedemptionSnapshotMapper snapshotMapper) {
        this.couponMapper = couponMapper;
        this.couponUserMapper = couponUserMapper;
        this.couponOrderOperationMapper = couponOrderOperationMapper;
        this.snapshotMapper = snapshotMapper;
    }

    BigDecimal useCoupon(Long userId, Long couponId, Long orderId, BigDecimal orderAmount, Long merchantId) {
        BigDecimal amount = normalizeOrderAmount(orderAmount);
        CouponOrderOperation operation = lockOrderOperation(userId, orderId);
        if (OPERATION_CANCELLED.equals(operation.getStatus())) {
            throw new BusinessException(409, "订单已取消，不能核销优惠券");
        }
        if (OPERATION_USED.equals(operation.getStatus())) {
            requireSameUsage(operation, couponId, amount, merchantId);
            return operation.getDiscountAmount();
        }
        if (!OPERATION_PENDING.equals(operation.getStatus())) {
            throw new BusinessException(409, "订单优惠券状态异常");
        }
        // 旧版没有结果快照：不能改用另一张 UNUSED 券，也不能拿已变更的模板重算原优惠。
        CouponUser legacyUse = couponUserMapper.selectOne(new LambdaQueryWrapper<CouponUser>()
                .eq(CouponUser::getUserId, userId)
                .eq(CouponUser::getOrderId, orderId)
                .eq(CouponUser::getStatus, COUPON_USER_STATUS_USED)
                .last("LIMIT 1 FOR UPDATE"));
        if (legacyUse != null) {
            throw new BusinessException(409, "该订单已核销优惠券，请核对原优惠金额");
        }
        CouponUsage usage = requireUsableCoupon(userId, couponId, amount, merchantId, true);
        // 条件更新（CAS on status=UNUSED），并发下同一张券只会有一个请求核销成功。
        if (couponUserMapper.consume(usage.couponUser().getId(), orderId, LocalDateTime.now()) <= 0) {
            throw new BusinessException("优惠券不可用");
        }
        operation.setCouponId(couponId);
        operation.setCouponUserId(usage.couponUser().getId());
        operation.setMerchantId(merchantId);
        operation.setOrderAmount(amount);
        operation.setDiscountAmount(usage.discount());
        if (couponOrderOperationMapper.completeUse(operation) <= 0) {
            throw new BusinessException("优惠券核销结果保存失败");
        }
        return usage.discount();
    }

    BigDecimal previewCoupon(Long userId, Long couponId, BigDecimal orderAmount, Long merchantId) {
        return requireUsableCoupon(userId, couponId, orderAmount, merchantId, false).discount();
    }

    PromotionSnapshotVO previewCouponSnapshot(Long userId, Long couponId, BigDecimal orderAmount, Long merchantId) {
        return toSnapshot(requireUsableCoupon(userId, couponId, normalizeOrderAmount(orderAmount), merchantId, false));
    }

    PromotionSnapshotVO useCouponSnapshot(CouponSnapshotUseDTO dto) {
        if (snapshotMapper == null) { throw new BusinessException(503, "优惠核销快照未配置"); }
        if (dto == null || dto.userId() == null || dto.couponId() == null || dto.orderId() == null
                || dto.merchantId() == null || dto.orderAmount() == null || dto.discountBudget() == null
                || dto.userId() <= 0 || dto.couponId() <= 0 || dto.orderId() <= 0 || dto.merchantId() <= 0
                || dto.expectedRuleDigest() == null || !dto.expectedRuleDigest().matches("[a-f0-9]{64}")) {
            throw new BusinessException("优惠核销快照参数无效");
        }
        BigDecimal amount = normalizeOrderAmount(dto.orderAmount());
        BigDecimal budget = normalizeOrderAmount(dto.discountBudget());
        if (budget.compareTo(amount) > 0) { throw new BusinessException("优惠券预算不能超过商品金额"); }
        CouponOrderOperation operation = lockOrderOperation(dto.userId(), dto.orderId());
        if (OPERATION_CANCELLED.equals(operation.getStatus())) {
            throw new BusinessException(409, "订单已取消，不能核销优惠券");
        }
        if (OPERATION_USED.equals(operation.getStatus())) {
            requireSameUsage(operation, dto.couponId(), amount, dto.merchantId());
            CouponRedemptionSnapshot stored = snapshotMapper.selectById(dto.orderId());
            if (stored == null || !Objects.equals(stored.getRuleDigest(), dto.expectedRuleDigest())
                    || stored.getDiscountBudget().compareTo(budget) != 0) {
                throw new BusinessException(409, "订单已用于其他优惠券快照参数");
            }
            return PromotionVoMapper.INSTANCE.toSnapshot(stored);
        }
        if (!OPERATION_PENDING.equals(operation.getStatus())) { throw new BusinessException(409, "订单优惠券状态异常"); }
        CouponUser legacyUse = couponUserMapper.selectOne(new LambdaQueryWrapper<CouponUser>()
                .eq(CouponUser::getUserId, dto.userId()).eq(CouponUser::getOrderId, dto.orderId())
                .eq(CouponUser::getStatus, COUPON_USER_STATUS_USED).last("LIMIT 1 FOR UPDATE"));
        if (legacyUse != null) { throw new BusinessException(409, "该订单已核销优惠券，请核对原优惠金额"); }
        CouponUsage usage = requireUsableCoupon(dto.userId(), dto.couponId(), amount, dto.merchantId(), true);
        PromotionSnapshotVO current = toSnapshot(usage);
        if (!Objects.equals(current.ruleDigest(), dto.expectedRuleDigest())) {
            throw new BusinessException(409, "优惠券规则或资格已变化，请重新报价");
        }
        // 保持按原商品额算券资格和原始优惠；实际承担额仅截取活动优惠后的剩余预算。
        BigDecimal applied = current.discountAmount().min(budget);
        if (couponUserMapper.consume(usage.couponUser().getId(), dto.orderId(), LocalDateTime.now()) <= 0) {
            throw new BusinessException(409, "优惠券资格已变化，请重新报价");
        }
        operation.setCouponId(dto.couponId());
        operation.setCouponUserId(usage.couponUser().getId());
        operation.setMerchantId(dto.merchantId());
        operation.setOrderAmount(amount);
        operation.setDiscountAmount(applied);
        if (couponOrderOperationMapper.completeUse(operation) <= 0) { throw new BusinessException("优惠券核销结果保存失败"); }
        CouponRedemptionSnapshot stored = new CouponRedemptionSnapshot();
        stored.setOrderId(dto.orderId());
        stored.setUserId(dto.userId());
        stored.setCouponId(dto.couponId());
        stored.setPromotionMerchantId(current.merchantId());
        stored.setBearer(current.bearer());
        stored.setSourceDiscount(current.discountAmount());
        stored.setAppliedDiscount(applied);
        stored.setDiscountBudget(budget);
        stored.setRuleDigest(current.ruleDigest());
        stored.setRuleSnapshot(current.ruleSnapshot());
        if (snapshotMapper.insert(stored) <= 0) { throw new BusinessException("优惠券核销快照保存失败"); }
        return PromotionVoMapper.INSTANCE.toSnapshot(stored);
    }

    private PromotionSnapshotVO toSnapshot(CouponUsage usage) {
        Coupon coupon = usage.coupon();
        if (usage.discount().signum() < 0 || usage.discount().stripTrailingZeros().scale() > MONEY_SCALE) {
            throw new BusinessException(409, "优惠券规则金额无效，请重新配置");
        }
        return PromotionSnapshotFactory.create("COUPON", coupon.getId(), coupon.getMerchantId(), usage.discount(),
                usage.couponUser().getId(), coupon.getType(), PromotionSnapshotFactory.money(coupon.getValue()),
                PromotionSnapshotFactory.money(coupon.getMinAmount()), String.valueOf(coupon.getStartTime()),
                String.valueOf(coupon.getEndTime()), coupon.getStatus());
    }

    void restoreCoupon(Long userId, Long orderId) {
        CouponOrderOperation operation = lockOrderOperation(userId, orderId);
        if (OPERATION_CANCELLED.equals(operation.getStatus())) {
            return;
        }
        // 回退与取消记录同事务提交；即使没有 USED 行，也必须留下终态阻止迟到核销。
        // SQL 仍绑定原用户和原订单，不会释放被其他订单重新使用的券。
        couponUserMapper.releaseForOrder(userId, orderId);
        if (couponOrderOperationMapper.cancel(orderId, userId) <= 0) {
            throw new BusinessException("优惠券取消结果保存失败");
        }
    }

    private CouponOrderOperation lockOrderOperation(Long userId, Long orderId) {
        if (userId == null || orderId == null) {
            throw new BusinessException("用户和订单不能为空");
        }
        couponOrderOperationMapper.ensureExists(orderId, userId);
        CouponOrderOperation operation = couponOrderOperationMapper.selectByOrderIdForUpdate(orderId);
        if (operation == null) {
            throw new BusinessException("优惠券操作记录不存在");
        }
        if (!Objects.equals(operation.getUserId(), userId)) {
            throw new BusinessException(403, "无权操作该订单的优惠券");
        }
        return operation;
    }

    private void requireSameUsage(CouponOrderOperation operation, Long couponId, BigDecimal amount, Long merchantId) {
        if (!Objects.equals(operation.getCouponId(), couponId)
                || !Objects.equals(operation.getMerchantId(), merchantId)
                || operation.getOrderAmount() == null || operation.getOrderAmount().compareTo(amount) != 0
                || operation.getDiscountAmount() == null) {
            throw new BusinessException(409, "订单已用于其他优惠券核销参数");
        }
    }

    private BigDecimal normalizeOrderAmount(BigDecimal orderAmount) {
        BigDecimal amount = orderAmount == null ? BigDecimal.ZERO : orderAmount;
        if (amount.signum() < 0 || amount.compareTo(new BigDecimal("99999999.99")) > 0) {
            throw new BusinessException("订单金额超出允许范围");
        }
        try {
            return amount.setScale(MONEY_SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new BusinessException("订单金额最多保留2位小数");
        }
    }

    private CouponUsage requireUsableCoupon(
            Long userId,
            Long couponId,
            BigDecimal orderAmount,
            Long merchantId,
            boolean lockTemplate
    ) {
        // eachLimit>1 时用户可持有多张同一 couponId，用 list+limit 1 取一张，避免 selectOne 命中多行抛 TooManyResults。
        CouponUser couponUser = couponUserMapper.selectList(new LambdaQueryWrapper<CouponUser>()
                        .eq(CouponUser::getUserId, userId)
                        .eq(CouponUser::getCouponId, couponId)
                        .eq(CouponUser::getStatus, COUPON_USER_STATUS_UNUSED)
                        .orderByAsc(CouponUser::getId)
                        .last("LIMIT 1"))
                .stream()
                .findFirst()
                .orElse(null);
        if (couponUser == null) {
            throw new BusinessException("优惠券不可用");
        }

        Coupon coupon = lockTemplate ? couponMapper.selectByIdForUpdate(couponId) : couponMapper.selectById(couponId);
        if (coupon == null) {
            throw new BusinessException("优惠券不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        if (!STATUS_ACTIVE.equals(coupon.getStatus())) {
            throw new BusinessException("优惠券已禁用");
        }
        if (now.isBefore(coupon.getStartTime()) || now.isAfter(coupon.getEndTime())) {
            throw new BusinessException("优惠券不在有效期内");
        }
        if (coupon.getMerchantId() != null && !coupon.getMerchantId().equals(merchantId)) {
            throw new BusinessException("该优惠券仅限指定商家使用");
        }
        BigDecimal amount = orderAmount == null ? BigDecimal.ZERO : orderAmount;
        if (amount.compareTo(coupon.getMinAmount() == null ? BigDecimal.ZERO : coupon.getMinAmount()) < 0) {
            throw new BusinessException("订单金额未达到优惠券使用条件");
        }
        return new CouponUsage(couponUser, coupon, calculateDiscount(coupon, amount).min(amount));
    }

    private record CouponUsage(CouponUser couponUser, Coupon coupon, BigDecimal discount) {
    }

    /**
     * 折扣券优惠额必须显式收敛到「分」。
     *
     * <p>10.10 元用 8.5 折的精确优惠为 1.515，若优惠与实付分别落库舍入，会多出一分钱。
     * 取 DOWN 而非 HALF_UP：优惠额只截断不进位，平台不会因为舍入多让利，
     * 且 amount 与 discount 都是两位小数后，amount - discount 天然也是两位小数。
     */
    private BigDecimal calculateDiscount(Coupon coupon, BigDecimal amount) {
        if (coupon.getValue() == null) {
            return BigDecimal.ZERO;
        }
        if (COUPON_TYPE_DISCOUNT.equals(coupon.getType())) {
            return amount.multiply(BigDecimal.valueOf(100).subtract(coupon.getValue()))
                    .divide(BigDecimal.valueOf(100), MONEY_SCALE, RoundingMode.DOWN);
        }
        return coupon.getValue();
    }
}
