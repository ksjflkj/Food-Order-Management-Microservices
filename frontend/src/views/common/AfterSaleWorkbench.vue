<template>
  <div class="console-page aux-polish after-sale-workbench">
    <ConsolePageHeader :title="role === 'ADMIN' ? '售后工作台' : '售后待办'" description="查看单笔申请的处理进度，从订单详情审核及恢复" :icon="Service" />
    <AsyncState v-if="loading || error" :loading="loading" :error="error" title="售后待办加载失败" @retry="load" />
    <div v-if="!loading && !error" class="phase-cards" aria-label="售后阶段统计">
      <button v-for="(label, phase) in phases" :key="phase" type="button" :class="{ selected: filters.phase === phase }" @click="selectPhase(phase)">
        <span>{{ label }}</span><strong>{{ data.counts?.[phase] ?? '—' }}</strong>
      </button>
    </div>
    <el-card shadow="never">
      <div class="filters">
        <el-input v-model="filters.merchantId" inputmode="numeric" clearable placeholder="门店ID（可选）" aria-label="门店ID筛选" class="merchant-filter" />
        <el-select v-model="filters.phase" aria-label="处理阶段" @change="search"><el-option label="全部阶段" value="ALL" /><el-option v-for="(label, phase) in phases" :key="phase" :label="label" :value="phase" /></el-select>
        <el-select v-if="role === 'ADMIN'" v-model="filters.claim" aria-label="认领筛选" @change="search"><el-option label="全部处理责任" value="ALL" /><el-option label="待认领" value="UNCLAIMED" /><el-option label="本人处理" value="MINE" /></el-select>
        <el-checkbox v-model="filters.overdue" @change="search">仅逾期</el-checkbox>
        <el-button type="primary" :loading="loading" @click="search">查询</el-button><el-button :disabled="loading" @click="load">刷新</el-button>
      </div>
      <p class="query-time" v-if="data.queriedAt">查询时间：{{ afterSaleTime(data.queriedAt) }} · {{ data.total }} 笔申请</p>
      <el-table v-if="!loading && !error" :data="data.records" class="desktop-table" empty-text="当前筛选下没有售后申请">
        <el-table-column label="售后 / 订单" min-width="230"><template #default="{ row }"><strong>{{ row.afterSaleNo }}</strong><p>{{ row.orderNo }}</p><span>{{ row.merchantName }} #{{ row.merchantId }}</span></template></el-table-column>
        <el-table-column label="单笔退款" width="110"><template #default="{ row }">¥{{ Number(row.userRefund || 0).toFixed(2) }}</template></el-table-column>
        <el-table-column label="进度与责任" min-width="170"><template #default="{ row }"><el-tag>{{ afterSaleLabels[row.status] || row.status }}</el-tag><p>{{ responsibility(row) }}</p><el-tag v-if="row.overdue" type="danger">逾期</el-tag></template></el-table-column>
        <el-table-column label="处理期限" min-width="200"><template #default="{ row }">{{ deadline(row) }}<p v-if="!row.handling">沿用原处理规则</p></template></el-table-column>
        <el-table-column label="恢复提示" min-width="160"><template #default="{ row }"><p v-if="row.pendingEffects?.length">待恢复：{{ row.pendingEffects.map(afterSaleEffectLabel).join('、') }}</p><el-tag v-if="row.noticeIssue" type="warning">通知重试中</el-tag><span v-if="!row.pendingEffects?.length && !row.noticeIssue">—</span></template></el-table-column>
        <el-table-column label="操作" width="110" fixed="right"><template #default="{ row }"><el-button link type="primary" @click="openOrder(row)">查看处理</el-button></template></el-table-column>
      </el-table>
      <div v-if="!loading && !error" class="mobile-records">
        <el-empty v-if="!loading && !data.records.length" description="当前筛选下没有售后申请" />
        <article v-for="row in data.records" :key="row.id">
          <strong>{{ row.afterSaleNo }}</strong><p>{{ row.merchantName }} · {{ row.orderNo }}</p>
          <p>{{ afterSaleLabels[row.status] }} · 单笔退款 ¥{{ Number(row.userRefund || 0).toFixed(2) }}</p>
          <p>{{ responsibility(row) }} · {{ deadline(row) }}</p><el-tag v-if="row.overdue" type="danger">逾期</el-tag>
          <p v-if="row.pendingEffects?.length">待恢复：{{ row.pendingEffects.map(afterSaleEffectLabel).join('、') }}</p><p v-if="row.noticeIssue">通知重试中</p>
          <el-button type="primary" plain @click="openOrder(row)">查看处理</el-button>
        </article>
      </div>
      <el-pagination v-if="data.total" :current-page="page" :page-size="10" :total="data.total" layout="total, prev, pager, next" @current-change="changePage" />
    </el-card>
  </div>
