<template>
  <div class="order-detail-page portal-container">
    <div class="detail-heading"><h1>订单详情</h1><el-button text :icon="ArrowLeft" class="back-btn" @click="router.back()">返回</el-button></div>

    <AsyncState
      v-if="loading || loadError"
      :loading="loading"
      :error="loadError"
      title="订单详情加载失败"
      loading-text="订单详情加载中"
      :rows="5"
      @retry="loadData"
    />

    <template v-else-if="detail.id">
      <OrderFulfillmentPanel :order="detail" role="USER" @changed="loadData(false)" />
      <AfterSalePanel :order="detail" role="USER" :focus-after-sale-id="route.query.afterSaleId" @changed="loadData(false)" />
      <!-- 状态横幅（语义化 Token 适配深浅双主题） -->
      <div class="status-banner" :class="`status-${(detail.status || '').toLowerCase()}`">
        <div class="banner-left">
          <div class="status-title-row">
            <span class="status-icon-box">
              <el-icon v-if="detail.status === 'COMPLETED' || detail.status === 'RECEIVED'"><CircleCheck /></el-icon>
              <el-icon v-else-if="detail.status === 'PENDING_PAYMENT'"><Timer /></el-icon>
              <el-icon v-else-if="detail.status === 'CANCELLED'"><CircleClose /></el-icon>
              <el-icon v-else-if="detail.status === 'REFUNDED' || detail.status === 'REFUND_PENDING'"><WarningFilled /></el-icon>
              <el-icon v-else><ShoppingBag /></el-icon>
            </span>
            <h2>{{ formatStatus(detail.status) }}</h2>
            <el-tag
              v-if="detail.sourceType === 'SECKILL'"
              class="source-tag"
              type="danger"
              effect="light"
              size="small"
              round
            >
              秒杀订单
            </el-tag>
            <el-tag
              v-if="hasRefundState(detail.refundStatus)"
              :type="refundStatusTagType(detail.refundStatus)"
              effect="light"
              size="small"
              round
            >{{ formatRefundStatus(detail.refundStatus, detail.totalAmount) }}</el-tag>
          </div>
          <p class="status-desc">{{ statusDesc }}</p>
        </div>
        <div v-if="detail.canCancel || paymentPayable || detail.canApplyRefund || detail.canConfirmReceived || detail.canEscalate || detail.canReview" class="banner-right">
          <div class="countdown" v-if="detail.status === 'PENDING_PAYMENT' && countdown">
            <el-icon><Timer /></el-icon>支付剩余 {{ countdown }}
          </div>
          <div class="banner-actions">
            <el-button
              v-if="detail.canCancel"
              round
              :loading="actionLoadingType === 'cancel'"
              :disabled="Boolean(actionLoadingType)"
              @click="handleCancel"
            >{{ detail.status === 'PAID' ? '取消并退款' : '取消订单' }}</el-button>
            <el-button
              v-if="paymentPayable"
              type="primary"
              round
              class="pay-btn"
              :disabled="Boolean(actionLoadingType)"
              @click="payDialogVisible = true"
            >
              立即支付
            </el-button>
            <el-button
              v-if="detail.canApplyRefund"
              type="danger"
              plain
              round
              :loading="actionLoadingType === 'refund'"
              :disabled="Boolean(actionLoadingType)"
              @click="handleApplyRefund"
            >{{ detail.refundMode === 'AFTER_SALES' ? '申请售后' : '申请退款' }}</el-button>
            <el-button
              v-if="detail.canConfirmReceived && detail.fulfillmentVersion !== 1"
              type="primary"
              round
              class="receive-btn"
              :loading="actionLoadingType === 'receive'"
              :disabled="Boolean(actionLoadingType)"
              @click="handleConfirmReceived"
            >确认收货</el-button>
            <el-button
              v-if="detail.canEscalate"
              type="warning"
              plain
              round
              :loading="actionLoadingType === 'escalate'"
              :disabled="Boolean(actionLoadingType)"
              @click="handleEscalate"
            >申请平台介入</el-button>
            <el-button
              v-if="detail.canReview"
              type="primary"
              plain
              round
              @click="router.push(`/app/orders/${detail.id}/review`)"
            >晒单评价</el-button>
          </div>
        </div>
      </div>

      <!-- 退款信息 -->
      <div v-if="hasRefundState(detail.refundStatus) || detail.refundReason || detail.afterSalesDeadline" class="panel refund-panel">
        <h3>{{ detail.refundMode === 'AFTER_SALES' ? '售后信息' : '退款信息' }}</h3>
        <p v-if="hasRefundState(detail.refundStatus)">处理状态：{{ formatRefundStatus(detail.refundStatus, detail.totalAmount) }}，{{ refundStatusHint(detail.refundStatus, detail.totalAmount) }}</p>
        <p v-if="detail.refundReason">退款原因：{{ detail.refundReason }}</p>
        <p v-if="detail.refundTime">申请时间：{{ formatDateTime(detail.refundTime) }}</p>
        <p v-if="detail.afterSalesDeadline && detail.status === 'COMPLETED'">售后截止：{{ formatDateTime(detail.afterSalesDeadline) }}</p>
        <p v-if="detail.refundRejectReason" class="reject-reason">
          驳回原因：{{ detail.refundRejectReason }}
        </p>
      </div>

      <!-- 商品清单 -->
      <div class="panel">
        <div class="panel-head-bar">
          <h3>商品清单<span v-if="detail.merchantName" class="merchant-name">{{ detail.merchantName }}</span></h3>
          <MerchantContactDialog
            :merchant-id="detail.merchantId"
            :merchant-name="detail.merchantName"
            :phone="detail.merchantPhone || detail.phone"
            :order-id="detail.id"
          />
        </div>
        <div v-for="item in detail.items || []" :key="item.dishId" class="item-row">
          <div class="item-main">
            <span class="item-name">{{ item.dishName }}</span>
            <span v-if="item.dishTags" class="item-tags">{{ item.dishTags }}</span>
          </div>
          <span class="item-qty">× {{ item.quantity }}</span>
          <span class="item-amount">¥{{ item.amount }}</span>
        </div>

        <div class="amount-summary">
              <el-alert v-if="detail.pricingVersion === 2 && detail.pricingFinalized === false" title="订单未完成费用确认，不能支付" type="warning" :closable="false" />
              <OrderChargeSummary v-if="detail.charges" :charges="detail.charges" />
              <el-alert v-else-if="detail.pricingVersion === 2" title="订单费用明细暂不可用，请稍后重试" type="warning" :closable="false" />
              <template v-else>
          <div v-if="detail.originalAmount" class="summary-line">
            <span>商品原价</span><span>¥{{ detail.originalAmount }}</span>
          </div>
          <div v-if="detail.discountAmount" class="summary-line discount">
            <span>优惠减免</span><span>-¥{{ detail.discountAmount }}</span>
          </div>
          <div class="summary-line total">
            <span>实付金额</span><span class="total-amount">¥{{ detail.totalAmount }}</span>
          </div>
              </template>
        </div>
      </div>

      <!-- 配送信息 -->
      <div class="panel">
        <h3>配送信息</h3>
        <div class="info-grid">
          <div class="info-item"><span class="label">收货人</span>{{ detail.contactName }}</div>
          <div class="info-item"><span class="label">联系电话</span>{{ detail.contactPhone }}</div>
          <div class="info-item full"><span class="label">收货地址</span>{{ detail.deliveryAddress }}</div>
          <div v-if="detail.remark" class="info-item full"><span class="label">备注</span>{{ detail.remark }}</div>
        </div>
      </div>

      <!-- 订单信息 -->
      <div class="panel">
        <h3>订单信息</h3>
        <div class="info-grid">
          <div class="info-item"><span class="label">订单号</span><span class="mono">{{ detail.orderNo }}</span></div>
          <div class="info-item"><span class="label">下单时间</span>{{ formatDateTime(detail.createTime) }}</div>
        </div>
      </div>
    </template>

    <el-empty v-else description="订单不存在或已被删除" />

    <PayDialog v-model="payDialogVisible" :order="detail" @success="loadData" />
    <RefundApplyDialog
      v-model="refundDialogVisible"
      :order="detail"
      :submitting="actionLoadingType === 'refund'"
      @submit="submitRefund"
    />
  </div>
