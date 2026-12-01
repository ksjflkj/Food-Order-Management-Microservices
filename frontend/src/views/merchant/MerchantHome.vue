<template>
  <div class="console-page merchant-dashboard" :aria-busy="isRefreshing || loading">
    <ConsolePageHeader
      icon="Shop"
      :title="`老板好，${userStore.userInfo?.username || '商家'}`"
      description="店铺经营实况一屏掌握，数据随订单实时更新"
    >
      <template #status>
        <span class="live-status" role="status" :class="{ 'is-error': loadError }"><span class="live-status__dot" aria-hidden="true"></span>{{ loading ? '数据加载中' : loadError ? '数据加载失败' : '数据已更新' }}</span>
      </template>
      <template #actions>
        <button
          class="refresh-button"
          type="button"
          :disabled="isRefreshing || loading"
          :aria-label="isRefreshing || loading ? '正在刷新数据' : '刷新数据'"
          @click="fetchDashboardData"
        >
          <el-icon :class="{ 'is-spinning': isRefreshing || loading }"><RefreshRight /></el-icon>
          <span>{{ isRefreshing || loading ? '刷新中' : '刷新数据' }}</span>
        </button>
      </template>
    </ConsolePageHeader>

    <AsyncState
      v-if="loading || loadError"
      :loading="loading"
      :error="loadError"
      title="工作台数据加载失败"
      loading-text="工作台数据加载中"
      :rows="5"
      @retry="fetchDashboardData"
    />

    <template v-else>
    <ConsoleSectionHeader title="今日实况" description="按订单创建时间统计" />
    <div class="metric-grid metric-grid--today">
      <MetricCard
        variant="inverse"
        label="今日预计收入"
        :value="todayRevenue.toFixed(2)"
        prefix="¥"
        hint="已支付 / 已接单 / 已完成订单实收合计"
        decoration-icon="Money"
        footer-icon="TrendCharts"
      />
      <MetricCard
        :variant="pendingOrders > 0 ? 'urgent' : 'default'"
        :tone="pendingOrders > 0 ? 'danger' : 'neutral'"
        icon="BellFilled"
        label="待处理订单"
        :value="pendingOrders"
        unit="单"
        :badge="pendingOrders > 0 ? '需跟进' : ''"
        :hint="pendingOrders > 0 ? '尽快接单，超时易引发买家投诉' : '当前没有待处理订单'"
      >
        <template #actions>
          <router-link class="pending-link" to="/merchant/orders">{{ pendingOrders > 0 ? '去处理订单' : '查看订单' }}<el-icon aria-hidden="true"><ArrowRight /></el-icon></router-link>
        </template>
      </MetricCard>
      <MetricCard
        tone="info"
        icon="Document"
        label="今日新增订单"
        :value="todayOrders"
        unit="单"
        hint="今日客流与转化的直接体现"
      />
    </div>

    <ConsoleSectionHeader title="经营累计" description="入驻以来全量数据" />
    <div class="metric-grid metric-grid--total">
      <MetricCard
        tone="brand"
        icon="Wallet"
        label="累计营业额"
        :value="totalRevenue.toFixed(2)"
        prefix="¥"
        hint="入驻以来产生的全部有效流水"
      />
      <MetricCard
        tone="success"
        icon="List"
        label="累计服务订单"
        :value="totalOrders"
        unit="笔"
        hint="每一笔交易都是食客的信任"
      />
      <MetricCard
        tone="warning"
        icon="Goods"
        label="当前在售菜品"
        :value="totalDishes"
        unit="款"
        hint="持续上新可获得更多曝光机会"
      />
    </div>
    </template>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useUserStore } from '@/stores/user'
import { getMerchantOrderList } from '@/api/merchantOrder'
import { getMerchantStatistics } from '@/api/merchantStatistics'
import { getDishPage } from '@/api/dish'
import { ArrowRight, RefreshRight } from '@element-plus/icons-vue'
import AsyncState from '@/components/common/AsyncState.vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import ConsoleSectionHeader from '@/components/common/ConsoleSectionHeader.vue'
import MetricCard from '@/components/common/MetricCard.vue'

const userStore = useUserStore()

