<template>
  <div class="wallet-page portal-container aux-polish">
    <div class="page-title">
      <h1>我的钱包</h1>
    </div>

    <AsyncState v-if="accountLoading || accountError" :loading="accountLoading" :error="accountError" title="钱包账户暂不可用" @retry="loadAccount" />
    <section v-else class="wallet-overview">
      <div class="balance-main">
        <div class="balance-label">
          <el-icon><Wallet /></el-icon>
          <span>账户余额</span>
        </div>
        <div class="balance-value">
          <span class="currency">¥</span>{{ formatMoney(account.balance) }}
        </div>
        <p class="balance-sub">余额可用于点餐支付，退款自动返还至余额</p>

        <div class="balance-stats">
          <div class="stat-item">
            <span>累计充值</span>
            <strong>¥{{ formatMoney(account.totalRecharged) }}</strong>
          </div>
          <div class="stat-item">
            <span>累计消费</span>
            <strong>¥{{ formatMoney(account.totalPaid) }}</strong>
          </div>
          <div class="stat-item">
            <span>累计退款</span>
            <strong>¥{{ formatMoney(account.totalRefunded) }}</strong>
          </div>
        </div>
      </div>

      <div class="recharge-panel">
        <h3 class="panel-title">
          <el-icon><CreditCard /></el-icon>
          <span>快速充值</span>
        </h3>

        <div class="amount-chips">
          <el-button
            v-for="amount in quickAmounts"
            :key="amount"
            :class="{ active: rechargeForm.amount === amount }"
            @click="selectAmount(amount)"
          >
            ¥{{ amount }}
          </el-button>
        </div>

        <el-form class="recharge-form" label-position="top">
          <el-form-item label="充值金额">
            <el-input-number
              v-model="rechargeForm.amount"
              :min="0.01"
              :precision="2"
              :step="10"
              controls-position="right"
              class="amount-input"
            />
          </el-form-item>
          <el-form-item label="备注">
            <el-input v-model="rechargeForm.remark" placeholder="例如：日常用餐余额" maxlength="30" />
          </el-form-item>
        </el-form>

        <el-button type="primary" class="recharge-btn" :loading="recharging" @click="handleRecharge">
          确认充值
        </el-button>
      </div>
    </section>

    <!-- 余额流水 -->
    <section class="flow-card">
      <div class="flow-head">
        <h3>
          <el-icon><List /></el-icon>
          <span>余额流水</span>
        </h3>
        <el-radio-group v-model="query.type" size="small" @change="handleTypeChange">
          <el-radio-button label="">全部</el-radio-button>
          <el-radio-button label="RECHARGE">充值</el-radio-button>
          <el-radio-button label="PAY">支付</el-radio-button>
          <el-radio-button label="REFUND">退款</el-radio-button>
        </el-radio-group>
      </div>

      <AsyncState v-if="transactionLoading || transactionError" :loading="transactionLoading" :error="transactionError" title="钱包流水加载失败" @retry="loadTransactions" />
      <div v-else class="flow-list">
        <div v-for="row in transactions" :key="row.id" class="flow-row">
          <div class="flow-icon" :class="`flow-icon--${String(row.type || '').toLowerCase()}`">
            <el-icon>
              <CreditCard v-if="row.type === 'RECHARGE'" />
              <RefreshLeft v-else-if="row.type === 'REFUND'" />
              <ShoppingCartFull v-else />
            </el-icon>
          </div>

          <div class="flow-main">
            <div class="flow-desc">{{ row.remark || formatBizText(row) }}</div>
            <div class="flow-meta">
              <span class="flow-type">{{ formatTransactionType(row.type) }}</span>
              <span>{{ formatDateTime(row.createTime) }}</span>
              <span class="flow-no">{{ row.transactionNo }}</span>
            </div>
          </div>

          <div class="flow-right">
            <div class="flow-amount" :class="transactionAmountClass(row.type)">
              {{ transactionSign(row.type) }}¥{{ formatMoney(row.amount) }}
            </div>
            <div class="flow-balance">余额 ¥{{ formatMoney(row.balanceAfter) }}</div>
          </div>
        </div>
      </div>

      <el-empty
        v-if="!transactionError && !transactionLoading && transactions.length === 0"
        description="暂无余额流水"
        :image-size="140"
      />

      <div class="pagination-wrap" v-if="transactionTotal > query.size">
        <el-pagination
          background
          v-model:current-page="query.current"
          v-model:page-size="query.size"
          :page-sizes="[8, 12, 20]"
          :total="transactionTotal"
          layout="total, sizes, prev, pager, next"
          @size-change="handleSizeChange"
          @current-change="handlePageChange"
        />
      </div>
    </section>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { CreditCard, List, Wallet } from '@element-plus/icons-vue'
