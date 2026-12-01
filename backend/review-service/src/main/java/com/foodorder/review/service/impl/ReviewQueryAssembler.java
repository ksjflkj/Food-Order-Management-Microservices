package com.foodorder.review.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.common.web.PageSupport;
import com.foodorder.review.client.MerchantInternalClient;
import com.foodorder.review.client.OrderInternalClient;
import com.foodorder.review.client.UserInternalClient;
import com.foodorder.review.client.dto.MerchantSummaryDTO;
import com.foodorder.review.client.dto.UserSummaryDTO;
import com.foodorder.review.config.MerchantReviewListProperties;
import com.foodorder.review.dto.AdminReviewQueryDTO;
import com.foodorder.review.dto.UserReviewQueryDTO;
import com.foodorder.review.entity.Review;
import com.foodorder.review.mapper.ReviewMapper;
import com.foodorder.review.service.MerchantReviewCache;
import com.foodorder.review.vo.ReviewVO;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 普通列表统一处理筛选、分页和展示补全，不与助手的归属查询和受限明细混用。 */
final class ReviewQueryAssembler {
    private static final int STATUS_VISIBLE = 1;

    private final ReviewMapper reviewMapper;
    private final OrderInternalClient orderInternalClient;
    private final UserInternalClient userInternalClient;
    private final MerchantInternalClient merchantInternalClient;
    private final MerchantReviewCache reviewCache;
    private final MerchantReviewListProperties merchantReviewListProperties;

    ReviewQueryAssembler(
            ReviewMapper reviewMapper,
            OrderInternalClient orderInternalClient,
            UserInternalClient userInternalClient,
            MerchantInternalClient merchantInternalClient,
            MerchantReviewCache reviewCache,
            MerchantReviewListProperties merchantReviewListProperties
    ) {
        this.reviewMapper = reviewMapper;
        this.orderInternalClient = orderInternalClient;
        this.userInternalClient = userInternalClient;
        this.merchantInternalClient = merchantInternalClient;
        this.reviewCache = reviewCache;
        this.merchantReviewListProperties = merchantReviewListProperties;
    }

    IPage<ReviewVO> pageMyReviews(Long userId, UserReviewQueryDTO dto) {
        LambdaQueryWrapper<Review> wrapper = new LambdaQueryWrapper<Review>()
                .eq(Review::getUserId, userId)
                .orderByDesc(Review::getCreateTime);

        if (StringUtils.hasText(dto.getShopName())) {
            applyShopNameFilter(wrapper, dto.getShopName());
        }

        Page<Review> page = new Page<>(PageSupport.current(dto.getCurrent()), PageSupport.size(dto.getSize()));
        reviewMapper.selectPage(page, wrapper);
        Page<ReviewVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(enrich(page.getRecords()));
        return voPage;
    }

    List<ReviewVO> listMerchantReviews(Long merchantId) {
        // 店铺页高频入口：enrich 后的完整 VO 整体缓存，命中时 DB 查询与两次 enrich RPC 一起省掉。
        if (reviewCache != null) {
            MerchantReviewCache.Lookup lookup = reviewCache.load(merchantId);
            if (lookup instanceof MerchantReviewCache.Lookup.Hit hit) {
                return hit.reviews();
            }
        }
        List<ReviewVO> reviews = enrich(reviewMapper.selectRecentByMerchantAndStatus(
                merchantId, STATUS_VISIBLE, merchantReviewListProperties.publicLimit()));
        if (reviewCache != null) {
            reviewCache.store(merchantId, reviews);
        }
        return reviews;
    }

    List<ReviewVO> listAssistantMerchantReviews(Long merchantId, Integer limit) {
        int safeLimit = limit == null ? 5 : Math.max(1, Math.min(limit, 10));
        return enrich(reviewMapper.selectRecentByMerchantAndStatus(
                merchantId, STATUS_VISIBLE, safeLimit
        ));
    }

