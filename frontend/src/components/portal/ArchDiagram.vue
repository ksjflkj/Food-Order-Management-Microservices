<template>
  <section id="arch" class="arch">
    <div class="portal-container">
      <div class="section-head reveal">
        <h2>请求如何流经这个系统</h2>
        <p aria-live="polite">
          Spring Cloud Gateway 统一入口，Nacos 注册发现；{{ runtimeSummary }}（悬停或聚焦查看职责与状态）
        </p>
      </div>

      <div class="diagram reveal">
        <!-- 客户端层 -->
        <div class="layer">
          <div class="node node-client">
            <el-icon :size="22" color="var(--brand-500)"><Monitor /></el-icon>
            <div class="node-name">Vue 3 前端</div>
            <div class="node-sub">用户端 · 商家端 · 管理端</div>
          </div>
        </div>

        <div class="flow-arrow">
          <span class="flow-label">HTTPS · /api/** · JWT Bearer</span>
        </div>

        <!-- 网关层 -->
        <div class="layer">
          <el-tooltip :content="nodeTooltip(gatewayNode)" placement="top" effect="dark">
            <div
              class="node node-gateway status-node"
              :class="statusClass(gatewayNode.status)"
              tabindex="0"
              :aria-label="nodeAriaLabel(gatewayNode)"
            >
              <div class="gw-head">
                <span class="status-dot" aria-hidden="true"></span>
                <span class="gw-name">spring-cloud-gateway</span>
                <span class="gw-port">:{{ gatewayNode.port }}</span>
                <span class="node-status">{{ gatewayNode.status }}</span>
              </div>
              <div class="node-sub">路由转发 · JWT 鉴权 · CORS · 秒杀限流 300 QPS</div>
            </div>
          </el-tooltip>
        </div>

        <div class="flow-arrow">
          <span class="flow-label">lb:// 负载均衡 · X-User-Id / X-Role 可信头透传</span>
        </div>

        <!-- 服务层：状态板 -->
        <div class="layer service-grid">
          <el-tooltip
            v-for="svc in serviceNodes"
            :key="svc.name"
            :content="nodeTooltip(svc)"
            placement="top"
            effect="dark"
          >
            <div
              class="service-node status-node"
              :class="statusClass(svc.status)"
              tabindex="0"
              :aria-label="nodeAriaLabel(svc)"
            >
              <span class="status-dot" aria-hidden="true"></span>
              <span class="svc-name">{{ svc.name }}</span>
              <span class="svc-port">:{{ svc.port }}</span>
              <span class="node-status">{{ svc.status }}</span>
            </div>
          </el-tooltip>

          <el-tooltip :content="libraryTooltip" placement="top" effect="dark">
            <div
              class="service-node is-library"
              tabindex="0"
              aria-label="common 共享库，非运行服务"
            >
              <span class="status-dot" aria-hidden="true"></span>
              <span class="svc-name">common</span>
              <span class="svc-port">共享库</span>
              <span class="node-status">LIB</span>
            </div>
          </el-tooltip>
        </div>

        <div class="flow-arrow">
          <span class="flow-label">OpenFeign 服务间调用 · /internal/** 内部接口</span>
        </div>

        <!-- 基础设施层 -->
        <div class="layer infra-row">
          <div v-for="infra in infras" :key="infra.name" class="infra-node">
            <div class="infra-name">{{ infra.name }}</div>
            <div class="infra-sub">{{ infra.desc }}</div>
          </div>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  health: {
    type: Object,
    default: () => ({ status: 'CHECKING' })
  },
  serviceHealth: {
    type: Array,
    default: () => []
  }
})

const gatewayDefinition = {
  name: 'gateway',
  port: 9000,
  desc: '统一入口：路由转发、JWT 鉴权、CORS 与秒杀限流'
}

const serviceDefinitions = [
  { name: 'auth-user', port: 9101, desc: '认证登录、用户资料、收货地址、游客 Token 签发' },
  { name: 'merchant', port: 9102, desc: '商家入驻与店铺管理、商家统计、结算、平台仪表盘' },
  { name: 'product', port: 9103, desc: '菜品与分类管理、用户浏览菜品' },
  { name: 'order', port: 9104, desc: '购物车、下单、支付取消退款、商家接单、平台仲裁' },
  { name: 'marketing', port: 9105, desc: '优惠券、满减活动、积分签到与兑换' },
  { name: 'review', port: 9106, desc: '订单评价、商家回复、管理员审核' },
  { name: 'ai-chat', port: 9107, desc: 'AI 客服"小饿"，对接大模型，SSE 流式输出' },
  { name: 'file', port: 9108, desc: '文件上传与静态资源托管' },
  { name: 'payment', port: 9109, desc: '支付单创建与状态流转' },
  { name: 'wallet', port: 9110, desc: '用户钱包账户、充值消费流水' },
  { name: 'notification', port: 9111, desc: '站内通知，SSE 长连接实时推送，Redis 跨实例广播' },
  { name: 'seckill', port: 9114, desc: '秒杀活动：用户抢购、商家创建、运营审核' }
]

const statusText = {
  UP: '运行正常',
  DOWN: '运行异常',
  UNKNOWN: '状态未知',
  CHECKING: '正在检测'
}

const libraryTooltip = '共享模块：统一返回体、异常、JWT 工具与常量；类型：共享库（非运行服务）'

const normalizeServiceName = (name) => String(name ?? '')
  .trim()
  .toLowerCase()
  .replace(/-service$/, '')

const normalizeStatus = (status) => {
  const normalized = String(status ?? '').toUpperCase()
  return Object.hasOwn(statusText, normalized) ? normalized : 'UNKNOWN'
}

const aggregateHealth = computed(() => {
  const normalized = String(props.health?.status ?? '').toUpperCase()
  return ['CHECKING', 'UP', 'DEGRADED', 'DOWN', 'UNKNOWN'].includes(normalized)
    ? normalized
    : 'CHECKING'
})

const healthByName = computed(() => {
  const entries = Array.isArray(props.serviceHealth) ? props.serviceHealth : []
  return new Map(entries.map((service) => [
    normalizeServiceName(service?.name),
    service
  ]).filter(([name]) => name))
})

const fallbackStatus = computed(() => ({
  CHECKING: 'CHECKING',
  UP: 'UNKNOWN',
  DEGRADED: 'UNKNOWN',
  DOWN: 'UNKNOWN',
  UNKNOWN: 'UNKNOWN'
})[aggregateHealth.value])

const resolveNode = (definition) => {
  const health = healthByName.value.get(definition.name)
  const reportedPort = Number(health?.port)

  return {
    ...definition,
    port: Number.isInteger(reportedPort) && reportedPort > 0 ? reportedPort : definition.port,
    status: health ? normalizeStatus(health.status) : fallbackStatus.value
  }
}

const gatewayNode = computed(() => resolveNode(gatewayDefinition))
const serviceNodes = computed(() => serviceDefinitions.map(resolveNode))
const runtimeNodes = computed(() => [gatewayNode.value, ...serviceNodes.value])

const runtimeSummary = computed(() => {
  if (!props.serviceHealth.length) {
    return ({ CHECKING: '正在检测系统总体状态', UP: '系统运行正常；下图为架构示意',
      DEGRADED: '部分服务暂不可用；下图为架构示意', DOWN: '后端服务暂不可用；下图为架构示意',
      UNKNOWN: '暂时无法获取系统状态；下图为架构示意' })[aggregateHealth.value]
  }
  const total = runtimeNodes.value.length
  const counts = runtimeNodes.value.reduce((result, service) => {
    result[service.status] += 1
    return result
  }, { UP: 0, DOWN: 0, UNKNOWN: 0, CHECKING: 0 })

  if (aggregateHealth.value === 'CHECKING' || counts.CHECKING === total) {
    return `正在检测 ${total} 个运行服务状态`
  }

  const details = [`${counts.UP}/${total} 个运行服务在线`]
  if (counts.DOWN > 0) details.push(`${counts.DOWN} 个异常`)
  if (counts.UNKNOWN > 0) details.push(`${counts.UNKNOWN} 个状态未知`)
  if (counts.CHECKING > 0) details.push(`${counts.CHECKING} 个检测中`)
  return details.join('，')
})

const statusClass = (status) => `is-${status.toLowerCase()}`
const nodeTooltip = (node) => `${node.desc}；状态：${statusText[node.status]}`
const nodeAriaLabel = (node) => `${node.name} 服务，端口 ${node.port}，${statusText[node.status]}。${node.desc}`

const infras = [
  { name: 'Nacos 3.2', desc: '服务注册发现 · 配置中心' },
  { name: 'MySQL 8.4 LTS', desc: '业务数据存储 · 一服务一库' },
  { name: 'Redis 7.2', desc: '缓存 · 秒杀库存 · SSE 广播' },
  { name: 'RocketMQ 5', desc: '秒杀异步下单削峰' }
]
</script>

<style scoped lang="scss">
.arch {
  padding: 96px 0;
  background-color: var(--portal-section-architecture);
}

.section-head {
  text-align: center;
  margin-bottom: 56px;

  h2 {
    font-size: clamp(26px, 3vw, 36px);
    font-weight: 800;
    color: var(--gray-900);
    margin-top: 16px;
  }

  p {
    margin-top: 10px;
    color: var(--text-secondary);
    font-size: 15px;
    line-height: 1.7;
  }
}

.diagram {
  display: flex;
  flex-direction: column;
  align-items: center;
}

.layer {
  width: 100%;
  display: flex;
  justify-content: center;
}

.node {
  max-width: 100%;
  background: var(--surface);
  border: 1px solid var(--gray-200);
  border-radius: var(--radius-lg);
  padding: 18px 32px;
  text-align: center;
  box-shadow: var(--shadow-1);
}

.node-name {
  margin-top: 6px;
  font-size: 16px;
  font-weight: 700;
  color: var(--gray-900);
}

.node-sub {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-secondary);
}

.node-client {
  width: min(100%, 288px);
}

.node-gateway {
  width: min(100%, 520px);
}

.gw-head {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 8px;
}

.gw-name {
  min-width: 0;
  font-family: var(--font-mono);
  font-size: 15px;
  font-weight: 600;
  color: var(--gray-900);
  overflow-wrap: anywhere;
}

.gw-port {
  font-family: var(--font-mono);
  font-size: 13px;
  color: var(--text-brand);
  background: var(--brand-100);
  padding: 1px 8px;
  border-radius: var(--radius-full);
}

.status-dot {
  flex-shrink: 0;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--gray-400);
}

.node-status {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 18px;
  padding: 1px 6px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-full);
  background: var(--surface-strong);
  color: var(--text-secondary);
  font-family: var(--font-mono);
  font-size: 11px;
  font-weight: 700;
  line-height: 1;
}

.status-node {
  transition: border-color var(--duration-fast), box-shadow var(--duration-fast),
    transform var(--duration-fast), background-color var(--duration-fast);

  &:focus-visible {
    outline: none;
    box-shadow: var(--focus-ring);
  }

  &.is-up {
    border-color: color-mix(in srgb, var(--success) 38%, var(--border-default));
    background: var(--status-success-soft);
  }

  &.is-up .status-dot {
    background: var(--success);
  }

  &.is-up .node-status {
    border-color: color-mix(in srgb, var(--success) 34%, var(--border-default));
    background: var(--status-success-soft);
    color: var(--text-primary);
  }

  &.is-down {
    border-color: var(--status-danger-border);
    background: var(--status-danger-soft);
  }

  &.is-down .status-dot {
    background: var(--danger);
  }

  &.is-down .node-status {
    border-color: var(--status-danger-border);
    background: var(--status-danger-soft);
    color: var(--text-primary);
  }

  &.is-checking {
    border-color: color-mix(in srgb, var(--warning) 36%, var(--border-default));
    background: var(--status-warning-soft);
  }

  &.is-checking .status-dot {
    background: var(--warning);
  }

  &.is-checking .node-status {
    border-color: color-mix(in srgb, var(--warning) 34%, var(--border-default));
    background: var(--status-warning-soft);
    color: var(--text-primary);
  }

  &.is-unknown {
    border-color: color-mix(in srgb, var(--info) 30%, var(--border-default));
    background: var(--status-info-soft);
  }

  &.is-unknown .status-dot {
    background: var(--info);
  }

  &.is-unknown .node-status {
    border-color: color-mix(in srgb, var(--info) 28%, var(--border-default));
    background: var(--status-info-soft);
    color: var(--text-primary);
  }
}

.flow-arrow {
  position: relative;
  width: 100%;
  height: 64px;
  display: flex;
  align-items: center;
  justify-content: center;

  /* 居中竖线：从上层节点指向下层节点 */
  &::before {
    content: '';
    position: absolute;
    left: 50%;
    top: 5px;
    bottom: 10px;
    width: 2px;
    transform: translateX(-50%);
    background: linear-gradient(180deg, var(--brand-300), var(--brand-500));
    border-radius: var(--radius-full);
  }

  /* 居中箭头头部 */
  &::after {
    content: '';
    position: absolute;
    left: 50%;
    bottom: 3px;
    transform: translateX(-50%);
    border: 5px solid transparent;
    border-top: 7px solid var(--brand-500);
    border-bottom: none;
  }
}

