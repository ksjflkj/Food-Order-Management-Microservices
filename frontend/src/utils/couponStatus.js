const DISPLAY_AVAILABLE = 'AVAILABLE'
const DISPLAY_EXPIRED = 'EXPIRED'
const DISPLAY_USED = 'USED'
const DISPLAY_NOT_STARTED = 'NOT_STARTED'
const DISPLAY_DISABLED = 'DISABLED'

function normalizeStatus(status) {
  return String(status || '').trim().toUpperCase()
}

function toDate(value) {
  if (!value) return null
  if (value instanceof Date) {
    return Number.isNaN(value.getTime()) ? null : value
  }
  const normalized = typeof value === 'string' ? value.replace(' ', 'T') : value
  const date = new Date(normalized)
  return Number.isNaN(date.getTime()) ? null : date
}

function resolveNow(now) {
  return toDate(now) || new Date()
}

export function getCouponDisplayStatus(coupon, options = {}) {
  if (!coupon) return DISPLAY_EXPIRED

  const userStatus = normalizeStatus(coupon.status)
  if (userStatus === DISPLAY_USED) return DISPLAY_USED
  if (userStatus === DISPLAY_EXPIRED) return DISPLAY_EXPIRED

  const now = resolveNow(options.now)
  const startTime = toDate(coupon.startTime)
  if (startTime && now < startTime) return DISPLAY_NOT_STARTED

  const endTime = toDate(coupon.endTime)
  if (endTime && now > endTime) return DISPLAY_EXPIRED

  const runtimeStatus = normalizeStatus(coupon.runtimeStatus)
  if (runtimeStatus === 'ENDED') return DISPLAY_EXPIRED
  if (runtimeStatus === DISPLAY_NOT_STARTED) return DISPLAY_NOT_STARTED
  if (runtimeStatus === DISPLAY_DISABLED) return DISPLAY_DISABLED
  if (runtimeStatus && runtimeStatus === 'RUNNING') {
    return !userStatus || userStatus === 'UNUSED' || userStatus === 'ACTIVE'
      ? DISPLAY_AVAILABLE
      : DISPLAY_DISABLED
  }
  if (runtimeStatus) return DISPLAY_DISABLED

  if (!userStatus || userStatus === 'UNUSED' || userStatus === 'ACTIVE') {
    return DISPLAY_AVAILABLE
  }

  return DISPLAY_DISABLED
}

export function getCouponCardClass(coupon, options = {}) {
  const displayStatus = getCouponDisplayStatus(coupon, options)
  return displayStatus === DISPLAY_AVAILABLE ? 'UNUSED' : displayStatus
}

export function isCouponUsable(coupon, options = {}) {
  if (getCouponDisplayStatus(coupon, options) !== DISPLAY_AVAILABLE) {
    return false
  }
  const couponMerchantId = coupon.merchantId == null ? null : String(coupon.merchantId)
  const orderMerchantId = options.merchantId == null ? null : String(options.merchantId)
  if (couponMerchantId && couponMerchantId !== orderMerchantId) {
    return false
  }
  const orderAmount = Number(options.orderAmount ?? 0)
  return orderAmount >= Number(coupon.minAmount || 0)
}
