export function usesQuotedCheckout(enabled, merchantIds, merchantId) {
  return enabled === 'true' && merchantId != null && String(merchantIds || '').split(',')
    .map(id => id.trim()).filter(id => /^[1-9]\d*$/.test(id)).includes(String(merchantId))
}

export const quoteContext = (cart, addressId, couponId, fulfillmentMode = 'DELIVERY', contact = null) => JSON.stringify({
  addressId, couponId: couponId || null, fulfillmentMode, contact,
  items: cart.map(item => [item.id, item.merchantId, item.dishId, item.skuId, item.quantity, item.dishTags, item.specKey, item.price])
    .sort((a, b) => Number(a[0]) - Number(b[0]))
})

export function canConfirmQuote(quote, context, currentContext, now = Date.now()) {
  const deadline = Date.parse(quote?.expiresAt)
  return quote?.canCreate === true && (quote?.fulfillmentMode === 'DELIVERY' || quote?.fulfillmentMode === 'PICKUP' && quote.addressId == null)
    && /^Q[a-f0-9]{32}$/.test(quote?.quoteNo || '')
    && Number.isFinite(deadline) && deadline > now && context === currentContext
}

export function buildQuotedOrderPayload(quote, address, context, currentContext, now = Date.now()) {
  if (!canConfirmQuote(quote, context, currentContext, now)
      || quote.fulfillmentMode === 'DELIVERY' && String(quote.addressId) !== String(address?.id)) {
    throw new Error('报价已失效或地址已变化，请重新获取报价并确认')
  }
  if (quote.fulfillmentMode === 'PICKUP' && (!address?.contactName?.trim() || address.contactName.length > 50 || !/^1[3-9]\d{9}$/.test(address.contactPhone || ''))) {
    throw new Error('自提订单需填写联系人及有效手机号')
  }
  return {
    fulfillmentMode: quote.fulfillmentMode, quoteNo: quote.quoteNo,
    addressId: quote.addressId, couponId: quote.couponId || null,
    contactName: address.contactName, contactPhone: address.contactPhone,
    remark: '用户提交订单'
  }
}

// 三端共用服务端金额；缺失字段显示未知，不能把不完整费用当作零费用。
export function moneyText(value) {
  if (value === null || value === undefined || value === '') return '¥--'
  const amount = Number(value)
  return Number.isFinite(amount) ? `¥${amount.toFixed(2)}` : '¥--'
}