import { getWalletAccount, getWalletTransactions, rechargeWallet } from '@/api/wallet'
import AsyncState from '@/components/common/AsyncState.vue'
import { useTableQuery } from '@/composables/useTableQuery'

const account = reactive({
  userId: null,
  balance: 0,
  totalRecharged: 0,
  totalPaid: 0,
  totalRefunded: 0
})

const quickAmounts = [20, 50, 100, 200]
const rechargeForm = reactive({ amount: 50, remark: '' })
const recharging = ref(false)
const accountLoading = ref(true)
const accountError = ref('')

const {
  query,
  records: transactions,
  total: transactionTotal,
  loading: transactionLoading,
  loadError: transactionError,
  loadData: loadTransactions,
  handleSearch: handleTypeChange,
  handleSizeChange,
  handlePageChange
} = useTableQuery(getWalletTransactions, {
  filters: { type: '' },
  size: 8,
  // 首屏和 loadAccount 一起并发拉，交给下面的 onMounted 统一发起
  immediate: false,
  errorMessage: '钱包流水加载失败',
  // 空 type 表示"全部类型"，留着会被后端当成筛选空字符串
  params: (snapshot) => {
    const next = { ...snapshot }
    if (!next.type) delete next.type
    return next
  },
  onError: (message) => ElMessage.error(message)
})

const loadAccount = async () => {
  accountLoading.value = true
  accountError.value = ''
  try {
    const res = await getWalletAccount()
    if (res.code !== 200 || !res.data) throw new Error(res.message || '钱包账户加载失败')
    Object.assign(account, res.data)
  } catch (error) {
    accountError.value = error.message || '钱包账户暂不可用，请重新加载'
  } finally { accountLoading.value = false }
}

const selectAmount = (amount) => {
  rechargeForm.amount = amount
}

const handleRecharge = async () => {
  if (accountLoading.value || accountError.value || recharging.value) return
  if (!rechargeForm.amount || Number(rechargeForm.amount) <= 0) {
    ElMessage.warning('请输入有效的充值金额')
    return
  }

  recharging.value = true
  try {
    await rechargeWallet({
      amount: Number(rechargeForm.amount).toFixed(2),
      requestNo: `WEB_RECHARGE_${Date.now()}_${Math.floor(Math.random() * 100000)}`,
      remark: rechargeForm.remark || '用户钱包充值'
    })
    ElMessage.success('充值成功，余额已更新')
    await Promise.all([loadAccount(), loadTransactions()])
  } catch (error) {
    ElMessage.error(error.message || '充值失败')
  } finally {
    recharging.value = false
  }
}

const formatMoney = (value) => Number(value || 0).toFixed(2)

const formatDateTime = (time) => time ? new Date(time).toLocaleString().slice(0, 16) : '-'

const formatTransactionType = (type) => {
  const map = {
    RECHARGE: '充值',
    PAY: '支付',
    REFUND: '退款'
  }
  return map[type] || type || '-'
}

const transactionTagType = (type) => {
  if (type === 'PAY') return 'warning'
  if (type === 'REFUND') return 'success'
  return 'primary'
}

const transactionSign = (type) => type === 'PAY' ? '-' : '+'
const transactionAmountClass = (type) => type === 'PAY' ? 'amount-minus' : 'amount-plus'

