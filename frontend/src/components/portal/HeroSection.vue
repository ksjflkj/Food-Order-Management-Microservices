<template>
  <section id="top" class="hero">
    <div class="hero-bg" aria-hidden="true">
      <!-- 动态 WebGL 美学流体背景 -->
      <DynamicColorBg
        variant="fluid"
        palette="gourmet"
        :opacity="0.7"
        overlay="radial-gradient(ellipse 85% 75% at 50% 35%, rgba(12, 6, 26, 0.32) 0%, rgba(12, 6, 26, 0.86) 100%)"
      />
      <div class="orb orb-1"></div>
      <div class="orb orb-2"></div>
    </div>

    <div class="portal-container hero-inner">
      <div class="hero-copy">
        <div
          class="hero-badge"
          :class="`is-${healthState}`"
          role="status"
          aria-live="polite"
        >
          <span class="badge-dot"></span>
          <span class="badge-text">{{ healthText }}</span>
        </div>

        <h1 class="hero-title">
          小饿点餐
          <span class="hero-title-sub">
            <span class="hero-emphasis">{{ displayedFeature }}</span><span class="typewriter-cursor" aria-hidden="true"></span>
          </span>
        </h1>

        <p class="hero-subtitle">
          从浏览下单到商家经营、平台运营的一站式外卖系统。
          网关统一入口，JWT 多角色鉴权，秒杀高并发链路，SSE 实时通知，AI 智能客服。
        </p>

        <div class="hero-ctas">
          <router-link to="/app/home" class="cta-primary">
            立即体验
            <span class="cta-note">游客身份 · 免注册</span>
          </router-link>
          <a href="#arch" class="cta-secondary">查看架构 ↓</a>
        </div>

        <div class="hero-meta">
          <span class="meta-item">Java 21 · Spring Boot 4</span>
          <span class="meta-sep"></span>
          <span class="meta-item">Spring Cloud 2025</span>
          <span class="meta-sep"></span>
          <span class="meta-item">Vue 3</span>
          <span class="meta-sep"></span>
          <span class="meta-item">Nacos 3 · Redis 7 · RocketMQ 5</span>
        </div>
      </div>

      <div class="hero-visual" aria-hidden="true">
        <div class="mock-card card-order">
          <div class="mock-head">
            <span class="mock-tile tile-food">
              <el-icon :size="22"><Food /></el-icon>
            </span>
            <div>
              <div class="mock-title">双层芝士牛堡套餐</div>
              <div class="mock-sub mono">ORD-20260726 · 待接单</div>
            </div>
          </div>
          <div class="mock-progress">
            <span class="p-done"></span>
          </div>
          <div class="mock-row">
            <span>预计 30 分钟送达</span>
            <span class="mock-price num">¥36.50</span>
          </div>
        </div>

        <div class="mock-card card-notify">
          <span class="mock-tile tile-bell">
            <el-icon :size="18"><Bell /></el-icon>
          </span>
          <div>
            <div class="mock-title">商家已接单</div>
            <div class="mock-sub mono">SSE PUSH · just now</div>
          </div>
        </div>

        <div class="mock-card card-ai">
          <div class="ai-line">
            <span class="ai-avatar">AI</span>
            <div class="ai-bubble">
              你的订单正在配送中，骑手距离你还有 1.2 公里～
              <span class="ai-cursor"></span>
            </div>
          </div>
        </div>

        <div class="mock-card card-seckill">
          <span class="mock-tile tile-timer">
            <el-icon :size="18"><Timer /></el-icon>
          </span>
          <div>
            <div class="mock-title">秒杀进行中</div>
            <div class="mock-sub mono">RATE LIMIT 300 QPS</div>
          </div>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import DynamicColorBg from '@/components/common/DynamicColorBg.vue'

const props = defineProps({
  health: {
    type: Object,
    required: true
  }
})

// ---------- 首页大标题副标语打字机轮播 ----------
const FEATURES = [
  '外卖微服务平台',
  '高并发秒杀链路',
  'AI 智能点餐助手',
  '微服务协同调度',
  '三端一体闭环生态',
  '订单毫秒级推送'
]

const currentFeatureIndex = ref(0)
const displayedFeature = ref(FEATURES[0])
let typewriterTimer = null

function scheduleTypewriter() {
  if (typeof window === 'undefined') return
  if (window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches) return

  let isDeleting = false
  let charPos = FEATURES[0].length

  function tick() {
    const fullText = FEATURES[currentFeatureIndex.value]

    if (isDeleting) {
      charPos--
      displayedFeature.value = fullText.slice(0, charPos)
      if (charPos <= 0) {
        isDeleting = false
        currentFeatureIndex.value = (currentFeatureIndex.value + 1) % FEATURES.length
        typewriterTimer = setTimeout(tick, 450)
        return
      }
      typewriterTimer = setTimeout(tick, 45)
    } else {
      charPos++
      displayedFeature.value = fullText.slice(0, charPos)
      if (charPos >= fullText.length) {
        isDeleting = true
        typewriterTimer = setTimeout(tick, 3000)
        return
      }
      typewriterTimer = setTimeout(tick, 90)
    }
  }

  // 首屏展示 3 秒后启动退格切换
  typewriterTimer = setTimeout(() => {
    isDeleting = true
    tick()
  }, 3000)
}

