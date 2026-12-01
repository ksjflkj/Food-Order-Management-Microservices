import request from './request'

const periodRoot = admin => admin ? '/api/admin/merchant/settlement' : '/api/merchant/settlement'
export const getSettlementItems = (params, admin = false) => request({ url: `${periodRoot(admin)}/items`, method: 'get', params })
export const getSettlementStatements = (params, admin = false) => request({ url: `${periodRoot(admin)}/statements`, method: 'get', params })
export const getSettlementStatement = (id, params, admin = false) => request({ url: `${periodRoot(admin)}/statements/${id}`, method: 'get', params })
export const generateSettlementStatement = data => request({ url: `${periodRoot(true)}/statements`, method: 'post', data })

export function getMerchantSettlementAccount(merchantId) {
  return request({
    url: '/api/merchant/settlement/account',
    method: 'get',
    params: { merchantId }
  })
}

export function getMerchantSettlementRecords(params) {
  return request({
    url: '/api/merchant/settlement/records',
    method: 'get',
    params
  })
}

export function getMerchantWithdraws(params) {
  return request({
    url: '/api/merchant/settlement/withdraws',
    method: 'get',
    params
  })
}

export function applyMerchantWithdraw(data, idempotencyKey) {
  return request({
    url: '/api/merchant/settlement/withdraw',
    method: 'post',
    data,
    headers: { 'Idempotency-Key': idempotencyKey }
  })
}

export function getAdminMerchantWithdraws(params) {
  return request({
    url: '/api/admin/merchant/settlement/withdraws',
    method: 'get',
    params
  })
}

export function getAdminSettlementSummary() {
  return request({
    url: '/api/admin/merchant/settlement/summary',
    method: 'get'
  })
}

export function approveMerchantWithdraw(id, review = {}) {
  return request({
    url: '/api/admin/merchant/settlement/withdraw/approve',
    method: 'post',
    data: { id, ...review }
  })
}

export function rejectMerchantWithdraw(id, rejectReason, review = {}) {
  return request({
    url: '/api/admin/merchant/settlement/withdraw/reject',
    method: 'post',
    data: { id, rejectReason, ...review }
  })
}

export function getWithdrawAction(id, requestNo) {
  return request({ url: `/api/admin/merchant/settlement/withdraws/${id}/actions/${encodeURIComponent(requestNo)}`, method: 'get' })
}

const payoutRoot = id => `/api/admin/merchant/settlement/withdraws/${id}/payout`
export const getMerchantPayout = id => request({ url: payoutRoot(id), method: 'get' })
export const actMerchantPayout = (id, action, data) => request({ url: `${payoutRoot(id)}/${action}`, method: 'post', data })
export const getPayoutRecipient = (id, data) => request({ url: `${payoutRoot(id)}/recipient`, method: 'post', data })
export const registerPayoutEvidence = (id, data) => request({ url: `${payoutRoot(id)}/evidence`, method: 'post', data })
export const verifyPayoutEvidence = (id, evidenceId, data) => request({ url: `${payoutRoot(id)}/evidence/${evidenceId}/verify`, method: 'post', data })

const reconciliationRoot = id => `/api/admin/merchant/settlement/withdraws/${id}/reconciliation`
export const getWithdrawReconciliation = id => request({ url: reconciliationRoot(id), method: 'get' })
export const actWithdrawReconciliation = (id, action, data) => request({ url: `${reconciliationRoot(id)}/${action}`, method: 'post', data })
export const getReconciliationRecipient = (id, data) => request({ url: `${reconciliationRoot(id)}/recipient`, method: 'post', data })
export const registerReconciliationEvidence = (id, data) => request({ url: `${reconciliationRoot(id)}/evidence`, method: 'post', data })
export const verifyReconciliationEvidence = (id, evidenceId, data) => request({ url: `${reconciliationRoot(id)}/evidence/${evidenceId}/verify`, method: 'post', data })
