export const ORDER_REFRESH_EVENT = 'foodorder:order-refresh'

const normalizeId = (value) => {
  if (value === null || value === undefined || value === '') return null
  return String(value)
}

export const isOrderNotification = (notification) => {
  return notification?.bizType === 'ORDER'
}

export const emitOrderRefresh = (notification, target = window) => {
  if (!isOrderNotification(notification) || !target?.dispatchEvent) return false
  target.dispatchEvent(new CustomEvent(ORDER_REFRESH_EVENT, { detail: notification }))
  return true
}

export const shouldRefreshForOrder = (notification, orderId) => {
  if (!isOrderNotification(notification)) return false
  const currentOrderId = normalizeId(orderId)
  if (currentOrderId === null) return true
  const changedOrderId = normalizeId(notification.bizId)
  return changedOrderId === null || changedOrderId === currentOrderId
}

export const subscribeOrderRefresh = (refresh, options = {}) => {
  const target = options.target || window
  if (typeof refresh !== 'function' || !target?.addEventListener) {
    return () => {}
  }

  const handler = (event) => {
    if (shouldRefreshForOrder(event.detail, options.orderId)) {
      refresh(event.detail)
    }
  }

  target.addEventListener(ORDER_REFRESH_EVENT, handler)
  return () => target.removeEventListener(ORDER_REFRESH_EVENT, handler)
}
