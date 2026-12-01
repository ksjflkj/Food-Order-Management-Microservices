import { onBeforeUnmount, onMounted, ref } from 'vue'

const SERVICE_DEFINITIONS = [
  { name: 'gateway', port: 9000 },
  { name: 'auth-user', port: 9101 },
  { name: 'merchant', port: 9102 },
  { name: 'product', port: 9103 },
  { name: 'order', port: 9104 },
  { name: 'marketing', port: 9105 },
  { name: 'review', port: 9106 },
  { name: 'ai-chat', port: 9107 },
  { name: 'file', port: 9108 },
  { name: 'payment', port: 9109 },
  { name: 'wallet', port: 9110 },
  { name: 'notification', port: 9111 },
  { name: 'seckill', port: 9114 }
]

const normalizeStatus = value => String(value ?? '').trim().toUpperCase()
const normalizeServiceName = value => String(value ?? '')
  .trim()
  .toLowerCase()
  .replace(/-service$/, '')

export function useSystemHealth() {
  const systemHealth = ref({
    status: 'CHECKING',
    total: null,
    up: null,
    down: null,
    checkedAt: null
  })
  const serviceHealth = ref([])

  let healthTimer
  let healthController
  let disposed = false

  const checkSystemHealth = async () => {
    healthController?.abort()
    const controller = new AbortController()
    healthController = controller
    const timeout = window.setTimeout(() => controller.abort(), 5000)

    try {
      const response = await fetch('/api/public/system/health', {
        headers: { Accept: 'application/json' },
        cache: 'no-store',
        signal: controller.signal
      })
      if (!response.ok) {
        throw new Error(`Health check failed with HTTP ${response.status}`)
      }

      const result = await response.json()
      if (result?.code !== undefined && Number(result.code) !== 200) {
        throw new Error('Health check returned an unsuccessful result')
      }

      const health = result?.data ?? result
      if (!health || typeof health !== 'object') {
        throw new Error('Health check returned invalid data')
      }
      const aggregateStatus = normalizeStatus(health.status)
      if (!['UP', 'DEGRADED', 'DOWN'].includes(aggregateStatus)) {
        throw new Error('Health check returned an invalid status')
      }

      // 滚动发布期间兼容旧版明细；新版汇总响应不推断服务数量或逐项状态。
      const hasDetails = Array.isArray(health.services)
      const reportedServices = (hasDetails ? health.services : []).map(service => ({
        ...service,
        name: normalizeServiceName(service?.name),
        status: normalizeStatus(service?.status)
      }))
      const hasCounters = ['total', 'up', 'down'].every(key => Number.isInteger(health[key]))
      const total = !hasDetails ? null : hasCounters ? health.total : reportedServices.length
      const up = !hasDetails ? null : hasCounters
        ? health.up
        : reportedServices.filter(service => service.status === 'UP').length
      const down = !hasDetails ? null : hasCounters ? health.down : Math.max(total - up, 0)
      const counters = [total, up, down]
      if (
        hasDetails && (!counters.every(Number.isInteger)
        || counters.some(value => value < 0)
        || up > total
        || down > total
        || up + down !== total)
      ) {
        throw new Error('Health check returned invalid counters')
      }

      if (!disposed && healthController === controller) {
        const statusByName = new Map(reportedServices.map(service => [
          service.name,
          service
        ]))
        serviceHealth.value = !hasDetails ? [] : SERVICE_DEFINITIONS.map(service => {
          const reportedService = statusByName.get(service.name)
          const reportedPort = Number(reportedService?.port)

          return {
            ...service,
            port: Number.isInteger(reportedPort) && reportedPort > 0
              ? reportedPort
              : service.port,
            status: reportedService?.status === 'UP' || reportedService?.status === 'DOWN'
              ? reportedService.status
              : 'UNKNOWN'
          }
        })
        systemHealth.value = {
          status: aggregateStatus,
          total,
          up,
          down,
          checkedAt: health.checkedAt ?? null
        }
      }
    } catch {
      if (!disposed && healthController === controller) {
        serviceHealth.value = []
        systemHealth.value = {
          status: 'UNKNOWN',
          total: null,
          up: null,
          down: null,
          checkedAt: null
        }
      }
    } finally {
      window.clearTimeout(timeout)
    }
  }

  const handleVisibilityChange = () => {
    if (document.visibilityState === 'visible') {
      checkSystemHealth()
    }
  }

  onMounted(() => {
    checkSystemHealth()
    healthTimer = window.setInterval(checkSystemHealth, 30000)
    document.addEventListener('visibilitychange', handleVisibilityChange)
  })

  onBeforeUnmount(() => {
    disposed = true
    healthController?.abort()
    window.clearInterval(healthTimer)
    document.removeEventListener('visibilitychange', handleVisibilityChange)
  })

  return {
    systemHealth,
    serviceHealth
  }
}
