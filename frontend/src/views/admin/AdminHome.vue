<template>
  <div class="console-page admin-polish admin-dashboard">
    <ConsolePageHeader title="运营驾驶舱" description="平台核心经营指标、交易健康与近 7 日走势" :icon="DataBoard">
      <template #status>
        <span class="live-status" :class="{ 'is-error': loadError }">
          <span class="live-status__dot"></span>
          {{ loading ? '平台数据同步中' : loadError ? '平台数据同步失败' : '平台监控中' }}
        </span>
      </template>
      <template #actions>
        <el-button type="primary" :loading="loading" @click="loadData">
          <el-icon><Refresh /></el-icon>刷新面板
        </el-button>
      </template>
    </ConsolePageHeader>

    <AsyncState
      v-if="loading || loadError"
      :loading="loading"
      :error="loadError"
      title="平台数据加载失败"
      loading-text="平台数据加载中"
      :rows="6"
      @retry="loadData"
    />

    <template v-else>
    <ConsoleSectionHeader title="平台核心战报" description="成交、用户、商家与订单规模" />
    <div class="metrics-grid">
      <MetricCard
        class="metric-card--lead"
        label="平台累计成交额"
        :value="formatMoney(dashboard.totalSalesAmount)"
        prefix="¥"
        hint="按已产生交易流水的订单汇总"
        :icon="Money"
        :decoration-icon="Money"
        variant="inverse"
      />

      <MetricCard
        v-for="item in metricCards"
        :key="item.label"
        :label="item.label"
        :value="item.value"
        :prefix="item.prefix"
        :unit="item.unit"
        :hint="item.meta"
        :icon="item.icon"
        :tone="item.tone"
      />
    </div>

    <ConsoleSectionHeader class="analysis-section-header" title="经营走势与交易健康" description="观察平台成交变化与异常交易占比" />
    <div class="analysis-grid">
      <section class="analysis-panel">
        <div class="panel-header">
          <div class="panel-title-group">
            <h3>近 7 日成交趋势</h3>
            <p>成交额与成交订单量</p>
          </div>
          <div class="panel-icon icon-trend">
            <el-icon><TrendCharts /></el-icon>
          </div>
        </div>
        <div v-if="hasDailySales" ref="trendChartRef" class="chart-container"></div>
        <div v-else class="empty-state">
          <el-icon><TrendCharts /></el-icon>
          <span>近 7 日暂无成交趋势数据</span>
        </div>
        <details v-if="hasDailySales" class="chart-data">
          <summary>查看每日成交明细</summary>
          <table>
            <caption class="visually-hidden">近 7 日成交金额与订单量</caption>
            <thead><tr><th scope="col">日期</th><th scope="col">成交额</th><th scope="col">成交订单</th></tr></thead>
            <tbody><tr v-for="day in dashboard.dailySales" :key="day.date"><td>{{ day.date }}</td><td>¥{{ formatMoney(day.totalAmount) }}</td><td>{{ day.orderCount }} 单</td></tr></tbody>
          </table>
        </details>
      </section>

      <section class="analysis-panel">
        <div class="panel-header">
          <div class="panel-title-group">
            <h3>交易健康度</h3>
            <p>支付转化与退款 / 取消情况</p>
          </div>
          <div class="panel-icon icon-health">
            <el-icon><DataAnalysis /></el-icon>
          </div>
        </div>
        <div class="rate-list">
          <div class="rate-item">
            <div class="rate-row">
              <span>成交转化率</span>
              <strong>{{ formatPercent(dashboard.orderConversionRate) }}%</strong>
            </div>
            <el-progress
              :percentage="toPercentNumber(dashboard.orderConversionRate)"
              :show-text="false"
              :stroke-width="8"
              color="var(--success)"
            />
          </div>
          <div class="rate-item">
            <div class="rate-row">
              <span>退款 / 取消率</span>
              <strong>{{ formatPercent(dashboard.refundRate) }}%</strong>
            </div>
            <el-progress
              :percentage="toPercentNumber(dashboard.refundRate)"
              :show-text="false"
              :stroke-width="8"
              color="var(--danger)"
            />
          </div>
          <div class="status-row">
            <div class="status-tile">
              <span>有效商家</span>
              <strong>{{ dashboard.activeMerchantCount ?? 0 }}</strong>
            </div>
            <div class="status-tile">
              <span>待提升空间</span>
              <strong>{{ pendingMerchantCount }}</strong>
            </div>
          </div>
          <div class="status-row">
            <div class="status-tile tile-danger">
              <span>累计退款额</span>
              <strong>¥{{ formatMoney(dashboard.refundAmount) }}</strong>
            </div>
            <div class="status-tile tile-danger">
              <span>今日退款额</span>
              <strong>¥{{ formatMoney(dashboard.todayRefundAmount) }}</strong>
            </div>
          </div>
        </div>
      </section>
    </div>
    </template>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, ref } from 'vue'
