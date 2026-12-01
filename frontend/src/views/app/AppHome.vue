<template>
  <div class="app-home">
    <!-- 搜索优先的市场入口 -->
    <section class="welcome-banner">
      <div class="portal-container banner-inner">
        <h1>今天想吃点什么？</h1>
        <p class="banner-sub">
          {{ greeting }}{{ isRealUser ? `，${nickname}` : '' }}，从附近好店开始挑选。
        </p>

        <form class="search-row" role="search" @submit.prevent="goSearch">
          <label class="visually-hidden" for="home-merchant-search">搜索商家</label>
          <el-input
            id="home-merchant-search"
            name="merchant-search"
            autocomplete="off"
            v-model.trim="keyword"
            size="large"
            class="home-search"
            placeholder="搜索店铺，例如：汉堡 / 麻辣烫"
            aria-label="搜索商家"
            clearable
            :prefix-icon="Search"
          />
          <el-button native-type="submit" type="primary" size="large" class="search-btn">
            搜索
          </el-button>
        </form>

        <el-alert
          v-if="userStore.isGuest"
          class="guest-alert"
          type="info"
          :closable="false"
          show-icon
        >
          当前为游客模式，可以自由浏览商家与菜品；
          <router-link to="/auth/login" class="alert-link">登录</router-link>
          后即可下单。
        </el-alert>
      </div>
    </section>

    <!-- 分类式快捷入口 -->
    <nav class="portal-container quick-entries" aria-label="快捷服务">
      <router-link
        v-for="entry in entries"
        :key="entry.path"
        :to="entry.path"
        class="entry-card"
      >
        <span class="entry-icon" aria-hidden="true">
          <el-icon :size="22"><component :is="entry.icon" /></el-icon>
        </span>
        <div class="entry-text">
          <span class="entry-title">{{ entry.title }}</span>
          <span class="entry-desc">{{ entry.desc }}</span>
        </div>
      </router-link>
    </nav>

    <!-- 推荐商家 -->
    <section class="portal-container recommend" aria-labelledby="recommend-title" :aria-busy="loadingMerchants">
      <div class="recommend-head">
        <div>
          <h2 id="recommend-title">附近人气商家</h2>
          <p>看看大家最近都在点什么</p>
        </div>
        <router-link to="/app/merchants" class="more-link">
          全部商家 <el-icon><ArrowRight /></el-icon>
        </router-link>
      </div>

      <div v-if="loadingMerchants" class="merchant-strip" role="status" aria-label="正在加载推荐商家">
        <div v-for="i in 4" :key="i" class="rec-card is-skeleton">
          <el-skeleton animated>
            <template #template>
              <el-skeleton-item variant="image" class="skeleton-cover" />
              <div style="padding: 12px">
                <el-skeleton-item variant="h3" style="width: 70%" />
                <el-skeleton-item variant="text" style="margin-top: 8px" />
              </div>
            </template>
          </el-skeleton>
        </div>
      </div>

      <AsyncState v-else-if="merchantError" :error="merchantError" title="推荐商家暂不可用" @retry="loadMerchants" />

      <div v-else-if="merchants.length" class="merchant-strip">
        <router-link
          v-for="m in merchants"
          :key="m.id"
          :to="`/app/merchant/${m.id}`"
          class="rec-card"
        >
          <div class="rec-cover">
            <el-image
              v-if="m.shopLogo"
              :src="m.shopLogo"
              :alt="m.shopName"
              fit="cover"
              loading="lazy"
              class="rec-img"
            >
              <template #error>
                <div class="rec-placeholder" role="img" :aria-label="`${m.shopName}暂无店铺图片`">
                  <el-icon :size="30" aria-hidden="true"><Food /></el-icon>
                  <span>店铺图片待更新</span>
                </div>
              </template>
            </el-image>
            <div v-else class="rec-placeholder" role="img" :aria-label="`${m.shopName}暂无店铺图片`">
              <el-icon :size="30" aria-hidden="true"><Food /></el-icon>
              <span>店铺图片待更新</span>
            </div>
            <span v-if="m.isOpen === 0" class="rec-closed">暂停接单</span>
          </div>
          <div class="rec-body">
            <h3 :title="m.shopName">{{ m.shopName }}</h3>
            <div class="rec-meta">
              <span class="rec-rating num">
                <el-icon class="rating-icon"><StarFilled /></el-icon>
                {{ m.rating && Number(m.rating) > 0 ? Number(m.rating).toFixed(1) : '新店' }}
              </span>
              <span class="rec-addr" :title="m.address">{{ m.address || '地址待完善' }}</span>
              <span class="rec-action" aria-hidden="true">
                <el-icon><ArrowRight /></el-icon>
              </span>
            </div>
            <!-- 优惠说明与优惠券标签 -->
            <div v-if="m.coupons && m.coupons.length" class="rec-promos">
              <span
                v-for="coupon in m.coupons.slice(0, 2)"
                :key="coupon.id"
                class="rec-coupon-tag"
              >
                <template v-if="coupon.type === 'DISCOUNT'">{{ formatDiscount(coupon.value) }}折</template>
                <template v-else-if="coupon.minAmount > 0">满{{ coupon.minAmount }}减{{ coupon.value }}</template>
                <template v-else>减¥{{ coupon.value }}</template>
              </span>
            </div>
          </div>
        </router-link>
      </div>

      <el-empty v-else :image-size="80" description="还没有商家入驻，敬请期待" />
    </section>

    <PopularDishRanking />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Search, ArrowRight, StarFilled, Food } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import { getUserMerchantPage } from '@/api/userMerchant'