</template>

<script setup>
import MerchantContactDialog from '@/components/business/MerchantContactDialog.vue'
import OrderFulfillmentPanel from '@/components/business/OrderFulfillmentPanel.vue'
import AfterSalePanel from '@/components/business/AfterSalePanel.vue'
import { fulfillmentHint } from '@/utils/orderFulfillment'
import OrderChargeSummary from '@/components/business/OrderChargeSummary.vue'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, Timer, CircleCheck, CircleClose, WarningFilled, ShoppingBag } from '@element-plus/icons-vue'
import { applyRefund, cancelOrder, confirmReceived, escalateToArbitration, getOrderDetail } from '@/api/order'
import AsyncState from '@/components/common/AsyncState.vue'
import PayDialog from '@/components/business/PayDialog.vue'
import RefundApplyDialog from '@/components/business/RefundApplyDialog.vue'
import { getOrderPaymentState } from '@/utils/orderCountdown'
import { subscribeOrderRefresh } from '@/utils/orderNotificationRefresh'
import { formatStatus } from '@/utils/orderStatusDisplay'
import { formatRefundStatus, hasRefundState, refundStatusHint, refundStatusTagType } from '@/utils/refundStatusDisplay'

const route = useRoute()
const router = useRouter()

const loading = ref(true)
const loadError = ref('')
const detail = ref({})
const countdown = ref('')
const paymentPayable = ref(false)
const payDialogVisible = ref(false)
const refundDialogVisible = ref(false)
const actionLoadingType = ref('')
let countdownTimer = null
let unsubscribeOrderRefresh = null
let latestRequestId = 0

