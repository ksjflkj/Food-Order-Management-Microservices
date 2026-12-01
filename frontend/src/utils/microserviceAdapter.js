export function normalizePageData(data, query = {}) {
  const current = Number(query.current) > 0 ? Number(query.current) : 1
  const size = Number(query.size) > 0 ? Number(query.size) : 10
  const status = query.status || ''

  if (Array.isArray(data)) {
    const filtered = status === 'AFTER_SALES'
      ? data.filter(item => ['PENDING', 'ARBITRATING', 'PROCESSING'].includes(item.refundStatus))
      : status === 'REFUNDED'
        ? data.filter(item => item.refundStatus === 'REFUNDED')
      : status ? data.filter(item => item.status === status) : data
    const start = (current - 1) * size
    return {
      records: filtered.slice(start, start + size),
      total: filtered.length
    }
  }

  const records = Array.isArray(data?.records) ? data.records : []
  return {
    records,
    total: Number(data?.total ?? records.length)
  }
}

export function extractRecords(data) {
  if (Array.isArray(data)) return data
  if (Array.isArray(data?.records)) return data.records
  return []
}

export function displayMerchantName(item = {}) {
  return item.shopName || item.merchantName || (item.merchantId ? `商家#${item.merchantId}` : '未知商家')
}

export function groupCartItemsByMerchant(items = []) {
  const groups = {}

  items.forEach(item => {
    const merchantId = item.merchantId
    if (!groups[merchantId]) {
      groups[merchantId] = {
        merchantId,
        shopName: displayMerchantName(item),
        items: [],
        subtotal: '0.00'
      }
    }
    groups[merchantId].items.push(item)
  })

  Object.values(groups).forEach(group => {
    group.subtotal = group.items
      .reduce((sum, item) => sum + Number(item.price) * item.quantity, 0)
      .toFixed(2)
  })

  return Object.values(groups)
}

export function buildFullAddress(address = {}) {
  return [
    address.province,
    address.city,
    address.district,
    address.detailAddress
  ]
    .filter(Boolean)
    .join('')
}

export function buildDeliverySnapshot(address, remark = '') {
  if (!address) {
    throw new Error('请选择收货地址')
  }

  return {
    addressId: address.id,
    contactName: address.contactName || '',
    contactPhone: address.contactPhone || '',
    deliveryAddress: buildFullAddress(address),
    remark
  }
}

export function buildOrderCreatePayload(address, remark = '用户提交订单', couponId = null) {
  return {
    ...buildDeliverySnapshot(address, remark),
    couponId
  }
}
