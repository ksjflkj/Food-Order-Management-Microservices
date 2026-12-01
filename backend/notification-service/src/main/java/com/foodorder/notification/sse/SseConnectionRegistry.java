package com.foodorder.notification.sse;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.notification.config.NotificationSseProperties;
import com.foodorder.notification.metrics.NotificationSseMetrics;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 保存本实例上活跃的 SSE 连接。key = receiverType:receiverId（ADMIN 用固定 all 桶），
 * 同一接收人可有多个 emitter（多标签页）。emitter 结束/超时/出错时自动摘除，避免泄漏。
 * 多实例部署下，每个实例只持有连到自己的连接；跨实例投递依赖 Redis 广播后各实例本地查表。
 */
@Component
@Slf4j
public class SseConnectionRegistry {
    private static final String ADMIN_BUCKET = "all";
    /** Default kept package-visible only for legacy test loops. Runtime uses configuration properties. */
    static final int MAX_CONNECTIONS_PER_OWNER = 10;

    /** 投递桶：key = receiverType:receiverId（ADMIN 共用 all 桶）。dispatch/心跳按此查表。 */
    private final Map<String, Set<SseEmitter>> connections = new ConcurrentHashMap<>();
    /**
     * 配额桶：key = receiverType:owner:登录用户ID。
     *
     * <p>不能拿投递桶来限额：ADMIN 的投递 key 是固定的 {@code ADMIN:all}，
     * 所有管理员共用一个桶，按桶限额会变成"全体管理员合计 10 条"，
     * 一个管理员开几个标签页就能把其他管理员挡在门外。
     * "事件该发给谁"与"这条连接算谁的额度"是两个问题，因此分成两张表。
     */
    private final Map<String, Set<SseEmitter>> ownerConnections = new ConcurrentHashMap<>();
    /** emitter → 配额桶 key。dispatch/心跳摘除失效连接时只有 emitter，靠这张表回查该退谁的额度。 */
    private final Map<SseEmitter, String> emitterOwners = new ConcurrentHashMap<>();
    /** A lease set makes release idempotent across completion/error/timeout races. */
    private final Set<SseEmitter> instanceLeases = ConcurrentHashMap.newKeySet();
    /** emitter -> cluster lease; absent when the optional cluster quota is disabled. */
    private final Map<SseEmitter, NotificationSseClusterQuota.Lease> clusterLeases =
            new ConcurrentHashMap<>();
    /** 每条连接的串行发送状态。队列与 running 一起受 state 本身的锁保护。 */
    private final Map<SseEmitter, SendState> sendStates = new ConcurrentHashMap<>();
    private final ExecutorService sendExecutor;
    private final int maxPendingEventsPerEmitter;
    private final int maxConnectionsPerOwner;
    private final Semaphore instanceSlots;
    private final NotificationSseMetrics metrics;
    private final NotificationSseClusterQuota clusterQuota;

    public SseConnectionRegistry() {
        this(new NotificationSseProperties());
    }

    @Autowired
    public SseConnectionRegistry(
            NotificationSseProperties properties,
            NotificationSseMetrics metrics,
            NotificationSseClusterQuota clusterQuota
    ) {
        this(properties, createSendExecutor(properties), metrics, clusterQuota);
    }

    public SseConnectionRegistry(NotificationSseProperties properties) {
        this(properties, createSendExecutor(properties), NotificationSseMetrics.noop(),
                NotificationSseClusterQuota.disabled());
    }

    SseConnectionRegistry(NotificationSseProperties properties, ExecutorService sendExecutor) {
        this(properties, sendExecutor, NotificationSseMetrics.noop(),
                NotificationSseClusterQuota.disabled());
    }

    SseConnectionRegistry(
            NotificationSseProperties properties,
            ExecutorService sendExecutor,
            NotificationSseMetrics metrics
    ) {
        this(properties, sendExecutor, metrics, NotificationSseClusterQuota.disabled());
    }

