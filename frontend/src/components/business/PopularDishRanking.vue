<template>
  <section class="portal-container popular-dishes" aria-labelledby="popular-dishes-title">
    <div class="ranking-head">
      <div>
        <h2 id="popular-dishes-title"><el-icon><Trophy /></el-icon>近 7 天销量榜</h2>
        <p>按支付确认时间统计，扣除已确认退款份数</p>
      </div>
      <el-button text :loading="loading" :disabled="loading" @click="loadRanking">刷新榜单</el-button>
    </div>

    <AsyncState v-if="loading || error" :loading="loading" :error="error" :rows="4"
      title="销量榜暂不可用" loading-text="正在加载近7天销量榜" @retry="loadRanking" />
    <template v-else-if="ranking">
      <div v-if="ranking.items.length" class="dish-grid">
        <router-link v-for="(dish, index) in ranking.items" :key="`${dish.merchantId}:${dish.dishId}`"
          :to="popularDishShopLink(dish)" class="dish-card">
          <div class="dish-cover">
            <el-image v-if="dish.image" :src="dish.image" :alt="dish.dishName" fit="cover" loading="lazy">
              <template #error><div class="dish-placeholder"><el-icon><Food /></el-icon></div></template>
            </el-image>
            <div v-else class="dish-placeholder"><el-icon><Food /></el-icon></div>
            <span class="dish-rank" :class="{ 'is-top': index < 3 }">TOP {{ index + 1 }}</span>
          </div>
          <div class="dish-body">
            <h3 :title="dish.dishName">{{ dish.dishName }}</h3>
            <p class="shop-name" :title="dish.shopName">{{ dish.shopName }}</p>
            <p class="sales-quantity">近7天售出 <strong>{{ dish.salesQuantity }}</strong> 份</p>
            <div class="dish-bottom">
              <span class="dish-price">¥{{ popularDishPrice(dish.price) }}<small v-if="dish.hasSpecs"> 起</small></span>
              <span class="shop-action">进店选购 →</span>
            </div>
          </div>
        </router-link>
      </div>
      <el-empty v-else :image-size="80" description="近7天暂无可售菜品的销量记录" />
      <p class="ranking-window">统计截至 {{ rankingUpdatedLabel(ranking.windowEnd) }}（北京时间） · 最近7×24小时 · 数据最多缓存1分钟</p>
    </template>
  </section>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { Food, Trophy } from '@element-plus/icons-vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { getPopularDishRanking } from '@/api/userMerchant'
import { normalizePopularDishRanking, popularDishPrice, popularDishShopLink, rankingUpdatedLabel } from '@/utils/popularDishes'

const ranking = ref(null)
const loading = ref(true)
const error = ref('')
let requestVersion = 0

async function loadRanking() {
  const version = ++requestVersion
  loading.value = true
  error.value = ''
  try {
    const result = await getPopularDishRanking()
    if (version !== requestVersion) return
    if (!result || result.code !== 200) throw new Error('Ranking unavailable')
    ranking.value = normalizePopularDishRanking(result.data)
  } catch {
    if (version !== requestVersion) return
    ranking.value = null
    error.value = '销量榜暂时无法加载，请稍后重试。商家浏览不受影响。'
  } finally {
    if (version === requestVersion) loading.value = false
  }
}

onMounted(loadRanking)
onBeforeUnmount(() => { requestVersion++ })
</script>

<style scoped lang="scss">
.popular-dishes { margin-top: 40px; }
.popular-dishes :deep(.el-empty__description p) { color: var(--text-secondary); }
.ranking-head { display: flex; align-items: flex-end; justify-content: space-between; gap: 12px; margin-bottom: 18px; }
.ranking-head h2 { display: flex; align-items: center; gap: 8px; margin: 0; font-family: var(--font-display); font-size: 24px; font-weight: 700; color: var(--text-primary); }
.ranking-head h2 .el-icon { color: var(--brand-500); }
.ranking-head p { margin: 6px 0 0; font-size: 13px; color: var(--text-secondary); }
.dish-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 16px; }
.dish-card { min-width: 0; border: 1px solid var(--border-default); border-radius: var(--radius-lg); overflow: hidden; background: var(--surface); color: var(--text-primary); transition: box-shadow var(--duration-fast), transform var(--duration-fast); }
.dish-card:hover { transform: translateY(-2px); box-shadow: var(--shadow-2); }
.dish-card:focus-visible { outline: 2px solid var(--brand-500); outline-offset: 3px; }
.dish-cover { position: relative; aspect-ratio: 4 / 3; background: var(--surface-soft); }
.dish-cover .el-image { width: 100%; height: 100%; display: block; }
.dish-placeholder { width: 100%; height: 100%; display: grid; place-items: center; color: var(--brand-400); font-size: 32px; }
.dish-rank { position: absolute; top: 10px; left: 10px; padding: 4px 9px; border-radius: var(--radius-full); background: var(--surface); color: var(--text-secondary); font-size: 12px; font-weight: 700; }
.dish-rank.is-top { background: var(--action-primary-bg); color: var(--action-primary-text); }
.dish-body { padding: 14px; }
.dish-body h3, .shop-name { overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
.dish-body h3 { margin: 0; font-size: 16px; font-weight: 700; }
.shop-name { margin: 5px 0 10px; color: var(--text-secondary); font-size: 12px; }
.sales-quantity { margin: 0; color: var(--text-brand); font-size: 12px; }
.dish-bottom { display: flex; align-items: baseline; justify-content: space-between; flex-wrap: wrap; gap: 5px; margin-top: 12px; }
.dish-price { color: var(--text-brand); font-size: 18px; font-weight: 700; font-variant-numeric: tabular-nums; }
.dish-price small { font-size: 12px; font-weight: 400; }
.shop-action { color: var(--text-secondary); font-size: 12px; }
.ranking-window { margin: 16px 0 0; color: var(--text-secondary); font-size: 12px; line-height: 1.7; }
.ranking-head .el-button { min-height: 44px; flex-shrink: 0; }
@media (max-width: 900px) { .dish-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 520px) { .dish-grid { gap: 10px; } .dish-body { padding: 10px; } .ranking-head { align-items: flex-start; } .ranking-head h2 { font-size: 21px; } }
</style>
