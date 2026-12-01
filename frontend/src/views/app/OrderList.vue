<template>
  <div class="order-list-page portal-container">
    <div class="page-title">
      <h1>我的订单</h1>
    </div>

    <el-tabs v-model="query.status" @tab-change="handleSearch">
      <el-tab-pane label="全部" name="" />
      <el-tab-pane label="待支付" name="PENDING_PAYMENT" />
      <el-tab-pane label="已支付" name="PAID" />
      <el-tab-pane label="待收货" name="READY_FOR_RECEIPT" />
      <el-tab-pane label="售后中" name="AFTER_SALES" />
      <el-tab-pane label="已退款" name="REFUNDED" />
      <el-tab-pane label="已完成" name="COMPLETED" />
      <el-tab-pane label="已取消" name="CANCELLED" />
    </el-tabs>

    <AsyncState
      v-if="loading || loadError"
      :loading="loading"
      :error="loadError"
      title="订单加载失败"
      loading-text="订单加载中"
      :rows="5"
      @retry="loadData"
    />

    <template v-else-if="orderList.length">
      <div v-for="item in orderList" :key="item.id" class="order-card">
        <div class="card-head">
          <div class="head-left">
            <span class="order-no">订单号 {{ item.orderNo }}</span>
            <span class="order-time">{{ item.createTime }}</span>
            <el-tag
              v-if="item.sourceType === 'SECKILL'"
              class="source-tag"
              type="danger"
              effect="light"
              size="small"
              round
            >
              秒杀订单
            </el-tag>
          </div>
          <div class="status-tags">
            <el-tag :type="statusTagType(item.status)" effect="light" round>
              {{ formatStatus(item.status) }}
            </el-tag>
            <el-tag
              v-if="hasRefundState(item.refundStatus)"
              :type="refundStatusTagType(item.refundStatus)"
              effect="light"
              round
            >{{ formatRefundStatus(item.refundStatus) }}</el-tag>
          </div>
        </div>

        <router-link class="card-body" :to="`/app/orders/${item.id}`" :aria-label="`查看订单${item.orderNo}详情`">
          <div class="body-left">
            <div v-if="item.merchantName" class="merchant-name">
              <el-icon><Shop /></el-icon>{{ item.merchantName }}
            </div>
            <div class="delivery-info">
              <el-icon><Location /></el-icon>
              {{ item.contactName }} · {{ item.deliveryAddress }}
            </div>
          </div>
          <div class="body-right">
            <span class="amount">¥{{ item.totalAmount }}</span>
            <span
              v-if="item.status === 'PENDING_PAYMENT' && item.countdown"
              class="countdown"
            >
              <el-icon><Timer /></el-icon>支付剩余 {{ item.countdown }}
            </span>
          </div>
        </router-link>

        <div class="card-actions">
          <el-button size="small" @click="goDetail(item.id)">订单详情</el-button>
          <el-button
            v-if="item.canCancel"
            size="small"
            plain
            type="danger"
            :loading="isActionLoading(item.id, 'cancel')"
            :disabled="actionLoadingId !== null"
            @click="handleCancel(item)"
          >
            {{ item.status === 'PAID' ? '取消并退款' : '取消订单' }}
          </el-button>
          <template v-if="item.status === 'PENDING_PAYMENT'">
            <el-button
              v-if="item.paymentPayable"
              size="small"
              type="primary"
              :disabled="actionLoadingId !== null"
              @click="openPayDialog(item)"
            >
              立即支付
            </el-button>
          </template>
          <el-button
            v-if="item.canApplyRefund"
            size="small"
            type="danger"
            plain
            :loading="isActionLoading(item.id, 'refund')"
            :disabled="actionLoadingId !== null"
            @click="handleApplyRefund(item)"
          >
            {{ item.refundMode === 'AFTER_SALES' ? '申请售后' : '申请退款' }}
          </el-button>
          <el-button
            v-if="item.canConfirmReceived"
            size="small"
            type="success"
            plain
            :loading="isActionLoading(item.id, 'receive')"
            :disabled="actionLoadingId !== null"
            @click="handleConfirmReceived(item.id)"
          >
            确认收货
          </el-button>
          <el-button
            v-if="item.canReview"
            size="small"
            type="success"
            plain
            @click="router.push(`/app/orders/${item.id}/review`)"
          >
            晒单评价
          </el-button>
          <el-button
            v-if="item.canEscalate"
            size="small"
            type="warning"
            plain
            :loading="isActionLoading(item.id, 'escalate')"
            :disabled="actionLoadingId !== null"
            @click="handleEscalate(item.id)"
          >申请平台介入</el-button>
          <span v-if="hasRefundState(item.refundStatus)" class="refund-tip">
            {{ refundStatusHint(item.refundStatus) }}
          </span>
          <span v-else-if="item.refundMode === 'AFTER_SALES' && item.canApplyRefund && item.afterSalesDeadline" class="refund-tip">
            售后申请截止 {{ item.afterSalesDeadline }}
          </span>
        </div>
      </div>

      <div class="pagination-wrap" v-if="total > query.size">
        <el-pagination
          v-model:current-page="query.current"
          v-model:page-size="query.size"
          :total="total"
          layout="total, prev, pager, next"
          background
          @current-change="loadData"
        />
      </div>
    </template>

    <el-empty v-else :description="`暂无${formatEmptyDesc(query.status)}订单`">
      <el-button type="primary" @click="router.push('/app/merchants')">去点餐</el-button>
    </el-empty>

    <PayDialog v-model="payDialogVisible" :order="payingOrder" @success="loadData" />
    <RefundApplyDialog
      v-model="refundDialogVisible"
      :order="refundingOrder"
      :submitting="refundSubmitting"
      @submit="submitRefund"
    />
  </div>
