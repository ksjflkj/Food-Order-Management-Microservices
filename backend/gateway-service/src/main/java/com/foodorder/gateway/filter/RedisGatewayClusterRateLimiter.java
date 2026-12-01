package com.foodorder.gateway.filter;

import com.foodorder.gateway.config.GatewayClusterRateLimitBudget;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

@Slf4j
@Component
public class RedisGatewayClusterRateLimiter {
    /**
     * 三个维度（route 总量 / 单用户 / 单 IP）必须在同一个脚本里「先全查、全过才全扣」。
     * 分成三次调用或者边查边扣都会留下部分计费：route 扣掉了、user 没过，那份 route 额度
     * 就废在一个被拒的请求上——和「集群排在本机之前」是同一类浪费，只是发生在维度之间。
     *
     * <p>返回值把「哪一维拒的」带回来，运维才知道该调哪个额度：0=放行，1=route，2=user，3=IP。
     * 越靠后的维度越具体，但检查顺序取 route→user→IP，和阈值从粗到细一致。
     *
     * <p>KEYS 固定三个槽位，未启用的维度传空字符串占位（limit 为 0 时脚本不碰那个 key）；
     * 槽位固定让脚本没有分支上的 key 数量差异，也避免 Redis Cluster 下 KEYS 数量不定。
     *
     * <p><b>算法是漏桶（GCRA），不是固定窗口。</b>固定窗口在桶翻转的那一瞬间把全部额度一次性
     * 放回来，于是对齐边界就能在毫秒级内打进 2 倍额度：窗口末尾打满 L 个，翻转后立刻再打 L 个。
     * 而且这不是一次性的，每个窗口都能重放一遍——下游看到的是一串 2L 的尖峰，而配置写的是 L。
     * 漏桶把额度按时间连续发放（每 {@code window/limit} 微秒回一个），瞬时上限就是桶容量 L 本身，
     * 打满之后只能按均速走，想再拿一次满桶得先空闲整个 window。语义从此是「持续速率 L/window，
     * 突发容忍 L」，两个都是配出来的，不再取决于请求落在墙上时钟的哪一侧。
     *
     * <p>存的是理论到达时间 TAT（微秒，Redis 服务端时间）：{@code tat <= now} 表示桶是满的。
     * 判定条件 {@code tat - now <= window - interval} 等价于「已用额度 < L」。TAT 只落成整数
     * 微秒（Lua 的 {@code tostring} 对浮点走 %.14g，会把 16 位的微秒时间戳截成科学计数法），
     * 向下取整每次最多让调用方多占 1 微秒——300 QPS 下是 0.03% 的速率误差，可以忽略。
     *
     * <p>字段名从 {@code bucket}/{@code count} 换成 {@code tat}，但仍然用 HASH 而不是 STRING：
     * 灰度升级时旧 key 还在（TTL 最多一个 window），STRING 上做 HGET 会 WRONGTYPE，
     * 而 WRONGTYPE 是确定性故障——写入口会在整个 window 里全部 503。同类型则平滑过渡：
     * 第一次碰到没有 {@code tat} 字段的旧 key 就整个 DEL 重建，顺手清掉旧字段。
     */
    private static final DefaultRedisScript<Long> ACQUIRE_SCRIPT = new DefaultRedisScript<>("""
            local now = redis.call('TIME')
            local nowMicros = tonumber(now[1]) * 1000000 + tonumber(now[2])
            local windowMicros = tonumber(ARGV[1]) * 1000000

            -- 第一遍只读：任一维超限就直接返回，不留下任何计费
            local newTat = {}
            local hadTat = {}
            for i = 1, 3 do
                local limit = tonumber(ARGV[i + 1])
                if limit > 0 then
                    local interval = windowMicros / limit
                    local stored = redis.call('HGET', KEYS[i], 'tat')
                    hadTat[i] = stored and true or false
                    local tat = tonumber(stored or '0') or 0
                    if tat < nowMicros then
                        tat = nowMicros
                    end
                    -- tat - now 是已用额度换算成的时间；超过 window - interval 就说明
                    -- 连一个 interval 的余量都没有了。
                    if tat + interval - nowMicros > windowMicros then
                        return i
                    end
                    newTat[i] = tat + interval
                end
            end

            -- 第二遍才写：到这里三维都有余量
            for i = 1, 3 do
                local limit = tonumber(ARGV[i + 1])
                if limit > 0 then
                    local key = KEYS[i]
                    if not hadTat[i] then
                        -- 没有 tat 字段：要么是新 key（DEL 是空操作），要么是旧固定窗口留下的
                        -- bucket/count。删掉重建，旧字段不用留着等 TTL 自己烂在里面。
                        redis.call('DEL', key)
                    end
                    local tat = math.floor(newTat[i])
                    redis.call('HSET', key, 'tat', string.format('%d', tat))
                    -- 每次写都无条件重设过期，且直接按 TAT 算：key 只要活到 TAT 就够了
                    -- （那时桶已经满，删掉和留着等价）。原来的「TTL < window 才 EXPIRE」有个
                    -- 坑——TTL 只返回整秒并向上取整，window=1s 时剩 0.5s 也报 1，于是不续期，
                    -- key 在 TAT 之前就没了，欠的额度跟着一起没了。多给 1 秒宽限抵消取整。
                    redis.call('PEXPIRE', key, math.floor((tat - nowMicros) / 1000) + 1000)
                end
            end
            return 0
            """, Long.class);

