export const afterSaleLabels = { REQUESTED: '待商家审核', WITHDRAWN: '已撤销', REJECTED: '商家已拒绝', ARBITRATING: '待平台仲裁',
  CLOSED_NO_REFUND: '平台已驳回', REFUND_PENDING: '等待退款', REFUND_PROCESSING: '退款处理中', REFUNDED: '退款已到账', RESOURCE_COMPLETED: '零实付商品已处理' }
export const afterSaleActionLabels = { WITHDRAW: '撤销申请', ARBITRATE: '申请平台仲裁', APPROVE: '批准方案', REJECT: '拒绝方案', CLAIM: '认领处理', RELEASE: '释放认领', TAKEOVER: '接管处理' }
export const handlingActions = ['CLAIM', 'RELEASE', 'TAKEOVER']
export const afterSaleTime = value => value ? new Date(value).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false }) : '待确定'
export const afterSaleSupportUrl = value => /^(https:\/\/|tel:\+?[0-9-]{3,30}$)/.test(value || '') ? value : null
export const afterSaleEffectLabel = kind => kind.startsWith('STOCK_') ? '库存恢复' : ({ FREEZE: '结算冻结', PAYMENT_SOURCE: '原支付核对', REFUND: '退款执行', BASELINE: '结算基线', MERCHANT_ADJUSTMENT: '账务调整', POINT_AWARD: '积分发放', POINT_REVERSE: '积分回退', COUPON_RETURN: '优惠券退回' })[kind] || '资源核查'
export const afterSaleReasonLabels = { WRONG_ORDER: '下错订单', WRONG_ADDRESS: '地址错误', WAIT_TOO_LONG: '等待过久', MISSING_ITEMS: '少送漏送',
  SPILLED: '商品洒漏', QUALITY: '质量问题', NOT_AS_DESCRIBED: '与描述不符', OTHER: '其他', MERCHANT_REJECT: '商家拒单，退回剩余商品及费用' }
export function afterSaleActions(role, sale, overview) {
  if (!overview?.enabled || !sale) return []
  if (Array.isArray(sale.allowedActions)) {
    const permitted = role === 'USER' ? ['WITHDRAW', 'ARBITRATE'] : role === 'MERCHANT' ? ['APPROVE', 'REJECT'] : role === 'ADMIN' ? ['APPROVE', 'REJECT', ...handlingActions] : []
    return sale.allowedActions.filter(action => permitted.includes(action))
  }
  if (sale.handling) return []
  const active = String(overview.activeAfterSaleId) === String(sale.id)
  if (role === 'USER') {
    if (active && ['REQUESTED', 'ARBITRATING'].includes(sale.status)) return ['WITHDRAW']
    if (sale.status === 'REJECTED' && !overview.activeAfterSaleId && overview.canApply) return ['ARBITRATE']
  }
  if (active && ((role === 'MERCHANT' && sale.status === 'REQUESTED') || (role === 'ADMIN' && sale.status === 'ARBITRATING'))) return ['APPROVE', 'REJECT']
  return []
}
export function afterSaleDraft(overview, form, requestNo) {
  const items = overview.items.filter(item => Number(form.quantities[item.orderItemId]) > 0).map(item => {
    const quantity = Number(form.quantities[item.orderItemId])
    if (!Number.isInteger(quantity) || quantity > item.remainingQuantity) throw new Error('退款商品数量已变化，请刷新')
    return { orderItemId: item.orderItemId, quantity }
  })
  if (!items.length && !(Number(form.packagingRefund) > 0 || Number(form.deliveryRefund) > 0)) throw new Error('请选择商品数量或待退费用')
  if (!overview.allowedReasons.includes(form.reasonCode)) throw new Error('请选择退款原因')
  if (form.reasonCode === 'OTHER' && !form.reasonDetails.trim()) throw new Error('选择其他原因时请填写说明')
  return { requestNo, expectedVersion: overview.version, expectedFulfillmentVersion: overview.fulfillmentVersion, items,
    packagingRefund: form.packagingRefund, deliveryRefund: form.deliveryRefund, reasonCode: form.reasonCode,
    reasonDetails: form.reasonDetails.trim() || null, evidenceFileIds: [...form.evidenceFileIds], previewDigest: null }
}
export const isDefiniteAfterSaleFailure = error => (error.code ?? error.status) >= 400 && (error.code ?? error.status) < 500 && error.outcome !== 'UNKNOWN'
