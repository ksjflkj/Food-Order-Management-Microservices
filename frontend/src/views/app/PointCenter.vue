<template>
  <div class="points-page portal-container aux-polish">
    <div class="page-title">
      <h1>积分中心</h1>
    </div>

    <AsyncState v-if="overviewLoading || overviewError" :loading="overviewLoading" :error="overviewError" title="积分账户暂不可用" @retry="loadAll" />
    <div v-else class="points-hero">
      <!-- 积分资产卡 -->
      <section class="points-card">
        <div class="points-label">
          <el-icon><Coin /></el-icon>
          <span>当前可用积分</span>
        </div>
        <div class="points-value">{{ account.balance || 0 }}</div>
        <p class="points-sub">签到、完成订单均可累积，兑换好物与优惠券</p>

        <div class="points-stats">
          <div class="stat-item">
            <span>累计获得</span>
            <strong>{{ account.totalEarned || 0 }}</strong>
          </div>
          <div class="stat-item">
            <span>累计消费</span>
            <strong>{{ account.totalSpent || 0 }}</strong>
          </div>
        </div>
      </section>

      <div class="hero-side">
        <!-- 签到行动卡 -->
        <section class="signin-card">
          <div class="signin-info">
            <div class="signin-icon">
              <el-icon><Calendar /></el-icon>
            </div>
            <div>
              <div class="signin-title">每日签到</div>
              <div class="signin-sub">每天签到即得 5 积分</div>
            </div>
          </div>
          <el-button
            type="primary"
            class="sign-btn"
            :loading="signing"
            :disabled="signStatus.signedIn"
            @click="handleSignIn"
          >
            {{ signStatus.signedIn ? '今日已签到' : '每日签到 +5' }}
          </el-button>
        </section>

        <!-- 积分规则 -->
        <section class="rules-card">
          <div class="rules-title">积分获取规则</div>
          <div class="rule-line"><el-icon><CircleCheck /></el-icon>每日签到获得 5 积分</div>
          <div class="rule-line"><el-icon><CircleCheck /></el-icon>订单完成后按实付金额获得积分</div>
          <div class="rule-line"><el-icon><CircleCheck /></el-icon>兑换优惠券后可在我的卡包中查看</div>
        </section>
      </div>
    </div>

    <!-- 积分兑换 -->
    <section class="exchange-section">
      <div class="section-head">
        <h3>
          <el-icon><Goods /></el-icon>
          <span>积分兑换</span>
        </h3>
        <el-radio-group v-model="exchangeQuery.type" @change="handleExchangeTypeChange">
          <el-radio-button label="">全部</el-radio-button>
          <el-radio-button label="COUPON">优惠券</el-radio-button>
          <el-radio-button label="PRODUCT">商品</el-radio-button>
        </el-radio-group>
      </div>

      <div v-if="exchangeLoading || exchangeItems.length > 0" class="exchange-grid" v-loading="exchangeLoading">
        <div v-for="item in exchangeItems" :key="item.id" class="exchange-card">
          <div class="exchange-visual" :class="item.type === 'COUPON' ? 'is-coupon' : 'is-product'">
            <el-icon size="30">
              <Ticket v-if="item.type === 'COUPON'" />
              <Goods v-else />
            </el-icon>
            <span class="visual-tag">{{ item.type === 'COUPON' ? '优惠券' : '商品' }}</span>
          </div>

          <div class="exchange-body">
            <div class="exchange-name">{{ item.name }}</div>
            <div class="exchange-desc">
              {{ item.type === 'PRODUCT' ? (item.productDescription || item.productName || '平台积分兑换商品') : '兑换后自动进入我的卡包' }}
            </div>
            <div class="exchange-meta">
              <span class="exchange-time">有效期至 {{ formatTime(item.endTime) }}</span>
              <span class="exchange-stock">剩余 {{ item.stock }} 件 · 每人限兑 {{ item.eachLimit || 1 }} 次</span>
            </div>

            <div class="exchange-foot">
              <div class="points-cost">{{ item.pointsCost }}<small>积分</small></div>
              <el-button
                type="primary"
                class="exchange-btn"
                :disabled="overviewLoading || !!overviewError || (account.balance || 0) < item.pointsCost || item.stock <= 0"
                @click="openExchange(item)"
              >
                {{ (account.balance || 0) < item.pointsCost ? '积分不足' : '立即兑换' }}
              </el-button>
            </div>
          </div>
        </div>
      </div>

      <AsyncState v-if="exchangeError" :error="exchangeError" title="兑换内容加载失败" @retry="loadExchangeItems" />
      <el-empty v-if="!exchangeError && !exchangeLoading && exchangeItems.length === 0" description="暂无可兑换内容" :image-size="140" />

      <div class="pagination-wrap" v-if="exchangeTotal > 0">
        <el-pagination
          background
          v-model:current-page="exchangeQuery.current"
          v-model:page-size="exchangeQuery.size"
          :page-sizes="[6, 12, 24]"
          :total="exchangeTotal"
          layout="total, sizes, prev, pager, next"
          @size-change="handleExchangeSizeChange"
          @current-change="handleExchangePageChange"
        />
      </div>
    </section>

    <!-- 流水与兑换记录 -->
    <div class="history-grid">
      <section class="history-card">
        <div class="history-head">
          <h3>
            <el-icon class="icon-info"><List /></el-icon>
            <span>积分流水</span>
          </h3>
        </div>
        <AsyncState v-if="recordError" :error="recordError" title="积分流水加载失败" @retry="loadRecords" />
        <el-table v-else :data="records" v-loading="recordLoading" size="small">
          <el-table-column label="类型" width="120">
            <template #default="{ row }">{{ formatChangeType(row.changeType) }}</template>
          </el-table-column>
          <el-table-column label="积分" width="100" align="center">
            <template #default="{ row }">
              <span :class="row.changePoints >= 0 ? 'plus' : 'minus'">{{ row.changePoints > 0 ? '+' : '' }}{{ row.changePoints }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="remark" label="说明" min-width="160" />
          <el-table-column label="时间" width="120">
            <template #default="{ row }">{{ formatDate(row.createTime) }}</template>
          </el-table-column>
        </el-table>
      </section>

      <section class="history-card">
        <div class="history-head">
          <h3>
            <el-icon class="icon-success"><Wallet /></el-icon>
            <span>兑换记录</span>
          </h3>
        </div>
        <AsyncState v-if="orderError" :error="orderError" title="兑换记录加载失败" @retry="loadOrders" />
        <el-table v-else :data="orders" v-loading="orderLoading" size="small">
          <el-table-column prop="itemName" label="兑换内容" min-width="160" />
          <el-table-column label="类型" width="90">
            <template #default="{ row }">{{ row.itemType === 'COUPON' ? '优惠券' : '商品' }}</template>
          </el-table-column>
          <el-table-column prop="pointsCost" label="消耗积分" width="100" align="center" />
          <el-table-column label="时间" width="120">
            <template #default="{ row }">{{ formatDate(row.createTime) }}</template>
          </el-table-column>
        </el-table>
      </section>
    </div>

    <!-- 积分兑换确认弹窗（基于 AppDialog 重构） -->
    <AppDialog
      class="aux-polish-dialog"
      v-model="exchangeDialogVisible"
      title="确认积分兑换"
      :subtitle="selectedItem?.type === 'PRODUCT' ? '请核对兑换商品与收货寄送地址' : '兑换成功后优惠券将自动发放至您的卡包'"
      :icon="selectedItem?.type === 'COUPON' ? Ticket : Goods"
      width="480px"
      confirm-text="确认兑换"
      :confirm-loading="exchanging"
      :close-disabled="exchanging"
      @confirm="handleExchange"
      @cancel="exchangeDialogVisible = false"
    >
      <div class="confirm-summary" v-if="selectedItem">
        <div class="confirm-name">{{ selectedItem.name }}</div>
        <div class="confirm-cost">将消耗 <span class="cost-num">{{ selectedItem.pointsCost }}</span> 积分</div>
      </div>
      <el-form v-if="selectedItem?.type === 'PRODUCT'" :model="exchangeForm" label-width="90px" label-position="left">
        <el-form-item label="收货人" required>
          <el-input v-model="exchangeForm.receiverName" placeholder="请输入收货人姓名" />
        </el-form-item>
        <el-form-item label="手机号" required>
          <el-input v-model="exchangeForm.receiverPhone" placeholder="请输入联系电话" />
        </el-form-item>
        <el-form-item label="收货地址" required>
          <el-input v-model="exchangeForm.receiverAddress" type="textarea" :rows="3" placeholder="请输入详细收货地址" />
        </el-form-item>
      </el-form>
    </AppDialog>
  </div>
</template>

<script setup>
import { reactive, ref, onMounted } from 'vue'
import { useTableQuery } from '@/composables/useTableQuery'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppDialog from '@/components/common/AppDialog.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { Calendar, CircleCheck, Coin, Goods, List, Ticket, Wallet } from '@element-plus/icons-vue'
import {
  exchangePointItem,
  getExchangeItems,
  getExchangeOrders,
  getPointAccount,
  getPointRecords,
  getSignInStatus,
  signIn
} from '@/api/points'

const account = reactive({ userId: null, balance: 0, totalEarned: 0, totalSpent: 0 })
const signStatus = reactive({ signedIn: false, points: 0, balance: 0 })
const signing = ref(false)
const overviewLoading = ref(true)
const overviewError = ref('')

// 三个列表首屏都在下面的 onMounted 里和账户信息一起并发拉，所以统一 immediate: false
const {
  query: exchangeQuery,
  records: exchangeItems,
  total: exchangeTotal,
  loading: exchangeLoading,
  loadError: exchangeError,
  loadData: loadExchangeItems,
  handleSearch: handleExchangeTypeChange,
  handleSizeChange: handleExchangeSizeChange,
  handlePageChange: handleExchangePageChange
} = useTableQuery(getExchangeItems, {
  filters: { type: '' },
  size: 6,
  immediate: false,
  errorMessage: '兑换内容加载失败',
  // 空 type 表示"全部"，留着会被后端当成筛选空字符串
  params: (snapshot) => {
    const next = { ...snapshot }
    if (!next.type) delete next.type
    return next
  },
  onError: (message) => ElMessage.error(message)
})

const {
  records,
  loading: recordLoading,
  loadError: recordError,
  loadData: loadRecords
} = useTableQuery(getPointRecords, {
  size: 8,
  immediate: false,
  // 原来这里只有 finally 没有 catch，请求失败会变成 unhandled rejection 且界面无任何反馈
  errorMessage: '积分流水加载失败',
  onError: (message) => ElMessage.error(message)
})

const {
  records: orders,
  loading: orderLoading,
  loadError: orderError,
  loadData: loadOrders
} = useTableQuery(getExchangeOrders, {
  size: 8,
  immediate: false,
  errorMessage: '兑换记录加载失败',
  onError: (message) => ElMessage.error(message)
})

const exchangeDialogVisible = ref(false)
const selectedItem = ref(null)
const exchanging = ref(false)
const exchangeForm = reactive({ receiverName: '', receiverPhone: '', receiverAddress: '' })

const loadOverview = async () => {
  overviewLoading.value = true
  overviewError.value = ''
  try {
    const [accountRes, statusRes] = await Promise.all([getPointAccount(), getSignInStatus()])
    if (accountRes.code !== 200 || statusRes.code !== 200 || !accountRes.data || !statusRes.data) throw new Error(accountRes.message || statusRes.message || '积分账户加载失败')
    Object.assign(account, accountRes.data)
    Object.assign(signStatus, statusRes.data)
  } catch (error) { overviewError.value = error.message || '积分账户暂不可用，请重新加载' }
  finally { overviewLoading.value = false }
}

const handleSignIn = async () => {
  if (overviewLoading.value || overviewError.value || signing.value) return
  signing.value = true
  try {
    await signIn()
    ElMessage.success('签到成功，积分已到账')
    await Promise.all([loadOverview(), loadRecords()])
  } catch (e) {
    ElMessage.error(e.message || '签到失败')
  } finally {
    signing.value = false
  }
}

const openExchange = async (item) => {
  if (overviewLoading.value || overviewError.value || exchanging.value) return
  selectedItem.value = item
  Object.assign(exchangeForm, { receiverName: '', receiverPhone: '', receiverAddress: '' })
  if (item.type === 'COUPON') {
    try {
      await ElMessageBox.confirm(`确认消耗 ${item.pointsCost} 积分兑换「${item.name}」？`, '兑换确认', {
        type: 'warning',
        customClass: 'aux-polish-dialog',
        confirmButtonText: '确认兑换',
        cancelButtonText: '再想想'
      })
      handleExchange()
    } catch (e) {
      if (e !== 'cancel') ElMessage.error(e.message || '兑换失败')
    }
    return
  }
  exchangeDialogVisible.value = true
}

const handleExchange = async () => {
  if (overviewLoading.value || overviewError.value || exchanging.value) return
  if (!selectedItem.value) return
  if (selectedItem.value.type === 'PRODUCT' && (!exchangeForm.receiverName || !exchangeForm.receiverPhone || !exchangeForm.receiverAddress)) {
    ElMessage.warning('请填写完整收货信息')
    return
  }
  exchanging.value = true
  try {
    await exchangePointItem(selectedItem.value.id, selectedItem.value.type === 'PRODUCT' ? { ...exchangeForm } : {})
    ElMessage.success('兑换成功')
    exchangeDialogVisible.value = false
    await Promise.all([loadOverview(), loadExchangeItems(), loadRecords(), loadOrders()])
  } catch (e) {
    ElMessage.error(e.message || '兑换失败')
  } finally {
    exchanging.value = false
  }
}

const formatTime = (time) => time ? new Date(time).toLocaleDateString() : '-'
const formatDate = (time) => time ? new Date(time).toLocaleString().slice(0, 16) : '-'
const formatChangeType = (type) => {
  const map = {
    SIGN_IN: '签到',
    ORDER_REWARD: '订单奖励',
    EXCHANGE: '积分兑换',
    REFUND_DEDUCT: '退款扣回',
    ADMIN_ADJUST: '后台调整'
  }
  return map[type] || type || '-'
}

const loadAll = () => Promise.all([loadOverview(), loadExchangeItems(), loadRecords(), loadOrders()])
onMounted(loadAll)
</script>

<style scoped lang="scss">
.points-page {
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

/* ---------- 资产 Hero ---------- */
.points-hero {
  display: grid;
  grid-template-columns: 1.5fr 1fr;
  gap: 20px;
  margin-bottom: 24px;
}

.points-card {
  position: relative;
  display: flex;
  flex-direction: column;
  padding: 28px;
  border-radius: var(--radius-lg);
  background: var(--surface-raised);
  border: 1px solid var(--border-default);
  color: var(--gray-900);
  overflow: hidden;
}

.points-label {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--gray-700);

  .el-icon {
    font-size: 18px;
    color: var(--text-brand);
  }
}

.points-value {
  position: relative;
  z-index: 1;
  margin: 16px 0 6px;
  font-family: var(--font-display);
  font-size: 48px;
  font-weight: 800;
  line-height: 1;
  font-variant-numeric: tabular-nums;
  letter-spacing: 0;
}

.points-sub {
  margin: 0;
  font-size: 13px;
  color: var(--text-secondary);
}

.points-stats {
  position: relative;
  z-index: 1;
  display: flex;
  margin-top: auto;
  padding: 14px 4px;
  border-radius: var(--radius-md);
  background: var(--surface-soft);
}

.stat-item {
  flex: 1;
  padding: 0 18px;
  min-width: 0;

  & + .stat-item {
    border-left: 1px solid var(--gray-200);
  }

  span {
    display: block;
    font-size: 12px;
    color: var(--text-secondary);
    margin-bottom: 4px;
  }

  strong {
    font-family: var(--font-display);
    font-size: 17px;
    font-weight: 700;
    color: var(--gray-900);
    font-variant-numeric: tabular-nums;
  }
}

.hero-side {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* ---------- 签到行动卡 ---------- */
.signin-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 20px;
  border-radius: var(--radius-lg);
  background: var(--surface-raised);
  border: 1px solid var(--border-default);
}

.signin-info {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.signin-icon {
  width: 44px;
  height: 44px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--radius-md);
  background: var(--status-warning-soft);
  color: var(--text-brand);
  font-size: 22px;
}

.signin-title {
  font-size: 16px;
  font-weight: 800;
  color: var(--text-primary);
}

.signin-sub {
  margin-top: 2px;
  font-size: 12.5px;
  color: var(--text-secondary);
}

.sign-btn {
  flex-shrink: 0;
  min-height: 44px;
  padding: 0 22px;
  border: none;
  border-radius: var(--radius-full);
  background: var(--brand-500);
  color: var(--text-inverse);
  font-weight: 700;

  &:hover,
  &:focus {
    background: var(--brand-600);
    color: var(--text-inverse);
  }

  &.is-disabled,
  &.is-disabled:hover {
    background: var(--surface-strong);
    color: var(--text-secondary);
  }
}

/* ---------- 规则卡 ---------- */
.rules-card {
  flex: 1;
  padding: 16px 20px;
  border-radius: var(--radius-lg);
  background: var(--surface-raised);
  border: 1px solid var(--border-default);
}

.rules-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--gray-900);
  margin-bottom: 8px;
}