    private static final String UNUSED_KEY_SLOT = "";

    /**
     * Redis 用错误回复的首个单词表明这次失败会不会自愈。这几个是会的：LOADING（正在载入
     * 数据集，重启或副本同步中）、BUSY（有脚本正在跑）、CLUSTERDOWN / MASTERDOWN /
     * TRYAGAIN（分片拓扑不完整或正在迁移）、MOVED / ASK（Lettuce 通常自己处理完了，漏到
     * 这里说明拓扑刚变）、READONLY（写到了副本上，failover 期间的正常现象）。
     *
     * <p>其余的错误回复（脚本编译/运行报错、NOPERM、CROSSSLOT、WRONGTYPE）不会自愈：
     * 同样的请求下一次、下一万次都会失败。见 {@link #classify}。
     */
    private static final Set<String> TRANSIENT_SERVER_REPLIES = Set.of(
            "LOADING", "BUSY", "CLUSTERDOWN", "MASTERDOWN", "TRYAGAIN", "MOVED", "ASK", "READONLY");

    /**
     * 确定性故障会在**每个**请求上重现。不限速地打日志，等于让一个限流器的 bug 顺手把
     * 磁盘和日志管道也打满——那是比原故障更大的事故。首次立即打（初值 0），之后每分钟一条。
     */
    private static final long FAULT_LOG_INTERVAL_MILLIS = 60_000L;

    private final AtomicLong lastFaultLogMillis = new AtomicLong();

    private final ReactiveStringRedisTemplate redisTemplate;

