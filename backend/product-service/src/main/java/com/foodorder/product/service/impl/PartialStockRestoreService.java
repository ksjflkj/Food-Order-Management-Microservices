package com.foodorder.product.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.product.config.PartialStockCapabilities;
import com.foodorder.product.dto.PartialStockRestoreDTO;
import com.foodorder.product.entity.StockAfterSaleRestore;
import com.foodorder.product.entity.StockDeductLog;
import com.foodorder.product.entity.StockRestoreLog;
import com.foodorder.product.mapper.DishMapper;
import com.foodorder.product.mapper.StockAfterSaleRestoreMapper;
import com.foodorder.product.mapper.StockDeductLogMapper;
import com.foodorder.product.mapper.StockRestoreLogMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.Objects;

@Service
public class PartialStockRestoreService {
    private final DishMapper dishes;
    private final StockDeductLogMapper deductions;
    private final StockRestoreLogMapper wholeRestores;
    private final StockAfterSaleRestoreMapper partialRestores;
    private final TransactionTemplate transactions;
    private final boolean ready;

    public PartialStockRestoreService(
            DishMapper dishes,
            StockDeductLogMapper deductions,
            StockRestoreLogMapper wholeRestores,
            StockAfterSaleRestoreMapper partialRestores,
            PlatformTransactionManager manager,
            PartialStockCapabilities capabilities) {
        this.dishes = dishes;
        this.deductions = deductions;
        this.wholeRestores = wholeRestores;
        this.partialRestores = partialRestores;
        transactions = new TransactionTemplate(manager);
        transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        ready = capabilities.ready();
    }

    public void restore(PartialStockRestoreDTO command) {
        require(ready, "逐售后库存协议尚未迁移");
        require(
                command.orderId() != null
                        && command.orderId() > 0
                        && command.dishId() != null
                        && command.dishId() > 0
                        && command.quantity() != null
                        && command.quantity() > 0
                        && command.afterSaleNo() != null
                        && command.afterSaleNo().matches("[A-Za-z0-9_-]{1,64}")
                        && command.requestNo() != null
                        && command.requestNo().matches("[A-Za-z0-9_-]{1,100}"),
                "库存恢复参数无效");
        transactions.executeWithoutResult(
                tx -> {
                    require(dishes.lockById(command.dishId()) != null, "原菜品不存在，需核查库存恢复");
                    StockAfterSaleRestore prior =
                            partialRestores.selectOne(
                                    new LambdaQueryWrapper<StockAfterSaleRestore>()
                                            .eq(
                                                    StockAfterSaleRestore::getRequestNo,
                                                    command.requestNo())
                                            .last("FOR UPDATE"));
                    if (prior != null) {
                        require(
                                Objects.equals(prior.getOrderId(), command.orderId())
                                        && Objects.equals(prior.getDishId(), command.dishId())
                                        && Objects.equals(prior.getQuantity(), command.quantity())
                                        && Objects.equals(
                                                prior.getAfterSaleNo(), command.afterSaleNo()),
                                "库存效果请求号不能改变参数");
                        return;
                    }
                    StockDeductLog original =
                            deductions.selectOne(
                                    new LambdaQueryWrapper<StockDeductLog>()
                                            .eq(StockDeductLog::getOrderId, command.orderId())
                                            .eq(StockDeductLog::getDishId, command.dishId())
                                            .last("FOR UPDATE"));
                    require(original != null, "原扣减事实未确认");
                    require(
                            wholeRestores.selectOne(
                                            new LambdaQueryWrapper<StockRestoreLog>()
                                                    .eq(
                                                            StockRestoreLog::getOrderId,
                                                            command.orderId())
                                                    .eq(
                                                            StockRestoreLog::getDishId,
                                                            command.dishId())
                                                    .last("FOR UPDATE"))
                                    == null,
                            "该订单库存已整单恢复");
                    long restored = partialRestores.restored(command.orderId(), command.dishId());
                    require(restored + command.quantity() <= original.getQuantity(), "累计恢复超过原扣减数量");
                    require(
                            dishes.restoreStockById(command.dishId(), command.quantity()) == 1,
                            "库存恢复失败");
                    StockAfterSaleRestore fact = new StockAfterSaleRestore();
                    fact.setOrderId(command.orderId());
                    fact.setDishId(command.dishId());
                    fact.setRequestNo(command.requestNo());
                    fact.setAfterSaleNo(command.afterSaleNo());
                    fact.setQuantity(command.quantity());
                    fact.setCreateTime(LocalDateTime.now());
                    require(partialRestores.insert(fact) == 1, "库存恢复事实保存失败");
                });
    }

    /** 整单调用先持有同一菜品锁，仅补尚未被独立售后恢复的数量。 */
    int remainingForWholeRestore(Long orderId, Long dishId, int original) {
        if (!ready) return original;
        long restored = partialRestores.restored(orderId, dishId);
        require(restored <= original, "独立售后数量超过原库存");
        return Math.toIntExact(original - restored);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new BusinessException(409, message);
    }
}
