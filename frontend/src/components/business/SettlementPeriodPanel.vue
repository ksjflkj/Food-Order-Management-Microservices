<template>
  <el-card class="period-panel" shadow="never">
    <template #header><div class="period-toolbar"><strong>订单应得与账期账单</strong><el-button :loading="loading" @click="load">刷新账期</el-button></div></template>
    <el-empty v-if="!merchantId" description="选择商家后查看账期" />
    <template v-else>
      <el-alert v-if="error" :title="error" type="warning" :closable="false" />
      <el-tabs v-model="tab">
        <el-tab-pane label="订单应得" name="items">
          <div class="period-toolbar">
            <el-select v-model="state" aria-label="结算状态" style="width:150px" @change="filterItems">
              <el-option label="全部结算状态" value="ALL" /><el-option label="待结算" value="PENDING" /><el-option label="已释放" value="RELEASED" />
            </el-select>
            <span>筛选合计 {{ totals.orders || 0 }} 笔 · 原收入 ¥{{ centsText(totals.grossCents || 0) }} · 佣金 ¥{{ centsText(totals.commissionCents || 0) }} · 净应得 ¥{{ centsText(totals.netCents || 0) }} · 待结算 ¥{{ centsText(totals.pendingCents || 0) }}</span>
          </div>
          <!-- 隐藏页签不创建表格，原生滚动条避免自绘滚动条与表格相互触发尺寸重算。 -->
          <el-table v-if="tab === 'items'" :data="items" v-loading="loading" native-scrollbar>
            <el-table-column prop="orderId" label="订单" width="85" /><el-table-column label="结算规则" min-width="180"><template #default="{ row }"><span :title="row.ruleVersion">{{ settlementRuleLabel(row.ruleVersion) }}</span></template></el-table-column>
            <el-table-column label="计佣基数" min-width="110"><template #default="{ row }">¥{{ centsText(row.commissionBaseCents) }}</template></el-table-column>
            <el-table-column label="原商品 / 商家优惠 / 平台补贴" min-width="210"><template #default="{ row }">¥{{ centsText(row.goodsCents) }} / ¥{{ centsText(row.merchantDiscountCents) }} / ¥{{ centsText(row.platformDiscountCents) }}</template></el-table-column>
            <el-table-column label="包装 / 配送" min-width="140"><template #default="{ row }">¥{{ centsText(row.packagingCents) }} / ¥{{ centsText(row.deliveryCents) }}</template></el-table-column>
            <el-table-column label="佣金 / 调整净额" min-width="145"><template #default="{ row }">¥{{ centsText(row.commissionCents) }} / ¥{{ centsText(row.netAdjustedCents) }}</template></el-table-column>
            <el-table-column label="待结算" min-width="105"><template #default="{ row }">¥{{ centsText(row.pendingCents) }}</template></el-table-column>
            <el-table-column label="到期时间（UTC）" min-width="185"><template #default="{ row }">{{ row.dueAt || '等待完成收入事实' }}</template></el-table-column>
            <el-table-column label="状态" min-width="100"><template #default="{ row }">{{ row.released ? '已释放' : '待结算' }}</template></el-table-column>
          </el-table>
          <el-pagination v-model:current-page="itemPage" :page-size="10" :total="itemTotal" layout="prev, pager, next, total" @current-change="loadItems" />
        </el-tab-pane>
        <el-tab-pane label="账期账单" name="statements">
          <div class="period-toolbar">
            <el-date-picker v-model="range" type="daterange" value-format="YYYY-MM-DD" start-placeholder="开始账期" end-placeholder="结束账期" @change="filterBills" />
            <template v-if="admin"><el-date-picker v-model="generateDate" type="date" value-format="YYYY-MM-DD" placeholder="已结束账期" /><el-button :disabled="!generateDate" :loading="generating" @click="generate">生成账单</el-button></template>
          </div>
          <el-table v-if="tab === 'statements'" :data="statements" v-loading="loading" native-scrollbar>
            <el-table-column prop="periodDate" label="账期" /><el-table-column prop="timeZone" label="账期时区" />
            <el-table-column label="状态"><template #default="{ row }">{{ row.status === 'DONE' ? '已生成' : '生成中' }}</template></el-table-column>
            <el-table-column label="操作"><template #default="{ row }"><el-button link type="primary" @click="showDetail(row.id)">查看账单</el-button></template></el-table-column>
          </el-table>
          <el-pagination v-model:current-page="billPage" :page-size="10" :total="billTotal" layout="prev, pager, next, total" @current-change="loadBills" />
        </el-tab-pane>
      </el-tabs>
    </template>
    <el-dialog v-model="detailVisible" title="账单明细" width="min(1200px, 95vw)" :destroy-on-close="true">
      <template v-if="detail">
        <p>{{ detail.statement.periodDate }} · {{ detail.statement.timeZone }}</p>
        <el-alert v-if="detail.statement.status !== 'DONE'" title="账单生成中，当前明细尚未完整，请稍后刷新" type="info" :closable="false" />
        <template v-else>
          <el-table :data="balanceRows" native-scrollbar><el-table-column prop="label" label="资金池" /><el-table-column prop="opening" label="期初（元）" /><el-table-column prop="change" label="本期变化（元）" /><el-table-column prop="closing" label="期末（元）" /></el-table>
          <p>本期完整明细 {{ detail.totals.count }} 笔 · 净应得变化 ¥{{ centsText(detail.totals.earned) }}</p>
        </template>
        <el-table :data="detail.page.records" v-loading="detailLoading" native-scrollbar>
          <el-table-column prop="ledgerId" label="流水" width="80" /><el-table-column prop="orderId" label="原订单" width="90" /><el-table-column label="资金动作" min-width="155"><template #default="{ row }">{{ settlementEventText(row.eventType) }}</template></el-table-column>
          <el-table-column prop="originStatementId" label="原账单" width="90" />
          <el-table-column label="提现 / 原出款" min-width="180"><template #default="{ row }">{{ row.withdrawId || '-' }} / {{ row.payoutNo || '-' }}</template></el-table-column>
          <el-table-column label="实际付款 / 本地记账时间（上海）" min-width="230"><template #default="{ row }">{{ statementTime(row.paidTime) }}<br>{{ statementTime(row.bookedAt) }}</template></el-table-column>
          <el-table-column v-for="(label, key) in settlementPoolLabels" :key="key" :label="label + '变化'" min-width="108"><template #default="{ row }">¥{{ centsText(row[lineFields[key]]) }}</template></el-table-column>
        </el-table>
        <el-pagination v-model:current-page="detailPage" :page-size="10" :total="detail.page.total" layout="prev, pager, next, total" @current-change="loadDetail" />
      </template>
    </el-dialog>
  </el-card>