const statusDesc = computed(() => {
  if (hasRefundState(detail.value.refundStatus)) {
    return refundStatusHint(detail.value.refundStatus, detail.value.totalAmount)
  }
  const hint = fulfillmentHint(detail.value)
  if (hint) return hint
  if (detail.value.status === 'PENDING_PAYMENT' && detail.value.pricingVersion === 2) {
    if (detail.value.pricingFinalized === false) return '订单费用正在确认，请稍后刷新，确认完成后才可支付'
    if (!detail.value.charges) return '订单费用明细暂不可用，请稍后刷新再支付'
  }
  const map = {
    PENDING_PAYMENT: '请在支付截止时间前完成付款，超时订单将自动取消',
    PAID: '已成功付款，等待商家接单',
    ACCEPTED: '商家已接单，正在为你准备美食',
    READY_FOR_RECEIPT: '商家已完成出餐，请收到商品后确认收货',
    RECEIVED: '已确认收货，感谢你的耐心等待，欢迎晒单评价',
    REFUND_PENDING: '退款申请审核中，请等待商家处理',
    REFUND_REJECTED: '退款申请被驳回，如有异议可联系平台',
    REFUND_ARBITRATING: '订单已进入平台仲裁流程',
    ARBITRATION_REJECTED: '申诉已被驳回',
    REFUNDED: '退款已完成，款项将原路退回',
    COMPLETED: '订单已完成，期待再次光临',
    CANCELLED: '订单已取消'
  }
  return map[detail.value.status] || ''
})

const formatDateTime = (val) => {
  if (!val) return '-'
  return String(val).replace('T', ' ').slice(0, 19)
}

