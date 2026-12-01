import { createRouter, createWebHistory } from 'vue-router'
import { getToken, hasRealAuthToken, isValidAppToken, removeToken } from '@/utils/auth'
import { useUserStore } from '@/stores/user'
import { getGuestToken } from '@/api/auth'
import { getDefaultRouteByRole } from '@/utils/routeRole'

import PortalLayout from '@/layouts/PortalLayout.vue'
import ConsoleLayout from '@/layouts/ConsoleLayout.vue'

const routes = [
  // ---------- 门户（公开） ----------
  {
    path: '/',
    name: 'portal-home',
    component: () => import('@/views/portal/HomeView.vue'),
    meta: { title: '小饿点餐 · 外卖微服务平台' }
  },

  // ---------- 认证 ----------
  {
    path: '/auth',
    component: () => import('@/layouts/AuthLayout.vue'),
    children: [
      {
        path: '',
        redirect: '/auth/login'
      },
      {
        path: 'login',
        name: 'login',
        component: () => import('@/views/auth/LoginView.vue'),
        meta: { title: '登录', authTitle: '欢迎回来', authSubtitle: '登录后继续你的美味之旅' }
      },
      {
        path: 'register',
        name: 'register',
        component: () => import('@/views/auth/RegisterView.vue'),
        meta: { title: '注册', authTitle: '创建账号', authSubtitle: '注册即可下单点餐，还能申请商家入驻' }
      },
      {
        path: 'forgot-password',
        name: 'forgot-password',
        component: () => import('@/views/auth/ForgotPassword.vue'),
        meta: { title: '找回密码', authTitle: '找回密码', authSubtitle: '通过注册手机号重置登录密码' }
      }
    ]
  },
  // 旧路径兼容
  { path: '/login', redirect: '/auth/login' },
  { path: '/register', redirect: '/auth/register' },

  // ---------- C 端（门户式布局） ----------
  {
    path: '/app',
    component: PortalLayout,
    meta: { requiresAuth: true, role: 'USER' },
    children: [
      { path: '', redirect: '/app/home' },
      { path: 'messages/:id?', name: 'app-merchant-messages', component: () => import('@/views/common/MerchantChat.vue'), meta: { title: '商家消息', requiresRealAuth: true } },
      {
        path: 'home',
        name: 'app-home',
        component: () => import('@/views/app/AppHome.vue'),
        meta: { title: '首页' }
      },
      {
        path: 'guest-notice',
        name: 'guest-notice',
        component: () => import('@/views/app/GuestNotice.vue'),
        meta: { title: '需要登录' }
        // 注意：不加 requiresRealAuth，游客可以访问此页
      },
      {
        path: 'merchants',
        name: 'app-merchants',
        component: () => import('@/views/app/MerchantList.vue'),
        meta: { title: '商家列表' }
      },
      {
        path: 'merchant/:id',
        name: 'app-merchant-detail',
        component: () => import('@/views/app/MerchantDetail.vue'),
        meta: { title: '店铺点餐' }
      },
      {
        path: 'cart',
        name: 'app-cart',
        component: () => import('@/views/app/CartView.vue'),
        meta: { title: '购物车', requiresRealAuth: true }
      },
      {
        path: 'orders',
        name: 'app-orders',
        component: () => import('@/views/app/OrderList.vue'),
        meta: { title: '我的订单', requiresRealAuth: true }
      },
      {
        path: 'orders/:id',
        name: 'app-order-detail',
        component: () => import('@/views/app/OrderDetail.vue'),
        meta: { title: '订单详情', requiresRealAuth: true }
      },
      {
        path: 'orders/:id/review',
        name: 'app-order-review',
        component: () => import('@/views/app/ReviewCreate.vue'),
        meta: { title: '晒单评价', requiresRealAuth: true }
      },
      {
        path: 'seckill',
        name: 'app-seckill',
        component: () => import('@/views/app/SeckillCenter.vue'),
        meta: { title: '限时秒杀' }
      },
      {
        path: 'coupon',
        component: () => import('@/views/app/coupon/CouponCenter.vue'),
        meta: { title: '领券中心', requiresRealAuth: true },
        redirect: '/app/coupon/available',
        children: [
          {
            path: 'available',
            name: 'app-coupon-available',
            component: () => import('@/views/app/coupon/Available.vue'),
            meta: { title: '去领券', requiresRealAuth: true }
          },
          {
            path: 'my',
            name: 'app-coupon-my',
            component: () => import('@/views/app/coupon/MyCoupons.vue'),
            meta: { title: '我的卡包', requiresRealAuth: true }
          },
          {
            path: 'activities',
            name: 'app-coupon-activities',
            component: () => import('@/views/app/coupon/Activities.vue'),
            meta: { title: '进行中的活动', requiresRealAuth: true }
          }
        ]
      },
      {
        path: 'points',
        name: 'app-points',
        component: () => import('@/views/app/PointCenter.vue'),
        meta: { title: '积分中心', requiresRealAuth: true }
      },
      {
        path: 'wallet',
        name: 'app-wallet',
        component: () => import('@/views/app/WalletCenter.vue'),
        meta: { title: '我的钱包', requiresRealAuth: true }
      },
      {
        path: 'reviews',
        name: 'app-reviews',
        component: () => import('@/views/app/ReviewList.vue'),
        meta: { title: '我的评价', requiresRealAuth: true }
      },
      {
        path: 'address',
        component: () => import('@/views/app/address/AddressManage.vue'),
        meta: { title: '收货地址', requiresRealAuth: true },
        children: [
          {
            path: '',
            name: 'app-address-list',
            component: () => import('@/views/app/address/AddressList.vue'),
            meta: { title: '收货地址', requiresRealAuth: true }
          },
          {
            path: 'add',
            name: 'app-address-add',
            component: () => import('@/views/app/address/AddressForm.vue'),
            meta: { title: '新增地址', requiresRealAuth: true }
          },
          {
            path: 'edit/:id',
            name: 'app-address-edit',
            component: () => import('@/views/app/address/AddressForm.vue'),
            meta: { title: '编辑地址', requiresRealAuth: true }
          }
        ]
      },
      {
        path: 'settings',
        component: () => import('@/views/app/settings/UserSettings.vue'),
        meta: { title: '个人设置', requiresRealAuth: true },
        redirect: '/app/settings/profile',
        children: [
          {
            path: 'profile',
            name: 'app-settings-profile',
            component: () => import('@/views/app/settings/Profile.vue'),
            meta: { title: '基本信息', requiresRealAuth: true }
          },
          {
            path: 'password',
            name: 'app-settings-password',
            component: () => import('@/views/app/settings/Password.vue'),
            meta: { title: '修改密码', requiresRealAuth: true }
          },
          {
            path: 'phone',
            name: 'app-settings-phone',
            component: () => import('@/views/app/settings/Phone.vue'),
            meta: { title: '手机绑定', requiresRealAuth: true }
          }
        ]
      },
      {
        path: 'merchant-apply',
        name: 'app-merchant-apply',
        component: () => import('@/views/app/MerchantApply.vue'),
        meta: { title: '商家入驻', requiresRealAuth: true }
      }
    ]
  },

  // ---------- 商家工作台 ----------
  {
    path: '/merchant',
    component: ConsoleLayout,
    meta: { requiresAuth: true, role: 'MERCHANT' },
    children: [
        { path: '', redirect: '/merchant/home' },
        { path: 'fulfillment-exceptions', name: 'merchant-fulfillment-exceptions', component: () => import('@/views/common/FulfillmentExceptionWorkbench.vue'), meta: { title: '履约异常待办', icon: 'List' } },
      { path: 'messages/:id?', name: 'merchant-customer-messages', component: () => import('@/views/common/MerchantChat.vue'), meta: { title: '客户消息' } },
      { path: 'after-sales', name: 'merchant-after-sales', component: () => import('@/views/common/AfterSaleWorkbench.vue'), meta: { title: '售后待办', icon: 'Service' } },
      {
        path: 'home',
        name: 'merchant-home',
        component: () => import('@/views/merchant/MerchantHome.vue'),
        meta: { title: '工作台', icon: 'Odometer' }
      },
      {
        path: 'orders',
        name: 'merchant-orders',
        component: () => import('@/views/merchant/OrderManage.vue'),
        meta: { title: '订单处理', icon: 'List' }
      },
      {
        path: 'orders/:id',
        name: 'merchant-order-detail',
        component: () => import('@/views/merchant/OrderDetail.vue'),
        meta: { title: '订单详情', hidden: true }
      },
      {
        path: 'dish',
        name: 'merchant-dish',
        component: () => import('@/views/merchant/DishManage.vue'),
        meta: { title: '菜品管理', icon: 'KnifeFork' }
      },
      {
        path: 'shop',
        name: 'merchant-shop',
        component: () => import('@/views/merchant/ShopManage.vue'),
        meta: { title: '店铺管理', icon: 'Shop' }
      },
      {
        path: 'marketing',
        name: 'merchant-marketing',
        component: () => import('@/views/merchant/MarketingManage.vue'),
        meta: { title: '营销管理', icon: 'Present' }
      },
      {
        path: 'seckill',
        name: 'merchant-seckill',
        component: () => import('@/views/merchant/SeckillManage.vue'),
        meta: { title: '秒杀管理', icon: 'Timer' }
      },
      {
        path: 'reviews',
        name: 'merchant-reviews',
        component: () => import('@/views/merchant/MerchantReviewManage.vue'),
        meta: { title: '评价管理', icon: 'ChatDotRound' }
      },
      {
        path: 'statistics',
        name: 'merchant-statistics',
        component: () => import('@/views/merchant/MerchantStatistics.vue'),
        meta: { title: '数据统计', icon: 'TrendCharts' }
      },
      {
        path: 'settlement',
        name: 'merchant-settlement',
        component: () => import('@/views/merchant/MerchantSettlement.vue'),
        meta: { title: '资金结算', icon: 'Wallet' }
      }
    ]
  },

  // ---------- 平台运营后台 ----------
  {
    path: '/admin',
    component: ConsoleLayout,
    meta: { requiresAuth: true, role: 'ADMIN' },
    children: [
        { path: '', redirect: '/admin/home' },
        { path: 'fulfillment-exceptions', name: 'admin-fulfillment-exceptions', component: () => import('@/views/common/FulfillmentExceptionWorkbench.vue'), meta: { title: '履约异常待办', icon: 'List' } },
      { path: 'after-sales', name: 'admin-after-sales', component: () => import('@/views/common/AfterSaleWorkbench.vue'), meta: { title: '售后工作台', icon: 'Service' } },
      {
        path: 'home',
        name: 'admin-home',
        component: () => import('@/views/admin/AdminHome.vue'),
        meta: { title: '运营驾驶舱', icon: 'DataBoard' }
      },
      {
        path: 'users',
        name: 'admin-users',
        component: () => import('@/views/admin/UserManage.vue'),
        meta: { title: '用户管理', icon: 'User' }
      },
      {
        path: 'merchant',
        name: 'admin-merchant',
        component: () => import('@/views/admin/MerchantManage.vue'),
        meta: { title: '商家管理', icon: 'Shop' }
      },
      {
        path: 'orders',
        name: 'admin-orders',
        component: () => import('@/views/admin/OrderManage.vue'),
        meta: { title: '订单监管', icon: 'List' }
      },
      {
        path: 'orders/:id',
        name: 'admin-order-detail',
        component: () => import('@/views/admin/OrderDetail.vue'),
        meta: { title: '订单详情', hidden: true }
      },
      {
        path: 'coupon',
        name: 'admin-coupon',
        component: () => import('@/views/admin/CouponManage.vue'),
        meta: { title: '优惠券管理', icon: 'Ticket' }
      },
      {
        path: 'activity',
        name: 'admin-activity',
        component: () => import('@/views/admin/ActivityManage.vue'),
        meta: { title: '满减活动', icon: 'Present' }
      },
      {
        path: 'seckill-review',
        name: 'admin-seckill-review',
        component: () => import('@/views/admin/SeckillReview.vue'),
        meta: { title: '秒杀审核', icon: 'Timer' }
      },
      {
        path: 'points',
        name: 'admin-points',
        component: () => import('@/views/admin/PointExchangeManage.vue'),
        meta: { title: '积分兑换', icon: 'Coin' }
      },
      {
        path: 'settlement',
        name: 'admin-settlement',
        component: () => import('@/views/admin/SettlementManage.vue'),
        meta: { title: '结算审核', icon: 'Wallet' }
      },
      {
        path: 'reviews',
        name: 'admin-reviews',
        component: () => import('@/views/admin/ReviewManage.vue'),
        meta: { title: '评价管理', icon: 'ChatDotRound' }
      }
    ]
  },

  // 会话服务临时不可用时保留凭据，提供无需鉴权即可显示的重试入口。
  {
    path: '/session-unavailable',
    name: 'session-unavailable',
    component: () => import('@/views/common/SessionUnavailable.vue'),
    meta: { title: '会话暂不可用' }
  },

  // ---------- 404 ----------
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/common/NotFound.vue'),
    meta: { title: '页面不存在' }
  }
]

