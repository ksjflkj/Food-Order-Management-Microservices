package com.foodorder.product.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.product.client.MerchantInternalClient;
import com.foodorder.product.dto.MerchantCatalogHealthAggregateDTO;
import com.foodorder.product.entity.Dish;
import com.foodorder.product.mapper.DishMapper;
import com.foodorder.product.service.MerchantCatalogHealthService;
import com.foodorder.product.vo.MerchantCatalogHealthVO;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
public class MerchantCatalogHealthServiceImpl implements MerchantCatalogHealthService {
    private static final int DEFAULT_LIMIT = 10;
    private static final int MAX_LIMIT = 10;
    private static final int LOW_STOCK_THRESHOLD = 10;
    private static final int ON_SALE = 1;
    private static final int UNLIMITED_STOCK = -1;
    private static final Set<String> SUPPORTED_ISSUES = Set.of(
            "OUT_OF_STOCK", "LOW_STOCK", "OFF_SALE", "MISSING_IMAGE", "UNCATEGORIZED"
    );

    private final DishMapper dishMapper;
    private final MerchantInternalClient merchantInternalClient;

    public MerchantCatalogHealthServiceImpl(
            DishMapper dishMapper,
            MerchantInternalClient merchantInternalClient
    ) {
        this.dishMapper = dishMapper;
        this.merchantInternalClient = merchantInternalClient;
    }

    @Override
    public MerchantCatalogHealthVO getHealth(Long actorId, Long merchantId, String issue, Integer limit) {
        if (actorId == null) {
            throw new BusinessException("用户未登录");
        }
        String normalizedIssue = normalizeIssue(issue);
        int normalizedLimit = normalizeLimit(limit);
        List<Long> ownedMerchantIds = ownedMerchantIds(actorId);
        List<Long> targetMerchantIds = targetMerchantIds(ownedMerchantIds, merchantId);
        if (targetMerchantIds.isEmpty()) {
            return emptyHealth();
        }

        MerchantCatalogHealthAggregateDTO aggregate = dishMapper.aggregateMerchantCatalogHealth(targetMerchantIds);
        MerchantCatalogHealthAggregateDTO safeAggregate = aggregate == null
                ? new MerchantCatalogHealthAggregateDTO() : aggregate;
        List<Dish> queried = dishMapper.selectMerchantCatalogHealthIssues(
                targetMerchantIds, normalizedIssue, normalizedLimit);
        List<Dish> dishes = queried == null ? List.of() : queried;

        List<MerchantCatalogHealthVO.Issue> items = dishes.stream()
                .map(this::toIssue)
                .filter(item -> !item.issues().isEmpty())
                .filter(item -> normalizedIssue == null || item.issues().contains(normalizedIssue))
                .sorted(Comparator
                        .comparingInt(this::severity)
                        .thenComparing(MerchantCatalogHealthVO.Issue::dishId,
                                Comparator.nullsLast(Comparator.naturalOrder())))
                .limit(normalizedLimit)
                .toList();

        return new MerchantCatalogHealthVO(
                safeCount(safeAggregate.getTotal()),
                safeCount(safeAggregate.getOnSale()),
                safeCount(safeAggregate.getOffSale()),
                safeCount(safeAggregate.getOutOfStock()),
                safeCount(safeAggregate.getLowStock()),
                safeCount(safeAggregate.getMissingImage()),
                safeCount(safeAggregate.getUncategorized()),
                items
        );
    }

    private long safeCount(Long value) {
        return value == null ? 0L : value;
    }

    private List<Long> ownedMerchantIds(Long actorId) {
        Result<List<Long>> result = merchantInternalClient.listActiveMerchantIds(actorId);
        if (result == null) {
            throw new BusinessException(503, "门店查询暂时不可用");
        }
        if (result.getCode() != 200) {
            throw new BusinessException(result.getCode(), result.getMessage());
        }
        if (result.getData() == null) {
            throw new BusinessException(503, "门店查询暂时不可用");
        }
        List<Long> ids = result.getData();
        return ids.stream()
                .filter(Objects::nonNull)
                .filter(id -> id > 0)
                .distinct()
                .toList();
    }

    private List<Long> targetMerchantIds(List<Long> ownedMerchantIds, Long merchantId) {
        if (merchantId == null) {
            return ownedMerchantIds;
        }
        if (merchantId <= 0 || !ownedMerchantIds.contains(merchantId)) {
            throw new BusinessException(403, "无权查看该门店");
        }
        return List.of(merchantId);
    }

    private MerchantCatalogHealthVO.Issue toIssue(Dish dish) {
        List<String> issues = new ArrayList<>();
        if (isOutOfStock(dish)) {
            issues.add("OUT_OF_STOCK");
        } else if (isLowStock(dish)) {
            issues.add("LOW_STOCK");
        }
        if (hasMissingImage(dish)) {
            issues.add("MISSING_IMAGE");
        }
        if (isUncategorized(dish)) {
            issues.add("UNCATEGORIZED");
        }
        if (!isOnSale(dish)) {
            issues.add("OFF_SALE");
        }
        return new MerchantCatalogHealthVO.Issue(
                dish.getId(), dish.getMerchantId(), dish.getName(), dish.getStatus(), dish.getStock(), issues
        );
    }

    private int severity(MerchantCatalogHealthVO.Issue issue) {
        if (issue.issues().contains("OUT_OF_STOCK")) {
            return 0;
        }
        if (issue.issues().contains("MISSING_IMAGE") || issue.issues().contains("UNCATEGORIZED")) {
            return 1;
        }
        if (issue.issues().contains("LOW_STOCK")) {
            return 2;
        }
        return 3;
    }

    private boolean isOnSale(Dish dish) {
        return Integer.valueOf(ON_SALE).equals(dish.getStatus());
    }

    private boolean isOutOfStock(Dish dish) {
        return isOnSale(dish) && Integer.valueOf(0).equals(dish.getStock());
    }

    private boolean isLowStock(Dish dish) {
        Integer stock = dish.getStock();
        return isOnSale(dish)
                && stock != null
                && stock != UNLIMITED_STOCK
                && stock > 0
                && stock <= LOW_STOCK_THRESHOLD;
    }

    private boolean hasMissingImage(Dish dish) {
        return !StringUtils.hasText(dish.getImage());
    }

    private boolean isUncategorized(Dish dish) {
        return dish.getCategoryId() == null || dish.getCategoryId() <= 0;
    }

    private int normalizeLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new BusinessException(400, "问题菜品明细数量必须在1到10之间");
        }
        return limit;
    }

    private String normalizeIssue(String issue) {
        if (!StringUtils.hasText(issue)) {
            return null;
        }
        String normalized = issue.trim();
        if (!SUPPORTED_ISSUES.contains(normalized)) {
            throw new BusinessException("不支持的菜品问题类型");
        }
        return normalized;
    }

    private MerchantCatalogHealthVO emptyHealth() {
        return new MerchantCatalogHealthVO(0, 0, 0, 0, 0, 0, 0, List.of());
    }
}