const formatBizText = (row) => {
  if (row.type === 'PAY') return '订单余额支付'
  if (row.type === 'REFUND') return '订单退款入账'
  return '钱包充值'
}

onMounted(async () => {
  await Promise.all([loadAccount(), loadTransactions()])
})
</script>

<style scoped lang="scss">
.wallet-page {
  padding-top: 32px;
  padding-bottom: 56px;
}

.page-title {
  margin-bottom: 20px;

  h1 {
    font-size: 24px;
    font-weight: 800;
    color: var(--gray-900);
  }
}

/* ---------- 钱包概览 ---------- */
.wallet-overview {
  display: grid;
  grid-template-columns: 1fr 360px;
  gap: 20px;
  margin-bottom: 24px;
}

.balance-main {
  display: flex;
  flex-direction: column;
  min-height: 318px;
  padding: 28px;
  border: 1px solid var(--console-kpi-border);
  border-radius: var(--radius-lg);
  background: var(--surface-inverse);
  color: var(--text-inverse);
}

.balance-label {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--console-kpi-muted);

  .el-icon {
    font-size: 18px;
  }
}

.balance-value {
  margin: 16px 0 6px;
  font-family: var(--font-display);
  font-size: 48px;
  font-weight: 800;
  line-height: 1;
  font-variant-numeric: tabular-nums;
  letter-spacing: 0;

  .currency {
    font-size: 26px;
    font-weight: 700;
    margin-right: 2px;
  }
}

.balance-sub {
  margin: 0;
  font-size: 13px;
  color: var(--console-kpi-muted);
}

.balance-stats {
  display: flex;
  margin-top: auto;
  padding: 14px 4px;
  border-radius: var(--radius-md);
  background: var(--console-kpi-soft);
}

.stat-item {
  flex: 1;
  padding: 0 18px;
  min-width: 0;

  & + .stat-item {
    border-left: 1px solid color-mix(in srgb, var(--text-inverse) 24%, transparent);
  }

  span {
    display: block;
    font-size: 12px;
    color: var(--console-kpi-muted);
    margin-bottom: 4px;
  }

  strong {
    font-family: var(--font-display);
    font-size: 17px;
    font-weight: 700;
    color: var(--text-inverse);
    font-variant-numeric: tabular-nums;
    white-space: nowrap;
  }
}

/* ---------- 充值面板 ---------- */
.recharge-panel {
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  padding: 20px;
}

.panel-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 14px;
  font-size: 15px;
  font-weight: 700;
  color: var(--gray-900);

  .el-icon {
    color: var(--text-brand);
    font-size: 18px;
  }
}

.amount-chips {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 8px;
  margin-bottom: 6px;

  .el-button {
    margin-left: 0;
    min-height: 44px;
    border-radius: var(--radius-md);
    font-family: var(--font-display);
    font-weight: 700;
    font-variant-numeric: tabular-nums;
    border-color: var(--gray-200);
    color: var(--gray-700);

    &.active {
      border-color: var(--brand-500);
      background: var(--brand-50);
      color: var(--text-brand);
    }
  }
}

.recharge-form {
  :deep(.el-form-item) {
    margin-bottom: 12px;
  }

  :deep(.el-form-item__label) {
    font-size: 12.5px;
    color: var(--text-secondary);
    margin-bottom: 4px;
  }
}

.amount-input {
  width: 100%;

  :deep(.el-input__inner) {
    font-family: var(--font-display);
    font-weight: 700;
    font-variant-numeric: tabular-nums;
    text-align: left;
  }
}

.recharge-btn {
  width: 100%;
  min-height: 44px;
  margin-top: 4px;
  border: none;
  border-radius: var(--radius-md);
  background: var(--brand-500);
  font-weight: 700;
}

/* ---------- 余额流水 ---------- */
.flow-card {
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  overflow: hidden;
}