    SseConnectionRegistry(
            NotificationSseProperties properties,
            ExecutorService sendExecutor,
            NotificationSseMetrics metrics,
            NotificationSseClusterQuota clusterQuota
    ) {
        properties.validate();
        this.maxPendingEventsPerEmitter = properties.getMaxPendingEventsPerEmitter();
        this.maxConnectionsPerOwner = properties.getMaxConnectionsPerOwner();
        this.instanceSlots = new Semaphore(properties.getMaxConnectionsPerInstance(), true);
        this.sendExecutor = sendExecutor;
        this.metrics = metrics;
        this.clusterQuota = clusterQuota;
        metrics.bind(this);
    }

    /** Existing test seam retained; production uses NotificationSseProperties. */
    SseConnectionRegistry(int maxPendingEventsPerEmitter, ExecutorService sendExecutor) {
        this(propertiesWithMaxPendingEvents(maxPendingEventsPerEmitter), sendExecutor,
                NotificationSseMetrics.noop(), NotificationSseClusterQuota.disabled());
    }

    SseConnectionRegistry(
            int maxPendingEventsPerEmitter,
            ExecutorService sendExecutor,
            NotificationSseMetrics metrics
    ) {
        this(propertiesWithMaxPendingEvents(maxPendingEventsPerEmitter), sendExecutor, metrics,
                NotificationSseClusterQuota.disabled());
    }

    /**
     * 登记一条连接。{@code ownerUserId} 是网关注入的登录用户 ID，仅用于限额；
     * 投递仍按 {@code receiverType/receiverId} 走原有语义。
     *
     * @throws com.foodorder.common.exception.BusinessException 超过 owner 或实例连接上限时抛 429
     */
    public SseEmitter register(String receiverType, Long receiverId, Long ownerUserId, SseEmitter emitter) {
        String key = key(receiverType, receiverId);
        String ownerKey = ownerKey(receiverType, ownerUserId);
        if (!instanceSlots.tryAcquire()) {
            metrics.recordRejection(NotificationSseMetrics.RejectionScope.INSTANCE);
            log.warn("[sse-register] rejected, instance already holds {} connections", instanceConnectionCount());
            throw new BusinessException(429, "当前实例连接数已达上限，请稍后重试");
        }
        if (!instanceLeases.add(emitter)) {
            instanceSlots.release();
            throw new IllegalArgumentException("emitter is already registered");
        }
        // 用 compute 拿到 per-key 互斥：否则 N 个并发请求会同时读到 size < 上限，一起挤进来，
        // 限额形同虚设（先查后加的典型 TOCTOU）。
        boolean[] accepted = {false};
        try {
            ownerConnections.compute(ownerKey, (k, current) -> {
                Set<SseEmitter> owned = current == null ? ConcurrentHashMap.newKeySet() : current;
                if (owned.size() >= maxConnectionsPerOwner) {
                    return owned;
                }
                owned.add(emitter);
                accepted[0] = true;
                return owned;
            });
            if (!accepted[0]) {
                metrics.recordRejection(NotificationSseMetrics.RejectionScope.OWNER);
                log.warn("[sse-register] rejected, owner={} already holds {} connections", ownerKey, maxConnectionsPerOwner);
                throw new BusinessException(429, "连接数已达上限，请关闭多余页面后重试");
            }
            emitterOwners.put(emitter, ownerKey);

            NotificationSseClusterQuota.Lease clusterLease = clusterQuota.acquire();
            clusterLeases.put(emitter, clusterLease);

            sendStates.put(emitter, new SendState(key));
            Set<SseEmitter> emitters = connections.computeIfAbsent(key, k -> ConcurrentHashMap.newKeySet());
            emitters.add(emitter);
            emitter.onCompletion(() -> remove(key, emitter));
            emitter.onTimeout(() -> {
                emitter.complete();
                remove(key, emitter);
            });
            emitter.onError(ex -> remove(key, emitter));
            return emitter;
        } catch (RuntimeException ex) {
            // remove() is idempotent and returns both owner and instance leases.
            remove(key, emitter);
            throw ex;
        }
    }

