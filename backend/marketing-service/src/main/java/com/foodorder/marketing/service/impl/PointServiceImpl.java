package com.foodorder.marketing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.web.PageSupport;
import com.foodorder.marketing.dto.PointExchangeItemQueryDTO;
import com.foodorder.marketing.dto.PointExchangeItemSaveDTO;
import com.foodorder.marketing.dto.PointExchangeRequestDTO;
import com.foodorder.marketing.dto.PointRecordQueryDTO;
import com.foodorder.marketing.entity.Coupon;
import com.foodorder.marketing.entity.CouponUser;
import com.foodorder.marketing.entity.PointAccount;
import com.foodorder.marketing.entity.PointExchangeItem;
import com.foodorder.marketing.entity.PointExchangeOrder;
import com.foodorder.marketing.entity.PointRecord;
import com.foodorder.marketing.entity.PointSignIn;
import com.foodorder.marketing.mapper.CouponMapper;
import com.foodorder.marketing.mapper.CouponUserMapper;
import com.foodorder.marketing.mapper.PointAccountMapper;
import com.foodorder.marketing.mapper.PointExchangeItemMapper;
import com.foodorder.marketing.mapper.PointExchangeOrderMapper;
import com.foodorder.marketing.mapper.PointRecordMapper;
import com.foodorder.marketing.mapper.PointSignInMapper;
import com.foodorder.marketing.service.PointService;
import com.foodorder.marketing.vo.PointAccountVO;
import com.foodorder.marketing.vo.PointExchangeItemVO;
import com.foodorder.marketing.vo.PointExchangeOrderVO;
import com.foodorder.marketing.vo.PointSignInVO;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

@Service
public class PointServiceImpl implements PointService {
    private static final int SIGN_IN_POINTS = 5;
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_INACTIVE = "INACTIVE";
    private static final String TYPE_COUPON = "COUPON";
    private static final String TYPE_PRODUCT = "PRODUCT";
    private static final String COUPON_TYPE_DISCOUNT = "DISCOUNT";
    private static final String COUPON_TYPE_REDUCE = "REDUCE";
    private static final String COUPON_TYPE_CASH = "CASH";
    private static final String COUPON_SOURCE_POINT_EXCHANGE = "POINT_EXCHANGE";
    private static final String RUNTIME_NOT_STARTED = "NOT_STARTED";
    private static final String RUNTIME_RUNNING = "RUNNING";
    private static final String RUNTIME_ENDED = "ENDED";
    private static final String RUNTIME_DISABLED = "DISABLED";
    private static final String RUNTIME_SOLD_OUT = "SOLD_OUT";
    private static final String CHANGE_SIGN_IN = "SIGN_IN";
    private static final String CHANGE_ORDER_REWARD = "ORDER_REWARD";
    private static final String CHANGE_EXCHANGE = "EXCHANGE";
    private static final String CHANGE_REFUND_DEDUCT = "REFUND_DEDUCT";
    private static final String BIZ_SIGN_IN = "SIGN_IN";
    private static final String BIZ_ORDER = "ORDER";
    private static final String BIZ_EXCHANGE = "EXCHANGE";

    private final PointAccountMapper accountMapper;
    private final PointRecordMapper recordMapper;
    private final PointSignInMapper signInMapper;
    private final PointExchangeItemMapper exchangeItemMapper;
    private final PointExchangeOrderMapper exchangeOrderMapper;
    private final CouponMapper couponMapper;
    private final CouponUserMapper couponUserMapper;
    private final PartialRefundPointsService partialPoints;

