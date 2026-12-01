const DEFAULT_TTL_MS = 24 * 60 * 60 * 1000
const INDETERMINATE_STATUSES = new Set([408, 425, 429])

const serializePayload = payload => JSON.stringify(payload ?? null)

const resolveStorage = options => {
  if ('storage' in options) return options.storage
  try {
    return globalThis.localStorage
  } catch {
    return null
  }
}

const sha256 = async value => {
  if (!globalThis.crypto?.subtle || !globalThis.TextEncoder) return null
  const bytes = new TextEncoder().encode(value)
  const digest = await globalThis.crypto.subtle.digest('SHA-256', bytes)
  return Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, '0')).join('')
}

const createRequestKey = prefix => {
  const uuid = globalThis.crypto?.randomUUID?.()
  if (uuid) return `${prefix}-${uuid}`
  return `${prefix}-${Date.now()}-${Math.random().toString(16).slice(2)}`
}

const readPendingRecord = (storage, storageKey, now, keepUntilResolved = false, requireReadable = false) => {
  try {
    const stored = JSON.parse(storage?.getItem(storageKey) || 'null')
    if (!stored?.requestKey || !stored?.payloadHash || (!keepUntilResolved && stored.expiresAt <= now)) {
      storage?.removeItem(storageKey)
      return null
    }
    if (keepUntilResolved && stored.expiresAt !== Number.MAX_SAFE_INTEGER) {
      stored.expiresAt = Number.MAX_SAFE_INTEGER
      try { storage?.setItem(storageKey, JSON.stringify(stored)) } catch { /* Preserve the original request even if storage cannot extend its lifetime. */ }
    }
    return stored
  } catch {
    if (requireReadable) {
      throw new PendingRequestUnavailableError('无法读取原请求记录，请允许本站使用浏览器存储后重试')
    }
    return null
  }
}

const errorStatuses = error => [error?.status, error?.code]
  .map(Number)
  .filter(status => Number.isInteger(status) && status >= 400)

export class PendingRequestConflictError extends Error {
  constructor(requestKey) {
    super('上次请求结果尚未确认，请先等待结果后再修改提交内容')
    this.name = 'PendingRequestConflictError'
    this.code = 'PENDING_REQUEST_CONFLICT'
    this.requestKey = requestKey
  }
}

export class PendingRequestUnavailableError extends Error {
  constructor(message) {
    super(message)
    this.name = 'PendingRequestUnavailableError'
    this.code = 'PENDING_REQUEST_UNAVAILABLE'
  }
}

export async function getOrCreatePendingRequest(storageKey, payload, options = {}) {
  const storage = resolveStorage(options)
  if (typeof storage?.getItem !== 'function' || typeof storage?.setItem !== 'function') {
    throw new PendingRequestUnavailableError('无法保存请求记录，请允许本站使用浏览器存储后重试')
  }
  const now = options.now?.() ?? Date.now()
  const payloadHash = await (options.hashPayload || sha256)(serializePayload(payload))
  if (!payloadHash) {
    throw new PendingRequestUnavailableError('当前环境不支持安全请求校验，请通过 HTTPS（本机开发可用 localhost）访问并使用支持 WebCrypto 的浏览器')
  }
  const stored = readPendingRecord(storage, storageKey, now, options.keepUntilResolved, true)

  if (payloadHash && stored?.payloadHash === payloadHash) {
    return stored.requestKey
  }
  if (stored) {
    throw new PendingRequestConflictError(stored.requestKey)
  }

  const requestKey = createRequestKey(options.prefix || 'request')
  try {
    const ttlMs = options.ttlMs ?? DEFAULT_TTL_MS
    storage.setItem(storageKey, JSON.stringify({
      requestKey,
      payloadHash,
      ...(options.persistPayload ? { payload } : {}),
      createdAt: now,
      expiresAt: options.keepUntilResolved ? Number.MAX_SAFE_INTEGER : now + ttlMs
    }))
    const saved = JSON.parse(storage.getItem(storageKey) || 'null')
    if (saved?.requestKey !== requestKey || saved?.payloadHash !== payloadHash) {
      throw new Error('Pending receipt was not persisted')
    }
  } catch {
    // 金融写操作不能在丢失原请求身份的降级模式下继续提交。
    throw new PendingRequestUnavailableError('无法保存请求记录，操作尚未提交。请允许本站存储并检查可用空间后重试')
  }
  return requestKey
}

export function getPendingRequest(storageKey, options = {}) {
  const now = options.now?.() ?? Date.now()
  const stored = readPendingRecord(resolveStorage(options), storageKey, now, options.keepUntilResolved)
  return stored ? { requestKey: stored.requestKey, expiresAt: stored.expiresAt,
    ...('payload' in stored ? { payload: stored.payload } : {}) } : null
}

export function clearPendingRequest(storageKey, requestKey, options = {}) {
  const storage = resolveStorage(options)
  try {
    const stored = JSON.parse(storage?.getItem(storageKey) || 'null')
    if (stored?.requestKey === requestKey) {
      storage.removeItem(storageKey)
    }
  } catch {
    // Storage cleanup must not turn a successful business request into a UI error.
  }
}

export function isMissingRequestResult(error) {
  if (error?.outcome === 'UNKNOWN') return false
  const statuses = errorStatuses(error)
  return statuses.includes(404)
    && !statuses.some(status => INDETERMINATE_STATUSES.has(status) || status >= 500)
}

export function isDefinitiveRequestFailure(error) {
  if (error?.outcome === 'UNKNOWN') return false
  const statuses = errorStatuses(error)
  return statuses.some(status => status >= 400 && status < 500)
    && !statuses.some(status => INDETERMINATE_STATUSES.has(status) || status >= 500)
}
