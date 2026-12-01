import axios from 'axios'
import {
  getToken,
  setToken,
  removeToken,
  isTokenExpired,
  hasRealAuthToken
} from './auth.js'

const REFRESH_URL = '/api/auth/refresh'
const LOGOUT_URL = '/api/auth/logout'
const LOGOUT_ALL_URL = '/api/auth/logout-all'

const LOCK_NAME = 'foodorder-auth-refresh'
const CHANNEL_NAME = 'foodorder-auth'
const LEASE_KEY = 'foodorder-auth-refresh-lease'
const LEASE_TTL_MS = 8000
const LEASE_WAIT_TIMEOUT_MS = 10000

// 独立 Refresh Client：绝对不添加 Authorization，配置 withCredentials
export const refreshClient = axios.create({
  baseURL: '',
  timeout: 10000,
  withCredentials: true
})

let inFlightRefreshPromise = null
let bootstrapPromise = null
let authChannel = null

const signedOutListeners = new Set()
const tokenRefreshedListeners = new Set()

export function onSignedOut(callback) {
  if (typeof callback === 'function') {
    signedOutListeners.add(callback)
    return () => signedOutListeners.delete(callback)
  }
  return () => {}
}

export function onTokenRefreshed(callback) {
  if (typeof callback === 'function') {
    tokenRefreshedListeners.add(callback)
    return () => tokenRefreshedListeners.delete(callback)
  }
  return () => {}
}

function notifySignedOut() {
  for (const listener of signedOutListeners) {
    try {
      listener()
    } catch (e) {
      console.error('signedOutListener error:', e)
    }
  }
}

function notifyTokenRefreshed(token) {
  for (const listener of tokenRefreshedListeners) {
    try {
      listener(token)
    } catch (e) {
      console.error('tokenRefreshedListener error:', e)
    }
  }
}

// 初始化 BroadcastChannel
function getAuthChannel() {
  if (authChannel) return authChannel
  if (typeof globalThis.BroadcastChannel === 'function') {
    try {
      authChannel = new globalThis.BroadcastChannel(CHANNEL_NAME)
      if (typeof authChannel.unref === 'function') {
        authChannel.unref()
      }
      authChannel.onmessage = (event) => {
        const { type, token } = event.data || {}
        if (type === 'token-refreshed' && token) {
          // 同源标签页共享存储，广播到达前 token 通常已经写入。
          // 广播只触发本页状态同步，以当前存储为准，避免旧消息覆盖新 token 或复活已退出会话。
          const current = getToken()
          if (current) notifyTokenRefreshed(current)
        } else if (type === 'signed-out') {
          removeToken()
          notifySignedOut()
        }
      }
    } catch (e) {
      authChannel = null
    }
  }
  return authChannel
}

export function closeAuthSessionForTests() {
  if (authChannel) {
    try {
      authChannel.close()
    } catch {}
    authChannel = null
  }
  inFlightRefreshPromise = null
  bootstrapPromise = null
  signedOutListeners.clear()
  tokenRefreshedListeners.clear()
}

function broadcastAuthEvent(payload) {
  const channel = getAuthChannel()
  if (channel && typeof channel.postMessage === 'function') {
    try {
      channel.postMessage({ ...payload, timestamp: Date.now() })
    } catch (e) {
      // 忽略广播异常
    }
  }
}

