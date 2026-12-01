<template>
  <div class="console-layout">
    <a class="skip-link" href="#console-content">跳至主要内容</a>
    <aside class="sidebar" :class="{ collapsed }">
      <router-link class="sidebar-brand" to="/" aria-label="小饿点餐项目门户">
        <span class="brand-logo">饿</span>
        <div v-if="!collapsed" class="brand-text">
          <span class="brand-name">小饿点餐</span>
          <span class="brand-console">{{ consoleTag }}</span>
        </div>
      </router-link>

      <nav class="sidebar-menu">
        <div v-for="group in menuGroups" :key="group.label" class="menu-group">
          <div v-if="!collapsed" class="group-label">{{ group.label }}</div>
          <div v-else class="group-divider"></div>

          <router-link
            v-for="item in group.items"
            :key="item.path"
            :to="item.path"
            class="menu-item"
            :class="{ 'is-active': activeMenu === item.path }"
            :title="item.title"
            :aria-label="item.title"
          >
            <el-icon :size="17"><component :is="item.icon" /></el-icon>
            <span v-if="!collapsed" class="menu-title">{{ item.title }}</span>
          </router-link>
        </div>
      </nav>

      <div
        class="sidebar-foot"
        :class="`is-${gatewayState}`"
        role="status"
        aria-live="polite"
        aria-atomic="true"
        :aria-label="gatewayText"
      >
        <div v-if="!collapsed" class="status-line">
          <span class="status-dot" aria-hidden="true"></span>
          <span class="status-text">{{ gatewayText }}</span>
        </div>
        <template v-else>
          <span class="status-dot" aria-hidden="true"></span>
          <span class="visually-hidden">{{ gatewayText }}</span>
        </template>
      </div>
    </aside>

    <div class="console-body">
      <header class="console-header">
        <div class="header-left">
          <button
            class="collapse-btn"
            type="button"
            :title="collapsed ? '展开菜单' : '收起菜单'"
            :aria-label="collapsed ? '展开菜单' : '收起菜单'"
            @click="collapsed = !collapsed"
          >
            <el-icon :size="17">
              <Expand v-if="collapsed" />
              <Fold v-else />
            </el-icon>
          </button>
          <div class="page-title-wrap">
            <span class="page-title">{{ route.meta.title }}</span>
            <span class="role-chip">{{ consoleTitle }}</span>
          </div>
        </div>

        <div class="header-right">
          <el-tooltip :content="isDark ? '切换浅色' : '切换深色'" placement="bottom">
            <button class="header-icon-btn" type="button" :aria-label="isDark ? '切换浅色' : '切换深色'" @click="toggleTheme">
              <el-icon :size="17">
                <Sunny v-if="isDark" />
                <Moon v-else />
              </el-icon>
            </button>
          </el-tooltip>
          <el-tooltip content="项目门户" placement="bottom">
            <button class="header-icon-btn" type="button" aria-label="项目门户" @click="router.push('/')">
              <el-icon :size="17"><Compass /></el-icon>
            </button>
          </el-tooltip>
          <el-tooltip v-if="isMerchantConsole" content="返回点餐端" placement="bottom">
            <button class="header-icon-btn" type="button" aria-label="返回点餐端" @click="router.push('/app/home')">
              <el-icon :size="17"><Switch /></el-icon>
            </button>
          </el-tooltip>

          <NotificationBell />
          <MerchantChatBell v-if="isMerchantConsole" scope="MERCHANT" />

          <el-dropdown trigger="click" @command="handleCommand">
            <div class="user-chip">
              <el-avatar :size="28" :src="avatarUrl" class="user-avatar">
                {{ nickname.slice(0, 1) }}
              </el-avatar>
              <span class="user-name">{{ nickname }}</span>
              <el-icon :size="12" color="var(--gray-400)"><ArrowDown /></el-icon>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="logout">
                  <el-icon><SwitchButton /></el-icon>退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>

      <main id="console-content" class="console-main" tabindex="-1">
        <router-view v-slot="{ Component, route }">
          <transition name="page-fade">
            <component :is="Component" :key="route.matched[1]?.path || route.fullPath" />
          </transition>
        </router-view>
      </main>

      <CustomerServiceWidget />
    </div>
  </div>
</template>