    /**
     * 把一个已构建好的事件异步投递给某接收人在本实例上的所有连接。
     * 返回已接受投递的连接数；后台发送失败或过载的连接会被摘除。
     */
    public int dispatch(String receiverType, Long receiverId, SseEmitter.SseEventBuilder event) {
        Set<SseEmitter> emitters = connections.get(key(receiverType, receiverId));
        if (emitters == null || emitters.isEmpty()) {
            return 0;
        }
        Set<SseEmitter.DataWithMediaType> frame = snapshot(event);
        int accepted = 0;
        for (SseEmitter emitter : emitters) {
            if (enqueue(emitter, frame)) {
                accepted++;
            }
        }
        return accepted;
    }

    /**
     * 向本实例所有连接发送保活/清理探测。发送失败的连接会被摘除。
     */
    public void broadcastHeartbeat(SseEmitter.SseEventBuilder heartbeat) {
        Set<SseEmitter.DataWithMediaType> frame = snapshot(heartbeat);
        connections.forEach((key, emitters) -> {
            for (SseEmitter emitter : emitters) {
                enqueue(emitter, frame);
            }
        });
    }

    int connectionCount(String receiverType, Long receiverId) {
        Set<SseEmitter> emitters = connections.get(key(receiverType, receiverId));
        return emitters == null ? 0 : emitters.size();
    }

    /**
     * 向一条已登记的连接异步投递事件。初始事件也必须走这个入口，
     * 避免与 Redis 通知或心跳并发调用同一 emitter。
     */
    public boolean enqueue(SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        return enqueue(emitter, snapshot(event));
    }

    private static Set<SseEmitter.DataWithMediaType> snapshot(SseEmitter.SseEventBuilder event) {
        // build() mutates Spring's builder and returns its live set. Build once before
        // fan-out; concurrent recipients must never modify a frame another is sending.
        return Collections.unmodifiableSet(new LinkedHashSet<>(event.build()));
    }

    private boolean enqueue(SseEmitter emitter, Set<SseEmitter.DataWithMediaType> event) {
        SendState state = sendStates.get(emitter);
        if (state == null) {
            return false;
        }

        boolean schedule = false;
        boolean overloaded = false;
        synchronized (state) {
            if (state.closed) {
                return false;
            }
            if (state.pending.size() >= maxPendingEventsPerEmitter) {
                state.closed = true;
                state.pending.clear();
                overloaded = true;
            } else {
                state.pending.add(event);
                if (!state.running) {
                    state.running = true;
                    schedule = true;
                }
            }
        }

        if (overloaded) {
            metrics.recordDrop(NotificationSseMetrics.DropReason.EMITTER_QUEUE_FULL);
            log.warn("[sse-dispatch] emitter queue overloaded, dropping connection, key={}", state.key);
            completeAndRemove(state, emitter);
            return false;
        }
        if (schedule && !scheduleDrain(state, emitter)) {
            return false;
        }
        return true;
    }

    private boolean scheduleDrain(SendState state, SseEmitter emitter) {
        try {
            sendExecutor.execute(() -> drain(state, emitter));
            return true;
        } catch (RejectedExecutionException ex) {
            synchronized (state) {
                state.closed = true;
                state.running = false;
                state.pending.clear();
            }
            metrics.recordDrop(NotificationSseMetrics.DropReason.EXECUTOR_REJECTED);
            log.warn("[sse-dispatch] send executor overloaded, dropping connection, key={}", state.key);
            completeAndRemove(state, emitter);
            return false;
        }
    }

    private void drain(SendState state, SseEmitter emitter) {
        while (true) {
            Set<SseEmitter.DataWithMediaType> event;
            synchronized (state) {
                if (state.closed) {
                    state.running = false;
                    return;
                }
                event = state.pending.poll();
                if (event == null) {
                    state.running = false;
                    return;
                }
            }
            try {
                emitter.send(event);
            } catch (IOException | IllegalStateException ex) {
                metrics.recordDrop(NotificationSseMetrics.DropReason.SEND_FAILURE);
                completeAndRemove(state, emitter);
                return;
            }
        }
    }

    private void completeAndRemove(SendState state, SseEmitter emitter) {
        remove(state.key, emitter);
        try {
            emitter.complete();
        } catch (IllegalStateException ignored) {
            // 容器可能已先一步完成该 emitter。
        }
    }

