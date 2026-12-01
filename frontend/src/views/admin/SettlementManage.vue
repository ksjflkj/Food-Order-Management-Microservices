<template>
  <div class="console-page admin-polish settlement-manage-page">
    <ConsolePageHeader title="结算审核" description="处理商家提现申请，跟踪平台资金流转状态" :icon="CreditCard" />

    <div v-if="summaryLoaded && !loadError" class="summary-grid">
      <MetricCard
        v-for="item in summaryCards"
        :key="item.label"
        :label="item.label"
        :value="item.value"
        :hint="item.desc"
        :icon="item.icon"
        :tone="item.tone"
      />
    </div>

    <el-input-number v-model="periodMerchantId" :min="1" placeholder="账期商家 ID" aria-label="账期商家 ID" />
    <WithdrawalOverviewPanel v-if="summaryLoaded && !loadError" :overview="summary.withdrawalOverview" />
    <SettlementPeriodPanel :merchant-id="periodMerchantId" admin />
    <el-card class="main-card" shadow="never">
      <div class="toolbar">
        <div class="filter-group">
          <el-select v-model="query.queue" aria-label="提现付款队列" class="filter-item status-select" @change="handleSearch">
            <el-option v-for="queue in withdrawalQueues" :key="queue.value" :label="queue.label" :value="queue.value" />
          </el-select>
          <el-select v-model="query.status" placeholder="全部审核状态" aria-label="筛选提现审核状态" clearable class="filter-item status-select" @change="handleSearch">
            <el-option label="待审核" value="PENDING" />
            <el-option label="已通过" value="APPROVED" />
            <el-option label="已驳回" value="REJECTED" />
          </el-select>

          <el-input-number
            v-model="query.merchantId"
            aria-label="筛选提现商家 ID"
            :min="1"
            controls-position="right"
            placeholder="商家 ID"
            class="merchant-filter"
            @change="handleSearch"
          />

          <el-button class="search-btn" @click="handleSearch">
            <el-icon><Search /></el-icon>
            筛选
          </el-button>
        </div>

        <div class="action-group">
          <el-button class="refresh-btn" plain @click="loadData">
            <el-icon><Refresh /></el-icon>
            刷新
          </el-button>
        </div>
      </div>

      <p class="finished-text">列表查询时间：{{ formatDateTime(listQueriedAt) }}（上海时间）。动态队列以本次查询结果为准。</p>
      <p class="table-scroll-hint">表格可左右滑动查看完整信息与操作</p>
      <AsyncState v-if="loading || loadError || !summaryLoaded" :loading="loading || (!summaryLoaded && !loadError)" :error="loadError" title="结算审核数据加载失败" @retry="loadData" />
      <el-table
        v-else
        :data="tableData"
        v-loading="loading"
        class="data-table"
        header-cell-class-name="table-header-cell"
        :row-style="{ height: '72px' }"
      >
        <el-table-column label="商家信息" min-width="220">
          <template #default="{ row }">
            <div class="merchant-cell">
              <div class="merchant-avatar">
                <el-icon><Shop /></el-icon>
              </div>
              <div class="merchant-main">
                <span class="merchant-name">{{ merchantName(row.merchantId) }}</span>
                <span class="merchant-id">商家 ID：{{ row.merchantId }}</span>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="提现金额" width="130" align="right">
          <template #default="{ row }">
            <span class="amount-text">¥{{ formatMoney(row.amount) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="收款信息" min-width="260">
          <template #default="{ row }">
            <div class="account-cell">
              <div>{{ row.accountName }} · {{ row.bankName }}</div>
              <span>{{ maskAccount(row.accountNo) }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="提现进度" min-width="210" align="center">
          <template #default="{ row }">
            <el-tag :type="withdrawalProgressTone(row)" effect="light" round>{{ withdrawalProgress(row) }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="申请时间" width="170" align="center">
          <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
        </el-table-column>

        <el-table-column label="驳回原因" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ row.rejectReason || '-' }}</template>
        </el-table-column>

        <el-table-column label="操作" width="170" align="center" fixed="right">
          <template #default="{ row }">
            <div class="row-actions" v-if="row.status === 'PENDING'">
              <el-button link type="success" class="action-btn" :loading="reviewingId === row.id" @click="handleApprove(row)">
                通过
              </el-button>
              <el-divider direction="vertical" />
              <el-button link type="danger" class="action-btn" :loading="reviewingId === row.id" @click="handleReject(row)">
                驳回
              </el-button>
            </div>
            <el-button v-if="pendingReview(row)" link @click="recoverReview(row)">回查原审核请求</el-button>
            <el-button v-if="row.protocolVersion === 2 && row.status === 'APPROVED'" link @click="payoutId = row.id">出款详情</el-button>
            <span v-else-if="row.status !== 'PENDING'" class="finished-text">审核已处理</span>
            <el-button link @click="reconciliationId = row.id">历史核账 / 异常核查</el-button>
          </template>
        </el-table-column>

        <template #empty>
          <div class="empty-state">
            <el-icon class="empty-icon"><CreditCard /></el-icon>
            <p class="empty-text">暂无匹配的提现申请</p>
          </div>
        </template>
      </el-table>

      <div class="pagination-container" v-if="!loading && !loadError && total > 0">
        <el-pagination
          v-model:current-page="query.current"
          v-model:page-size="query.size"
          :page-sizes="[10, 20, 50]"
          background
          layout="total, sizes, prev, pager, next, jumper"
          :total="total"
          @size-change="handleSizeChange"
          @current-change="handlePageChange"
        />
      </div>
    </el-card>
    <AppDialog class="admin-polish-dialog" :model-value="!!payoutId" title="提现办理与付款复核" width="1100px" :show-footer="false" @update:model-value="value => { if (!value) payoutId = null }">
      <WithdrawalPayoutPanel v-if="payoutId" :key="payoutId" :withdraw-id="payoutId" @changed="loadData" />
    </AppDialog>
    <AppDialog class="admin-polish-dialog" :model-value="!!reconciliationId" title="历史提现核账与异常处置" width="1100px" :show-footer="false" @update:model-value="value => { if (!value) reconciliationId = null }">
      <WithdrawalReconciliationPanel v-if="reconciliationId" :key="reconciliationId" :withdraw-id="reconciliationId" @changed="loadData" />
    </AppDialog>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CircleCheck, CreditCard, Money, Refresh, Search, Shop, Warning } from '@element-plus/icons-vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import MetricCard from '@/components/common/MetricCard.vue'
import SettlementPeriodPanel from '@/components/business/SettlementPeriodPanel.vue'
import WithdrawalOverviewPanel from '@/components/business/WithdrawalOverviewPanel.vue'
import { useUserStore } from '@/stores/user'
import AppDialog from '@/components/common/AppDialog.vue'
import WithdrawalPayoutPanel from '@/components/business/WithdrawalPayoutPanel.vue'
import WithdrawalReconciliationPanel from '@/components/business/WithdrawalReconciliationPanel.vue'
const payoutId = ref(null)
const reconciliationId = ref(null)
const periodMerchantId = ref(null)
import { useTableQuery } from '@/composables/useTableQuery'
import { getMerchantPage } from '@/api/adminMerchant'
import { withdrawalProgress, withdrawalProgressTone, withdrawalReviewPayload, withdrawalQueues } from '@/utils/withdrawalProtocol'
import { getOrCreatePendingRequest, getPendingRequest, clearPendingRequest, isDefinitiveRequestFailure, isMissingRequestResult } from '@/utils/pendingRequestKey'
import {
  approveMerchantWithdraw,
  getAdminSettlementSummary,
  getAdminMerchantWithdraws,
  getWithdrawAction,
  rejectMerchantWithdraw
} from '@/api/settlement'

const reviewingId = ref(null)
const user = useUserStore()
let generation = 0, fetchSequence = 0
const actorId = () => user.userInfo?.id
const currentIdentity = () => ({ actor: actorId(), generation })
const isCurrentIdentity = context => context.actor && context.actor === actorId() && context.generation === generation
const merchantMap = ref({})
const listQueriedAt = ref(null)
const reviewStorageKey = row => `foodorder:withdraw-review:${actorId() || 'unresolved'}:${row.id}`
const pendingReview = row => {
  if (!actorId()) return null
  const key = reviewStorageKey(row), own = getPendingRequest(key, { keepUntilResolved: true })
  if (own) return { ...own, storageKey: key }
  const legacyKey = `foodorder:withdraw-review:${row.id}`, legacy = getPendingRequest(legacyKey, { keepUntilResolved: true })
  return legacy ? { ...legacy, storageKey: legacyKey, legacy: true } : null
}

const submitReview = async (row, reason, approve, context = currentIdentity()) => {
  if (!isCurrentIdentity(context)) return false
  if (getPendingRequest(`foodorder:withdraw-review:${row.id}`, { keepUntilResolved: true })) throw new Error('原审核请求结果尚未确认，请先回查原请求')
  const key = reviewStorageKey(row)
  const payload = withdrawalReviewPayload(row, null, reason, approve)
  const requestNo = row.protocolVersion === 2
    ? await getOrCreatePendingRequest(key, payload, { prefix: 'withdraw-review', persistPayload: true, keepUntilResolved: true }) : null
  if (!isCurrentIdentity(context)) return false
  try {
    const review = withdrawalReviewPayload(row, requestNo, reason, approve)
    if (approve) await approveMerchantWithdraw(row.id, review)
    else await rejectMerchantWithdraw(row.id, reason, review)
    if (requestNo) clearPendingRequest(key, requestNo)
    return isCurrentIdentity(context)
  } catch (error) {
    if (requestNo && isDefinitiveRequestFailure(error)) clearPendingRequest(key, requestNo)
    throw error
  }
}

const recoverReview = async row => {
  const context = currentIdentity()
  if (!isCurrentIdentity(context)) return
  const pending = pendingReview(row)
  if (!pending) return
  const key = pending.storageKey
  try {
    await getWithdrawAction(row.id, pending.requestKey)
    if (!isCurrentIdentity(context)) return
    clearPendingRequest(key, pending.requestKey)
    ElMessage.success('原审核请求已确认')
    await loadData()
  } catch (error) {
    if (!isCurrentIdentity(context)) return
    if (pending.legacy && isMissingRequestResult(error)) {
      ElMessage.warning('原审核请求尚未确认，请在原登录账号核查；保留原请求号后继续回查')
      return
    }
    if (isMissingRequestResult(error) && pending.payload) {
      try {
        await ElMessageBox.confirm('未找到原审核结果。将使用原请求号和原审核内容重试。', '回查原审核请求', { customClass: 'admin-polish-dialog' })
        if (!isCurrentIdentity(context)) return
        const command = { ...pending.payload, requestNo: pending.requestKey }
        if ('rejectReason' in command) await rejectMerchantWithdraw(row.id, command.rejectReason, command)
        else await approveMerchantWithdraw(row.id, command)
        if (!isCurrentIdentity(context)) return
        clearPendingRequest(key, pending.requestKey)
        ElMessage.success('原审核请求已完成')
        await loadData()
        return
      } catch (retryError) {
        if (!isCurrentIdentity(context) || retryError === 'cancel' || retryError === 'close') return
        if (isDefinitiveRequestFailure(retryError)) clearPendingRequest(key, pending.requestKey)
        ElMessage.error(retryError.message || '原审核请求重试失败')
        await loadData()
        return
      }
    }
    ElMessage.warning(error.message || '原请求尚未确认，请保留请求号后重试')
  }
}
const summaryLoaded = ref(false)
const summary = ref({
  totalAvailableBalance: 0,
  totalPendingBalance: 0,
  totalSettledAmount: 0,
  totalWithdrawnAmount: 0,
  pendingWithdrawCount: 0,
  pendingWithdrawAmount: 0,
  approvedWithdrawCount: 0,
  approvedWithdrawAmount: 0,
  rejectedWithdrawCount: 0,
  todaySettlementAmount: 0,
  todayRefundAmount: 0
})

// 汇总卡片和提现列表原来是同一次 loadData 里并发拉的，这里把两个请求
// 一起塞进 fetcher，保证刷新按钮和翻页仍然同时更新卡片数字。
const fetchWithdraws = async (params) => {
  const context = currentIdentity(), sequence = ++fetchSequence
  const [summaryRes, withdrawRes] = await Promise.all([
    getAdminSettlementSummary(),
    getAdminMerchantWithdraws(params)
  ])
  if (summaryRes.code !== undefined && summaryRes.code !== 200) throw new Error(summaryRes.message || '资金汇总加载失败')
  if (withdrawRes.code !== undefined && withdrawRes.code !== 200) throw new Error(withdrawRes.message || '提现列表加载失败')
  if (isCurrentIdentity(context) && sequence === fetchSequence) {
    summary.value = summaryRes.data || {}
    summaryLoaded.value = true
    listQueriedAt.value = withdrawRes.data?.queriedAt || null
  }
  return withdrawRes
}

const {
  query,
  records: tableData,
  total,
  loading,
  loadError,
  loadData,
  handleSearch,
  handleSizeChange,
  handlePageChange
} = useTableQuery(fetchWithdraws, {
  filters: { status: '', queue: 'PENDING_REVIEW', merchantId: null },
  canLoad: () => Boolean(actorId()),
  // 首屏要先拿到商家名映射再列表，交给下面的 onMounted 串行发起
  immediate: false,
  errorMessage: '提现申请加载失败',
  // 状态清空表示"全部"，商家 ID 为空同理，都不能作为筛选条件发出去
  params: (snapshot) => {
    const next = { current: snapshot.current, size: snapshot.size }
    if (snapshot.status) next.status = snapshot.status
    if (snapshot.queue) next.queue = snapshot.queue
    if (snapshot.merchantId) next.merchantId = snapshot.merchantId
    return next
  },
  onError: (message) => ElMessage.error(message)
})

const summaryCards = computed(() => {
  return [
    { label: '平台待结算金额', value: `¥${formatMoney(summary.value.totalPendingSettlementBalance)}`, desc: '订单应得等待释放', icon: Money, tone: 'info' },
    { label: '售后冻结金额', value: `¥${formatMoney(summary.value.totalAfterSaleFrozenAmount)}`, desc: '独立售后冻结', icon: Warning, tone: 'warning' },
    { label: '待追偿金额', value: `¥${formatMoney(summary.value.totalReceivableAmount)}`, desc: '后续收入优先抵扣', icon: Warning, tone: 'warning' },
    {
      label: '平台可提现余额',
      value: `¥${formatMoney(summary.value.totalAvailableBalance)}`,
      desc: `累计结算 ¥${formatMoney(summary.value.totalSettledAmount)}`,
      icon: Money,
      tone: 'info'
    },
    {
      label: '提现冻结金额',
      value: `¥${formatMoney(summary.value.totalPendingBalance)}`,
      desc: '含待审核及全部在途提现占用',
      icon: Warning,
      tone: 'warning'
    },
    {
      label: '待审核提现金额',
      value: `¥${formatMoney(summary.value.pendingWithdrawAmount)}`,
      desc: '审核通过后仍须办理并独立确认付款',
      icon: CircleCheck,
      tone: 'success'
    },
    {
      label: '今日结算入账',
      value: `¥${formatMoney(summary.value.todaySettlementAmount)}`,
      desc: `今日退款冲回 ¥${formatMoney(summary.value.todayRefundAmount)}`,
      icon: CreditCard,
      tone: 'danger'
    }
  ]
})

const loadMerchantMap = async () => {
  const context = currentIdentity()
  try {
    const res = await getMerchantPage({ current: 1, size: 500 })
    if (!isCurrentIdentity(context)) return
    const records = res.data?.records || []
    merchantMap.value = records.reduce((map, item) => {
      map[item.id] = item.shopName
      return map
    }, {})
  } catch {
    if (isCurrentIdentity(context)) merchantMap.value = {}
  }
}

const handleApprove = async (row) => {
  const context = currentIdentity()
  if (!isCurrentIdentity(context)) return
  try {
    const { value } = await ElMessageBox.prompt(`审核 ${merchantName(row.merchantId)} 的 ¥${formatMoney(row.amount)} 提现申请。${row.protocolVersion === 2 ? '通过后资金仍冻结，等待实际出款。' : '此单沿用历史审批记账规则。'}请填写审核依据。`, '提现审核', {
      type: 'success',
      customClass: 'admin-polish-dialog',
      confirmButtonText: '确认通过',
      cancelButtonText: '取消',
      inputValidator: value => !!value?.trim() && value.trim().length <= 200 || '请填写200字符以内的审核依据'
    })
    if (!isCurrentIdentity(context)) return
    reviewingId.value = row.id
    if (!await submitReview(row, value.trim(), true, context)) return
    ElMessage.success('提现申请已通过')
    await loadData()
  } catch (error) {
    if (isCurrentIdentity(context) && error !== 'cancel' && error !== 'close') {
      ElMessage.error(error.message || '审核失败')
      await loadData()
    }
  } finally {
    if (isCurrentIdentity(context)) reviewingId.value = null
  }
}

const handleReject = async (row) => {
  const context = currentIdentity()
  if (!isCurrentIdentity(context)) return
  try {
    const { value } = await ElMessageBox.prompt('请输入驳回原因', '驳回提现', {
      inputPlaceholder: '例如：收款账号信息不完整',
      customClass: 'admin-polish-dialog',
      confirmButtonText: '确认驳回',
      cancelButtonText: '取消',
      inputValidator: value => !!value?.trim() || '请填写驳回原因'
    })
    if (!isCurrentIdentity(context)) return
    reviewingId.value = row.id
    if (!await submitReview(row, value.trim(), false, context)) return
    ElMessage.success('提现申请已驳回')
    await loadData()
  } catch (error) {
    if (isCurrentIdentity(context) && error !== 'cancel' && error !== 'close') {
      ElMessage.error(error.message || '驳回失败')
      await loadData()
    }
  } finally {
    if (isCurrentIdentity(context)) reviewingId.value = null
  }
}

const merchantName = (merchantId) => merchantMap.value[merchantId] || '未命名商家'

const formatMoney = value => Number(value || 0).toFixed(2)

const formatDateTime = (time) => {
  if (!time) return '-'
  return new Date(time).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false }).replace(/\//g, '-')
}