    IPage<ReviewVO> pageAdminReviews(AdminReviewQueryDTO dto) {
        LambdaQueryWrapper<Review> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(dto.getOrderNo())) {
            Result<List<Long>> orderIdsResult = orderInternalClient.idsByOrderNo(dto.getOrderNo());
            List<Long> orderIds = orderIdsResult == null || orderIdsResult.getData() == null
                    ? List.of()
                    : orderIdsResult.getData();
            if (orderIds.isEmpty()) {
                wrapper.eq(Review::getOrderId, -1L);
            } else {
                wrapper.in(Review::getOrderId, orderIds);
            }
        }
        if (StringUtils.hasText(dto.getShopName())) {
            applyShopNameFilter(wrapper, dto.getShopName());
        }
        wrapper.orderByDesc(Review::getCreateTime);

        Page<Review> page = new Page<>(PageSupport.current(dto.getCurrent()), PageSupport.size(dto.getSize()));
        reviewMapper.selectPage(page, wrapper);
        Page<ReviewVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(enrich(page.getRecords()));
        return voPage;
    }

    /** 店名归属 merchant-service；只传关键词，避免全表扫描评价和用降级占位名参与筛选。 */
    private List<Long> findMerchantIdsByShopName(String shopName) {
        Result<List<Long>> result;
        try {
            result = merchantInternalClient.idsByShopName(shopName);
        } catch (RuntimeException e) {
            throw new BusinessException(503, "店铺服务暂时不可用，请稍后重试");
        }
        if (result == null || result.getCode() != 200 || result.getData() == null) {
            throw new BusinessException(503, "店铺服务暂时不可用，请稍后重试");
        }
        return result.getData();
    }

    /** 店名无匹配时钉死成不可能命中的条件，避免筛选被静默忽略、返回全量。 */
    private void applyShopNameFilter(LambdaQueryWrapper<Review> wrapper, String shopName) {
        List<Long> merchantIds = findMerchantIdsByShopName(shopName);
        if (merchantIds.isEmpty()) {
            wrapper.eq(Review::getMerchantId, -1L);
        } else {
            wrapper.in(Review::getMerchantId, merchantIds);
        }
    }

    // 批量补全商家名/用户信息后再映射，将原先每条评价 2 次 Feign 降为每页固定 2 次。
    private List<ReviewVO> enrich(List<Review> reviews) {
        if (reviews == null || reviews.isEmpty()) {
            return List.of();
        }
        List<Long> merchantIds = reviews.stream()
                .map(Review::getMerchantId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        List<Long> userIds = reviews.stream()
                .map(Review::getUserId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        Map<Long, String> nameMap = merchantNameMap(merchantIds);
        Map<Long, UserSummaryDTO> userMap = userSummaryMap(userIds);
        return reviews.stream()
                .map(review -> ReviewVoMapper.INSTANCE.toVO(review,
                        nameMap.getOrDefault(review.getMerchantId(), "商家#" + review.getMerchantId()),
                        userMap.get(review.getUserId())))
                .toList();
    }

    private Map<Long, String> merchantNameMap(List<Long> merchantIds) {
        if (merchantIds == null || merchantIds.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            Result<List<MerchantSummaryDTO>> result = merchantInternalClient.summaries(merchantIds);
            List<MerchantSummaryDTO> summaries = result == null || result.getData() == null ? List.of() : result.getData();
            return summaries.stream()
                    .filter(m -> m.getId() != null && StringUtils.hasText(m.getShopName()))
                    .collect(Collectors.toMap(MerchantSummaryDTO::getId, MerchantSummaryDTO::getShopName, (left, right) -> left));
        } catch (RuntimeException ignored) {
            // 展示补全允许降级，但不能把这个降级用于上面的筛选条件。
            return Collections.emptyMap();
        }
    }

    private Map<Long, UserSummaryDTO> userSummaryMap(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            Result<List<UserSummaryDTO>> result = userInternalClient.summaries(userIds);
            List<UserSummaryDTO> summaries = result == null || result.getData() == null ? List.of() : result.getData();
            return summaries.stream()
                    .filter(u -> u.getId() != null)
                    .collect(Collectors.toMap(UserSummaryDTO::getId, Function.identity(), (left, right) -> left));
        } catch (RuntimeException ignored) {
            return Collections.emptyMap();
        }
    }
}
