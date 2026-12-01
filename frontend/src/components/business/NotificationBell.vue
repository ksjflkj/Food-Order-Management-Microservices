<template>
  <div class="notification-entry">
    <el-tooltip content="通知中心" placement="bottom">
      <el-badge :value="unreadCount" :max="99" :hidden="unreadCount <= 0" class="notification-badge">
        <el-button class="notification-button" circle aria-label="通知中心" @click="openDrawer">
          <el-icon><Bell /></el-icon>
        </el-button>
      </el-badge>
    </el-tooltip>

    <!-- 抽离出的独立通知抽屉弹窗组件。
         首次点击才挂载：抽屉自身近 800 行，不展开无需进入首屏包体。 -->
    <NotificationDrawer v-if="drawerMounted" v-model="drawerVisible" />
  </div>
</template>

<script setup>
import { computed, defineAsyncComponent, onBeforeUnmount, onMounted, ref } from 'vue'
import { Bell } from '@element-plus/icons-vue'
import { useNotificationStore } from '@/stores/notification'
import { emitOrderRefresh } from '@/utils/orderNotificationRefresh'

const NotificationDrawer = defineAsyncComponent(() => import('./NotificationDrawer.vue'))

const notificationStore = useNotificationStore()
const drawerVisible = ref(false)
const drawerMounted = ref(false)
let timer = null

const unreadCount = computed(() => notificationStore.unreadCount)

const openDrawer = () => {
  drawerMounted.value = true
  drawerVisible.value = true
}

// SSE 负责即时更新，定时校准同时覆盖铃铛和当前订单页面，弥补断线或漏推。
// 隐藏页面不轮询；切回页面或恢复网络时立即同步。
const refreshNotifications = () => {
  if (document.visibilityState !== 'visible') return
  notificationStore.fetchUnreadCount()
  emitOrderRefresh({ bizType: 'ORDER' })
}

onMounted(() => {
  notificationStore.fetchUnreadCount()
  notificationStore.initStream()
  timer = window.setInterval(refreshNotifications, 15000)
  document.addEventListener('visibilitychange', refreshNotifications)
  window.addEventListener('online', refreshNotifications)
})

onBeforeUnmount(() => {
  if (timer) {
    window.clearInterval(timer)
  }
  document.removeEventListener('visibilitychange', refreshNotifications)
  window.removeEventListener('online', refreshNotifications)
  notificationStore.closeStream()
})
</script>

<style scoped>
.notification-entry {
  display: flex;
  align-items: center;
}

.notification-button {
  width: 40px;
  height: 40px;
  padding: 0;
  border: none;
  color: var(--gray-700);
  background: transparent;
  transition: all var(--duration-fast, 0.15s) ease;
}

.notification-button:hover {
  color: var(--brand-500);
  background: var(--surface-hover, rgba(0, 0, 0, 0.05));
}

.notification-badge :deep(.el-badge__content) {
  border: none;
  box-shadow: var(--shadow-1);
}
</style>
