<template>
  <div class="console-page aux-polish fulfillment-workbench">
    <ConsolePageHeader title="履约异常待办" description="按延误、问题及自提案件跟进，从原订单处理与查看售后" :icon="List" />
    <AsyncState v-if="loading || error" :loading="loading" :error="error" title="履约异常待办加载失败" @retry="load" />
    <el-card shadow="never">
      <div class="filters">
        <el-input v-model="filters.merchantId" placeholder="门店ID（可选）" inputmode="numeric" aria-label="门店ID" clearable />
        <el-select v-model="filters.targetType" placeholder="全部目标" aria-label="目标类型" clearable @change="search"><el-option v-for="value in ['DELAY', 'ISSUE', 'PICKUP_CASE']" :key="value" :label="caseLabel(value)" :value="value" /></el-select>
        <el-select v-model="filters.issueType" placeholder="全部问题类型" aria-label="问题类型" clearable @change="search"><el-option v-for="(label, value) in issueTypes" :key="value" :label="label" :value="value" /></el-select>
        <el-select v-model="filters.handlingStatus" placeholder="全部处理阶段" aria-label="处理阶段" clearable @change="search"><el-option v-for="value in statuses" :key="value" :label="caseLabel(value)" :value="value" /></el-select>
        <el-input v-if="role === 'ADMIN'" v-model="filters.claimedBy" placeholder="认领人ID（可选）" inputmode="numeric" aria-label="认领人ID" clearable />
        <el-checkbox v-model="filters.overdue" @change="search">仅超期</el-checkbox><el-checkbox v-model="filters.includeClosed" @change="search">包含已结束</el-checkbox>
        <el-button type="primary" :loading="loading" @click="search">查询</el-button><el-button :disabled="loading" @click="load">刷新</el-button>
      </div>
      <p v-if="data.queriedAt">查询于 {{ fulfillmentTime(data.queriedAt, true) }} · 共 {{ data.total }} 个目标</p>
      <p>延误 {{ count('DELAY') }} · 问题 {{ count('ISSUE') }} · 自提案件 {{ count('PICKUP_CASE') }}（按当前筛选统计）</p>
      <p class="table-scroll-hint">表格可左右滑动查看完整信息与操作</p>
      <el-table v-if="!loading && !error" :data="data.records" empty-text="当前筛选下没有履约异常">
        <el-table-column label="目标 / 订单" min-width="220"><template #default="{ row }"><strong>{{ caseLabel(row.targetType) }} #{{ row.targetId }}</strong><p>{{ row.orderNo }}</p><small>门店 #{{ row.merchantId }} · 目标版本 {{ row.rowVersion }}</small></template></el-table-column>
        <el-table-column label="类型与处理" min-width="150"><template #default="{ row }">{{ caseLabel(row.issueType) }}<p>{{ caseLabel(row.handlingStatus) }}</p></template></el-table-column>
        <el-table-column label="责任与期限" min-width="230"><template #default="{ row }">认领人 {{ row.claimedBy || '待认领' }} · 负责人 {{ row.responsibleId || '—' }}<p>原到期 {{ fulfillmentTime(row.originalDueAt, true) }}</p><p>下次跟进 {{ fulfillmentTime(row.nextFollowupAt, true) }}</p></template></el-table-column>
        <el-table-column label="最近说明" prop="note" min-width="180" />
        <el-table-column label="操作" width="120" fixed="right"><template #default="{ row }"><el-button link type="primary" @click="openOrder(row)">打开原订单</el-button></template></el-table-column>
      </el-table>
      <el-pagination v-if="data.total" :current-page="page" :page-size="10" :total="data.total" layout="total, prev, pager, next" @current-change="changePage" />
    </el-card>
  </div>
</template>

<script setup>
import { computed, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { List } from '@element-plus/icons-vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { getFulfillmentExceptions } from '@/api/orderFulfillment'
import { caseLabel, issueTypes, fulfillmentTime } from '@/utils/fulfillmentCase'
const route = useRoute(), router = useRouter()
const role = computed(() => route.path.startsWith('/merchant') ? 'MERCHANT' : 'ADMIN')
const filters = reactive({ merchantId: '', targetType: '', issueType: '', handlingStatus: '', claimedBy: '', overdue: false, includeClosed: false })
const statuses = ['MERCHANT', 'FOLLOWING', 'PLATFORM', 'DONE', 'RESOLVED', 'WAITING', 'CONTACT_DUE', 'MANUAL_REQUIRED', 'CLOSED']
const empty = () => ({ records: [], counts: {}, total: 0 })
const data = ref(empty()), page = ref(1), loading = ref(false), error = ref('')
const count = type => Object.entries(data.value.counts || {}).filter(([key]) => key.startsWith(`${type}:`)).reduce((sum, [, value]) => sum + Number(value), 0)
let generation = 0, active = true
function optionalId(value, min = 1) {
  if (value === '') return undefined
  const number = Number(value)
  if (!Number.isSafeInteger(number) || number < min) throw new Error('门店及认领人ID须为有效整数')
  return number
}
async function load() {
  const request = ++generation, currentRole = role.value; loading.value = true; error.value = ''
  try {
    const params = { ...filters, current: page.value, size: 10, merchantId: optionalId(filters.merchantId), claimedBy: currentRole === 'ADMIN' ? optionalId(filters.claimedBy) : undefined }
    for (const key of ['targetType', 'issueType', 'handlingStatus']) if (!params[key]) delete params[key]
    const result = await getFulfillmentExceptions(currentRole, params)
    if ((result.code !== undefined && result.code !== 200) || !result.data) throw new Error(result.message || '履约队列加载失败')
    if (active && request === generation && currentRole === role.value) data.value = result.data
  } catch (failure) { if (active && request === generation) { error.value = failure.message || '履约队列加载失败，请重试'; data.value = empty() } }
  finally { if (active && request === generation) loading.value = false }
}
function search() { page.value = 1; load() }
function changePage(value) { page.value = value; load() }
function openOrder(row) { router.push({ path: `/${role.value.toLowerCase()}/orders/${row.orderId}`, query: { targetType: row.targetType, targetId: row.targetId } }) }
watch(role, () => { Object.assign(filters, { merchantId: '', targetType: '', issueType: '', handlingStatus: '', claimedBy: '', overdue: false, includeClosed: false }); data.value = empty(); search() }, { immediate: true })
onUnmounted(() => { active = false; generation++ })
</script>

<style scoped>
.filters { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; margin-bottom: 16px; }.filters .el-input, .filters .el-select { width: 200px; }.el-pagination { margin-top: 20px; }.fulfillment-workbench .el-card { margin-top: 20px; }
</style>
