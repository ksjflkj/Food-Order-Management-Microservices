package com.foodorder.order.service.impl;

import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.mapper.OrderQuoteMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Service
public class OrderQuoteCleanupService {
    private final OrderQuoteMapper quotes;
    private final OrderMapper orders;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public OrderQuoteCleanupService(
            OrderQuoteMapper quotes,
            OrderMapper orders,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.quotes = quotes;
        this.orders = orders;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    public int cleanupExpiredQuotes(int batchSize) {
        Integer deleted =
                transactions.execute(
                        status -> {
                            int count = 0;
                            // 与创建保持“报价行→订单引用”的锁顺序；当前读排除已接受报价，不依赖旧一致性快照。
                            var candidates =
                                    quotes.lockExpired(
                                            LocalDateTime.ofInstant(
                                                    clock.instant(), ZoneOffset.UTC),
                                            Math.min(100, Math.max(1, batchSize)));
                            for (var quote : candidates) {
                                if (orders.findQuoteReferenceForUpdate(quote.getQuoteNo())
                                        == null) {
                                    count += quotes.deleteById(quote.getQuoteNo());
                                }
                            }
                            return count;
                        });
        return deleted == null ? 0 : deleted;
    }
}
