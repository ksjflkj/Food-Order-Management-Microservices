package com.foodorder.product.service;

import com.foodorder.product.vo.InternalDishSnapshotVO;

import java.util.List;
import java.util.Map;

public interface InternalDishQueryService {
    List<InternalDishSnapshotVO> listByIds(List<Long> ids);

    Long countDishes();

    /**
     * 扣减库存。orderId 为幂等键：与 restoreStock 对称，同一订单同一菜品重复调用只扣一次，
     * 使 Feign 超时（下游可能已成功）后可安全重试。orderId 必须提供。
     */
    void deductStock(Long orderId, Long dishId, Integer quantity);

    void restoreStock(Long orderId, Long dishId, Integer quantity);

    /**
     * Atomically deduct all quantities for one order.  Each dish keeps the
     * existing {@code (orderId, dishId)} idempotency key semantics.
     */
    void deductStockBatch(Long orderId, Map<Long, Integer> quantitiesByDish);

    /**
     * Atomically restore all quantities for one order.  A restore fence is
     * written even when the corresponding deduct fact has not arrived yet.
     */
    void restoreStockBatch(Long orderId, Map<Long, Integer> quantitiesByDish);
}
