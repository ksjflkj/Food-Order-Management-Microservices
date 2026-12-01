import request from './request'

const root = (role, id) => `${role === 'USER' ? '/api/order' : role === 'MERCHANT' ? '/api/merchant/order' : '/api/admin/order'}/${id}/after-sales`
export const getAfterSaleOverview = (role, id) => request({ url: `${root(role, id)}/overview`, method: 'get' })
export const getAfterSaleHistory = (role, id, current = 1, focusAfterSaleId) => request({ url: root(role, id), method: 'get', params: { current, size: 10, focusAfterSaleId } })
export const previewAfterSale = (id, data) => request({ url: `${root('USER', id)}/preview`, method: 'post', data })
export const applyAfterSale = (id, data) => request({ url: root('USER', id), method: 'post', data })
export const executeAfterSale = (role, id, saleId, action, data) => request({ url: `${root(role, id)}/${saleId}/${action.toLowerCase()}`, method: 'post', data })
export const getAfterSaleRequest = (role, id, requestNo) => request({ url: `${root(role, id)}/requests/${requestNo}`, method: 'get' })
export const getAfterSaleWorkbench = (role, params) => request({ url: `${role === 'MERCHANT' ? '/api/merchant/order' : '/api/admin/order'}/after-sales/workbench`, method: 'get', params })
export const executeAfterSaleHandling = (id, saleId, action, data) => request({ url: `${root('ADMIN', id)}/${saleId}/handling/${action.toLowerCase()}`, method: 'post', data })
export const getAfterSaleHandlingRequest = (id, requestNo) => request({ url: `${root('ADMIN', id)}/handling/requests/${requestNo}`, method: 'get' })
export const getEvidenceDrafts = id => request({ url: `${root('USER', id)}/evidence`, method: 'get' })
export const uploadEvidence = (id, file, requestNo) => {
  const data = new FormData(); data.append('orderId', id); data.append('file', file)
  return request({ url: '/api/upload/evidence', method: 'post', data, headers: { 'Idempotency-Key': requestNo } })
}
export const readEvidence = id => request({ url: `/api/upload/evidence/${id}`, method: 'get', responseType: 'blob', cancelDuplicate: false })
export const deleteEvidence = id => request({ url: `/api/upload/evidence/${id}`, method: 'delete' })
export const getAfterSaleEffects = (id, current = 1) => request({ url: `${root('ADMIN', id)}/effects`, method: 'get', params: { current, size: 10 } })
export const resumeAfterSaleEffect = (id, effectId, data) => request({ url: `${root('ADMIN', id)}/effects/${effectId}/resume`, method: 'post', data })
export const getRefundProtocols = (id, current = 1) => request({ url: `/api/payments/admin/orders/${id}/refunds-v2`, method: 'get', params: { current, size: 10 } })
export const getRefundBudgetCheck = id => request({ url: `/api/payments/admin/orders/${id}/refunds-v2/budget-check`, method: 'get' })
export const resumeRefundProtocol = (id, refundId, data) => request({ url: `/api/payments/admin/orders/${id}/refunds-v2/${refundId}/resume`, method: 'post', data })
const settlementRoot = (role, id) => `${role === 'ADMIN' ? '/api/admin/merchant' : '/api/merchant'}/settlement/after-sales/orders/${id}`
export const getAfterSaleSettlementCheck = (role, id, merchantId) => request({ url: settlementRoot(role, id), method: 'get', params: { merchantId } })
export const getAfterSaleSettlementAdjustments = (role, id, merchantId, current = 1) => request({ url: `${settlementRoot(role, id)}/adjustments`, method: 'get', params: { merchantId, current, size: 10 } })
export const getRefundReconciliation = (id, current = 1) => request({ url: `/api/payments/admin/orders/${id}/refunds-v2/reconciliation`, method: 'get', params: { current, size: 10 } })
export const reconcileRefunds = id => request({ url: `/api/payments/admin/orders/${id}/refunds-v2/reconciliation`, method: 'post' })