<script setup>
import MerchantChatBell from '@/components/business/MerchantChatBell.vue'
import { computed, defineAsyncComponent, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { logoutCurrentSession } from '@/utils/authSession'
import { useUserStore } from '@/stores/user'
import { useSystemHealth } from '@/composables/useSystemHealth'
import { isDark, toggleTheme } from '@/utils/theme'
import NotificationBell from '@/components/business/NotificationBell.vue'
// 异步加载：客服挂件依赖 marked + dompurify（~68KB），默认收起时不需要，
// 静态导入会把它们拖进首屏关键路径
const CustomerServiceWidget = defineAsyncComponent(
  () => import('@/components/business/CustomerServiceWidget.vue')
)

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const collapsed = ref(false)
const { systemHealth } = useSystemHealth()

const gatewayStatus = computed(() => (
  systemHealth.value.status
))
const gatewayState = computed(() => gatewayStatus.value.toLowerCase())
const gatewayText = computed(() => ({
  CHECKING: 'system · checking',
  UP: 'system · up',
  DEGRADED: 'system · degraded',
  DOWN: 'system · down',
  UNKNOWN: 'system · unknown'
})[gatewayStatus.value] ?? 'system · unknown')

const isMerchantConsole = computed(() => route.path.startsWith('/merchant'))
const consoleTitle = computed(() => (isMerchantConsole.value ? '商家工作台' : '运营后台'))
const consoleTag = computed(() => (isMerchantConsole.value ? 'MERCHANT' : 'ADMIN'))

const MERCHANT_MENU = [
  {
    label: '概览',
    items: [
      { path: '/merchant/home', title: '工作台', icon: 'Odometer' },
      { path: '/merchant/statistics', title: '数据统计', icon: 'TrendCharts' }
    ]
  },
  {
    label: '订单与商品',
    items: [
      { path: '/merchant/orders', title: '订单处理', icon: 'List' },
      ...(import.meta.env.VITE_AFTER_SALE_WORKBENCH_ENABLED === 'true' ? [{ path: '/merchant/after-sales', title: '售后待办', icon: 'Service' }] : []),
      ...(import.meta.env.VITE_FULFILLMENT_EXCEPTION_WORKBENCH_ENABLED === 'true' ? [{ path: '/merchant/fulfillment-exceptions', title: '履约异常待办', icon: 'List' }] : []),
      { path: '/merchant/dish', title: '菜品管理', icon: 'KnifeFork' },
      { path: '/merchant/shop', title: '店铺管理', icon: 'Shop' }
    ]
  },
  {
    label: '营销互动',
    items: [
      { path: '/merchant/marketing', title: '营销管理', icon: 'Present' },
      { path: '/merchant/seckill', title: '秒杀管理', icon: 'Timer' },
      { path: '/merchant/reviews', title: '评价管理', icon: 'ChatDotRound' },
      { path: '/merchant/messages', title: '客户消息', icon: 'ChatDotRound' }
    ]
  },
  {
    label: '资金',
    items: [{ path: '/merchant/settlement', title: '资金结算', icon: 'Wallet' }]
  }
]

const ADMIN_MENU = [
  {
    label: '概览',
    items: [{ path: '/admin/home', title: '运营驾驶舱', icon: 'DataBoard' }]
  },
  {
    label: '平台治理',
    items: [
      { path: '/admin/users', title: '用户管理', icon: 'User' },
      { path: '/admin/merchant', title: '商家管理', icon: 'Shop' },
      { path: '/admin/orders', title: '订单监管', icon: 'List' },
      ...(import.meta.env.VITE_AFTER_SALE_WORKBENCH_ENABLED === 'true' ? [{ path: '/admin/after-sales', title: '售后工作台', icon: 'Service' }] : []),
      ...(import.meta.env.VITE_FULFILLMENT_EXCEPTION_WORKBENCH_ENABLED === 'true' ? [{ path: '/admin/fulfillment-exceptions', title: '履约异常待办', icon: 'List' }] : []),
      { path: '/admin/reviews', title: '评价管理', icon: 'ChatDotRound' }
    ]
  },
  {
    label: '营销中心',
    items: [
      { path: '/admin/coupon', title: '优惠券管理', icon: 'Ticket' },
      { path: '/admin/activity', title: '满减活动', icon: 'Present' },
      { path: '/admin/seckill-review', title: '秒杀审核', icon: 'Timer' },
      { path: '/admin/points', title: '积分兑换', icon: 'Coin' }
    ]
  },
  {
    label: '资金',
    items: [{ path: '/admin/settlement', title: '结算审核', icon: 'Wallet' }]
  }
]

const menuGroups = computed(() => (isMerchantConsole.value ? MERCHANT_MENU : ADMIN_MENU))

// 详情页（如 /merchant/orders/123）高亮其列表菜单项
const activeMenu = computed(() => route.path.replace(/\/\d+$/, ''))

const nickname = computed(
  () => userStore.userInfo?.nickname || userStore.userInfo?.username || '用户'
)
const avatarUrl = computed(() => userStore.userInfo?.avatar || '')

async function handleCommand(command) {
  if (command === 'logout') {
    try {
      await ElMessageBox.confirm('确定要退出登录吗？', '退出登录', {
        confirmButtonText: '退出',
        cancelButtonText: '取消',
        type: 'warning'
      })
      await logoutCurrentSession()
      userStore.logout()
      window.location.href = '/'
    } catch (e) {
      if (e !== 'cancel') {
        userStore.logout()
        window.location.href = '/'
      }
    }
  }
}
</script>

<style scoped lang="scss">
.console-layout {
  display: flex;
  min-height: 100vh;
  background: var(--bg-page);
}

/* ================= 侧边栏 ================= */
.sidebar {
  width: var(--console-sidebar-width);
  flex-shrink: 0;
  background: var(--sidebar-bg);
  border-right: 1px solid var(--sidebar-border);
  display: flex;
  flex-direction: column;
  transition: width var(--duration-base) var(--ease-out);
  position: sticky;
  top: 0;
  height: 100vh;

  &.collapsed {
    width: 64px;
  }
}

.sidebar-brand {
  height: 56px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 14px;
  cursor: pointer;
  border-bottom: 1px solid var(--sidebar-divider);
}

.brand-logo {
  width: 32px;
  height: 32px;
  border-radius: 9px;
  background: var(--brand-500);
  color: var(--text-inverse);
  border: 1px solid var(--brand-500);
  font-weight: 800;
  font-size: 16px;
  display: grid;
  place-items: center;
  flex-shrink: 0;
}

.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.2;
  white-space: nowrap;
}