// 跨标签页 localStorage lease 降级锁
async function acquireStorageLease() {
  const leaseId = `${Date.now()}_${Math.random().toString(36).slice(2, 8)}`
  const startTime = Date.now()

  while (Date.now() - startTime < LEASE_WAIT_TIMEOUT_MS) {
    let currentLease = null
    try {
      const raw = localStorage.getItem(LEASE_KEY)
      if (raw) currentLease = JSON.parse(raw)
    } catch {
      currentLease = null
    }

    const now = Date.now()
    if (!currentLease || !currentLease.expiresAt || currentLease.expiresAt < now) {
      const newLease = { id: leaseId, expiresAt: now + LEASE_TTL_MS }
      localStorage.setItem(LEASE_KEY, JSON.stringify(newLease))

      // 等待 25ms 确认没有竞态覆盖
      await new Promise((r) => setTimeout(r, 25))
      try {
        const verify = JSON.parse(localStorage.getItem(LEASE_KEY))
        if (verify && verify.id === leaseId) {
          return () => {
            try {
              const current = JSON.parse(localStorage.getItem(LEASE_KEY))
              if (current && current.id === leaseId) {
                localStorage.removeItem(LEASE_KEY)
              }
            } catch {
              localStorage.removeItem(LEASE_KEY)
            }
          }
        }
      } catch {
        // 重试
      }
    }

    await new Promise((r) => setTimeout(r, 50 + Math.random() * 50))
  }

  // 超时兜底释放锁返回
  return () => {
    try {
      localStorage.removeItem(LEASE_KEY)
    } catch {}
  }
}

// 带锁执行刷新
async function withRefreshLock(action) {
  if (typeof navigator !== 'undefined' && navigator.locks && typeof navigator.locks.request === 'function') {
    return navigator.locks.request(LOCK_NAME, action)
  }
  // 降级为 localStorage lease 锁
  const release = await acquireStorageLease()
  try {
    return await action()
  } finally {
    release()
  }
}

export function getAccessToken() {
  return getToken()
}

export function setAccessToken(token) {
  setToken(token)
  notifyTokenRefreshed(token)
}

export function clearAccessToken() {
  removeToken()
  notifySignedOut()
}

/**
 * 执行底层的 POST /api/auth/refresh 调用
 */
export async function executeRefreshTokenRequest() {
  try {
    const res = await refreshClient.post(REFRESH_URL)
    const data = res.data?.data || {}
    const newToken = data.token
    if (!newToken) {
      throw new Error('未获取到刷新后的 Access Token')
    }
    setToken(newToken)
    notifyTokenRefreshed(newToken)
    broadcastAuthEvent({ type: 'token-refreshed', token: newToken })
    return newToken
  } catch (error) {
    const status = error.response?.status
    if (status === 401) {
      removeToken()
      notifySignedOut()
      broadcastAuthEvent({ type: 'signed-out' })
    }
    throw error
  }
}

/**
 * 页内单飞 & 跨标签页协调的 Token 刷新
 * @param {object} options
 * @param {boolean} options.force - 是否强制刷新（忽略本地未过期状态）
 * @param {string} options.expectedOldToken - 请求发起时的旧 Token，若当前 Token 已被更新则直接返回
 */
export function ensureFreshToken(options = {}) {
  const { force = false, expectedOldToken = null } = options
  const currentToken = getToken()

  // 1. 如果调用方传了旧 Token，且本地 Token 已经不是旧 Token 且有效，说明其他请求已完成刷新
  if (expectedOldToken && currentToken && currentToken !== expectedOldToken && !isTokenExpired(currentToken)) {
    return Promise.resolve(currentToken)
  }

  // 2. 如果非强制刷新，且当前 Token 仍然有效，直接复用
  if (!force && currentToken && !isTokenExpired(currentToken)) {
    return Promise.resolve(currentToken)
  }

  // 3. 页内单飞：如果当前已有刷新 Promise 在进行，直接复用
  if (inFlightRefreshPromise) {
    return inFlightRefreshPromise
  }

  // 4. 发起跨标签页安全锁定的刷新
  inFlightRefreshPromise = withRefreshLock(async () => {
    // 拿到锁后再次检查：其他标签页可能已经刷新并写入存储
    const tokenAfterLock = getToken()
    if (expectedOldToken && tokenAfterLock && tokenAfterLock !== expectedOldToken && !isTokenExpired(tokenAfterLock)) {
      return tokenAfterLock
    }
    if (!force && tokenAfterLock && !isTokenExpired(tokenAfterLock)) {
      return tokenAfterLock
    }

    return await executeRefreshTokenRequest()
  }).finally(() => {
    inFlightRefreshPromise = null
  })

  return inFlightRefreshPromise
}

