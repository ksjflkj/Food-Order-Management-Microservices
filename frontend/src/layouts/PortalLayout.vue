<template>
  <div class="portal-layout">
    <a class="skip-link" href="#app-content">跳至主要内容</a>
    <header class="portal-nav">
      <div class="portal-container nav-inner">
        <router-link to="/app/home" class="brand">
          <span class="brand-logo">饿</span>
          <span class="brand-name">小饿点餐</span>
        </router-link>

        <nav class="nav-links">
          <router-link
            v-for="item in navItems"
            :key="item.path"
            :to="item.path"
            class="nav-link"
            active-class="is-active"
          >
            {{ item.label }}
          </router-link>
        </nav>

        <div class="nav-actions">
          <button
            class="icon-btn"
            type="button"
            :title="isDark ? '切换浅色' : '切换深色'"
            :aria-label="isDark ? '切换浅色' : '切换深色'"
            @click="toggleTheme"
          >
            <el-icon :size="19">
              <Sunny v-if="isDark" />
              <Moon v-else />
            </el-icon>
          </button>
          <NotificationBell v-if="isRealUser" />
          <MerchantChatBell v-if="isRealUser" />
          <router-link to="/app/cart" class="icon-btn cart-btn" title="购物车" aria-label="购物车">
            <el-badge
              :value="cartStore.totalCount"
              :max="99"
              :hidden="!isRealUser || cartStore.totalCount <= 0"
              class="cart-badge"
            >
              <el-icon :size="20"><ShoppingCart /></el-icon>
            </el-badge>
          </router-link>

          <template v-if="isRealUser">
            <el-dropdown trigger="click" @command="handleCommand">
              <div class="user-chip">
                <el-avatar :size="30" :src="avatarUrl" class="user-avatar">
                  {{ nickname.slice(0, 1) }}
                </el-avatar>
                <span class="user-name">{{ nickname }}</span>
                <el-icon><ArrowDown /></el-icon>
              </div>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="settings">
                    <el-icon><Setting /></el-icon>个人设置
                  </el-dropdown-item>
                  <el-dropdown-item command="address">
                    <el-icon><Location /></el-icon>收货地址
                  </el-dropdown-item>
                  <el-dropdown-item command="orders">
                    <el-icon><List /></el-icon>我的订单
                  </el-dropdown-item>
                  <el-dropdown-item command="reviews">
                    <el-icon><ChatDotRound /></el-icon>我的评价
                  </el-dropdown-item>
                  <el-dropdown-item
                    v-if="!userStore.hasApprovedMerchant"
                    command="merchant-apply"
                    divided
                  >
                    <el-icon><Shop /></el-icon>商家入驻
                  </el-dropdown-item>
                  <el-dropdown-item
                    v-if="userStore.hasApprovedMerchant"
                    command="merchant"
                    divided
                  >
                    <el-icon><Shop /></el-icon>商家工作台
                  </el-dropdown-item>
                  <el-dropdown-item
                    v-if="userStore.hasApprovedMerchant"
                    command="merchant-apply-new"
                  >
                    <el-icon><Shop /></el-icon>申请新店铺
                  </el-dropdown-item>
                  <el-dropdown-item command="logout" divided>
                    <el-icon><SwitchButton /></el-icon>退出登录
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </template>

          <template v-else>
            <router-link to="/auth/login" class="login-btn">登录</router-link>
            <router-link to="/auth/register" class="register-btn">注册</router-link>
          </template>
        </div>
      </div>
    </header>

    <main id="app-content" class="portal-main" tabindex="-1">
      <router-view v-slot="{ Component, route }">
        <transition name="page-fade">
          <component :is="Component" :key="route.matched[1]?.path || route.fullPath" />
        </transition>
      </router-view>
    </main>

    <CustomerServiceWidget />

    <footer class="portal-footer">
      <div class="portal-container footer-main">
        <div class="footer-brand-block">
          <router-link to="/app/home" class="footer-brand">
            <span class="footer-brand-logo">饿</span>
            <span>小饿点餐</span>
          </router-link>
          <p>让每一餐，都更简单。</p>
        </div>

        <nav class="footer-groups" aria-label="底部导航">
          <div class="footer-group">
            <span class="footer-group-title">点餐服务</span>
            <router-link to="/app/home">点餐首页</router-link>
            <router-link to="/app/merchants">浏览商家</router-link>
            <router-link to="/app/seckill">限时秒杀</router-link>
            <router-link to="/app/coupon">领券中心</router-link>
          </div>

          <div class="footer-group">
            <span class="footer-group-title">个人中心</span>
            <router-link to="/app/orders">订单中心</router-link>
            <router-link to="/app/reviews">我的评价</router-link>
            <router-link to="/app/wallet">我的钱包</router-link>
            <router-link to="/app/points">积分中心</router-link>
            <router-link to="/app/settings">账户设置</router-link>
          </div>

          <div class="footer-group">
            <span class="footer-group-title">平台入口</span>
            <router-link to="/app/merchant-apply">商家入驻</router-link>
            <router-link to="/">项目主页</router-link>
            <router-link to="/#arch">架构设计</router-link>
            <router-link to="/#tech">技术栈</router-link>
          </div>
        </nav>
      </div>

      <div class="portal-container footer-meta">
        <span>© 2026 小饿点餐</span>
        <div class="footer-meta-right">
          <span>FoodOrder Platform</span>
          <span class="footer-meta-divider" aria-hidden="true"></span>
          <span>Spring Cloud · Vue 3</span>
        </div>
      </div>
    </footer>
  </div>
