package com.foodorder.common.trace;

import com.foodorder.common.constant.SecurityConstants;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 把网关注入的 {@code X-Request-Id} 写入 MDC（key 为 {@value #TRACE_ID_KEY}），
 * 由 foodorder-logging.yml 的日志 pattern 输出，实现跨服务日志串联。
 *
 * <p>绕过网关直连服务端口的请求没有该头（正常流量也不会走这条路，内部令牌拦截器会先拒绝）：
 * 生成新 UUID 兜底，保证日志仍带 traceId。入站值只接受字母数字与连字符（最长 64）——
 * MDC 值会原样进日志，放行任意字符等于给调用方开日志注入（伪造换行/伪造日志行）的口子，
 * 不合法一律丢弃换新生成的 UUID。
 *
 * <p>已知边界：SSE 等异步请求在握手完成后由容器线程继续写日志，此时 MDC 已在 finally 清理，
 * 后续异步日志不带 traceId；属可接受的精度损失，握手期的业务日志均能串联。
 */
public class TraceIdFilter extends OncePerRequestFilter {
    public static final String TRACE_ID_KEY = "traceId";
    static final Pattern SAFE_TRACE_ID = Pattern.compile("^[A-Za-z0-9-]{1,64}$");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String incoming = request.getHeader(SecurityConstants.REQUEST_ID_HEADER);
        String traceId = StringUtils.hasText(incoming) && SAFE_TRACE_ID.matcher(incoming.trim()).matches()
                ? incoming.trim()
                : UUID.randomUUID().toString();
        MDC.put(TRACE_ID_KEY, traceId);
        // 回写给客户端：用户反馈问题时能直接给出 traceId，排障不用翻网关日志猜时间点。
        response.setHeader(SecurityConstants.REQUEST_ID_HEADER, traceId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(TRACE_ID_KEY);
        }
    }
}
