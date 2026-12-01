package com.foodorder.review.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.review.client.MerchantInternalClient;
import com.foodorder.review.client.OrderInternalClient;
import com.foodorder.review.client.UserInternalClient;
import com.foodorder.review.client.dto.MerchantRatingUpdateDTO;
import com.foodorder.review.client.dto.OrderReviewableDTO;
import com.foodorder.review.config.MerchantReviewInsightProperties;
import com.foodorder.review.config.MerchantReviewListProperties;
import com.foodorder.review.dto.AdminReviewQueryDTO;
import com.foodorder.review.dto.MerchantReviewIssue;
import com.foodorder.review.dto.ReviewSaveDTO;
import com.foodorder.review.dto.UserReviewQueryDTO;
import com.foodorder.review.entity.Review;
import com.foodorder.review.mapper.ReviewMapper;
import com.foodorder.review.service.MerchantReviewCache;
import com.foodorder.review.service.ReviewService;
import com.foodorder.review.vo.MerchantReviewInsightsVO;
import com.foodorder.review.vo.MerchantReviewReplyDraftContextVO;
import com.foodorder.review.vo.ReviewVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.function.LongSupplier;

@Service
@Slf4j
public class ReviewServiceImpl implements ReviewService {
    private static final int STATUS_VISIBLE = 1;
    private static final int STATUS_BLOCKED = 0;
    private static final int DEFAULT_PUBLIC_REVIEW_LIMIT = 100;
    private static final Duration DEFAULT_ASSISTANT_INSIGHT_DEADLINE = Duration.ofSeconds(4);
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final ReviewMapper reviewMapper;
    private final OrderInternalClient orderInternalClient;
    private final MerchantInternalClient merchantInternalClient;
    private final MerchantReviewCache reviewCache;
    private final ReviewQueryAssembler queryAssembler;
    private final MerchantReviewAssistantQuery assistantQuery;

    public ReviewServiceImpl(
            ReviewMapper reviewMapper,
            OrderInternalClient orderInternalClient,
            UserInternalClient userInternalClient,
            MerchantInternalClient merchantInternalClient
    ) {
        this(reviewMapper, orderInternalClient, userInternalClient, merchantInternalClient,
                Clock.system(BUSINESS_ZONE), null,
                new MerchantReviewListProperties(DEFAULT_PUBLIC_REVIEW_LIMIT),
                new MerchantReviewInsightProperties(DEFAULT_ASSISTANT_INSIGHT_DEADLINE),
                System::nanoTime);
    }

    // 保留六参构造器，便于无 Spring 容器的业务单测关闭缓存。
    public ReviewServiceImpl(
            ReviewMapper reviewMapper,
            OrderInternalClient orderInternalClient,
            UserInternalClient userInternalClient,
            MerchantInternalClient merchantInternalClient,
            Clock clock,
            MerchantReviewCache reviewCache
    ) {
        this(reviewMapper, orderInternalClient, userInternalClient, merchantInternalClient,
                clock, reviewCache, new MerchantReviewListProperties(DEFAULT_PUBLIC_REVIEW_LIMIT),
                new MerchantReviewInsightProperties(DEFAULT_ASSISTANT_INSIGHT_DEADLINE),
                System::nanoTime);
    }

    /**
     * Compatibility overload for tests and non-Spring callers that only customize
     * the public review list limit.
     */
    public ReviewServiceImpl(
            ReviewMapper reviewMapper,
            OrderInternalClient orderInternalClient,
            UserInternalClient userInternalClient,
            MerchantInternalClient merchantInternalClient,
            Clock clock,
            MerchantReviewCache reviewCache,
            MerchantReviewListProperties merchantReviewListProperties
    ) {
        this(reviewMapper, orderInternalClient, userInternalClient, merchantInternalClient,
                clock, reviewCache, merchantReviewListProperties,
                new MerchantReviewInsightProperties(DEFAULT_ASSISTANT_INSIGHT_DEADLINE),
                System::nanoTime);
    }

    @Autowired
    public ReviewServiceImpl(
            ReviewMapper reviewMapper,
            OrderInternalClient orderInternalClient,
            UserInternalClient userInternalClient,
            MerchantInternalClient merchantInternalClient,
            Clock clock,
            MerchantReviewCache reviewCache,
            MerchantReviewListProperties merchantReviewListProperties,
            MerchantReviewInsightProperties merchantReviewInsightProperties
    ) {
        this(reviewMapper, orderInternalClient, userInternalClient, merchantInternalClient,
                clock, reviewCache, merchantReviewListProperties, merchantReviewInsightProperties,
                System::nanoTime);
    }

