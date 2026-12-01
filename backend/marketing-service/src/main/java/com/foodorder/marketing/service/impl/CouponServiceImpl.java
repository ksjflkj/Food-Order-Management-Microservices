package com.foodorder.marketing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.common.web.PageSupport;
import com.foodorder.marketing.client.MerchantInternalClient;
import com.foodorder.marketing.config.CouponLimitProperties;
import com.foodorder.marketing.client.dto.MerchantSummaryDTO;
import com.foodorder.marketing.dto.AdminCouponQueryDTO;
import com.foodorder.marketing.dto.CouponSaveDTO;
import com.foodorder.marketing.dto.UserCouponQueryDTO;
import com.foodorder.marketing.dto.CouponSnapshotUseDTO;
import com.foodorder.marketing.entity.Coupon;
import com.foodorder.marketing.entity.CouponUser;
import com.foodorder.marketing.mapper.ActivityMapper;
import com.foodorder.marketing.mapper.CouponMapper;
import com.foodorder.marketing.mapper.CouponUserMapper;
import com.foodorder.marketing.mapper.CouponOrderOperationMapper;
import com.foodorder.marketing.mapper.CouponRedemptionSnapshotMapper;
import com.foodorder.marketing.mapper.projection.CouponOwnedCount;
import com.foodorder.marketing.service.CouponService;
import com.foodorder.marketing.vo.CouponVO;
import com.foodorder.marketing.vo.MerchantPromotionSummaryVO;
import com.foodorder.marketing.vo.PromotionSnapshotVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Slf4j
public class CouponServiceImpl implements CouponService {
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_INACTIVE = "INACTIVE";
    private static final String COUPON_USER_STATUS_UNUSED = "UNUSED";
    private static final String SOURCE_NORMAL = "NORMAL";
    private static final String RUNTIME_NOT_STARTED = "NOT_STARTED";
    private static final String RUNTIME_RUNNING = "RUNNING";
    private static final String RUNTIME_ENDED = "ENDED";
    private static final String RUNTIME_DISABLED = "DISABLED";
    private static final String COUPON_TYPE_DISCOUNT = "DISCOUNT";
    private static final String COUPON_TYPE_REDUCE = "REDUCE";
    private static final String COUPON_TYPE_CASH = "CASH";
    private static final int RECEIVE_COUPON_INSERT_ATTEMPTS = 3;

    private final CouponMapper couponMapper;
    private final CouponUserMapper couponUserMapper;
    private final MerchantInternalClient merchantInternalClient;
    private final TransactionTemplate transactionTemplate;
    private final MerchantPromotionQuery promotionQuery;
    private final CouponRedemptionCoordinator redemptionCoordinator;
    private final CouponLimitProperties limits;

    public CouponServiceImpl(
            CouponMapper couponMapper,
            CouponUserMapper couponUserMapper,
            CouponOrderOperationMapper couponOrderOperationMapper,
            MerchantInternalClient merchantInternalClient,
            ActivityMapper activityMapper,
            TransactionTemplate transactionTemplate,
            ObjectMapper objectMapper
    ) {
        this(couponMapper, couponUserMapper, couponOrderOperationMapper, merchantInternalClient,
                activityMapper, transactionTemplate, objectMapper, null);
    }

    public CouponServiceImpl(CouponMapper couponMapper, CouponUserMapper couponUserMapper,
                             CouponOrderOperationMapper couponOrderOperationMapper, MerchantInternalClient merchantInternalClient,
                             ActivityMapper activityMapper, TransactionTemplate transactionTemplate, ObjectMapper objectMapper,
                             CouponRedemptionSnapshotMapper snapshotMapper) {
        this(couponMapper, couponUserMapper, couponOrderOperationMapper, merchantInternalClient,
                activityMapper, transactionTemplate, objectMapper, snapshotMapper, CouponLimitProperties.defaults());
    }