function tickCountdown() {
  if (detail.value.status === 'PENDING_PAYMENT') {
    const paymentState = getOrderPaymentState({ ...detail.value, now: Date.now() })
    countdown.value = paymentState.countdown
    paymentPayable.value = paymentState.payable
  } else {
    countdown.value = ''
    paymentPayable.value = false
  }
}

async function loadData(showLoading = true) {
  const requestId = ++latestRequestId
  const silent = showLoading === false
  if (!silent) loading.value = true
  loadError.value = ''
  try {
    const res = await getOrderDetail(route.params.id)
    if (requestId !== latestRequestId) return
    if (res.code !== 200) throw new Error(res.message || '加载订单失败')
    detail.value = res.data || {}
    tickCountdown()
  } catch (error) {
    if (requestId !== latestRequestId) return
    if (!silent || !detail.value.id) {
      loadError.value = error.message || '订单详情加载失败，请稍后重试'
    }
  } finally {
    if (requestId === latestRequestId) loading.value = false
  }
}

async function handleCancel() {
  if (actionLoadingType.value) return
  try {
    const paid = detail.value.status === 'PAID'
    await ElMessageBox.confirm(
      paid ? '取消后将立即发起原路退款，商家无法再接单。' : '确定要取消该订单吗？',
      paid ? '取消并退款' : '取消订单', {
      confirmButtonText: paid ? '确认取消并退款' : '取消订单',
      cancelButtonText: '再想想',
      type: 'warning'
    })
    actionLoadingType.value = 'cancel'
    const res = await cancelOrder(detail.value.id)
    ElMessage.success(res.message || '订单已取消')
    await loadData(false)
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(error.message || '取消失败')
    }
  } finally {
    actionLoadingType.value = ''
  }
}

async function handleConfirmReceived() {
  if (actionLoadingType.value) return
  try {
    await ElMessageBox.confirm('确认已收到货品？确认后无法撤销。', '确认收货', {
      confirmButtonText: '确认收货',
      cancelButtonText: '取消',
      type: 'warning'
    })
    actionLoadingType.value = 'receive'
    const res = await confirmReceived(detail.value.id)
    ElMessage.success(res.message || '已确认收货')
    await loadData(false)
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(error.message || '操作失败')
    }
  } finally {
    actionLoadingType.value = ''
  }
}

async function handleApplyRefund() {
  if (actionLoadingType.value) return
  refundDialogVisible.value = true
}

async function submitRefund(payload) {
  if (actionLoadingType.value) return
  try {
    actionLoadingType.value = 'refund'
    const res = await applyRefund(detail.value.id, payload)
    ElMessage.success(res.message || '退款申请已提交')
    refundDialogVisible.value = false
    await loadData(false)
  } catch (error) {
    ElMessage.error(error.message || '退款申请失败')
  } finally {
    actionLoadingType.value = ''
  }
}

async function handleEscalate() {
  if (actionLoadingType.value) return
  try {
    await ElMessageBox.confirm('确认申请平台介入处理本次退款争议？', '申请平台介入', {
      confirmButtonText: '提交申请', cancelButtonText: '取消', type: 'warning'
    })
    actionLoadingType.value = 'escalate'
    const res = await escalateToArbitration(detail.value.id)
    ElMessage.success(res.message || '已申请平台介入')
    await loadData(false)
  } catch (error) {
    if (error !== 'cancel') ElMessage.error(error.message || '申请失败')
  } finally {
    actionLoadingType.value = ''
  }
}

onMounted(() => {
  unsubscribeOrderRefresh = subscribeOrderRefresh(() => loadData(false), { orderId: route.params.id })
  loadData()
  countdownTimer = setInterval(tickCountdown, 1000)
})

// 从通知切换订单时，路由会复用详情组件，必须同步切换订阅与数据。
watch(() => route.params.id, () => {
  if (unsubscribeOrderRefresh) unsubscribeOrderRefresh()
  detail.value = {}
  unsubscribeOrderRefresh = subscribeOrderRefresh(() => loadData(false), { orderId: route.params.id })
  loadData()
})

