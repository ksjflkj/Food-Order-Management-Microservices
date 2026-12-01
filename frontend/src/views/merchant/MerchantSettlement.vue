<template>
  <div class="console-page merchant-polish merchant-settlement">
    <ConsolePageHeader title="资金结算" description="查看订单结算入账、退款冲回和提现处理进度" :icon="Wallet">
      <template #actions>
        <div class="header-actions">
          <el-select v-model="selectedMerchantId" placeholder="选择店铺" aria-label="选择结算店铺" class="shop-select" @change="handleMerchantChange">
            <el-option v-for="shop in shops" :key="shop.id" :label="shop.shopName" :value="shop.id" />
          </el-select>
          <el-button :loading="refreshing" @click="loadAll">
            <el-icon><Refresh /></el-icon>
            刷新
          </el-button>
        </div>
      </template>
    </ConsolePageHeader>

    <AsyncState v-if="shopsLoading || shopsError" :loading="shopsLoading" :error="shopsError" title="结算店铺加载失败" @retry="retryShops" />
    <el-empty v-else-if="!shops.length" description="暂无可结算的店铺，请先查看店铺审核状态" />
    <template v-else>
    <div class="account-grid">
      <MetricCard
        v-for="(item, index) in accountCards"
        :key="item.label"
        :label="item.label"
        :value="item.value"
        prefix="¥"
        :hint="item.desc"
        :icon="item.icon"
        :tone="item.tone"
        :variant="index === 0 ? 'inverse' : 'default'"
        :decoration-icon="index === 0 ? Wallet : null"
      />
    </div>

    <el-alert v-if="accountError" :title="accountError" type="error" :closable="false" />
    <WithdrawalOverviewPanel :overview="account.withdrawalOverview" />
    <SettlementPeriodPanel :merchant-id="selectedMerchantId" />
    <div class="content-grid">
      <el-card shadow="never" class="main-card">
        <template #header>
          <div class="card-header">
            <div class="card-title">
              <el-icon><Tickets /></el-icon>
              <span>结算流水</span>
            </div>
            <el-select v-model="recordQuery.type" placeholder="全部类型" aria-label="筛选结算流水类型" clearable class="type-filter" @change="handleRecordSearch">
              <el-option label="订单结算" value="ORDER_SETTLE" />
              <el-option label="退款冲回" value="ORDER_REFUND" />
              <el-option label="提现申请" value="WITHDRAW_APPLY" />
              <el-option label="已提现记账" value="WITHDRAW_SUCCESS" />
              <el-option label="提现驳回" value="WITHDRAW_REJECT" />
              <el-option label="出款失败释放" value="WITHDRAW_FAILED" />
              <el-option label="未出款终止释放" value="WITHDRAW_CANCELLED" />
              <el-option label="历史未付款重分类" value="WITHDRAW_RECLASSIFY" />
            </el-select>
          </div>
        </template>

        <p class="table-scroll-hint">表格可左右滑动查看完整信息与操作</p>
        <AsyncState v-if="recordError" :error="recordError" title="结算流水暂不可用" @retry="loadRecords" />
        <el-table v-else-if="recordLoading || records.length > 0" :data="records" v-loading="recordLoading" class="data-table" size="small">
          <el-table-column label="类型" width="120">
            <template #default="{ row }">
              <el-tag :type="recordTagType(row.type)" effect="light" round>{{ formatRecordType(row.type) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="金额" width="120" align="right">
            <template #default="{ row }">
              <span :class="Number(row.amount || 0) >= 0 ? 'amount-plus' : 'amount-minus'">
                {{ Number(row.amount || 0) >= 0 ? '+' : '-' }}¥{{ formatMoney(Math.abs(Number(row.amount || 0))) }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="余额" width="120" align="right">
            <template #default="{ row }">¥{{ formatMoney(row.balanceAfter) }}</template>
          </el-table-column>
          <el-table-column prop="remark" label="说明" min-width="180" show-overflow-tooltip />
          <el-table-column label="时间" width="160">
            <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
          </el-table-column>
        </el-table>

        <el-empty v-if="!recordError && !recordLoading && records.length === 0" description="暂无结算流水" :image-size="120" />

        <div class="pagination-container" v-if="recordTotal > recordQuery.size">
          <el-pagination
            v-model:current-page="recordQuery.current"
            v-model:page-size="recordQuery.size"
            background
            layout="total, prev, pager, next"
            :total="recordTotal"
            @current-change="handleRecordPageChange"
          />
        </div>
      </el-card>

      <div class="side-column">
        <el-card shadow="never" class="main-card withdraw-card">
          <el-alert v-if="pendingApplication" title="上次申请尚待确认。刷新原记录后，用相同资料重试可沿用原请求号；完整收款信息需重新填写。" type="warning" :closable="false" />
          <template #header>
            <div class="card-title">
              <el-icon><CreditCard /></el-icon>
              <span>申请提现</span>
            </div>
          </template>

          <el-form label-position="top" class="withdraw-form">
            <el-form-item label="提现金额">
              <el-input-number
                :key="`${withdrawAmountBounds.disabled}:${withdrawAmountBounds.max}`"
                v-model="withdrawForm.amount"
                :min="withdrawAmountBounds.min"
                :max="withdrawAmountBounds.max"
                :precision="2"
                :step="100"
                :disabled="withdrawAmountBounds.disabled"
                controls-position="right"
                class="full-width"
              />
              <div class="form-hint">当前可提现 ¥{{ formatMoney(account.availableBalance) }}</div>
            </el-form-item>
            <el-form-item label="收款人">
              <el-input v-model="withdrawForm.accountName" placeholder="请输入收款人姓名" maxlength="50" />
            </el-form-item>
            <el-form-item label="收款账号">
              <el-input v-model="withdrawForm.accountNo" placeholder="请输入银行卡号或收款账号" maxlength="80" />
            </el-form-item>
            <el-form-item label="开户行">
              <el-input v-model="withdrawForm.bankName" placeholder="例如：中国工商银行杭州分行" maxlength="100" />
            </el-form-item>
          </el-form>

          <el-button type="primary" class="submit-btn" :loading="withdrawing" :disabled="!canWithdraw" @click="handleWithdraw">
            提交提现申请
          </el-button>
        </el-card>

      </div>
        <el-card shadow="never" class="main-card withdraw-history-card">
          <template #header>
            <div class="card-header">
              <div class="card-title">
                <el-icon><List /></el-icon>
                <span>提现记录</span>
              </div>
              <el-select v-model="withdrawQuery.queue" aria-label="提现付款队列" class="status-filter" @change="handleWithdrawSearch">
                <el-option v-for="queue in withdrawalQueues" :key="queue.value" :label="queue.label" :value="queue.value" />
              </el-select>
            </div>
          </template>

          <p>查询时间：{{ formatDateTime(withdrawQueriedAt) }}（上海时间）。进度以本次回查结果为准。</p>
          <el-table v-if="withdrawLoading || withdraws.length > 0" :data="withdraws" v-loading="withdrawLoading" size="small" class="data-table">
            <el-table-column label="金额" width="105">
              <template #default="{ row }">¥{{ formatMoney(row.amount) }}</template>
            </el-table-column>
            <el-table-column label="提现进度" min-width="190">
              <template #default="{ row }">
                <el-tag :type="withdrawalProgressTone(row)" effect="light" round>{{ withdrawalProgress(row) }}</el-tag>
                <div>{{ withdrawalExplanation(row) }}</div>
                <div v-if="row.payoutNo">出款号：{{ row.payoutNo }}</div>
              </template>
            </el-table-column>
            <el-table-column label="时间" min-width="140">
              <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
            </el-table-column>
            <el-table-column label="付款 / 确认时间" min-width="180"><template #default="{ row }">{{ formatDateTime(row.paidTime) }} / {{ formatDateTime(row.confirmedTime) }}</template></el-table-column>
          </el-table>

          <el-alert v-if="withdrawError" :title="withdrawError + '；请刷新回查。'" type="error" :closable="false" />
          <el-empty v-if="!withdrawError && !withdrawLoading && withdraws.length === 0" description="暂无提现记录" :image-size="100" />

          <div class="pagination-container" v-if="withdrawTotal > withdrawQuery.size">
            <el-pagination
              v-model:current-page="withdrawQuery.current"
              background
              small
              layout="prev, pager, next"
              :page-size="withdrawQuery.size"
              :total="withdrawTotal"
              @current-change="handleWithdrawPageChange"
            />
          </div>
        </el-card>
    </div>
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { CreditCard, List, Money, Refresh, Tickets, TrendCharts, Wallet } from '@element-plus/icons-vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import MetricCard from '@/components/common/MetricCard.vue'
import SettlementPeriodPanel from '@/components/business/SettlementPeriodPanel.vue'
import WithdrawalOverviewPanel from '@/components/business/WithdrawalOverviewPanel.vue'
import { useUserStore } from '@/stores/user'
import { useTableQuery } from '@/composables/useTableQuery'
import { getMyMerchants } from '@/api/merchant'
import {
  applyMerchantWithdraw,
  getMerchantSettlementAccount,
  getMerchantSettlementRecords,
  getMerchantWithdraws
} from '@/api/settlement'
import {
  canSubmitWithdraw,
  getWithdrawAmountBounds,
  normalizeWithdrawAmount
} from '@/utils/settlementWithdraw'
import {
  clearPendingRequest,
  getOrCreatePendingRequest,
  getPendingRequest,
  isDefinitiveRequestFailure
} from '@/utils/pendingRequestKey'
import { withdrawalProgress, withdrawalProgressTone, withdrawalExplanation, withdrawalQueues } from '@/utils/withdrawalProtocol'

const shops = ref([])
const shopsLoading = ref(true)
const shopsError = ref('')
const selectedMerchantId = ref(null)
const user = useUserStore(), accountError = ref(''), accountLoaded = ref(false), pendingApplication = ref(null)
let generation = 0, accountSequence = 0, withdrawSequence = 0
const withdrawQueriedAt = ref(null)
const actorId = () => user.userInfo?.id
const context = () => ({ actor: actorId(), merchant: selectedMerchantId.value, generation })
const current = c => c.actor && c.actor === actorId() && c.merchant === selectedMerchantId.value && c.generation === generation

const account = reactive({
  availableBalance: 0,
  pendingBalance: 0,
  settledAmount: 0,
  withdrawnAmount: 0,
  withdrawalOverview: null
})
const fetchWithdrawals = async params => {
  const c = context(), sequence = ++withdrawSequence
  const result = await getMerchantWithdraws(params)
  if (current(c) && sequence === withdrawSequence) withdrawQueriedAt.value = result.data?.queriedAt || null
  return result
}

// 两个列表的 merchantId 都来自上面的店铺下拉框而不是 query 自身，
// 所以用 params 注入、用 canLoad 兜住"还没选店铺"的情况。
// 首屏由下面的 onMounted 先拉店铺列表再统一发起，故 immediate: false。
const {
  query: recordQuery,
  records,
  total: recordTotal,
  loading: recordLoading,
  loadError: recordError,
  loadData: loadRecords,
  handleSearch: handleRecordSearch,
  handlePageChange: handleRecordPageChange
} = useTableQuery(getMerchantSettlementRecords, {
  filters: { type: '' },
  size: 8,
  immediate: false,
  canLoad: () => Boolean(actorId() && selectedMerchantId.value),
  // 原来这里只有 finally 没有 catch，请求失败会变成 unhandled rejection 且界面无任何反馈
  errorMessage: '结算流水加载失败',
  params: (snapshot) => {
    const next = {
      merchantId: selectedMerchantId.value,
      current: snapshot.current,
      size: snapshot.size
    }
    if (snapshot.type) next.type = snapshot.type
    return next
  },
  onError: (message) => ElMessage.error(message)
})

const {
  query: withdrawQuery,
  records: withdraws,
  total: withdrawTotal,
  loading: withdrawLoading,
  loadError: withdrawError,
  loadData: loadWithdraws,
  handleSearch: handleWithdrawSearch,
  handlePageChange: handleWithdrawPageChange
} = useTableQuery(fetchWithdrawals, {
  filters: { queue: 'ALL' },
  size: 6,
  immediate: false,
  canLoad: () => Boolean(actorId() && selectedMerchantId.value),
  errorMessage: '提现记录加载失败',
  params: (snapshot) => {
    const next = {
      merchantId: selectedMerchantId.value,
      current: snapshot.current,
      size: snapshot.size
    }
    if (snapshot.queue) next.queue = snapshot.queue
    return next
  },
  // 提现记录里出现了本地暂存的幂等请求号，说明这笔申请后端已收到，可以把它清掉
  transform: (rows) => {
    for (const storageKey of [withdrawRequestStorageKey(), legacyWithdrawStorageKey()]) {
      const pending = getPendingRequest(storageKey, { keepUntilResolved: true })
      if (pending && rows.some(item => item.requestNo === pending.requestKey)) {
        clearPendingRequest(storageKey, pending.requestKey)
        pendingApplication.value = null
      }
    }
    return rows
  },
  onError: (message) => ElMessage.error(message)
})

const withdrawForm = reactive({
  amount: 0,
  accountName: '',
  accountNo: '',
  bankName: ''
})
const withdrawing = ref(false)
const refreshing = ref(false)

const accountCards = computed(() => [
  { label: '待结算金额', value: formatMoney(account.pendingSettlementBalance), desc: '等待结算期满或售后处理', icon: Wallet, tone: 'info' },
  { label: '售后冻结金额', value: formatMoney(account.afterSaleFrozenAmount), desc: '正在处理售后的资金', icon: CreditCard, tone: 'warning' },
  { label: '待追偿金额', value: formatMoney(account.receivableAmount), desc: '从后续收入中抵扣的欠款', icon: Money, tone: 'warning' },
  {
    label: '可提现余额',
    value: formatMoney(account.availableBalance),
    desc: '已释放且可申请提现的金额',
    icon: Wallet,
    tone: 'success'
  },
  {
    label: '提现冻结金额',
    value: formatMoney(account.pendingBalance),
    desc: '含待审核、待办理、办理中及结果待核实的占用',
    icon: CreditCard,
    tone: 'warning'
  },
  {
    label: '累计结算',
    value: formatMoney(account.settledAmount),
    desc: '历史订单完成结算总额',
    icon: TrendCharts,
    tone: 'info'
  },
  {
    label: '累计已提现记账',
    value: formatMoney(account.withdrawnAmount),
    desc: '含旧版审核记账，实际付款见付款阶段统计',
    icon: Money,
    tone: 'neutral'
  }
])

const withdrawAmountBounds = computed(() => getWithdrawAmountBounds(account.availableBalance))
const withdrawRequestStorageKey = () => `foodorder:merchant-withdraw:${actorId() || 'unresolved'}:${selectedMerchantId.value}`
const legacyWithdrawStorageKey = () => `foodorder:merchant-withdraw:${selectedMerchantId.value}`

const canWithdraw = computed(() => {
  return Boolean(actorId() && accountLoaded.value) && canSubmitWithdraw({
    merchantId: selectedMerchantId.value,
    amount: withdrawForm.amount,
    availableBalance: account.availableBalance,
    accountName: withdrawForm.accountName,
    accountNo: withdrawForm.accountNo,
    bankName: withdrawForm.bankName
  })
})

const loadShops = async () => {
  const c = context()
  shopsLoading.value = true
  shopsError.value = ''
  try {
    const res = await getMyMerchants()
    if (!current(c)) return
    if (res.code !== 200) throw new Error(res.message || '结算店铺加载失败')
    shops.value = res.data || []
    if (!selectedMerchantId.value && shops.value.length > 0) {
      selectedMerchantId.value = shops.value[0].id
    }
  } catch (error) {
    if (current(c)) shopsError.value = error.message || '结算店铺加载失败，请重新加载'
  } finally {
    shopsLoading.value = false
  }
}

const retryShops = async () => { await loadShops(); await loadAll() }

const loadAccount = async () => {
  if (!actorId() || !selectedMerchantId.value) return
  const c = context(), sequence = ++accountSequence
  accountLoaded.value = false; accountError.value = ''
  try {
    const res = await getMerchantSettlementAccount(c.merchant)
    if (!current(c) || sequence !== accountSequence) return
    for (const key of Object.keys(account)) delete account[key]
    Object.assign(account, res.data || {})
    accountLoaded.value = !!res.data
    withdrawForm.amount = normalizeWithdrawAmount(withdrawForm.amount, account.availableBalance)
  } catch (error) {
    if (!current(c) || sequence !== accountSequence) return
    account.withdrawalOverview = null
    accountError.value = error.message || '账户查询失败，请刷新回查'
  }
}

const loadAll = async () => {
  if (!actorId() || !selectedMerchantId.value) return
  const c = context()
  pendingApplication.value = getPendingRequest(withdrawRequestStorageKey(), { keepUntilResolved: true }) || getPendingRequest(legacyWithdrawStorageKey(), { keepUntilResolved: true })
  refreshing.value = true
  try {
    await Promise.all([loadAccount(), loadRecords(), loadWithdraws()])
  } finally {
    if (current(c)) refreshing.value = false
  }
}

const handleMerchantChange = () => {
  generation++; accountSequence++
  withdrawSequence++; withdrawQueriedAt.value = null
  for (const key of Object.keys(account)) delete account[key]
  accountLoaded.value = false; accountError.value = ''; pendingApplication.value = null
  Object.assign(withdrawForm, { amount: 0, accountName: '', accountNo: '', bankName: '' })
  records.value = []; withdraws.value = []; recordTotal.value = 0; withdrawTotal.value = 0
  recordQuery.current = 1
  withdrawQuery.current = 1
  loadAll()
}

const handleWithdraw = async () => {
  const c = context()
  if (!canWithdraw.value) {
    ElMessage.warning('请填写完整提现信息，且金额不能超过可提现余额')
    return
  }
  const payload = {
    merchantId: selectedMerchantId.value,
    amount: Number(withdrawForm.amount).toFixed(2),
    accountName: withdrawForm.accountName,
    accountNo: withdrawForm.accountNo,
    bankName: withdrawForm.bankName
  }
  const legacy = getPendingRequest(legacyWithdrawStorageKey(), { keepUntilResolved: true })
  const storageKey = legacy ? legacyWithdrawStorageKey() : withdrawRequestStorageKey()
  let requestKey
  withdrawing.value = true
  try {
    requestKey = await getOrCreatePendingRequest(
      storageKey,
      payload,
      { prefix: 'merchant-withdraw', keepUntilResolved: true }
    )
    if (!current(c)) return
    pendingApplication.value = getPendingRequest(storageKey, { keepUntilResolved: true })
    await applyMerchantWithdraw(payload, requestKey)
    clearPendingRequest(storageKey, requestKey)
    if (!current(c)) return
    pendingApplication.value = null
    ElMessage.success('提现申请已提交')
    Object.assign(withdrawForm, { amount: 0, accountName: '', accountNo: '', bankName: '' })
    await loadAll()
  } catch (error) {
    if (!legacy && requestKey && isDefinitiveRequestFailure(error)) clearPendingRequest(storageKey, requestKey)
    if (!current(c)) return
    pendingApplication.value = getPendingRequest(storageKey, { keepUntilResolved: true })
    ElMessage.error(error.message || '提现申请失败')
  } finally {
    if (current(c)) withdrawing.value = false
  }
}

const formatMoney = (value) => Number(value || 0).toFixed(2)

const formatDateTime = (time) => {
  if (!time) return '-'
  return new Date(time).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false }).replace(/\//g, '-')
}

const recordTypeMap = {
  ORDER_SETTLE: '订单结算',
  ORDER_REFUND: '退款冲回',
  WITHDRAW_APPLY: '提现申请',
  WITHDRAW_SUCCESS: '已提现记账',
  WITHDRAW_REJECT: '提现驳回',
  WITHDRAW_FAILED: '出款失败释放',
  WITHDRAW_CANCELLED: '未出款终止释放',
  WITHDRAW_RECLASSIFY: '历史未付款重分类'
}

const formatRecordType = type => recordTypeMap[type] || type || '-'

const recordTagType = (type) => {
  if (type === 'ORDER_REFUND' || type === 'WITHDRAW_SUCCESS') return 'warning'
  if (type === 'WITHDRAW_REJECT') return 'success'
  if (type === 'WITHDRAW_APPLY') return 'info'
  return 'success'
}

const withdrawStatusMap = {
  PENDING: '待审核',
  APPROVED: '已通过',
  REJECTED: '已驳回'
}

const formatWithdrawStatus = status => withdrawStatusMap[status] || status || '-'

watch(actorId, async () => {
  selectedMerchantId.value = null; shops.value = []; withdrawing.value = false; refreshing.value = false
  handleMerchantChange(); await loadRecords(); await loadWithdraws()
  if (actorId()) { await loadShops(); await loadAll() }
})
onUnmounted(() => { generation++; accountSequence++; Object.assign(withdrawForm, { accountName: '', accountNo: '', bankName: '' }) })
onMounted(async () => {
  await loadShops()
  await loadAll()
})
</script>

<style scoped>
.header-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.shop-select {
  width: 220px;
}

.account-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
  margin-bottom: 20px;
}

.content-grid {
  min-width: 0;
  display: grid;
  grid-template-columns: minmax(0, 1.5fr) minmax(360px, 0.9fr);
  gap: 20px;
}

.side-column {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 20px;
}
.withdraw-history-card { grid-column: 1 / -1; }

.main-card {
  min-width: 0;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  background: var(--surface-raised);
}

.card-header,
.card-title {
  display: flex;
  align-items: center;
}

.card-header {
  justify-content: space-between;
  gap: 12px;
}

.card-title {
  gap: 8px;
  color: var(--text-primary);
  font-size: 16px;
  font-weight: 700;
}

.card-title .el-icon {
  color: var(--text-brand);
}

.type-filter {
  width: 170px;
}

.status-filter {
  width: 200px;
}

.data-table {
  width: 100%;
  max-width: 100%;
  border-radius: 8px;
  overflow: hidden;
  border: 1px solid var(--border-default);
}

.amount-plus,
.amount-minus {
  font-weight: 800;
  font-variant-numeric: tabular-nums;
}

.amount-plus {
  color: var(--text-success);
}

.amount-minus {
  color: var(--text-danger);
}

.withdraw-form :deep(.el-form-item) {
  margin-bottom: 16px;
}

.full-width {
  width: 100%;
}

.form-hint {
  margin-top: 4px;
  color: var(--text-secondary);
  font-size: 12px;
}

.submit-btn {
  width: 100%;
  min-height: 42px;
  font-weight: 700;
}

.pagination-container {
  display: flex;
  justify-content: flex-end;
  margin-top: 18px;
}

@media (max-width: 1200px) {
  .account-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .content-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 720px) {
  .header-actions,
  .card-header {
    flex-direction: column;
    align-items: stretch;
  }

  .header-actions {
    width: 100%;
  }

  .account-grid {
    grid-template-columns: 1fr;
  }

  .shop-select,
  .type-filter,
  .status-filter {
    width: 100%;
  }

  .main-card {
    overflow: hidden;
  }

  .main-card :deep(.el-card__body),
  .main-card :deep(.el-card__header) {
    min-width: 0;
  }
}
</style>
