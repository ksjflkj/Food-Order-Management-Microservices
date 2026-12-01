package com.foodorder.merchant.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.merchant.client.OrderInternalClient;
import com.foodorder.merchant.client.ProductInternalClient;
import com.foodorder.merchant.client.dto.PopularDishSalesDTO;
import com.foodorder.merchant.client.dto.PopularDishSnapshotDTO;
import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.mapper.MerchantMapper;
import com.foodorder.merchant.service.PopularDishService;
import com.foodorder.merchant.vo.PopularDishRankingVO;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class PopularDishServiceImpl implements PopularDishService {
    private static final int DISPLAY_LIMIT = 8;
    private static final int MAX_CANDIDATES = 500;
    private static final int BATCH_SIZE = 100;
    private final OrderInternalClient orders;
    private final ProductInternalClient products;
    private final MerchantMapper merchants;

    public PopularDishServiceImpl(OrderInternalClient orders, ProductInternalClient products, MerchantMapper merchants) {
        this.orders = orders;
        this.products = products;
        this.merchants = merchants;
    }

    @Override
    public PopularDishRankingVO getRanking() {
        var result = orders.popularDishes();
        if (result == null || result.getCode() != 200 || result.getData() == null) {
            throw unavailable();
        }
        var sales = result.getData();
        validate(sales);
        var candidates = sales.items().stream().sorted(Comparator
                .comparing(PopularDishSalesDTO.Item::salesQuantity, Comparator.reverseOrder())
                .thenComparing(PopularDishSalesDTO.Item::merchantId)
                .thenComparing(PopularDishSalesDTO.Item::dishId)).toList();
        List<PopularDishRankingVO.Item> items = new ArrayList<>();
        for (int start = 0; start < candidates.size() && items.size() < DISPLAY_LIMIT; start += BATCH_SIZE) {
            var batch = candidates.subList(start, Math.min(start + BATCH_SIZE, candidates.size()));
            var ids = batch.stream().map(PopularDishSalesDTO.Item::merchantId).distinct().toList();
            Map<Long, String> openShops = merchants.selectOpenRankingMerchants(ids).stream()
                    .collect(Collectors.toMap(Merchant::getId, Merchant::getShopName));
            var eligible = batch.stream().filter(item -> openShops.containsKey(item.merchantId())).toList();
            if (eligible.isEmpty()) continue;
            var snapshots = loadDishes(eligible.stream().map(PopularDishSalesDTO.Item::dishId).distinct().toList());
            for (var sale : eligible) {
                var dish = snapshots.get(sale.dishId());
                // 商品服务以负库存表示不限量（reserveStockIfEnough 同此口径），只有 0 才是售罄。
                if (dish == null || !Objects.equals(dish.merchantId(), sale.merchantId())
                        || !Integer.valueOf(1).equals(dish.status()) || dish.stock() == null || dish.stock() == 0) continue;
                BigDecimal price = sellingPrice(dish);
                if (price == null) continue;
                items.add(PopularDishVoMapper.INSTANCE.toItem(dish, openShops.get(sale.merchantId()), price,
                        !dish.skus().isEmpty(), sale.salesQuantity()));
                if (items.size() == DISPLAY_LIMIT) break;
            }
        }
        // 候选上限外仍可能有可售菜品：宁可提示暂不可用，也不能把截断结果冒充完整空榜。
        if (items.size() < DISPLAY_LIMIT && sales.hasMore()) throw unavailable();
        return new PopularDishRankingVO(sales.windowStart(), sales.windowEnd(), List.copyOf(items));
    }

    private Map<Long, PopularDishSnapshotDTO> loadDishes(List<Long> ids) {
        var result = products.dishes(ids);
        // 未知状态不能被当作下架，否则远端故障会悄悄改变榜单名次。
        if (result == null || result.getCode() != 200 || result.getData() == null) throw unavailable();
        Map<Long, PopularDishSnapshotDTO> found = new HashMap<>();
        for (var dish : result.getData()) {
            if (dish == null || !ids.contains(dish.id()) || found.putIfAbsent(dish.id(), dish) != null) throw unavailable();
        }
        return found;
    }

    private BigDecimal sellingPrice(PopularDishSnapshotDTO dish) {
        if (dish.skus() == null) throw unavailable();
        if (dish.skus().isEmpty()) return validPrice(dish.price()) ? dish.price() : null;
        return dish.skus().stream().filter(Objects::nonNull)
                .filter(sku -> Integer.valueOf(1).equals(sku.status()) && validPrice(sku.price()))
                .map(PopularDishSnapshotDTO.Sku::price).min(BigDecimal::compareTo).orElse(null);
    }

    private boolean validPrice(BigDecimal price) {
        return price != null && price.signum() >= 0;
    }

    private void validate(PopularDishSalesDTO sales) {
        if (sales.windowStart() == null || sales.windowEnd() == null
                || !Duration.between(sales.windowStart(), sales.windowEnd()).equals(Duration.ofDays(7))
                || sales.items() == null || sales.items().size() > MAX_CANDIDATES
                || sales.hasMore() && sales.items().size() != MAX_CANDIDATES) throw unavailable();
        var seen = new HashSet<String>();
        for (var item : sales.items()) {
            if (item == null || item.dishId() == null || item.dishId() <= 0 || item.merchantId() == null
                    || item.merchantId() <= 0 || item.salesQuantity() == null || item.salesQuantity() <= 0
                    || !seen.add(item.merchantId() + ":" + item.dishId())) throw unavailable();
        }
    }

    private BusinessException unavailable() {
        return new BusinessException(503, "近7天销量榜暂时无法完整生成，请稍后重试");
    }
}