.brand-name {
  color: var(--sidebar-text-strong);
  font-size: 14px;
  font-weight: 700;
}

.brand-console {
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0;
  color: var(--text-secondary);
  margin-top: 2px;
}

/* ---------- 分组菜单 ---------- */
.sidebar-menu {
  flex: 1;
  overflow-y: auto;
  padding: 10px 10px 16px;

  &::-webkit-scrollbar-thumb {
    background: var(--sidebar-scrollbar);
  }
}

.menu-group {
  & + & {
    margin-top: 14px;
  }
}

.group-label {
  padding: 0 10px;
  margin-bottom: 6px;
  font-family: var(--font-mono);
  font-size: 10.5px;
  letter-spacing: 0;
  color: var(--text-secondary);
  white-space: nowrap;
}

.group-divider {
  height: 1px;
  margin: 0 8px 8px;
  background: var(--sidebar-divider);
}

.menu-item {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 44px;
  padding: 0 10px;
  margin-bottom: 2px;
  border-radius: var(--radius-sm);
  color: var(--sidebar-text);
  font-size: 13.5px;
  transition: color var(--duration-fast) var(--ease-out),
    background-color var(--duration-fast) var(--ease-out);
  position: relative;

  .collapsed & {
    justify-content: center;
    padding: 0;
  }

  &:hover {
    color: var(--sidebar-text-strong);
    background: var(--sidebar-hover);
  }

  &.is-active {
    color: var(--text-brand);
    background: var(--brand-100);
    font-weight: 600;
    box-shadow: none;

    &::before {
      content: '';
      position: absolute;
      left: -10px;
      top: 50%;
      transform: translateY(-50%);
      width: 3px;
      height: 18px;
      border-radius: var(--radius-full);
      background: var(--brand-500);
    }

    .collapsed &::before {
      left: -8px;
    }
  }
}

.menu-title {
  white-space: nowrap;
}

/* ---------- 侧边栏底部状态行（状态板签名延续） ---------- */
.sidebar-foot {
  --health-color: var(--warning);

  flex-shrink: 0;
  padding: 12px 14px;
  border-top: 1px solid var(--sidebar-divider);
  display: flex;
  align-items: center;
  justify-content: center;

  &.is-up {
    --health-color: var(--success);
  }

  &.is-down {
    --health-color: var(--danger);
  }

  &.is-unknown {
    --health-color: var(--sidebar-text-dim);
  }
}

.status-line {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}

.status-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--health-color);
  flex-shrink: 0;
}

.status-text {
  font-family: var(--font-mono);
  font-size: 11px;
  letter-spacing: 0;
  color: var(--text-secondary);
}

