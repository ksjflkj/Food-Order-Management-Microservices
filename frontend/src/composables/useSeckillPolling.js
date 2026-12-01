import { onBeforeUnmount, reactive } from 'vue'

export const PENDING_RESULT_KEY = 'seckill:pending-result'

export function createSeckillPolling({
  fetchResult,
  setTimer = (callback, delay) => window.setTimeout(callback, delay),
  clearTimer = timer => window.clearTimeout(timer),
  storage = window.localStorage,
  storageKey = PENDING_RESULT_KEY,
  intervalMs = 1000,
  timeoutMs = 30000,
  now = () => Date.now()
} = {}) {
  if (typeof fetchResult !== 'function') {
    throw new TypeError('fetchResult is required')
  }

  const state = reactive({
    seckillNo: '',
    status: 'IDLE',
    message: '',
    orderId: null,
    orderNo: '',
    expireTime: '',
    mode: 'purchase',
    polling: false,
    timedOut: false,
    lastError: ''
  })
  let timer = null
  let startedAt = 0
  let runId = 0
  let pollingMode = 'purchase'

  const isCurrentRun = currentRun => currentRun === runId && state.polling

  const stop = () => {
    runId += 1
    if (timer !== null) {
      clearTimer(timer)
    }
    timer = null
    state.polling = false
  }

  const schedule = currentRun => {
    if (!isCurrentRun(currentRun)) return
    timer = setTimer(() => tick(currentRun), intervalMs)
  }

  const tick = async currentRun => {
    if (!isCurrentRun(currentRun) || !state.seckillNo) return
    const seckillNo = state.seckillNo
    if (now() - startedAt >= timeoutMs) {
      stop()
      state.status = 'TIMEOUT'
      state.timedOut = true
      state.message = '查询暂时超时，可稍后继续查询'
      return
    }

    try {
      const response = await fetchResult(seckillNo)
      if (!isCurrentRun(currentRun)) return
      const result = response?.data || {}
      const waitingForCancellation = pollingMode === 'cancellation'
        && result.status === 'SUCCESS'
      state.status = waitingForCancellation
        ? 'RELEASING'
        : (result.status || 'QUEUING')
      state.message = waitingForCancellation
        ? '订单已取消，正在等待秒杀库存释放'
        : (result.message || '排队中')
      state.orderId = result.orderId ?? null
      state.orderNo = result.orderNo || ''
      state.expireTime = result.expireTime || ''
      state.lastError = ''
      const terminalStatuses = pollingMode === 'cancellation'
        ? ['FAILED', 'CANCELLED']
        : ['SUCCESS', 'FAILED', 'CANCELLED']
      if (terminalStatuses.includes(state.status)) {
        stop()
        if (storageKey) storage.removeItem(storageKey)
        return
      }
    } catch (error) {
      if (!isCurrentRun(currentRun)) return
      state.lastError = error.message || '结果查询失败'
    }
    schedule(currentRun)
  }

  const start = async (seckillNo, options = {}) => {
    stop()
    const currentRun = runId
    pollingMode = options.mode === 'cancellation' ? 'cancellation' : 'purchase'
    state.mode = pollingMode
    state.seckillNo = seckillNo
    state.status = pollingMode === 'cancellation' ? 'RELEASING' : 'QUEUING'
    state.message = pollingMode === 'cancellation'
      ? '订单已取消，正在等待秒杀库存释放'
      : '排队中'
    state.orderId = null
    state.orderNo = ''
    state.expireTime = ''
    state.timedOut = false
    state.lastError = ''
    state.polling = true
    startedAt = now()
    if (storageKey) {
      const stored = pollingMode === 'cancellation'
        ? JSON.stringify({ seckillNo, mode: pollingMode })
        : seckillNo
      storage.setItem(storageKey, stored)
    }
    await tick(currentRun)
  }

  const resume = async () => {
    if (!storageKey) return null
    const saved = storage.getItem(storageKey)
    if (saved) {
      let seckillNo = saved
      let mode = 'purchase'
      try {
        const parsed = JSON.parse(saved)
        if (parsed?.seckillNo) {
          seckillNo = parsed.seckillNo
          mode = parsed.mode
        }
      } catch {
        // Existing plain-text storage entries remain valid.
      }
      await start(seckillNo, { mode })
    }
    return saved
  }

  return { state, start, resume, stop }
}

export function useSeckillPolling(fetchResult, options = {}) {
  const polling = createSeckillPolling({ ...options, fetchResult })
  onBeforeUnmount(polling.stop)
  return polling
}