let motionQuery = null
function syncTypewriterMotion() {
  clearTimeout(typewriterTimer)
  typewriterTimer = null
  currentFeatureIndex.value = 0
  displayedFeature.value = FEATURES[0]
  if (!document.hidden && !motionQuery?.matches) scheduleTypewriter()
}
onMounted(() => {
  motionQuery = window.matchMedia?.('(prefers-reduced-motion: reduce)')
  motionQuery?.addEventListener?.('change', syncTypewriterMotion)
  document.addEventListener('visibilitychange', syncTypewriterMotion)
  syncTypewriterMotion()
})

onUnmounted(() => {
  motionQuery?.removeEventListener?.('change', syncTypewriterMotion)
  document.removeEventListener('visibilitychange', syncTypewriterMotion)
  if (typewriterTimer) {
    clearTimeout(typewriterTimer)
    typewriterTimer = null
  }
})

const healthState = computed(() => props.health.status.toLowerCase())
const healthText = computed(() => {
  if (props.health.status === 'UP') {
    return 'SYSTEM STATUS · UP'
  }
  if (props.health.status === 'DEGRADED') {
    return 'SYSTEM STATUS · DEGRADED'
  }
  if (props.health.status === 'DOWN') {
    return 'SYSTEM STATUS · DOWN'
  }
  return props.health.status === 'UNKNOWN' ? 'SYSTEM STATUS · UNKNOWN' : 'SYSTEM STATUS · CHECKING'
})
</script>

<style scoped lang="scss">
.hero {
  position: relative;
  flex: 1;
  width: 100%;
  min-height: calc(100vh - 44px);
  min-height: calc(100dvh - 44px);
  display: flex;
  flex-direction: column;
  justify-content: center;
  box-sizing: border-box;
  background: var(--hero-bg);
  color: var(--text-inverse);
  padding: calc(var(--portal-nav-height) + 24px) 0 36px;
  overflow: hidden;
}

.hero-bg {
  position: absolute;
  inset: 0;
  pointer-events: none;
}


.orb {
  position: absolute;
  border-radius: 50%;
  filter: blur(90px);
}

.orb-1 {
  width: 480px;
  height: 480px;
  right: -120px;
  top: -80px;
  background: rgba(255, 106, 0, 0.22);
}

.orb-2 {
  width: 360px;
  height: 360px;
  left: -100px;
  bottom: -140px;
  background: rgba(255, 179, 0, 0.12);
}

.hero-inner {
  position: relative;
  width: 100%;
  display: grid;
  grid-template-columns: minmax(0, 1.22fr) minmax(0, 0.95fr);
  gap: 40px;
  align-items: center;

  @media (max-width: 960px) {
    grid-template-columns: 1fr;
    padding-top: 16px;
    padding-bottom: 16px;
  }
}

/* ---------- 状态徽章（签名元素：状态板语言） ---------- */
.hero-badge {
  --health-color: var(--warning);

  display: inline-flex;
  align-items: center;
  gap: 10px;
  padding: 7px 16px;
  border-radius: var(--radius-full);
  border: 1px solid color-mix(in srgb, var(--health-color) 42%, transparent);
  background: color-mix(in srgb, var(--health-color) 10%, transparent);
  animation: fade-up 0.6s var(--ease-out);
}

.hero-badge.is-up {
  --health-color: var(--success);
}

.hero-badge.is-degraded,
.hero-badge.is-checking {
  --health-color: var(--warning);
}

.hero-badge.is-down {
  --health-color: var(--danger);
}

.badge-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--health-color);
}

.badge-text {
  font-family: var(--font-mono);
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0;
  color: var(--health-color);
}

.hero-title {
  margin-top: 26px;
  font-size: clamp(38px, 4.3vw, 62px);
  font-weight: 800;
  line-height: 1.14;
  letter-spacing: -0.5px;
  animation: fade-up 0.6s var(--ease-out) 0.08s both;
}

.hero-title-sub {
  display: block;
  margin-top: 6px;
  min-height: 1.15em;
  white-space: nowrap;
}