/**
 * 应用启动或路由初始化时的会话恢复
 */
export function bootstrapAuth() {
  if (bootstrapPromise) {
    return bootstrapPromise
  }

  const attempt = (async () => {
    getAuthChannel()
    const currentToken = getToken()

    // 存在有效的真实用户 Token，无需刷新
    if (hasRealAuthToken(currentToken)) {
      return currentToken
    }

    // 没有有效真实 Token，尝试通过 refresh cookie 恢复会话
    try {
      const refreshedToken = await ensureFreshToken({ force: true })
      if (hasRealAuthToken(refreshedToken)) {
        return refreshedToken
      }
      return null
    } catch (error) {
      const status = error.response?.status
      // 401 说明没有有效 refresh cookie，会话不可恢复
      if (status === 401) {
        removeToken()
        return null
      }
      // 临时异常保留存储并交给路由显示重试，不能继续把过期的真实会话降级为游客。
      throw error
    }
  })()

  bootstrapPromise = attempt
  attempt.then(() => {
    // 仅缓存成功的恢复结果；旧计时器不能清理更新的恢复请求。
    const timer = setTimeout(() => {
      if (bootstrapPromise === attempt) bootstrapPromise = null
    }, 1000)
    if (typeof timer.unref === 'function') timer.unref()
  }, () => {
    if (bootstrapPromise === attempt) bootstrapPromise = null
  })

  return attempt
}

/**
 * 单设备退出登录
 */
export async function logoutCurrentSession() {
  try {
    let token = getToken()
    // 若 Token 已过期，尝试用 refresh cookie 刷新一次以获取有效 token 传给网关吊销
    if (token && isTokenExpired(token)) {
      try {
        token = await ensureFreshToken({ force: true })
      } catch {
        // refresh 失败则尝试带现有 token 发送登出
      }
    }

    if (token) {
      await refreshClient.post(LOGOUT_URL, null, {
        headers: { Authorization: `Bearer ${token}` }
      }).catch(() => {})
    }
  } finally {
    clearAccessToken()
    broadcastAuthEvent({ type: 'signed-out' })
  }
}

/**
 * 全部设备退出登录
 */
export async function logoutAllSessions() {
  try {
    let token = getToken()
    if (token && isTokenExpired(token)) {
      try {
        token = await ensureFreshToken({ force: true })
      } catch {}
    }

    if (token) {
      await refreshClient.post(LOGOUT_ALL_URL, null, {
        headers: { Authorization: `Bearer ${token}` }
      }).catch(() => {})
    }
  } finally {
    clearAccessToken()
    broadcastAuthEvent({ type: 'signed-out' })
  }
}

/**
 * 原生 fetch 的认证封装（供图片上传、流式连接等使用）
 */
export async function authFetch(url, options = {}) {
  const { _authRetry = false, headers = {}, ...rest } = options

  let token = getToken()
  if (!token || isTokenExpired(token)) {
    try {
      token = await ensureFreshToken()
    } catch {
      token = getToken()
    }
  }

  const reqHeaders = new Headers(headers)
  if (token && !reqHeaders.has('Authorization')) {
    reqHeaders.set('Authorization', `Bearer ${token}`)
  }

  const fetchOptions = {
    ...rest,
    headers: reqHeaders,
    credentials: rest.credentials || 'include'
  }

  const response = await fetch(url, fetchOptions)

  // 遇到 401 且未重试过，尝试无感刷新重试一次
  if (response.status === 401 && !_authRetry) {
    try {
      const newToken = await ensureFreshToken({ force: true, expectedOldToken: token })
      const retryHeaders = new Headers(headers)
      retryHeaders.set('Authorization', `Bearer ${newToken}`)
      return await fetch(url, {
        ...rest,
        headers: retryHeaders,
        credentials: rest.credentials || 'include'
      })
    } catch (refreshErr) {
      return response
    }
  }

  return response
}
