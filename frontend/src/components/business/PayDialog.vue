<template>
  <AppDialog
    :model-value="modelValue"
    title="订单结算支付"
    :subtitle="order?.orderNo ? `订单号: ${order.orderNo}` : '请确认支付渠道并完成付款'"
    :icon="Wallet"
    width="480px"
    :confirm-loading="paying"
    :close-disabled="busy"
    :confirm-disabled="abandoning || walletLoading || !order || !orderPayable || (channel === 'BALANCE' && !hasEnoughBalance)"
    confirm-text="确认支付"
    cancel-text="稍后支付"
    @update:model-value="handleVisibilityChange"
    @confirm="handlePay"
    @cancel="closeDialog"
  >
    <div v-if="order" class="pay-summary">
      <div class="pay-amount">
        <span class="label">待支付金额</span>
        <span class="amount" :class="{ 'is-long': String(order.totalAmount ?? 0).length > 10 }">¥{{ Number(order.totalAmount ?? 0).toFixed(2) }}</span>
      </div>
      <div class="order-meta">
        <span v-if="order.orderNo" class="order-no">{{ order.orderNo }}</span>
        <span v-if="paymentState.countdown && orderPayable" class="expiry-countdown">
          支付剩余 {{ paymentState.countdown }}
        </span>
      </div>
    </div>

    <el-radio-group
      v-model="channel"
      class="channel-list"
      aria-label="支付渠道"
      :disabled="paying || !orderPayable"
    >
      <el-radio
        value="BALANCE"
        border
        class="channel-radio"
        :disabled="paying || walletLoading || !hasEnoughBalance"
      >
        <div class="channel-row">
          <span class="channel-icon icon-wallet">
            <el-icon :size="18"><Wallet /></el-icon>
          </span>
          <div>
            <div class="channel-title">余额支付</div>
            <div class="channel-desc" v-loading="walletLoading">
              当前余额 ¥{{ walletBalance.toFixed(2) }}
              <span v-if="!walletLoading && !hasEnoughBalance" class="insufficient">余额不足</span>
            </div>
          </div>
        </div>
      </el-radio>
    </el-radio-group>

    <div v-if="walletError" class="pay-tip" role="alert">
      <span>{{ walletError }}</span>
      <el-button link type="primary" :disabled="paying" @click="goWallet">去充值</el-button>
    </div>
    <div v-else-if="!walletLoading && !hasEnoughBalance" class="pay-tip">
      <span>钱包余额不足，可先充值后再使用余额支付。</span>
      <el-button link type="primary" :disabled="paying" @click="goWallet">去充值</el-button>
    </div>
    <div v-if="order && !orderPayable" class="pay-tip expired-tip" role="alert">
      订单支付时间已截止，请返回订单页面刷新状态。
    </div>

    <template v-if="canAbandon" #footer-extra>
      <el-button
        type="danger"
        plain
        :loading="abandoning"
        :disabled="paying"
        @click="handleAbandon"
      >
        放弃抢购
      </el-button>
    </template>
  </AppDialog>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AppDialog from '@/components/common/AppDialog.vue'
import { Wallet } from '@element-plus/icons-vue'
import { payOrder } from '@/api/order'
import { getWalletAccount } from '@/api/wallet'
import { getOrderPaymentState } from '@/utils/orderCountdown'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  order: { type: Object, default: null },
  abandonable: { type: Boolean, default: false },
  abandoning: { type: Boolean, default: false }
})

const emit = defineEmits(['update:modelValue', 'success', 'abandon'])
const router = useRouter()

const channel = ref('BALANCE')
const paying = ref(false)
const walletLoading = ref(false)
const walletError = ref('')
const walletAccount = ref({ balance: 0 })
const now = ref(Date.now())
let walletRequestId = 0
let expiryTimer = null

const walletBalance = computed(() => Number(walletAccount.value.balance || 0))
const hasEnoughBalance = computed(
  () => walletBalance.value >= Number(props.order?.totalAmount ?? 0)
)
const paymentState = computed(() => getOrderPaymentState({ ...props.order, now: now.value }))
const orderPayable = computed(() => (
  props.order?.status === 'PENDING_PAYMENT' && paymentState.value.payable
))
const canAbandon = computed(() => (
  props.abandonable
  && props.order?.sourceType === 'SECKILL'
  && props.order?.status === 'PENDING_PAYMENT'
))
const busy = computed(() => paying.value || props.abandoning)

async function loadWallet(requestId) {
  walletLoading.value = true
  walletError.value = ''
  try {
    const res = await getWalletAccount()
    if (requestId !== walletRequestId) return
    walletAccount.value = res.data || { balance: 0 }
  } catch (error) {
    if (requestId !== walletRequestId) return
    walletAccount.value = { balance: 0 }
    walletError.value = error.message || '钱包余额加载失败，请稍后重试'
  } finally {
    if (requestId === walletRequestId) walletLoading.value = false
  }
}

watch(
  () => [props.modelValue, props.order?.id],
  async ([visible, orderId]) => {
    const requestId = ++walletRequestId
    if (!visible || !orderId) {
      walletLoading.value = false
      return
    }
    if (busy.value) return
    channel.value = 'BALANCE'
    await loadWallet(requestId)
  },
  { immediate: true }
)

function stopExpiryTimer() {
  if (expiryTimer !== null) {
    window.clearInterval(expiryTimer)
    expiryTimer = null
  }
}

