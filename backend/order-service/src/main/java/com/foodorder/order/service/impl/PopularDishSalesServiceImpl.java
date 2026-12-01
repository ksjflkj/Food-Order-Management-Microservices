package com.foodorder.order.service.impl;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import com.foodorder.order.mapper.PopularDishSalesMapper;
import com.foodorder.order.service.PopularDishSalesService;
import com.foodorder.order.vo.PopularDishSalesVO;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class PopularDishSalesServiceImpl implements PopularDishSalesService {
    static final int MAX_CANDIDATES = 500;
    static final Duration CACHE_TTL = Duration.ofSeconds(60);
    private static final List<String> PAID_STATUSES = List.of(OrderStatus.PAID, OrderStatus.ACCEPTED,
            OrderStatus.READY_FOR_RECEIPT, OrderStatus.COMPLETED, OrderStatus.RECEIVED,
            OrderStatus.REFUND_PENDING, OrderStatus.REFUND_REJECTED, OrderStatus.REFUND_ARBITRATING);

    private final PopularDishSalesMapper mapper;
    private final Clock clock;
    private final Cache<Boolean, PopularDishSalesVO> cache;

    @Autowired
    public PopularDishSalesServiceImpl(PopularDishSalesMapper mapper) {
        this(mapper, Clock.systemDefaultZone(), Ticker.systemTicker());
    }

    PopularDishSalesServiceImpl(PopularDishSalesMapper mapper, Clock clock, Ticker ticker) {
        this.mapper = mapper;
        this.clock = clock;
        this.cache = Caffeine.newBuilder().maximumSize(1).expireAfterWrite(CACHE_TTL).ticker(ticker).build();
    }

    @Override
    public PopularDishSalesVO getLastSevenDays() {
        // 固定键且同实例合并加载：首页访问不能变成每次都聚合七天订单，失败不缓存为空榜。
        return cache.get(Boolean.TRUE, ignored -> load());
    }

    private PopularDishSalesVO load() {
        Instant end = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        Instant start = end.minus(Duration.ofDays(7));
        // 支付确认 Outbox 沿用订单服务本地 DATETIME，不能用下单时间或派发完成时间替代。
        var rows = mapper.selectLastSevenDays(LocalDateTime.ofInstant(start, clock.getZone()),
                LocalDateTime.ofInstant(end, clock.getZone()), PAID_STATUSES, MAX_CANDIDATES + 1);
        boolean more = rows.size() > MAX_CANDIDATES;
        var items = PopularDishSalesVoMapper.INSTANCE.toItems(rows.subList(0, Math.min(rows.size(), MAX_CANDIDATES)));
        return new PopularDishSalesVO(start, end, List.copyOf(items), more);
    }
}