</template>

<script setup>
import MerchantChatBell from '@/components/business/MerchantChatBell.vue'
import { computed, defineAsyncComponent, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { logoutCurrentSession } from '@/utils/authSession'
import { useUserStore } from '@/stores/user'
import { useCartStore } from '@/stores/cart'
import { isDark, toggleTheme } from '@/utils/theme'
import NotificationBell from '@/components/business/NotificationBell.vue'
// 异步加载：客服挂件依赖 marked + dompurify（~68KB），默认收起时不需要，
// 静态导入会把它们拖进首屏关键路径
const CustomerServiceWidget = defineAsyncComponent(
  () => import('@/components/business/CustomerServiceWidget.vue')
)

const router = useRouter()
const userStore = useUserStore()
const cartStore = useCartStore()

const navItems = [
  { path: '/app/home', label: '首页' },
  { path: '/app/merchants', label: '商家' },
  { path: '/app/seckill', label: '秒杀' },
  { path: '/app/coupon', label: '领券' },
  { path: '/app/orders', label: '订单' },
  { path: '/app/messages', label: '商家消息' }
]

const isRealUser = computed(() => !!userStore.userInfo && !userStore.isGuest)
const nickname = computed(
  () => userStore.userInfo?.nickname || userStore.userInfo?.username || '用户'
)
const avatarUrl = computed(() => userStore.userInfo?.avatar || '')

onMounted(() => {
  if (isRealUser.value) {
    cartStore.fetchCartList().catch(() => {})
  }
})

watch(isRealUser, (val) => {
  if (val) {
    cartStore.fetchCartList().catch(() => {})
  }
})

async function handleCommand(command) {
  if (command === 'merchant-apply-new') {
    router.push({ path: '/app/merchant-apply', query: { new: '1' } })
    return
  }

  const map = {
    settings: '/app/settings',
    address: '/app/address',
    orders: '/app/orders',
    reviews: '/app/reviews',
    'merchant-apply': '/app/merchant-apply',
    merchant: '/merchant/home'
  }
  if (map[command]) {
    router.push(map[command])
    return
  }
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
.portal-layout {
  min-height: 100vh;
  min-height: 100dvh;
  display: flex;
  flex-direction: column;
  background: var(--bg-page);
}

.portal-nav {
  position: sticky;
  top: 0;
  z-index: 100;
  height: var(--portal-nav-height);
  background: var(--nav-glass);
  backdrop-filter: blur(12px);
  border-bottom: 1px solid var(--gray-200);
}

.nav-inner {
  height: 100%;
  display: flex;
  align-items: center;
  gap: 28px;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
  min-width: 44px;
  min-height: 44px;
}

.brand-logo {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  background: var(--brand-500);
  color: var(--text-inverse);
  border: 1px solid var(--brand-500);
  font-weight: 800;
  font-size: 18px;
  display: grid;
  place-items: center;
  box-shadow: none;
}

.brand-name {
  font-size: 18px;
  font-weight: 700;
  color: var(--gray-900);
}

.nav-links {
  display: flex;
  gap: 4px;
  flex: 1;
  align-self: stretch;
  align-items: stretch;
}

.nav-link {
  position: relative;
  display: flex;
  align-items: center;
  padding: 0 14px;
  font-size: 15px;
  color: var(--gray-700);
  transition: color var(--duration-fast);

  &::after {
    content: '';
    position: absolute;
    left: 14px;
    right: 14px;
    bottom: -1px;
    height: 2px;
    background: var(--brand-500);
    transform: scaleX(0);
    transform-origin: center;
    transition: transform var(--duration-fast) var(--ease-out);
  }

  &:hover {
    color: var(--brand-500);
  }

  &.is-active {
    color: var(--text-brand);
    font-weight: 600;

    &::after {
      transform: scaleX(1);
    }
  }
}

.nav-actions {
  display: flex;
  align-items: center;
  gap: 12px;

  :deep(.notification-button),
  :deep(.chat-bell) {
    width: 44px;
    height: 44px;
    flex-shrink: 0;
    color: var(--text-secondary);
  }
}

.icon-btn {
  width: 44px;
  height: 44px;
  padding: 0;
  border: none;
  border-radius: var(--radius-full);
  display: grid;
  place-items: center;
  background: transparent;
  color: var(--gray-700);
  cursor: pointer;
  transition: color var(--duration-fast), background-color var(--duration-fast);

  &:hover {
    color: var(--brand-500);
    background: var(--brand-50);
  }

  &:focus {
    background: transparent;
  }

  &:focus-visible {
    color: var(--brand-500);
    outline: 2px solid var(--brand-400);
    outline-offset: 2px;
  }
}

.user-chip {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 10px 4px 4px;
  border-radius: var(--radius-full);
  cursor: pointer;
  min-height: 44px;
  color: var(--gray-700);
  transition: background var(--duration-fast);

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
  max-width: 96px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 14px;
}

.login-btn {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding: 7px 18px;
  border-radius: var(--radius-sm);
  font-size: 14px;
  color: var(--gray-700);
  border: 1px solid var(--gray-300);
  transition: color var(--duration-fast), border-color var(--duration-fast),
    background-color var(--duration-fast);

  &:hover {
    color: var(--brand-500);
    border-color: var(--brand-400);
  }
}

.register-btn {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding: 7px 18px;
  border-radius: var(--radius-sm);
  font-size: 14px;
  font-weight: 600;
  color: var(--action-primary-text);
  background: var(--action-primary-bg);
  box-shadow: none;
  transition: background var(--duration-fast);

  &:hover {
    background: var(--action-primary-bg);
    filter: brightness(0.92);
  }
}

.portal-main {
  position: relative;
  flex: 1 0 auto;
  min-height: calc(100dvh - var(--portal-nav-height) + 24px);
}

.portal-footer {
  flex-shrink: 0;
  margin-top: auto;
  border-top: 1px solid var(--border-subtle);
  background: var(--portal-footer-bg);
  color: var(--text-secondary);
  font-size: 13px;
}

.footer-main {
  display: grid;
  grid-template-columns: minmax(240px, 0.9fr) minmax(0, 1.8fr);
  align-items: start;
  gap: clamp(56px, 8vw, 112px);
  padding-top: 44px;
  padding-bottom: 40px;
}

.footer-brand-block {
  max-width: 280px;
}

.footer-brand-block p {
  margin-top: 12px;
  color: var(--text-secondary);
  line-height: 1.8;
}

.footer-brand {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  min-height: 44px;
  color: var(--text-primary);
  font-size: 16px;
  font-weight: 700;
}

.footer-brand-logo {
  width: 32px;
  height: 32px;
  display: grid;
  place-items: center;
  flex-shrink: 0;
  border-radius: 9px;
  background: var(--brand-500);
  color: var(--text-inverse);
  font-size: 16px;
  font-weight: 800;
}

.footer-groups {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 32px;
}

.footer-group {
  display: flex;
  flex-direction: column;
  align-items: flex-start;

  a {
    min-height: 44px;
    display: inline-flex;
    align-items: center;
    color: var(--text-secondary);
    font-size: 13px;
    transition: color var(--duration-fast) var(--ease-out),
      transform var(--duration-fast) var(--ease-out);

    &:hover {
      color: var(--brand-600);
      transform: translateX(2px);
    }

    &.router-link-active {
      color: var(--text-primary);
      font-weight: 600;
    }
  }
}

.footer-group-title {
  margin-bottom: 12px;
  color: var(--text-primary);
  font-size: 12px;
  font-weight: 700;
}

.footer-meta {
  min-height: 60px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  border-top: 1px solid var(--border-default);
  color: var(--text-secondary);
}

.footer-meta-right {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 12px;
  font-family: var(--font-mono);
  font-size: 11px;
}

.footer-meta-divider {
  width: 1px;
  height: 12px;
  background: var(--border-default);
}

@media (max-width: 1023px) {
  .portal-nav {
    height: auto;
  }

  .nav-inner {
    flex-wrap: wrap;
    gap: 8px 12px;
    padding-top: 8px;
    padding-bottom: 8px;
  }

  .nav-links {
    order: 3;
    flex: 0 0 100%;
    justify-content: space-between;
    align-items: stretch;
    gap: 2px;
  }

  .nav-link {
    min-height: 44px;
    flex: 1;
    display: grid;
    place-items: center;
    padding: 6px 8px;
    font-size: 14px;
    white-space: nowrap;

    &::after {
      left: 8px;
      right: 8px;
      bottom: 0;
    }
  }

  .nav-actions {
    margin-left: auto;
    gap: 4px;
  }

  .icon-btn {
    width: 44px;
    height: 44px;
  }

  .user-chip {
    min-height: 44px;
  }

}

@media (max-width: 768px) {

  .footer-main {
    grid-template-columns: 1fr;
    align-items: start;
    gap: 32px;
    padding-top: 36px;
    padding-bottom: 32px;
  }

  .footer-brand-block {
    max-width: none;
  }

  .footer-meta {
    min-height: 68px;
    flex-direction: column;
    align-items: flex-start;
    justify-content: center;
    gap: 6px;
  }
}

@media (max-width: 520px) {
  .brand-name,
  .user-name {
    display: none;
  }

  .user-chip {
    gap: 3px;
    padding-right: 4px;
  }

  .footer-groups {
    grid-template-columns: 1fr;
    gap: 24px;
  }

  .footer-group a {
    min-height: 44px;
  }

  .footer-meta-right {
    justify-content: flex-start;
  }
}
</style>
