<template>
  <div class="auth-layout aux-polish">
    <a class="skip-link" href="#auth-content">跳至登录表单</a>
    <!-- 全局全屏动态 WebGL 美学流体背景 -->
    <DynamicColorBg
      variant="fluid"
      palette="gourmet"
      :opacity="0.92"
      overlay="radial-gradient(ellipse 90% 80% at 35% 45%, rgba(10, 6, 22, 0.2) 0%, rgba(10, 6, 22, 0.65) 100%)"
    />

    <div class="auth-brand-panel">
      <div class="auth-brand-content">
        <router-link to="/" class="brand">
          <span class="brand-logo">饿</span>
          <span class="brand-name">小饿点餐</span>
        </router-link>

        <div class="brand-slogan">
          <h1 class="typewriter-heading" :aria-label="currentFullGreeting">
            <span class="typewriter-text" v-html="displayedGreetingHtml"></span><span class="typewriter-cursor" aria-hidden="true"></span>
          </h1>
          <p>基于 Spring Cloud 的外卖点餐微服务平台<br />13 个微服务 · 三端一体 · AI 智能客服</p>
        </div>

        <div class="brand-meta" role="status" aria-live="polite" aria-atomic="true">
          <span class="bm-item" :class="`is-${gatewayState}`">
            <span class="bm-dot" aria-hidden="true"></span>{{ gatewayText }}
          </span>
          <span class="bm-item" :class="`is-${healthState}`">
            <span class="bm-dot" aria-hidden="true"></span>{{ healthText }}
          </span>
        </div>
      </div>
    </div>

    <main id="auth-content" class="auth-form-panel" tabindex="-1">
      <div class="auth-card">
        <div class="auth-card-head">
          <transition name="auth-header-fade" mode="out-in">
            <div :key="displayTitle">
              <h2>{{ displayTitle }}</h2>
              <p v-if="displaySubtitle">{{ displaySubtitle }}</p>
            </div>
          </transition>
        </div>

        <!-- 嵌套路由卡片内容切换平滑过渡 -->
        <router-view v-if="hasSubRoute" v-slot="{ Component: SubComponent, route: subRoute }">
          <transition name="auth-card-switch" mode="out-in">
            <component :is="SubComponent" :key="subRoute.path" />
          </transition>
        </router-view>
        <!-- 兼容直接作为组件插槽形态 -->
        <slot v-else />
      </div>
      <router-link to="/" class="back-portal">← 返回项目主页</router-link>
    </main>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { useSystemHealth } from '@/composables/useSystemHealth'
import DynamicColorBg from '@/components/common/DynamicColorBg.vue'

const props = defineProps({
  title: { type: String, default: '' },
  subtitle: { type: String, default: '' }
})

const route = useRoute()

// ---------- 代码打字机问候语轮播 ----------
const GREETINGS = [
  '今天想吃点\n什么？',
  '代码敲累了？\n先来点好吃的！',
  '一份温热便当，\n治愈所有疲惫。',
  '热气腾腾的美食，\n马上就到！',
  '三餐四季，\n陪你尝遍人间美味。',
  '好好吃饭，\n每一餐都值得认真对待。',
  '咖啡提神，\n夜宵温暖心胃。'
]

const currentGreetingIndex = ref(0)
const displayedText = ref(GREETINGS[0])
let typewriterTimer = null

const displayedGreetingHtml = computed(() => {
  return displayedText.value.replace(/\n/g, '<br />')
})

const currentFullGreeting = computed(() => {
  return GREETINGS[currentGreetingIndex.value].replace(/\n/g, ' ')
})

function scheduleTypewriter() {
  if (typeof window === 'undefined') return
  if (window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches) return

  let isDeleting = false
  let charPos = GREETINGS[0].length

  function tick() {
    const fullText = GREETINGS[currentGreetingIndex.value]

    if (isDeleting) {
      charPos--
      displayedText.value = fullText.slice(0, charPos)
      if (charPos <= 0) {
        isDeleting = false
        currentGreetingIndex.value = (currentGreetingIndex.value + 1) % GREETINGS.length
        typewriterTimer = setTimeout(tick, 450)
        return
      }
      typewriterTimer = setTimeout(tick, 45)
    } else {
      charPos++
      displayedText.value = fullText.slice(0, charPos)
      if (charPos >= fullText.length) {
        isDeleting = true
        typewriterTimer = setTimeout(tick, 2800)
        return
      }
      typewriterTimer = setTimeout(tick, 90)
    }
  }

  // 首屏展示 2.8 秒后再开始退格切换
  typewriterTimer = setTimeout(() => {
    isDeleting = true
    tick()
  }, 2800)
}