.typewriter-cursor {
  display: inline-block;
  width: clamp(3px, 0.4vw, 5px);
  height: 0.86em;
  margin-left: 6px;
  vertical-align: -0.06em;
  background: var(--brand-400, #ff7d00);
  border-radius: 2px;
  animation: cursor-blink 0.85s infinite step-start;
}

@keyframes cursor-blink {
  0%, 100% {
    opacity: 1;
  }
  50% {
    opacity: 0;
  }
}

.hero-subtitle {
  margin-top: 22px;
  max-width: 520px;
  font-size: 16px;
  line-height: 1.9;
  color: rgba(255, 255, 255, 0.6);
  animation: fade-up 0.6s var(--ease-out) 0.16s both;
}

.hero-ctas {
  margin-top: 34px;
  display: flex;
  align-items: center;
  gap: 18px;
  animation: fade-up 0.6s var(--ease-out) 0.24s both;
}

.cta-primary {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 13px 34px;
  border-radius: var(--radius-md);
  background: var(--brand-gradient);
  color: var(--text-inverse);
  font-size: 17px;
  font-weight: 700;
  box-shadow: var(--shadow-brand);
  transition: transform var(--duration-fast), box-shadow var(--duration-fast);

  &:hover {
    transform: translateY(-2px);
    box-shadow: 0 12px 32px rgba(255, 106, 0, 0.4);
  }
}

.cta-note {
  font-size: 11px;
  font-weight: 400;
  opacity: 0.85;
}

.cta-secondary {
  padding: 14px 24px;
  border-radius: var(--radius-md);
  border: 1px solid rgba(255, 255, 255, 0.22);
  color: rgba(255, 255, 255, 0.85);
  font-size: 15px;
  transition: color var(--duration-fast), border-color var(--duration-fast),
    background-color var(--duration-fast);

  &:hover {
    border-color: rgba(255, 255, 255, 0.55);
    background: rgba(255, 255, 255, 0.05);
  }
}

.hero-meta {
  margin-top: 40px;
  display: flex;
  align-items: center;
  gap: 14px;
  animation: fade-up 0.6s var(--ease-out) 0.32s both;
}

.meta-item {
  font-family: var(--font-display);
  font-size: 13px;
  font-weight: 500;
  letter-spacing: 0;
  color: rgba(255, 255, 255, 0.42);
}

.meta-sep {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.25);
}

/* ---------- 右侧浮动卡片 ---------- */
.hero-visual {
  position: relative;
  height: 420px;

  @media (max-width: 900px) {
    display: none;
  }
}

.mock-card {
  position: absolute;
  background: color-mix(in srgb, var(--surface) 97%, transparent);
  color: var(--gray-900);
  border: 1px solid var(--gray-200);
  border-radius: var(--radius-md);
  box-shadow: 0 20px 48px rgba(0, 0, 0, 0.36);
  padding: 16px 18px;
}

.mock-tile {
  flex-shrink: 0;
  width: 40px;
  height: 40px;
  border-radius: var(--radius-sm);
  display: grid;
  place-items: center;
  color: var(--text-inverse);
}

.tile-food {
  background: var(--brand-gradient);
}

.tile-bell {
  width: 34px;
  height: 34px;
  background: linear-gradient(135deg, #165dff, #4080ff);
}

.tile-timer {
  width: 34px;
  height: 34px;
  background: linear-gradient(135deg, #7a3cff, #a06eff);
}

.card-order {
  top: 40px;
  left: 12%;
  width: 300px;
  animation-delay: 0s;
}

.mock-head {
  display: flex;
  gap: 12px;
  align-items: center;
}

.mock-title {
  font-size: 14px;
  font-weight: 700;
}

.mock-sub {
  font-size: 11px;
  color: var(--text-secondary);
  margin-top: 2px;

  &.mono {
    font-family: var(--font-mono);
    letter-spacing: 0;
  }
}

.mock-progress {
  margin: 12px 0;
  height: 6px;
  border-radius: var(--radius-full);
  background: var(--gray-100);
  overflow: hidden;

  .p-done {
    display: block;
    width: 45%;
    height: 100%;
    border-radius: inherit;
    background: var(--brand-gradient);
  }
}

.mock-row {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  font-size: 12px;
  color: var(--text-secondary);
}

.mock-price {
  font-family: var(--font-display);
  font-size: 16px;
  font-weight: 700;
  color: var(--text-brand);
}

.card-notify {
  top: 0;
  right: 4%;
  display: flex;
  gap: 10px;
  align-items: center;
  animation-delay: 1.2s;
}

.card-ai {
  bottom: 64px;
  right: 0;
  width: 320px;
  animation-delay: 2.2s;
}

.ai-line {
  display: flex;
  gap: 10px;
  align-items: flex-start;
}

.ai-avatar {
  flex-shrink: 0;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: var(--brand-gradient);
  color: var(--text-inverse);
  font-family: var(--font-display);
  font-size: 12px;
  font-weight: 700;
  display: grid;
  place-items: center;
}

.ai-bubble {
  background: var(--gray-100);
  border-radius: 4px 14px 14px 14px;
  padding: 10px 14px;
  font-size: 13px;
  line-height: 1.7;
}

.ai-cursor {
  display: inline-block;
  width: 2px;
  height: 14px;
  background: var(--brand-500);
  vertical-align: middle;
  margin-left: 2px;
  animation: cursor-blink 0.85s infinite step-start;
}

.card-seckill {
  bottom: 0;
  left: 16%;
  display: flex;
  gap: 10px;
  align-items: center;
  animation-delay: 3s;
}

html.dark .hero .mock-tile,
html.dark .hero .ai-avatar {
  background: var(--decorative-icon-bg);
  color: var(--decorative-icon-color);
  border: 1px solid var(--decorative-icon-border);
  box-shadow: var(--decorative-icon-shadow);
}
</style>