</template>

<script setup>
import { ref, computed, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { getSettlementItems, getSettlementStatements, getSettlementStatement, generateSettlementStatement } from '@/api/settlement'
import { centsText, statementBalances, settlementPoolLabels, settlementEventText, settlementRuleLabel, createSettlementRequestGuard } from '@/utils/settlementPeriod'
const props = defineProps({ merchantId: { type: Number, default: null }, admin: Boolean })
const tab = ref('items'), state = ref('ALL'), items = ref([]), totals = ref({}), itemPage = ref(1), itemTotal = ref(0)
const statements = ref([]), range = ref([]), billPage = ref(1), billTotal = ref(0), generateDate = ref(null), generating = ref(false)
const error = ref(''), loading = ref(false), detailVisible = ref(false), detail = ref(null), detailPage = ref(1), detailLoading = ref(false), detailId = ref(null)
const itemGuard = createSettlementRequestGuard(), billGuard = createSettlementRequestGuard(), detailGuard = createSettlementRequestGuard(), loadGuard = createSettlementRequestGuard()
const lineFields = { pending: 'pendingDelta', available: 'availableDelta', afterSale: 'afterSaleDelta', withdrawHold: 'withdrawHoldDelta', debt: 'debtDelta', withdrawn: 'withdrawnDelta', earned: 'earnedDelta' }
const statementTime = value => value ? new Date(value).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false }) : '-'
const balanceRows = computed(() => {
  const opening = statementBalances(detail.value?.statement.openingJson), closing = statementBalances(detail.value?.statement.closingJson)
  return opening && closing ? Object.entries(settlementPoolLabels).map(([key, label]) => ({ label, opening: centsText(opening[key]), closing: centsText(closing[key]), change: centsText(detail.value.totals[key]) })) : []
})
async function loadItems() {
  const id = itemGuard.next()
  if (!props.merchantId) return
  try {
    const res = await getSettlementItems({ merchantId: props.merchantId, state: state.value, current: itemPage.value, size: 10 }, props.admin)
    if (!itemGuard.current(id)) return
    items.value = res.data.page.records; itemTotal.value = res.data.page.total; totals.value = res.data.totals
  } catch (e) { if (itemGuard.current(id)) { items.value = []; totals.value = {}; itemTotal.value = 0; error.value = e.message || '账期数据加载失败' } }
}
async function loadBills() {
  const id = billGuard.next()
  if (!props.merchantId) return
  try {
    const res = await getSettlementStatements({ merchantId: props.merchantId, current: billPage.value, size: 10, from: range.value?.[0], to: range.value?.[1] }, props.admin)
    if (billGuard.current(id)) { statements.value = res.data.records; billTotal.value = res.data.total }
  } catch (e) { if (billGuard.current(id)) { statements.value = []; billTotal.value = 0; error.value = e.message || '账单加载失败' } }
}
async function load() { const id = loadGuard.next(); error.value = ''; loading.value = true; try { await Promise.all([loadItems(), loadBills()]) } finally { if (loadGuard.current(id)) loading.value = false } }
function filterItems() { itemPage.value = 1; loadItems() }
function filterBills() { billPage.value = 1; loadBills() }
async function showDetail(id) { detail.value = null; detailId.value = id; detailPage.value = 1; detailVisible.value = true; await loadDetail() }
async function loadDetail() {
  const revision = detailGuard.next(); detailLoading.value = true
  try { const res = await getSettlementStatement(detailId.value, { merchantId: props.merchantId, current: detailPage.value, size: 10 }, props.admin); if (detailGuard.current(revision)) detail.value = res.data }
  catch (e) { if (detailGuard.current(revision)) { detail.value = null; ElMessage.error(e.message || '账单明细加载失败') } }
  finally { if (detailGuard.current(revision)) detailLoading.value = false }
}
async function generate() {
  if (generating.value || !props.merchantId || !generateDate.value) return
  const merchantId = props.merchantId
  generating.value = true
  try { await generateSettlementStatement({ merchantId, periodDate: generateDate.value }); if (props.merchantId === merchantId) { ElMessage.success('账单已提交生成'); await loadBills() } }
  catch (e) { if (props.merchantId === merchantId) ElMessage.error(e.message || '账单生成失败') } finally { generating.value = false }
}
watch(() => props.merchantId, () => {
  itemGuard.next(); billGuard.next(); detailGuard.next(); items.value = []; totals.value = {}; statements.value = []; itemTotal.value = 0; billTotal.value = 0
  itemPage.value = 1; billPage.value = 1; detailVisible.value = false; detail.value = null; detailLoading.value = false; load()
}, { immediate: true })
</script>

<style scoped>
.period-panel { margin: 24px 0; }
.period-toolbar { display: flex; flex-wrap: wrap; gap: 16px; align-items: center; margin-bottom: 16px; }
.el-pagination { margin-top: 16px; }
</style>

