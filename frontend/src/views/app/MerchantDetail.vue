<template>
  <div ref="merchantPageRef" class="merchant-detail-page">
    <!-- 店铺头部 -->
    <section v-if="!loadError" class="shop-header">
      <div class="portal-container header-inner">
        <div class="shop-main-content">
          <div class="shop-logo">
            <el-image v-if="merchant.shopLogo" :src="merchant.shopLogo" :alt="merchant.shopName" fit="cover" class="logo-img"><template #error><span class="logo-placeholder"><el-icon aria-hidden="true"><Shop /></el-icon></span></template></el-image>
            <span v-else class="logo-placeholder">
              <el-icon :size="40"><Shop /></el-icon>
            </span>
          </div>
          <div class="shop-info">
            <div class="shop-name-row">
              <h1>{{ merchant.shopName || '加载中…' }}</h1>
              <span v-if="merchant.id && !loading && merchant.isOpen !== 0" class="badge badge-open">营业中</span>
              <span v-else-if="merchant.id && !loading" class="badge badge-closed">已打烊</span>
            </div>
            <div class="shop-meta">
              <span class="meta-item rating">
                <el-icon><StarFilled /></el-icon>
                {{ merchant.rating && Number(merchant.rating) > 0 ? Number(merchant.rating).toFixed(1) : '暂无评价' }}
              </span>
              <span class="meta-item">
                <el-icon><Location /></el-icon>{{ merchant.address || '暂未提供地址' }}
              </span>
              <span class="meta-item">
                <el-icon><Phone /></el-icon>联系电话请点击「联系商家」
              </span>
            </div>
            <MerchantLocationView v-if="merchant.id" :merchant="merchant" />
            <p v-if="merchant.description" class="shop-desc">{{ merchant.description }}</p>

            <!-- 商家专属优惠券与满减活动栏 -->
            <div v-if="coupons.length || activities.length" class="shop-promos">
            <!-- 满减活动说明 -->
            <div v-if="activities.length" class="promo-ladder-row">
              <span class="promo-badge ladder-badge">满减</span>
              <span class="promo-text">{{ formatActivitiesText(activities) }}</span>
            </div>

            <!-- 商家优惠券横向领取列表 -->
            <div v-if="coupons.length" class="coupon-pill-list">
              <div
                v-for="coupon in coupons"
                :key="coupon.id"
                class="merchant-coupon-pill"
                :class="{
                  'is-received': coupon.received || receivedCouponIds.has(coupon.id),
                  'is-soldout': isCouponSoldOut(coupon)
                }"
                :title="coupon.received || receivedCouponIds.has(coupon.id) ? '已领取该券' : isCouponSoldOut(coupon) ? '券已被抢光' : '点击领取优惠券'"
              >
                <div class="coupon-left">
                  <span class="coupon-val">
                    <template v-if="coupon.type === 'DISCOUNT'">{{ formatDiscount(coupon.value) }}折</template>
                    <template v-else><small>¥</small>{{ coupon.value }}</template>
                  </span>
                  <span class="coupon-cond">
                    {{ coupon.minAmount > 0 ? `满${coupon.minAmount}可用` : '无门槛' }}
                  </span>
                </div>
                <div class="coupon-divider"></div>
                <button
                  type="button"
                  class="coupon-btn"
                  :aria-label="`领取${coupon.name || '店铺优惠券'}`"
                  @click="handleReceiveCoupon(coupon)"
                  :disabled="coupon.received || receivedCouponIds.has(coupon.id) || isCouponSoldOut(coupon) || receivingCouponId === coupon.id"
                >
                  <el-icon v-if="receivingCouponId === coupon.id" class="is-loading"><Loading /></el-icon>
                  <template v-else-if="coupon.received || receivedCouponIds.has(coupon.id)">已领</template>
                  <template v-else-if="isCouponSoldOut(coupon)">抢光</template>
                  <template v-else>领取</template>
                </button>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!-- 头部右侧操作区：突出大号联系商家 -->
      <div v-if="merchant.id" class="shop-actions">
          <MerchantContactDialog
            :merchant-id="merchant.id"
            :merchant-name="merchant.shopName"
          >
            <template #default="{ open }">
              <button
                type="button"
                class="merchant-contact-btn-prominent"
                title="联系商家沟通菜品或配送"
                @click="open"
              >
                <el-icon :size="17" class="btn-phone-icon"><PhoneFilled /></el-icon>
                <span>联系商家</span>
              </button>
            </template>
          </MerchantContactDialog>
        </div>
      </div>
    </section>

    <!-- 点餐区 -->
    <section class="portal-container order-area">
      <AsyncState v-if="loading || loadError" class="menu-state" :loading="loading" :error="loadError" title="店铺菜单暂不可用" loading-text="菜单加载中" @retry="loadData" />

      <template v-else-if="dishGroups.length">
        <!-- 分类导航 -->
        <aside ref="categoryNavRef" class="category-nav">
          <button
            v-for="group in dishGroups"
            :key="group.name"
            type="button"
            class="category-item"
            :class="{ active: activeCategory === group.name }"
            :aria-pressed="activeCategory === group.name"
            @click="scrollToCategory(group.name)"
          >
            {{ group.name }}
            <span class="cat-count">{{ group.dishes.length }}</span>
          </button>
        </aside>

        <!-- 菜品列表 -->
        <div class="dish-sections">
          <div
            v-for="group in dishGroups"
            :key="group.name"
            :ref="(el) => setSectionRef(group.name, el)"
            class="dish-section"
          >
            <div class="section-title">
              <span class="title-bar"></span>
              <h2>{{ group.name }}</h2>
            </div>

            <div class="dish-grid">
              <div v-for="dish in group.dishes" :key="dish.id" class="dish-card">
                <div class="dish-cover">
                  <el-image v-if="dish.image" :src="dish.image" :alt="dish.name" fit="cover" class="dish-img" lazy><template #error><div class="dish-placeholder" role="img" :aria-label="`${dish.name}暂无图片`"><el-icon aria-hidden="true"><Food /></el-icon></div></template></el-image>
                  <div v-else class="dish-placeholder">
                    <el-icon :size="32" aria-hidden="true"><Food /></el-icon>
                  </div>
                  <span v-if="isDishSoldOut(dish)" class="soldout-mask">已售罄</span>
                </div>
                <div class="dish-body">
                  <h3 :title="dish.name">{{ dish.name }}</h3>
                  <p class="dish-desc">{{ dish.description || '营养美味，快来品尝！' }}</p>
                  <div class="dish-stats">
                    <span>月售 {{ dish.sales || 0 }}</span>
                    <span class="divider">·</span>
                    <span>库存 {{ dish.stock || 0 }}</span>
                  </div>
                  <div class="dish-bottom">
                    <div class="price-wrap">
                      <span class="price">¥{{ dish.price }}</span>
                      <span v-if="dish.originalPrice" class="original-price">¥{{ dish.originalPrice }}</span>
                    </div>
                    <button
                      type="button"
                      class="add-btn"
                      :class="{ disabled: merchant.isOpen === 0 || isDishSoldOut(dish) }"
                      :disabled="merchant.isOpen === 0 || isDishSoldOut(dish) || addingDishId !== null"
                      :aria-busy="addingDishId === dish.id"
                      :aria-label="hasDishSkus(dish) ? `选择${dish.name}的规格` : `将${dish.name}加入购物车`"
                      @click="openAddDialog(dish)"
                    >
                      <template v-if="addingDishId === dish.id">添加中</template>
                      <template v-else-if="hasDishSkus(dish)">选规格</template>
                      <el-icon v-else><Plus /></el-icon>
                    </button>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>
      </template>

      <el-empty v-else description="该店铺还没有上架菜品" />
    </section>

    <section class="portal-container merchant-reviews" aria-labelledby="merchant-reviews-title">
      <div class="section-title">
        <span class="title-bar"></span>
        <h2 id="merchant-reviews-title">顾客评价</h2>
        <span v-if="!reviewsLoading && !reviewsError" class="review-count">最近 {{ reviewList.length }} 条</span>
      </div>

      <AsyncState
        v-if="reviewsLoading || reviewsError"
        :loading="reviewsLoading"
        :error="reviewsError"
        title="评价加载失败"
        loading-text="评价加载中"
        @retry="loadReviews"
      />
      <el-empty v-else-if="reviewList.length === 0" description="该店铺暂无顾客评价" />
      <div v-else class="merchant-review-list">
        <article v-for="item in reviewList" :key="item.id" class="merchant-review-card">
          <header class="merchant-review-head">
            <div class="review-author">
              <el-avatar :size="36" :src="item.avatar || ''">{{ (item.nickname || '匿').charAt(0) }}</el-avatar>
              <div>
                <strong>{{ item.nickname || '匿名顾客' }}</strong>
                <span class="review-time">{{ item.createTime || '' }}</span>
              </div>
            </div>
            <el-rate :model-value="Number(item.rating) || 0" disabled size="small" />
          </header>
          <p class="review-content">{{ item.content || '此顾客未填写评价内容' }}</p>
          <div v-if="item.followUpContent" class="review-follow-up">
            <strong>追加评价</strong>
            <span v-if="item.followUpTime">{{ item.followUpTime }}</span>
            <p>{{ item.followUpContent }}</p>
          </div>
          <div v-if="item.merchantReply" class="review-merchant-reply">
            <strong>商家回复</strong>
            <span v-if="item.merchantReplyTime">{{ item.merchantReplyTime }}</span>
            <p>{{ item.merchantReply }}</p>
          </div>
        </article>
      </div>
    </section>

    <!-- 悬浮购物车入口 -->
    <button v-if="merchant.id && !loadError" type="button" class="floating-cart" @click="goCart">
      <el-badge :value="cartStore.totalCount" :max="99" :hidden="cartStore.totalCount <= 0">
        <el-icon :size="22"><ShoppingCart /></el-icon>
      </el-badge>
      <span>{{ pricingV2Enabled ? '去购物车确认费用' : '去购物车结算' }}</span>
    </button>

    <!-- SKU 规格选择弹窗（基于 AppDialog 重构，杜绝页面抖动与左移） -->
    <AppDialog
      v-model="skuDialogVisible"
      :title="currentDish?.name || '选择规格'"
      :subtitle="currentDish?.description || '请选择您喜爱的规格与口味搭配'"
      :icon="Food"
      width="460px"
      confirm-text="加入购物车"
      :confirm-loading="addingDishId === currentDish?.id"
      :confirm-disabled="!selectedSku || selectedSku.stock <= 0 || addingDishId !== null"
      @confirm="confirmAddSku"
    >
      <div class="sku-dialog-container">
        <!-- 规格选项组 -->
        <div v-for="group in currentDishSpecGroups" :key="group.name" class="spec-group">
          <div class="spec-label">{{ group.name }}</div>
          <div class="spec-options">
            <button
              v-for="option in group.options || []"
              :key="option.name"
              type="button"
              class="spec-option-pill"
              :class="{ 'is-selected': selectedSpecs[group.name] === option.name }"
              :aria-pressed="selectedSpecs[group.name] === option.name"
              @click="selectedSpecs[group.name] = option.name"
            >
              {{ option.name }}
            </button>
          </div>
        </div>

        <!-- 底部已选预览与价格卡片 -->
        <div class="sku-preview-card">
          <div class="sku-preview-info">
            <div class="sku-selected-summary">
              <span class="label">已选规格：</span>
              <span class="value">{{ selectedSkuSummary || '—' }}</span>
            </div>
            <div v-if="!selectedSku" class="sku-status-notice is-error">
              当前规格组合暂不可售
            </div>
            <div v-else-if="selectedSku.stock <= 5 && selectedSku.stock > 0" class="sku-status-notice is-warning">
              仅剩 {{ selectedSku.stock }} 份
            </div>
            <div v-else-if="selectedSku.stock <= 0" class="sku-status-notice is-error">
              该规格已售罄
            </div>
          </div>
          <div class="sku-price-display">
            <span class="currency">¥</span>
            <span class="amount">{{ selectedSku?.price ?? currentDish?.price ?? '0' }}</span>
          </div>
        </div>
      </div>
    </AppDialog>
  </div>
