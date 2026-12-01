package com.foodorder.common.trace;

import com.foodorder.common.constant.SecurityConstants;
import feign.RequestInterceptor;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.util.StringUtils;

/**
 * Feign 出站调用透传 traceId：把调用线程 MDC 里的值写入 X-Request-Id，
 * 下游服务的 {@link TraceIdFilter} 即可把同一条业务链路（如 order→payment→wallet）的日志串起来。
 * 同步 Feign 的拦截器在处理请求的线程上执行，MDC 天然可见，无需额外传递机制。
 */
@AutoConfiguration
@ConditionalOnClass(RequestInterceptor.class)
public class TraceIdFeignAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean(name = "traceIdRequestInterceptor")
    RequestInterceptor traceIdRequestInterceptor() {
        return template -> {
            String traceId = MDC.get(TraceIdFilter.TRACE_ID_KEY);
            if (StringUtils.hasText(traceId)) {
                template.header(SecurityConstants.REQUEST_ID_HEADER, traceId);
            }
        };
    }
}
