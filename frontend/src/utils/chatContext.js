function parsePositiveRouteId(value) {
  const raw = Array.isArray(value) ? value[0] : value
  const id = Number(raw)
  return Number.isInteger(id) && id > 0 ? id : null
}

export function resolveChatPageContext(route) {
  const context = {
    orderId: null,
    merchantId: null
  }

  if (!route) return context

  if (route.name === 'app-order-detail' && route.params?.id) {
    context.orderId = parsePositiveRouteId(route.params.id)
  }

  if (route.name === 'app-merchant-detail' && route.params?.id) {
    context.merchantId = parsePositiveRouteId(route.params.id)
  }

  return context
}

export function isSafeAssistantNavigation(path, role = 'USER') {
  if (typeof path !== 'string') return false
  if (role === 'MERCHANT') {
    return /^\/merchant\/orders(?:\/[1-9]\d*(?:\?afterSaleId=[1-9]\d*)?)?$/.test(path)
      || [
        '/merchant/statistics',
        '/merchant/dish',
        '/merchant/reviews',
        '/merchant/marketing',
        '/merchant/shop',
        '/merchant/settlement',
        '/merchant/after-sales',
      ].includes(path)
  }
  if (role === 'ADMIN') {
    return /^\/admin\/orders(?:\/[1-9]\d*(?:\?afterSaleId=[1-9]\d*)?)?$/.test(path)
      || [
        '/admin/home',
        '/admin/merchant',
        '/admin/settlement',
        '/admin/reviews',
        '/admin/seckill-review',
        '/admin/points',
        '/admin/after-sales',
      ].includes(path)
  }
  return /^\/app\/(merchant|orders)\/[1-9]\d*$/.test(path) || path === '/app/cart'
}

export function isSafeNotificationNavigation(path, role = 'USER') {
  if (typeof path !== 'string') return false
  if (role !== 'ADMIN' && /^\/app\/messages(?:\/[1-9]\d*)?$/.test(path)) return true
  if (role === 'MERCHANT' && /^\/merchant\/messages(?:\/[1-9]\d*)?$/.test(path)) return true
  if (role === 'ADMIN') {
    return /^\/admin\/orders(?:\/[1-9]\d*)?$/.test(path)
      || [
        '/admin/home',
        '/admin/merchant',
        '/admin/settlement',
        '/admin/reviews',
        '/admin/seckill-review',
        '/admin/coupon',
        '/admin/points',
      ].includes(path)
  }
  if (role === 'MERCHANT') {
    return /^\/merchant\/orders(?:\/[1-9]\d*)?$/.test(path)
      || [
        '/merchant/settlement',
        '/merchant/seckill',
        '/merchant/marketing',
      ].includes(path)
  }
  return /^\/app\/orders(?:\/[1-9]\d*)?$/.test(path)
    || [
      '/app/merchant-apply',
      '/app/seckill',
      '/app/coupon/my',
      '/app/points',
    ].includes(path)
}
