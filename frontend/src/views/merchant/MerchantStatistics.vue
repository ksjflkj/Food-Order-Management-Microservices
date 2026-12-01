<template>
  <div class="console-page merchant-polish merchant-statistics">
    <ConsolePageHeader
      title="商户数据罗盘"
      description="近 7 日经营趋势、履约效率和热销菜品排行"
      :icon="DataAnalysis"
    >
      <template #status>
        <span class="sync-status" :class="{ 'is-error': loadError }">
          <span class="sync-status__dot"></span>
          {{ loading ? '经营数据同步中' : loadError ? '经营数据同步失败' : '经营数据已同步' }}
        </span>
      </template>
      <template #actions>
        <el-button type="primary" :loading="loading" @click="loadData">
          <el-icon><Refresh /></el-icon>
          刷新面板
        </el-button>
      </template>
    </ConsolePageHeader>

    <AsyncState
      v-if="loading || loadError"
      :loading="loading"
      :error="loadError"
      title="经营数据加载失败"
      loading-text="经营数据加载中"
      :rows="6"
      @retry="loadData"
    />

    <template v-else>
      <ConsoleSectionHeader title="近 7 日经营战报" description="成交、履约和退款等核心经营指标" />
      <div class="metrics-grid priority-grid">
        <MetricCard
          v-for="item in metricCards"
          :key="item.label"
          :label="item.label"
          :value="item.value"
          :prefix="item.prefix"
          :unit="item.suffix"
          :hint="item.desc"
          :icon="item.icon"
          :tone="item.tone"
          :variant="item.highlight ? 'inverse' : 'default'"
          :decoration-icon="item.highlight ? Money : null"
          :class="{ 'metric-card--lead': item.highlight }"
        />
      </div>

      <ConsoleSectionHeader class="chart-section-header" title="趋势图表和热销排行" description="查看每日变化和商品销售结构" />
      <div class="charts-grid">
        <section class="analysis-panel sales-panel">
          <div class="panel-header">
            <div>
              <h3>近 7 日销售额与单量趋势</h3>
              <p>成交金额和履单数量变化</p>
            </div>
            <div class="panel-icon trend-icon">
              <el-icon><TrendCharts /></el-icon>
            </div>
          </div>
          <div v-if="hasDailySales" ref="salesChartRef" class="chart-container"></div>
          <details v-if="hasDailySales" class="chart-data">
            <summary>查看每日成交明细</summary>
            <table><caption class="visually-hidden">近 7 日成交金额与订单量</caption><thead><tr><th scope="col">日期</th><th scope="col">成交额</th><th scope="col">订单</th></tr></thead><tbody><tr v-for="day in statistics.dailySales" :key="day.date"><td>{{ day.date }}</td><td>¥{{ formatMoney(day.totalAmount) }}</td><td>{{ day.orderCount }} 笔</td></tr></tbody></table>
          </details>
          <div v-else class="empty-state">
            <el-icon><TrendCharts /></el-icon>
            <span>近 7 日暂无成交趋势数据</span>
          </div>
        </section>

        <section class="analysis-panel hot-panel">
          <div class="panel-header">
            <div>
              <h3>热销菜品 Top 5</h3>
              <p>按销售份数排序</p>
            </div>
            <div class="panel-icon hot-icon">
              <el-icon><PieChart /></el-icon>
            </div>
          </div>
          <div v-if="hasHotDishes" ref="hotDishesChartRef" class="chart-container"></div>
          <ol v-if="hasHotDishes" class="hot-dish-values" aria-label="热销菜品销量"><li v-for="dish in statistics.hotDishes" :key="dish.dishId"><span>{{ dish.dishName || `菜品#${dish.dishId}` }}</span><strong>{{ dish.salesCount || 0 }} 份</strong></li></ol>
          <div v-else class="empty-state">
            <el-icon><Dish /></el-icon>
            <span>暂无热销菜品数据</span>
          </div>
        </section>
      </div>
    </template>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, ref } from 'vue'
