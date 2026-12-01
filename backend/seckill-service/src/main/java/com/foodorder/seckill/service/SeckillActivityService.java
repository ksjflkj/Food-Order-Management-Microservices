package com.foodorder.seckill.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.common.web.PageSupport;
import com.foodorder.seckill.client.MerchantInternalClient;
import com.foodorder.seckill.client.ProductInternalClient;
import com.foodorder.seckill.client.dto.ProductDishSnapshotDTO;
import com.foodorder.seckill.config.SeckillPublicActivityProperties;
import com.foodorder.seckill.config.SeckillProperties;
import com.foodorder.seckill.constant.SeckillStatus;
import com.foodorder.seckill.constant.SeckillAuditAction;
import com.foodorder.seckill.constant.SeckillWarmupStatus;
import com.foodorder.seckill.dto.SeckillActivityQueryDTO;
import com.foodorder.seckill.dto.SeckillActivitySaveDTO;
import com.foodorder.seckill.entity.SeckillActivity;
import com.foodorder.seckill.entity.SeckillActivityAudit;
import com.foodorder.seckill.mapper.SeckillActivityAuditMapper;
import com.foodorder.seckill.mapper.SeckillActivityMapper;
import com.foodorder.seckill.vo.SeckillActivityAuditVO;
import com.foodorder.seckill.vo.SeckillActivityVO;
import com.foodorder.seckill.validation.SeckillReasonNormalizer;
import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Collections;
import java.util.function.Supplier;

/**
 * 秒杀活动管理。
 */
@Service
@Slf4j
public class SeckillActivityService {
    private final SeckillActivityMapper activityMapper;
    private final MerchantInternalClient merchantInternalClient;
    private final ProductInternalClient productInternalClient;
    private final SeckillActivityAuditMapper auditMapper;
    private final SeckillActivityAssembler assembler;
    private final SeckillProperties properties;
    private final SeckillPublicActivityProperties publicActivityProperties;
    private final Clock clock;
    private final SeckillActivityCacheService cacheService;
    private final SeckillTerminationIntentTransactionService terminationIntents;
    private final SeckillTerminationIntentProcessor terminationProcessor;

    @org.springframework.beans.factory.annotation.Autowired
    public SeckillActivityService(
            SeckillActivityMapper activityMapper,
            MerchantInternalClient merchantInternalClient,
            ProductInternalClient productInternalClient,
            SeckillActivityAuditMapper auditMapper,
            SeckillActivityAssembler assembler,
            SeckillProperties properties,
            SeckillPublicActivityProperties publicActivityProperties,
            Clock clock,
            SeckillActivityCacheService cacheService,
            SeckillTerminationIntentTransactionService terminationIntents,
            SeckillTerminationIntentProcessor terminationProcessor) {
        this.activityMapper = activityMapper;
        this.merchantInternalClient = merchantInternalClient;
        this.productInternalClient = productInternalClient;
        this.auditMapper = auditMapper;
        this.assembler = assembler;
        this.properties = properties;
        this.publicActivityProperties = publicActivityProperties == null
                ? new SeckillPublicActivityProperties(100)
                : publicActivityProperties;
        this.clock = clock;
        this.cacheService = cacheService;
        this.terminationIntents = terminationIntents;
        this.terminationProcessor = terminationProcessor;
    }

    public SeckillActivityService(SeckillActivityMapper activityMapper, MerchantInternalClient merchantInternalClient,
            ProductInternalClient productInternalClient, SeckillActivityAuditMapper auditMapper,
            SeckillActivityAssembler assembler, SeckillProperties properties, Clock clock,
            SeckillActivityCacheService cacheService) {
        this(activityMapper, merchantInternalClient, productInternalClient, auditMapper, assembler, properties,
                new SeckillPublicActivityProperties(100), clock,
                cacheService, null, null);
    }

    public SeckillActivityService(SeckillActivityMapper activityMapper, MerchantInternalClient merchantInternalClient,
                                  ProductInternalClient productInternalClient, SeckillActivityAuditMapper auditMapper,
                                  SeckillActivityAssembler assembler, SeckillProperties properties, Clock clock) {
        this(activityMapper, merchantInternalClient, productInternalClient, auditMapper, assembler, properties,
                new SeckillPublicActivityProperties(100), clock,
                null, null, null);
    }

