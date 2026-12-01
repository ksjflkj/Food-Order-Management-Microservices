import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { init } from 'echarts/core'
import { isDark } from '@/utils/theme'

/**
 * ECharts 通用生命周期与响应式 Composable
 * @param {import('vue').Ref<HTMLElement | null>} chartRef - 图表容器 DOM Ref
 * @param {Object} [options] - 配置项
 * @param {() => void} [options.onThemeChange] - 主题切换时的重绘回调
 */
export function useECharts(chartRef, options = {}) {
  const chartInstance = ref(null)
  let resizeObserver = null
  let resizeTimer = null

  const initChart = () => {
    const el = chartRef.value
    if (!el) return null
    if (!chartInstance.value) {
      chartInstance.value = init(el)
      setupObservers()
    }
    return chartInstance.value
  }

  const setOption = (opt, notMerge = false) => {
    const chart = initChart()
    if (chart) {
      chart.setOption(opt, notMerge)
    }
  }

  const resize = () => {
    if (resizeTimer) cancelAnimationFrame(resizeTimer)
    resizeTimer = requestAnimationFrame(() => {
      chartInstance.value?.resize()
    })
  }

  const dispose = () => {
    if (resizeTimer) cancelAnimationFrame(resizeTimer)
    if (chartInstance.value) {
      chartInstance.value.dispose()
      chartInstance.value = null
    }
    if (resizeObserver) {
      resizeObserver.disconnect()
      resizeObserver = null
    }
  }

  const setupObservers = () => {
    resizeObserver?.disconnect()
    resizeObserver = null
    const el = chartRef.value
    if (el && typeof ResizeObserver !== 'undefined') {
      resizeObserver = new ResizeObserver(() => {
        resize()
      })
      resizeObserver.observe(el)
    }
    window.addEventListener('resize', resize)
  }

  watch(chartRef, () => {
    setupObservers()
    resize()
  }, { flush: 'post' })

  onMounted(() => {
    nextTick(() => {
      setupObservers()
    })
  })

  if (options.onThemeChange) {
    watch(isDark, () => {
      options.onThemeChange()
    })
  }

  onBeforeUnmount(() => {
    window.removeEventListener('resize', resize)
    dispose()
  })

  return {
    chartInstance,
    initChart,
    setOption,
    resize,
    dispose,
    setupObservers
  }
}
