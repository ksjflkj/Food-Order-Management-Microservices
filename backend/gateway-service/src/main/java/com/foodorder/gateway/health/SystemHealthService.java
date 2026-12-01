package com.foodorder.gateway.health;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.ReactiveDiscoveryClient;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

@Service
@Slf4j
public class SystemHealthService {
    private static final Duration HEALTH_DEADLINE = Duration.ofSeconds(4);
    private static final int INSTANCE_PROBE_CONCURRENCY = 8;
    private static final List<ServiceDefinition> SERVICES = List.of(
            new ServiceDefinition("gateway", "gateway-service", 9000, true),
            new ServiceDefinition("auth-user", "auth-user-service", 9101, false),
            new ServiceDefinition("merchant", "merchant-service", 9102, false),
            new ServiceDefinition("product", "product-service", 9103, false),
            new ServiceDefinition("order", "order-service", 9104, false),
            new ServiceDefinition("marketing", "marketing-service", 9105, false),
            new ServiceDefinition("review", "review-service", 9106, false),
            new ServiceDefinition("ai-chat", "ai-chat-service", 9107, false),
            new ServiceDefinition("file", "file-service", 9108, false),
            new ServiceDefinition("payment", "payment-service", 9109, false),
            new ServiceDefinition("wallet", "wallet-service", 9110, false),
            new ServiceDefinition("notification", "notification-service", 9111, false),
            new ServiceDefinition("seckill", "seckill-service", 9114, false)
    );

    private final ReactiveDiscoveryClient discoveryClient;
    private final WebClient webClient;
    private final int gatewayPort;
    private final Duration probeTimeout;
    private final Duration healthDeadline;
    private final int instanceProbeConcurrency;
    private final Mono<SystemHealthSummary> cachedHealth;

    @Autowired
    public SystemHealthService(
            ReactiveDiscoveryClient discoveryClient,
            WebClient.Builder webClientBuilder,
            @Value("${server.port:9000}") int gatewayPort,
            @Value("${foodorder.gateway.system-health.probe-timeout:2s}") String probeTimeout,
            @Value("${foodorder.gateway.system-health.deadline:4s}") String healthDeadline,
            @Value("${foodorder.gateway.system-health.instance-probe-concurrency:8}") int instanceProbeConcurrency,
            @Value("${foodorder.gateway.system-health.cache-ttl:10s}") String cacheTtl
    ) {
        this(discoveryClient, webClientBuilder.build(), gatewayPort,
                parseDuration(probeTimeout, "system health probe timeout"),
                parseDuration(healthDeadline, "system health deadline"),
                instanceProbeConcurrency,
                parseDuration(cacheTtl, "system health cache TTL"));
    }

    SystemHealthService(
            ReactiveDiscoveryClient discoveryClient,
            WebClient webClient,
            int gatewayPort,
            Duration probeTimeout,
            Duration cacheTtl
    ) {
        this(discoveryClient, webClient, gatewayPort, probeTimeout,
                HEALTH_DEADLINE, INSTANCE_PROBE_CONCURRENCY, cacheTtl);
    }

    SystemHealthService(
            ReactiveDiscoveryClient discoveryClient,
            WebClient webClient,
            int gatewayPort,
            Duration probeTimeout,
            Duration healthDeadline,
            int instanceProbeConcurrency,
            Duration cacheTtl
    ) {
        this.discoveryClient = discoveryClient;
        this.webClient = webClient;
        this.gatewayPort = gatewayPort;
        this.probeTimeout = requirePositive(probeTimeout, "system health probe timeout");
        this.healthDeadline = requirePositive(healthDeadline, "system health deadline");
        if (instanceProbeConcurrency <= 0) {
            throw new IllegalArgumentException("system health instance probe concurrency must be positive");
        }
        this.instanceProbeConcurrency = instanceProbeConcurrency;
        this.cachedHealth = Mono.defer(this::collectHealth)
                .cache(requirePositive(cacheTtl, "system health cache TTL"));
    }

    public Mono<SystemHealthSummary> getHealth() {
        return cachedHealth;
    }

    private Mono<SystemHealthSummary> collectHealth() {
        return Flux.fromIterable(SERVICES)
                .flatMapSequential(this::discoverService, SERVICES.size())
                .collectList()
                .flatMap(this::probeInstances)
                .map(this::summarize)
                .timeout(healthDeadline)
                .onErrorResume(failure -> {
                    log.warn("System health collection failed; returning degraded summary: type={}",
                            failure.getClass().getSimpleName());
                    return Mono.fromSupplier(this::unavailableSummary);
                });
    }

    private Mono<DiscoveredService> discoverService(ServiceDefinition service) {
        if (service.local()) {
            return Mono.just(new DiscoveredService(service, List.of()));
        }

        return discoveryClient.getInstances(service.serviceId())
                .collectList()
                .timeout(probeTimeout)
                .onErrorResume(failure -> isRejected(failure)
                        ? Mono.error(failure)
                        : Mono.just(List.of()))
                .map(instances -> new DiscoveredService(service, instances));
    }