.flow-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  padding: 16px 20px;
  border-bottom: 1px solid var(--border-default);

  h3 {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    margin: 0;
    font-size: 16px;
    font-weight: 700;
    color: var(--gray-900);

    .el-icon {
      color: var(--text-brand);
      font-size: 18px;
    }
  }
}

.flow-list {
  min-height: 80px;
}

.flow-row {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 14px 20px;
  border-bottom: 1px solid var(--border-subtle);
  transition: background var(--duration-fast);

  &:last-child {
    border-bottom: none;
  }

  &:hover {
    background: var(--surface-hover);
  }
}

.flow-icon {
  width: 40px;
  height: 40px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--radius-md);
  font-size: 18px;

  &--recharge {
    background: color-mix(in srgb, var(--brand-500) 12%, transparent);
    color: var(--text-brand);
  }

  &--pay {
    background: var(--gray-100);
    color: var(--gray-700);
  }

  &--refund {
    background: color-mix(in srgb, var(--success) 12%, transparent);
    color: var(--text-success);
  }
}

.flow-main {
  flex: 1;
  min-width: 0;
}

.flow-desc {
  font-size: 14px;
  font-weight: 600;
  color: var(--gray-900);
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.flow-meta {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-secondary);
}

.flow-type {
  padding: 1px 8px;
  border-radius: var(--radius-full);
  background: var(--gray-100);
  color: var(--text-secondary);
  font-size: 11px;
  font-weight: 600;
}

.flow-no {
  font-family: var(--font-mono);
  max-width: 240px;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.flow-right {
  flex-shrink: 0;
  text-align: right;
}

.flow-amount {
  font-family: var(--font-display);
  font-size: 16px;
  font-weight: 800;
  font-variant-numeric: tabular-nums;

  &.amount-plus {
    color: var(--text-success);
  }

  &.amount-minus {
    color: var(--gray-900);
  }
}

.flow-balance {
  margin-top: 2px;
  font-size: 12px;
  color: var(--text-secondary);
  font-family: var(--font-display);
  font-variant-numeric: tabular-nums;
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  padding: 16px 20px;
  border-top: 1px solid var(--border-default);
}

/* ---------- 响应式 ---------- */
@media (max-width: 960px) {
  .wallet-overview {
    grid-template-columns: 1fr;
    gap: 16px;
  }
}

@media (max-width: 560px) {
  .wallet-page {
    padding-top: 24px;
    padding-bottom: 40px;
  }

  .balance-main,
  .recharge-panel {
    padding: 20px;
  }

  .balance-main {
    min-height: auto;
  }

  .balance-value {
    font-size: 40px;
  }

  .balance-stats {
    flex-direction: column;
    gap: 12px;
    padding: 14px 16px;
  }

  .stat-item {
    padding: 0;

    & + .stat-item {
      border-left: none;
      padding-top: 12px;
      border-top: 1px solid color-mix(in srgb, var(--text-inverse) 24%, transparent);
    }
  }

  .amount-chips {
    grid-template-columns: repeat(2, 1fr);
  }

  .flow-head {
    align-items: flex-start;
    flex-direction: column;
    padding: 16px;
  }

  .flow-head :deep(.el-radio-group) {
    display: grid;
    grid-template-columns: repeat(4, minmax(0, 1fr));
    width: 100%;
  }

  .flow-head :deep(.el-radio-button__inner) {
    width: 100%;
    padding-inline: 8px;
  }

  .flow-row {
    display: grid;
    grid-template-columns: 40px minmax(0, 1fr);
    align-items: start;
    padding: 14px 16px;
  }

  .flow-right {
    grid-column: 2;
    display: flex;
    align-items: baseline;
    justify-content: space-between;
    gap: 12px;
    width: 100%;
    text-align: left;
  }

  .flow-no {
    display: none;
  }

  .pagination-wrap {
    justify-content: center;
    padding: 16px 8px;
  }

  .pagination-wrap :deep(.el-pagination__total),
  .pagination-wrap :deep(.el-pagination__sizes) {
    display: none;
  }
}
</style>
