const WEEK_MS = 7 * 24 * 60 * 60 * 1000

function validId(value) {
  return typeof value === 'number' ? Number.isSafeInteger(value) && value > 0
    : typeof value === 'string' && /^[1-9]\d*$/.test(value)
}

export function normalizePopularDishRanking(data) {
  const start = Date.parse(data?.windowStart)
  const end = Date.parse(data?.windowEnd)
  if (!Number.isFinite(start) || !Number.isFinite(end) || end - start !== WEEK_MS
    || !Array.isArray(data?.items) || data.items.length > 8) throw new Error('Invalid ranking')
  const seen = new Set()
  for (const item of data.items) {
    if (!item || !validId(item.dishId) || !validId(item.merchantId)
      || typeof item.dishName !== 'string' || !item.dishName.trim()
      || typeof item.shopName !== 'string' || !item.shopName.trim()
      || !Number.isSafeInteger(item.salesQuantity) || item.salesQuantity < 1
      || item.price === null || item.price === undefined || item.price === ''
      || !['number', 'string'].includes(typeof item.price)
      || typeof item.price === 'string' && !/^\d+(?:\.\d+)?$/.test(item.price)
      || !Number.isFinite(Number(item.price)) || Number(item.price) < 0
      || typeof item.hasSpecs !== 'boolean') throw new Error('Invalid ranking item')
    const id = `${item.merchantId}:${item.dishId}`
    if (seen.has(id)) throw new Error('Duplicate ranking item')
    seen.add(id)
  }
  return { windowStart: data.windowStart, windowEnd: data.windowEnd, items: data.items }
}

export function popularDishShopLink(item) {
  return `/app/merchant/${encodeURIComponent(String(item.merchantId))}`
}

export function popularDishPrice(value) {
  return Number(value).toFixed(2)
}

export function rankingUpdatedLabel(value) {
  return new Date(value).toLocaleString('zh-CN', {
    timeZone: 'Asia/Shanghai', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false
  })
}