    @Autowired
    public CouponServiceImpl(CouponMapper couponMapper, CouponUserMapper couponUserMapper,
                             CouponOrderOperationMapper couponOrderOperationMapper, MerchantInternalClient merchantInternalClient,
                             ActivityMapper activityMapper, TransactionTemplate transactionTemplate, ObjectMapper objectMapper,
                             CouponRedemptionSnapshotMapper snapshotMapper, CouponLimitProperties limits) {
        this.couponMapper = couponMapper;
        this.couponUserMapper = couponUserMapper;
        this.merchantInternalClient = merchantInternalClient;
        this.transactionTemplate = transactionTemplate;
        this.limits = limits;
        this.promotionQuery = new MerchantPromotionQuery(couponMapper, activityMapper, objectMapper);
        this.redemptionCoordinator = new CouponRedemptionCoordinator(
                couponMapper, couponUserMapper, couponOrderOperationMapper, snapshotMapper);
    }

    @Override
    public void createCoupon(CouponSaveDTO dto) {
        requireCoupon(dto);

        Coupon coupon = new Coupon();
        coupon.setMerchantId(dto.getMerchantId());
        coupon.setName(dto.getName());
        coupon.setType(dto.getType());
        coupon.setValue(dto.getValue());
        coupon.setMinAmount(dto.getMinAmount() == null ? BigDecimal.ZERO : dto.getMinAmount());
        coupon.setStartTime(dto.getStartTime());
        coupon.setEndTime(dto.getEndTime());
        coupon.setTotalCount(dto.getTotalCount() == null ? 0 : dto.getTotalCount());
        coupon.setRemainCount(coupon.getTotalCount());
        coupon.setEachLimit(dto.getEachLimit() == null ? 1 : dto.getEachLimit());
        coupon.setSource(SOURCE_NORMAL);
        coupon.setStatus(STATUS_ACTIVE);
        couponMapper.insert(coupon);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateCoupon(Long id, CouponSaveDTO dto) {
        requireCoupon(dto);
        Coupon coupon = requireCouponForUpdate(id);

        updateCoupon(id, dto, coupon);
    }

    private void updateCoupon(Long id, CouponSaveDTO dto, Coupon coupon) {
        // 只 set 管理员实际编辑的展示/规则字段，显式排除 remain_count：
        // 活动进行中即便只改个名称，整行回写也会把读取时的旧 remain_count 写回，
        // 让期间已被领走的额度"复活" → 优惠券超发。
        couponMapper.update(null, new LambdaUpdateWrapper<Coupon>()
                .eq(Coupon::getId, id)
                .set(Coupon::getMerchantId, dto.getMerchantId())
                .set(Coupon::getName, dto.getName())
                .set(Coupon::getType, dto.getType())
                .set(Coupon::getValue, dto.getValue())
                .set(Coupon::getMinAmount, dto.getMinAmount() == null ? BigDecimal.ZERO : dto.getMinAmount())
                .set(Coupon::getStartTime, dto.getStartTime())
                .set(Coupon::getEndTime, dto.getEndTime())
                .set(Coupon::getEachLimit, dto.getEachLimit() == null ? 1 : dto.getEachLimit()));

        // 发放总量调整走增量原子 UPDATE：把「总量改为 N」转成 N-旧总量 的增量同步作用到 remain_count，
        // 这样并发领取不会被覆盖。
        if (dto.getTotalCount() != null) {
            int currentTotal = coupon.getTotalCount() == null ? 0 : coupon.getTotalCount();
            int remainDelta = dto.getTotalCount() - currentTotal;
            couponMapper.adjustTotalCount(id, dto.getTotalCount(), remainDelta);
        }
    }

    /**
     * 删除优惠券：只清理未使用的持有记录，已核销（USED）的一律保留。
     *
     * <p>原实现物理级联删除所有 coupon_user 行，代价是：用户已核销的券凭证消失 →
     * 订单退款时 restoreCoupon 找不到记录、退不回券；对账与客诉追溯也失去凭据。
     * 因此存在 USED 持有时不物理删除券，改为置 INACTIVE 软删：
     * 券从领取/使用入口消失（各处查询均带 status=ACTIVE 过滤），但历史链路完整。
     * coupon_user 上的外键也要求 coupon 行在其被引用期间必须存在。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteCoupon(Long id) {
        requireCouponForUpdate(id);
        deleteCouponData(id);
    }

    private void deleteCouponData(Long id) {
        couponUserMapper.delete(new LambdaQueryWrapper<CouponUser>()
                .eq(CouponUser::getCouponId, id)
                .eq(CouponUser::getStatus, COUPON_USER_STATUS_UNUSED));
        long usedCount = couponUserMapper.selectCount(new LambdaQueryWrapper<CouponUser>()
                .eq(CouponUser::getCouponId, id)
                .ne(CouponUser::getStatus, COUPON_USER_STATUS_UNUSED));
        if (usedCount > 0) {
            couponMapper.update(null, new LambdaUpdateWrapper<Coupon>()
                    .eq(Coupon::getId, id)
                    .set(Coupon::getStatus, STATUS_INACTIVE));
            return;
        }
        couponMapper.deleteById(id);
    }

    @Override
    public Page<CouponVO> pageMerchantCoupons(Long userId, AdminCouponQueryDTO dto) {
        AdminCouponQueryDTO safeDto = dto == null ? new AdminCouponQueryDTO() : dto;
        requireMerchantOwner(userId, safeDto.getMerchantId());
        return pageAdminCoupons(safeDto);
    }

    @Override
    public void createMerchantCoupon(Long userId, CouponSaveDTO dto) {
        requireCoupon(dto);
        requireMerchantOwner(userId, dto.getMerchantId());
        createCoupon(dto);
    }

    @Override
    public void updateMerchantCoupon(Long userId, Long id, CouponSaveDTO dto) {
        requireCoupon(dto);
        Coupon existing = requireCoupon(id);
        requireMerchantOwner(userId, existing.getMerchantId());
        if (!Objects.equals(existing.getMerchantId(), dto.getMerchantId())) {
            requireMerchantOwner(userId, dto.getMerchantId());
        }
        Long authorizedMerchantId = existing.getMerchantId();
        transactionTemplate.executeWithoutResult(status -> {
            Coupon current = requireCouponForUpdate(id);
            requireUnchangedMerchant(current, authorizedMerchantId);
            updateCoupon(id, dto, current);
        });
    }

    @Override
    public void deleteMerchantCoupon(Long userId, Long id) {
        Coupon existing = requireCoupon(id);
        requireMerchantOwner(userId, existing.getMerchantId());
        Long authorizedMerchantId = existing.getMerchantId();
        transactionTemplate.executeWithoutResult(status -> {
            Coupon current = requireCouponForUpdate(id);
            requireUnchangedMerchant(current, authorizedMerchantId);
            deleteCouponData(id);
        });
    }

    @Override
    public Page<CouponVO> pageAdminCoupons(AdminCouponQueryDTO dto) {
        Page<Coupon> page = new Page<>(PageSupport.current(dto.getCurrent()), PageSupport.size(dto.getSize()));
        LambdaQueryWrapper<Coupon> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Coupon::getSource, SOURCE_NORMAL);
        if (StringUtils.hasText(dto.getName())) {
            wrapper.like(Coupon::getName, dto.getName());
        }
        if (StringUtils.hasText(dto.getType())) {
            wrapper.eq(Coupon::getType, dto.getType());
        }
        if (dto.getMerchantId() != null) {
            wrapper.eq(Coupon::getMerchantId, dto.getMerchantId());
        }
        applyRuntimeStatusFilter(wrapper, dto.getRuntimeStatus());
        wrapper.orderByDesc(Coupon::getCreateTime);
        couponMapper.selectPage(page, wrapper);

        Map<Long, String> merchantNames = merchantNameMap(page.getRecords());
        Page<CouponVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(page.getRecords().stream()
                .map(coupon -> toCouponVO(coupon, 0L, coupon.getStatus(), merchantNames))
                .toList());
        return voPage;
    }

    @Override
    public Page<CouponVO> pageAvailableCoupons(Long userId, UserCouponQueryDTO dto) {
        LocalDateTime now = LocalDateTime.now();
        Page<Coupon> page = new Page<>(PageSupport.current(dto.getCurrent()), PageSupport.size(dto.getSize()));
        LambdaQueryWrapper<Coupon> wrapper = new LambdaQueryWrapper<Coupon>()
                .eq(Coupon::getStatus, STATUS_ACTIVE)
                .eq(Coupon::getSource, SOURCE_NORMAL)
                .le(Coupon::getStartTime, now)
                .ge(Coupon::getEndTime, now);
        if (Boolean.TRUE.equals(dto.getMerchantOnly()) && dto.getMerchantId() != null) {
            wrapper.eq(Coupon::getMerchantId, dto.getMerchantId());
        } else if (dto.getMerchantId() != null) {
            wrapper.and(condition -> condition.isNull(Coupon::getMerchantId)
                    .or()
                    .eq(Coupon::getMerchantId, dto.getMerchantId()));
        } else {
            wrapper.isNull(Coupon::getMerchantId);
        }
        wrapper.orderByDesc(Coupon::getCreateTime);
        couponMapper.selectPage(page, wrapper);

        List<Long> couponIds = page.getRecords().stream()
                .map(Coupon::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, Long> ownedCountMap = countOwnedCoupons(userId, couponIds);
        Map<Long, String> merchantNames = merchantNameMap(page.getRecords());
        Page<CouponVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(page.getRecords().stream()
                .map(coupon -> toCouponVO(coupon, ownedCountMap.getOrDefault(coupon.getId(), 0L), coupon.getStatus(), merchantNames))
                .toList());
        return voPage;
    }

    @Override
    public Map<Long, MerchantPromotionSummaryVO> summarizeMerchantPromotions(List<Long> merchantIds) {
        return promotionQuery.summarizeMerchantPromotions(merchantIds);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void receiveCoupon(Long userId, Long couponId) {
        Coupon coupon = requireCoupon(couponId);
        LocalDateTime now = LocalDateTime.now();

        if (!STATUS_ACTIVE.equals(coupon.getStatus())) {
            throw new BusinessException("优惠券已禁用");
        }
        if (!SOURCE_NORMAL.equals(coupon.getSource())) {
            throw new BusinessException("该优惠券需通过积分兑换获取");
        }
        if (now.isBefore(coupon.getStartTime()) || now.isAfter(coupon.getEndTime())) {
            throw new BusinessException("优惠券不在领取时间范围内");
        }
        if (coupon.getTotalCount() != null && coupon.getTotalCount() > 0
                && (coupon.getRemainCount() == null || coupon.getRemainCount() <= 0)) {
            throw new BusinessException("优惠券已领完");
        }

        int eachLimit = coupon.getEachLimit() == null ? 1 : coupon.getEachLimit();
        // 预检查仅用于友好提示，真正的每人限领约束由数据库唯一索引 uk_coupon_user_user_coupon_seq 保证。
        long ownedCount = couponUserMapper.selectCount(new LambdaQueryWrapper<CouponUser>()
                .eq(CouponUser::getUserId, userId)
                .eq(CouponUser::getCouponId, couponId));
        if (ownedCount >= eachLimit) {
            throw new BusinessException("已达到领取上限");
        }

        boolean limited = coupon.getTotalCount() != null && coupon.getTotalCount() > 0;
        if (limited && couponMapper.decreaseRemainCount(couponId) <= 0) {
            // 并发下剩余数量已被其它请求扣完，原子扣减失败即视为领完。
            throw new BusinessException("优惠券已领完");
        }

        long seq = ownedCount + 1;
        for (int attempt = 1; attempt <= RECEIVE_COUPON_INSERT_ATTEMPTS; attempt++) {
            CouponUser couponUser = new CouponUser();
            couponUser.setUserId(userId);
            couponUser.setCouponId(couponId);
            couponUser.setSeq(seq);
            couponUser.setStatus(COUPON_USER_STATUS_UNUSED);
            couponUser.setReceiveTime(now);
            try {
                couponUserMapper.insert(couponUser);
                return;
            } catch (DuplicateKeyException ex) {
                long availableSeq = requireAvailableCouponSeq(userId, couponId, eachLimit);
                if (attempt == RECEIVE_COUPON_INSERT_ATTEMPTS) {
                    throw new BusinessException("领取请求冲突，请稍后重试");
                }
                seq = availableSeq;
            }
        }
    }

    private long requireAvailableCouponSeq(Long userId, Long couponId, int eachLimit) {
        List<CouponUser> currentCoupons = couponUserMapper.selectList(new LambdaQueryWrapper<CouponUser>()
                .select(CouponUser::getSeq)
                .eq(CouponUser::getUserId, userId)
                .eq(CouponUser::getCouponId, couponId)
                .last("FOR UPDATE"));
        List<CouponUser> safeCoupons = currentCoupons == null ? List.of() : currentCoupons;
        if (safeCoupons.size() >= eachLimit) {
            throw new BusinessException("已达到领取上限");
        }

        Set<Long> occupiedSeqs = safeCoupons.stream()
                .filter(Objects::nonNull)
                .map(CouponUser::getSeq)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        for (long candidate = 1; candidate <= eachLimit; candidate++) {
            if (!occupiedSeqs.contains(candidate)) {
                return candidate;
            }
        }
        throw new BusinessException("已达到领取上限");
    }

    @Override
    public Page<CouponVO> pageMyCoupons(Long userId, UserCouponQueryDTO dto) {
        Page<CouponUser> page = new Page<>(PageSupport.current(dto.getCurrent()), PageSupport.size(dto.getSize()));
        LambdaQueryWrapper<CouponUser> wrapper = new LambdaQueryWrapper<CouponUser>()
                .eq(CouponUser::getUserId, userId);
        if (StringUtils.hasText(dto.getStatus())) {
            wrapper.eq(CouponUser::getStatus, dto.getStatus());
        }
        wrapper.orderByDesc(CouponUser::getReceiveTime);
        couponUserMapper.selectPage(page, wrapper);

        Set<Long> couponIds = page.getRecords().stream()
                .map(CouponUser::getCouponId)
                .collect(Collectors.toSet());
        Map<Long, Coupon> couponMap = couponIds.isEmpty()
                ? Collections.emptyMap()
                : couponMapper.selectBatchIds(couponIds).stream()
                .collect(Collectors.toMap(Coupon::getId, coupon -> coupon));

        Map<Long, String> merchantNames = merchantNameMap(couponMap.values().stream().toList());
        Page<CouponVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(page.getRecords().stream()
                .filter(couponUser -> couponMap.containsKey(couponUser.getCouponId()))
                .map(couponUser -> {
                    Coupon coupon = couponMap.get(couponUser.getCouponId());
                    return toCouponVO(coupon, 1L, couponUser.getStatus(), merchantNames);
                })
                .toList());
        return voPage;
    }

    @Override
    public List<CouponVO> listAvailableCoupons(Long userId, int limit) {
        List<CouponUser> records = couponUserMapper.selectAvailable(userId, LocalDateTime.now(), limit);
        if (records == null || records.isEmpty()) {
            return List.of();
        }

        Set<Long> couponIds = records.stream()
                .map(CouponUser::getCouponId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (couponIds.isEmpty()) {
            return List.of();
        }
        Map<Long, Coupon> couponMap = couponMapper.selectBatchIds(couponIds).stream()
                .collect(Collectors.toMap(Coupon::getId, coupon -> coupon));
        Map<Long, String> merchantNames = merchantNameMap(couponMap.values().stream().toList());
        return records.stream()
                .map(couponUser -> {
                    Coupon coupon = couponMap.get(couponUser.getCouponId());
                    return coupon == null ? null : toCouponVO(coupon, 1L, couponUser.getStatus(), merchantNames);
                })
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public BigDecimal useCoupon(Long userId, Long couponId, Long orderId, BigDecimal orderAmount, Long merchantId) {
        return redemptionCoordinator.useCoupon(userId, couponId, orderId, orderAmount, merchantId);
    }

    @Override
    public BigDecimal previewCoupon(Long userId, Long couponId, BigDecimal orderAmount, Long merchantId) {
        return redemptionCoordinator.previewCoupon(userId, couponId, orderAmount, merchantId);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PromotionSnapshotVO previewCouponSnapshot(Long userId, Long couponId, BigDecimal orderAmount, Long merchantId) {
        return redemptionCoordinator.previewCouponSnapshot(userId, couponId, orderAmount, merchantId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public PromotionSnapshotVO useCouponSnapshot(CouponSnapshotUseDTO dto) {
        return redemptionCoordinator.useCouponSnapshot(dto);
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void restoreCoupon(Long userId, Long orderId) {
        redemptionCoordinator.restoreCoupon(userId, orderId);
    }

    private Coupon requireCoupon(Long id) {
        Coupon coupon = couponMapper.selectById(id);
        if (coupon == null) {
            throw new BusinessException("优惠券不存在");
        }
        return coupon;
    }

    private Coupon requireCouponForUpdate(Long id) {
        Coupon coupon = couponMapper.selectByIdForUpdate(id);
        if (coupon == null) {
            throw new BusinessException("优惠券不存在");
        }
        return coupon;
    }

    private void requireMerchantOwner(Long userId, Long merchantId) {
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        if (merchantId == null) {
            throw new BusinessException("商家ID不能为空");
        }
        Result<Boolean> result = merchantInternalClient == null ? null : merchantInternalClient.isOwner(merchantId, userId);
        if (result == null || !Boolean.TRUE.equals(result.getData())) {
            throw new BusinessException("无权操作该店铺");
        }
    }

    private void requireUnchangedMerchant(Coupon coupon, Long authorizedMerchantId) {
        if (!Objects.equals(coupon.getMerchantId(), authorizedMerchantId)) {
            throw new BusinessException("优惠券所属商家已变更，请重试");
        }
    }

    private void requireCoupon(CouponSaveDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getName())) {
            throw new BusinessException("优惠券名称不能为空");
        }
        if (!StringUtils.hasText(dto.getType())) {
            throw new BusinessException("优惠券类型不能为空");
        }
        // 原来只要求类型非空：任意字符串都能存进去，之后在 calculateDiscount 里落到 else 分支，
        // 被当作「按面值直减」处理 —— 一个笔误的类型名就变成了一张固定金额券。
        if (!COUPON_TYPE_DISCOUNT.equals(dto.getType())
                && !COUPON_TYPE_REDUCE.equals(dto.getType())
                && !COUPON_TYPE_CASH.equals(dto.getType())) {
            throw new BusinessException("优惠券类型非法");
        }
        if (dto.getValue() == null) {
            throw new BusinessException("优惠券面值不能为空");
        }
        // 原判据是 `< 0`，等于放行 0：折扣券 value=0 即「0 折」，
        // calculateDiscount 会算出 amount * 100/100 = 全额优惠，直接免单。
        if (dto.getValue().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("优惠券面值必须大于0");
        }
        if (COUPON_TYPE_DISCOUNT.equals(dto.getType())
                && (dto.getValue().compareTo(BigDecimal.valueOf(100)) > 0
                || dto.getValue().compareTo(limits.minDiscountValue()) < 0)) {
            // value 是「折」的百分数（85 = 8.5 折）。大于 100 会让 100-value 变负，
            // 优惠额为负数后被下游 `compareTo(ZERO) > 0` 静默丢弃，配了却不生效。
            // 下限见 CouponLimitProperties：把 8.5 误当 8.5 折填进来，实际是 0.85 折。
            throw new BusinessException("折扣券面值必须在" + limits.minDiscountValue().toPlainString()
                    + "到100之间，85表示8.5折");
        }
        if (dto.getStartTime() == null || dto.getEndTime() == null || !dto.getEndTime().isAfter(dto.getStartTime())) {
            throw new BusinessException("优惠券有效期非法");
        }
        if (dto.getValue().scale() > 2 || dto.getValue().compareTo(new BigDecimal("99999999.99")) > 0) {
            throw new BusinessException("优惠值最多8位整数和2位小数");
        }
        if (!COUPON_TYPE_DISCOUNT.equals(dto.getType()) && dto.getValue().compareTo(limits.maxValue()) > 0) {
            throw new BusinessException("优惠金额不能超过" + limits.maxValue().toPlainString());
        }
        BigDecimal minAmount = dto.getMinAmount();
        if (minAmount != null && (minAmount.signum() < 0 || minAmount.scale() > 2
                || minAmount.compareTo(new BigDecimal("99999999.99")) > 0)) {
            throw new BusinessException("最低使用金额必须为非负金额且最多8位整数和2位小数");
        }
        if (dto.getTotalCount() != null && (dto.getTotalCount() < 0 || dto.getTotalCount() > limits.maxTotalCount())) {
            throw new BusinessException("发放总量必须在0到" + limits.maxTotalCount() + "之间，0表示不限量");
        }
        if (dto.getEachLimit() != null && (dto.getEachLimit() < 1 || dto.getEachLimit() > limits.maxEachLimit())) {
            throw new BusinessException("每人限领必须在1到" + limits.maxEachLimit() + "之间");
        }
    }

    private Map<Long, Long> countOwnedCoupons(Long userId, List<Long> couponIds) {
        if (couponIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<CouponOwnedCount> counts = couponUserMapper.countOwnedByCouponIds(userId, couponIds);
        if (counts == null || counts.isEmpty()) {
            return Collections.emptyMap();
        }
        return counts.stream()
                .collect(Collectors.toMap(CouponOwnedCount::getCouponId, CouponOwnedCount::getOwnedCount));
    }

    private Map<Long, String> merchantNameMap(List<Coupon> coupons) {
        if (merchantInternalClient == null || coupons == null || coupons.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> merchantIds = coupons.stream()
                .filter(Objects::nonNull)
                .map(Coupon::getMerchantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return merchantNameMapByIds(merchantIds);
    }

    private Map<Long, String> merchantNameMapByIds(List<Long> merchantIds) {
        if (merchantIds.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            Result<List<MerchantSummaryDTO>> result = merchantInternalClient.summaries(merchantIds);
            List<MerchantSummaryDTO> summaries = result == null || result.getData() == null
                    ? Collections.emptyList()
                    : result.getData();
            return summaries.stream()
                    .filter(Objects::nonNull)
                    .filter(summary -> summary.getId() != null && StringUtils.hasText(summary.getShopName()))
                    .collect(Collectors.toMap(
                            MerchantSummaryDTO::getId,
                            summary -> summary.getShopName().trim(),
                            (first, duplicate) -> first));
        } catch (RuntimeException ex) {
            log.warn("加载优惠券商家名称失败，将使用商家ID降级展示，异常类型={}", ex.getClass().getSimpleName());
            return Collections.emptyMap();
        }
    }

    private CouponVO toCouponVO(Coupon coupon, Long ownedCount, String status, Map<Long, String> merchantNames) {
        CouponVO vo = new CouponVO();
        vo.setId(coupon.getId());
        vo.setMerchantId(coupon.getMerchantId());
        vo.setMerchantName(coupon.getMerchantId() == null
                ? null
                : merchantNames.getOrDefault(coupon.getMerchantId(), "商家#" + coupon.getMerchantId()));
        vo.setName(coupon.getName());
        vo.setType(coupon.getType());
        vo.setValue(coupon.getValue());
        vo.setMinAmount(coupon.getMinAmount());
        vo.setStartTime(coupon.getStartTime());
        vo.setEndTime(coupon.getEndTime());
        vo.setTotalCount(coupon.getTotalCount());
        vo.setRemainCount(coupon.getRemainCount());
        vo.setEachLimit(coupon.getEachLimit());
        vo.setStatus(status);
        vo.setRuntimeStatus(resolveRuntimeStatus(coupon.getStatus(), coupon.getStartTime(), coupon.getEndTime()));
        vo.setOwnedCount(ownedCount);
        vo.setReceived(ownedCount != null && ownedCount > 0);
        return vo;
    }

    private String resolveRuntimeStatus(String status, LocalDateTime startTime, LocalDateTime endTime) {
        if (!STATUS_ACTIVE.equals(status)) {
            return RUNTIME_DISABLED;
        }
        LocalDateTime now = LocalDateTime.now();
        if (startTime != null && now.isBefore(startTime)) {
            return RUNTIME_NOT_STARTED;
        }
        if (endTime != null && now.isAfter(endTime)) {
            return RUNTIME_ENDED;
        }
        return RUNTIME_RUNNING;
    }

    private void applyRuntimeStatusFilter(LambdaQueryWrapper<Coupon> wrapper, String runtimeStatus) {
        if (!StringUtils.hasText(runtimeStatus)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        switch (runtimeStatus) {
            case RUNTIME_NOT_STARTED -> wrapper.eq(Coupon::getStatus, STATUS_ACTIVE)
                    .gt(Coupon::getStartTime, now);
            case RUNTIME_RUNNING -> wrapper.eq(Coupon::getStatus, STATUS_ACTIVE)
                    .le(Coupon::getStartTime, now)
                    .ge(Coupon::getEndTime, now);
            case RUNTIME_ENDED -> wrapper.eq(Coupon::getStatus, STATUS_ACTIVE)
                    .lt(Coupon::getEndTime, now);
            case RUNTIME_DISABLED -> wrapper.ne(Coupon::getStatus, STATUS_ACTIVE);
            default -> {
            }
        }
    }
}