</template>

<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Shop, Location, Timer } from '@element-plus/icons-vue'
import { applyRefund, cancelOrder, confirmReceived, escalateToArbitration, getOrderList } from '@/api/order'
import AsyncState from '@/components/common/AsyncState.vue'
import PayDialog from '@/components/business/PayDialog.vue'
import RefundApplyDialog from '@/components/business/RefundApplyDialog.vue'
import { getOrderPaymentState } from '@/utils/orderCountdown'
import { subscribeOrderRefresh } from '@/utils/orderNotificationRefresh'
import { formatStatus, formatEmptyDesc, statusTagType } from '@/utils/orderStatusDisplay'
import { formatRefundStatus, hasRefundState, refundStatusHint, refundStatusTagType } from '@/utils/refundStatusDisplay'
import { useTableQuery } from '@/composables/useTableQuery'

const router = useRouter()
const actionLoadingId = ref(null)
const actionLoadingType = ref('')

const payDialogVisible = ref(false)
const payingOrder = ref(null)
const refundDialogVisible = ref(false)
const refundingOrder = ref({})
const refundSubmitting = ref(false)

let countdownTimer = null
let unsubscribeOrderRefresh = null

/** 给单条订单挂上倒计时与"可支付"标记。原地改，1 秒一次的定时器也复用它 */
function applyCountdown(item, now) {
  if (item.status === 'PENDING_PAYMENT') {
    const paymentState = getOrderPaymentState({ ...item, now })
    item.countdown = paymentState.countdown
    item.paymentPayable = paymentState.payable
  } else {
    item.countdown = ''
    item.paymentPayable = false
  }
  return item
}

const {
  query,
  records: orderList,
  total,
  loading,
  loadError,
  loadData,
  handleSearch
} = useTableQuery(getOrderList, {
  filters: { status: '' },
  errorMessage: '订单加载失败，请稍后重试',
  // 列表一到手就算好倒计时，避免首屏空一格再跳数
  transform: (rows) => {
    const now = Date.now()
    return rows.map((item) => applyCountdown(item, now))
  },
  // SSE 推来的后台刷新失败时，列表还在就只弹提示，不要把整块错误面板顶上来
  onError: (message, error, { usedErrorPanel }) => {
    if (!usedErrorPanel) ElMessage.error(message)
  }
})