.rule-line {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  color: var(--text-secondary);
  line-height: 2;

  .el-icon {
    color: var(--text-success);
    flex-shrink: 0;
  }
}

/* ---------- 积分兑换 ---------- */
.exchange-section {
  background: var(--surface-raised);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  padding: 20px;
  margin-bottom: 20px;
}

.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  margin-bottom: 16px;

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

.exchange-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 16px;
  min-height: 100px;
}

.exchange-card {
  display: flex;
  flex-direction: column;
  background: var(--surface-raised);
  border-color: var(--border-default);
  border: 1px solid var(--gray-100);
  border-radius: var(--radius-lg);
  overflow: hidden;
  transition: transform var(--duration-base) var(--ease-out), box-shadow var(--duration-base) var(--ease-out), border-color var(--duration-base);

  &:hover {
    transform: translateY(-2px);
    box-shadow: var(--shadow-3);
    border-color: var(--brand-100);
  }
}

.exchange-visual {
  height: 92px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;

  &.is-coupon {
    background: color-mix(in srgb, var(--danger) 8%, transparent);
    color: var(--text-danger);
  }

  &.is-product {
    background: var(--brand-gradient-soft);
    color: var(--text-brand);
  }
}

.visual-tag {
  padding: 1px 10px;
  border-radius: var(--radius-full);
  background: var(--surface);
  box-shadow: var(--shadow-1);
  font-size: 11px;
  font-weight: 700;
}

