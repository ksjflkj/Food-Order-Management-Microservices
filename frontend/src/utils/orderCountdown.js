export const PAYMENT_TIMEOUT_MINUTES = 30

const PAYMENT_TIMEOUT_MS = PAYMENT_TIMEOUT_MINUTES * 60 * 1000
const MAX_CREATE_TIME_DRIFT_MS = 60 * 60 * 1000

export function parseOrderNoTimestamp(orderNo) {
  const match = /^ORD(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})/.exec(orderNo || '')
  if (!match) return NaN

  const [, year, month, day, hour, minute, second] = match
  return new Date(
    Number(year),
    Number(month) - 1,
    Number(day),
    Number(hour),
    Number(minute),
    Number(second)
  ).getTime()
}

export function parseLocalDateTime(value) {
  if (!value) return NaN
  const normalized = String(value).replace(' ', 'T')
  const timestamp = new Date(normalized).getTime()
  return Number.isNaN(timestamp) ? NaN : timestamp
}

export function getOrderCreateTimestamp(order = {}) {
  const createTimestamp = parseLocalDateTime(order.createTime)
  const orderNoTimestamp = parseOrderNoTimestamp(order.orderNo)

  if (Number.isNaN(createTimestamp)) {
    return orderNoTimestamp
  }
  if (!Number.isNaN(orderNoTimestamp)
      && Math.abs(orderNoTimestamp - createTimestamp) > MAX_CREATE_TIME_DRIFT_MS) {
    return orderNoTimestamp
  }
  return createTimestamp
}

export function getOrderDeadlineTimestamp(order = {}) {
  const hasExplicitDeadline = order.expireTime !== undefined
    && order.expireTime !== null
    && String(order.expireTime).trim() !== ''

  if (hasExplicitDeadline) {
    return parseLocalDateTime(order.expireTime)
  }

  const createTimestamp = getOrderCreateTimestamp(order)
  return Number.isNaN(createTimestamp) ? NaN : createTimestamp + PAYMENT_TIMEOUT_MS
}

export function getOrderPaymentState(order = {}) {
  const now = Number.isFinite(order.now) ? order.now : Date.now()
  const deadlineTimestamp = getOrderDeadlineTimestamp(order)
  if (Number.isNaN(deadlineTimestamp)) {
    return {
      deadline: null,
      remainingMs: 0,
      countdown: '',
      payable: false,
      expired: false
    }
  }

  const remainingMs = Math.max(0, deadlineTimestamp - now)
  const remainingSeconds = Math.ceil(remainingMs / 1000)
  const min = Math.floor(remainingSeconds / 60)
  const sec = remainingSeconds % 60
  const pricingReady = order.pricingVersion !== 2 || (order.pricingFinalized !== false && Boolean(order.charges))

  return {
    deadline: deadlineTimestamp,
    remainingMs,
    countdown: `${min.toString().padStart(2, '0')}:${sec.toString().padStart(2, '0')}`,
    payable: remainingMs > 0 && pricingReady,
    expired: remainingMs === 0
  }
}

export function formatOrderCountdown(order = {}) {
  return getOrderPaymentState(order).countdown
}