import { use } from 'echarts/core'
import { BarChart, LineChart, PieChart as PieSeriesChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { getMerchantStatistics } from '@/api/merchantStatistics'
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
  Dish,
  Money,
  PieChart,
  Refresh,
  Tickets,
  TrendCharts,
  Wallet,
  Warning
} from '@element-plus/icons-vue'

use([
  BarChart,
  LineChart,
  PieSeriesChart,
  GridComponent,
  LegendComponent,
  TooltipComponent,
  CanvasRenderer
])

const statistics = ref({
  orderCount: 0,
  paidOrderCount: 0,
  totalSalesAmount: 0,
  refundAmount: 0,
  netSalesAmount: 0,
  todayOrderCount: 0,
  todayPaidOrderCount: 0,
  todaySalesAmount: 0,
  todayRefundAmount: 0,
  averageOrderAmount: 0,
  orderConversionRate: 0,
  refundRate: 0,
  dailySales: [],
  hotDishes: []
})

const salesChartRef = ref(null)
const hotDishesChartRef = ref(null)
const loading = ref(true)
const loadError = ref('')

const hasDailySales = computed(() => (statistics.value.dailySales || []).length > 0)
const hasHotDishes = computed(() => (statistics.value.hotDishes || []).length > 0)

const { setOption: setSalesOption, dispose: disposeSales } = useECharts(salesChartRef, {
  onThemeChange: () => renderCharts()
})
const { setOption: setHotOption, dispose: disposeHot } = useECharts(hotDishesChartRef)

const metricCards = computed(() => [
  {
    label: '近 7 日成交额',
    value: formatMoney(statistics.value.totalSalesAmount),
    desc: '已产生交易流水的订单金额',
    icon: Money,
    tone: 'brand',
    highlight: true,
    prefix: '¥'
  },
  {
    label: '净营业额',
    value: formatMoney(statistics.value.netSalesAmount),
    desc: '扣除退款后的实际收入',
    icon: Wallet,
    tone: 'brand',
    prefix: '¥'
  },
  {
    label: '成交订单量',
    value: statistics.value.paidOrderCount,
    suffix: '笔',
    desc: '近 7 日已付款总单量',
    icon: CircleCheck,
    tone: 'success'
  },
  {
    label: '退款金额',
    value: formatMoney(statistics.value.refundAmount),
    desc: '取消及申请退款合计',
    icon: Coin,
    tone: 'danger',
    prefix: '¥'
  },
  {
    label: '笔单价',
    value: formatMoney(statistics.value.averageOrderAmount),
    desc: '近 7 日平均每单成交额',
    icon: Tickets,
    tone: 'info',
    prefix: '¥'
  },
  {
    label: '退款/取消率',
    value: formatPercent(statistics.value.refundRate),
    suffix: '%',
    desc: '取消与退款订单占比',
    icon: Warning,
    tone: 'warning'
  }
])

const formatMoney = (value) => Number(value || 0).toFixed(2)
const formatPercent = (value) => Number(value || 0).toFixed(2)