const todayRevenue = ref(0)
const totalRevenue = ref(0)
const todayOrders = ref(0)
const totalOrders = ref(0)
const pendingOrders = ref(0)
const totalDishes = ref(0)
const isRefreshing = ref(false)
const loading = ref(true)
const loadError = ref('')

const fetchDashboardData = async () => {
    if (isRefreshing.value) return
    isRefreshing.value = true
    loading.value = true
    loadError.value = ''

    try {
        const [statisticsRes, pendingRes, dishRes] = await Promise.all([
            getMerchantStatistics(),
            getMerchantOrderList({ current: 1, size: 1, status: 'PAID' }),
            getDishPage({ page: 1, pageSize: 1, status: 1 })
        ])
        if (statisticsRes.code !== 200) throw new Error(statisticsRes.message || '经营统计加载失败')
        if (pendingRes.code !== 200) throw new Error(pendingRes.message || '待接单统计加载失败')
        if (dishRes.code !== 200) throw new Error(dishRes.message || '菜品统计加载失败')

        const statistics = statisticsRes.data || {}
        totalOrders.value = Number(statistics.orderCount || 0)
        todayOrders.value = Number(statistics.todayOrderCount || 0)
        pendingOrders.value = Number(pendingRes.data?.total || 0)
        totalRevenue.value = Number(statistics.totalSalesAmount || 0)
        todayRevenue.value = Number(statistics.todaySalesAmount || 0)
        totalDishes.value = dishRes.data.total || 0

    } catch (error) {
        loadError.value = error.message || '获取统计数据失败，请重试'
    } finally {
        loading.value = false
        isRefreshing.value = false
    }
}

onMounted(() => {
    fetchDashboardData()
})
</script>

<style scoped lang="scss">
.merchant-dashboard {
  padding: var(--space-1);
}

.live-status {
  height: var(--control-height-sm);
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
  padding: 0 14px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-full);
  background: var(--surface-raised);
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: 600;
}

.live-status__dot {
  width: 7px;
  height: 7px;
  flex: 0 0 7px;
  border-radius: 50%;
  background: var(--success);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--success) 18%, transparent);
}

.live-status.is-error .live-status__dot { background: var(--danger); box-shadow: none; }

.pending-link {
  min-height: 44px;
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
  color: var(--text-brand);
  font-size: 14px;
  font-weight: 600;
  text-decoration: underline;
  text-underline-offset: 4px;
}

.refresh-button {
  min-height: var(--control-height-lg);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 0 var(--space-4);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--surface);
  color: var(--text-secondary);
  cursor: pointer;
  font-size: 13px;
  font-weight: 700;
  transition: background-color var(--duration-fast) var(--ease-out),
    border-color var(--duration-fast) var(--ease-out),
    opacity var(--duration-fast) var(--ease-out);

  &:hover:not(:disabled) {
    border-color: var(--border-strong);
    background: var(--surface-hover);
  }

  &:disabled {
    opacity: 0.62;
  }
}

.is-spinning {
  animation: refresh-spin 0.8s linear infinite;
}

@keyframes refresh-spin {
  to { transform: rotate(360deg); }
}

.metric-grid {
  display: grid;
  gap: var(--space-4);
  margin-bottom: var(--space-6);
}

.metric-grid--today {
  grid-template-columns: minmax(0, 1.6fr) repeat(2, minmax(0, 1fr));
}

.metric-grid--total {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

@media (max-width: 1200px) {
  .metric-grid--today,
  .metric-grid--total {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .metric-grid--today :deep(.metric-card--inverse) {
    grid-column: span 2;
  }
}

@media (max-width: 720px) {
  .merchant-dashboard {
    padding: 0;
  }

  .metric-grid--today,
  .metric-grid--total {
    grid-template-columns: minmax(0, 1fr);
  }

  .metric-grid--today :deep(.metric-card--inverse) {
    grid-column: auto;
  }

  .metric-grid--today :deep(.metric-card:has(.pending-link)) { order: -1; }
}

@media (max-width: 520px) {
  .refresh-button {
    flex: 1;
  }
}

@media (prefers-reduced-motion: reduce) {
  .is-spinning {
    animation: none;
  }
}
</style>