    private void remove(String key, SseEmitter emitter) {
        // 先退配额再摘投递桶：dispatch/心跳摘除失效连接时只传了 emitter，
        // 漏掉这一步的话额度只减不增，用户重连几次就会被自己的僵尸连接挡住。
        SendState state = sendStates.remove(emitter);
        if (state != null) {
            synchronized (state) {
                state.closed = true;
                state.pending.clear();
            }
        }
        releaseClusterSlot(emitter);
        releaseOwnerSlot(emitter);
        releaseInstanceSlot(emitter);
        Set<SseEmitter> emitters = connections.get(key);
        if (emitters == null) {
            return;
        }
        emitters.remove(emitter);
        if (emitters.isEmpty()) {
            // 用 compute 保证「判空即删」与并发写入互斥，避免删掉刚被其他线程放入 emitter 的桶。
            connections.compute(key, (k, current) -> current == null || current.isEmpty() ? null : current);
        }
    }

    private void releaseOwnerSlot(SseEmitter emitter) {
        String ownerKey = emitterOwners.remove(emitter);
        if (ownerKey == null) {
            return;
        }
        ownerConnections.compute(ownerKey, (k, current) -> {
            if (current == null) {
                return null;
            }
            current.remove(emitter);
            return current.isEmpty() ? null : current;
        });
    }

    private void releaseClusterSlot(SseEmitter emitter) {
        NotificationSseClusterQuota.Lease lease = clusterLeases.remove(emitter);
        if (lease == null) {
            return;
        }
        try {
            lease.close();
        } catch (RuntimeException exception) {
            log.warn("[sse-register] failed to release cluster connection lease, failureType={}",
                    exception.getClass().getSimpleName());
        }
    }

    private void releaseInstanceSlot(SseEmitter emitter) {
        if (instanceLeases.remove(emitter)) {
            instanceSlots.release();
        }
    }

    int ownerConnectionCount(String receiverType, Long ownerUserId) {
        Set<SseEmitter> owned = ownerConnections.get(ownerKey(receiverType, ownerUserId));
        return owned == null ? 0 : owned.size();
    }

    public int instanceConnectionCount() {
        return instanceLeases.size();
    }

    public double sendExecutorActiveCount() {
        if (sendExecutor instanceof ThreadPoolExecutor executor) {
            return executor.getActiveCount();
        }
        return Double.NaN;
    }

    public double sendExecutorQueueSize() {
        if (sendExecutor instanceof ThreadPoolExecutor executor) {
            return executor.getQueue().size();
        }
        return Double.NaN;
    }

    private String key(String receiverType, Long receiverId) {
        String bucket = receiverId == null ? ADMIN_BUCKET : String.valueOf(receiverId);
        return receiverType + ":" + bucket;
    }

    private String ownerKey(String receiverType, Long ownerUserId) {
        return receiverType + ":owner:" + ownerUserId;
    }

    @PreDestroy
    void shutdown() {
        sendStates.forEach((emitter, state) -> completeAndRemove(state, emitter));
        clusterLeases.forEach((emitter, lease) -> releaseClusterSlot(emitter));
        instanceLeases.forEach(this::releaseInstanceSlot);
        sendExecutor.shutdownNow();
    }

    private static ExecutorService createSendExecutor(NotificationSseProperties properties) {
        properties.validate();
        AtomicInteger sequence = new AtomicInteger();
        ThreadFactory threadFactory = task -> {
            Thread thread = new Thread(task, "sse-send-" + sequence.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
        return new ThreadPoolExecutor(
                properties.getSendThreads(),
                properties.getSendThreads(),
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(properties.getSendExecutorQueueCapacity()),
                threadFactory,
                new ThreadPoolExecutor.AbortPolicy());
    }

    private static NotificationSseProperties propertiesWithMaxPendingEvents(int maxPendingEventsPerEmitter) {
        NotificationSseProperties properties = new NotificationSseProperties();
        properties.setMaxPendingEventsPerEmitter(maxPendingEventsPerEmitter);
        return properties;
    }

    private static final class SendState {
        private final String key;
        private final Queue<Set<SseEmitter.DataWithMediaType>> pending = new ArrayDeque<>();
        private boolean running;
        private boolean closed;

        private SendState(String key) {
            this.key = key;
        }
    }
}