let motionQuery = null
function syncTypewriterMotion() {
  clearTimeout(typewriterTimer)
  typewriterTimer = null
  currentGreetingIndex.value = 0
  displayedText.value = GREETINGS[0]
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

const hasSubRoute = computed(() => {
  return route.matched.length > 1 && route.matched.some(m => m.path === '/auth')
})

const displayTitle = computed(() => {
  return props.title || route.meta?.authTitle || route.meta?.title || '欢迎'
})

const displaySubtitle = computed(() => {
  return props.subtitle || route.meta?.authSubtitle || ''
})

const { systemHealth } = useSystemHealth()

const gatewayStatus = computed(() => (
  systemHealth.value.status
))
const gatewayState = computed(() => gatewayStatus.value.toLowerCase())
const healthState = computed(() => systemHealth.value.status.toLowerCase())

const gatewayText = computed(() => ({
  CHECKING: 'system · checking',
  UP: 'system · up',
  DEGRADED: 'system · degraded',
  DOWN: 'system · down',
  UNKNOWN: 'system · unknown'
})[gatewayStatus.value] ?? 'system · unknown')

const healthText = computed(() => {
  if (systemHealth.value.status === 'CHECKING') {
    return 'checking system status'
  }
  if (systemHealth.value.status === 'UP') {
    return 'system operational'
  }
  if (systemHealth.value.status === 'DEGRADED') {
    return 'some services unavailable'
  }
  return 'service status unavailable'
})
</script>

<style scoped lang="scss">
.auth-layout {
  position: relative;
  min-height: 100vh;
  min-height: 100dvh;
  display: flex;
  background: var(--ink-950, #0a0e17);
  overflow: hidden;
}

.auth-brand-panel {
  flex: 1;
  position: relative;
  z-index: 2;
  background: transparent;
  color: var(--text-inverse);
  padding: 48px 56px;
  display: flex;
  flex-direction: column;
  overflow: hidden;

  @media (max-width: 860px) {
    display: none;
  }
}

.auth-brand-content {
  position: relative;
  z-index: 2;
  height: 100%;
  display: flex;
  flex-direction: column;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  z-index: 1;
}

.brand-logo {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  background: var(--brand-gradient);
  color: var(--text-inverse);
  font-weight: 800;
  font-size: 18px;
  display: grid;
  place-items: center;
}

.brand-name {
  font-size: 18px;
  font-weight: 700;
  color: var(--text-inverse);
}

.brand-slogan {
  margin-top: auto;
  margin-bottom: auto;
  z-index: 1;

  .typewriter-heading {
    display: block;
    font-size: clamp(36px, 4vw, 56px);
    font-weight: 800;
    line-height: 1.22;
    color: var(--text-inverse);
    min-height: 2.45em;
    word-break: break-word;
    text-shadow: 0 2px 24px rgba(0, 0, 0, 0.4);
  }

  .typewriter-text {
    display: inline;
  }

  .typewriter-cursor {
    display: inline-block;
    width: 3.5px;
    height: 0.88em;
    margin-left: 4px;
    vertical-align: -0.06em;
    background: var(--brand-400, #ff7d00);
    border-radius: 2px;
    animation: cursor-blink 0.85s infinite step-start;
  }

  p {
    margin-top: 18px;
    color: var(--console-kpi-muted);
    font-size: 15px;
    line-height: 1.9;
  }
}

@keyframes cursor-blink {
  0%, 100% {
    opacity: 1;
  }
  50% {
    opacity: 0;
  }
}

.brand-meta {
  position: absolute;
  left: 56px;
  right: 56px;
  bottom: 44px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px 22px;
  z-index: 1;
}

.bm-item {
  --health-color: var(--warning);

  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-family: var(--font-mono);
  font-size: 12px;
  letter-spacing: 0;
  color: var(--console-kpi-muted);
  white-space: nowrap;

  &.is-up {
    --health-color: var(--success);
  }

  &.is-down {
    --health-color: var(--danger);
  }

  &.is-unknown {
    --health-color: var(--gray-400);
  }
}

.bm-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--health-color);
}

.auth-form-panel {
  position: relative;
  z-index: 2;
  width: min(520px, 100%);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 40px 32px;
  background: transparent;
  overflow: hidden;

  @media (max-width: 860px) {
    width: 100%;
    padding: 32px 20px;
  }
}

.auth-card {
  position: relative;
  z-index: 2;
  width: 100%;
  max-width: 400px;
  background: color-mix(in srgb, var(--surface) 86%, transparent);
  backdrop-filter: blur(28px);
  -webkit-backdrop-filter: blur(28px);
  border: 1px solid color-mix(in srgb, var(--border-default) 60%, rgba(255, 255, 255, 0.22));
  border-radius: var(--radius-xl, 20px);
  padding: 36px 32px;
  box-shadow: 0 20px 50px -12px rgba(0, 0, 0, 0.35);
}

.auth-card-head {
  margin-bottom: 26px;

  h2 {
    font-size: 24px;
    font-weight: 700;
    color: var(--gray-900);
  }

  p {
    margin-top: 6px;
    font-size: 13px;
    color: var(--gray-500);
  }
}

/* ---------- 认证卡片头部文字微动过渡 ---------- */
.auth-header-fade-enter-active,
.auth-header-fade-leave-active {
  transition: opacity 0.22s cubic-bezier(0.16, 1, 0.3, 1),
              transform 0.22s cubic-bezier(0.16, 1, 0.3, 1);
  will-change: opacity, transform;
}

.auth-header-fade-enter-from {
  opacity: 0;
  transform: translateY(-6px);
}

.auth-header-fade-leave-to {
  opacity: 0;
  transform: translateY(6px);
}

/* ---------- 认证表单卡片内容切换平滑过渡 ---------- */
.auth-card-switch-enter-active,
.auth-card-switch-leave-active {
  transition: opacity 0.25s cubic-bezier(0.16, 1, 0.3, 1),
              transform 0.25s cubic-bezier(0.16, 1, 0.3, 1);
  will-change: opacity, transform;
}

.auth-card-switch-enter-from {
  opacity: 0;
  transform: translate3d(0, 10px, 0) scale(0.985);
}

.auth-card-switch-leave-to {
  opacity: 0;
  transform: translate3d(0, -8px, 0) scale(0.985);
}

.back-portal {
  position: relative;
  z-index: 2;
  margin-top: 22px;
  font-size: 13px;
  color: var(--text-secondary, #a9b0bb);
  transition: color 0.2s ease;

  &:hover {
    color: var(--brand-400);
  }
}

@media (max-width: 540px) {
  .auth-form-panel {
    padding: 24px 16px;
  }

  .auth-card {
    padding: 28px 20px;
  }
}
</style>