/* ================= 主体 ================= */
.console-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.console-header {
  height: 56px;
  background: var(--surface);
  border-bottom: 1px solid var(--gray-200);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 20px;
  position: sticky;
  top: 0;
  z-index: var(--z-sticky);
}

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.collapse-btn {
  width: 44px;
  height: 44px;
  border: none;
  background: transparent;
  cursor: pointer;
  color: var(--gray-700);
  display: grid;
  place-items: center;
  padding: 0;
  border-radius: var(--radius-sm);

  &:hover {
    background: var(--gray-100);
  }
}

.page-title-wrap {
  display: flex;
  align-items: center;
  gap: 10px;
}

.page-title {
  font-size: 16px;
  font-weight: 700;
  color: var(--gray-900);
}

.role-chip {
  font-size: 11px;
  color: var(--text-brand);
  background: var(--brand-100);
  border-radius: 6px;
  padding: 2px 10px;
  font-weight: 600;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 6px;

  :deep(.notification-button),
  :deep(.chat-bell) {
    width: 44px;
    height: 44px;
    flex-shrink: 0;
    color: var(--text-secondary);
  }
}

.header-icon-btn {
  flex-shrink: 0;
  width: 44px;
  height: 44px;
  border: none;
  background: transparent;
  cursor: pointer;
  color: var(--gray-700);
  padding: 0;
  border-radius: var(--radius-full);
  display: grid;
  place-items: center;
  transition: color var(--duration-fast), background var(--duration-fast);

  &:hover {
    background: var(--gray-100);
    color: var(--brand-500);
  }
}

.user-chip {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 8px;
  margin-left: 4px;
  border-radius: var(--radius-full);
  cursor: pointer;
  min-height: 44px;

  &:hover {
    background: var(--gray-100);
  }
}

.user-avatar {
  background: var(--decorative-icon-bg);
  color: var(--decorative-icon-color);
  border: 1px solid var(--decorative-icon-border);
  font-weight: 700;
}

.user-name {
  font-size: 13.5px;
  color: var(--gray-700);
  max-width: 96px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.console-main {
  position: relative;
  flex: 1;
  padding: 20px 24px 40px;
  width: 100%;
  min-width: 0;
  box-sizing: border-box;
}

@media (max-width: 768px) {
  .sidebar,
  .sidebar.collapsed {
    width: var(--console-sidebar-collapsed);
  }

  .sidebar-brand {
    justify-content: center;
    padding: 0;
  }

  .brand-text,
  .group-label,
  .menu-title,
  .status-text {
    display: none;
  }

  .sidebar-menu {
    padding: 8px;
  }

  .menu-group + .menu-group {
    margin-top: 10px;
    padding-top: 10px;
    border-top: 1px solid var(--sidebar-divider);
  }

  .menu-item,
  .collapsed .menu-item {
    justify-content: center;
    padding: 0;
  }

  .menu-item.is-active::before,
  .collapsed .menu-item.is-active::before {
    left: -8px;
  }

  .console-header {
    padding: 0 12px;
  }

  .page-title-wrap {
    display: none;
  }

  .header-left { display: none; }

  .header-right {
    min-width: 0;
    gap: 2px;
    margin-left: auto;
  }

  .user-chip {
    padding: 4px;
    margin-left: 0;
  }

  .user-name,
  .user-chip > .el-icon {
    display: none;
  }

  .console-main {
    padding: 16px 12px 32px;
  }
}
</style>

<!-- 控制台内 Element 组件统一质感（作用于所有商家/管理页面，含移植的旧页面） -->
<style lang="scss">
.console-main {
  .el-card {
    border-radius: var(--radius-md);
    border-color: var(--border-default);
    box-shadow: none;
  }

  .el-table {
    --el-table-bg-color: var(--surface);
    --el-table-tr-bg-color: var(--surface);
    --el-table-header-bg-color: var(--surface-soft);
    --el-table-row-hover-bg-color: var(--surface-strong);
    --el-table-border-color: var(--border-subtle);

    td.el-table__cell,
    th.el-table__cell {
      background-color: inherit;
    }

    th.el-table__cell {
      font-weight: 600;
      color: var(--gray-700);
    }
  }

  .el-card,
  .el-table,
  .el-table__inner-wrapper,
  .el-table__body-wrapper {
    background: var(--surface);
  }

  .el-pagination {
    margin-top: 16px;
    justify-content: flex-end;
  }

  .el-dialog {
    border-radius: var(--radius-lg);
  }
}
</style>