function calculateCountdowns() {
  const now = Date.now()
  orderList.value.forEach((item) => applyCountdown(item, now))
}

function isActionLoading(id, type) {
  return actionLoadingId.value === id && actionLoadingType.value === type
}

function startAction(id, type) {
  actionLoadingId.value = id
  actionLoadingType.value = type
}

function finishAction() {
  actionLoadingId.value = null
  actionLoadingType.value = ''
}

function goDetail(id) {
  router.push(`/app/orders/${id}`)
}

function openPayDialog(order) {
  const paymentState = getOrderPaymentState({ ...order, now: Date.now() })
  if (!paymentState.payable) {
    ElMessage.warning('订单支付时间已截止，请刷新订单状态')
    loadData()
    return
  }
  payingOrder.value = order
  payDialogVisible.value = true
}

async function handleCancel(item) {
  if (actionLoadingId.value !== null) return
  try {
    const paid = item.status === 'PAID'
    await ElMessageBox.confirm(
      paid ? '取消后将立即发起原路退款，商家无法再接单。' : '确定要取消该订单吗？',
      paid ? '取消并退款' : '取消订单', {
      confirmButtonText: paid ? '确认取消并退款' : '取消订单',
      cancelButtonText: '再想想',
      type: 'warning'
    })
    startAction(item.id, 'cancel')
    const res = await cancelOrder(item.id)
    ElMessage.success(res.message || (paid ? '退款已发起' : '订单已取消'))
    await loadData(false)
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(error.message || '取消失败')
    }
  } finally {
    finishAction()
  }
}

async function handleConfirmReceived(id) {
  if (actionLoadingId.value !== null) return
  try {
    await ElMessageBox.confirm('确认已收到货品？确认后无法撤销。', '确认收货', {
      confirmButtonText: '确认收货',
      cancelButtonText: '取消',
      type: 'warning'
    })
    startAction(id, 'receive')
    const res = await confirmReceived(id)
    ElMessage.success(res.message || '已确认收货')
    await loadData(false)
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(error.message || '操作失败')
    }
  } finally {
    finishAction()
  }
}

async function handleApplyRefund(item) {
  if (actionLoadingId.value !== null) return
  refundingOrder.value = item
  refundDialogVisible.value = true
}

async function submitRefund(payload) {
  if (!refundingOrder.value?.id || refundSubmitting.value) return
  refundSubmitting.value = true
  startAction(refundingOrder.value.id, 'refund')
  try {
    const res = await applyRefund(refundingOrder.value.id, payload)
    ElMessage.success(res.message || '退款申请已提交')
    refundDialogVisible.value = false
    await loadData(false)
  } catch (error) {
    ElMessage.error(error.message || '退款申请失败')
  } finally {
    refundSubmitting.value = false
    finishAction()
  }
}

async function handleEscalate(id) {
  if (actionLoadingId.value !== null) return
  try {
    await ElMessageBox.confirm('确认申请平台介入处理本次退款争议？', '申请平台介入', {
      confirmButtonText: '提交申请', cancelButtonText: '取消', type: 'warning'
    })
    startAction(id, 'escalate')
    const res = await escalateToArbitration(id)
    ElMessage.success(res.message || '已申请平台介入')
    await loadData(false)
  } catch (error) {
    if (error !== 'cancel') ElMessage.error(error.message || '申请失败')
  } finally {
    finishAction()
  }
}

onMounted(() => {
  // 首屏加载由 useTableQuery 自己的 onMounted 负责，这里只挂推送与倒计时
  unsubscribeOrderRefresh = subscribeOrderRefresh(() => loadData(false))
  countdownTimer = setInterval(calculateCountdowns, 1000)
})

onUnmounted(() => {
  if (unsubscribeOrderRefresh) unsubscribeOrderRefresh()
  if (countdownTimer) clearInterval(countdownTimer)
})
</script>

<style scoped lang="scss">
.order-list-page {
  padding-top: 32px;
  padding-bottom: 56px;
}