.exchange-body {
  flex: 1;
  display: flex;
  flex-direction: column;
  padding: 14px 16px 16px;
}

.exchange-name {
  font-size: 15px;
  font-weight: 700;
  color: var(--gray-900);
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.exchange-desc {
  margin-top: 4px;
  font-size: 12.5px;
  color: var(--text-secondary);
  line-height: 1.6;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.exchange-meta {
  margin-top: 8px;
  font-size: 12px;
  line-height: 1.8;

  span {
    display: block;
  }
}

.exchange-time {
  color: var(--text-secondary);
}

.exchange-stock {
  color: var(--text-brand);
}

.exchange-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: auto;
  padding-top: 12px;
  border-top: 1px dashed var(--gray-100);
}

.points-cost {
  font-family: var(--font-display);
  font-size: 22px;
  font-weight: 800;
  color: var(--text-brand);
  font-variant-numeric: tabular-nums;

  small {
    margin-left: 3px;
    font-family: var(--font-family);
    font-size: 12px;
    font-weight: 500;
    color: var(--text-secondary);
  }
}

.exchange-btn {
  border: none;
  border-radius: var(--radius-full);
  background: var(--brand-500);
  font-weight: 700;

  &.is-disabled,
  &.is-disabled:hover {
    background: var(--gray-200);
    color: var(--text-secondary);
  }
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 20px;
}

/* ---------- 流水与兑换记录 ---------- */
.history-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
}

