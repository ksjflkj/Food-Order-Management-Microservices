package com.foodorder.product.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.product.entity.Dish;
import com.foodorder.product.entity.DishSku;
import com.foodorder.product.entity.StockDeductLog;
import com.foodorder.product.entity.StockRestoreLog;
import com.foodorder.product.mapper.DishMapper;
import com.foodorder.product.mapper.DishSkuMapper;
import com.foodorder.product.mapper.StockDeductLogMapper;
import com.foodorder.product.mapper.StockRestoreLogMapper;
import com.foodorder.product.service.InternalDishQueryService;
import com.foodorder.product.vo.InternalDishSnapshotVO;
import com.foodorder.product.vo.InternalDishSkuSnapshotVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Slf4j
public class InternalDishQueryServiceImpl implements InternalDishQueryService {
    static final int MAX_DISH_BATCH_SIZE = 100;

    private final DishMapper dishMapper;
    private final DishSkuMapper dishSkuMapper;
    private final StockRestoreLogMapper stockRestoreLogMapper;
    private final StockDeductLogMapper stockDeductLogMapper;
    private final PartialStockRestoreService partialStocks;

    public InternalDishQueryServiceImpl(
            DishMapper dishMapper,
            DishSkuMapper dishSkuMapper,
            StockRestoreLogMapper stockRestoreLogMapper,
            StockDeductLogMapper stockDeductLogMapper
    ) {
        this(dishMapper,dishSkuMapper,stockRestoreLogMapper,stockDeductLogMapper,null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public InternalDishQueryServiceImpl(DishMapper dishMapper,DishSkuMapper dishSkuMapper,StockRestoreLogMapper stockRestoreLogMapper,
            StockDeductLogMapper stockDeductLogMapper,PartialStockRestoreService partialStocks) {
        this.dishMapper = dishMapper;
        this.dishSkuMapper = dishSkuMapper;
        this.stockRestoreLogMapper = stockRestoreLogMapper;
        this.stockDeductLogMapper = stockDeductLogMapper;
        this.partialStocks = partialStocks;
    }

    @Override
    // 菜品默认费与 SKU 覆盖值必须来自同一数据库快照，避免并发编辑拼出混合报价。
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<InternalDishSnapshotVO> listByIds(List<Long> ids) {
        List<Long> normalizedIds = normalizeDishIds(ids);
        if (normalizedIds.isEmpty()) {
            return List.of();
        }
        List<DishSku> skus = safeList(dishSkuMapper.selectByDishIds(normalizedIds));
        Map<Long, List<DishSku>> skusByDish = skus.stream()
                .collect(Collectors.groupingBy(DishSku::getDishId));
        return safeList(dishMapper.selectInternalSnapshotsByIds(normalizedIds))
                .stream()
                .map(dish -> toSnapshot(dish, skusByDish.getOrDefault(dish.getId(), List.of())))
                .toList();
    }

    private List<Long> normalizeDishIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        if (ids.size() > MAX_DISH_BATCH_SIZE) {
            throw new BusinessException(400, "菜品ID数量不能超过" + MAX_DISH_BATCH_SIZE + "个");
        }
        for (Long id : ids) {
            if (id == null || id <= 0) {
                throw new BusinessException(400, "菜品ID必须为正数");
            }
        }
        return new ArrayList<>(new LinkedHashSet<>(ids));
    }

    @Override
    public Long countDishes() {
        return dishMapper.selectCount(null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deductStock(Long orderId, Long dishId, Integer quantity) {
        if (orderId == null) {
            throw new BusinessException("订单ID不能为空");
        }
        int count = requirePositiveQuantity(quantity);
        // 扣减与恢复统一先锁菜品行，再检查操作日志，避免迟到扣减越过已经提交的恢复栅栏。
        dishMapper.lockById(dishId);
        StockDeductLog existingDeduct = findDeductLog(orderId, dishId);
        if (existingDeduct != null) {
            requireSameQuantity("扣减", existingDeduct.getQuantity(), count);
            return;
        }
        StockRestoreLog restoreFence = findRestoreLog(orderId, dishId);
        if (restoreFence != null) {
            requireSameQuantity("恢复", restoreFence.getQuantity(), count);
            return;
        }

        StockDeductLog logEntry = new StockDeductLog();
        logEntry.setOrderId(orderId);
        logEntry.setDishId(dishId);
        logEntry.setQuantity(count);
        try {
            stockDeductLogMapper.insert(logEntry);
        } catch (DuplicateKeyException ex) {
            StockDeductLog concurrentDeduct = findDeductLog(orderId, dishId);
            if (concurrentDeduct != null) {
                requireSameQuantity("扣减", concurrentDeduct.getQuantity(), count);
            }
            return;
        }
        // 扣减失败时抛出，事务回滚会一并撤销上面的幂等日志，保证「日志存在 == 已扣减」。
        requireStockDeducted(dishId, count);
    }

    private void requireStockDeducted(Long dishId, int count) {
        int updated = dishMapper.deductStockIfEnough(dishId, count);
        if (updated <= 0) {
            throw new BusinessException("库存不足");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void restoreStock(Long orderId, Long dishId, Integer quantity) {
        if (orderId == null) {
            throw new BusinessException("订单ID不能为空");
        }
        int count = requirePositiveQuantity(quantity);
        dishMapper.lockById(dishId);
        StockRestoreLog existingRestore = findRestoreLog(orderId, dishId);
        if (existingRestore != null) {
            requireSameQuantity("恢复", existingRestore.getQuantity(), count);
            return;
        }
        StockDeductLog deductFact = findDeductLog(orderId, dishId);
        if (deductFact != null) {
            requireSameQuantity("扣减", deductFact.getQuantity(), count);
        }

        // 即使扣减事实尚不存在也落恢复栅栏；随后到达的扣减会看到该栅栏并跳过。
        StockRestoreLog logEntry = new StockRestoreLog();
        logEntry.setOrderId(orderId);
        logEntry.setDishId(dishId);
        logEntry.setQuantity(count);
        try {
            stockRestoreLogMapper.insert(logEntry);
        } catch (DuplicateKeyException ex) {
            StockRestoreLog concurrentRestore = findRestoreLog(orderId, dishId);
            if (concurrentRestore != null) {
                requireSameQuantity("恢复", concurrentRestore.getQuantity(), count);
            }
            return;
        }
        if (deductFact == null) {
            return;
        }
        // 原子回补，替代原读-改-写，避免并发丢更新。
        int remaining = partialStocks == null ? count : partialStocks.remainingForWholeRestore(orderId,dishId,count);
        if (remaining == 0) return;
        int restored = dishMapper.restoreStockById(dishId, remaining);
        if (restored <= 0) {
            // 影响 0 行只可能是菜品行已不存在（回补 SQL 无 status 等其它条件）。此时幂等日志已落，
            // 「日志存在 == 已回补」的前提被打破且无人知晓，故必须留下高可见度告警。
            //
            // 这里刻意不抛异常：抛出会回滚日志、让 outbox 事件无限重试，而菜品行不会自己回来——
            // 那是一个永不收敛的重试循环。库存回补已无处可去（菜品不再售卖，账面库存也失去意义），
            // 记录告警交由人工核查是唯一能收敛的处置。
            log.error("库存回补影响 0 行，菜品可能已被删除，需人工核查：orderId={}, dishId={}, quantity={}",
                    orderId, dishId, count);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deductStockBatch(Long orderId, Map<Long, Integer> quantitiesByDish) {
        Map<Long, Integer> quantities = normalizeBatch(orderId, quantitiesByDish);
        lockDishes(quantities.keySet());
        for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {
            Long dishId = entry.getKey();
            int count = entry.getValue();
            StockDeductLog existingDeduct = findDeductLog(orderId, dishId);
            if (existingDeduct != null) {
                requireSameQuantity("扣减", existingDeduct.getQuantity(), count);
                continue;
            }
            StockRestoreLog restoreFence = findRestoreLog(orderId, dishId);
            if (restoreFence != null) {
                requireSameQuantity("恢复", restoreFence.getQuantity(), count);
                continue;
            }
            StockDeductLog logEntry = new StockDeductLog();
            logEntry.setOrderId(orderId);
            logEntry.setDishId(dishId);
            logEntry.setQuantity(count);
            try {
                stockDeductLogMapper.insert(logEntry);
            } catch (DuplicateKeyException ex) {
                StockDeductLog concurrentDeduct = findDeductLog(orderId, dishId);
                if (concurrentDeduct != null) {
                    requireSameQuantity("扣减", concurrentDeduct.getQuantity(), count);
                }
                continue;
            }
            // Any failure rolls back every log and stock update in this batch.
            requireStockDeducted(dishId, count);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void restoreStockBatch(Long orderId, Map<Long, Integer> quantitiesByDish) {
        Map<Long, Integer> quantities = normalizeBatch(orderId, quantitiesByDish);
        lockDishes(quantities.keySet());
        for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {
            Long dishId = entry.getKey();
            int count = entry.getValue();
            StockRestoreLog existingRestore = findRestoreLog(orderId, dishId);
            if (existingRestore != null) {
                requireSameQuantity("恢复", existingRestore.getQuantity(), count);
                continue;
            }
            StockDeductLog deductFact = findDeductLog(orderId, dishId);
            if (deductFact != null) {
                requireSameQuantity("扣减", deductFact.getQuantity(), count);
            }
            StockRestoreLog logEntry = new StockRestoreLog();
            logEntry.setOrderId(orderId);
            logEntry.setDishId(dishId);
            logEntry.setQuantity(count);
            try {
                stockRestoreLogMapper.insert(logEntry);
            } catch (DuplicateKeyException ex) {
                StockRestoreLog concurrentRestore = findRestoreLog(orderId, dishId);
                if (concurrentRestore != null) {
                    requireSameQuantity("恢复", concurrentRestore.getQuantity(), count);
                }
                continue;
            }
            if (deductFact == null) {
                continue;
            }
            int remaining = partialStocks == null ? count : partialStocks.remainingForWholeRestore(orderId,dishId,count);
            if (remaining == 0) continue;
            int restored = dishMapper.restoreStockById(dishId, remaining);
            if (restored <= 0) {
                log.error("库存回补影响 0 行，菜品可能已被删除，需人工核查：orderId={}, dishId={}, quantity={}",
                        orderId, dishId, count);
            }
        }
    }

    private Map<Long, Integer> normalizeBatch(Long orderId, Map<Long, Integer> quantitiesByDish) {
        if (orderId == null) {
            throw new BusinessException("订单ID不能为空");
        }
        if (quantitiesByDish == null || quantitiesByDish.isEmpty()) {
            throw new BusinessException("库存批量明细不能为空");
        }
        Map<Long, Integer> normalized = new LinkedHashMap<>();
        for (Map.Entry<Long, Integer> entry : quantitiesByDish.entrySet()) {
            Long dishId = entry.getKey();
            if (dishId == null || dishId <= 0) {
                throw new BusinessException("菜品ID必须为正数");
            }
            int count = requirePositiveQuantity(entry.getValue());
            try {
                normalized.merge(dishId, count, Math::addExact);
            } catch (ArithmeticException ex) {
                throw new BusinessException("库存数量过大");
            }
        }
        return normalized.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        Map.Entry::getValue,
                        (left, right) -> left,
                        LinkedHashMap::new));
    }

    private void lockDishes(Iterable<Long> dishIds) {
        for (Long dishId : dishIds) {
            // Keep lock order stable across concurrent multi-dish orders to
            // avoid introducing a cross-order deadlock in the new transaction.
            dishMapper.lockById(dishId);
        }
    }

    private StockDeductLog findDeductLog(Long orderId, Long dishId) {
        return stockDeductLogMapper.selectOne(new LambdaQueryWrapper<StockDeductLog>()
                .eq(StockDeductLog::getOrderId, orderId)
                .eq(StockDeductLog::getDishId, dishId));
    }

    private StockRestoreLog findRestoreLog(Long orderId, Long dishId) {
        return stockRestoreLogMapper.selectOne(new LambdaQueryWrapper<StockRestoreLog>()
                .eq(StockRestoreLog::getOrderId, orderId)
                .eq(StockRestoreLog::getDishId, dishId));
    }

    private void requireSameQuantity(String operation, Integer recorded, int requested) {
        if (recorded == null || recorded != requested) {
            throw new BusinessException(operation + "库存幂等键数量冲突");
        }
    }

    private int requirePositiveQuantity(Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw new BusinessException("数量必须大于0");
        }
        return quantity;
    }

    private InternalDishSnapshotVO toSnapshot(Dish dish, List<DishSku> skus) {
        InternalDishSnapshotVO snapshot = ProductVoMapper.INSTANCE.toInternalSnapshot(dish);
        snapshot.setSkus(skus.stream().map(sku -> toSkuSnapshot(sku, dish)).toList());
        return snapshot;
    }

    private InternalDishSkuSnapshotVO toSkuSnapshot(DishSku sku, Dish dish) {
        InternalDishSkuSnapshotVO snapshot = ProductVoMapper.INSTANCE.toInternalSkuSnapshot(sku);
        snapshot.setPackagingFee(sku.getPackagingFee() == null ? dish.getPackagingFee() : sku.getPackagingFee());
        return snapshot;
    }

    private <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }
}