import { getMerchantAvailableCoupons } from '@/api/coupon'
import { normalizePageData } from '@/utils/microserviceAdapter'
import PopularDishRanking from '@/components/business/PopularDishRanking.vue'
import AsyncState from '@/components/common/AsyncState.vue'

const router = useRouter()
const userStore = useUserStore()

const keyword = ref('')
const merchants = ref([])
const loadingMerchants = ref(true)
const merchantError = ref('')

const formatDiscount = (val) => {
  const num = Number(val)
  if (isNaN(num)) return val
  if (num > 10) return (num / 10).toFixed(num % 10 === 0 ? 0 : 1)
  return num
}

const isRealUser = computed(() => !!userStore.userInfo && !userStore.isGuest)
const nickname = computed(
  () => userStore.userInfo?.nickname || userStore.userInfo?.username || ''
)

const greeting = computed(() => {
  const hour = new Date().getHours()
  if (hour < 6) return '夜深了'
  if (hour < 11) return '早上好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

const entries = [
  { icon: 'Shop', title: '浏览商家', desc: '看看附近有什么好吃的', path: '/app/merchants' },
  { icon: 'Timer', title: '限时秒杀', desc: '手速快才吃得到', path: '/app/seckill' },
  { icon: 'Ticket', title: '领券中心', desc: '先领券，再下单', path: '/app/coupon' },
  { icon: 'List', title: '我的订单', desc: '追踪配送进度', path: '/app/orders' },
  { icon: 'Wallet', title: '我的钱包', desc: '余额与消费流水', path: '/app/wallet' },
  { icon: 'Star', title: '积分中心', desc: '签到攒积分换好礼', path: '/app/points' }
]

function goSearch() {
  router.push({ path: '/app/merchants', query: keyword.value ? { kw: keyword.value } : {} })
}

async function loadMerchants() {
  loadingMerchants.value = true
  merchantError.value = ''
  try {
    const res = await getUserMerchantPage({ current: 1, size: 4 })
    if (res.code !== 200) throw new Error('推荐商家加载失败')
    if (res.code === 200) {
      const list = normalizePageData(res.data, { current: 1, size: 4 }).records || []
      merchants.value = list
      // 领券资格依赖真实用户；游客请求会触发 401 跳登录，连带打断公开榜单浏览。
      if (!isRealUser.value) return
      await Promise.allSettled(
        list.map(async (m) => {
          try {
            const couponRes = await getMerchantAvailableCoupons(m.id)
            if (couponRes.code === 200) {
              const data = couponRes.data
              m.coupons = Array.isArray(data) ? data : data?.records || []
            }
          } catch {}
        })
      )
    }
  } catch (e) {
    merchants.value = []
    merchantError.value = '暂时无法获取推荐商家，请重新加载。'
  } finally {
    loadingMerchants.value = false
  }
}

onMounted(loadMerchants)
</script>

<style scoped lang="scss">
.app-home {
  padding-bottom: 56px;
}

.welcome-banner {
  background: var(--market-hero-bg);
  border-bottom: 1px solid var(--border-subtle);
}

.banner-inner {
  padding-top: 40px;
  padding-bottom: 32px;

  h1 {
    max-width: 680px;
    font-family: var(--font-display);
    font-size: clamp(28px, 3.4vw, 36px);
    font-weight: 700;
    line-height: 1.18;
    color: var(--gray-900);
  }
}

.banner-sub {
  margin-top: 10px;
  font-size: 16px;
  color: var(--gray-700);
}

.search-row {
  margin-top: 20px;
  display: flex;
  gap: 8px;
  max-width: 680px;
}

.home-search {
  min-width: 0;

  :deep(.el-input__inner::placeholder) {
    color: var(--text-secondary);
  }

  :deep(.el-input__wrapper) {
    min-height: 52px;
    border-radius: var(--radius-full);
    padding-left: 20px;
    background: var(--surface);
    box-shadow: 0 0 0 1px var(--border-default);

    &.is-focus {
      box-shadow: 0 0 0 2px var(--brand-500);
    }
  }
}

.search-btn {
  min-height: 52px;
  border-radius: var(--radius-full);
  padding: 0 30px;
  font-weight: 700;
  background: var(--action-primary-bg);
  color: var(--action-primary-text);
  border: none;

  &:hover,
  &:focus {
    background: var(--action-primary-bg);
    filter: brightness(0.92);
  }
}

.guest-alert {
  margin-top: 18px;
  max-width: 560px;
  border-radius: var(--radius-md);
  background: var(--surface);
  color: var(--text-secondary);

  :deep(.el-alert__description) { color: inherit; }
}

.alert-link {
  color: var(--text-brand);
  font-weight: 600;
  text-decoration: underline;
  text-underline-offset: 2px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 44px;
  min-height: 44px;
}

/* ---------- 快捷入口 ---------- */
.quick-entries {
  margin-top: 24px;
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 8px;

  @media (max-width: 900px) {
    grid-template-columns: repeat(3, 1fr);
  }

  @media (max-width: 520px) {
    padding: 0 12px;
    gap: 4px;
  }
}

.entry-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: flex-start;
  gap: 8px;
  min-height: 104px;
  padding: 14px 8px 10px;
  border-radius: var(--radius-md);
  text-align: center;
  transition: background var(--duration-fast);

  &:hover {
    background: var(--surface);

    .entry-icon {
      transform: translateY(-2px);
    }
  }
}

.entry-icon {
  flex-shrink: 0;
  width: 52px;
  height: 52px;
  border-radius: var(--radius-md);
  display: grid;
  place-items: center;
  border: 1px solid var(--border-default);
  background: var(--surface);
  color: var(--text-secondary);
  transition: transform var(--duration-fast) var(--ease-out);
}

.entry-text {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 1px;
}

.entry-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--gray-900);
}

