<template>
  <div class="merchant-list-page">
    <section class="page-head">
      <div class="portal-container head-inner">
        <div>
          <h1>发现好店</h1>
          <p>按名称搜索，快速找到想吃的店铺</p>
        </div>
        <form class="search-form" role="search" @submit.prevent="handleSearch">
          <label class="visually-hidden" for="merchant-list-search">搜索店铺名称</label>
          <el-input
            id="merchant-list-search"
            name="shop-name"
            autocomplete="off"
            v-model.trim="query.shopName"
            class="search-input"
            size="large"
            placeholder="搜索店铺名称"
            aria-label="搜索店铺名称"
            clearable
            :prefix-icon="Search"
            @clear="handleSearch"
          />
          <el-button native-type="submit" type="primary" size="large" class="search-button">
            搜索
          </el-button>
        </form>
      </div>
    </section>

    <section class="portal-container list-body">
      <div class="result-head">
        <div>
          <h2>全部商家</h2>
          <p v-if="!loading && !loadError" role="status">共找到 {{ total }} 家店铺</p>
        </div>
      </div>

      <!-- 骨架屏 -->
      <div v-if="loading" class="merchant-grid" role="status" aria-label="正在加载商家列表" aria-busy="true">
        <div v-for="i in 8" :key="i" class="merchant-card is-skeleton">
          <el-skeleton animated>
            <template #template>
              <el-skeleton-item variant="image" style="height: 150px" />
              <div style="padding: 16px">
                <el-skeleton-item variant="h3" style="width: 60%" />
                <el-skeleton-item variant="text" style="margin-top: 10px" />
                <el-skeleton-item variant="text" style="width: 80%" />
              </div>
            </template>
          </el-skeleton>
        </div>
      </div>

      <AsyncState v-else-if="loadError" :error="loadError" title="商家列表暂不可用" @retry="loadData" />

      <template v-else-if="merchantList.length">
        <div class="merchant-grid">
          <router-link
            v-for="item in merchantList"
            :key="item.id"
            :to="`/app/merchant/${item.id}`"
            class="merchant-card"
          >
            <div class="card-cover">
              <el-image
                v-if="item.shopLogo"
                :src="item.shopLogo"
                :alt="item.shopName"
                fit="cover"
                loading="lazy"
                class="cover-img"
              >
                <template #error><div class="cover-placeholder" role="img" :aria-label="`${item.shopName}暂无店铺图片`"><el-icon aria-hidden="true"><Food /></el-icon><span>店铺图片待更新</span></div></template>
              </el-image>
              <div v-else class="cover-placeholder">
                <el-icon :size="36" aria-hidden="true"><Food /></el-icon><span>店铺图片待更新</span>
              </div>
              <span v-if="item.isOpen !== 0" class="badge badge-open">营业中</span>
              <span v-else class="badge badge-closed">
                <el-icon><Clock /></el-icon>
                暂停接单
              </span>
            </div>

            <div class="card-body">
              <div class="name-row">
                <h3 :title="item.shopName">{{ item.shopName }}</h3>
              </div>

              <div class="rating-row">
                <el-icon class="rating-icon"><StarFilled /></el-icon>
                <span v-if="item.rating && Number(item.rating) > 0" class="rating-val">
                  {{ Number(item.rating).toFixed(1) }}
                </span>
                <span v-else class="rating-empty">暂无评价</span>
              </div>

              <div class="info-row">
                <el-icon><Location /></el-icon>
                <span class="ellipsis" :title="item.address">{{ item.address || '暂未提供详细地址' }}</span>
              </div>
              <div class="info-row">
                <el-icon><Phone /></el-icon>
                <span>进入店铺联系商家</span>
              </div>

              <!-- 优惠说明与优惠券标签 -->
              <div v-if="item.coupons && item.coupons.length" class="promo-tags-row">
                <span
                  v-for="coupon in item.coupons.slice(0, 2)"
                  :key="coupon.id"
                  class="merchant-mini-tag"
                >
                  <template v-if="coupon.type === 'DISCOUNT'">{{ formatDiscount(coupon.value) }}折</template>
                  <template v-else-if="coupon.minAmount > 0">满{{ coupon.minAmount }}减{{ coupon.value }}</template>
                  <template v-else>减¥{{ coupon.value }}</template>
                </span>
                <span v-if="item.coupons.length > 2" class="more-tag">
                  {{ item.coupons.length }}券
                </span>
              </div>

              <div class="card-footer">
                <span class="go-order">查看菜单 <el-icon><ArrowRight /></el-icon></span>
              </div>
            </div>
          </router-link>
        </div>

        <div class="pagination-wrap">
          <el-pagination
            v-model:current-page="query.current"
            v-model:page-size="query.size"
            :total="total"
            :page-sizes="[8, 12, 20]"
            layout="total, sizes, prev, pager, next"
            background
            @current-change="loadData"
            @size-change="handleSearch"
          />
        </div>
      </template>

      <el-empty v-else description="没有找到相关店铺，换个关键词试试？" />
    </section>
  </div>