</template>

<script setup>
import MerchantContactDialog from '@/components/business/MerchantContactDialog.vue'
import MerchantLocationView from '@/components/business/MerchantLocationView.vue'
import { usesQuotedCheckout } from '@/utils/orderQuote'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AppDialog from '@/components/common/AppDialog.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { StarFilled, Location, Phone, PhoneFilled, Plus, ShoppingCart, Shop, Food, Loading } from '@element-plus/icons-vue'
import { getUserMerchantDetail, getUserMerchantDishList } from '@/api/userMerchant'
import { getMerchantAvailableCoupons, receiveCoupon, getActiveActivities } from '@/api/coupon'
import { getMerchantReviews } from '@/api/review'
import { useUserStore } from '@/stores/user'
import { useCartStore } from '@/stores/cart'
import {
  hasDishSkus,
  createDefaultSpecSelection,
  findMatchedSku,
  formatSkuSelectionText
} from '@/utils/dishSku'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const cartStore = useCartStore()
const pricingV2Enabled = computed(() => usesQuotedCheckout(import.meta.env.VITE_ORDER_PRICING_V2_ENABLED,
  import.meta.env.VITE_ORDER_PRICING_V2_MERCHANT_IDS, route.params.id))

const loading = ref(true)
const loadError = ref('')
const merchant = ref({})
const dishList = ref([])
const reviewList = ref([])
const reviewsLoading = ref(true)
const reviewsError = ref('')
const coupons = ref([])
const activities = ref([])
const receivingCouponId = ref(null)
const receivedCouponIds = ref(new Set())