.entry-desc {
  font-size: 12.5px;
  color: var(--text-secondary);
}

/* ---------- 推荐商家 ---------- */
.recommend {
  margin-top: 32px;

  :deep(.el-empty__description p) { color: var(--text-secondary); }
}

.recommend-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  margin-bottom: 18px;

  h2 {
    font-family: var(--font-display);
    font-size: 24px;
    font-weight: 700;
    color: var(--gray-900);
  }

  p {
    margin-top: 4px;
    color: var(--text-secondary);
    font-size: 13px;
  }
}

.more-link {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  min-height: 44px;
  flex-shrink: 0;
  font-size: 13px;
  color: var(--text-secondary);

  &:hover {
    color: var(--brand-500);
  }
}

.merchant-strip {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;

  @media (max-width: 1000px) {
    grid-template-columns: repeat(2, 1fr);
  }

  @media (max-width: 560px) {
    grid-template-columns: 1fr;
  }
}

.rec-card {
  min-width: 0;
  background: var(--surface);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-lg);
  overflow: hidden;
  cursor: pointer;
  transition: transform var(--duration-fast) var(--ease-out),
    box-shadow var(--duration-fast) var(--ease-out),
    border-color var(--duration-fast) var(--ease-out);

  &:hover:not(.is-skeleton) {
    transform: translateY(-2px);
    border-color: var(--gray-200);
    box-shadow: var(--shadow-2);

    .rec-action {
      color: var(--brand-500);
      background: var(--brand-50);
    }
  }
}

.rec-cover {
  position: relative;
  aspect-ratio: 16 / 10;
  background: var(--gray-100);
}

.skeleton-cover {
  width: 100%;
  aspect-ratio: 16 / 10;
}

.rec-img {
  width: 100%;
  height: 100%;
  display: block;
}

.rec-placeholder {
  height: 100%;
  display: grid;
  align-content: center;
  gap: 8px;
  place-items: center;
  width: 100%;
  background: var(--surface-soft);
  color: var(--text-secondary);
  font-size: 13px;
}

.rec-closed {
  position: absolute;
  left: 10px;
  top: 10px;
  padding: 4px 9px;
  border-radius: var(--radius-full);
  background: rgba(7, 17, 31, 0.78);
  color: var(--text-inverse);
  font-size: 11px;
  font-weight: 600;
}

.rec-body {
  padding: 14px 14px 15px;

  h3 {
    font-size: 14.5px;
    font-weight: 700;
    color: var(--gray-900);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}

.rec-meta {
  margin-top: 6px;
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--text-secondary);
}

.rec-rating {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-weight: 700;
  color: var(--gray-900);
  flex-shrink: 0;
}

.rating-icon {
  color: var(--rating-color);
}

.rec-addr {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.rec-action {
  width: 28px;
  height: 28px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--gray-400);
  transition: color var(--duration-fast), background var(--duration-fast);
}

.rec-promos {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  margin-top: 8px;
}

.rec-coupon-tag {
  display: inline-flex;
  align-items: center;
  padding: 1px 6px;
  border-radius: var(--radius-sm, 4px);
  background: var(--brand-50, #fff8f2);
  color: var(--text-brand);
  border: 1px solid color-mix(in srgb, var(--brand-500) 25%, transparent);
  font-size: 11px;
  font-weight: 600;
  line-height: 16px;
}

@media (max-width: 560px) {
  .banner-inner {
    padding-top: 24px;
    padding-bottom: 24px;
  }

  .search-row {
    gap: 8px;
  }

  .search-btn {
    padding: 0 20px;
    flex-shrink: 0;
  }

  .recommend-head {
    align-items: flex-start;
  }

  .entry-desc {
    display: none;
  }

  .entry-card {
    min-height: 88px;
  }
}
</style>