import { use } from 'echarts/core'
import { BarChart, LineChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { getAdminDashboard } from '@/api/adminDashboard'
import { getChartThemeColors } from '@/utils/chartTheme'
import { useECharts } from '@/composables/useECharts'
import AsyncState from '@/components/common/AsyncState.vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import ConsoleSectionHeader from '@/components/common/ConsoleSectionHeader.vue'
import MetricCard from '@/components/common/MetricCard.vue'
import {
  CircleCheck,
  Coin,
  DataAnalysis,
  DataBoard,
  Goods,
  List,
  Money,
  Refresh,
  Shop,
  Tickets,
  TrendCharts,
  User,
  Wallet,
  Warning
} from '@element-plus/icons-vue'

use([BarChart, LineChart, GridComponent, LegendComponent, TooltipComponent, CanvasRenderer])

const dashboard = ref({})
const trendChartRef = ref(null)
const loading = ref(true)
const loadError = ref('')

const hasDailySales = computed(() => (dashboard.value.dailySales || []).length > 0)

const { setOption: setTrendOption, dispose: disposeTrend } = useECharts(trendChartRef, {
  onThemeChange: () => {
    initTrendChart()
  }
})

const metricCards = computed(() => [
  {
    label: '净销售额',
    value: formatMoney(dashboard.value.netSalesAmount),
    prefix: '¥',
    meta: '成交额扣除退款后',
    icon: Wallet,
    tone: 'brand'
  },
  {
    label: '今日成交额',
    value: formatMoney(dashboard.value.todaySalesAmount),
    prefix: '¥',
    meta: '今天已产生交易流水',
    icon: Coin,
    tone: 'brand'
  },
  {
    label: '今日订单',
    value: dashboard.value.todayOrderCount ?? 0,
    unit: '单',
    meta: `今日成交 ${dashboard.value.todayPaidOrderCount ?? 0} 单`,
    icon: Tickets,
    tone: 'success'
  },
  {
    label: '累计退款额',
    value: formatMoney(dashboard.value.refundAmount),
    prefix: '¥',
    meta: `今日退款 ¥${formatMoney(dashboard.value.todayRefundAmount)}`,
    icon: Warning,
    tone: 'danger'
  },
  {
    label: '平台注册用户',
    value: dashboard.value.userCount ?? 0,
    unit: '人',
    meta: '已注册账号总数',
    icon: User,
    tone: 'info'
  },
  {
    label: '入驻商家',
    value: dashboard.value.merchantCount ?? 0,
    unit: '家',
    meta: '商户资料总量',
    icon: Shop,
    tone: 'info'
  },
  {
    label: '平台菜品',
    value: dashboard.value.dishCount ?? 0,
    unit: '个',
    meta: '可运营菜品池',
    icon: Goods,
    tone: 'warning'
  },
  {
    label: '累计订单',
    value: dashboard.value.orderCount ?? 0,
    unit: '单',
    meta: '平台订单总量',
    icon: List,
    tone: 'neutral'
  },
  {
    label: '成交订单',
    value: dashboard.value.paidOrderCount ?? 0,
    unit: '单',
    meta: '已产生交易流水',
    icon: CircleCheck,
    tone: 'success'
  }
])

const pendingMerchantCount = computed(() => {
  const total = Number(dashboard.value.merchantCount || 0)
  const active = Number(dashboard.value.activeMerchantCount || 0)
  return Math.max(total - active, 0)
})

const formatMoney = (value) => Number(value || 0).toFixed(2)
const formatPercent = (value) => Number(value || 0).toFixed(2)
const toPercentNumber = (value) => Math.min(Math.max(Number(value || 0), 0), 100)

const initTrendChart = () => {
  if (!trendChartRef.value || !hasDailySales.value) {
    disposeTrend()
    return
  }

  const chartColors = getChartThemeColors()
  const dailySales = dashboard.value.dailySales || []
  const dates = dailySales.map((item) => item.date)
  const amounts = dailySales.map((item) => Number(item.totalAmount || 0))
  const counts = dailySales.map((item) => Number(item.orderCount || 0))

  setTrendOption({
    tooltip: {
      trigger: 'axis',
      backgroundColor: chartColors.surface,
      borderColor: chartColors.border,
      borderWidth: 1,
      textStyle: { color: chartColors.text },
      extraCssText: 'box-shadow: 0 8px 24px rgba(1, 8, 18, 0.18); border-radius: 8px;'
    },
    legend: {
      top: 0,
      data: ['成交额', '成交订单'],
      textStyle: { color: chartColors.muted }
    },
    grid: {
      top: 44,
      left: 12,
      right: 12,
      bottom: 8,
      containLabel: true
    },
    xAxis: {
      type: 'category',
      data: dates,
      axisLine: { lineStyle: { color: chartColors.border } },
      axisLabel: { color: chartColors.muted }
    },
    yAxis: [
      {
        type: 'value',
        name: '元',
        axisLabel: { color: chartColors.muted },
        splitLine: { lineStyle: { color: chartColors.grid } }
      },
      {
        type: 'value',
        name: '单',
        axisLabel: { color: chartColors.muted },
        splitLine: { show: false }
      }
    ],
    series: [
      {
        name: '成交额',
        type: 'bar',
        barMaxWidth: 28,
        data: amounts,
        itemStyle: {
          color: chartColors.brand,
          borderRadius: [8, 8, 0, 0]
        }
      },
      {
        name: '成交订单',
        type: 'line',
        yAxisIndex: 1,
        data: counts,
        smooth: true,
        symbolSize: 7,
        itemStyle: { color: chartColors.success },
        lineStyle: { width: 3, color: chartColors.success }
      }
    ]
  })
}

const loadData = async () => {
  disposeTrend()
  loading.value = true
  loadError.value = ''
  let shouldRender = false
  try {
    const res = await getAdminDashboard()
    if (res.code !== 200) throw new Error(res.message || '平台数据加载失败')
    dashboard.value = res.data || {}
    shouldRender = true
  } catch (error) {
    loadError.value = error.message || '平台数据加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
  if (shouldRender) {
    await nextTick()
    initTrendChart()
  }
}

onMounted(() => {
  loadData()
})
</script>

<style scoped lang="scss">
.live-status {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: 600;
}

.live-status__dot {
  width: 8px;
  height: 8px;
  border-radius: var(--radius-full);
  background: var(--success);
  box-shadow: 0 0 0 4px var(--status-success-soft);
}

.live-status.is-error {
  color: var(--text-danger);
}

.live-status.is-error .live-status__dot {
  background: var(--danger);
  box-shadow: 0 0 0 4px var(--status-danger-soft);
}

/* ---------- 指标网格 ---------- */
.metrics-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--space-4);
}

