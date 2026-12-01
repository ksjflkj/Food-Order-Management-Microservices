import service from './request'
import { getToken } from '@/utils/auth'
import { createSseParser } from '@/utils/sse'

const baseURL = ''

/**
 * 发送消息（普通模式）
 * @param {string} content - 消息内容
 * @param {object} ctx - 可选上下文 { orderId, merchantId }
 */
export function sendMessage(content, ctx = {}) {
  return service.post('/api/chat/send', {
    content,
    orderId: ctx.orderId || null,
    merchantId: ctx.merchantId || null,
    // 注意： userRole 已不再传递，服务端从 JWT 中解析用户角色
  })
}

/**
 * 获取会话历史
 */
export function getChatHistory(conversationId) {
  return service.get('/api/chat/history', conversationId ? { params: { conversationId } } : undefined)
}

/**
 * 清空会话
 */
export function clearChatSession(conversationId) {
  return service.delete('/api/chat/session', conversationId ? { params: { conversationId } } : undefined)
}

export function getAssistantCapabilities() {
  return service.get('/api/chat/assistant/capabilities')
}

/**
 * 发送三端统一的结构化助手消息。身份和角色均由网关注入。
 */
export function sendAssistantTurn(content, ctx = {}, identifiers, options = {}) {
  return service.post('/api/chat/assistant/turn', {
    content,
    orderId: ctx.orderId ?? null,
    merchantId: ctx.merchantId ?? null,
    clientMessageId: identifiers.clientMessageId,
    conversationId: identifiers.conversationId,
    intent: identifiers.intent ?? null,
    experimentalSession: identifiers.experimentalSession === true,
    ...(identifiers.proposalSelection ? { proposalSelection: identifiers.proposalSelection } : {}),
  }, {
    timeout: 30000,
    signal: options.signal,
  })
}

import { ensureFreshToken } from '@/utils/authSession'

/**
 * 发送结构化助手消息并增量接收正文，完成事件返回工具结果和动作卡片。
 */
export function sendAssistantTurnStream(content, ctx = {}, identifiers, onChunk) {
  const controller = new AbortController()

  const executeRequest = async (isRetry = false) => {
    let token = await ensureFreshToken().catch(() => getToken())
    const response = await fetch(`${baseURL}/api/chat/assistant/turn/stream`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'text/event-stream',
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
      },
      body: JSON.stringify({
        content,
        orderId: ctx.orderId ?? null,
        merchantId: ctx.merchantId ?? null,
        clientMessageId: identifiers.clientMessageId,
        conversationId: identifiers.conversationId,
        intent: identifiers.intent ?? null,
        experimentalSession: identifiers.experimentalSession === true,
      }),
      signal: controller.signal,
    })

    if (response.status === 401 && !isRetry) {
      await ensureFreshToken({ force: true, expectedOldToken: token })
      return executeRequest(true)
    }

    const contentType = response.headers.get('content-type') || ''
    if (!response.ok || !contentType.includes('text/event-stream') || !response.body) {
      let message = `HTTP ${response.status}`
      try {
        const payload = await response.json()
        message = payload.message || payload.error || message
      } catch {
        // 保留 HTTP 状态作为错误信息
      }
      throw new Error(message)
    }

    let completedTurn = null
    const parser = createSseParser(({ data }) => {
      const event = JSON.parse(data)
      if (event.type === 'delta') {
        if (event.content) onChunk?.(event.content)
      } else if (event.type === 'done') {
        completedTurn = event.turn
      } else if (event.type === 'error') {
        throw new Error(event.content || '智能助手请求失败')
      }
    })
    const reader = response.body.getReader()
    const decoder = new TextDecoder()
    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      parser.push(decoder.decode(value, { stream: true }))
    }
    parser.push(decoder.decode())
    parser.finish()
    if (!completedTurn) throw new Error('AI 回复传输中断，请重试。')
    return completedTurn
  }

  return {
    promise: executeRequest(),
    abort: () => controller.abort(),
  }
}

export function getAssistantAction(actionId) {
  return service.get(`/api/chat/assistant/actions/${actionId}`)
}

export function confirmAssistantAction(actionId, confirmationToken) {
  return service.post(`/api/chat/assistant/actions/${actionId}/confirm`, {
    confirmationToken,
    clientRequestId: actionId,
  }, {
    headers: {
      'Idempotency-Key': actionId,
    },
    timeout: 30000,
  })
}

export function cancelAssistantAction(actionId) {
  return service.post(`/api/chat/assistant/actions/${actionId}/cancel`)
}

/**
 * 发送消息（SSE 流式模式）
 * 返回一个 { stream, abort } 对象
 * @param {string} content - 消息内容
 * @param {object} ctx - 可选上下文 { orderId, merchantId }
 * @param {function} onChunk - 每收到一个 token 的回调 (chunk: string) => void
 * @param {function} onDone  - 流结束的回调 () => void
 * @param {function} onError - 错误回调 (err) => void
 */
export function sendMessageStream(content, ctx = {}, onChunk, onDone, onError) {
  const controller = new AbortController()

  const execute = async (isRetry = false) => {
    try {
      let token = await ensureFreshToken().catch(() => getToken())

      const response = await fetch(`${baseURL}/api/chat/stream`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          ...(token ? { Authorization: `Bearer ${token}` } : {}),
        },
        body: JSON.stringify({
          content,
          orderId: ctx.orderId || null,
          merchantId: ctx.merchantId || null,
        }),
        signal: controller.signal,
      })

      if (response.status === 401 && !isRetry) {
        await ensureFreshToken({ force: true, expectedOldToken: token })
        return execute(true)
      }

      if (!response.ok) {
        const text = await response.text()
        onError?.(new Error(text || `HTTP ${response.status}`))
        return
      }

      const reader = response.body.getReader()
      const decoder = new TextDecoder()
      let lineBuffer = '' // 跨 chunk 行缓冲区

      const processLine = (line) => {
        if (line.startsWith('data:')) {
          const chunk = line.slice(5)
          // 不要 trim，保留有意义的空格；只跳过 [DONE] 标记
          if (chunk.trim() !== '[DONE]' && chunk !== '') {
            onChunk?.(chunk)
          }
        }
      }

      while (true) {
        const { done, value } = await reader.read()
        if (done) {
          // 处理缓冲区中残留的最后一行
          if (lineBuffer.trim()) {
            processLine(lineBuffer)
          }
          onDone?.()
          break
        }
        const text = decoder.decode(value, { stream: true })
        // 将新数据追加到缓冲区
        lineBuffer += text
        // 按换行分割，最后一段可能不完整，留在缓冲区
        const parts = lineBuffer.split('\n')
        // 最后一个元素可能是不完整的行，保留
        lineBuffer = parts.pop() || ''
        // 处理完整的行
        for (const part of parts) {
          const trimmed = part.trim()
          if (trimmed) {
            processLine(trimmed)
          }
        }
      }
    } catch (err) {
      if (err.name !== 'AbortError') {
        onError?.(err)
      }
    }
  }

  execute()

  return { abort: () => controller.abort() }
}

