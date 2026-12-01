import request from './request'
const root = (role, id) => `${role === 'USER' ? '/api/order' : role === 'MERCHANT' ? '/api/merchant/order' : '/api/admin/order'}/${id}`
export const executeFulfillment = (role, id, action, data) => request({ url: `${root(role, id)}/fulfillment/${action}`, method: 'post', data })
export const getFulfillmentHistory = (role, id) => request({ url: `${root(role, id)}/fulfillment-history`, method: 'get' })
export const getFulfillmentRequest = (role, id, requestNo) => request({ url: `${root(role, id)}/fulfillment-request/${requestNo}`, method: 'get' })
export const getPickupCode = id => request({ url: `/api/order/${id}/pickup-code`, method: 'get' })
export const getFulfillmentExceptions = (role, params) => request({ url: `${role === 'MERCHANT' ? '/api/merchant/order' : '/api/admin/order'}/fulfillment-exceptions`, method: 'get', params })
export const previewFulfillmentRefund = (id, data) => request({ url: `/api/admin/order/${id}/fulfillment-refund-preview`, method: 'post', data })
