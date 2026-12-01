<template>
  <div
    class="service-ticker"
    :class="[`is-${backendState}`, { 'is-paused': paused || pageHidden }]"
    :aria-label="`系统状态，${backendStatusText}`"
  >
    <div class="ticker-label" :title="backendStatusText">
      <span class="pulse-dot" aria-hidden="true"></span>
      <span class="ticker-label-text">SYSTEM STATUS</span>
      <span class="ticker-status" role="status" aria-live="polite">
        {{ backendStatusCode }}
      </span>
    </div>
    <div v-if="!services.length" class="ticker-viewport">
      <span class="ticker-item">{{ backendStatusText }}</span>
    </div>
    <div v-else class="ticker-viewport">
      <div class="ticker-track">
        <div
          v-for="copyIndex in 2"
          :key="copyIndex"
          class="ticker-group"
          :aria-hidden="copyIndex === 2"
        >
          <span
            v-for="svc in services"
            :key="svc.name"
            class="ticker-item"
            :class="`is-${svc.status.toLowerCase()}`"
            :aria-label="`${svc.name} 服务，端口 ${svc.port}，${serviceStatusText[svc.status]}`"
          >
            <span class="svc-dot" aria-hidden="true"></span>
            <span class="svc-name">{{ svc.name }}</span>
            <span class="svc-port">:{{ svc.port }}</span>
            <span class="svc-status">{{ svc.status }}</span>
          </span>
        </div>
      </div>
    </div>
    <button v-if="services.length" type="button" class="ticker-toggle" :aria-label="paused ? '继续滚动服务状态' : '暂停滚动服务状态'" :aria-pressed="paused" @click="paused = !paused">
      <el-icon><VideoPlay v-if="paused" /><VideoPause v-else /></el-icon>
    </button>
  </div>
</template>

<script setup>
import { computed, ref, onMounted, onUnmounted } from 'vue'
import { VideoPause, VideoPlay } from '@element-plus/icons-vue'

const paused = ref(false)
const pageHidden = ref(false)
const syncVisibility = () => { pageHidden.value = document.visibilityState !== 'visible' }
onMounted(() => { syncVisibility(); document.addEventListener('visibilitychange', syncVisibility) })
onUnmounted(() => document.removeEventListener('visibilitychange', syncVisibility))

const props = defineProps({
  health: {
    type: Object,
    required: true
  },
  services: {
    type: Array,
    required: true
  }
})

const serviceStatusText = {
  UP: '运行正常',
  DOWN: '运行异常',
  UNKNOWN: '状态未知',
  CHECKING: '正在检测'
}

const backendState = computed(() => ({
  CHECKING: 'check',
  UP: 'up',
  DEGRADED: 'partial',
  DOWN: 'down',
  UNKNOWN: 'unknown'
})[props.health.status] ?? 'check')
const backendStatusCode = computed(() => ({
  check: 'CHECK',
  up: 'UP',
  partial: 'PARTIAL',
  down: 'DOWN',
  unknown: 'UNKNOWN'
})[backendState.value])
const backendStatusText = computed(() => ({
  check: '正在检测全部服务状态',
  up: '全部服务运行正常',
  partial: Number.isInteger(props.health.up) ? `${props.health.up} 个服务正常，${props.health.down} 个服务异常` : '部分服务暂不可用',
  down: '后端服务暂不可用',
  unknown: '暂时无法获取系统状态'
})[backendState.value])
</script>

<style scoped lang="scss">
.service-ticker {
  display: flex;
  align-items: center;
  background: var(--ink-950);
  border-top: 1px solid rgba(255, 255, 255, 0.07);
  border-bottom: 1px solid rgba(255, 255, 255, 0.07);
  height: 44px;
  overflow: hidden;
}

.ticker-label {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  height: 100%;
  padding: 0 20px;
  font-family: var(--font-mono);
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0;
  color: rgba(255, 255, 255, 0.55);
  background: rgba(255, 255, 255, 0.04);
  border-right: 1px solid rgba(255, 255, 255, 0.07);
  white-space: nowrap;
}

.ticker-label-text {
  color: rgba(255, 255, 255, 0.55);
}

.ticker-status {
  min-width: 34px;
  color: var(--warning);
}

.pulse-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--warning);
}

.service-ticker.is-up {
  .pulse-dot {
    background: var(--success);
  }

  .ticker-status {
    color: var(--success);
  }
}

.service-ticker.is-partial {
  .pulse-dot {
    background: var(--warning);
  }

  .ticker-status {
    color: var(--warning);
  }
}

.service-ticker.is-down {
  .pulse-dot {
    background: var(--danger);
  }

  .ticker-status {
    color: var(--danger);
  }
}

.ticker-viewport {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  height: 100%;
  display: flex;
  align-items: center;
  scrollbar-width: none;
  -ms-overflow-style: none;
}

.ticker-viewport::-webkit-scrollbar {
  display: none;
}

.ticker-track {
  display: flex;
  white-space: nowrap;
  width: max-content;
  animation: ticker-scroll 36s linear infinite;
  will-change: transform;
}

.service-ticker.is-paused .ticker-track,
.service-ticker:hover .ticker-track,
.service-ticker:focus-within .ticker-track { animation-play-state: paused; }
.ticker-toggle { display: grid; place-items: center; flex: 0 0 44px; width: 44px; height: 44px; border: 0; background: transparent; color: var(--text-inverse); cursor: pointer; }
.ticker-toggle:hover { background: rgba(255,255,255,.1); }

.ticker-group {
  display: flex;
  flex-shrink: 0;
  gap: 36px;
  padding-left: 36px;
}

.ticker-item {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-family: var(--font-mono);
  font-size: 12.5px;
}

.svc-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--gray-500);
}

.ticker-item.is-up {
  .svc-dot {
    background: var(--success);
  }

  .svc-status {
    color: var(--success);
  }
}

.ticker-item.is-down {
  .svc-dot {
    background: var(--danger);
  }

  .svc-status {
    color: var(--danger);
  }
}

.ticker-item.is-checking {
  .svc-dot {
    background: var(--warning);
  }

  .svc-status {
    color: var(--warning);
  }
}

.svc-name {
  color: rgba(255, 255, 255, 0.82);
}

.svc-port {
  color: rgba(255, 255, 255, 0.38);
}

.svc-status {
  min-width: 54px;
  color: rgba(255, 255, 255, 0.55);
  font-size: 10.5px;
  font-weight: 600;
}

.service-ticker:hover .ticker-track {
  animation-play-state: paused;
}

@media (max-width: 640px) {
  .ticker-label {
    gap: 6px;
    padding: 0 12px;
  }

  .ticker-status {
    min-width: 28px;
  }

  .ticker-group {
    gap: 24px;
    padding-left: 24px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .ticker-track {
    animation: none;
    transform: none;
    will-change: auto;
  }
}
</style>