</template>

<script setup>
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Search, StarFilled, Location, Phone, ArrowRight, Food, Clock } from '@element-plus/icons-vue'
import { getUserMerchantPage } from '@/api/userMerchant'
import { getMerchantAvailableCoupons } from '@/api/coupon'
import { useTableQuery } from '@/composables/useTableQuery'
import { useUserStore } from '@/stores/user'
import AsyncState from '@/components/common/AsyncState.vue'

const route = useRoute()
const userStore = useUserStore()

const formatDiscount = (val) => {
  const num = Number(val)
  if (isNaN(num)) return val
  if (num > 10) return (num / 10).toFixed(num % 10 === 0 ? 0 : 1)
  return num
}

async function enrichMerchantPromotions(list) {
  // 公开商家列表不能因为查询个人领券资格而把游客送回登录页。
  if (!list || !list.length || userStore.isGuest || !userStore.userInfo) return
  await Promise.allSettled(
    list.map(async (m) => {
      try {
        const res = await getMerchantAvailableCoupons(m.id)
        if (res.code === 200) {
          const data = res.data
          m.coupons = Array.isArray(data) ? data : data?.records || []
        } else {
          m.coupons = []
        }
      } catch {
        m.coupons = []
      }
    })
  )
}

const {
  query,
  records: merchantList,
  total,
  loading,
  loadError,
  loadData,
  handleSearch
} = useTableQuery(getUserMerchantPage, {
  // 支持从首页搜索框携带关键词直达。放在 filters 里而不是 onMounted 里赋值，
  // 这样首屏请求就带着关键词，不会先查一次全量再查一次。
  filters: { shopName: route.query.kw ? String(route.query.kw) : '' },
  size: 8,
  errorMessage: '加载失败',
  // 骨架屏要留到优惠券补全之后再撤，否则卡片会先渲染再"跳"出优惠标签
  transform: async (rows) => {
    await enrichMerchantPromotions(rows)
    return rows
  },
  onError: (message) => ElMessage.error(message)
})
</script>

<style scoped lang="scss">
.merchant-list-page {
  padding-bottom: 56px;
}

.page-head {
  background: var(--market-hero-bg);
  border-bottom: 1px solid var(--border-subtle);
}

.head-inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
  padding-top: 36px;
  padding-bottom: 36px;
  flex-wrap: wrap;

  h1 {
    font-family: var(--font-display);
    font-size: 30px;
    font-weight: 700;
    color: var(--gray-900);
  }

  p {
    margin-top: 6px;
    color: var(--text-secondary);
    font-size: 14px;
  }
}

.search-form {
  display: flex;
  gap: 8px;
  width: min(460px, 100%);
}

.search-input {
  flex: 1;
  min-width: 0;

  :deep(.el-input__inner::placeholder) { color: var(--text-secondary); }

  :deep(.el-input__wrapper) {
    min-height: 46px;
    border-radius: var(--radius-full);
    padding-left: 18px;
    background: var(--surface);
    box-shadow: 0 0 0 1px var(--border-default);

    &.is-focus {
      box-shadow: 0 0 0 2px var(--brand-500);
    }
  }
}

.search-button {
  min-height: 46px;
  padding: 0 24px;
  border: none;
  border-radius: var(--radius-full);
  background: var(--action-primary-bg);
  color: var(--action-primary-text);
  font-weight: 700;

  &:hover,
  &:focus {
    background: var(--action-primary-bg);
    filter: brightness(0.92);
  }
}