.flow-label {
  position: relative;
  z-index: 1;
  font-size: 12px;
  font-family: var(--font-mono);
  color: var(--text-secondary);
  background: var(--surface);
  border: 1px solid var(--gray-200);
  border-radius: var(--radius-full);
  padding: 3px 14px;
  white-space: nowrap;
  max-width: 92%;
  overflow: hidden;
  text-overflow: ellipsis;
}

.service-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(168px, 1fr));
  gap: 10px;
  width: 100%;
  max-width: 900px;
}

.service-node {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  grid-template-rows: auto auto;
  align-items: center;
  column-gap: 8px;
  row-gap: 5px;
  min-width: 0;
  min-height: 68px;
  background: var(--surface);
  border: 1px solid var(--gray-200);
  border-radius: var(--radius-md);
  padding: 12px 14px;
  cursor: default;

  &:hover {
    box-shadow: var(--shadow-2);
    transform: translateY(-2px);
  }

  &:focus-visible {
    outline: none;
    box-shadow: var(--focus-ring);
  }

  .status-dot {
    grid-column: 1;
    grid-row: 1 / span 2;
  }

  .node-status {
    grid-column: 2;
    grid-row: 2;
    justify-self: start;
  }
}

.svc-name {
  grid-column: 2 / 4;
  grid-row: 1;
  min-width: 0;
  font-family: var(--font-mono);
  font-size: 12.5px;
  font-weight: 600;
  color: var(--gray-900);
  line-height: 1.3;
  overflow-wrap: anywhere;
}