.history-card {
  min-width: 0;
  overflow: hidden;
  background: var(--surface-raised);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  padding: 18px 20px;
}

.history-head {
  margin-bottom: 10px;

  h3 {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    margin: 0;
    font-size: 16px;
    font-weight: 700;
    color: var(--gray-900);
  }

  .icon-info {
    color: var(--info);
    font-size: 18px;
  }

  .icon-success {
    color: var(--text-success);
    font-size: 18px;
  }
}

.plus,
.minus {
  font-family: var(--font-display);
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.plus {
  color: var(--text-success);
}

.minus {
  color: var(--gray-900);
}

/* ---------- 兑换确认弹窗 ---------- */
.confirm-summary {
  padding: 14px 16px;
  margin-bottom: 18px;
  border-radius: var(--radius-md);
  background: var(--brand-50);
  border: 1px solid var(--brand-100);
}

.confirm-name {
  font-weight: 700;
  color: var(--gray-900);
}

.confirm-cost {
  margin-top: 6px;
  font-size: 13px;
  color: var(--text-brand);
}

/* ---------- 响应式 ---------- */
@media (max-width: 960px) {
  .points-hero,
  .history-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 560px) {
  .points-page {
    padding-top: var(--space-6);
  }

  .signin-card {
    flex-direction: column;
    align-items: flex-start;
  }

  .sign-btn {
    width: 100%;
  }

  .section-head {
    align-items: stretch;
    flex-direction: column;
  }

  .section-head :deep(.el-radio-group) {
    overflow-x: auto;
  }

  .pagination-wrap {
    justify-content: flex-start;
    overflow-x: auto;
  }

  :deep(.el-dialog) {
    width: calc(100vw - 32px) !important;
  }
}
</style>