    public SeckillActivityService(SeckillActivityMapper activityMapper,
                                  MerchantInternalClient merchantInternalClient,
                                  ProductInternalClient productInternalClient,
                                  SeckillActivityAuditMapper auditMapper,
                                  SeckillActivityAssembler assembler,
                                  SeckillProperties properties,
                                  SeckillPublicActivityProperties publicActivityProperties,
                                  Clock clock) {
        this(activityMapper, merchantInternalClient, productInternalClient, auditMapper, assembler, properties,
                publicActivityProperties, clock, null, null, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Long createDraft(Long userId, SeckillActivitySaveDTO dto) {
        validateActivityInput(userId, dto);
        validateNormalizedWindow(dto);
        LocalDateTime now = LocalDateTime.now(clock);
        SeckillActivity activity = new SeckillActivity();
        copyEditable(dto, activity);
        activity.setAvailableStock(dto.getTotalStock());
        activity.setPerUserLimit(1);
        activity.setStatus(SeckillStatus.ACTIVITY_DRAFT);
        activity.setWarmedUp(0);
        activity.setWarmupStatus(SeckillWarmupStatus.PENDING);
        activity.setWarmupRetryCount(0);
        activity.setStockReservationStatus("PENDING");
        activity.setStockReservationRetryCount(0);
        activity.setStockReservedQuantity(0);
        activity.setStockReleasedQuantity(0);
        activity.setTerminalFenceStatus("OPEN");
        activity.setVersion(0);
        activity.setCreateTime(now);
        activity.setUpdateTime(now);
        activityMapper.insert(activity);
        audit(activity.getId(), SeckillAuditAction.CREATE, null, SeckillStatus.ACTIVITY_DRAFT,
                userId, "MERCHANT", null, now);
        return activity.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateDraft(Long userId, Long id, SeckillActivitySaveDTO dto) {
        requireVersion(dto == null ? null : dto.getVersion());
        SeckillActivity current = required(id);
        requireOwner(userId, current.getMerchantId());
        requireStatus(current, Set.of(SeckillStatus.ACTIVITY_DRAFT, SeckillStatus.ACTIVITY_REJECTED));
        if (dto == null || !current.getMerchantId().equals(dto.getMerchantId())) {
            throw new BusinessException(403, "不允许变更活动所属店铺");
        }
        validateActivityInput(userId, dto);
        validateNormalizedWindow(dto);
        int changed = activityMapper.updateEditable(id, current.getMerchantId(), dto.getDishId(), dto.getTitle(),
                dto.getSeckillPrice(), dto.getTotalStock(), seconds(dto.getStartTime()), seconds(dto.getEndTime()), dto.getVersion(),
                LocalDateTime.now(clock));
        if (changed == 0) {
            SeckillActivity latest = required(id);
            if (!isExactSuccessor(latest, dto.getVersion()) || !matchesUpdate(latest, dto)) conflict();
            return;
        }
        audit(id, SeckillAuditAction.UPDATE, current.getStatus(), current.getStatus(), userId, "MERCHANT", null,
                LocalDateTime.now(clock));
    }

    @Transactional(rollbackFor = Exception.class)
    public void submit(Long userId, Long id, Integer version) {
        requireVersion(version);
        SeckillActivity current = required(id);
        requireOwner(userId, current.getMerchantId());
        if (SeckillStatus.ACTIVITY_PENDING_REVIEW.equals(current.getStatus())) {
            requireExactSuccessor(current, version);
            return;
        }
        activityMapper.lockByDishId(current.getDishId());
        current = required(id);
        if (SeckillStatus.ACTIVITY_PENDING_REVIEW.equals(current.getStatus())) {
            requireExactSuccessor(current, version);
            return;
        }
        requireStatus(current, Set.of(SeckillStatus.ACTIVITY_DRAFT, SeckillStatus.ACTIVITY_REJECTED));
        validateForSubmission(id, current.getDishId(), current.getStartTime(), current.getEndTime());
        LocalDateTime now = LocalDateTime.now(clock);
        if (activityMapper.submit(id, version, now) == 0) {
            idempotentOrConflict(id, SeckillStatus.ACTIVITY_PENDING_REVIEW, version);
            return;
        }
        audit(id, SeckillAuditAction.SUBMIT, current.getStatus(), SeckillStatus.ACTIVITY_PENDING_REVIEW,
                userId, "MERCHANT", null, now);
    }

    @Transactional(rollbackFor = Exception.class)
    public void withdraw(Long userId, Long id, Integer version) {
        requireVersion(version);
        merchantTransition(userId, id, version, SeckillStatus.ACTIVITY_PENDING_REVIEW, SeckillStatus.ACTIVITY_DRAFT,
                SeckillAuditAction.WITHDRAW);
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long userId, Long id, Integer version) {
        requireVersion(version);
        SeckillActivity current = required(id);
        requireOwner(userId, current.getMerchantId());
        if (SeckillStatus.ACTIVITY_CANCELLED.equals(current.getStatus())) { requireExactSuccessor(current, version); return; }
        requireStatus(current, Set.of(SeckillStatus.ACTIVITY_DRAFT, SeckillStatus.ACTIVITY_REJECTED));
        LocalDateTime now = LocalDateTime.now(clock);
        if (activityMapper.cancel(id, version, now) == 0) { idempotentOrConflict(id, SeckillStatus.ACTIVITY_CANCELLED, version); return; }
        audit(id, SeckillAuditAction.CANCEL, current.getStatus(), SeckillStatus.ACTIVITY_CANCELLED,
                userId, "MERCHANT", null, now);
    }

    @Transactional(rollbackFor = Exception.class)
    public void approve(Long adminId, Long id, Integer version, String reason) {
        requireVersion(version);
        String normalized = normalizeReason(reason, null, "审核意见不能超过500字");
        adminReview(adminId, id, version, normalized, true);
    }

    @Transactional(rollbackFor = Exception.class)
    public void reject(Long adminId, Long id, Integer version, String reason) {
        requireVersion(version);
        String normalized = normalizeReason(reason, "驳回原因不能为空", "驳回原因不能超过500字");
        adminReview(adminId, id, version, normalized, false);
    }

    /** Blocks Redis reservations first, then persists the administrative termination and audit. */
    @Transactional(rollbackFor = Exception.class)
    public void terminate(Long adminId, Long id, Integer version, String reason) {
        requireVersion(version);
        String normalized = normalizeReason(reason, "终止原因不能为空", "终止原因不能超过500字");

        if (terminationIntents != null) {
            com.foodorder.seckill.entity.SeckillTerminationIntent intent =
                    terminationIntents.create(id, version, adminId, normalized);
            terminationProcessor.processNow(intent);
            return;
        }

        SeckillActivity current = required(id);
        if (SeckillStatus.ACTIVITY_TERMINATED.equals(current.getStatus())) {
            requireExactSuccessor(current, version);
            if (!matchesAdminOutcome(current, adminId, normalized)) conflict();
            forceRedis(id, SeckillStatus.ACTIVITY_TERMINATED);
            return;
        }
        requireStatus(current, Set.of(SeckillStatus.ACTIVITY_APPROVED, SeckillStatus.ACTIVITY_READY,
                SeckillStatus.ACTIVITY_RUNNING));
        if ("PROCESSING".equals(current.getStockReservationStatus())) {
            conflict();
        }
        forceRedis(id, SeckillStatus.ACTIVITY_TERMINATED);
        LocalDateTime now = LocalDateTime.now(clock);
        int changed;
        try {
            changed = activityMapper.terminate(id, version, adminId, now, normalized);
        } catch (RuntimeException ex) {
            forceRedisQuietly(id, current.getStatus());
            throw ex;
        }
        if (changed == 0) {
            SeckillActivity latest;
            try {
                latest = requiredCurrent(id);
            } catch (RuntimeException ex) {
                forceRedisQuietly(id, current.getStatus());
                throw ex;
            }
            if (!SeckillStatus.ACTIVITY_TERMINATED.equals(latest.getStatus())
                    || !isExactSuccessor(latest, version)
                    || !matchesAdminOutcome(latest, adminId, normalized)) {
                restoreRedis(id, latest.getStatus());
                conflict();
            }
            return;
        }
        try {
            audit(id, SeckillAuditAction.TERMINATE, current.getStatus(), SeckillStatus.ACTIVITY_TERMINATED,
                    adminId, "ADMIN", normalized, now);
        } catch (RuntimeException ex) {
            forceRedisQuietly(id, current.getStatus());
            throw ex;
        }
    }

    private void forceRedis(Long id, String status) {
        if (cacheService != null) cacheService.forceStatus(id, status);
    }

    private void restoreRedis(Long id, String status) {
        if (cacheService != null) cacheService.restoreStatus(id, status);
    }

    private void forceRedisQuietly(Long id, String status) {
        try { restoreRedis(id, status); }
        catch (RuntimeException ex) {
            log.error("Seckill termination Redis reconciliation failed activityId={} targetStatus={}", id, status, ex);
        }
    }

    private void adminReview(Long adminId, Long id, Integer version, String reason, boolean approved) {
        String target = approved ? SeckillStatus.ACTIVITY_APPROVED : SeckillStatus.ACTIVITY_REJECTED;
        SeckillActivity current = required(id);
        if (target.equals(current.getStatus())) {
            requireExactSuccessor(current, version);
            if (!java.util.Objects.equals(current.getReviewerId(), adminId)
                    || !java.util.Objects.equals(current.getReviewReason(), reason)) conflict();
            return;
        }
        requireStatus(current, Set.of(SeckillStatus.ACTIVITY_PENDING_REVIEW));
        LocalDateTime now = LocalDateTime.now(clock);
        int changed = approved ? activityMapper.approve(id, version, adminId, now, reason)
                : activityMapper.reject(id, version, adminId, now, reason);
        if (changed == 0) {
            SeckillActivity latest = required(id);
            if (!target.equals(latest.getStatus()) || !isExactSuccessor(latest, version)
                    || !matchesAdminOutcome(latest, adminId, reason)) conflict();
            return;
        }
        audit(id, approved ? SeckillAuditAction.APPROVE : SeckillAuditAction.REJECT,
                SeckillStatus.ACTIVITY_PENDING_REVIEW, target, adminId, "ADMIN", reason, now);
    }

    private void merchantTransition(Long userId, Long id, Integer version, String expected, String target, String action) {
        SeckillActivity current = required(id);
        requireOwner(userId, current.getMerchantId());
        if (target.equals(current.getStatus())) { requireExactSuccessor(current, version); return; }
        requireStatus(current, Set.of(expected));
        LocalDateTime now = LocalDateTime.now(clock);
        if (activityMapper.transition(id, expected, target, version, now) == 0) { idempotentOrConflict(id, target, version); return; }
        audit(id, action, expected, target, userId, "MERCHANT", null, now);
    }

    public Page<SeckillActivityVO> pageMerchant(Long userId, SeckillActivityQueryDTO query) {
        SeckillActivityQueryDTO safe = query == null ? new SeckillActivityQueryDTO() : query;
        rejectDishNameFilter(safe);
        List<Long> owned = dependencyData(() -> merchantInternalClient.listActiveMerchantIds(userId));
        if (safe.getMerchantId() != null && !owned.contains(safe.getMerchantId())) throw new BusinessException(403, "无权操作该店铺");
        if (owned.isEmpty()) return new Page<>(PageSupport.current(safe.getCurrent()), PageSupport.size(safe.getSize()), 0);
        return page(safe, safe.getMerchantId() == null ? owned : List.of(safe.getMerchantId()));
    }

    public SeckillActivityVO merchantDetail(Long userId, Long id) {
        SeckillActivity activity = required(id);
        requireOwner(userId, activity.getMerchantId());
        return detail(activity);
    }

    public Page<SeckillActivityVO> pageAdmin(SeckillActivityQueryDTO query) {
        SeckillActivityQueryDTO safe = query == null ? new SeckillActivityQueryDTO() : query;
        rejectDishNameFilter(safe);
        return page(safe, null);
    }

    public SeckillActivityVO adminDetail(Long id) { return detail(required(id)); }

    private Page<SeckillActivityVO> page(SeckillActivityQueryDTO query, List<Long> merchantIds) {
        LambdaQueryWrapper<SeckillActivity> wrapper = new LambdaQueryWrapper<SeckillActivity>()
                .in(merchantIds != null, SeckillActivity::getMerchantId, merchantIds)
                .eq(query.getMerchantId() != null, SeckillActivity::getMerchantId, query.getMerchantId())
                .eq(query.getStatus() != null && !query.getStatus().isBlank(), SeckillActivity::getStatus, query.getStatus())
                .ge(query.getStartFrom() != null, SeckillActivity::getStartTime, query.getStartFrom())
                .le(query.getStartTo() != null, SeckillActivity::getStartTime, query.getStartTo())
                .orderByDesc(SeckillActivity::getCreateTime).orderByDesc(SeckillActivity::getId);
        Page<SeckillActivity> entityPage = activityMapper.selectPage(
                new Page<>(PageSupport.current(query.getCurrent()), PageSupport.size(query.getSize())), wrapper);
        Page<SeckillActivityVO> result = new Page<>(entityPage.getCurrent(), entityPage.getSize(), entityPage.getTotal());
        result.setRecords(assembler.assemble(entityPage.getRecords(), Collections.emptyMap()));
        return result;
    }

    private SeckillActivityVO detail(SeckillActivity activity) {
        List<SeckillActivityAudit> audits = auditMapper.selectLatestByActivityId(
                activity.getId(), SeckillActivityAuditMapper.DETAIL_AUDIT_LIMIT);
        if (audits == null || audits.isEmpty()) {
            audits = List.of();
        } else {
            audits = new java.util.ArrayList<>(audits);
            Collections.reverse(audits);
        }
        List<SeckillActivityAuditVO> auditVOs = audits.stream().map(this::toAuditVO).toList();
        return assembler.assemble(List.of(activity), Map.of(activity.getId(), auditVOs)).get(0);
    }

    private SeckillActivityAuditVO toAuditVO(SeckillActivityAudit source) {
        SeckillActivityAuditVO vo = new SeckillActivityAuditVO();
        vo.setId(source.getId()); vo.setActivityId(source.getActivityId()); vo.setAction(source.getAction());
        vo.setFromStatus(source.getFromStatus()); vo.setToStatus(source.getToStatus()); vo.setOperatorId(source.getOperatorId());
        vo.setOperatorRole(source.getOperatorRole()); vo.setReason(source.getReason()); vo.setCreateTime(source.getCreateTime());
        return vo;
    }

    private void requireOwner(Long userId, Long merchantId) {
        List<Long> owned = dependencyData(() -> merchantInternalClient.listActiveMerchantIds(userId));
        if (!owned.contains(merchantId)) throw new BusinessException(403, "无权操作该店铺");
    }

    private SeckillActivity required(Long id) {
        SeckillActivity activity = activityMapper.selectById(id);
        if (activity == null) throw new BusinessException("活动不存在");
        return activity;
    }

    private SeckillActivity requiredCurrent(Long id) {
        SeckillActivity activity = activityMapper.selectByIdForUpdate(id);
        if (activity == null) throw new BusinessException("活动不存在");
        return activity;
    }

    private static void requireStatus(SeckillActivity activity, Set<String> statuses) {
        if (!statuses.contains(activity.getStatus())) conflict();
    }

    private void idempotentOrConflict(Long id, String target, Integer requestVersion) {
        SeckillActivity latest = required(id);
        if (target.equals(latest.getStatus()) && Integer.valueOf(requestVersion + 1).equals(latest.getVersion())) return;
        conflict();
    }

    private static void requireExactSuccessor(SeckillActivity latest, Integer requestVersion) {
        if (!isExactSuccessor(latest, requestVersion)) conflict();
    }

    private static boolean isExactSuccessor(SeckillActivity latest, Integer requestVersion) {
        return Integer.valueOf(requestVersion + 1).equals(latest.getVersion());
    }

    private static void requireVersion(Integer version) {
        if (version == null) throw new BusinessException(400, "版本号不能为空");
        if (version < 0 || version == Integer.MAX_VALUE) throw new BusinessException(400, "版本号非法");
    }

    private static boolean matchesUpdate(SeckillActivity a, SeckillActivitySaveDTO d) {
        return java.util.Objects.equals(a.getMerchantId(), d.getMerchantId())
                && java.util.Objects.equals(a.getDishId(), d.getDishId())
                && java.util.Objects.equals(a.getTitle(), d.getTitle())
                && a.getSeckillPrice() != null && d.getSeckillPrice() != null
                && a.getSeckillPrice().compareTo(d.getSeckillPrice()) == 0
                && java.util.Objects.equals(a.getTotalStock(), d.getTotalStock())
                && java.util.Objects.equals(a.getAvailableStock(), d.getTotalStock())
                && Integer.valueOf(1).equals(a.getPerUserLimit())
                && java.util.Objects.equals(a.getStartTime(), seconds(d.getStartTime()))
                && java.util.Objects.equals(a.getEndTime(), seconds(d.getEndTime()));
    }

    private static boolean matchesAdminOutcome(SeckillActivity a, Long adminId, String reason) {
        return java.util.Objects.equals(a.getReviewerId(), adminId) && java.util.Objects.equals(a.getReviewReason(), reason);
    }

    private static LocalDateTime seconds(LocalDateTime value) { return value == null ? null : value.withNano(0); }

    private static void validateNormalizedWindow(SeckillActivitySaveDTO dto) {
        LocalDateTime start = seconds(dto.getStartTime());
        LocalDateTime end = seconds(dto.getEndTime());
        if (start == null || end == null || !end.isAfter(start)) {
            throw new BusinessException(400, "活动结束时间必须晚于开始时间");
        }
    }

    private static void conflict() { throw new BusinessException(409, "活动状态已变化，请刷新后重试"); }

    private void audit(Long activityId, String action, String from, String to, Long operatorId,
                       String role, String reason, LocalDateTime now) {
        SeckillActivityAudit audit = new SeckillActivityAudit();
        audit.setActivityId(activityId); audit.setAction(action); audit.setFromStatus(from); audit.setToStatus(to);
        audit.setOperatorId(operatorId); audit.setOperatorRole(role); audit.setReason(reason); audit.setCreateTime(now);
        auditMapper.insert(audit);
    }

    private static String normalizeReason(String value, String requiredMessage, String tooLongMessage) {
        String normalized = SeckillReasonNormalizer.normalize(value);
        if (normalized == null) {
            if (requiredMessage != null) throw new BusinessException(requiredMessage);
            return null;
        }
        if (SeckillReasonNormalizer.codePointLength(normalized) > 500) {
            throw new BusinessException(tooLongMessage);
        }
        return normalized;
    }

    private static void rejectDishNameFilter(SeckillActivityQueryDTO query) {
        if (query.getDishName() != null && !query.getDishName().isBlank()) {
            throw new BusinessException(400, "暂不支持按菜品名称筛选");
        }
    }

    private static void copyEditable(SeckillActivitySaveDTO dto, SeckillActivity activity) {
        activity.setMerchantId(dto.getMerchantId()); activity.setDishId(dto.getDishId()); activity.setTitle(dto.getTitle());
        activity.setSeckillPrice(dto.getSeckillPrice()); activity.setTotalStock(dto.getTotalStock());
        activity.setStartTime(seconds(dto.getStartTime())); activity.setEndTime(seconds(dto.getEndTime()));
    }

    /**
     * 校验创建或编辑活动所需的外部归属关系与业务约束。
     *
     * @return 已通过校验的菜品快照，供命令层保存快照字段或继续处理
     */
    public ProductDishSnapshotDTO validateActivityInput(
            Long userId,
            SeckillActivitySaveDTO dto) {
        validateLocalActivityInput(userId, dto);
        List<Long> merchantIds = dependencyData(
                () -> merchantInternalClient.listActiveMerchantIds(userId));
        if (!merchantIds.contains(dto.getMerchantId())) {
            throw new BusinessException(403, "无权操作该店铺");
        }

        List<Long> dishIds = List.of(dto.getDishId());
        List<ProductDishSnapshotDTO> dishes = dependencyData(
                () -> productInternalClient.listDishes(dishIds));
        ProductDishSnapshotDTO dish = dishes.stream()
                .filter(item -> item != null && dto.getDishId().equals(item.getId()))
                .findFirst()
                .orElseThrow(() -> new BusinessException("菜品不存在"));
        if (!dto.getMerchantId().equals(dish.getMerchantId())) {
            throw new BusinessException(403, "菜品不属于当前店铺");
        }
        if (!Integer.valueOf(1).equals(dish.getStatus())) {
            throw new BusinessException("只能选择已上架菜品");
        }
        if (dto.getSeckillPrice() == null
                || dish.getPrice() == null
                || dto.getSeckillPrice().signum() <= 0
                || dto.getSeckillPrice().compareTo(dish.getPrice()) >= 0) {
            throw new BusinessException("秒杀价必须大于0且低于菜品原价");
        }
        if (dto.getTotalStock() == null
                || dto.getTotalStock() < 1
                || dto.getTotalStock() > properties.maxActivityStock()) {
            throw new BusinessException("秒杀库存必须在1到" + properties.maxActivityStock() + "之间");
        }
        if (dto.getStartTime() == null
                || dto.getEndTime() == null
                || !dto.getEndTime().isAfter(dto.getStartTime())) {
            throw new BusinessException("活动结束时间必须晚于开始时间");
        }
        return dish;
    }

    private void validateLocalActivityInput(Long userId, SeckillActivitySaveDTO dto) {
        if (dto == null) {
            throw new BusinessException("活动参数不能为空");
        }
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        if (dto.getMerchantId() == null) {
            throw new BusinessException("商家ID不能为空");
        }
        if (dto.getDishId() == null) {
            throw new BusinessException("菜品ID不能为空");
        }
    }

    /** 校验提交审核时的最小提前量与占用活动时间冲突。 */
    public void validateForSubmission(
            Long currentActivityId,
            Long dishId,
            LocalDateTime startTime,
            LocalDateTime endTime) {
        Duration leadTime = properties.minReviewLeadTime();
        LocalDateTime earliestStartTime = LocalDateTime.now(clock).plus(leadTime);
        if (startTime == null || startTime.isBefore(earliestStartTime)) {
            // 提前量配置为 0 时只要求开始时间不早于当前时间，此时按提前量措辞会读作“提前0分钟”。
            throw new BusinessException(leadTime.isZero()
                    ? "活动开始时间不能早于当前时间"
                    : "活动开始时间必须至少提前" + leadTime.toMinutes() + "分钟提交审核");
        }
        long overlapCount = activityMapper.countOverlappingActivities(
                dishId, startTime, endTime, currentActivityId);
        if (overlapCount > 0) {
            throw new BusinessException(409, "同一菜品存在时间重叠的秒杀活动");
        }
    }

    private <T> T dependencyData(Supplier<Result<T>> request) {
        Result<T> result;
        try {
            result = request.get();
        } catch (FeignException exception) {
            throw new BusinessException(503, "依赖服务暂时不可用");
        }
        if (result != null && result.getCode() == 413) {
            throw BusinessException.fromResult(result, "名下门店数量超过分页收集上限");
        }
        if (result == null || result.getCode() != 200 || result.getData() == null) {
            throw new BusinessException(503, "依赖服务暂时不可用");
        }
        return result.getData();
    }

    public SeckillActivity getById(Long activityId) {
        SeckillActivity activity = activityMapper.selectById(activityId);
        if (activity == null) {
            throw new BusinessException("活动不存在");
        }
        return activity;
    }

    public List<SeckillActivityVO> listUserVisible(String merchantName) {
        String normalizedMerchantName = merchantName == null || merchantName.isBlank()
                ? null : merchantName.trim();
        List<SeckillActivity> activities = activityMapper.selectUserVisibleActivities(
                normalizedMerchantName, LocalDateTime.now(clock), publicActivityProperties.visibleLimit());
        return assembler.assemble(activities, Collections.emptyMap());
    }
}