const initSalesChart = () => {
  if (!salesChartRef.value || !hasDailySales.value) {
    disposeSales()
    return
  }

  const chartColors = getChartThemeColors()
  const dailySales = statistics.value.dailySales || []
  const dates = dailySales.map((item) => item.date)
  const amounts = dailySales.map((item) => Number(item.totalAmount || 0))
  const counts = dailySales.map((item) => Number(item.orderCount || 0))

  setSalesOption({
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
      data: ['销售额', '成交订单'],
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
        name: '销售额',
        type: 'bar',
        barMaxWidth: 30,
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

const initHotDishesChart = () => {
  if (!hotDishesChartRef.value || !hasHotDishes.value) {
    disposeHot()
    return
  }

  const chartColors = getChartThemeColors()
  const data = statistics.value.hotDishes.map((item) => ({
    name: item.dishName || `菜品#${item.dishId}`,
    value: Number(item.salesCount || 0)
  }))

  setHotOption({
    tooltip: {
      trigger: 'item',
      formatter: '{b}<br/>售出 {c} 份，占比 {d}%',
      backgroundColor: chartColors.surface,
      borderColor: chartColors.border,
      borderWidth: 1,
      textStyle: { color: chartColors.text },
      extraCssText: 'box-shadow: 0 8px 24px rgba(1, 8, 18, 0.18); border-radius: 8px;'
    },
    legend: {
      bottom: 0,
      left: 'center',
      itemWidth: 10,
      itemHeight: 10,
      textStyle: { color: chartColors.muted }
    },
    color: [chartColors.brand, chartColors.success, '#2563eb', '#e11d48', '#c026d3'],
    series: [
      {
        name: '热销菜品',
        type: 'pie',
        radius: ['42%', '68%'],
        center: ['50%', '42%'],
        avoidLabelOverlap: true,
        label: {
          show: false
        },
        emphasis: {
          label: {
            show: true,
            fontSize: 15,
            fontWeight: 700,
            color: chartColors.text
          }
        },
        labelLine: { show: false },
        itemStyle: {
          borderColor: chartColors.surface,
          borderWidth: 2,
          borderRadius: 8
        },
        data
      }
    ]
  })
}

const renderCharts = async () => {
  await nextTick()
  initSalesChart()
  initHotDishesChart()
}

const loadData = async () => {
  disposeSales()
  disposeHot()
  loading.value = true
  loadError.value = ''
  let shouldRender = false
  try {
    const res = await getMerchantStatistics()
    if (res.code !== 200) throw new Error(res.message || '经营数据加载失败')
    statistics.value = {
      ...statistics.value,
      ...(res.data || {})
    }
    shouldRender = true
  } catch (error) {
    loadError.value = error.message || '经营数据加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
  if (shouldRender) await renderCharts()
}


onMounted(() => {
  loadData()
})
</script>

<style scoped>
.sync-status {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: 600;
}

.sync-status__dot {
  width: 8px;
  height: 8px;
  border-radius: var(--radius-full);
  background: var(--success);
  box-shadow: 0 0 0 4px var(--status-success-soft);
}

.sync-status.is-error {
  color: var(--text-danger);
}

.sync-status.is-error .sync-status__dot {
  background: var(--danger);
  box-shadow: 0 0 0 4px var(--status-danger-soft);
}

.metrics-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--space-4);
}

.metric-card--lead {
  grid-column: span 2;
}

.chart-section-header {
  margin-top: var(--space-8);
}

.charts-grid {
  display: grid;
  grid-template-columns: minmax(0, 2fr) minmax(320px, 1fr);
  gap: var(--space-4);
}

.analysis-panel {
  min-width: 0;
  min-height: 420px;
  padding: var(--space-5);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  background: var(--surface-raised);
}

.panel-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-4);
  margin-bottom: var(--space-4);
}

.panel-header h3 {
  margin: 0 0 6px;
  color: var(--text-primary);
  font-size: 16px;
  font-weight: 700;
}

.panel-header p {
  margin: 0;
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: 500;
}

.panel-icon {
  width: 44px;
  height: 44px;
  flex: 0 0 44px;
  border-radius: var(--radius-md);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 22px;
}

.trend-icon {
  background: var(--status-warning-soft);
  color: var(--text-brand);
}

.hot-icon {
  background: var(--status-info-soft);
  color: var(--info);
}

.chart-container {
  width: 100%;
  height: 360px;
}

.empty-state {
  height: 360px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  border: 1px dashed var(--border-default);
  border-radius: var(--radius-md);
  color: var(--text-secondary);
  font-size: 14px;
  font-weight: 600;
}

.empty-state .el-icon {
  font-size: 34px;
}

@media (max-width: 1200px) {
  .metrics-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 1100px) {
  .charts-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 720px) {
  .metrics-grid {
    grid-template-columns: 1fr;
  }

  .metric-card--lead {
    grid-column: span 1;
  }

  .analysis-panel {
    min-height: 380px;
    padding: var(--space-4);
  }

  .chart-container,
  .empty-state {
    height: 320px;
  }
}
</style>

<style scoped>
.hot-dish-values { margin: 16px 0 0; padding-left: 24px; }
.hot-dish-values li { padding: 8px 0; color: var(--text-primary); }
.hot-dish-values span { overflow-wrap: anywhere; }
.hot-dish-values strong { display: block; color: var(--text-secondary); font-variant-numeric: tabular-nums; }
</style>
