package com.foodorder.common.client;

import com.foodorder.common.result.Result;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.function.ToLongFunction;

/** Collects the complete owner merchant ID set through bounded keyset pages. */
public final class OwnerMerchantPageSupport {
    public static final int PAGE_SIZE = 100;
    public static final int MAX_PAGES = 100;
    public static final int MAX_TOTAL_ITEMS = PAGE_SIZE * MAX_PAGES;
    static final long COLLECTION_DEADLINE_NANOS = TimeUnit.SECONDS.toNanos(4);

    private OwnerMerchantPageSupport() {
    }

    public static Result<List<Long>> collect(PageFetcher fetcher) {
        return collectItems(fetcher::fetch, Long::longValue);
    }

    /** Collects pages against a caller-owned absolute {@link System#nanoTime()} deadline. */
    public static Result<List<Long>> collectUntil(
            PageFetcher fetcher,
            LongSupplier nanoTime,
            long deadlineNanos
    ) {
        return collectItemsUntil(fetcher::fetch, Long::longValue, nanoTime, deadlineNanos);
    }

    public static <T> Result<List<T>> collectItems(
            ItemPageFetcher<T> fetcher,
            ToLongFunction<T> cursorExtractor
    ) {
        LongSupplier nanoTime = System::nanoTime;
        return collectItemsUntil(
                fetcher,
                cursorExtractor,
                nanoTime,
                nanoTime.getAsLong() + COLLECTION_DEADLINE_NANOS
        );
    }

    /** Collects typed pages against a caller-owned absolute {@link System#nanoTime()} deadline. */
    public static <T> Result<List<T>> collectItemsUntil(
            ItemPageFetcher<T> fetcher,
            ToLongFunction<T> cursorExtractor,
            LongSupplier nanoTime,
            long deadlineNanos
    ) {
        List<T> items = new ArrayList<>();
        long afterId = 0L;
        int pages = 0;
        while (true) {
            if (deadlineNanos - nanoTime.getAsLong() <= 0) {
                return Result.fail(503, "店铺分页收集超时");
            }
            boolean overflowProbe = pages == MAX_PAGES;
            int requestLimit = overflowProbe ? 1 : PAGE_SIZE;
            Result<List<T>> pageResult = fetcher.fetch(afterId, requestLimit);
            if (deadlineNanos - nanoTime.getAsLong() <= 0) {
                return Result.fail(503, "店铺分页收集超时");
            }
            if (pageResult == null) {
                return Result.fail(503, "店铺分页响应为空");
            }
            if (pageResult.getCode() != 200) {
                return pageResult;
            }
            if (pageResult.getData() == null) {
                return Result.fail(503, "店铺分页响应为空");
            }
            List<T> page = pageResult.getData();
            if (page.size() > requestLimit) {
                return Result.fail(503, "店铺分页响应超过约定上限");
            }
            if (page.isEmpty()) {
                return Result.success(List.copyOf(items));
            }
            long nextAfterId = afterId;
            for (T item : page) {
                if (item == null) {
                    return Result.fail(503, "店铺分页响应游标无效");
                }
                long itemId = cursorExtractor.applyAsLong(item);
                if (itemId <= nextAfterId) {
                    return Result.fail(503, "店铺分页响应游标无效");
                }
                if (!overflowProbe) {
                    items.add(item);
                }
                nextAfterId = itemId;
            }
            if (overflowProbe) {
                return Result.fail(413, "名下门店数量超过分页收集上限");
            }
            pages++;
            if (page.size() < requestLimit) {
                return Result.success(List.copyOf(items));
            }
            afterId = nextAfterId;
        }
    }

    @FunctionalInterface
    public interface PageFetcher {
        Result<List<Long>> fetch(Long afterId, Integer limit);
    }

    @FunctionalInterface
    public interface ItemPageFetcher<T> {
        Result<List<T>> fetch(Long afterId, Integer limit);
    }
}