import { bootstrapAuth } from '@/utils/authSession'

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior(to, from, savedPosition) {
    if (to.hash) {
      const target = document.getElementById(to.hash.slice(1))
      const top = target ? parseFloat(getComputedStyle(target).scrollMarginTop) || 72 : 72
      const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
      return { el: to.hash, behavior: reduced ? 'auto' : 'smooth', top }
    }
    return savedPosition || { top: 0 }
  }
})

router.beforeEach(async (to, from, next) => {
  const userStore = useUserStore()
  userStore.initAuthSessionListeners()

  // 重试页不能再次触发恢复请求，否则首次打开就会陷入重定向循环。
  if (to.name === 'session-unavailable') {
    next()
    return
  }

  const handleSessionFailure = (error) => {
    const httpStatus = Number(error?.response?.status ?? error?.status)
    const status = httpStatus >= 400 ? httpStatus : Number(error?.code)
    if (status === 401 || status === 403) {
      userStore.logout()
      if (to.name === 'login') next()
      else next({ path: '/auth/login', query: { redirect: to.fullPath }, replace: true })
      return
    }
    // 尚未确认当前角色时不能放行受保护页面，但也不能因 503/超时清空凭据。
    next({ name: 'session-unavailable', query: { redirect: to.fullPath }, replace: true })
  }

  // 启动/路由前置会话恢复：优先尝试通过 refresh cookie 唤醒会话，避免误判降级为游客
  try {
    await bootstrapAuth()
  } catch (error) {
    if (to.meta.requiresAuth || to.name === 'login') handleSessionFailure(error)
    else next() // 公开门户仍可访问；本轮不删除旧 token，也不申请游客 token。
    return
  }

  let token = getToken()

  if (token && !isValidAppToken(token)) {
    removeToken()
    token = null
  }

  // ① 没有任何 Token：静默申请游客 Token，无感知进入页面
  if (!token) {
    try {
      const res = await getGuestToken()
      if (res.code === 200 && res.data) {
        userStore.setGuestToken(res.data)
        token = res.data
      }
    } catch (e) {
      // 游客 token 申请失败（网络问题等），降级跳登录页
      if (to.meta.requiresAuth) {
        next('/auth/login')
        return
      }
    }
  }

  if (to.meta.requiresAuth) {
    // ② requiresRealAuth：游客不允许访问，跳转到提示页（而非登录页）
    if (to.meta.requiresRealAuth && userStore.isGuest) {
      next({ name: 'guest-notice', query: { from: to.fullPath } })
      return
    }

    // 游客 token 满足 requiresAuth，继续加载
    const currentToken = getToken()
    if (hasRealAuthToken(currentToken) && !userStore.userInfo) {
      try {
        await userStore.fetchUserInfo()
      } catch (error) {
        handleSessionFailure(error)
        return
      }
    }

    const userRole = userStore.userInfo?.role
    const requiredRole = to.meta.role

    // ADMIN 路由：必须是 ADMIN role
    if (requiredRole === 'ADMIN' && userRole !== 'ADMIN') {
      next(getDefaultRouteByRole(userRole, { hasApprovedMerchant: userStore.hasApprovedMerchant }))
      return
    }

    // MERCHANT 路由：游客跳转到提示页
    if (requiredRole === 'MERCHANT') {
      if (userStore.isGuest) {
        next({ name: 'guest-notice', query: { from: to.fullPath } })
        return
      }
      if (userRole === 'ADMIN') {
        next(getDefaultRouteByRole(userRole, { hasApprovedMerchant: userStore.hasApprovedMerchant }))
        return
      }
      if (userRole !== 'MERCHANT' && !userStore.hasApprovedMerchant) {
        next('/app/home')
        return
      }
    }

    // USER 路由：ADMIN 跳转到自己的首页
    if (requiredRole === 'USER' && userRole === 'ADMIN') {
      next(getDefaultRouteByRole(userRole, { hasApprovedMerchant: userStore.hasApprovedMerchant }))
      return
    }
  }

  // ③ 已登录（非游客）访问登录页：自动跳转到角色首页
  if (to.name === 'login' && hasRealAuthToken(token)) {
    if (!userStore.userInfo) {
      try {
        await userStore.fetchUserInfo()
      } catch (error) {
        handleSessionFailure(error)
        return
      }
    }
    const role = userStore.userInfo?.role
    next(getDefaultRouteByRole(role, { hasApprovedMerchant: userStore.hasApprovedMerchant }))
    return
  }

  next()
})

router.afterEach((to) => {
  const base = '小饿点餐'
  document.title = to.meta.title && to.name !== 'portal-home' ? `${to.meta.title} · ${base}` : `${base} · 外卖微服务平台`
})

export default router