.page-title {
  margin-bottom: 16px;

  h1 {
    font-size: 24px;
    font-weight: 800;
    color: var(--gray-900);
  }
}

.loading-wrap {
  min-height: 240px;
}

.order-card {
  background: var(--surface-raised);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  margin-bottom: 14px;
  overflow: hidden;
  transition: box-shadow var(--duration-fast);

  &:hover {
    box-shadow: var(--shadow-2);
  }
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 20px;
  background: var(--surface-soft);
  border-bottom: 1px solid var(--border-default);
}

.head-left {
  display: flex;
  align-items: center;
  gap: 16px;
  min-width: 0;
  flex-wrap: wrap;
}

.status-tags {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
}

.source-tag {
  flex-shrink: 0;
}

.order-no {
  font-size: 13px;
  font-weight: 600;
  color: var(--gray-900);
  font-family: var(--font-mono);
}

.order-time {
  font-size: 12px;
  color: var(--text-secondary);
}

.card-body {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  padding: 16px 20px;
  cursor: pointer;
}

.merchant-name {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  font-weight: 700;
  color: var(--gray-900);
}

.delivery-info {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 6px;
  font-size: 12.5px;
  color: var(--text-secondary);
}

.body-right {
  text-align: right;
  flex-shrink: 0;
}

.amount {
  font-family: var(--font-display);
  font-size: 20px;
  font-weight: 800;
  color: var(--gray-900);
}

.countdown {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 4px;
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-brand);
  font-variant-numeric: tabular-nums;
}

.card-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  padding: 12px 20px;
  border-top: 1px dashed var(--gray-100);
}

.refund-tip {
  font-size: 12.5px;
  color: var(--text-brand);
}

.pagination-wrap {
  margin-top: 24px;
  display: flex;
  justify-content: center;
}

@media (max-width: 640px) {
  .order-list-page {
    padding-top: var(--space-6);
  }

  :deep(.el-tabs__nav-wrap) {
    overflow-x: auto;
  }

  .card-head,
  .card-body {
    align-items: flex-start;
    flex-direction: column;
  }

  .card-head,
  .card-body,
  .card-actions {
    padding-right: var(--space-4);
    padding-left: var(--space-4);
  }

  .head-left {
    gap: var(--space-2) var(--space-3);
  }

  .delivery-info {
    align-items: flex-start;
    line-height: 1.5;
  }

  .body-right {
    text-align: left;
  }

  .countdown {
    justify-content: flex-start;
  }

  .card-actions {
    justify-content: flex-start;
    flex-wrap: wrap;
  }

  .card-actions :deep(.el-button) {
    min-height: 44px;
    margin-left: 0;
  }

  .pagination-wrap {
    justify-content: flex-start;
    overflow-x: auto;
  }
}

.order-list-page :deep(.el-button),
.order-list-page :deep(.el-tabs__item) { min-height: 44px; }
.card-actions { flex-wrap: wrap; }
.card-actions .el-button { margin-left: 0; }
.body-left { min-width: 0; overflow-wrap: anywhere; }
.order-no, .amount { overflow-wrap: anywhere; font-variant-numeric: tabular-nums; }
.card-head { gap: 12px; }
.card-body:focus-visible { outline: 2px solid var(--text-brand); outline-offset: -3px; }
.order-list-page :deep(.el-empty__description p) { color: var(--text-secondary); }
.order-list-page :deep(.el-button--primary:not(.is-disabled)) { background: var(--action-primary-bg); border-color: var(--action-primary-bg); color: var(--action-primary-text); }
.pagination-wrap :deep(button), .pagination-wrap :deep(.el-pager li) { min-width: 44px; height: 44px; }
.order-list-page :deep(.el-button--danger:not(.is-disabled)) { color: var(--text-danger); }
.order-list-page :deep(.el-button--success:not(.is-disabled)) { color: var(--text-secondary); }
.order-list-page :deep(.el-tag) { --el-tag-text-color: var(--text-primary); }
.order-list-page :deep(.el-tabs__item.is-active), .order-list-page :deep(.el-tabs__item:hover) { color: var(--text-brand); }
</style>
