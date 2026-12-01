<template>
  <AppDrawer
    v-model="visible"
    :title="drawerTitle"
    subtitle="系统业务动态与订单提醒"
    :icon="Bell"
    size="480px"
    class="aux-polish aux-polish-dialog notification-drawer"
    @opened="loadNotifications"
  >
    <!-- 吸顶子头部：解耦出的 Tab 切换与快捷操作栏 -->
    <template #sub-header>
      <div class="sub-header-bar">
        <!-- 带平滑滑动动画的 Tab 控制器 -->
        <div class="animated-tabs" role="group" aria-label="通知状态筛选">
          <div
            class="tab-indicator"
            :style="{ transform: query.status === 'UNREAD' ? 'translateX(0%)' : 'translateX(100%)' }"
          ></div>
          <button
            type="button"
            :aria-pressed="query.status === 'UNREAD'"
            :disabled="loading"
            class="tab-btn"
            :class="{ 'is-active': query.status === 'UNREAD' }"
            @click="switchStatus('UNREAD')"
          >
            未读
            <span v-if="unreadCount > 0" class="badge-dot-num">{{ unreadCount > 99 ? '99+' : unreadCount }}</span>
          </button>
          <button
            type="button"
            :aria-pressed="query.status === ''"
            :disabled="loading"
            class="tab-btn"
            :class="{ 'is-active': query.status === '' }"
            @click="switchStatus('')"
          >
            全部
          </button>
        </div>

        <!-- 右侧极简图标操作组 -->
        <div class="header-action-btns">
          <el-tooltip content="刷新通知" placement="bottom" :show-after="300">
            <button
              type="button"
              class="icon-action-btn"
              :class="{ 'is-spinning': loading }"
              aria-label="刷新通知"
              :disabled="loading"
              @click="loadNotifications"
            >
              <el-icon><Refresh /></el-icon>
            </button>
          </el-tooltip>

          <el-tooltip content="全部标为已读" placement="bottom" :show-after="300">
            <button
              type="button"
              class="icon-action-btn"
              :disabled="unreadCount <= 0 || loading"
              aria-label="全部标为已读"
              @click="handleMarkAllRead"
            >
              <el-icon><Check /></el-icon>
            </button>
          </el-tooltip>

          <el-tooltip content="清空已读通知" placement="bottom" :show-after="300">
            <button
              type="button"
              class="icon-action-btn is-danger"
              :disabled="deletingRead || loading"
              aria-label="清空已读通知"
              @click="handleDeleteRead"
            >
              <el-icon><Delete /></el-icon>
            </button>
          </el-tooltip>
        </div>
      </div>
    </template>

    <!-- 通知主体列表 (充满抽屉宽度、无灰色多余框) -->
    <div v-loading="loading" class="drawer-content-wrap">
      <AsyncState v-if="loadError" :error="loadError" @retry="loadNotifications" />
      <transition-group
        v-else-if="notifications.length"
        name="notify-fade"
        tag="div"
        class="notification-list"
      >
        <div
          v-for="item in notifications"
          :key="item.id"
          class="clean-notify-item"
          :class="{ 'is-unread': item.status === 'UNREAD', 'is-clickable': hasTargetRoute(item) }"
          @click="handleItemClick(item)"
        >
          <!-- 左侧分类微图标 -->
          <div class="item-icon-circle" :class="getCategoryClass(item.category)">
            <el-icon><component :is="iconFor(item)" /></el-icon>
          </div>

          <!-- 中间主体内容 -->
          <div class="item-main-body">
            <div class="item-top-row">
              <div class="title-with-dot">
                <span v-if="item.status === 'UNREAD'" class="unread-glow-dot"></span>
                <span class="item-title">{{ item.title }}</span>
              </div>
              <span class="item-time">{{ formatFriendlyTime(item.createTime) }}</span>
            </div>

            <p class="item-desc">{{ item.content || '暂无详细内容' }}</p>

            <div class="item-bottom-meta">
              <span class="cat-pill">{{ formatCategory(item.category) }}</span>
              <div class="item-actions">
                <button
                  v-if="item.status === 'UNREAD'"
                  type="button"
                  class="action-text-btn"
                  @click.stop="handleMarkRead(item)"
                >
                  标为已读
                </button>
                <button
                  v-if="hasTargetRoute(item)"
                  type="button"
                  class="link-hint-btn"
                  @click.stop="handleItemClick(item)"
                >
                  查看 <el-icon><ArrowRight /></el-icon>
                </button>
              </div>
            </div>
          </div>
        </div>
      </transition-group>

      <!-- 优雅空状态 -->
      <div v-else-if="!loading" class="empty-state-clean">
        <div class="empty-icon-wrap">
          <el-icon><BellFilled /></el-icon>
        </div>
        <div class="empty-title">{{ query.status === 'UNREAD' ? '暂无未读消息' : '暂无历史通知' }}</div>
        <div class="empty-sub">新订单、业务流转及系统动态将在此实时呈现</div>
      </div>
    </div>

    <!-- 分页底部 -->
    <template v-if="total > query.size" #footer>
      <div class="drawer-pagination">
        <el-pagination
          v-model:current-page="query.current"
          small
          background
          layout="prev, pager, next"
          :page-size="query.size"
          :total="total"
          @current-change="loadNotifications"
        />
      </div>
    </template>
  </AppDrawer>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppDrawer from '@/components/common/AppDrawer.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import {
  ArrowRight,
  Bell,
  BellFilled,
  Check,
  Delete,
  Document,
  Goods,
  List,
  Refresh,
  Shop,
  Wallet,
  Warning
} from '@element-plus/icons-vue'
import { useNotificationStore } from '@/stores/notification'
import { isSafeNotificationNavigation } from '@/utils/chatContext'
import { merchantChatRoute } from '@/utils/merchantChat'