    public PointServiceImpl(
            PointAccountMapper accountMapper,
            PointRecordMapper recordMapper,
            PointSignInMapper signInMapper,
            PointExchangeItemMapper exchangeItemMapper,
            PointExchangeOrderMapper exchangeOrderMapper,
            CouponMapper couponMapper,
            CouponUserMapper couponUserMapper
    ) {
        this(accountMapper,recordMapper,signInMapper,exchangeItemMapper,exchangeOrderMapper,couponMapper,couponUserMapper,null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PointServiceImpl(PointAccountMapper accountMapper,PointRecordMapper recordMapper,PointSignInMapper signInMapper,
            PointExchangeItemMapper exchangeItemMapper,PointExchangeOrderMapper exchangeOrderMapper,CouponMapper couponMapper,
            CouponUserMapper couponUserMapper,PartialRefundPointsService partialPoints) {
        this.accountMapper = accountMapper;
        this.recordMapper = recordMapper;
        this.signInMapper = signInMapper;
        this.exchangeItemMapper = exchangeItemMapper;
        this.exchangeOrderMapper = exchangeOrderMapper;
        this.couponMapper = couponMapper;
        this.couponUserMapper = couponUserMapper;
        this.partialPoints = partialPoints;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PointAccountVO getAccount(Long userId) {
        PointAccountVO view=toAccountVO(requireAccount(userId));
        return partialPoints==null?view:partialPoints.enrich(view);
    }

    @Override
    public Page<PointRecord> pageRecords(Long userId, PointRecordQueryDTO dto) {
        PointRecordQueryDTO query = dto == null ? new PointRecordQueryDTO() : dto;
        Page<PointRecord> page = new Page<>(PageSupport.current(query.getCurrent()), PageSupport.size(query.getSize()));
        LambdaQueryWrapper<PointRecord> wrapper = new LambdaQueryWrapper<PointRecord>()
                .eq(PointRecord::getUserId, userId);
        if (StringUtils.hasText(query.getChangeType())) {
            wrapper.eq(PointRecord::getChangeType, query.getChangeType());
        }
        wrapper.orderByDesc(PointRecord::getCreateTime);
        return recordMapper.selectPage(page, wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PointSignInVO signIn(Long userId) {
        LocalDate today = LocalDate.now();
        if (findSignIn(userId, today) != null) {
            throw new BusinessException("今日已签到");
        }

        PointAccount account = requireAccount(userId);
        // 连续天数：昨天签过则在其基础上 +1，否则重新从 1 起算（此前恒写 1，审查报告轻微 9）。
        PointSignIn yesterday = findSignIn(userId, today.minusDays(1));
        int continuousDays = yesterday == null || yesterday.getContinuousDays() == null
                ? 1 : yesterday.getContinuousDays() + 1;
        PointSignIn signIn = new PointSignIn();
        signIn.setUserId(userId);
        signIn.setSignDate(today);
        signIn.setPoints(SIGN_IN_POINTS);
        signIn.setContinuousDays(continuousDays);
        signIn.setCreateTime(LocalDateTime.now());
        try {
            signInMapper.insert(signIn);
        } catch (DuplicateKeyException ex) {
            // 上面的存在性预检在并发下会同时通过（TOCTOU），uk_point_sign_in_user_date 才是最终防线。
            // 这里必须抛业务异常而非"收敛为成功"：本方法随后要发放积分，
            // 当作成功继续会让同一天签到发两次积分（异常触发回滚才是正确处置）。
            throw new BusinessException("今日已签到");
        }

        addPoints(account, SIGN_IN_POINTS, "SIGN_IN_" + signIn.getId());
        record(userId, CHANGE_SIGN_IN, SIGN_IN_POINTS, account.getBalance(), BIZ_SIGN_IN, signIn.getId(), "每日签到");
        return toSignInVO(true, today, SIGN_IN_POINTS, continuousDays, account.getBalance());
    }

    @Override
    public PointSignInVO getTodaySignInStatus(Long userId) {
        LocalDate today = LocalDate.now();
        PointSignIn signIn = findSignIn(userId, today);
        PointAccount account = findAccount(userId);
        if (signIn == null) {
            return toSignInVO(false, today, 0, 0, account == null ? 0 : safe(account.getBalance()));
        }
        return toSignInVO(true, today, signIn.getPoints(), signIn.getContinuousDays(), account == null ? 0 : safe(account.getBalance()));
    }

    @Override
    public Page<PointExchangeItemVO> pageAvailableExchangeItems(PointExchangeItemQueryDTO dto) {
        PointExchangeItemQueryDTO query = dto == null ? new PointExchangeItemQueryDTO() : dto;
        LocalDateTime now = LocalDateTime.now();
        Page<PointExchangeItem> page = new Page<>(PageSupport.current(query.getCurrent()), PageSupport.size(query.getSize()));
        LambdaQueryWrapper<PointExchangeItem> wrapper = new LambdaQueryWrapper<PointExchangeItem>()
                .eq(PointExchangeItem::getStatus, STATUS_ACTIVE)
                .le(PointExchangeItem::getStartTime, now)
                .ge(PointExchangeItem::getEndTime, now)
                .gt(PointExchangeItem::getStock, 0);
        if (StringUtils.hasText(query.getType())) {
            wrapper.eq(PointExchangeItem::getType, query.getType());
        }
        wrapper.orderByDesc(PointExchangeItem::getCreateTime);
        exchangeItemMapper.selectPage(page, wrapper);
        return toExchangeItemVOPage(page);
    }

    @Override
    public Page<PointExchangeItemVO> pageAdminExchangeItems(PointExchangeItemQueryDTO dto) {
        PointExchangeItemQueryDTO query = dto == null ? new PointExchangeItemQueryDTO() : dto;
        Page<PointExchangeItem> page = new Page<>(PageSupport.current(query.getCurrent()), PageSupport.size(query.getSize()));
        LambdaQueryWrapper<PointExchangeItem> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(query.getType())) {
            wrapper.eq(PointExchangeItem::getType, query.getType());
        }
        if (StringUtils.hasText(query.getStatus())) {
            wrapper.eq(PointExchangeItem::getStatus, query.getStatus());
        }
        wrapper.orderByDesc(PointExchangeItem::getCreateTime);
        exchangeItemMapper.selectPage(page, wrapper);
        return toExchangeItemVOPage(page);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void createExchangeItem(PointExchangeItemSaveDTO dto) {
        requireExchangeItem(dto);
        PointExchangeItem item = new PointExchangeItem();
        fillExchangeItem(item, dto);
        if (TYPE_COUPON.equals(dto.getType()) && item.getCouponId() == null) {
            item.setCouponId(createCouponTemplate(dto));
        }
        item.setStatus(STATUS_ACTIVE);
        item.setTotalStock(dto.getStock());
        exchangeItemMapper.insert(item);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateExchangeItem(Long id, PointExchangeItemSaveDTO dto) {
        requireExchangeItem(dto);
        PointExchangeItem item = requireExchangeItem(id);
        Long couponId = item.getCouponId();
        if (TYPE_COUPON.equals(dto.getType())) {
            if (couponId == null) {
                couponId = createCouponTemplate(dto);
            } else {
                updateCouponTemplate(couponId, dto);
            }
        }
        // 只 set 管理员实际编辑的展示/规则字段，显式排除 stock：
        // 整行回写会把读取时的旧 stock 写回，把期间已被用户兑换扣减的库存"复活"→ 超兑。
        exchangeItemMapper.update(null, new LambdaUpdateWrapper<PointExchangeItem>()
                .eq(PointExchangeItem::getId, id)
                .set(PointExchangeItem::getName, dto.getName())
                .set(PointExchangeItem::getType, dto.getType())
                .set(PointExchangeItem::getCouponId, TYPE_PRODUCT.equals(dto.getType()) ? null : couponId)
                .set(PointExchangeItem::getProductName, TYPE_PRODUCT.equals(dto.getType()) ? dto.getProductName() : null)
                .set(PointExchangeItem::getProductImage, TYPE_PRODUCT.equals(dto.getType()) ? dto.getProductImage() : null)
                .set(PointExchangeItem::getProductDescription,
                        TYPE_PRODUCT.equals(dto.getType()) ? dto.getProductDescription() : null)
                .set(PointExchangeItem::getPointsCost, dto.getPointsCost())
                .set(PointExchangeItem::getEachLimit, dto.getEachLimit() == null ? 1 : dto.getEachLimit())
                .set(PointExchangeItem::getStartTime, dto.getStartTime())
                .set(PointExchangeItem::getEndTime, dto.getEndTime()));
        // 库存走增量原子 UPDATE：把「把库存改成 B」的意图转成 B-A 的增量，并发兑换不会被覆盖。
        applyExchangeItemStockAdjustment(item, dto.getStock());
    }

    private void applyExchangeItemStockAdjustment(PointExchangeItem item, Integer targetStock) {
        if (targetStock == null) {
            return;
        }
        int delta = targetStock - safe(item.getStock());
        if (delta == 0 && Objects.equals(item.getTotalStock(), targetStock)) {
            return;
        }
        if (exchangeItemMapper.adjustStockByDelta(item.getId(), delta, targetStock) <= 0) {
            throw new BusinessException("兑换项库存不足，可能已被兑换，请刷新后重试");
        }
    }

    @Override
    public void updateExchangeItemStatus(Long id, String status) {
        if (!STATUS_ACTIVE.equals(status) && !STATUS_INACTIVE.equals(status)) {
            throw new BusinessException("兑换项状态非法");
        }
        requireExchangeItem(id);
        // 只 set status，避免整行回写覆盖并发的库存扣减。
        exchangeItemMapper.update(null, new LambdaUpdateWrapper<PointExchangeItem>()
                .eq(PointExchangeItem::getId, id)
                .set(PointExchangeItem::getStatus, status));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteExchangeItem(Long id) {
        requireExchangeItem(id);
        exchangeItemMapper.deleteById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PointExchangeOrderVO exchange(Long userId, Long itemId, PointExchangeRequestDTO dto) {
        PointExchangeItem item = requireAvailableExchangeItem(itemId);
        long exchangedCount = enforceExchangeLimit(userId, item);
        PointAccount account = requireAccount(userId);
        int cost = safe(item.getPointsCost());

        // 原子扣减库存，仅当库存足够时成功，防止并发超卖。
        if (exchangeItemMapper.decreaseStock(item.getId()) <= 0) {
            throw new BusinessException("兑换项库存不足");
        }
        // 原子扣减积分，余额不足则抛异常触发事务回滚（已扣库存随之回滚）。
        spendPoints(account, cost);

        Long couponUserId = null;
        if (TYPE_COUPON.equals(item.getType())) {
            couponUserId = issueCoupon(userId, item.getCouponId());
        }

        PointExchangeOrder order = buildExchangeOrder(userId, item, couponUserId, dto);
        // seq = 该用户对该兑换项的第几次兑换；(user_id, item_id, seq) 唯一索引把"每人限兑"从
        // 先查后判（TOCTOU，可并发突破）变成数据库强约束：并发请求会推导出相同 seq 而冲突。
        order.setSeq(exchangedCount + 1);
        try {
            exchangeOrderMapper.insert(order);
        } catch (DuplicateKeyException ex) {
            // 唯一索引挡下并发超额兑换：抛业务异常触发事务回滚，已扣的积分与库存一并回滚。
            throw new BusinessException("已达到兑换上限");
        }
        record(userId, CHANGE_EXCHANGE, -cost, account.getBalance(), BIZ_EXCHANGE, order.getId(), "积分兑换：" + item.getName());
        return toExchangeOrderVO(order);
    }

    @Override
    public Page<PointExchangeOrderVO> pageMyExchangeOrders(Long userId, PointRecordQueryDTO dto) {
        PointRecordQueryDTO query = dto == null ? new PointRecordQueryDTO() : dto;
        Page<PointExchangeOrder> page = new Page<>(PageSupport.current(query.getCurrent()), PageSupport.size(query.getSize()));
        LambdaQueryWrapper<PointExchangeOrder> wrapper = new LambdaQueryWrapper<PointExchangeOrder>()
                .eq(PointExchangeOrder::getUserId, userId)
                .orderByDesc(PointExchangeOrder::getCreateTime);
        exchangeOrderMapper.selectPage(page, wrapper);
        Page<PointExchangeOrderVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(page.getRecords().stream().map(this::toExchangeOrderVO).toList());
        return voPage;
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void grantOrderReward(Long userId, Long orderId, BigDecimal paidAmount) {
        int points = paidAmount == null ? 0 : paidAmount.intValue();
        if (points <= 0) {
            return;
        }
        PointAccount account = lockAccount(userId);
        if (partialPoints != null) partialPoints.requireLegacyOrder(orderId);
        if (recordMapper.selectOrderRecordForUpdate(userId, orderId, CHANGE_REFUND_DEDUCT) != null
                || recordMapper.selectOrderRecordForUpdate(userId, orderId, CHANGE_ORDER_REWARD) != null) {
            return;
        }
        addPoints(account, points, "ORDER_" + orderId);
        record(userId, CHANGE_ORDER_REWARD, points, account.getBalance(), BIZ_ORDER, orderId, "订单完成奖励");
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void deductRefundedOrderPoints(Long userId, Long orderId) {
        PointAccount account = lockAccount(userId);
        if (partialPoints != null) partialPoints.requireLegacyOrder(orderId);
        if (recordMapper.selectOrderRecordForUpdate(userId, orderId, CHANGE_REFUND_DEDUCT) != null) {
            return;
        }
        PointRecord rewardRecord = recordMapper.selectOrderRecordForUpdate(userId, orderId, CHANGE_ORDER_REWARD);
        if (rewardRecord == null || safe(rewardRecord.getChangePoints()) <= 0) {
            // 零积分流水表示退款终态，不能因奖励尚未到达而丢弃撤销意图。
            record(userId, CHANGE_REFUND_DEDUCT, 0, account.getBalance(), BIZ_ORDER, orderId, "退款取消订单积分奖励");
            return;
        }
        // 扣回**全额**奖励，不按当前余额封顶。
        // 原实现是 Math.min(余额, 奖励分)：用户在「订单完成 → 申请退款」这段窗口里先把奖励
        // 兑换掉，退款时余额已是 0，min 算出 0，什么都扣不到 —— 奖励积分白拿，且可反复套现。
        // 余额允许为负，欠的分由之后的签到/下单奖励抵平；期间 decreaseBalance 的
        // balance >= points 栅栏会挡住兑换，用户在还清前花不出去。
        int deductPoints = safe(rewardRecord.getChangePoints());
        clawBackPoints(account, deductPoints);
        record(userId, CHANGE_REFUND_DEDUCT, -deductPoints, account.getBalance(), BIZ_ORDER, orderId, "退款扣回订单积分");
    }

    // 订单事务用 READ_COMMITTED，空流水的当前读不加间隙锁，避免不同账户插入流水时互相死锁。
    private PointAccount lockAccount(Long userId) {
        accountMapper.ensureExists(userId);
        return accountMapper.selectByUserIdForUpdate(userId);
    }

    private PointAccount requireAccount(Long userId) {
        PointAccount account = findAccount(userId);
        if (account != null) {
            return account;
        }
        LocalDateTime now = LocalDateTime.now();
        account = new PointAccount();
        account.setUserId(userId);
        account.setBalance(0);
        account.setTotalEarned(0);
        account.setTotalSpent(0);
        account.setCreateTime(now);
        account.setUpdateTime(now);
        try {
            accountMapper.insert(account);
        } catch (DuplicateKeyException ex) {
            // 并发首次建户：两个请求都读到"账户不存在"，uk_point_account_user 挡下后者。
            // 建账户本身无副作用（余额恒为 0），收敛到对手刚建的那一行继续即可，
            // 无需像签到那样回滚——调用方要的只是"拿到一个可用账户"。
            PointAccount concurrent = accountMapper.selectByUserIdForUpdate(userId);
            if (concurrent == null) {
                throw ex;
            }
            return concurrent;
        }
        return account;
    }

    private PointAccount findAccount(Long userId) {
        return accountMapper.selectOne(new LambdaQueryWrapper<PointAccount>().eq(PointAccount::getUserId, userId));
    }

    private PointSignIn findSignIn(Long userId, LocalDate signDate) {
        return signInMapper.selectOne(new LambdaQueryWrapper<PointSignIn>()
                .eq(PointSignIn::getUserId, userId)
                .eq(PointSignIn::getSignDate, signDate));
    }

    private PointExchangeItem requireExchangeItem(Long id) {
        PointExchangeItem item = exchangeItemMapper.selectById(id);
        if (item == null) {
            throw new BusinessException("兑换项不存在");
        }
        return item;
    }

    private PointExchangeItem requireAvailableExchangeItem(Long id) {
        PointExchangeItem item = requireExchangeItem(id);
        LocalDateTime now = LocalDateTime.now();
        if (!STATUS_ACTIVE.equals(item.getStatus())) {
            throw new BusinessException("兑换项已下架");
        }
        if (item.getStartTime() == null || item.getEndTime() == null || now.isBefore(item.getStartTime()) || now.isAfter(item.getEndTime())) {
            throw new BusinessException("兑换项不在有效期内");
        }
        if (safe(item.getStock()) <= 0) {
            throw new BusinessException("兑换项库存不足");
        }
        return item;
    }

    /**
     * 预检查每人限兑并返回已兑换数量，用于推导本次的 seq。
     * 该检查是"先查后判"（TOCTOU），并发下多个请求会算出相同的 seq，
     * 真正的限额由 uk_point_exchange_order_user_item_seq 唯一索引兜底。
     */
    private long enforceExchangeLimit(Long userId, PointExchangeItem item) {
        long exchangedCount = exchangeOrderMapper.selectCount(new LambdaQueryWrapper<PointExchangeOrder>()
                .eq(PointExchangeOrder::getUserId, userId)
                .eq(PointExchangeOrder::getItemId, item.getId())
                .eq(PointExchangeOrder::getStatus, "SUCCESS"));
        int limit = item.getEachLimit() == null ? 1 : item.getEachLimit();
        if (limit > 0 && exchangedCount >= limit) {
            throw new BusinessException("已达到兑换上限");
        }
        return exchangedCount;
    }

    private Long issueCoupon(Long userId, Long couponId) {
        if (couponId == null) {
            throw new BusinessException("优惠券兑换项未绑定优惠券");
        }
        // 必须与 receiveCoupon 一致地计算 seq：唯一索引是 (user_id, coupon_id, seq)，
        // 不设 seq 时恒为默认 1，同一用户第二次兑换同一券（eachLimit≥2）必然撞唯一键。
        long ownedCount = couponUserMapper.selectCount(new LambdaQueryWrapper<CouponUser>()
                .eq(CouponUser::getUserId, userId)
                .eq(CouponUser::getCouponId, couponId));
        CouponUser couponUser = new CouponUser();
        couponUser.setUserId(userId);
        couponUser.setCouponId(couponId);
        couponUser.setSeq(ownedCount + 1);
        couponUser.setStatus("UNUSED");
        couponUser.setReceiveTime(LocalDateTime.now());
        try {
            couponUserMapper.insert(couponUser);
        } catch (DuplicateKeyException ex) {
            // 并发兑换算出相同 seq 被唯一索引挡下：转业务提示（事务回滚会退回已扣积分与库存），
            // 不再以 500 暴露给调用方。
            throw new BusinessException("兑换过于频繁，请稍后重试");
        }
        return couponUser.getId();
    }

    private void addPoints(PointAccount account, int points, String source) {
        int withheld=0;
        if (partialPoints != null) {
            // 签到与订单奖励同样先锁账户，不能跳过原售后待抵扣。
            lockAccount(account.getUserId());
            withheld=partialPoints.withholdCreditForDebt(account.getUserId(),points,source);
        }
        // 原奖励全额计入累计获得；已抵扣和待续抵的暂存部分均不进入可用余额。
        accountMapper.increaseBalance(account.getUserId(), points);
        if (withheld > 0 && accountMapper.deductPendingDebt(account.getUserId(),withheld) != 1)
            throw new BusinessException("积分抵扣或暂存失败");
        refreshBalance(account);
    }

    private void spendPoints(PointAccount account, int points) {
        if (partialPoints != null) {
            lockAccount(account.getUserId());
            partialPoints.requireDebtCleared(account.getUserId());
        }
        // 原子扣减积分，仅当余额足够时成功，防止并发透支/丢失更新。
        if (accountMapper.decreaseBalance(account.getUserId(), points) <= 0) {
            throw new BusinessException("积分不足");
        }
        refreshBalance(account);
    }

    /**
     * 退款扣回奖励积分：走不带余额栅栏的原子扣减，允许扣成负数。
     * 不能复用 {@link #spendPoints}——它的栅栏正是"扣不动就白拿"的来源。
     */
    private void clawBackPoints(PointAccount account, int points) {
        if (accountMapper.deductBalanceForClawback(account.getUserId(), points) <= 0) {
            // 影响 0 行只可能是账户行不存在；requireAccount 刚保证过它存在，
            // 走到这里说明账户被并发删除，抛异常让事务回滚而不是静默不扣。
            throw new BusinessException("积分账户不存在，无法扣回积分");
        }
        refreshBalance(account);
    }

    /**
     * 原子更新后回读账户，使内存快照（及流水 balanceAfter）与库中真实余额一致。
     */
    private void refreshBalance(PointAccount account) {
        PointAccount latest = findAccount(account.getUserId());
        if (latest != null) {
            account.setBalance(latest.getBalance());
            account.setTotalEarned(latest.getTotalEarned());
            account.setTotalSpent(latest.getTotalSpent());
        }
    }

    private void record(Long userId, String changeType, int changePoints, int balanceAfter, String bizType, Long bizId, String remark) {
        PointRecord record = new PointRecord();
        record.setUserId(userId);
        record.setChangeType(changeType);
        record.setChangePoints(changePoints);
        record.setBalanceAfter(balanceAfter);
        record.setBizType(bizType);
        record.setBizId(bizId);
        record.setRemark(remark);
        record.setCreateTime(LocalDateTime.now());
        try {
            recordMapper.insert(record);
        } catch (DuplicateKeyException ex) {
            // uk_point_record_biz (user_id, change_type, biz_type, biz_id) 是积分变动的最终防线：
            // 账户锁串行化订单奖励/退款，唯一键仍保留为其他入口和异常调用的最后一道防线。
            //
            // 这里刻意抛异常而非"收敛为幂等成功"：调用到本方法时积分【已经加/扣完】，
            // 当作成功继续会让事务提交，落成「两次加分、一条流水」的账实不符。
            // 抛出触发 @Transactional 回滚，把积分变动一并撤回，才是唯一正确的处置；
            // 转成 BusinessException 只是不再以 500 暴露给调用方（重复请求本就是幂等成功的语义）。
            throw new BusinessException("该积分变动已处理");
        }
    }

    private PointExchangeOrder buildExchangeOrder(Long userId, PointExchangeItem item, Long couponUserId, PointExchangeRequestDTO dto) {
        PointExchangeRequestDTO request = dto == null ? new PointExchangeRequestDTO() : dto;
        PointExchangeOrder order = new PointExchangeOrder();
        order.setUserId(userId);
        order.setItemId(item.getId());
        order.setItemName(item.getName());
        order.setItemType(item.getType());
        order.setPointsCost(item.getPointsCost());
        order.setCouponUserId(couponUserId);
        order.setStatus("SUCCESS");
        order.setReceiverName(request.getReceiverName());
        order.setReceiverPhone(request.getReceiverPhone());
        order.setReceiverAddress(request.getReceiverAddress());
        order.setCreateTime(LocalDateTime.now());
        return order;
    }

    private void fillExchangeItem(PointExchangeItem item, PointExchangeItemSaveDTO dto) {
        item.setName(dto.getName());
        item.setType(dto.getType());
        if (TYPE_COUPON.equals(dto.getType()) && dto.getCouponId() != null) {
            item.setCouponId(dto.getCouponId());
        }
        if (TYPE_PRODUCT.equals(dto.getType())) {
            item.setCouponId(null);
        }
        item.setProductName(TYPE_PRODUCT.equals(dto.getType()) ? dto.getProductName() : null);
        item.setProductImage(TYPE_PRODUCT.equals(dto.getType()) ? dto.getProductImage() : null);
        item.setProductDescription(TYPE_PRODUCT.equals(dto.getType()) ? dto.getProductDescription() : null);
        item.setPointsCost(dto.getPointsCost());
        item.setStock(dto.getStock());
        item.setEachLimit(dto.getEachLimit() == null ? 1 : dto.getEachLimit());
        item.setStartTime(dto.getStartTime());
        item.setEndTime(dto.getEndTime());
    }

    private void requireExchangeItem(PointExchangeItemSaveDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getName())) {
            throw new BusinessException("兑换项名称不能为空");
        }
        if (!TYPE_COUPON.equals(dto.getType()) && !TYPE_PRODUCT.equals(dto.getType())) {
            throw new BusinessException("兑换项类型非法");
        }
        if (TYPE_COUPON.equals(dto.getType())) {
            requireCouponRule(dto);
        }
        if (TYPE_PRODUCT.equals(dto.getType()) && !StringUtils.hasText(dto.getProductName())) {
            throw new BusinessException("商品兑换项名称不能为空");
        }
        if (dto.getPointsCost() == null || dto.getPointsCost() <= 0) {
            throw new BusinessException("所需积分必须大于0");
        }
        if (dto.getStock() == null || dto.getStock() < 0) {
            throw new BusinessException("库存不能小于0");
        }
        if (dto.getStartTime() == null || dto.getEndTime() == null || !dto.getEndTime().isAfter(dto.getStartTime())) {
            throw new BusinessException("兑换有效期非法");
        }
    }

    private void requireCouponRule(PointExchangeItemSaveDTO dto) {
        String couponType = dto.getCouponType();
        if (!COUPON_TYPE_DISCOUNT.equals(couponType) && !COUPON_TYPE_REDUCE.equals(couponType) && !COUPON_TYPE_CASH.equals(couponType)) {
            throw new BusinessException("优惠券类型非法");
        }
        if (dto.getCouponValue() == null || dto.getCouponValue().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("优惠券面值必须大于0");
        }
        if (dto.getCouponMinAmount() != null && dto.getCouponMinAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("优惠券使用门槛不能小于0");
        }
    }

    private Long createCouponTemplate(PointExchangeItemSaveDTO dto) {
        Coupon coupon = buildCouponTemplate(new Coupon(), dto);
        coupon.setTotalCount(dto.getStock() == null ? 0 : dto.getStock());
        coupon.setRemainCount(coupon.getTotalCount());
        coupon.setSource(COUPON_SOURCE_POINT_EXCHANGE);
        coupon.setStatus(STATUS_ACTIVE);
        couponMapper.insert(coupon);
        return coupon.getId();
    }

    private void updateCouponTemplate(Long couponId, PointExchangeItemSaveDTO dto) {
        Coupon coupon = couponMapper.selectById(couponId);
        if (coupon == null) {
            throw new BusinessException("绑定优惠券不存在");
        }
        int currentTotal = coupon.getTotalCount() == null ? 0 : coupon.getTotalCount();
        int nextTotal = dto.getStock() == null ? 0 : dto.getStock();
        // 与 CouponServiceImpl.updateCoupon 同理：只 set 规则字段，排除 remain_count，
        // 否则整行回写会把期间已被兑换掉的额度"复活" → 兑换券超发。
        couponMapper.update(null, new LambdaUpdateWrapper<Coupon>()
                .eq(Coupon::getId, couponId)
                .set(Coupon::getName, dto.getName())
                .set(Coupon::getType, dto.getCouponType())
                .set(Coupon::getValue, dto.getCouponValue())
                .set(Coupon::getMinAmount, dto.getCouponMinAmount() == null ? BigDecimal.ZERO : dto.getCouponMinAmount())
                .set(Coupon::getStartTime, dto.getStartTime())
                .set(Coupon::getEndTime, dto.getEndTime())
                .set(Coupon::getEachLimit, dto.getEachLimit() == null ? 1 : dto.getEachLimit()));
        // 总量变化以增量方式同步到 remain_count。
        couponMapper.adjustTotalCount(couponId, nextTotal, nextTotal - currentTotal);
    }

    private Coupon buildCouponTemplate(Coupon coupon, PointExchangeItemSaveDTO dto) {
        coupon.setName(dto.getName());
        coupon.setType(dto.getCouponType());
        coupon.setValue(dto.getCouponValue());
        coupon.setMinAmount(dto.getCouponMinAmount() == null ? BigDecimal.ZERO : dto.getCouponMinAmount());
        coupon.setStartTime(dto.getStartTime());
        coupon.setEndTime(dto.getEndTime());
        coupon.setEachLimit(dto.getEachLimit() == null ? 1 : dto.getEachLimit());
        return coupon;
    }

    private Page<PointExchangeItemVO> toExchangeItemVOPage(Page<PointExchangeItem> page) {
        Page<PointExchangeItemVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(page.getRecords().stream().map(this::toExchangeItemVO).toList());
        return voPage;
    }

    private PointAccountVO toAccountVO(PointAccount account) {
        PointAccountVO vo = new PointAccountVO();
        vo.setUserId(account.getUserId());
        vo.setBalance(safe(account.getBalance()));
        vo.setTotalEarned(safe(account.getTotalEarned()));
        vo.setTotalSpent(safe(account.getTotalSpent()));
        return vo;
    }

    private PointSignInVO toSignInVO(boolean signedIn, LocalDate signDate, Integer points, Integer continuousDays, Integer balance) {
        PointSignInVO vo = new PointSignInVO();
        vo.setSignedIn(signedIn);
        vo.setSignDate(signDate);
        vo.setPoints(points);
        vo.setContinuousDays(continuousDays);
        vo.setBalance(balance);
        return vo;
    }

    private PointExchangeItemVO toExchangeItemVO(PointExchangeItem item) {
        PointExchangeItemVO vo = PointVoMapper.INSTANCE.toExchangeItemVO(item);
        fillCouponRuleVO(vo, item.getCouponId());
        vo.setRuntimeStatus(resolveRuntimeStatus(item));
        return vo;
    }

    private String resolveRuntimeStatus(PointExchangeItem item) {
        if (!STATUS_ACTIVE.equals(item.getStatus())) {
            return RUNTIME_DISABLED;
        }
        LocalDateTime now = LocalDateTime.now();
        if (item.getStartTime() != null && now.isBefore(item.getStartTime())) {
            return RUNTIME_NOT_STARTED;
        }
        if (item.getEndTime() != null && now.isAfter(item.getEndTime())) {
            return RUNTIME_ENDED;
        }
        if (safe(item.getStock()) <= 0) {
            return RUNTIME_SOLD_OUT;
        }
        return RUNTIME_RUNNING;
    }

    private void fillCouponRuleVO(PointExchangeItemVO vo, Long couponId) {
        if (!TYPE_COUPON.equals(vo.getType()) || couponId == null) {
            return;
        }
        Coupon coupon = couponMapper.selectById(couponId);
        if (coupon == null) {
            return;
        }
        vo.setCouponType(coupon.getType());
        vo.setCouponValue(coupon.getValue());
        vo.setCouponMinAmount(coupon.getMinAmount());
    }

    private PointExchangeOrderVO toExchangeOrderVO(PointExchangeOrder order) {
        return PointVoMapper.INSTANCE.toExchangeOrderVO(order);
    }

    private int safe(Integer value) {
        return value == null ? 0 : value;
    }
}
