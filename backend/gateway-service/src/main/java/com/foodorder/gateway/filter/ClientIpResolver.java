package com.foodorder.gateway.filter;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.netty.handler.ipfilter.IpFilterRuleType;
import io.netty.handler.ipfilter.IpSubnetFilterRule;
import io.netty.util.NetUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.util.StringUtils;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 决定「这个请求的客户端 IP 是什么」，也就是全站所有 IP 维度限流的计价键来源。
 *
 * <p>为什么值得单独一个类：这一个返回值同时决定了跨两个服务、默认就生效的 7 条限流的有效性——
 * 网关的 {@code auth-command-ip-qps}（默认 5）与 {@code seckill-browse-ip-qps}（默认 2），
 * 以及 auth-user-service 侧 5 条**纯以 IP 为键**的限流：{@code login:ip} / {@code send-code:ip}
 * / {@code guest:ip} / {@code register:ip} / {@code reset-password:ip}
 * （它们都读网关注入的 {@code X-Client-IP}，见 {@code AuthController#clientIp}）。判错一次，
 * 上面全部静默失效，而且没有任何报错。
 *
 * <p>影响面还不止这 7 条，只是其余的默认不装规则：网关本机层另有 5 个 IP 预算位
 * （普通命令、文件上传、两类 SSE、兜底）与集群配额层 12 个按路由的 IP 预算，默认都是 0；
 * 一旦容量评审后调正，它们的计价键同样来自这里。另有 {@code login} 与
 * {@code send-code:<purpose>} 两条是「账号/手机号 + IP」复合键，判错后不会坍缩成全站共享，
 * 但按 IP 分桶的那一半同样失去意义。
 *
 * <p>判错的后果是**双向**的，这是它比一般配置项危险的地方：
 * <ul>
 *   <li>网关在代理后面、但代理网段没声明 → 所有真实 IP 坍缩成代理那一个。IP 维度不再区分人，
 *       等于失效；<em>同时</em>那份额度变成了全站共享的，一台机器打满 {@code auth-command-ip-qps}
 *       （默认 5 QPS）就能让所有人的
 *       登录一起 429。防护措施本身成了拒绝服务的杠杆。</li>
 *   <li>反过来把不该信的网段声明成代理 → 该网段内任何主机都能用一个自填的
 *       {@code X-Forwarded-For} 决定自己的计价键，换着填就能无限绕过 IP 限流，还能把额度
 *       消耗记到无辜 IP 头上。</li>
 * </ul>
 *
 * <p>所以拓扑是**必须显式声明**的事实，而不是可以从别处猜出来的。声明与实际不符时，光看配置
 * 是发现不了的——只有请求本身带着证据。这就是 {@link #FORWARDED_FROM_UNTRUSTED_METRIC} 的
 * 用途：它统计「带转发头、但 TCP 对端不在可信网段」的请求数。直连部署下它应当恒为 0；一旦持续
 * 非 0，只有两种可能，都需要人来看：前面加了代理却没声明（那么 IP 维度此刻正在坍缩），或者
 * 有客户端在伪造转发头（那么它正在试探这条路)。
 */
final class ClientIpResolver {

    private static final Logger log = LoggerFactory.getLogger(ClientIpResolver.class);

    /**
     * 「声明为直连、却收到转发头」的计数。带 {@code topology} 和 {@code header} 两个标签。
     * <p>这是本类唯一能对外证明「声明是对的」的东西，配套告警见
     * {@code monitoring/prometheus/rules/gateway-resilience-alerts.yml}。
     */
    static final String FORWARDED_FROM_UNTRUSTED_METRIC = "foodorder.gateway.client.ip.forwarded.untrusted";

    static final String CONFIG_KEY = "foodorder.gateway-auth.client-ip-topology";
    static final String CIDR_CONFIG_KEY = "foodorder.gateway-auth.trusted-proxy-cidrs";

    /**
     * 只读这三个头做判定。解析客户端 IP 时只用 {@code X-Forwarded-For}（另两个没有跳序，
     * 无法从中挑出「最右侧不可信跳」），但**检测**时三个都算：任何一个出现都说明前面有代理，
     * 或者有人在伪造。漏掉后两个会让「只发 X-Real-IP 的 Nginx 默认配置」逃过检测。
     */
    private static final List<String> FORWARDING_HEADERS = List.of("X-Forwarded-For", "X-Real-IP", "Forwarded");

    /** 伪造方能控制请求频率，所以日志必须限速，否则它就是一个放大到磁盘的攻击面。计数器不限速。 */
    private static final long WARN_INTERVAL_MILLIS = 60_000L;

    /**
     * 部署拓扑。这个枚举不是为了让代码分叉——两种拓扑走的是同一套解析逻辑——而是为了让
     * 「可信网段为空」这件事有两种可以区分的含义：直连下它是正确的，代理下它是事故。
     */
    enum Topology {
        /** 客户端直连网关（当前 docker-compose 只跑基础设施、服务跑在宿主机上，就是这种）。忽略一切转发头。 */
        DIRECT,
        /** 网关在 Nginx / Ingress / LB 后面。必须同时声明可信网段，否则启动失败。 */
        PROXY;

        static Topology parse(String raw) {
            String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
            if (value.isEmpty()) {
                return DIRECT;
            }
            return switch (value) {
                case "direct" -> DIRECT;
                case "proxy" -> PROXY;
                default -> throw new IllegalStateException(
                        CONFIG_KEY + " must be 'direct' or 'proxy', but was: " + raw);
            };
        }
    }

    private final Topology topology;
    private final List<IpSubnetFilterRule> trustedProxyRules;
    private final Map<String, Counter> untrustedForwardedCounters;
    private final AtomicLong lastWarnAtMillis = new AtomicLong(0L);

    ClientIpResolver(Topology topology, List<IpSubnetFilterRule> trustedProxyRules, MeterRegistry meterRegistry) {
        validate(topology, trustedProxyRules);
        this.topology = topology;
        this.trustedProxyRules = List.copyOf(trustedProxyRules);
        this.untrustedForwardedCounters = registerCounters(meterRegistry, topology);
    }

    /**
     * 从原始配置构造。{@code trustedProxyCidrs} 为空时拓扑必须是 {@code direct}，反之亦然
     * ——两者互为对方的确认，单独看任何一个都无法判断操作者是「想直连」还是「忘了配」。
     */
    static ClientIpResolver fromConfiguration(String topology, String[] trustedProxyCidrs, MeterRegistry registry) {
        return new ClientIpResolver(Topology.parse(topology), parseRules(trustedProxyCidrs), registry);
    }

    /**
     * 测试与内部便捷入口：拓扑由可信网段是否为空推出。
     * <p>只在「调用方本来就没有拓扑这个概念」时使用（例如既有的过滤器便捷构造器）。生产路径
     * 一律走 {@link #fromConfiguration}，因为推导恰好绕过了本类要解决的那个问题：
     * 空网段到底是有意直连还是漏配。
     */
    static ClientIpResolver derivedFrom(String[] trustedProxyCidrs, MeterRegistry registry) {
        List<IpSubnetFilterRule> rules = parseRules(trustedProxyCidrs);
        return new ClientIpResolver(rules.isEmpty() ? Topology.DIRECT : Topology.PROXY, rules, registry);
    }

    private static void validate(Topology topology, List<IpSubnetFilterRule> rules) {
        if (topology == Topology.PROXY && rules.isEmpty()) {
            throw new IllegalStateException(CONFIG_KEY + "=proxy requires a non-empty " + CIDR_CONFIG_KEY
                    + "; with no trusted proxy every client IP collapses into the proxy address,"
                    + " which disables per-IP rate limiting and turns one host into a site-wide login lockout");
        }
        if (topology == Topology.DIRECT && !rules.isEmpty()) {
            throw new IllegalStateException(CIDR_CONFIG_KEY + " is configured but " + CONFIG_KEY
                    + " is 'direct'; set it to 'proxy' so the trusted range is actually honoured,"
                    + " or clear the range if this gateway is reached directly");
        }
    }

    private static Map<String, Counter> registerCounters(MeterRegistry registry, Topology topology) {
        Map<String, Counter> counters = new LinkedHashMap<>();
        for (String header : FORWARDING_HEADERS) {
            counters.put(header, Counter.builder(FORWARDED_FROM_UNTRUSTED_METRIC)
                    .description("Requests carrying proxy forwarding headers from an untrusted peer")
                    .tag("topology", topology.name().toLowerCase(Locale.ROOT))
                    .tag("header", header.toLowerCase(Locale.ROOT))
                    .register(registry));
        }
        return Map.copyOf(counters);
    }

    private static List<IpSubnetFilterRule> parseRules(String[] configured) {
        if (configured == null) {
            return List.of();
        }
        return Arrays.stream(configured)
                .filter(StringUtils::hasText)
                .map(String::trim)
                .map(ClientIpResolver::trustedProxyRule)
                .toList();
    }

    private static IpSubnetFilterRule trustedProxyRule(String cidr) {
        int separator = cidr.lastIndexOf('/');
        if (separator <= 0 || separator == cidr.length() - 1) {
            throw new IllegalArgumentException("Invalid trusted proxy CIDR: " + cidr);
        }
        InetAddress address = NetUtil.createInetAddressFromIpAddressString(cidr.substring(0, separator));
        try {
            int prefixLength = Integer.parseInt(cidr.substring(separator + 1));
            int maxPrefixLength = address instanceof Inet4Address ? 32 : 128;
            if (address == null || prefixLength < 0 || prefixLength > maxPrefixLength) {
                throw new IllegalArgumentException("Invalid trusted proxy CIDR: " + cidr);
            }
            // /0 匹配全部地址，等于「谁的 X-Forwarded-For 都信」：客户端 IP 变成客户端自己填的值，
            // IP 维度限流从此可以任意绕过。它不像 /12 那样是个可评估的取舍，没有任何正确用法。
            if (prefixLength == 0) {
                throw new IllegalArgumentException("Trusted proxy CIDR must not be a /0 catch-all: " + cidr
                        + "; trusting every peer makes the resolved client IP fully client-controlled");
            }
            return new IpSubnetFilterRule(address, prefixLength, IpFilterRuleType.ACCEPT);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid trusted proxy CIDR: " + cidr, e);
        }
    }

    Topology topology() {
        return topology;
    }

    /**
     * 解析客户端 IP。
     *
     * <p>只有 TCP 对端命中可信网段时才读 {@code X-Forwarded-For}，并从**最右往左**找第一个
     * 不可信的跳作为客户端——右侧是离网关最近、由可信代理自己追加的部分，左侧可以被客户端预填。
     * 从左往右取（常见写法）等于直接采信客户端填的第一段。
     */
    String resolve(ServerHttpRequest request) {
        InetSocketAddress remoteAddress = request.getRemoteAddress();
        if (remoteAddress == null) {
            return null;
        }
        String remoteIp = socketAddressIp(remoteAddress);
        if (remoteAddress.getAddress() == null || !isTrustedProxy(remoteAddress.getAddress())) {
            recordUntrustedForwarding(request, remoteIp);
            return remoteIp;
        }
        List<String> forwardedFor = request.getHeaders().get("X-Forwarded-For");
        if (forwardedFor == null || forwardedFor.isEmpty()) {
            return remoteIp;
        }
        String[] hops = String.join(",", forwardedFor).split(",");
        for (int index = hops.length - 1; index >= 0; index--) {
            InetAddress candidate = parseIpLiteral(hops[index]);
            if (candidate == null) {
                continue;
            }
            if (!isTrustedProxy(candidate)) {
                return candidate.getHostAddress();
            }
        }
        return remoteIp;
    }

    /**
     * 对端不可信却带了转发头：计数 + 限速告警。
     *
     * <p>这里**不**改变解析结果——采信不可信来源的转发头正是要防的事。它只负责让这件事可见：
     * 直连声明是对的话这个计数恒为 0，涨起来就说明声明与现实不符（或有人在伪造），而这两种
     * 情况都不会有任何其他症状，直到 IP 限流出事。
     */
    private void recordUntrustedForwarding(ServerHttpRequest request, String remoteIp) {
        String present = null;
        for (String header : FORWARDING_HEADERS) {
            if (StringUtils.hasText(request.getHeaders().getFirst(header))) {
                untrustedForwardedCounters.get(header).increment();
                if (present == null) {
                    present = header;
                }
            }
        }
        if (present == null) {
            return;
        }
        long now = System.currentTimeMillis();
        long last = lastWarnAtMillis.get();
        if ((last == 0L || now - last >= WARN_INTERVAL_MILLIS) && lastWarnAtMillis.compareAndSet(last, now)) {
            log.warn("收到转发头但 TCP 对端不在可信代理网段，已忽略该头并按对端计价: header={}, peer={}, topology={}."
                            + " 若网关确实在代理后面，请把 {} 设为 proxy 并把代理网段写入 {}，否则所有真实 IP 会坍缩成代理那一个",
                    present, remoteIp, topology.name().toLowerCase(Locale.ROOT), CONFIG_KEY, CIDR_CONFIG_KEY);
        }
    }

    private String socketAddressIp(InetSocketAddress address) {
        return address.getAddress() == null ? address.getHostString() : address.getAddress().getHostAddress();
    }

    private boolean isTrustedProxy(InetAddress address) {
        InetSocketAddress socketAddress = new InetSocketAddress(address, 0);
        return trustedProxyRules.stream().anyMatch(rule -> rule.matches(socketAddress));
    }

    private InetAddress parseIpLiteral(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty() || value.contains("%")) {
            return null;
        }
        return NetUtil.createInetAddressFromIpAddressString(value);
    }
}
