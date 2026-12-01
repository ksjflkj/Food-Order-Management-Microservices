package com.foodorder.aichat.resilience;

import com.foodorder.aichat.config.AiStreamProperties;
import org.reactivestreams.Publisher;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

@Component
public class AiStreamGuard {
    private final AiStreamConcurrencyRegistry concurrencyRegistry;
    private final Duration idleTimeout;
    private final Duration maxDuration;

    public AiStreamGuard(AiStreamConcurrencyRegistry concurrencyRegistry, AiStreamProperties properties) {
        properties.validate();
        this.concurrencyRegistry = concurrencyRegistry;
        this.idleTimeout = properties.getIdleTimeout();
        this.maxDuration = properties.getMaxDuration();
    }

    public <T> Flux<T> protect(Long userId, String clientIp, Supplier<? extends Publisher<T>> sourceSupplier) {
        AiStreamConcurrencyRegistry.Lease lease = concurrencyRegistry.acquire(userId, clientIp);
        Publisher<T> source;
        try {
            source = Objects.requireNonNull(sourceSupplier.get(), "AI stream source must not be null");
        } catch (RuntimeException | Error ex) {
            lease.close();
            throw ex;
        }
        return enforceMaxDuration(Flux.from(source).timeout(idleTimeout))
                .doFinally(signal -> lease.close());
    }

    private <T> Flux<T> enforceMaxDuration(Flux<T> source) {
        return Flux.defer(() -> {
            AtomicBoolean deadlineReached = new AtomicBoolean();
            Mono<Long> deadline = Mono.delay(maxDuration)
                    .doOnNext(ignored -> deadlineReached.set(true));
            return source.takeUntilOther(deadline)
                    .concatWith(Flux.defer(() -> deadlineReached.get()
                            ? Flux.error(new TimeoutException("AI stream maximum duration exceeded"))
                            : Flux.empty()));
        });
    }
}