onUnmounted(() => {
  latestRequestId++
  if (unsubscribeOrderRefresh) unsubscribeOrderRefresh()
  if (countdownTimer) clearInterval(countdownTimer)
})
</script>

<style scoped lang="scss">
.order-detail-page {
  padding-top: 24px;
  padding-bottom: 56px;
  max-width: 860px;
}

.back-btn {
  margin-bottom: 14px;
  font-size: 13px;
  color: var(--gray-600, var(--text-secondary));

  &:hover {
    color: var(--text-brand);
  }
}

.loading-wrap {
  min-height: 240px;
}

/* ---------- 极简状态横幅（全语义化 Token 适配深浅模式） ---------- */
.status-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg, 14px);
  padding: 22px 26px;
  margin-bottom: 16px;
  box-shadow: var(--shadow-1);
  transition: background-color var(--duration-fast), border-color var(--duration-fast);

  &.status-pending_payment {
    background: var(--status-warning-soft);
    border-color: color-mix(in srgb, var(--warning) 35%, var(--border-default));
    .status-icon-box {
      color: var(--text-brand);
      background: var(--surface-strong);
    }
  }

  &.status-paid,
  &.status-accepted,
  &.status-ready_for_receipt {
    background: var(--status-info-soft);
    border-color: color-mix(in srgb, var(--info) 35%, var(--border-default));
    .status-icon-box {
      color: var(--info);
      background: var(--surface-strong);
    }
  }

  &.status-completed,
  &.status-received {
    background: var(--status-success-soft);
    border-color: color-mix(in srgb, var(--success) 35%, var(--border-default));
    .status-icon-box {
      color: var(--text-secondary);
      background: var(--surface-strong);
    }
  }

  &.status-cancelled,
  &.status-refunded {
    background: var(--surface-soft);
    border-color: var(--border-default);
    .status-icon-box {
      color: var(--text-secondary);
      background: var(--surface-strong);
    }
  }
}

.banner-left {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.status-title-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;

  h2 {
    font-size: 18px;
    font-weight: 800;
    color: var(--gray-900);
    margin: 0;
  }
}

.status-icon-box {
  display: grid;
  width: 32px;
  height: 32px;
  place-items: center;
  border-radius: var(--radius-full, 999px);
  font-size: 17px;
  color: var(--text-secondary);
  background: var(--surface-strong);
  flex-shrink: 0;
}

.status-desc {
  margin-top: 4px;
  font-size: 13px;
  color: var(--text-secondary);
  line-height: 1.5;
}

.source-tag {
  flex-shrink: 0;
}

.banner-right {
  text-align: right;
  flex-shrink: 0;
}

.countdown {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 5px;
  font-size: 13.5px;
  font-weight: 700;
  color: var(--text-brand);
  font-family: var(--font-mono, monospace);
  font-variant-numeric: tabular-nums;
  margin-bottom: 8px;
}

.banner-actions {
  display: flex;
  align-items: center;
  gap: 8px;

  .el-button {
    min-height: 44px;
    padding: 0 16px;
    font-size: 13px;
    font-weight: 500;
  }

  .pay-btn,
  .receive-btn {
    background: var(--action-primary-bg);
    border: none;
    font-weight: 600;
    color: var(--action-primary-text);
    box-shadow: var(--shadow-brand);

    &:hover {
      opacity: 0.92;
      transform: translateY(-1px);
    }
  }
}

.panel {
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg, 14px);
  padding: 20px 24px;
  margin-bottom: 14px;
  box-shadow: var(--shadow-1);

  h3 {
    font-size: 15px;
    font-weight: 700;
    color: var(--gray-900);
    margin-bottom: 14px;
  }
}

.panel-head-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;

  h3 {
    margin-bottom: 0;
  }
}

