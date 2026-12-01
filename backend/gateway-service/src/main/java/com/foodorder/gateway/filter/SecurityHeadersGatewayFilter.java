package com.foodorder.gateway.filter;

import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * 给网关返回的**每一个**响应补上安全响应头，作为 XSS 的服务端兜底（P2-27 后半项）。
 *
 * <p><b>为什么兜底在这一层，而不是存储时转义</b>：存储时转义是错的层——用户写「5 &lt; 10」
 * 会被存成「5 &amp;lt; 10」，污染数据本身，前端再转义就双重编码。而输出编码也无处可做：
 * 全仓 74 个 {@code @RestController}（外加 1 个 {@code @RestControllerAdvice}）、
 * 0 个 {@code @Controller}，没有任何模板引擎，
 * 非 JSON 响应只有 SSE 与代理转发的静态图片，**服务端不存在 HTML 渲染点**。
 * 真正的渲染层在 Vue 单页应用里，唯一的 {@code v-html} 已过 DOMPurify。
 * 剩下的真实缺口是「上传的图片被直接导航访问」——响应头才是能拦住它的地方。
 *
 * <p><b>为什么 {@code default-src 'none'} 这么严也不会误伤前端</b>：CSP 只对
 * 「文档 / worker」生效，对被 {@code fetch} 或 {@code <img>} 取用的响应不生效——
 * 那时生效的是**发起方文档**的策略（由 nginx/vite 提供的 index.html 决定），
 * 与这里返回的头无关。所以：
 * <ul>
 *   <li>SPA 调 JSON 接口、{@code <img>} 加载 {@code /static/} 图片：本头被忽略，零影响；</li>
 *   <li>SSE（{@code text/event-stream}）：连接受发起方文档的 {@code connect-src} 约束，同样零影响；</li>
 *   <li>受害者被诱导**直接导航**到上传的图片（藏了 HTML 的多格式文件）：本头生效，脚本全被拦。</li>
 * </ul>
 * 网关永远不返回 HTML 文档，因此这里可以取最严策略而不留任何兼容风险。
 * <b>反过来说，一旦有接口开始返回 HTML，必须回来重新审视这个类。</b>
 *
 * <p>{@code nosniff} 是这条链路上更要紧的一个：没有它，浏览器可能把声明为
 * {@code image/png} 的响应重新当成 HTML 解析，magic bytes 校验就被绕过了。
 * {@code X-Frame-Options: DENY} 与 CSP 的 {@code frame-ancestors 'none'} 是同一件事的
 * 新旧两种写法，一起发以覆盖老浏览器；取 DENY 而非 SAMEORIGIN，是因为网关的任何响应
 * （JSON / 图片 / SSE）都不存在「被自家页面内嵌」的正当用途。
 */
@Component
public class SecurityHeadersGatewayFilter implements WebFilter, Ordered {
    static final String CONTENT_SECURITY_POLICY_HEADER = "Content-Security-Policy";
    static final String CONTENT_TYPE_OPTIONS_HEADER = "X-Content-Type-Options";
    static final String FRAME_OPTIONS_HEADER = "X-Frame-Options";

    static final String CONTENT_SECURITY_POLICY =
            "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'";
    static final String CONTENT_TYPE_OPTIONS = "nosniff";
    static final String FRAME_OPTIONS = "DENY";

    /**
     * 使用外层 WebFilter，同时覆盖路由转发、本地健康接口和未匹配路由。
     * Gateway 的 GlobalFilter 仅在命中路由后执行；外层才能为上述所有响应补头。
     */
    static final int ORDER = -200;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        // 用 beforeCommit 而不是当场 set：转发路径上 NettyRoutingFilter 会把下游响应头
        // putAll 进网关响应，当场写会被它覆盖掉。beforeCommit 在提交前才执行，是最后一手，
        // 且 setComplete() 也会触发它，所以鉴权直接结束的响应同样能拿到这些头。
        exchange.getResponse().beforeCommit(() -> {
            HttpHeaders headers = exchange.getResponse().getHeaders();
            headers.set(CONTENT_SECURITY_POLICY_HEADER, CONTENT_SECURITY_POLICY);
            headers.set(CONTENT_TYPE_OPTIONS_HEADER, CONTENT_TYPE_OPTIONS);
            headers.set(FRAME_OPTIONS_HEADER, FRAME_OPTIONS);
            headers.set("Referrer-Policy", "strict-origin-when-cross-origin");
            headers.set("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
            headers.remove(HttpHeaders.SERVER);
            headers.remove("X-Powered-By");
            return Mono.empty();
        });
        return chain.filter(exchange);
    }

    @Override
    public int getOrder() {
        return ORDER;
    }
}
