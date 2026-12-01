package com.foodorder.marketing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.common.web.PageSupport;
import com.foodorder.marketing.client.MerchantInternalClient;
import com.foodorder.marketing.config.ActivityBrowseProperties;
import com.foodorder.marketing.dto.ActivitySaveDTO;
import com.foodorder.marketing.dto.AdminActivityQueryDTO;
import com.foodorder.marketing.entity.Activity;
import com.foodorder.marketing.mapper.ActivityMapper;
import com.foodorder.marketing.service.ActivityCache;
import com.foodorder.marketing.service.ActivityService;
import com.foodorder.marketing.vo.ActivityVO;
import com.foodorder.marketing.vo.PromotionSnapshotVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class ActivityServiceImpl implements ActivityService {
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String RUNTIME_NOT_STARTED = "NOT_STARTED";
    private static final String RUNTIME_RUNNING = "RUNNING";
    private static final String RUNTIME_ENDED = "ENDED";
    private static final String RUNTIME_DISABLED = "DISABLED";
    private static final int MONEY_SCALE = 2;

    private final ActivityMapper activityMapper;
    private final ObjectMapper objectMapper;
    private final MerchantInternalClient merchantInternalClient;
    private final ActivityCache activityCache;
    private final ActivityBrowseProperties activityBrowseProperties;

    public ActivityServiceImpl(ActivityMapper activityMapper, ObjectMapper objectMapper, MerchantInternalClient merchantInternalClient) {
        this(activityMapper, objectMapper, merchantInternalClient, null, new ActivityBrowseProperties(100));
    }

    // 活动缓存作为可空依赖：既有单测用上面的三参构造器，缓存行为可整体关闭
    @Autowired
    public ActivityServiceImpl(
            ActivityMapper activityMapper,
            ObjectMapper objectMapper,
            MerchantInternalClient merchantInternalClient,
            ActivityCache activityCache,
            ActivityBrowseProperties activityBrowseProperties) {
        this.activityMapper = activityMapper;
        this.objectMapper = objectMapper;
        this.merchantInternalClient = merchantInternalClient;
        this.activityCache = activityCache;
        this.activityBrowseProperties = activityBrowseProperties == null
                ? new ActivityBrowseProperties(100)
                : activityBrowseProperties;
    }

    public ActivityServiceImpl(
            ActivityMapper activityMapper,
            ObjectMapper objectMapper,
            MerchantInternalClient merchantInternalClient,
            ActivityCache activityCache) {
        this(activityMapper, objectMapper, merchantInternalClient, activityCache,
                new ActivityBrowseProperties(100));
    }

    @Override
    public void createActivity(ActivitySaveDTO dto) {
        requireActivity(dto);

        Activity activity = new Activity();
        activity.setName(dto.getName());
        activity.setDescription(dto.getDescription());
        activity.setRules(dto.getRules());
        activity.setStartTime(dto.getStartTime());
        activity.setEndTime(dto.getEndTime());
        activity.setMerchantId(dto.getMerchantId());
        activity.setStatus(STATUS_ACTIVE);
        activityMapper.insert(activity);
        // merchantId 为空 = 平台活动，evictMerchant 内部转失效平台 key
        if (activityCache != null) {
            activityCache.evictMerchant(dto.getMerchantId());
        }
    }

    @Override
    public void updateActivity(Long id, ActivitySaveDTO dto) {
        requireActivity(dto);
        Activity activity = requireActivity(id);

        Long previousMerchantId = activity.getMerchantId();
        activity.setName(dto.getName());
        activity.setDescription(dto.getDescription());
        activity.setRules(dto.getRules());
        activity.setStartTime(dto.getStartTime());
        activity.setEndTime(dto.getEndTime());
        activity.setMerchantId(dto.getMerchantId());
        activityMapper.updateById(activity);
        // 活动可能被挪到别的商家（甚至平台）：旧、新归属两层 key 都要失效
        if (activityCache != null) {
            activityCache.evictMerchant(dto.getMerchantId());
            if (!Objects.equals(previousMerchantId, dto.getMerchantId())) {
                activityCache.evictMerchant(previousMerchantId);
            }
        }
    }

    @Override
    public void deleteActivity(Long id) {
        Activity activity = requireActivity(id);
        activityMapper.deleteById(id);
        if (activityCache != null) {
            activityCache.evictMerchant(activity.getMerchantId());
        }
    }

    @Override
    public Page<ActivityVO> pageMerchantActivities(Long userId, AdminActivityQueryDTO dto) {
        AdminActivityQueryDTO safeDto = dto == null ? new AdminActivityQueryDTO() : dto;
        requireMerchantOwner(userId, safeDto.getMerchantId());
        return pageAdminActivities(safeDto);
    }

    @Override
    public void createMerchantActivity(Long userId, ActivitySaveDTO dto) {
        requireActivity(dto);
        requireMerchantOwner(userId, dto.getMerchantId());
        createActivity(dto);
    }

    @Override
    public void updateMerchantActivity(Long userId, Long id, ActivitySaveDTO dto) {
        requireActivity(dto);
        Activity existing = requireActivity(id);
        requireMerchantOwner(userId, existing.getMerchantId());
        requireMerchantOwner(userId, dto.getMerchantId());
        updateActivity(id, dto);
    }

    @Override
    public void deleteMerchantActivity(Long userId, Long id) {
        Activity existing = requireActivity(id);
        requireMerchantOwner(userId, existing.getMerchantId());
        deleteActivity(id);
    }

    @Override
    public Page<ActivityVO> pageAdminActivities(AdminActivityQueryDTO dto) {
        Page<Activity> page = new Page<>(PageSupport.current(dto.getCurrent()), PageSupport.size(dto.getSize()));
        LambdaQueryWrapper<Activity> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(dto.getName())) {
            wrapper.like(Activity::getName, dto.getName());
        }
        if (dto.getMerchantId() != null) {
            wrapper.eq(Activity::getMerchantId, dto.getMerchantId());
        }
        applyRuntimeStatusFilter(wrapper, dto.getRuntimeStatus());
        wrapper.orderByDesc(Activity::getCreateTime);
        activityMapper.selectPage(page, wrapper);

        Page<ActivityVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(page.getRecords().stream().map(this::toActivityVO).toList());
        return voPage;
    }

    @Override
    public List<ActivityVO> getActiveActivities(Long merchantId) {
        List<ActivityVO> platform = loadPlatformActivities();
        if (merchantId == null) {
            return platform;
        }
        List<ActivityVO> merchantSpecific = loadMerchantActivities(merchantId);
        List<ActivityVO> merged = new ArrayList<>(platform.size() + merchantSpecific.size());
        merged.addAll(platform);
        merged.addAll(merchantSpecific);
        // 原 SQL 按 createTime 倒序；VO 不携带 createTime，用同向自增的 id 近似
        merged.sort(Comparator.comparing(ActivityVO::getId,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return merged;
    }

    private List<ActivityVO> loadPlatformActivities() {
        if (activityCache != null) {
            ActivityCache.Lookup lookup = activityCache.loadPlatform();
            if (lookup instanceof ActivityCache.Lookup.Hit hit) {
                return filterRunning(hit.activities());
            }
        }
        List<ActivityVO> activities = queryActiveActivities(null);
        if (activityCache != null) {
            activityCache.storePlatform(activities);
        }
        return activities;
    }

    private List<ActivityVO> loadMerchantActivities(Long merchantId) {
        if (activityCache != null) {
            ActivityCache.Lookup lookup = activityCache.loadMerchant(merchantId);
            if (lookup instanceof ActivityCache.Lookup.Hit hit) {
                return filterRunning(hit.activities());
            }
        }
        List<ActivityVO> activities = queryActiveActivities(merchantId);
        if (activityCache != null) {
            activityCache.storeMerchant(merchantId, activities);
        }
        return activities;
    }

    /**
     * 缓存快照的时间窗会随时间推移失效：已结束/未开始的活动在这里剔除，
     * 保证折扣计算不会用到过期的活动（多减钱）；runtimeStatus 是快照写入时算的，
     * 过滤后一律重设为 RUNNING。
     */
    private List<ActivityVO> filterRunning(List<ActivityVO> activities) {
        LocalDateTime now = LocalDateTime.now();
        return (activities == null ? List.<ActivityVO>of() : activities).stream()
                .filter(vo -> STATUS_ACTIVE.equals(vo.getStatus()))
                .filter(vo -> vo.getStartTime() == null || !now.isBefore(vo.getStartTime()))
                .filter(vo -> vo.getEndTime() == null || !now.isAfter(vo.getEndTime()))
                .peek(vo -> vo.setRuntimeStatus(RUNTIME_RUNNING))
                .limit(activityBrowseProperties.publicLimit())
                .toList();
    }

    private List<ActivityVO> queryActiveActivities(Long merchantId) {
        LocalDateTime now = LocalDateTime.now();
        List<Activity> activities = activityMapper.selectActiveActivities(
                merchantId, now, activityBrowseProperties.publicLimit());
        return (activities == null ? List.<Activity>of() : activities)
                .stream().map(this::toActivityVO).toList();
    }

    @Override
    public BigDecimal calculateDiscount(BigDecimal orderAmount, Long merchantId) {
        if (orderAmount == null || orderAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }

        return selectDiscount(orderAmount, getActiveActivities(merchantId)).discount();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PromotionSnapshotVO calculateDiscountSnapshot(BigDecimal orderAmount, Long merchantId) {
        if (orderAmount == null || orderAmount.signum() < 0 || orderAmount.stripTrailingZeros().scale() > MONEY_SCALE) {
            throw new BusinessException("商品金额必须非负且最多两位小数");
        }
        // 新报价绕过浏览缓存，两个有界查询仍沿用既有排序和最大优惠选择规则。
        List<ActivityVO> activities = new ArrayList<>(queryActiveActivities(null));
        if (merchantId != null) { activities.addAll(queryActiveActivities(merchantId)); }
        activities.sort(Comparator.comparing(ActivityVO::getId, Comparator.nullsLast(Comparator.reverseOrder())));
        SelectedDiscount selected = selectDiscount(orderAmount, activities);
        if (selected.activity() == null) {
            return PromotionSnapshotFactory.create("ACTIVITY", null, null, BigDecimal.ZERO);
        }
        if (selected.discount().stripTrailingZeros().scale() > MONEY_SCALE || selected.threshold().stripTrailingZeros().scale() > MONEY_SCALE) {
            throw new BusinessException(409, "活动规则金额精度无效，请重新配置");
        }
        ActivityVO activity = selected.activity();
        return PromotionSnapshotFactory.create("ACTIVITY", activity.getId(), activity.getMerchantId(), selected.discount(),
                PromotionSnapshotFactory.money(selected.threshold()), PromotionSnapshotFactory.money(selected.discount()),
                String.valueOf(activity.getStartTime()), String.valueOf(activity.getEndTime()), activity.getStatus());
    }

    private SelectedDiscount selectDiscount(BigDecimal orderAmount, List<ActivityVO> activities) {
        SelectedDiscount selected = new SelectedDiscount(null, null, BigDecimal.ZERO);
        for (ActivityVO activity : activities) {
            for (Map<String, Object> rule : parseRules(activity.getRules())) {
                BigDecimal threshold = toBigDecimal(rule.get("threshold"));
                BigDecimal reduce = toBigDecimal(rule.get("reduce"));
                // reduce < threshold 这道栅栏在读侧也要有：写侧校验只拦新配置，
                // 库里**已经存在**的 reduce >= threshold 旧规则不会因此失效，
                // 没有这一行它们会继续把订单减到 0 元，而修复只能靠数据订正。
                if (threshold != null && reduce != null
                        && reduce.compareTo(threshold) < 0
                        && orderAmount.compareTo(threshold) >= 0
                        && reduce.compareTo(selected.discount()) > 0) {
                    selected = new SelectedDiscount(activity, threshold, reduce);
                }
            }
        }
        return selected;
    }

    private record SelectedDiscount(ActivityVO activity, BigDecimal threshold, BigDecimal discount) { }

    private Activity requireActivity(Long id) {
        Activity activity = activityMapper.selectById(id);
        if (activity == null) {
            throw new BusinessException("活动不存在");
        }
        return activity;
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

    private void requireActivity(ActivitySaveDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getName())) {
            throw new BusinessException("活动名称不能为空");
        }
        if (!StringUtils.hasText(dto.getRules())) {
            throw new BusinessException("活动规则不能为空");
        }
        requireRules(dto.getRules());
        if (dto.getStartTime() == null || dto.getEndTime() == null || !dto.getEndTime().isAfter(dto.getStartTime())) {
            throw new BusinessException("活动有效期非法");
        }
    }

    /**
     * 校验规则的**内容**，而不只是「能解析成非空数组」。
     *
     * <p>原实现只看名称/规则非空/时间窗，threshold 与 reduce 的值完全不校验：
     * 一条 {@code [{"threshold":10,"reduce":100}]} 就能让满 10 元的订单减到 0 元。
     * order-service 侧有 {@code .min(totalAmount)} 与 {@code .max(ZERO)} 兜底，所以不会出现负数金额，
     * 但 **0 元单是可达的**；且平台级活动（merchantId 为 null）对所有商家生效，配错一次就是全站免单。
     * 缺 key 的规则（如 {@code [{}]}）原本也能存进去，之后静默不生效——表现为"活动明明在跑却没优惠"。
     */
    private void requireRules(String rules) {
        List<Map<String, Object>> parsed = parseRules(rules);
        if (parsed.isEmpty()) {
            throw new BusinessException("活动规则格式非法");
        }
        for (Map<String, Object> rule : parsed) {
            BigDecimal threshold = toBigDecimal(rule.get("threshold"));
            BigDecimal reduce = toBigDecimal(rule.get("reduce"));
            if (threshold == null || reduce == null) {
                throw new BusinessException("活动规则必须包含合法的 threshold 与 reduce");
            }
            requireMoneyScale(threshold, "活动门槛金额");
            requireMoneyScale(reduce, "活动优惠金额");
            if (threshold.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException("活动门槛金额必须大于0");
            }
            if (reduce.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException("活动优惠金额必须大于0");
            }
            // 必须**严格**小于：reduce == threshold 时，金额刚好等于门槛的订单会被减到 0 元。
            // 有了这条，activity 单独作用时恒有 reduce < threshold <= orderAmount，实付必然 > 0。
            if (reduce.compareTo(threshold) >= 0) {
                throw new BusinessException("活动优惠金额必须小于门槛金额，否则可产生0元订单");
            }
        }
    }

    private void requireMoneyScale(BigDecimal value, String field) {
        if (value.stripTrailingZeros().scale() > MONEY_SCALE) {
            throw new BusinessException(field + "最多保留两位小数");
        }
    }

    private List<Map<String, Object>> parseRules(String rules) {
        try {
            List<Map<String, Object>> parsed = objectMapper.readValue(rules, new TypeReference<>() {
            });
            return parsed == null ? List.of() : parsed;
        } catch (Exception e) {
            return List.of();
        }
    }

    private BigDecimal toBigDecimal(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return new BigDecimal(value.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private ActivityVO toActivityVO(Activity activity) {
        ActivityVO vo = new ActivityVO();
        vo.setId(activity.getId());
        vo.setName(activity.getName());
        vo.setDescription(activity.getDescription());
        vo.setRules(activity.getRules());
        vo.setStartTime(activity.getStartTime());
        vo.setEndTime(activity.getEndTime());
        vo.setMerchantId(activity.getMerchantId());
        vo.setMerchantName(activity.getMerchantId() == null ? null : "商家#" + activity.getMerchantId());
        vo.setStatus(activity.getStatus());
        vo.setRuntimeStatus(resolveRuntimeStatus(activity.getStatus(), activity.getStartTime(), activity.getEndTime()));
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

    private void applyRuntimeStatusFilter(LambdaQueryWrapper<Activity> wrapper, String runtimeStatus) {
        if (!StringUtils.hasText(runtimeStatus)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        switch (runtimeStatus) {
            case RUNTIME_NOT_STARTED -> wrapper.eq(Activity::getStatus, STATUS_ACTIVE)
                    .gt(Activity::getStartTime, now);
            case RUNTIME_RUNNING -> wrapper.eq(Activity::getStatus, STATUS_ACTIVE)
                    .le(Activity::getStartTime, now)
                    .ge(Activity::getEndTime, now);
            case RUNTIME_ENDED -> wrapper.eq(Activity::getStatus, STATUS_ACTIVE)
                    .lt(Activity::getEndTime, now);
            case RUNTIME_DISABLED -> wrapper.ne(Activity::getStatus, STATUS_ACTIVE);
            default -> {
            }
        }
    }
}