const skuDialogVisible = ref(false)
const currentDish = ref(null)
const selectedSpecs = ref({})
const addingDishId = ref(null)

const activeCategory = ref('')
const merchantPageRef = ref(null)
const categoryNavRef = ref(null)
const sectionRefs = {}
let scrollFrame = 0
let scrollSpyBound = false
let layoutResizeFrame = 0
let layoutResizeBound = false
let layoutResizeObserver = null
let measuredNavHeight = 68
let measuredCategoryHeight = 0

const isCouponSoldOut = (c) => {
  if (Number(c.totalCount || 0) === 0) return false
  return c.remainCount !== undefined && c.remainCount <= 0
}

const formatDiscount = (val) => {
  const num = Number(val)
  if (isNaN(num)) return val
  if (num > 10) return (num / 10).toFixed(num % 10 === 0 ? 0 : 1)
  return num
}

function formatActivitiesText(acts) {
  if (!acts || !acts.length) return ''
  const texts = []
  for (const act of acts) {
    if (act.rules) {
      try {
        const parsed = typeof act.rules === 'string' ? JSON.parse(act.rules) : act.rules
        if (Array.isArray(parsed)) {
          const ruleStr = parsed.map((r) => `满${r.threshold}减${r.reduce}`).join('，')
          texts.push(ruleStr)
          continue
        }
      } catch {}
    }
    if (act.description) {
      texts.push(act.description)
    } else if (act.name) {
      texts.push(act.name)
    }
  }
  return texts.join('；')
}

async function handleReceiveCoupon(coupon) {
  if (
    coupon.received ||
    receivedCouponIds.value.has(coupon.id) ||
    isCouponSoldOut(coupon) ||
    receivingCouponId.value !== null
  ) {
    return
  }
  if (!requireRealUser('领取优惠券')) return

  receivingCouponId.value = coupon.id
  try {
    const res = await receiveCoupon(coupon.id)
    if (res.code === 200) {
      ElMessage.success(res.message || '优惠券领取成功！')
      receivedCouponIds.value.add(coupon.id)
      coupon.received = true
    } else {
      ElMessage.warning(res.message || '领取失败')
    }
  } catch (error) {
    ElMessage.error(error.message || '领取失败，请稍后重试')
  } finally {
    receivingCouponId.value = null
  }
}