    public RedisGatewayClusterRateLimiter(ReactiveStringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * @param budget  由调用方取好的预算快照。额度不在这里现读，是为了让一次请求的六项参数
     *                （window、三个维度的额度、keyPrefix、redisTimeout）来自同一份快照——热刷新
     *                插在中间时，逐项去读会拿到「新 window + 旧额度」这种从未被校验过的组合。
     * @param userId  网关鉴权后写入的 {@code X-User-Id}，匿名请求为 null——此时跳过 user 维度而
     *                不是把所有匿名请求记到一个共享桶里：那等于把整个匿名面的额度合并成一份，
     *                一个人就能锁死所有人，和代理后面 IP 坍缩是同一种自伤。
     * @param clientIp 网关对每个请求都设置的 {@code X-Client-IP}；为 null 时同理跳过。
     */
    public Mono<Decision> acquire(
            GatewayClusterRateLimitBudget budget,
            String routeId,
            String userId,
            String clientIp
    ) {
        long routePermits = budget.permitsPerWindow(routeId);
        if (routePermits <= 0) {
            // 启用时启动期已强制每条受管 route 都有正的总量，过滤器也只对受管 route 调这里，
            // 所以走到这一步意味着配置和调用方对不上——是 bug，不是 Redis 出事。
            return Mono.just(faulted("route " + routeId + " has no positive cluster budget"));
        }
        long userPermits = userId == null ? 0 : budget.userPermitsPerWindow(routeId);
        long ipPermits = clientIp == null ? 0 : budget.ipPermitsPerWindow(routeId);

        List<String> keys = new ArrayList<>(3);
        keys.add(bucketKey(budget, routeId, "route", null));
        keys.add(userPermits > 0 ? bucketKey(budget, routeId, "user", userId) : UNUSED_KEY_SLOT);
        keys.add(ipPermits > 0 ? bucketKey(budget, routeId, "ip", clientIp) : UNUSED_KEY_SLOT);

        return redisTemplate.execute(
                        ACQUIRE_SCRIPT,
                        keys,
                        List.of(String.valueOf(budget.window().toSeconds()),
                                String.valueOf(routePermits),
                                String.valueOf(userPermits),
                                String.valueOf(ipPermits)))
                .next()
                .map(this::toDecision)
                .switchIfEmpty(Mono.fromSupplier(() ->
                        faulted("script returned no value for route " + routeId)))
                .timeout(budget.redisTimeout())
                .onErrorResume(error -> Mono.just(classifyAndLog(error, routeId)));
    }

    /**
     * 「Redis 报错了」不是一种情况，是两种，处置正好相反：
     *
     * <ul>
     *   <li>连不上、超时、正在载入——依赖抖动。等一会儿自己就好了，值班该看 Redis。</li>
     *   <li>脚本编译/运行报错、ACL 没授权 EVAL、key 前缀撞上了别的数据结构（WRONGTYPE）、
     *       CROSSSLOT——这些是我们自己的 bug 或配错。同一个请求下一万次还是失败。</li>
     * </ul>
     *
     * 全都压成一个 UNAVAILABLE 的代价不是少了个标签，而是**告警指向错误的方向**：第二类
     * 发生时，所有写入口会永久 503、所有读入口静默放行（集群限流等于没开），而告警说的是
     * 「Redis 依赖不可用」——值班去查一个完全健康的 Redis，能查很久。
     *
     * <p>注意分类和名字的直觉是反的：{@link RedisSystemException} 才是确定性故障的载体。
     * Lettuce 把服务端的错误回复（{@code RedisCommandExecutionException}）统一转成它，而连接
     * 失败和命令超时另有 {@link RedisConnectionFailureException} / {@link QueryTimeoutException}。
     * 也就是说「system exception」表示的是「服务端拒绝了这条命令」，不是「服务端出了故障」。
     *
     * <p>认不出来的异常按 UNAVAILABLE 处理而不是 FAULTED：真抖动被误报成「有 bug」会把人叫起来
     * 查一个不存在的 bug，而漏判只是维持现状。同时打一条 WARN 带类型名，下次就能把它加进来。
     */
    Classification classify(Throwable error) {
        boolean sawServerReply = false;
        for (Throwable cause = error; cause != null; cause = nextCause(cause)) {
            if (cause instanceof TimeoutException
                    || cause instanceof QueryTimeoutException
                    || cause instanceof RedisConnectionFailureException) {
                return Classification.TRANSIENT;
            }
            if (startsWithTransientServerReply(cause.getMessage())) {
                return Classification.TRANSIENT;
            }
            sawServerReply |= cause instanceof RedisSystemException;
        }
        return sawServerReply ? Classification.DETERMINISTIC : Classification.UNCLASSIFIED;
    }

    private Decision classifyAndLog(Throwable error, String routeId) {
        return switch (classify(error)) {
            case TRANSIENT -> Decision.UNAVAILABLE;
            case DETERMINISTIC -> {
                logFault("Gateway cluster rate limit is faulted, not degraded: route={} type={} reply={}",
                        routeId, error.getClass().getSimpleName(), serverReply(error));
                yield Decision.FAULTED;
            }
            case UNCLASSIFIED -> {
                // 未分类的异常按依赖不可用走，但要留下类型名——分类表就是这样长出来的。
                log.warn("Gateway cluster rate limit hit an unclassified error, treating it as a dependency"
                        + " outage: route={} type={}", routeId, error.getClass().getSimpleName());
                yield Decision.UNAVAILABLE;
            }
        };
    }

    /**
     * 分类结果和 {@link Decision} 分开：{@code UNCLASSIFIED} 是内部判断，对外仍然按
     * {@code UNAVAILABLE} 走，不该出现在过滤器要穷举的那个枚举里。
     */
    enum Classification {
        TRANSIENT,
        DETERMINISTIC,
        UNCLASSIFIED
    }

    /**
     * @return 服务端错误回复的首个单词（{@code ERR}、{@code NOPERM}、{@code WRONGTYPE} 等），
     *         没有则返回 {@code unknown}。只取首个单词：后面跟的是脚本源码片段和行号，进日志
     *         会把一行日志撑成一页，而定位靠的是这个错误码加 route id。
     */
    private static String serverReply(Throwable error) {
        for (Throwable cause = error; cause != null; cause = nextCause(cause)) {
            String message = cause.getMessage();
            if (cause instanceof RedisSystemException || message == null) {
                continue;
            }
            String trimmed = message.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int space = trimmed.indexOf(' ');
            return space < 0 ? trimmed : trimmed.substring(0, space);
        }
        return "unknown";
    }

    private static boolean startsWithTransientServerReply(String message) {
        if (message == null) {
            return false;
        }
        String trimmed = message.trim();
        for (String reply : TRANSIENT_SERVER_REPLIES) {
            if (trimmed.startsWith(reply)) {
                return true;
            }
        }
        return false;
    }

    /** 自引用的 cause 会让遍历死循环；Redis 客户端不这么干，但这里不值得赌。 */
    private static Throwable nextCause(Throwable cause) {
        Throwable next = cause.getCause();
        return next == cause ? null : next;
    }

    private Decision faulted(String reason) {
        logFault("Gateway cluster rate limit is faulted, not degraded: {}", reason);
        return Decision.FAULTED;
    }

    private void logFault(String format, Object... args) {
        if (!shouldLogFault(System.currentTimeMillis())) {
            return;
        }
        log.error(format, args);
    }

    /**
     * 脚本坏了就是每个请求都坏，ERROR 一请求一条会把日志刷爆，反而把带 reply= 错误码的
     * 第一条冲掉。所以限速，但初值 0 保证第一条永远打得出来。单独一个方法是为了能直接
     * 断言这条时序，不用给测试挂日志 appender。
     */
    boolean shouldLogFault(long nowMillis) {
        long last = lastFaultLogMillis.get();
        return nowMillis - last >= FAULT_LOG_INTERVAL_MILLIS
                && lastFaultLogMillis.compareAndSet(last, nowMillis);
    }

    /**
     * {@code {routeId}} 是 Redis Cluster 的 hash tag：一条 route 的三个维度必须落在同一个 slot，
     * 否则多 key 脚本在 cluster 模式下直接被拒。单实例 Redis 上它无害，先写对省得将来分片时
     * 才发现集群限流本身不能上集群。
     */
    private String bucketKey(
            GatewayClusterRateLimitBudget budget,
            String routeId,
            String dimension,
            String value
    ) {
        String prefix = budget.keyPrefix() + ":{" + routeId + "}:" + dimension;
        return value == null ? prefix : prefix + ":" + value;
    }

    private Decision toDecision(Long blockedDimension) {
        return switch (blockedDimension.intValue()) {
            case 0 -> Decision.ALLOWED;
            case 1 -> Decision.REJECTED_ROUTE;
            case 2 -> Decision.REJECTED_USER;
            case 3 -> Decision.REJECTED_IP;
            // 约定外的返回值意味着脚本和调用方对不上，而不是 Redis 出事——同一个脚本下一次
            // 还是返回它。当成放行更危险，当成依赖抖动会指错方向。
            default -> faulted("script returned an out-of-contract value: " + blockedDimension);
        };
    }

    public enum Decision {
        ALLOWED,
        REJECTED_ROUTE,
        REJECTED_USER,
        REJECTED_IP,
        /** 依赖抖动：连不上、超时、正在载入。会自愈，值班查 Redis。 */
        UNAVAILABLE,
        /** 确定性故障：脚本报错、没授权、key 前缀撞类型。不会自愈，值班查我们自己的改动。 */
        FAULTED;

        public boolean isRejected() {
            return this == REJECTED_ROUTE || this == REJECTED_USER || this == REJECTED_IP;
        }

        /**
         * 两者的**流量**处置相同（写 fail-closed、安全读回退本机），区别只在告警指向哪儿。
         * 故障时不放开写：限流器自己坏了不构成放开资金写的理由。
         */
        public boolean isUnusable() {
            return this == UNAVAILABLE || this == FAULTED;
        }
    }
}
