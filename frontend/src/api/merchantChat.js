import request from './request'

const root = '/api/merchant-chat'
export const getMerchantContact = merchantId => request({ url: `${root}/merchants/${merchantId}/contact` })
export const getOrderMerchantContact = orderId => request({ url: `/api/order/${orderId}/merchant-contact` })
export const createMerchantConversation = data => request({ url: `${root}/conversations`, method: 'post', data })
export const getMerchantConversations = params => request({ url: `${root}/conversations`, params })
export const getMerchantConversation = (id, scope) => request({ url: `${root}/conversations/${id}`, params: { scope } })
export const getMerchantMessages = (id, params) => request({ url: `${root}/conversations/${id}/messages`, params })
export const sendMerchantMessage = (id, scope, data) => request({ url: `${root}/conversations/${id}/messages`, method: 'post', params: { scope }, data })
export const getMerchantMessageResult = (id, scope, requestNo) => request({ url: `${root}/conversations/${id}/messages/by-request/${encodeURIComponent(requestNo)}`, params: { scope } })
export const readMerchantMessages = (id, scope, seq) => request({ url: `${root}/conversations/${id}/read`, method: 'post', params: { scope }, data: { seq } })
export const getMerchantChatUnread = scope => request({ url: `${root}/unread-count`, params: { scope } })
