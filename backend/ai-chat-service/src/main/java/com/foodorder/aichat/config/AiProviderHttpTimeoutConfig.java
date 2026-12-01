package com.foodorder.aichat.config;

import io.netty.channel.ChannelOption;
import org.springframework.ai.retry.autoconfigure.SpringAiRetryProperties;
import org.springframework.ai.openai.http.okhttp.OpenAiHttpClientBuilderCustomizer;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.boot.webclient.WebClientCustomizer;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;

/**
 * Applies provider transport budgets to Boot-managed RestClient/WebClient builders
 * in ai-chat-service. Spring AI consumes these builders; Feign uses another transport.
 */
@Configuration(proxyBeanMethods = false)
public class AiProviderHttpTimeoutConfig {
    @Bean
    public InitializingBean aiProviderTimeoutOrderValidator(
            AiProviderHttpProperties providerProperties,
            AiStreamProperties streamProperties,
            ObjectProvider<AiProviderSyncCallProperties> syncCallPropertiesProvider,
            ObjectProvider<SpringAiRetryProperties> retryPropertiesProvider
    ) {
        return () -> {
            if (providerProperties.getReadTimeout().compareTo(streamProperties.getIdleTimeout()) <= 0) {
                throw new IllegalStateException(
                        "ai.provider.http.read-timeout must be greater than ai.stream.idle-timeout");
            }
            AiProviderSyncCallProperties syncCallProperties = syncCallPropertiesProvider.getIfAvailable();
            if (syncCallProperties != null
                    && providerProperties.getSyncReadTimeout()
                    .compareTo(syncCallProperties.getDeadline()) >= 0) {
                throw new IllegalStateException(
                        "ai.provider.http.sync-read-timeout must be less than ai.provider.sync-call.deadline");
            }
            if (syncCallProperties != null) {
                SpringAiRetryProperties retryProperties = retryPropertiesProvider.getIfAvailable();
                if (retryProperties != null) {
                    Duration worstCase = worstCaseSyncCallBudget(providerProperties, retryProperties);
                    if (worstCase.compareTo(syncCallProperties.getDeadline()) > 0) {
                        throw new IllegalStateException(
                                "ai.provider.sync-call.deadline must cover the configured retry and transport budget");
                    }
                }
            }
        };
    }

    static Duration worstCaseSyncCallBudget(
            AiProviderHttpProperties providerProperties,
            SpringAiRetryProperties retryProperties
    ) {
        int attempts = retryProperties.getMaxAttempts();
        if (attempts <= 0) {
            throw new IllegalStateException("spring.ai.retry.max-attempts must be positive");
        }
        Duration total = providerProperties.getConnectTimeout()
                .plus(providerProperties.getSyncReadTimeout())
                .multipliedBy(attempts);
        Duration interval = retryProperties.getBackoff().getInitialInterval();
        for (int retry = 1; retry < attempts; retry++) {
            total = total.plus(interval);
            Duration next = interval.multipliedBy(retryProperties.getBackoff().getMultiplier());
            interval = next.compareTo(retryProperties.getBackoff().getMaxInterval()) > 0
                    ? retryProperties.getBackoff().getMaxInterval()
                    : next;
        }
        return total;
    }

    @Bean
    public RestClientCustomizer aiProviderRestClientCustomizer(AiProviderHttpProperties properties) {
        HttpClientSettings settings = HttpClientSettings.defaults()
                .withConnectTimeout(properties.getConnectTimeout())
                .withReadTimeout(properties.getSyncReadTimeout());
        return builder -> builder.requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings));
    }

    @Bean
    public WebClientCustomizer aiProviderWebClientCustomizer(AiProviderHttpProperties properties) {
        int connectTimeoutMillis = timeoutMillis(properties.getConnectTimeout());
        return builder -> builder.clientConnector(new ReactorClientHttpConnector(
                HttpClient.create()
                        .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectTimeoutMillis)
                        .responseTimeout(properties.getReadTimeout())
        ));
    }

    /**
     * Spring AI 2.x sends OpenAI-compatible requests through the OpenAI Java SDK,
     * so RestClient/WebClient customizers do not reach the provider transport.
     */
    @Bean
    public OpenAiHttpClientBuilderCustomizer aiProviderOpenAiHttpClientCustomizer(
            AiProviderHttpProperties properties,
            ObjectProvider<SpringAiRetryProperties> retryPropertiesProvider) {
        return builder -> builder.timeout(properties.getReadTimeout())
                .interceptor(new AiProviderRequestInterceptor(properties, retryPropertiesProvider.getIfAvailable()));
    }

    private static int timeoutMillis(java.time.Duration timeout) {
        return Math.toIntExact(timeout.toMillis());
    }
}