async function loadCouponsAndActivities(merchantId) {
  // 营销接口需要真实用户，进店浏览不能因自动加载优惠信息而触发 401 跳登录。
  if (userStore.isGuest || !userStore.userInfo) {
    coupons.value = []
    activities.value = []
    return
  }
  try {
    const [couponRes, actRes] = await Promise.allSettled([
      getMerchantAvailableCoupons(merchantId),
      getActiveActivities(merchantId)
    ])
    if (couponRes.status === 'fulfilled' && couponRes.value?.code === 200) {
      const data = couponRes.value.data
      coupons.value = Array.isArray(data) ? data : data?.records || []
    }
    if (actRes.status === 'fulfilled' && actRes.value?.code === 200) {
      const actData = actRes.value.data
      activities.value = Array.isArray(actData) ? actData : actData?.records || []
    }
  } catch (err) {
    console.error('Failed to load merchant promotions:', err)
  }
}

const dishGroups = computed(() => {
  const groups = []
  const indexByName = {}
  for (const dish of dishList.value) {
    if (Number(dish.status) === 0) continue
    const name = dish.categoryName || '默认分类'
    if (!(name in indexByName)) {
      indexByName[name] = groups.length
      groups.push({ name, dishes: [] })
    }
    groups[indexByName[name]].dishes.push(dish)
  }
  return groups
})

const currentDishSpecGroups = computed(() => currentDish.value?.specGroups || [])

const selectedSku = computed(() => {
  if (!currentDish.value || !hasDishSkus(currentDish.value)) return null
  return findMatchedSku(currentDish.value, selectedSpecs.value)
})

const selectedSkuSummary = computed(() => {
  if (selectedSku.value?.skuName) return selectedSku.value.skuName
  return formatSkuSelectionText(selectedSpecs.value)
})

const isDishSoldOut = (dish) => Number(dish.stock || 0) <= 0

function setSectionRef(name, el) {
  if (el) {
    sectionRefs[name] = el
  } else {
    delete sectionRefs[name]
  }
}

function isMobileCategoryLayout() {
  return window.matchMedia('(max-width: 768px)').matches
}

function getFallbackNavHeight() {
  const value = Number.parseFloat(
    getComputedStyle(document.documentElement).getPropertyValue('--portal-nav-height')
  )
  return Number.isFinite(value) ? value : 68
}

function measureLayoutOffsets() {
  const page = merchantPageRef.value
  if (!page) return

  const nav = document.querySelector('.portal-nav')
  const navHeight = nav?.getBoundingClientRect().height || getFallbackNavHeight()
  const categoryHeight = categoryNavRef.value?.getBoundingClientRect().height || 0

  measuredNavHeight = Math.ceil(navHeight)
  measuredCategoryHeight = Math.ceil(categoryHeight)
  page.style.setProperty('--merchant-nav-height', `${measuredNavHeight}px`)
  page.style.setProperty('--merchant-category-height', `${measuredCategoryHeight}px`)
}

function getScrollSpyOffset() {
  const navHeight = measuredNavHeight || getFallbackNavHeight()
  if (!isMobileCategoryLayout()) return navHeight + 16

  const categoryHeight =
    measuredCategoryHeight || categoryNavRef.value?.getBoundingClientRect().height || 0
  return navHeight + categoryHeight + 8
}

function updateActiveCategory() {
  const groups = dishGroups.value
  if (!groups.length) {
    activeCategory.value = ''
    return
  }

  const marker = getScrollSpyOffset()
  let current = groups[0].name
  for (const group of groups) {
    const section = sectionRefs[group.name]
    if (section && section.getBoundingClientRect().top <= marker) {
      current = group.name
    }
  }

  const scrollHeight = document.documentElement.scrollHeight
  const reachedPageEnd =
    scrollHeight > window.innerHeight && window.scrollY + window.innerHeight >= scrollHeight - 2
  if (reachedPageEnd) current = groups[groups.length - 1].name
  activeCategory.value = current
}

function handleWindowScroll() {
  if (scrollFrame) return
  scrollFrame = window.requestAnimationFrame(() => {
    scrollFrame = 0
    updateActiveCategory()
  })
}

function bindScrollSpy() {
  if (scrollSpyBound) return
  scrollSpyBound = true
  window.addEventListener('scroll', handleWindowScroll, { passive: true })
}

function unbindScrollSpy() {
  if (!scrollSpyBound) return
  window.removeEventListener('scroll', handleWindowScroll)
  scrollSpyBound = false
  if (scrollFrame) {
    window.cancelAnimationFrame(scrollFrame)
    scrollFrame = 0
  }
}

function scheduleLayoutMeasurement() {
  if (layoutResizeFrame) return
  layoutResizeFrame = window.requestAnimationFrame(() => {
    layoutResizeFrame = 0
    measureLayoutOffsets()
    updateActiveCategory()
  })
}

function bindLayoutResize() {
  if (layoutResizeBound) return
  layoutResizeBound = true
  window.addEventListener('resize', scheduleLayoutMeasurement, { passive: true })

  if (typeof ResizeObserver !== 'undefined') {
    layoutResizeObserver = new ResizeObserver(scheduleLayoutMeasurement)
    const nav = document.querySelector('.portal-nav')
    if (nav) layoutResizeObserver.observe(nav)
    if (merchantPageRef.value) layoutResizeObserver.observe(merchantPageRef.value)
    if (categoryNavRef.value) layoutResizeObserver.observe(categoryNavRef.value)
  }
}