</template>

<script setup>
import { computed, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Service } from '@element-plus/icons-vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { getAfterSaleWorkbench } from '@/api/afterSale'
import { afterSaleLabels, afterSaleTime, afterSaleEffectLabel } from '@/utils/afterSale'
const route = useRoute(), router = useRouter()
const role = computed(() => route.path.startsWith('/merchant') ? 'MERCHANT' : 'ADMIN')
const phases = { MERCHANT: '待商家审核', PLATFORM: '待平台处理', EXECUTION: '退款处理中', RECOVERY: '效果待恢复', CLOSED: '已结束' }
const filters = reactive({ merchantId: undefined, phase: 'ALL', claim: 'ALL', overdue: false })
const data = ref({ records: [], counts: {}, total: 0 }), page = ref(1), loading = ref(false), error = ref('')
let generation = 0, active = true
async function load() {
  const request = ++generation, currentRole = role.value; loading.value = true; error.value = ''
  try {
    const merchantId = filters.merchantId ? Number(filters.merchantId) : undefined
    if (merchantId != null && (!Number.isSafeInteger(merchantId) || merchantId <= 0)) throw new Error('门店ID须为正整数')
    const result = await getAfterSaleWorkbench(currentRole, { ...filters, merchantId, current: page.value, size: 10 })
    if ((result.code !== undefined && result.code !== 200) || !result.data) throw new Error(result.message || '售后队列加载失败')
    if (active && request === generation && currentRole === role.value) data.value = result.data
  } catch (failure) { if (active && request === generation) { error.value = failure.message || '售后队列加载失败，请重试'; data.value = { records: [], counts: {}, total: 0 } } }
  finally { if (request === generation) loading.value = false }
}
function search() { page.value = 1; load() }
function selectPhase(phase) { filters.phase = phase; search() }
function changePage(value) { page.value = value; load() }
function openOrder(row) { router.push({ path: `/${role.value === 'ADMIN' ? 'admin' : 'merchant'}/orders/${row.orderId}`, query: { afterSaleId: row.id } }) }
function responsibility(row) { return row.status === 'REQUESTED' ? '商家审核' : row.status === 'ARBITRATING' ? row.handling?.claimedBy ? `管理员 #${row.handling.claimedBy}` : '待平台认领' : '查看订单处理进度' }
function deadline(row) { if (!row.handling) return '未设置独立处理期限'; return afterSaleTime(row.status === 'REQUESTED' ? row.handling.merchantReplyDueAt : row.status === 'REJECTED' ? row.handling.arbitrationDueAt : row.handling.platformRemindAt) }
watch(role, () => { Object.assign(filters, { merchantId: undefined, phase: 'ALL', claim: 'ALL', overdue: false }); data.value = { records: [], counts: {}, total: 0 }; search() }, { immediate: true })
onUnmounted(() => { active = false; generation++ })
</script>

<style scoped>
.phase-cards { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 12px; margin: 20px 0; }
.phase-cards button { cursor: pointer; text-align: left; border: 1px solid var(--el-border-color); border-radius: 12px; padding: 16px; background: var(--el-bg-color); color: var(--el-text-color-primary); }
.phase-cards strong { display: block; font-size: 26px; margin-top: 10px; }.phase-cards .selected { border-color: var(--el-color-primary); background: var(--el-color-primary-light-9); }
.filters { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; }.filters .el-select, .merchant-filter { width: 160px; }.query-time { color: var(--text-secondary); font-size: 13px; }
.mobile-records { display: none; }.el-pagination { margin-top: 20px; }
@media (max-width: 760px) { .phase-cards { grid-template-columns: repeat(2, minmax(0, 1fr)); }.desktop-table { display: none; }.mobile-records { display: block; }.mobile-records article { padding: 16px 0; border-bottom: 1px solid var(--el-border-color); overflow-wrap: anywhere; }.filters .el-select { flex: 1; min-width: 140px; }.el-pagination { justify-content: center; } }
</style>