.list-body {
  margin-top: 32px;
}

.result-head {
  margin-bottom: 16px;

  h2 {
    color: var(--gray-900);
    font-family: var(--font-display);
    font-size: 22px;
    font-weight: 700;
  }

  p {
    margin-top: 3px;
    color: var(--text-secondary);
    font-size: 13px;
  }
}

.merchant-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 20px;

  @media (max-width: 1100px) {
    grid-template-columns: repeat(3, 1fr);
  }

  @media (max-width: 820px) {
    grid-template-columns: repeat(2, 1fr);
  }

  @media (max-width: 540px) {
    grid-template-columns: 1fr;
  }
}

.merchant-card {
  min-width: 0;
  background: var(--surface-raised);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  overflow: hidden;
  cursor: pointer;
  transition: transform var(--duration-fast) var(--ease-out),
    box-shadow var(--duration-fast) var(--ease-out),
    border-color var(--duration-fast) var(--ease-out);

  &:hover:not(.is-skeleton) {
    transform: translateY(-2px);
    border-color: var(--border-strong);
    box-shadow: var(--shadow-2);

    .go-order {
      color: var(--text-brand);
    }
  }
}

.card-cover {
  position: relative;
  aspect-ratio: 16 / 10;
  background: var(--gray-100);
}

.cover-img {
  width: 100%;
  height: 100%;
  display: block;
}

.cover-placeholder {
  height: 100%;
  display: grid;
  place-items: center;
  width: 100%;
  align-content: center;
  gap: 8px;
  font-size: 32px;
  color: var(--text-secondary);
  background: var(--surface-soft);

  span { font-size: 13px; }
}

.badge {
  position: absolute;
  left: 12px;
  top: 12px;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 9px;
  border-radius: var(--radius-full);
  font-size: 11px;
  font-weight: 600;
}

.card-body {
  padding: 16px;
}

.name-row {
  display: flex;
  align-items: center;
  gap: 8px;

  h3 {
    font-size: 16px;
    font-weight: 700;
    color: var(--gray-900);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    flex: 1;
  }
}

.badge-open {
  color: var(--text-primary);
  background: var(--surface);
  border: 1px solid var(--border-default);
}

.badge-closed {
  color: var(--text-inverse);
  background: var(--ink-800);
}

.rating-row {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 8px;
  font-size: 13px;

  .rating-val {
    font-weight: 700;
    color: var(--gray-900);
  }

  .rating-empty {
    color: var(--text-secondary);
    font-size: 12px;
  }
}

.rating-icon {
  color: var(--rating-color);
}

.info-row {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 6px;
  font-size: 12.5px;
  color: var(--text-secondary);

  .ellipsis {
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}

.promo-tags-row {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  margin-top: 10px;
}

.merchant-mini-tag {
  display: inline-flex;
  align-items: center;
  padding: 1px 6px;
  border-radius: var(--radius-sm, 4px);
  background: var(--brand-50, #fff8f2);
  color: var(--text-brand);
  border: 1px solid color-mix(in srgb, var(--brand-500) 25%, transparent);
  font-size: 11.5px;
  font-weight: 600;
  line-height: 16px;
}

.more-tag {
  font-size: 11px;
  color: var(--text-secondary);
}

.card-footer {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--border-subtle);
  display: flex;
  justify-content: flex-end;
}

.go-order {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  font-size: 13px;
  font-weight: 600;
  color: var(--text-secondary);
  transition: color var(--duration-fast);
}

@media (max-width: 560px) {
  .head-inner {
    padding-top: 28px;
    padding-bottom: 28px;
  }

  .search-form {
    gap: 8px;
  }

  .search-button {
    flex-shrink: 0;
    padding: 0 20px;
  }

  .pagination-wrap {
    justify-content: flex-start;
    overflow-x: auto;
    padding-bottom: var(--space-2);
  }
}

.pagination-wrap {
  margin-top: 32px;
  display: flex;
  justify-content: center;
}

.pagination-wrap :deep(.el-pagination button),
.pagination-wrap :deep(.el-pager li) { min-width: 44px; height: 44px; }
.pagination-wrap :deep(.el-select__wrapper) { min-height: 44px; }
.list-body :deep(.el-empty__description p) { color: var(--text-secondary); }
</style>