function unbindLayoutResize() {
  if (!layoutResizeBound) return
  window.removeEventListener('resize', scheduleLayoutMeasurement)
  layoutResizeBound = false
  layoutResizeObserver?.disconnect()
  layoutResizeObserver = null
  if (layoutResizeFrame) {
    window.cancelAnimationFrame(layoutResizeFrame)
    layoutResizeFrame = 0
  }
}

function scrollToCategory(name) {
  activeCategory.value = name
  const el = sectionRefs[name]
  if (el) {
    const top = el.getBoundingClientRect().top + window.scrollY - getScrollSpyOffset()
    window.scrollTo({ top: Math.max(0, top), behavior: 'smooth' })
  }
}

function requireRealUser(actionText) {
  if (userStore.isGuest) {
    ElMessage.warning(`请先登录再${actionText}`)
    router.push(`/auth/login?redirect=${encodeURIComponent(route.fullPath)}`)
    return false
  }
  return true
}

async function openAddDialog(dish) {
  if (!requireRealUser('添加购物车')) return
  if (merchant.value.isOpen === 0) {
    ElMessage.warning('该店铺正在打烊，暂停接单，请稍后再来~')
    return
  }
  if (isDishSoldOut(dish)) {
    ElMessage.warning('该菜品库存不足')
    return
  }

  if (hasDishSkus(dish)) {
    currentDish.value = dish
    selectedSpecs.value = createDefaultSpecSelection(dish.specGroups || [])
    skuDialogVisible.value = true
  } else {
    await addDishToCart(dish, null)
  }
}

async function confirmAddSku() {
  if (!currentDish.value) return
  if (!selectedSku.value) {
    ElMessage.warning('当前规格组合暂不可售，请重新选择')
    return
  }
  await addDishToCart(currentDish.value, selectedSku.value)
}

async function addDishToCart(dish, sku) {
  if (addingDishId.value !== null) return
  addingDishId.value = dish.id
  try {
    const res = await cartStore.addDish({
      dishId: dish.id,
      skuId: sku?.skuId ?? sku?.id ?? null,
      quantity: 1,
      dishTags: sku?.skuName || null
    })
    if (res.code === 200) {
      ElMessage.success(res.message || '加入购物车成功')
      skuDialogVisible.value = false
    } else {
      ElMessage.error(res.message || '加入购物车失败')
    }
  } catch (error) {
    ElMessage.error(error.message || '加入购物车失败')
  } finally {
    addingDishId.value = null
  }
}

function goCart() {
  if (!requireRealUser('查看购物车')) return
  router.push('/app/cart')
}

