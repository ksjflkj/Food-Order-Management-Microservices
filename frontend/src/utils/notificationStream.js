import { authFetch, onSignedOut } from '@/utils/authSession'
import { createSseParser } from '@/utils/sse'

// 使用 Fetch SSE 携带 Authorization，完整 Access Token 不再进入 URL/代理访问日志。
// 后端事件协议不变：unread-count（数字）与 notification（NotificationVO）。
const STREAM_URL = '/api/notifications/stream'
const MAX_RETRY_DELAY = 30000

export function createNotificationStream({ onUnreadCount, onNotification, onStatusChange } = {}) {
  let activeRequest = null
  let retryTimer = null
  let retryDelay = 1000
  let closed = false

  const emitStatus = status => onStatusChange?.(status)

  const handleEvent = ({ event, data }) => {
    if (closed) return
    if (event === 'unread-count') {
      const count = Number(data)
      if (Number.isFinite(count) && count >= 0) onUnreadCount?.(count)
    } else if (event === 'notification') {
      try {
        onNotification?.(JSON.parse(data))
      } catch {
        // 单条消息格式错误不应中断后续通知。
      }
    }
  }

  const scheduleReconnect = () => {
    if (closed || retryTimer !== null) return
    retryTimer = setTimeout(() => {
      retryTimer = null
      retryDelay = Math.min(retryDelay * 2, MAX_RETRY_DELAY)
      connect()
    }, retryDelay)
  }

  const connect = async () => {
    if (closed) return
    const request = { controller: new AbortController(), reader: null }
    activeRequest = request
    let response
    try {
      // authFetch 统一处理过期刷新与一次 401 重试；重连时总是读取当前凭据。
      response = await authFetch(STREAM_URL, {
        headers: { Accept: 'text/event-stream' },
        signal: request.controller.signal
      })
      if (closed || activeRequest !== request) return
      if (response.status === 401 || response.status === 403) {
        emitStatus('unauthorized')
        close()
        return
      }
      if (!response.ok || !response.headers.get('content-type')?.includes('text/event-stream') || !response.body) {
        throw new Error('通知连接暂不可用')
      }

      request.reader = response.body.getReader()
      const decoder = new TextDecoder()
      const parser = createSseParser(handleEvent)
      retryDelay = 1000
      emitStatus('connected')
      while (!closed && activeRequest === request) {
        const { done, value } = await request.reader.read()
        if (closed || activeRequest !== request) return
        if (done) {
          parser.push(decoder.decode())
          parser.finish()
          break
        }
        parser.push(decoder.decode(value, { stream: true }))
      }
      // 通知流应持续存在；正常 EOF 同样需要重连并校准漏推的订单。
      if (!closed) throw new Error('通知连接已结束')
    } catch {
      if (!closed && activeRequest === request) {
        emitStatus('disconnected')
        scheduleReconnect()
      }
    } finally {
      request.controller.abort()
      if (request.reader) {
        await request.reader.cancel().catch(() => {})
        request.reader.releaseLock()
      } else {
        await response?.body?.cancel().catch(() => {})
      }
      if (activeRequest === request) activeRequest = null
    }
  }

  const close = () => {
    closed = true
    if (retryTimer !== null) {
      clearTimeout(retryTimer)
      retryTimer = null
    }
    activeRequest?.controller.abort()
    activeRequest?.reader?.cancel().catch(() => {})
    unsubscribeSignedOut()
  }

  const unsubscribeSignedOut = onSignedOut(() => {
    close()
    emitStatus('unauthorized')
  })

  connect()
  return { close }
}