const maskAccount = (value = '') => {
  if (!value) return '-'
  if (value.includes('*')) return value
  if (value.length <= 8) return `**** ${value.slice(-2)}`
  return `${value.slice(0, 4)} **** ${value.slice(-4)}`
}

const withdrawStatusMap = {
  PENDING: '待审核',
  APPROVED: '已通过',
  REJECTED: '已驳回'
}

const formatWithdrawStatus = status => withdrawStatusMap[status] || status || '-'

watch(actorId, () => {
  generation++; fetchSequence++
  reviewingId.value = null
  payoutId.value = null; reconciliationId.value = null; periodMerchantId.value = null
  summary.value = {}; merchantMap.value = {}; tableData.value = []; total.value = 0
  summaryLoaded.value = false
  listQueriedAt.value = null
  if (actorId()) void loadMerchantMap()
  loadData()
})
onUnmounted(() => { generation++; fetchSequence++ })
onMounted(async () => {
  await loadMerchantMap()
  await loadData()
})
</script>

<style scoped>
.settlement-manage-page {
  min-height: 100%;
}

.summary-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
  margin-bottom: 20px;
}

.main-card {
  min-width: 0;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  background: var(--surface-raised);
}

.toolbar {
  display: flex;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 16px;
  margin-bottom: 20px;
}

