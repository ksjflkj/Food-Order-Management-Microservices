package com.foodorder.gateway.config;

import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRuleManager;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;

import java.util.Collections;

/**
 * 启动期把 Sentinel 的 {@link ParamFlowRuleManager} 初始化掉，否则**网关收到的第一个请求
 * 会在自己的 slot 链中途被清掉参数指标**，那一次进入永远不会被计数。
 *
 * <p><strong>这不是防御性代码，是绕一个真实的初始化顺序坑。</strong>顺序是这样的：</p>
 * <ol>
 *   <li>{@code ParamFlowRuleManager} 的 static 块执行
 *       {@code currentProperty.addListener(PROPERTY_LISTENER)}，而
 *       {@code DynamicSentinelProperty.addListener} 会**当场**回调一次
 *       {@code configLoad(value)}——此时 value 还是 {@code null}；</li>
 *   <li>该监听器的 {@code aggregateAndPrepareParamRules(null)} 拿到空规则表，于是走
 *       「没有参数限流规则，把指标全清掉」这条分支，直接
 *       {@code ParameterMetricStorage.getMetricsMap().clear()}。它和
 *       {@code ParameterMetricStorage} 同包，绕开了会打日志的
 *       {@code clearParamMetricForResource}，日志里只留一行
 *       {@code [ParamFlowRuleManager] No parameter flow rules...}；</li>
 *   <li>而这个 static 块的**第一次触发点**是 {@code ParamFlowSlot.entry} 里的
 *       {@code ParamFlowRuleManager.hasRules(...)}。{@code ParamFlowSlot} 的
 *       {@code @Spi(order = -3000)} 排在 {@code GatewayFlowSlot}（{@code -4000}）**后面**
 *       一格——也就是说网关规则的检查、以及
 *       {@code ParameterMetricStorage.initParamMetricsFor} 建出的那个
 *       {@code ParameterMetric}，都已经发生了，紧接着就被上面那次 clear 抹掉；</li>
 *   <li>{@code StatisticSlot}（{@code -7000}）在最外层，它的 {@code entry} 是先
 *       {@code fireEntry(...)} 走完整条链、再跑 {@code onPass} 回调，而
 *       {@code ParameterMetric.addThreadCount} 正是在 {@code onPass} 里调的。等它回来时
 *       指标对象已经没了，{@code addThreadCount} 里 {@code threadCountMap.get(index) == null}
 *       就 {@code continue}——**这一次进入静默地没被计数**。</li>
 * </ol>
 *
 * <p><strong>为什么必须修，而不是「只差一个请求」。</strong>对 QPS grade，丢的是一个计数，
 * 下个时间窗就自愈了。但 SSE 那两条路由用的是 THREAD grade（见
 * {@link SseRateLimitConfig}），漏掉的是一次**没有配对的 +1**：这条流退出时
 * {@code ParamFlowStatisticExitCallback} 照样 {@code decreaseThreadCount}，扣掉的是后面
 * 某条流的账。于是计数器从此比真实在线流数**永久少 1**，并发上限在整个进程生命周期里都松
 * 一格（配 256 就实际放 257 条）。网关重启后第一个到达的请求决定这一格漏在哪条路由上，
 * 而浏览器 EventSource 在网关重启后会集中重连，第一个请求恰好是 SSE 并不罕见。</p>
 *
 * <p><strong>为什么放在 {@code @PostConstruct} 就够。</strong>要的只是「早于第一个请求」，
 * 而 reactive 容器要等上下文 refresh 完才开始收连接，任何 bean 的 {@code @PostConstruct}
 * 都满足。所以这里不需要 {@code @DependsOn} 去和三个限流配置类排序：清指标和装规则是两份
 * 互不相干的状态（{@code ParameterMetricStorage} vs {@code GatewayRuleManager}），此刻指标
 * 表本来就是空的，清掉不影响任何已装好的规则。</p>
 *
 * <p>只有网关需要这一步：{@code ParameterMetric} 是参数限流独有的，业务服务的 Feign
 * 舱壁走的是 {@code FlowRule} / {@code DegradeRule}，不碰这张表。</p>
 */
@Slf4j
@Configuration
public class SentinelParamMetricWarmupConfig {

    /**
     * 用空规则显式触发一次装载。传空列表而不是只读一下 {@code getRules()}，是为了让这行代码
     * 的意图写在字面上——读到的人不会把它当成可以删掉的无用调用。副作用是启动日志里
     * 「clearing all parameter metrics」会出现两次（一次来自 static 块的 {@code configLoad}，
     * 一次来自这次 {@code configUpdate}），这在指标表还空着的启动期是无害的。
     */
    @PostConstruct
    public void warmUpParameterMetricStorage() {
        ParamFlowRuleManager.loadRules(Collections.emptyList());
        log.info("Sentinel ParamFlowRuleManager warmed up at startup; "
                + "the first gateway request will no longer lose its parameter metric");
    }
}