    private Mono<List<ServiceHealth>> probeInstances(List<DiscoveredService> discoveredServices) {
        return Flux.fromIterable(discoveredServices)
                .flatMapIterable(discovered -> discovered.instances().stream()
                        .map(instance -> new InstanceProbe(discovered.service(), instance))
                        .toList())
                .flatMap(probe -> isHealthy(probe.instance())
                                .map(healthy -> new ProbeResult(probe.service(), healthy)),
                        instanceProbeConcurrency)
                .collectList()
                .map(results -> buildServiceHealth(discoveredServices, results));
    }

    private Mono<Boolean> isHealthy(ServiceInstance instance) {
        URI healthUri = UriComponentsBuilder.fromUri(instance.getUri())
                .path("/actuator/health")
                .build(true)
                .toUri();

        return webClient.get()
                .uri(healthUri)
                .exchangeToMono(this::readHealthStatus)
                .timeout(probeTimeout)
                .onErrorResume(failure -> isRejected(failure)
                        ? Mono.error(failure)
                        : Mono.just(false));
    }

    private Mono<Boolean> readHealthStatus(ClientResponse response) {
        HttpStatusCode statusCode = response.statusCode();
        if (!statusCode.is2xxSuccessful()) {
            return response.releaseBody().thenReturn(false);
        }
        return response.bodyToMono(JsonNode.class)
                .map(body -> "UP".equalsIgnoreCase(body.path("status").asText()))
                .defaultIfEmpty(false);
    }

    private List<ServiceHealth> buildServiceHealth(
            List<DiscoveredService> discoveredServices,
            List<ProbeResult> probeResults
    ) {
        Map<String, Integer> healthyCounts = new HashMap<>();
        probeResults.stream()
                .filter(ProbeResult::healthy)
                .forEach(result -> healthyCounts.merge(result.service().serviceId(), 1, Integer::sum));

        List<ServiceHealth> services = new ArrayList<>(discoveredServices.size());
        for (DiscoveredService discovered : discoveredServices) {
            ServiceDefinition service = discovered.service();
            if (service.local()) {
                services.add(new ServiceHealth(service.name(), gatewayPort, "UP", 1, 1));
                continue;
            }

            List<ServiceInstance> instances = discovered.instances();
            int port = instances.isEmpty() ? service.defaultPort() : instances.get(0).getPort();
            int healthyCount = healthyCounts.getOrDefault(service.serviceId(), 0);
            services.add(new ServiceHealth(
                    service.name(),
                    port,
                    healthyCount > 0 ? "UP" : "DOWN",
                    instances.size(),
                    healthyCount
            ));
        }
        return services;
    }

    private SystemHealthSummary unavailableSummary() {
        return summarize(SERVICES.stream()
                .map(service -> service.local()
                        ? new ServiceHealth(service.name(), gatewayPort, "UP", 1, 1)
                        : new ServiceHealth(service.name(), service.defaultPort(), "DOWN", 0, 0))
                .toList());
    }

    private static boolean isRejected(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof RejectedExecutionException) {
                return true;
            }
            if (current == current.getCause()) {
                break;
            }
            current = current.getCause();
        }
        return false;
    }

    private static Duration requirePositive(Duration value, String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(name + " must be positive");
        }
        return value;
    }

    private static Duration parseDuration(String value, String name) {
        try {
            return requirePositive(DurationStyle.detectAndParse(value), name);
        } catch (RuntimeException failure) {
            throw new IllegalArgumentException(name + " must be a positive duration, but was " + value, failure);
        }
    }

    private SystemHealthSummary summarize(List<ServiceHealth> services) {
        int up = (int) services.stream().filter(service -> "UP".equals(service.status())).count();
        int total = services.size();
        String status = up == total ? "UP" : up == 0 ? "DOWN" : "DEGRADED";
        return new SystemHealthSummary(
                status,
                total,
                up,
                total - up,
                List.copyOf(services),
                OffsetDateTime.now(ZoneId.systemDefault())
        );
    }

    private record ServiceDefinition(String name, String serviceId, int defaultPort, boolean local) {
    }

    private record DiscoveredService(ServiceDefinition service, List<ServiceInstance> instances) {
    }

    private record InstanceProbe(ServiceDefinition service, ServiceInstance instance) {
    }

    private record ProbeResult(ServiceDefinition service, boolean healthy) {
    }

    public record ServiceHealth(
            String name,
            int port,
            String status,
            int instances,
            int healthyInstances
    ) {
    }

    public record SystemHealthSummary(
            String status,
            int total,
            int up,
            int down,
            List<ServiceHealth> services,
            OffsetDateTime checkedAt
    ) {
        public PublicSystemHealthSummary toPublicView() {
            return new PublicSystemHealthSummary(
                    status,
                    checkedAt
            );
        }
    }

    public record PublicSystemHealthSummary(
            String status,
            OffsetDateTime checkedAt
    ) {
    }
}