.merchant-name {
  margin-left: 12px;
  font-size: 13px;
  font-weight: 500;
  color: var(--text-secondary);
}

.refund-panel {
  border-color: color-mix(in srgb, var(--warning) 30%, var(--border-default));
  background: var(--status-warning-soft);

  h3 {
    color: var(--text-brand);
  }

  p {
    font-size: 13px;
    color: var(--gray-700);
    line-height: 1.9;
  }

  .reject-reason {
    color: var(--text-danger);
  }
}

.item-row {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 10px 0;
  border-bottom: 1px solid var(--border-subtle);
  font-size: 14px;

  &:last-of-type {
    border-bottom: none;
  }
}

.item-main {
  flex: 1;
  min-width: 0;
}

.item-name {
  font-weight: 600;
  color: var(--gray-900);
}

.item-tags {
  margin-left: 8px;
  font-size: 12px;
  color: var(--text-secondary);
}

.item-qty {
  color: var(--text-secondary);
  font-size: 13px;
}

.item-amount {
  width: 90px;
  text-align: right;
  font-weight: 700;
  color: var(--gray-900);
}

.amount-summary {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--border-subtle);
}

.summary-line {
  display: flex;
  justify-content: flex-end;
  gap: 24px;
  font-size: 13px;
  color: var(--text-secondary);
  padding: 3px 0;

  &.discount {
    color: var(--text-secondary);
  }

  &.total {
    font-size: 14px;
    color: var(--gray-900);
    align-items: baseline;
  }
}

.total-amount {
  font-family: var(--font-display, inherit);
  font-size: 22px;
  font-weight: 800;
  color: var(--text-brand);
}

.info-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px 24px;

  @media (max-width: 600px) {
    grid-template-columns: 1fr;
  }
}

.info-item {
  font-size: 13.5px;
  color: var(--gray-900);

  &.full {
    grid-column: 1 / -1;
  }

  .label {
    display: inline-block;
    width: 70px;
    color: var(--text-secondary);
  }

  .mono {
    font-family: var(--font-mono, monospace);
  }
}

@media (max-width: 640px) {
  .order-detail-page {
    padding-top: var(--space-4);
  }

  .status-banner {
    align-items: stretch;
    flex-direction: column;
    padding: var(--space-5);
  }

  .banner-right {
    text-align: left;
  }

  .countdown {
    justify-content: flex-start;
  }

  .banner-actions,
  .banner-right {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-2);
  }

  .panel {
    padding: var(--space-4);
  }

  .item-row {
    gap: var(--space-3);
  }

  .item-tags {
    display: block;
    margin-top: 3px;
    margin-left: 0;
  }

  .item-amount {
    width: auto;
    min-width: 72px;
  }

  .summary-line {
    justify-content: space-between;
    gap: var(--space-4);
  }
}

.detail-heading { display: flex; align-items: center; justify-content: space-between; gap: 16px; margin-bottom: 16px; }
.detail-heading h1 { font-size: 28px; color: var(--text-primary); }
.detail-heading .back-btn { min-height: 44px; margin-bottom: 0; }
.banner-left, .banner-right { min-width: 0; }
.banner-actions { flex-wrap: wrap; }
.banner-actions .el-button { margin-left: 0; }
.item-main, .item-amount, .info-item, .refund-panel p { overflow-wrap: anywhere; }
.item-qty, .item-amount { flex-shrink: 0; font-variant-numeric: tabular-nums; }
.panel-head-bar { gap: 12px; flex-wrap: wrap; }
.panel-head-bar :deep(button) { min-height: 44px; }
.order-detail-page :deep(.el-empty__description p) { color: var(--text-secondary); }
.summary-line span { min-width: 0; overflow-wrap: anywhere; }
.order-detail-page :deep(.el-button--danger:not(.is-disabled)) { color: var(--text-danger); }
.order-detail-page :deep(.el-tag) { --el-tag-text-color: var(--text-primary); }
</style>