const props = defineProps({
  modelValue: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['update:modelValue'])

const route = useRoute()
const router = useRouter()
const notificationStore = useNotificationStore()

const visible = computed({
  get: () => props.modelValue,
  set: (val) => emit('update:modelValue', val)
})

const deletingRead = ref(false)
const loadError = ref('')

const unreadCount = computed(() => notificationStore.unreadCount)
const notifications = computed(() => notificationStore.notifications)
const total = computed(() => notificationStore.total)
const loading = computed(() => notificationStore.loading)

const query = reactive({
  current: 1,
  size: 8,
  status: 'UNREAD'
})

const currentScope = computed(() => {
  if (route.path.startsWith('/admin')) return 'ADMIN'
  if (route.path.startsWith('/merchant')) return 'MERCHANT'
  return 'USER'
})

const drawerTitle = computed(() => {
  if (currentScope.value === 'ADMIN') return '管理通知'
  if (currentScope.value === 'MERCHANT') return '商家通知'
  return '我的通知'
})

const queryParams = computed(() => {
  const params = {
    current: query.current,
    size: query.size
  }
  if (query.status) {
    params.status = query.status
  }
  return params
})

const loadNotifications = async () => {
  if (loading.value) return
  loadError.value = ''
  try {
    await notificationStore.fetchNotifications(queryParams.value)
  } catch (error) {
    loadError.value = error.message || '通知加载失败，请重试'
    ElMessage.error(loadError.value)
  }
}

const switchStatus = (status) => {
  if (loading.value || query.status === status) return
  query.status = status
  query.current = 1
  loadNotifications()
}

const handleMarkRead = async (item) => {
  if (item.status !== 'UNREAD') return
  try {
    await notificationStore.markRead(item.id)
    if (query.status === 'UNREAD') {
      await loadNotifications()
    }
  } catch (error) {
    ElMessage.error(error.message || '标记失败')
  }
}

const handleMarkAllRead = async () => {
  try {
    await notificationStore.markAllRead()
    ElMessage.success('已全部标为已读')
    await loadNotifications()
  } catch (error) {
    ElMessage.error(error.message || '操作失败')
  }
}

const handleDeleteRead = async () => {
  try {
    await ElMessageBox.confirm(
      '确认清除当前已读的所有通知记录吗？',
      '清空已读通知',
      {
        type: 'warning',
        confirmButtonText: '确定清除',
        cancelButtonText: '取消',
        customClass: 'aux-polish-dialog',
        confirmButtonClass: 'el-button--danger'
      }
    )
    deletingRead.value = true
    const res = await notificationStore.deleteRead()
    query.current = 1
    await loadNotifications()
    const deletedCount = Number(res.data || 0)
    ElMessage.success(deletedCount > 0 ? `已清除 ${deletedCount} 条已读通知` : '暂无可清除的已读通知')
  } catch (error) {
    if (error === 'cancel' || error === 'close') return
    ElMessage.error(error.message || '删除失败')
  } finally {
    deletingRead.value = false
  }
}

const handleItemClick = async (item) => {
  if (item.status === 'UNREAD') {
    await handleMarkRead(item)
  }
  const target = routeFor(item)
  if (target) {
    visible.value = false
    if (target !== route.path) {
      await router.push(target)
    }
  }
}

const hasTargetRoute = (item) => {
  return Boolean(routeFor(item))
}

const routeFor = (item) => {
  const chatTarget = merchantChatRoute(item.bizType, item.bizId)
  if (chatTarget && isSafeNotificationNavigation(chatTarget, currentScope.value)) return chatTarget
  const configuredTarget = isSafeNotificationNavigation(item.targetRoute, currentScope.value)
    ? item.targetRoute
    : ''
  if (configuredTarget) return configuredTarget

  const bizType = String(item.bizType || '').toUpperCase()
  const category = String(item.category || '').toUpperCase()
  let target = ''

  if (bizType === 'WITHDRAW' || category === 'WITHDRAW') {
    target = currentScope.value === 'ADMIN' ? '/admin/settlement' : '/merchant/settlement'
  } else if (bizType === 'MERCHANT' || category === 'MERCHANT_AUDIT' || category === 'MERCHANT') {
    target = currentScope.value === 'ADMIN' ? '/admin/merchant' : '/app/merchant-apply'
  } else if (bizType === 'ORDER' || category === 'ORDER') {
    if (currentScope.value === 'ADMIN') target = '/admin/orders'
    else if (currentScope.value === 'MERCHANT') target = '/merchant/orders'
    else target = '/app/orders'
  } else if (bizType === 'SECKILL' || category === 'SECKILL') {
    if (currentScope.value === 'ADMIN') target = '/admin/seckill-review'
    else if (currentScope.value === 'MERCHANT') target = '/merchant/seckill'
    else target = '/app/seckill'
  } else if (bizType === 'COUPON' || category === 'COUPON') {
    if (currentScope.value === 'ADMIN') target = '/admin/coupon'
    else if (currentScope.value === 'MERCHANT') target = '/merchant/marketing'
    else target = '/app/coupon/my'
  } else if (bizType === 'POINTS' || category === 'POINTS') {
    target = currentScope.value === 'ADMIN' ? '/admin/points' : '/app/points'
  }
  return isSafeNotificationNavigation(target, currentScope.value) ? target : ''
}

const iconFor = (item) => {
  const bizType = String(item.bizType || '').toUpperCase()
  const category = String(item.category || '').toUpperCase()

  if (bizType === 'MERCHANT' || category === 'MERCHANT_AUDIT' || category === 'MERCHANT') return Shop
  if (bizType === 'WITHDRAW' || category === 'WITHDRAW') return Wallet
  if (bizType === 'ORDER' || category === 'ORDER') return List
  if (item.level === 'WARNING') return Warning
  return Document
}

const getCategoryClass = (category) => {
  if (category === 'ORDER') return 'is-order'
  if (category === 'WITHDRAW') return 'is-withdraw'
  if (category === 'MERCHANT_AUDIT') return 'is-audit'
  return 'is-system'
}

const formatCategory = (category) => {
  const map = {
    MERCHANT_CHAT: '商家聊天',
    MERCHANT_AUDIT: '商户审核',
    WITHDRAW: '提现通知',
    ORDER: '订单流转'
  }
  return map[category] || '系统动态'
}

const formatFriendlyTime = (timeStr) => {
  if (!timeStr) return ''
  const date = new Date(timeStr)
  const now = new Date()
  const diffMs = now - date

  if (diffMs < 60000) return '刚刚'
  if (diffMs < 3600000) return `${Math.floor(diffMs / 60000)} 分钟前`
  if (diffMs < 86400000 && now.getDate() === date.getDate()) {
    const hours = String(date.getHours()).padStart(2, '0')
    const mins = String(date.getMinutes()).padStart(2, '0')
    return `今天 ${hours}:${mins}`
  }
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  const h = String(date.getHours()).padStart(2, '0')
  const min = String(date.getMinutes()).padStart(2, '0')
  return `${m}-${d} ${h}:${min}`
}

watch(
  () => route.path,
  () => {
    query.current = 1
    if (visible.value) {
      loadNotifications()
    }
  }
)
</script>

<style scoped lang="scss">
/* 吸顶子头部与滑动 Tab */
.sub-header-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.animated-tabs {
  position: relative;
  display: inline-flex;
  background: var(--gray-100, #f2f3f5);
  border-radius: var(--radius-full, 999px);
  padding: 3px;
  width: 148px;
  user-select: none;
}

.tab-indicator {
  position: absolute;
  top: 3px;
  left: 3px;
  width: calc(50% - 3px);
  height: calc(100% - 6px);
  background: var(--surface, #ffffff);
  border-radius: var(--radius-full, 999px);
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.08);
  transition: transform 0.24s cubic-bezier(0.4, 0, 0.2, 1);
  pointer-events: none;
  z-index: 1;
}

.tab-btn {
  position: relative;
  z-index: 2;
  flex: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  min-height: 44px;
  border-radius: var(--radius-full, 999px);
  font-size: 13px;
  font-weight: 500;
  color: var(--text-secondary);
  background: transparent;
  border: none;
  cursor: pointer;
  transition: color 0.2s ease;

  &:hover {
    color: var(--gray-900, #1d2129);
  }

  &.is-active {
    color: var(--text-brand);
    font-weight: 600;
  }
}

.badge-dot-num {
  padding: 0 5px;
  height: 15px;
  min-width: 15px;
  font-size: 10px;
  font-weight: 700;
  line-height: 15px;
  border-radius: var(--radius-full, 999px);
  background: var(--action-primary-bg);
  color: var(--action-primary-text);
}

/* 右侧极简操作图标按钮 */
.header-action-btns {
  display: flex;
  align-items: center;
  gap: 4px;
}

.icon-action-btn {
  width: 44px;
  height: 28px;
  border-radius: var(--radius-full, 999px);
  border: none;
  background: transparent;
  color: var(--text-secondary);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  font-size: 14px;
  transition: all var(--duration-fast, 0.15s) ease;

  &:hover:not(:disabled) {
    background: var(--gray-100, #f2f3f5);
    color: var(--gray-900, #1d2129);
  }

  &.is-danger:hover:not(:disabled) {
    background: var(--status-danger-soft);
    color: var(--danger, #f53f3f);
  }

  &:disabled {
    opacity: 0.35;
    cursor: not-allowed;
  }

  &.is-spinning .el-icon {
    animation: spin 0.8s linear infinite;
  }
}

/* 抽屉主体与列表 */
.drawer-content-wrap {
  min-height: 240px;
  padding-top: 0;
}

.notification-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

/* 放大、全宽通透的现代化消息卡片 (对应红框排列) */
.clean-notify-item {
  display: flex;
  gap: 14px;
  padding: 16px 18px;
  background: var(--surface, #ffffff);
  border-radius: var(--radius-lg, 14px);
  border: 1px solid var(--border-default, #e5e6eb);
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.03);
  transition: all 0.2s cubic-bezier(0.4, 0, 0.2, 1);
  width: 100%;

  &.is-clickable {
    cursor: pointer;

    &:hover {
      background: var(--surface-soft, #fafbfc);
      border-color: var(--brand-400, #ff8a1f);
      transform: translateY(-2px);
      box-shadow: 0 6px 20px rgba(255, 106, 0, 0.08);
    }
  }

  &.is-unread {
    border-color: color-mix(in srgb, var(--brand-500) 35%, var(--border-default));
    box-shadow: 0 4px 14px rgba(255, 106, 0, 0.06);

    .item-title {
      color: var(--gray-900, #1d2129);
      font-weight: 700;
    }
  }
}

.item-icon-circle {
  width: 40px;
  height: 40px;
  border-radius: var(--radius-full, 999px);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 19px;
  flex-shrink: 0;
  margin-top: 2px;

  &.is-order {
    background: var(--status-info-soft);
    color: var(--info);
  }

  &.is-withdraw {
    background: var(--status-success-soft);
    color: var(--success);
  }

  &.is-audit {
    background: var(--status-warning-soft);
    color: var(--warning);
  }

  &.is-system {
    background: var(--status-neutral-soft);
    /* 原来写死 #4e5969，深色模式下变成深字压深底，改用会跟着主题翻转的 token */
    color: var(--text-secondary);
  }
}

.item-main-body {
  flex: 1;
  min-width: 0;
}

.item-top-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 6px;
}

.title-with-dot {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.unread-glow-dot {
  width: 8px;
  height: 8px;
  border-radius: var(--radius-full, 999px);
  background: var(--brand-500, #ff6a00);
  box-shadow: 0 0 0 3px rgba(255, 106, 0, 0.2);
  flex-shrink: 0;
}

.item-title {
  font-size: 15.5px;
  color: var(--gray-900, #1d2129);
  font-weight: 600;
  line-height: 1.4;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.item-time {
  font-size: 12.5px;
  color: var(--text-secondary);
  flex-shrink: 0;
  font-variant-numeric: tabular-nums;
}

.item-desc {
  font-size: 13.5px;
  color: var(--text-secondary);
  line-height: 1.6;
  margin: 6px 0 12px;
  word-break: break-word;
}

.item-bottom-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12.5px;
}

.cat-pill {
  color: var(--text-secondary);
  font-size: 12px;
}

.item-actions {
  display: flex;
  align-items: center;
  gap: 14px;
}

.action-text-btn {
  color: var(--text-secondary);
  background: transparent;
  border: none;
  padding: 0;
  font-size: 12.5px;
  cursor: pointer;
  transition: color 0.15s ease;

  &:hover {
    color: var(--text-brand);
  }
}

.link-hint-btn {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: var(--text-brand);
  font-weight: 600;
  font-size: 12.5px;
  background: transparent;
  border: none;
  padding: 0;
  cursor: pointer;
  transition: all 0.15s ease;

  .el-icon {
    font-size: 12px;
    transition: transform 0.15s ease;
  }

  &:hover {
    color: var(--brand-700, #cf5300);

    .el-icon {
      transform: translateX(3px);
    }
  }
}

/* 列表过渡动画 */
.notify-fade-enter-active,
.notify-fade-leave-active {
  transition: all 0.25s cubic-bezier(0.4, 0, 0.2, 1);
}

.notify-fade-enter-from {
  opacity: 0;
  transform: translateY(8px);
}

.notify-fade-leave-to {
  opacity: 0;
  transform: scale(0.96);
}

/* 极简空状态 */
.empty-state-clean {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 48px 20px;
}

.empty-icon-wrap {
  width: 52px;
  height: 52px;
  border-radius: var(--radius-full, 999px);
  background: var(--surface-soft, #f7f8fa);
  color: var(--text-secondary);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
  margin-bottom: 12px;
}

.empty-title {
  font-size: 14.5px;
  font-weight: 600;
  color: var(--gray-700, #4e5969);
  margin-bottom: 4px;
}

.empty-sub {
  font-size: 12px;
  color: var(--text-secondary);
  max-width: 240px;
}

.drawer-pagination {
  display: flex;
  justify-content: center;
}

@keyframes spin {
  from {
    transform: rotate(0deg);
  }
  to {
    transform: rotate(360deg);
  }
}

.notification-drawer { max-width: 100vw; }
.sub-header-bar { flex-wrap: wrap; }
.action-text-btn, .link-hint-btn { min-height: 44px; min-width: 44px; }
.item-bottom-meta, .item-actions { flex-wrap: wrap; gap: 8px; }
@media (max-width: 480px) {
  .clean-notify-item { padding: 12px; gap: 8px; }
  .item-icon-circle { width: 28px; height: 28px; font-size: 16px; }
  .item-top-row { align-items: flex-start; flex-direction: column; gap: 4px; }
  .item-title { white-space: normal; overflow-wrap: anywhere; }
}
</style>
