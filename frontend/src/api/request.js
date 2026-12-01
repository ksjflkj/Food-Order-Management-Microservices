import axios from 'axios'
import { ElMessageBox } from 'element-plus'
import { getToken } from '@/utils/auth'
import { clearAccessToken, ensureFreshToken } from '@/utils/authSession'
import { useUserStore } from '@/stores/user'

// API 文件已统一使用 /api 前缀；开发环境由 Vite 代理到微服务网关 9000。
const baseURL = ''

const LOGIN_PATH = '/auth/login'

const PUBLIC_AUTH_PATHS = [
  '/api/auth/login',
  '/api/auth/guest',
  '/api/auth/send-code',
  '/api/auth/register',
  '/api/auth/captcha/image',
  '/api/auth/reset-send-code',
  '/api/auth/reset-password',
  '/api/auth/refresh',
  '/api/auth/ping'
]

export const isPublicOrAuthPath = (config = {}) => {
  if (config.skipAuth) return true
  const url = config.url || ''
  return PUBLIC_AUTH_PATHS.some(path => url.startsWith(path))
}

const service = axios.create({
  baseURL,
  timeout: 10000,
  withCredentials: true
})

const pendingRequests = new Map()
const pendingRequestConfigs = new WeakMap()

const generateRequestKey = (config) => {
  const { method, url, params, data } = config
  return [
    method?.toLowerCase(),
    url,
    typeof params === 'object' ? JSON.stringify(params) : params,
    typeof data === 'object' ? JSON.stringify(data) : data
  ].join('&')
}

const addPendingRequest = (config) => {
  const isGet = (config.method || '').toLowerCase() === 'get'
  const shouldDeduplicate = config.cancelDuplicate ?? isGet

  if (!shouldDeduplicate) return

  const requestKey = generateRequestKey(config)
  const previous = pendingRequests.get(requestKey)
  if (previous) {
    previous.controller.abort('DUPLICATE_REQUEST_CANCELLED')
    previous.cleanup()
  }

  const controller = new AbortController()
  const sourceSignal = config.signal
  const forwardAbort = () => controller.abort(sourceSignal.reason)
  if (sourceSignal?.aborted) forwardAbort()
  else sourceSignal?.addEventListener('abort', forwardAbort, { once: true })

  const pending = {
    requestKey,
    controller,
    sourceSignal,
    cleanup: () => sourceSignal?.removeEventListener('abort', forwardAbort)
  }
  config.signal = controller.signal
  pendingRequestConfigs.set(config, pending)
  pendingRequests.set(requestKey, pending)
}

const removePendingRequest = (config) => {
  const pending = config && pendingRequestConfigs.get(config)
  if (!pending) return
  // 旧请求的取消/完成回调不能删除同 key 的新请求。
  if (pendingRequests.get(pending.requestKey) === pending) {
    pendingRequests.delete(pending.requestKey)
  }
  pending.cleanup()
  pendingRequestConfigs.delete(config)
  return pending
}

export const clearPendingRequests = () => {
  for (const pending of pendingRequests.values()) {
    pending.controller.abort('ROUTE_CHANGE_CANCELLED')
    pending.cleanup()
  }
  pendingRequests.clear()
}

const createRequestError = (message, status, code, outcome) => {
  const requestError = new Error(message)
  requestError.status = status
  requestError.code = code
  requestError.outcome = outcome
  return requestError
}

service.interceptors.request.use(
  config => {
    addPendingRequest(config)
    if (!isPublicOrAuthPath(config)) {
      const token = getToken()
      if (token) {
        config.headers.Authorization = `Bearer ${token}`
      }
    } else if (config.headers?.Authorization) {
      delete config.headers.Authorization
    }
    return config
  },
  error => Promise.reject(error)
)

service.interceptors.response.use(
  response => {
    removePendingRequest(response.config)
    const res = response.data
    // 后端统一返回 { code, message, data }，code !== 200 视为业务失败
    if (res && typeof res === 'object' && 'code' in res && (res.code !== 200 || res.outcome === 'UNKNOWN')) {
      return Promise.reject(createRequestError(res.message || '操作失败', response.status,
        res.code === 200 ? 503 : res.code, res.outcome))
    }
    return res
  },
  async error => {
    const pendingRequest = removePendingRequest(error.config)

    if (axios.isCancel(error)) {
      return Promise.reject(error)
    }

    const status = error.response?.status
    const code = error.response?.data?.code
    const outcome = error.response?.data?.outcome
    const message = error.response?.data?.message || error.message || '请求失败'
    const originalConfig = error.config

    const safeUserStoreLogout = () => {
      try {
        const userStore = useUserStore()
        userStore?.logout?.()
      } catch {
        // Pinia not active in test or detached context
      }
    }

    // 账号被禁用：403 + 含"禁用"关键词 → 弹窗提示后强制退出
    if (status === 403 && message.includes('禁用')) {
      try {
        await ElMessageBox.alert(
          message,
          '账号已禁用',
          {
            type: 'error',
            confirmButtonText: '知道了',
            showClose: false
          }
        )
      } finally {
        clearAccessToken()
        safeUserStoreLogout()
        window.location.href = LOGIN_PATH
      }
      return Promise.reject(createRequestError(message, status, code))
    }

    // 401 凭据失效：对受保护接口执行一次透明无感刷新并重放原请求
    if (status === 401) {
      const isPublic = !originalConfig || isPublicOrAuthPath(originalConfig)
      const isRetried = originalConfig?._authRetry

      // 已经是重试请求，或本身是认证公开接口（如登录、刷新自身失败），直接触发登出
      if (isPublic || isRetried) {
        clearAccessToken()
        safeUserStoreLogout()
        if (window.location.pathname !== LOGIN_PATH) {
          const redirect = window.location.pathname + window.location.search
          window.location.href = `${LOGIN_PATH}?redirect=${encodeURIComponent(redirect)}`
        }
        return Promise.reject(createRequestError(message, status, code))
      }

      originalConfig._authRetry = true
      const authHeader = originalConfig.headers?.Authorization || ''
      const oldToken = authHeader.replace(/^Bearer\s+/i, '').trim() || getToken()

      try {
        // 服务端已拒绝旧 Token，不能仅凭本地 exp 未过期就复用；并发刷新仍由 expectedOldToken 合并。
        const newToken = await ensureFreshToken({
          force: true,
          expectedOldToken: oldToken
        })

        if (!newToken) {
          throw createRequestError('会话已失效，请重新登录', 401, 401)
        }

        originalConfig.headers = originalConfig.headers || {}
        originalConfig.headers.Authorization = `Bearer ${newToken}`
        // 原请求已释放信号监听；重放要重新绑定调用方信号，保留刷新期间的取消。
        if (pendingRequest) originalConfig.signal = pendingRequest.sourceSignal
        return service(originalConfig)
      } catch (refreshError) {
        // 只有明确的刷新凭据失效才登出；503、429、超时等交给页面提示，保留会话供稍后重试。
        const refreshStatus = refreshError.response?.status ?? refreshError.status
        if (refreshStatus === 401) {
          clearAccessToken()
          safeUserStoreLogout()
          if (window.location.pathname !== LOGIN_PATH) {
            const redirect = window.location.pathname + window.location.search
            window.location.href = `${LOGIN_PATH}?redirect=${encodeURIComponent(redirect)}`
          }
        }
        return Promise.reject(refreshError)
      }
    }

    // 503 / 429 等错误保持会话，仅输出并抛出业务错误
    console.error('请求错误:', error)
    return Promise.reject(createRequestError(message, status, code, outcome))
  }
)

export default service

