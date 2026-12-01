import { defineStore } from 'pinia'
import { notifyMerchantChatChanged } from '@/utils/merchantChat'
import {
  deleteReadNotifications,
  getNotifications,
  getNotificationUnreadCount,
  markAllNotificationsRead,
  markNotificationRead
} from '@/api/notification'
import { createNotificationStream } from '@/utils/notificationStream'
import { emitOrderRefresh } from '@/utils/orderNotificationRefresh'
import { hasRealAuthToken } from '@/utils/auth'

export const useNotificationStore = defineStore('notification', {
  state: () => ({
    unreadCount: 0,
    notifications: [],
    total: 0,
    loading: false,
    streamStatus: 'idle',
    _streamInstance: null
  }),

  actions: {
    async fetchUnreadCount() {
      if (!hasRealAuthToken()) {
        this.unreadCount = 0
        return
      }
      try {
        const res = await getNotificationUnreadCount()
        this.unreadCount = Number(res.data || 0)
        return this.unreadCount
      } catch {
        // 临时请求失败不代表没有未读通知，保留最近一次已知数量。
      }
    },

    async fetchNotifications(params = { current: 1, size: 8, status: 'UNREAD' }) {
      this.loading = true
      try {
        const res = await getNotifications(params)
        if ((res.code !== undefined && res.code !== 200) || !Array.isArray(res.data?.records)) {
          throw new Error(res.message || '通知加载失败，请重试')
        }
        this.notifications = res.data?.records || []
        this.total = res.data?.total || 0
        await this.fetchUnreadCount()
        return res
      } catch (error) {
        this.notifications = []
        this.total = 0
        throw error
      } finally {
        this.loading = false
      }
    },

    async markRead(id) {
      const res = await markNotificationRead(id)
      const target = this.notifications.find(n => n.id === id)
      if (target) {
        target.status = 'READ'
      }
      await this.fetchUnreadCount()
      return res
    },

    async markAllRead() {
      const res = await markAllNotificationsRead()
      this.notifications.forEach(n => {
        n.status = 'READ'
      })
      this.unreadCount = 0
      return res
    },

    async deleteRead() {
      const res = await deleteReadNotifications()
      await this.fetchUnreadCount()
      return res
    },

    initStream() {
      if (this._streamInstance || !hasRealAuthToken()) return

      this._streamInstance = createNotificationStream({
        onUnreadCount: (count) => {
          this.unreadCount = count
        },
        onNotification: (notification) => {
          if (notification.category === 'MERCHANT_CHAT') notifyMerchantChatChanged()
          this.unreadCount += 1
          this.notifications.unshift(notification)
          emitOrderRefresh(notification)
        },
        onStatusChange: (status) => {
          this.streamStatus = status
          // SSE 不保证补发断线期间的事件，连接恢复后主动校准当前订单页面。
          if (status === 'connected') emitOrderRefresh({ bizType: 'ORDER' })
          if (status === 'connected') notifyMerchantChatChanged()
        }
      })
    },

    closeStream() {
      if (this._streamInstance) {
        this._streamInstance.close()
        this._streamInstance = null
      }
      this.streamStatus = 'idle'
    },

    reset() {
      this.closeStream()
      this.unreadCount = 0
      this.notifications = []
      this.total = 0
      this.loading = false
    }
  }
})