async function loadData() {
  loading.value = true
  loadError.value = ''
  try {
    const id = route.params.id
    const [detailRes, dishRes] = await Promise.all([
      getUserMerchantDetail(id),
      getUserMerchantDishList(id)
    ])
    if (detailRes.code !== 200 || dishRes.code !== 200) throw new Error('店铺或菜单加载失败，请重新加载')
    if (detailRes.code === 200) merchant.value = detailRes.data || {}
    if (dishRes.code === 200) dishList.value = dishRes.data || []
    activeCategory.value = dishGroups.value[0]?.name || ''
    await loadCouponsAndActivities(id)
  } catch (error) {
    loadError.value = error.message || '店铺菜单加载失败，请重新加载'
    ElMessage.error(error.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function loadReviews() {
  reviewsLoading.value = true
  reviewsError.value = ''
  try {
    const res = await getMerchantReviews(route.params.id)
    if (res.code !== 200) throw new Error(res.message || '评价加载失败')
    reviewList.value = Array.isArray(res.data) ? res.data : []
  } catch (error) {
    reviewsError.value = error.message || '评价加载失败，请稍后重试'
  } finally {
    reviewsLoading.value = false
  }
}

onMounted(async () => {
  await Promise.all([loadData(), loadReviews()])
  await nextTick()
  measureLayoutOffsets()
  bindScrollSpy()
  bindLayoutResize()
  updateActiveCategory()
})

watch(() => route.params.id, async () => {
  await Promise.all([loadData(), loadReviews()])
  await nextTick()
  measureLayoutOffsets()
  updateActiveCategory()
})

watch(
  dishGroups,
  async () => {
    await nextTick()
    measureLayoutOffsets()
    updateActiveCategory()
  },
  { flush: 'post' }
)

onBeforeUnmount(() => {
  unbindScrollSpy()
  unbindLayoutResize()
})
</script>

<style scoped lang="scss">
.merchant-detail-page {
  padding-bottom: 80px;
  --merchant-nav-height: var(--portal-nav-height);
  --merchant-category-height: 0px;
  --merchant-scroll-offset: calc(var(--merchant-nav-height) + 16px);
}

/* ---------- 店铺头部（全语义化 Token 适配深浅模式） ---------- */
.shop-header {
  background: var(--surface);
  border-bottom: 1px solid var(--border-default);
  color: var(--gray-900);
}

.header-inner {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 24px;
  padding-top: 32px;
  padding-bottom: 32px;
}

.shop-main-content {
  display: flex;
  gap: 24px;
  flex: 1;
  min-width: 0;
}

.shop-actions {
  flex-shrink: 0;
  display: flex;
  align-items: flex-start;
  padding-top: 4px;
}

.merchant-contact-btn-prominent {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 44px;
  padding: 0 22px;
  border-radius: var(--radius-full, 999px);
  background: var(--brand-50, #fff8f2);
  color: var(--text-brand);
  border: 1.5px solid var(--brand-400, #ff8a1f);
  font-size: 15px;
  font-weight: 600;
  cursor: pointer;
  transition: background-color var(--duration-fast), border-color var(--duration-fast);

  .btn-phone-icon {
    font-size: 17px;
    transition: transform 0.2s ease;
  }

  &:hover {
    background: var(--surface-hover);
    border-color: var(--text-brand);

    .btn-phone-icon {
      transform: scale(1.15) rotate(-8deg);
    }
  }

  &:active {
    transform: translateY(0);
  }
}

.shop-logo {
  flex-shrink: 0;
  width: 96px;
  height: 96px;
  border-radius: var(--radius-lg, 14px);
  overflow: hidden;
  border: 1px solid var(--border-default);
  background: var(--surface-soft);
  display: grid;
  place-items: center;
  box-shadow: var(--shadow-1);
}

.logo-img {
  width: 100%;
  height: 100%;
}

.logo-placeholder {
  font-size: 44px;
  color: var(--brand-400);
}

.shop-name-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;

  h1 {
    font-size: 24px;
    font-weight: 800;
    color: var(--gray-900);
  }
}

.badge {
  font-size: 12px;
  border-radius: var(--radius-full, 999px);
  padding: 2px 10px;
  font-weight: 600;
}

.badge-open {
  color: var(--text-primary);
  background: var(--status-success-soft);
  border: 1px solid color-mix(in srgb, var(--success) 30%, transparent);
}

.badge-closed {
  color: var(--text-secondary);
  background: var(--surface-strong);
}

.shop-meta {
  margin-top: 10px;
  display: flex;
  flex-wrap: wrap;
  gap: 18px;
  font-size: 13px;
  color: var(--text-secondary);
}

.meta-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
  overflow-wrap: anywhere;

  &.rating {
    color: var(--text-primary);
    font-weight: 700;
  }
}

.shop-desc {
  margin-top: 8px;
  font-size: 13px;
  color: var(--gray-700);
  max-width: 640px;
  line-height: 1.5;
}

/* ---------- 商家优惠券与活动区 ---------- */
.shop-promos {
  margin-top: 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.promo-ladder-row {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.promo-badge {
  padding: 1px 6px;
  border-radius: var(--radius-sm, 4px);
  font-size: 11px;
  font-weight: 700;
  line-height: 16px;

  &.ladder-badge {
    background: var(--danger);
    color: var(--text-inverse);
  }
}

.promo-text {
  font-size: 13px;
  color: var(--text-brand);
  line-height: 1.4;
  font-weight: 500;
}

.coupon-pill-list {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.merchant-coupon-pill {
  position: relative;
  display: inline-flex;
  align-items: center;
  background: var(--status-warning-soft);
  border: 1px solid color-mix(in srgb, var(--brand-500) 30%, var(--border-default));
  border-radius: var(--radius-md, 8px);
  padding: 5px 12px;
  gap: 8px;
  cursor: pointer;
  user-select: none;
  transition: all var(--duration-fast, 0.15s) ease;

  &:hover:not(.is-received):not(.is-soldout) {
    background: var(--brand-50);
    border-color: var(--text-brand);
    transform: translateY(-1px);
    box-shadow: var(--shadow-brand);
  }

  &.is-received {
    background: var(--surface-strong);
    border-color: var(--border-default);
    cursor: default;

    .coupon-val,
    .coupon-cond {
      color: var(--text-secondary);
    }

    .coupon-divider {
      background: var(--border-default);
    }

    .coupon-btn {
      color: var(--text-secondary);
    }
  }

  &.is-soldout {
    background: var(--surface-strong);
    border-color: var(--border-default);
    cursor: not-allowed;
    opacity: 0.6;

    .coupon-val,
    .coupon-cond,
    .coupon-btn {
      color: var(--text-secondary);
    }

    .coupon-divider {
      background: var(--border-default);
    }
  }
}

.coupon-left {
  display: flex;
  align-items: baseline;
  gap: 6px;
}

.coupon-val {
  font-size: 14.5px;
  font-weight: 800;
  color: var(--text-brand);
  letter-spacing: -0.02em;

  small {
    font-size: 11px;
    font-weight: 600;
    margin-right: 1px;
  }
}

.coupon-cond {
  font-size: 12px;
  color: var(--gray-700);
}

.coupon-divider {
  width: 1px;
  height: 12px;
  background: color-mix(in srgb, var(--brand-500) 30%, transparent);
}

.coupon-btn {
  min-height: 44px;
  min-width: 44px;
  background: transparent;
  border: none;
  padding: 0;
  font-size: 12px;
  font-weight: 700;
  color: var(--text-brand);
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  transition: opacity 0.15s;

  &:hover {
    opacity: 0.85;
  }
}

/* ---------- 点餐区 ---------- */
.order-area {
  margin-top: 28px;
  display: flex;
  gap: 24px;
  align-items: flex-start;
}

.loading-wrap {
  width: 100%;
  min-height: 300px;
}

.category-nav {
  position: sticky;
  top: calc(var(--merchant-nav-height) + 16px);
  flex-shrink: 0;
  width: 168px;
  background: var(--surface-raised);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  padding: 8px;
  max-height: 70vh;
  overflow-y: auto;
}

.category-item {
  width: 100%;
  min-height: 44px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 14px;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  font-size: 14px;
  color: var(--text-secondary);
  cursor: pointer;
  transition: color var(--duration-fast) var(--ease-out),
    background-color var(--duration-fast) var(--ease-out);

  &:hover {
    background: var(--surface-hover);
  }

  &.active {
    background: var(--brand-100);
    color: var(--text-brand);
    font-weight: 700;
  }
}

.cat-count {
  font-size: 11px;
  color: var(--text-secondary);
}

.dish-sections {
  flex: 1;
  min-width: 0;
}

.dish-section {
  margin-bottom: 36px;
  scroll-margin-top: var(--merchant-scroll-offset);
}

.section-title {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 16px;

  h2 {
    font-size: 19px;
    font-weight: 800;
    color: var(--gray-900);
  }
}

.title-bar {
  width: 4px;
  height: 18px;
  border-radius: var(--radius-full);
  background: var(--brand-500);
}

.dish-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;

  @media (max-width: 1000px) {
    grid-template-columns: repeat(2, 1fr);
  }

  @media (max-width: 560px) {
    grid-template-columns: 1fr;
  }
}

.dish-card {
  background: var(--surface-raised);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  overflow: hidden;
  transition: transform var(--duration-base) var(--ease-out),
    border-color var(--duration-base) var(--ease-out),
    box-shadow var(--duration-base) var(--ease-out);

  &:hover {
    transform: translateY(-2px);
    border-color: var(--border-strong);
    box-shadow: var(--shadow-2);
  }
}

.dish-cover {
  position: relative;
  aspect-ratio: 16 / 10;
  background: var(--gray-100);
}

.dish-img {
  width: 100%;
  height: 100%;
  display: block;
}

.dish-placeholder {
  height: 100%;
  display: grid;
  place-items: center;
  font-size: 38px;
  width: 100%;
  background: var(--surface-soft);
  color: var(--text-secondary);
}

.soldout-mask {
  position: absolute;
  inset: 0;
  background: rgba(20, 22, 27, 0.72);
  display: grid;
  place-items: center;
  color: var(--text-inverse);
  font-size: 14px;
  font-weight: 700;
}

.dish-body {
  padding: 14px;

  h3 {
    font-size: 15px;
    font-weight: 700;
    color: var(--gray-900);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}

.dish-desc {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dish-stats {
  margin-top: 8px;
  font-size: 11.5px;
  color: var(--text-secondary);

  .divider {
    margin: 0 6px;
  }
}

.dish-bottom {
  margin-top: 10px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
}

.price-wrap {
  display: flex;
  align-items: baseline;
  gap: 6px;
  flex-wrap: wrap;
  min-width: 0;
  overflow-wrap: anywhere;
}

.price {
  font-family: var(--font-display);
  font-size: 17px;
  font-weight: 800;
  color: var(--text-brand);
}

.original-price {
  font-size: 12px;
  color: var(--text-secondary);
  text-decoration: line-through;
}

.add-btn {
  border: none;
  background: var(--action-primary-bg);
  color: var(--action-primary-text);
  font-size: 13px;
  font-weight: 700;
  border-radius: var(--radius-full);
  min-width: 44px;
  height: 44px;
  padding: 0 12px;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  box-shadow: var(--shadow-brand);
  transition: background-color var(--duration-fast) var(--ease-out),
    transform var(--duration-fast) var(--ease-out);

  &:hover {
    background: var(--action-primary-bg);
  }

  &.disabled {
    background: var(--gray-300);
    box-shadow: none;
    cursor: not-allowed;

    &:hover {
      transform: none;
    }
  }
}

/* ---------- 顾客评价 ---------- */
.merchant-reviews {
  margin-top: 40px;
}

.review-count {
  color: var(--text-secondary);
  font-size: 13px;
}

.merchant-review-list {
  display: grid;
  gap: 14px;
  max-width: 920px;
}

.merchant-review-card {
  padding: 20px 24px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  background: var(--surface-raised);
}

.merchant-review-head,
.review-author {
  display: flex;
  align-items: center;
  gap: 12px;
}

.merchant-review-head {
  justify-content: space-between;
  flex-wrap: wrap;
}

.review-author strong,
.review-author .review-time {
  display: block;
}

.review-author strong {
  color: var(--gray-900);
  font-size: 14px;
}

.review-time {
  margin-top: 3px;
  color: var(--text-secondary);
  font-size: 12px;
}

.review-content,
.review-follow-up p,
.review-merchant-reply p {
  margin: 0;
  color: var(--gray-700);
  font-size: 14px;
  line-height: 1.7;
  overflow-wrap: anywhere;
}

.review-content {
  margin-top: 16px;
}

.review-follow-up,
.review-merchant-reply {
  margin-top: 14px;
  padding: 12px 14px;
  border-radius: var(--radius-md);
  background: var(--surface-soft);
}

.review-follow-up strong,
.review-merchant-reply strong {
  margin-right: 10px;
  color: var(--text-brand);
  font-size: 13px;
}

.review-follow-up span,
.review-merchant-reply span {
  color: var(--text-secondary);
  font-size: 12px;
}

.review-follow-up p,
.review-merchant-reply p {
  margin-top: 6px;
}

/* ---------- 悬浮购物车 ---------- */
.floating-cart {
  position: fixed;
  right: 96px;
  bottom: 80px;
  z-index: 50;
  display: flex;
  align-items: center;
  gap: 8px;
  border: none;
  min-height: 48px;
  background: var(--action-primary-bg);
  color: var(--action-primary-text);
  font-size: 14px;
  font-weight: 700;
  border-radius: var(--radius-full);
  padding: 13px 22px;
  cursor: pointer;
  box-shadow: var(--shadow-brand);
  transition: transform var(--duration-fast);

  &:hover {
    transform: translateY(-2px);
  }
}

/* ---------- SKU 规格弹窗（基于 AppDialog） ---------- */
.sku-dialog-container {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.spec-group {
  margin-bottom: 0;
}

.spec-label {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--text-primary);
  margin-bottom: 8px;
}

.spec-options {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.spec-option-pill {
  border: 1px solid var(--border-default, #e5e6eb);
  min-height: 44px;
  background: var(--surface, #ffffff);
  border-radius: var(--radius-full, 999px);
  padding: 6px 18px;
  font-size: 13px;
  font-weight: 500;
  color: var(--gray-700, #4e5969);
  cursor: pointer;
  transition: background-color var(--duration-fast), border-color var(--duration-fast), color var(--duration-fast);

  &:hover {
    border-color: var(--brand-300, #ffb380);
    background: var(--surface-soft, #fafbfc);
    color: var(--gray-900, #1d2129);
  }

  &.is-selected {
    border-color: var(--brand-500, #ff6a00);
    background: var(--brand-50, #fff8f2);
    color: var(--text-brand);
    font-weight: 600;
    box-shadow: 0 2px 8px rgba(255, 106, 0, 0.1);
  }
}

.sku-preview-card {
  margin-top: 4px;
  padding: 12px 16px;
  background: var(--surface, #ffffff);
  border-radius: var(--radius-md, 12px);
  border: 1px solid var(--border-default, #e5e6eb);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  overflow-wrap: anywhere;
}

.sku-selected-summary {
  font-size: 13px;
  color: var(--text-secondary);

  .label {
    color: var(--text-secondary);
  }

  .value {
    font-weight: 500;
    color: var(--text-primary);
  }
}

.sku-status-notice {
  margin-top: 3px;
  font-size: 12px;

  &.is-error {
    color: var(--text-danger);
  }

  &.is-warning {
    color: var(--text-brand);
  }
}

.sku-price-display {
  display: flex;
  align-items: baseline;
  font-family: var(--font-display, inherit);
  color: var(--text-brand);
  flex-shrink: 0;

  .currency {
    font-size: 14px;
    font-weight: 700;
    margin-right: 1px;
  }

  .amount {
    font-size: 24px;
    font-weight: 800;
    line-height: 1;
  }
}

@media (max-width: 768px) {
  .merchant-review-card {
    padding: 16px;
  }

  .header-inner {
    flex-direction: column;
    gap: var(--space-4);
    padding-top: var(--space-6);
    padding-bottom: var(--space-6);
  }

  .shop-actions {
    width: 100%;
    padding-top: 0;
  }

  .merchant-contact-btn-prominent {
    width: 100%;
    justify-content: center;
    min-height: 44px;
  }

  .shop-logo {
    width: 72px;
    height: 72px;
  }

  .shop-name-row {
    align-items: flex-start;
    flex-direction: column;
    gap: var(--space-2);

    h1 {
      max-width: 100%;
      font-size: 22px;
      overflow-wrap: anywhere;
    }
  }

  .shop-meta {
    gap: var(--space-2) var(--space-4);
  }

  .order-area {
    align-items: stretch;
    flex-direction: column;
    gap: var(--space-4);
  }

  .category-nav {
    top: var(--merchant-nav-height);
    z-index: var(--z-sticky);
    width: 100%;
    max-height: none;
    display: flex;
    gap: var(--space-2);
    overflow-x: auto;
    border-radius: 0;
  }

  .dish-section {
    scroll-margin-top: var(--merchant-scroll-offset);
  }

  .merchant-detail-page {
    --merchant-scroll-offset: calc(var(--merchant-nav-height) + var(--merchant-category-height) + 8px);
  }

  .category-item {
    width: auto;
    min-height: 44px;
    flex: 0 0 auto;
    gap: var(--space-2);
  }

  .floating-cart {
    left: 16px;
    right: 16px;
    bottom: calc(16px + env(safe-area-inset-bottom));
    justify-content: center;
  }

  :deep(.el-dialog) {
    width: calc(100vw - 32px) !important;
  }
}

.shop-info { flex: 1; min-width: 0; }
.menu-state { width: 100%; }
.order-area :deep(.el-empty__description p),
.merchant-reviews :deep(.el-empty__description p) { color: var(--text-secondary); }

@media (max-width: 560px) {
  .merchant-detail-page { padding-bottom: calc(104px + env(safe-area-inset-bottom)); }
  .shop-main-content { gap: 16px; }
  .dish-card { display: grid; grid-template-columns: 112px minmax(0, 1fr); }
  .dish-cover { aspect-ratio: 1; margin: 12px 0 12px 12px; align-self: start; }
  .dish-body { min-width: 0; padding: 12px; }
  .dish-body h3 { white-space: normal; overflow-wrap: anywhere; }
}
</style>
