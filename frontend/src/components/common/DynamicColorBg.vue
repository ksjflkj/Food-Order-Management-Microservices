<template>
  <div
    :id="containerId"
    ref="containerRef"
    class="dynamic-color-bg"
    :class="{ 'is-fallback': showFallback }"
    :style="wrapperStyle"
    aria-hidden="true"
  >
    <!-- WebGL 降级或不支持时的优雅 CSS 渐变底 -->
    <div v-if="showFallback" class="fallback-gradient"></div>
    <div class="color-bg-overlay" :style="overlayStyle"></div>
    <slot />
  </div>
</template>

<script setup>
import {
  computed,
  nextTick,
  onBeforeUnmount,
  onMounted,
  ref,
  watch
} from 'vue'
import {
  AestheticFluidBg,
  AmbientLightBg,
  BlurGradientBg,
  ChaosWavesBg,
  SwirlingCurvesBg
} from 'color4bg'
import { isDark } from '@/utils/theme'

const props = defineProps({
  variant: {
    type: String,
    default: 'fluid',
    validator: (v) => ['fluid', 'blur', 'waves', 'curves', 'ambient'].includes(v)
  },
  palette: {
    type: [String, Array],
    default: 'gourmet'
  },
  opacity: {
    type: Number,
    default: 0.85
  },
  blur: {
    type: Number,
    default: 0
  },
  seed: {
    type: Number,
    default: 1000
  },
  loop: {
    type: Boolean,
    default: true
  },
  overlay: {
    type: String,
    default: ''
  }
})

// 预设主题色板（外卖美食品牌与暗夜科技调色）
const PALETTE_PRESETS = {
  gourmet: {
    light: ['#FF5722', '#FFA000', '#FF8A65', '#7E57C2', '#26A69A', '#FF7043'],
    dark: ['#120826', '#FF5722', '#E65100', '#FFB300', '#00E5FF', '#2B1055']
  },
  aurora: {
    light: ['#00C9A7', '#845EC2', '#FF9671', '#FFC75F', '#4D8076', '#0089BA'],
    dark: ['#051923', '#006494', '#00A6FB', '#7209B7', '#4CC9F0', '#003554']
  },
  sunset: {
    light: ['#FA709A', '#FEE140', '#FF5E36', '#9B51E0', '#FFA07A', '#F78CA0'],
    dark: ['#1A002C', '#6B0F1A', '#B91372', '#FF5722', '#FFA000', '#2E0854']
  },
  ocean: {
    light: ['#4FACFE', '#00F2FE', '#43E97B', '#38F9D7', '#66A6FF', '#89F7FE'],
    dark: ['#0A192F', '#1E3A8A', '#0284C7', '#06B6D4', '#0D9488', '#0F172A']
  }
}

const BG_CLASSES = {
  fluid: AestheticFluidBg,
  blur: BlurGradientBg,
  waves: ChaosWavesBg,
  curves: SwirlingCurvesBg,
  ambient: AmbientLightBg
}

const containerId = `colorbg-${Math.random().toString(36).slice(2, 9)}`
const containerRef = ref(null)
const showFallback = ref(false)

let bgInstance = null
let isDestroyed = false
let animFrameId = null
let resizeObserver = null
let motionQuery = null

const currentColors = computed(() => {
  if (Array.isArray(props.palette)) {
    return props.palette
  }
  const themeKey = isDark.value ? 'dark' : 'light'
  const preset = PALETTE_PRESETS[props.palette] || PALETTE_PRESETS.gourmet
  return preset[themeKey] || preset.light
})

const filterStyle = computed(() => {
  if (props.blur > 0) {
    return `blur(${props.blur}px)`
  }
  return 'none'
})

const wrapperStyle = computed(() => ({
  '--bg-opacity': props.opacity
}))

const overlayStyle = computed(() => {
  if (props.overlay) {
    return { background: props.overlay }
  }
  return {}
})

function checkWebGLSupport() {
  try {
    const canvas = document.createElement('canvas')
    const gl = canvas.getContext('webgl') || canvas.getContext('experimental-webgl')
    return !!gl
  } catch {
    return false
  }
}

function prefersReducedMotion() {
  if (typeof window === 'undefined') return false
  return window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches ?? false
}