.metric-card--lead {
  grid-column: span 2;
}

.analysis-section-header {
  margin-top: var(--space-8);
}

/* ---------- 分析区 ---------- */
.analysis-grid {
  display: grid;
  grid-template-columns: minmax(0, 2fr) minmax(320px, 1fr);
  gap: 16px;
}

.analysis-panel {
  min-width: 0;
  min-height: 420px;
  padding: 22px 24px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  background: var(--surface-raised);
  box-shadow: none;
  transition: border-color var(--duration-fast);

  &:hover {
    border-color: var(--border-strong);
  }
}

.panel-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.panel-title-group {
  h3 {
    margin: 0 0 4px;
    color: var(--text-primary);
    font-size: 15px;
    font-weight: 700;
  }

  p {
    margin: 0;
    color: var(--text-secondary);
    font-size: 12px;
  }
}

.panel-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  border-radius: var(--radius-md);
  font-size: 19px;
}

.icon-trend {
  background: var(--brand-100);
  color: var(--text-brand);
}

.icon-health {
  background: color-mix(in srgb, var(--info) 10%, transparent);
  color: var(--info);
}

.chart-container {
  width: 100%;
  height: 340px;
}

.empty-state {
  height: 340px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--space-3);
  border: 1px dashed var(--border-default);
  border-radius: var(--radius-md);
  color: var(--text-secondary);
  font-size: 14px;
  font-weight: 600;
}

.empty-state .el-icon {
  font-size: 34px;
}

/* 健康度列表 */
.rate-list {
  display: flex;
  flex-direction: column;
  gap: 20px;
  padding-top: 6px;
}

.rate-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: 600;

  strong {
    color: var(--text-primary);
    font-family: var(--font-display);
    font-size: 18px;
    font-weight: 700;
    font-variant-numeric: tabular-nums;
  }
}

.status-row {
  display: flex;
  align-items: stretch;
  gap: 12px;

  &:first-of-type {
    padding-top: 14px;
    border-top: 1px solid var(--border-subtle);
  }
}

.status-tile {
  flex: 1;
  padding: 14px 16px;
  border-radius: var(--radius-md);
  background: var(--surface-soft);

  span {
    display: block;
    margin-bottom: 6px;
    color: var(--text-secondary);
    font-size: 12px;
    font-weight: 600;
  }

  strong {
    color: var(--text-primary);
    font-family: var(--font-display);
    font-size: 22px;
    font-weight: 700;
    line-height: 1.1;
    font-variant-numeric: tabular-nums;
  }

  &.tile-danger strong {
    color: var(--text-danger);
    font-size: 19px;
  }
}

/* ---------- 响应式 ---------- */
@media (max-width: 1400px) {
  .metrics-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .metric-card--lead {
    grid-column: span 2;
  }
}

@media (max-width: 1100px) {
  .analysis-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 900px) {
  .metrics-grid {
    grid-template-columns: 1fr;
  }

  .metric-card--lead {
    grid-column: span 1;
  }
}
</style>