.svc-port {
  grid-column: 3;
  grid-row: 2;
  justify-self: end;
  font-family: var(--font-mono);
  font-size: 11px;
  color: var(--text-secondary);
  white-space: nowrap;
}

.service-node.is-library {
  border-color: color-mix(in srgb, var(--info) 24%, var(--border-default));
  background: var(--status-info-soft);

  .status-dot {
    border-radius: 2px;
    background: var(--info);
  }

  .node-status {
    border-color: color-mix(in srgb, var(--info) 24%, var(--border-default));
    background: var(--status-info-soft);
    color: var(--text-primary);
  }
}

.infra-row {
  gap: 12px;
  flex-wrap: wrap;
}

.infra-node {
  background: var(--surface-raised);
  color: var(--text-primary);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  padding: 14px 24px;
  text-align: left;
  box-shadow: var(--shadow-1);
}

.infra-name {
  font-family: var(--font-display);
  font-size: 14px;
  font-weight: 700;
  letter-spacing: 0;
}

.infra-sub {
  margin-top: 2px;
  font-size: 12px;
  color: var(--text-secondary);
}

@media (max-width: 640px) {
  .arch {
    padding: 72px 0;
  }

  .section-head {
    margin-bottom: 40px;
  }

  .node {
    padding: 16px;
  }

  .node-gateway .node-sub {
    line-height: 1.6;
  }

  .flow-arrow {
    min-height: 72px;
    height: auto;
    padding: 14px 0;
  }

  .flow-label {
    max-width: calc(100% - 16px);
    white-space: normal;
    text-align: center;
    line-height: 1.5;
  }

  .service-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 8px;
  }

  .service-node {
    min-height: 72px;
    padding: 10px;
  }

  .svc-name {
    font-size: 11.5px;
  }

  .svc-port {
    font-size: 10px;
  }

  .infra-node {
    flex: 1 1 140px;
    min-width: 0;
    padding: 12px 16px;
  }
}

@media (max-width: 340px) {
  .service-grid {
    grid-template-columns: 1fr;
  }
}

@media (prefers-reduced-motion: reduce) {
  .status-node,
  .service-node {
    transition: none;
  }

  .service-node:hover {
    transform: none;
  }
}
</style>
