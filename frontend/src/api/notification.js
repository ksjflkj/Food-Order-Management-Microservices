import request from './request'

export function getNotifications(params) {
  return request({
    url: '/api/notifications',
    method: 'get',
    params
  })
}

export function getNotificationUnreadCount() {
  return request({
    url: '/api/notifications/unread-count',
    method: 'get'
  })
}

export function markNotificationRead(id) {
  return request({
    url: `/api/notifications/${id}/read`,
    method: 'post'
  })
}

export function markAllNotificationsRead() {
  return request({
    url: '/api/notifications/read-all',
    method: 'post'
  })
}

export function deleteReadNotifications() {
  return request({
    url: '/api/notifications/read',
    method: 'delete'
  })
}

export const getAdminNotifications = getNotifications
export const getAdminNotificationUnreadCount = getNotificationUnreadCount
export const markAdminNotificationRead = markNotificationRead
export const markAllAdminNotificationsRead = markAllNotificationsRead
export const deleteAdminReadNotifications = deleteReadNotifications