.filter-group,
.action-group {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.status-select {
  width: 170px;
}

.merchant-filter {
  width: 180px;
}

.search-btn { border-radius: 8px; font-weight: 500; }

.refresh-btn {
  border-radius: 8px;
  font-weight: 500;
}

.search-btn .el-icon,
.refresh-btn .el-icon {
  margin-right: 6px;
}

.data-table {
  border-radius: 8px;
  overflow: hidden;
  border: 1px solid var(--border-default);
}

:deep(.table-header-cell) {
  height: 54px;
  border-bottom: 1px solid var(--border-default) !important;
  background: var(--surface-soft) !important;
  color: var(--text-secondary);
  font-weight: 600;
}

.merchant-cell {
  display: flex;
  align-items: center;
  gap: 12px;
}

.merchant-avatar {
  width: 44px;
  height: 44px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  background: color-mix(in srgb, var(--info) 12%, transparent);
  color: var(--info);
  font-size: 22px;
}

.merchant-main,
.account-cell {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.merchant-name,
.account-cell div {
  color: var(--gray-900);
  font-size: 15px;
  font-weight: 600;
}

.merchant-id,
.account-cell span {
  color: var(--text-secondary);
  font-size: 13px;
}

.amount-text {
  color: var(--text-danger);
  font-size: 17px;
  font-weight: 800;
  font-variant-numeric: tabular-nums;
}

.row-actions {
  display: flex;
  align-items: center;
  justify-content: center;
}

.action-btn {
  font-weight: 600;
}

.finished-text {
  color: var(--text-secondary);
  font-size: 13px;
}

.empty-state {
  padding: 50px 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  color: var(--text-secondary);
}

.empty-icon {
  margin-bottom: 12px;
  font-size: 48px;
  opacity: 0.5;
}

.empty-text {
  font-size: 15px;
}

.pagination-container {
  margin-top: 24px;
  display: flex;
  justify-content: flex-end;
}

:deep(.el-input__wrapper) {
  border-radius: 8px;
  box-shadow: 0 0 0 1px var(--border-default) inset;
}

:deep(.el-input__wrapper:hover) {
  box-shadow: 0 0 0 1px var(--gray-300) inset;
}

:deep(.el-input__wrapper.is-focus) {
  box-shadow: var(--focus-ring) !important;
}

@media (max-width: 1200px) {
  .summary-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 720px) {
  .summary-grid {
    grid-template-columns: 1fr;
  }

  .toolbar,
  .filter-group,
  .action-group,
  .status-select,
  .merchant-filter {
    width: 100%;
  }
}
</style>