function syncExpiryTimer() {
  stopExpiryTimer()
  now.value = Date.now()
  if (!props.modelValue || props.order?.status !== 'PENDING_PAYMENT') return
  expiryTimer = window.setInterval(() => {
    now.value = Date.now()
  }, 1000)
}

watch(
  [
    () => props.modelValue,
    () => props.order?.id,
    () => props.order?.status,
    () => props.order?.expireTime
  ],
  syncExpiryTimer,
  { immediate: true }
)

function closeDialog() {
  if (busy.value) return false
  emit('update:modelValue', false)
  return true
}

function handleVisibilityChange(visible) {
  if (!visible && busy.value) return
  emit('update:modelValue', visible)
}

function handleBeforeClose(done) {
  if (busy.value) return
  done()
}

function handleAbandon() {
  if (!canAbandon.value || busy.value) return
  emit('abandon', props.order)
}

function goWallet() {
  if (!closeDialog()) return
  router.push('/app/wallet')
}

async function handlePay() {
  if (paying.value) return
  now.value = Date.now()
  const submittedOrder = props.order ? { ...props.order } : null
  const submittedChannel = channel.value
  if (!submittedOrder?.id) return

  const submittedPaymentState = getOrderPaymentState({ ...submittedOrder, now: now.value })
  if (submittedOrder.status !== 'PENDING_PAYMENT' || !submittedPaymentState.payable) {
    ElMessage.warning('订单支付时间已截止，请刷新订单状态')
    return
  }
  if (submittedChannel === 'BALANCE'
      && walletBalance.value < Number(submittedOrder.totalAmount || 0)) {
    ElMessage.warning('钱包余额不足，请先充值')
    return
  }

  paying.value = true
  try {
    const res = await payOrder(submittedOrder.id, submittedChannel)
    ElMessage.success(res.message || '余额支付成功')
    emit('success', { order: submittedOrder, response: res })
    emit('update:modelValue', false)
  } catch (error) {
    ElMessage.error(error.message || '支付渠道通讯失败')
  } finally {
    paying.value = false
  }
}

onBeforeUnmount(stopExpiryTimer)
</script>

<style scoped lang="scss">
.pay-summary {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  margin-bottom: 22px;
  padding: 16px 18px;
  border: 1px solid color-mix(in srgb, var(--brand-500) 22%, transparent);
  border-radius: var(--radius-md);
  background: color-mix(in srgb, var(--brand-500) 7%, var(--surface));
}

.pay-amount {
  min-width: 0;
  overflow-wrap: anywhere;
  display: flex;
  flex-direction: column;
  gap: 4px;

  .label {
    font-size: 13px;
    color: var(--text-secondary);
  }

  .amount {
    font-family: var(--font-display);
    font-size: 32px;
    font-weight: 800;
    color: var(--text-brand);
    font-variant-numeric: tabular-nums;

    &.is-long { font-size: clamp(22px, 3vw, 28px); }
  }
}

.order-meta {
  max-width: 100%;
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 6px;
  text-align: right;
}

.order-no {
  color: var(--text-secondary);
  font-family: var(--font-mono);
  font-size: 12px;
  overflow-wrap: anywhere;
}

.expiry-countdown {
  color: var(--text-brand);
  font-size: 12px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.channel-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  width: 100%;
}

.channel-radio {
  width: 100%;
  height: auto;
  padding: 12px 16px;
  margin-right: 0 !important;
  border-radius: var(--radius-md);

  :deep(.el-radio__label) {
    width: 100%;
  }
}

.channel-radio.is-checked {
  border-color: var(--text-brand);
  background: color-mix(in srgb, var(--brand-500) 7%, var(--surface));
}

.channel-row {
  display: flex;
  align-items: center;
  gap: 12px;
}

.channel-icon {
  flex-shrink: 0;
  width: 38px;
  height: 38px;
  border-radius: var(--radius-sm);
  display: grid;
  place-items: center;
  color: var(--text-inverse);
}

.icon-wallet {
  background: linear-gradient(135deg, #00b42a, #23c343);
}

.channel-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--gray-900);
}

.channel-desc {
  font-size: 12px;
  color: var(--text-secondary);
  margin-top: 2px;
}

.insufficient {
  color: var(--text-danger);
  margin-left: 6px;
}

.pay-tip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 14px;
  padding: 10px 12px;
  border: 1px solid color-mix(in srgb, var(--warning) 30%, transparent);
  border-radius: var(--radius-sm);
  background: color-mix(in srgb, var(--warning) 9%, var(--surface));
  color: var(--gray-700);
  font-size: 13px;
  line-height: 1.5;
}

.expired-tip {
  border-color: color-mix(in srgb, var(--danger) 28%, transparent);
  background: color-mix(in srgb, var(--danger) 8%, var(--surface));
  color: var(--text-danger);
}

.dialog-footer {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;

  &.has-abandon {
    justify-content: space-between;
  }

  :deep(.el-button) {
    min-height: 44px;
  }
}

.footer-main-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
}

@media (max-width: 480px) {
  .pay-summary {
    align-items: flex-start;
    flex-direction: column;
  }

  .order-meta {
    max-width: none;
    align-items: flex-start;
    text-align: left;
  }

  .channel-radio {
    min-height: 64px;
  }

  .dialog-footer,
  .footer-main-actions {
    align-items: stretch;
    flex-direction: column;
    width: 100%;
  }

  .dialog-footer :deep(.el-button),
  .footer-main-actions :deep(.el-button) {
    width: 100%;
    margin-left: 0;
  }
}
</style>