    ReviewServiceImpl(
            ReviewMapper reviewMapper,
            OrderInternalClient orderInternalClient,
            UserInternalClient userInternalClient,
            MerchantInternalClient merchantInternalClient,
            Clock clock,
            MerchantReviewCache reviewCache,
            MerchantReviewListProperties merchantReviewListProperties,
            MerchantReviewInsightProperties merchantReviewInsightProperties,
            LongSupplier nanoTime
    ) {
        this.reviewMapper = reviewMapper;
        this.orderInternalClient = orderInternalClient;
        this.merchantInternalClient = merchantInternalClient;
        this.reviewCache = reviewCache;
        MerchantReviewListProperties listProperties = merchantReviewListProperties == null
                ? new MerchantReviewListProperties(DEFAULT_PUBLIC_REVIEW_LIMIT)
                : merchantReviewListProperties;
        MerchantReviewInsightProperties insightProperties = merchantReviewInsightProperties == null
                ? new MerchantReviewInsightProperties(DEFAULT_ASSISTANT_INSIGHT_DEADLINE)
                : merchantReviewInsightProperties;
        this.queryAssembler = new ReviewQueryAssembler(reviewMapper, orderInternalClient,
                userInternalClient, merchantInternalClient, reviewCache, listProperties);
        this.assistantQuery = new MerchantReviewAssistantQuery(reviewMapper, merchantInternalClient,
                clock == null ? Clock.system(BUSINESS_ZONE) : clock, insightProperties, nanoTime);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveReview(Long userId, ReviewSaveDTO dto) {
        OrderReviewableDTO order = loadReviewableOrder(userId, dto.getOrderId());
        if (!Boolean.TRUE.equals(order.getReviewable())) {
            throw new BusinessException(StringUtils.hasText(order.getMessage()) ? order.getMessage() : "只有已完成订单才可以评价");
        }

        // 存在性预检只用于给出友好提示；并发下两个请求可同时通过，最终防线是 `uk_order_id` 唯一索引。
        Review existing = reviewMapper.selectOne(new LambdaQueryWrapper<Review>()
                .eq(Review::getOrderId, dto.getOrderId()));
        if (existing != null) {
            throw new BusinessException("该订单已评价，不能重复评价");
        }

        Review review = new Review();
        review.setOrderId(dto.getOrderId());
        review.setUserId(userId);
        review.setMerchantId(order.getMerchantId());
        review.setRating(dto.getRating());
        review.setContent(dto.getContent());
        review.setStatus(STATUS_VISIBLE);
        try {
            reviewMapper.insert(review);
        } catch (DuplicateKeyException ex) {
            // 唯一索引挡下并发重复评价：转业务提示，且不得继续 updateMerchantRating，
            // 否则重复评价仍会被计入均值（这正是刷分路径）。
            throw new BusinessException("该订单已评价，不能重复评价");
        }

        updateMerchantRating(order.getMerchantId());
        evictMerchantReviews(order.getMerchantId());
    }

    @Override
    public IPage<ReviewVO> pageMyReviews(Long userId, UserReviewQueryDTO dto) {
        return queryAssembler.pageMyReviews(userId, dto);
    }

    @Override
    public List<ReviewVO> listMerchantReviews(Long merchantId) {
        return queryAssembler.listMerchantReviews(merchantId);
    }

    @Override
    public List<ReviewVO> listAssistantMerchantReviews(Long merchantId, Integer limit) {
        return queryAssembler.listAssistantMerchantReviews(merchantId, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public MerchantReviewInsightsVO getAssistantMerchantInsights(
            Long actorId,
            Long merchantId,
            Integer days,
            MerchantReviewIssue issue,
            Integer limit
    ) {
        return assistantQuery.getAssistantMerchantInsights(actorId, merchantId, days, issue, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public MerchantReviewReplyDraftContextVO getAssistantReplyDraftContext(Long actorId, Long merchantId, Long reviewId) {
        return assistantQuery.getAssistantReplyDraftContext(actorId, merchantId, reviewId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void merchantReply(Long merchantUserId, Long reviewId, String reply) {
        Review review = requireReview(reviewId);
        Result<Boolean> ownerResult = merchantInternalClient.owner(review.getMerchantId(), merchantUserId);
        if (ownerResult == null || !Boolean.TRUE.equals(ownerResult.getData())) {
            throw new BusinessException("无权回复该评价");
        }
        // 列级条件更新：只写回复列，且要求评价仍可见。
        // 整行 updateById 会把上面读到的旧 status 一并写回，管理员在这期间屏蔽的违规评价会被"复活"。
        if (reviewMapper.replyIfVisible(reviewId, reply, LocalDateTime.now()) <= 0) {
            throw new BusinessException("该评价已被屏蔽，不可回复");
        }
        evictMerchantReviews(review.getMerchantId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void userFollowUp(Long userId, Long reviewId, String content) {
        Review review = requireReview(reviewId);
        if (!userId.equals(review.getUserId())) {
            throw new BusinessException("无权追评该评价");
        }
        if (StringUtils.hasText(review.getFollowUpContent())) {
            throw new BusinessException("已经追评过，不可重复追评");
        }
        // 同 merchantReply：列级条件更新避免整行回写复活被屏蔽的评价。
        // follow_up_content IS NULL 的条件同时把上面的"是否已追评"预检收敛为原子判断，
        // 并发双击不会写入两次。
        if (reviewMapper.followUpIfAbsent(reviewId, content, LocalDateTime.now()) <= 0) {
            throw new BusinessException("该评价已被屏蔽或已追评，不可追评");
        }
        evictMerchantReviews(review.getMerchantId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void blockReview(Long reviewId, Integer status) {
        Review review = requireReview(reviewId);
        int newStatus = status != null && status == STATUS_VISIBLE ? STATUS_VISIBLE : STATUS_BLOCKED;
        // 只 set status 列：整行回写会把读取时的旧回复/追评快照一并写回，
        // 覆盖这期间商家刚提交的回复或用户刚写的追评。
        // status <> #{status} 的条件顺带取代了原先的"状态未变则跳过"预检，
        // 影响 0 行即表示状态已是目标值，无需重算评分。
        if (reviewMapper.updateStatusById(reviewId, newStatus) <= 0) {
            return;
        }
        // 可见评价集合发生变化，重算商家评分，避免评分与用户实际可见评价长期不一致。
        updateMerchantRating(review.getMerchantId());
        evictMerchantReviews(review.getMerchantId());
    }

    @Override
    public IPage<ReviewVO> pageAdminReviews(AdminReviewQueryDTO dto) {
        return queryAssembler.pageAdminReviews(dto);
    }

    private OrderReviewableDTO loadReviewableOrder(Long userId, Long orderId) {
        Result<OrderReviewableDTO> result = orderInternalClient.reviewable(orderId, userId);
        if (result == null || result.getData() == null) {
            throw new BusinessException("订单不存在或无权评价");
        }
        return result.getData();
    }

    private Review requireReview(Long reviewId) {
        Review review = reviewMapper.selectById(reviewId);
        if (review == null) {
            throw new BusinessException("评价不存在");
        }
        return review;
    }

    /**
     * 刷新商家评分。**评分更新不参与本地事务，失败不影响评价落库。**
     *
     * <p>原实现把同步 Feign 调用放在 {@code @Transactional} 方法内：merchant-service 一挂，
     * {@code updateRating} 抛异常直接把整个 {@code saveReview} 事务回滚——用户的评价内容
     * 连带丢失，重试也一样失败。评分是**派生数据**，它的不可用不该让原始数据写不进去。
     *
     * <p>因此改成事务提交后再调用（沿用 {@code OrderEventDispatchTrigger} 的
     * {@code afterCommit} 形状），且失败只记日志：评价一定成功，评分可能短暂偏旧。
     *
     * <p>能这样降级的前提是**评分是全量重算而非增量累加**——见
     * {@link ReviewMapper#averageRatingByMerchantAndStatus}。这次算漏了，下一条评价
     * 会连同这次的一起算进去自动收敛，不会像增量累加那样把误差永久累积下去。
     * 若哪天改成增量，这里的 best-effort 就不再成立，必须同时补落库的待重算标记。
     */
    /** 评价缓存失效收敛到一个入口：四个写路径的事务形状一致，afterCommit 语义统一。 */
    private void evictMerchantReviews(Long merchantId) {
        if (reviewCache != null) {
            reviewCache.evict(merchantId);
        }
    }

    private void updateMerchantRating(Long merchantId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    pushMerchantRating(merchantId);
                }
            });
            return;
        }
        pushMerchantRating(merchantId);
    }

    private void pushMerchantRating(Long merchantId) {
        try {
            // AVG 在无可见评价时返回 NULL（末条评价被屏蔽即是此情形），按 0 分回写。
            BigDecimal average = reviewMapper.averageRatingByMerchantAndStatus(merchantId, STATUS_VISIBLE);
            MerchantRatingUpdateDTO dto = new MerchantRatingUpdateDTO();
            dto.setRating(average == null ? BigDecimal.ZERO : average.setScale(2, RoundingMode.HALF_UP));
            merchantInternalClient.updateRating(merchantId, dto);
        } catch (RuntimeException ex) {
            // 只记日志：此处已在事务提交之后，抛出既救不回评分，又会把异常带给调用方，
            // 让「评价其实已成功」被报成失败，诱导用户重试并撞上唯一索引。
            log.warn("商家评分刷新失败，评价已保存，评分将在该商家下次评价变更时收敛，merchantId={}, reason={}",
                    merchantId, ex.getMessage());
        }
    }
}