function initBackground() {
  if (isDestroyed || !containerRef.value) return

  // 减弱动态偏好或无 WebGL 支持时优雅降级
  if (document.hidden || prefersReducedMotion() || !checkWebGLSupport()) {
    cleanupInstance()
    showFallback.value = true
    return
  }

  const compStyle = window.getComputedStyle(containerRef.value)
  if (compStyle.display === 'none' || compStyle.visibility === 'hidden') {
    // 元素当前处于隐藏状态（如响应式媒体查询隐藏），不空转 RAF，交由 ResizeObserver 监听可见
    return
  }

  const rect = containerRef.value.getBoundingClientRect()
  if (rect.width === 0 || rect.height === 0) {
    return
  }

  cleanupInstance()

  const BgClass = BG_CLASSES[props.variant] || AestheticFluidBg
  const colors = [...currentColors.value]

  try {
    bgInstance = new BgClass({
      dom: containerId,
      colors,
      loop: props.loop,
      seed: props.seed
    })

    // 防御治理 1: 拦截 _update 循环，确保组件卸载或隐藏时不空转
    const originalUpdate = bgInstance._update
    bgInstance._update = () => {
      if (isDestroyed || !bgInstance || document.hidden || prefersReducedMotion()) return
      animFrameId = requestAnimationFrame(bgInstance._update)

      if (bgInstance.loop) {
        bgInstance.frame++
        bgInstance._animate?.()
      }

      if (bgInstance.gl && !bgInstance.gl.isContextLost?.()) {
        try {
          bgInstance.gl.clearColor(0.0, 0.0, 0.0, 1)
          bgInstance.renderer?.render?.({ scene: bgInstance.scene, camera: bgInstance.camera })

          if (bgInstance.isRenderTarget && bgInstance.rttPlane) {
            bgInstance.gl.clearColor(0.0, 0.0, 0.0, 1)
            bgInstance.renderer?.render?.({
              scene: bgInstance.rttPlane,
              camera: bgInstance.rttCamera,
              target: bgInstance.rtt
            })
          }
        } catch {
          // 渲染异常捕获
        }
      }
    }

    // 防御治理 2: 包装 resize，防止组件销毁后窗口 resize 报错
    const originalResize = bgInstance.resize
    bgInstance.resize = () => {
      if (isDestroyed || !containerRef.value) return
      try {
        originalResize?.call(bgInstance)
      } catch {}
    }

    // 防御治理 3: 限制 canvas 样式
    if (bgInstance.gl?.canvas) {
      const canvas = bgInstance.gl.canvas
      canvas.removeAttribute('id')
      canvas.classList.add('dynamic-bg-canvas')
    }

    showFallback.value = false
  } catch (err) {
    console.warn('[DynamicColorBg] WebGL initialization failed, fallback to gradient:', err)
    showFallback.value = true
  }
}

function cleanupInstance() {
  if (animFrameId) {
    cancelAnimationFrame(animFrameId)
    animFrameId = null
  }

  if (bgInstance) {
    try {
      bgInstance._delete?.()
    } catch {}

    if (bgInstance.gl) {
      try {
        const loseExt = bgInstance.gl.getExtension('WEBGL_lose_context')
        loseExt?.loseContext?.()
      } catch {}
    }

    if (containerRef.value && bgInstance.gl?.canvas && containerRef.value.contains(bgInstance.gl.canvas)) {
      try {
        containerRef.value.removeChild(bgInstance.gl.canvas)
      } catch {}
    }

    bgInstance = null
  }
}

// 监听主题颜色切换，平滑刷新色彩
watch(
  () => currentColors.value,
  (newColors) => {
    if (bgInstance && typeof bgInstance.colors === 'function') {
      try {
        bgInstance.colors([...newColors])
      } catch {
        initBackground()
      }
    }
  },
  { deep: true }
)

// 监听 variant 变动重置背景类型
watch(
  () => props.variant,
  () => {
    initBackground()
  }
)

function syncBackgroundMotion() {
  cleanupInstance()
  initBackground()
}

onMounted(() => {
  isDestroyed = false
  motionQuery = window.matchMedia?.('(prefers-reduced-motion: reduce)')
  motionQuery?.addEventListener?.('change', syncBackgroundMotion)
  document.addEventListener('visibilitychange', syncBackgroundMotion)
  nextTick(() => {
    initBackground()
  })

  // 监听容器自身尺寸变化（精准响应式与懒初始化）
  if (typeof ResizeObserver !== 'undefined' && containerRef.value) {
    resizeObserver = new ResizeObserver((entries) => {
      const entry = entries[0]
      if (entry && (!entry.contentRect.width || !entry.contentRect.height)) {
        cleanupInstance()
        showFallback.value = true
        return
      }
      if (entry && entry.contentRect.width > 0 && entry.contentRect.height > 0) {
        if (!bgInstance) {
          initBackground()
        } else if (typeof bgInstance.resize === 'function') {
          bgInstance.resize()
        }
      }
    })
    resizeObserver.observe(containerRef.value)
  }
})

onBeforeUnmount(() => {
  isDestroyed = true
  motionQuery?.removeEventListener?.('change', syncBackgroundMotion)
  document.removeEventListener('visibilitychange', syncBackgroundMotion)
  if (resizeObserver) {
    resizeObserver.disconnect()
    resizeObserver = null
  }
  cleanupInstance()
})
</script>

<style scoped lang="scss">
.dynamic-color-bg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  overflow: hidden;
  pointer-events: none;
  z-index: 0;

  :deep(.dynamic-bg-canvas),
  :deep(#colorbgcanvas) {
    position: absolute;
    top: 0;
    left: 0;
    width: 100% !important;
    height: 100% !important;
    display: block;
    pointer-events: none;
    opacity: var(--bg-opacity, 0.85);
    filter: v-bind('filterStyle');
    transition: opacity 0.6s cubic-bezier(0.16, 1, 0.3, 1);
  }
}

.color-bg-overlay {
  position: absolute;
  inset: 0;
  pointer-events: none;
  z-index: 1;
}

.fallback-gradient {
  position: absolute;
  inset: 0;
  background: radial-gradient(circle at 30% 30%, rgba(255, 87, 34, 0.35), transparent 65%),
    radial-gradient(circle at 75% 70%, rgba(255, 160, 0, 0.25), transparent 60%),
    radial-gradient(circle at 50% 85%, rgba(126, 87, 194, 0.2), transparent 55%),
    var(--surface, #121212);
  filter: blur(40px);
}
</style>
