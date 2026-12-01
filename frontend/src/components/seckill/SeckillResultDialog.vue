<template>
  <AppDialog
    :model-value="modelValue"
    :title="resultMeta.title"
    :subtitle="resultMeta.subtitle"
    :icon="resultIcon"
    width="440px"
    :show-close="!['QUEUING', 'RELEASING'].includes(status)"
    :show-footer="false"
    @update:model-value="(val) => { if (!val) handleClose() }"
    @close="handleClose"
  >
    <div class="seckill-result-content">
      <div class="result-reference">
        <p v-if="state?.seckillNo">秒杀单号：<span class="ref-val">{{ state.seckillNo }}</span></p>
        <p v-if="hasOrder && state?.orderNo">订单号：<span class="ref-val">{{ state.orderNo }}</span></p>
        <p v-if="hasOrder" class="payment-countdown">
          支付剩余时间：{{ paymentState.countdown || '--:--' }}
        </p>
      </div>

      <div class="dialog-actions">
        <el-button v-if="status === 'TIMEOUT'" type="primary" class="action-pill-btn" @click="emit('retry')">
          继续查询
        </el-button>
        <el-button v-if="hasOrder" type="primary" class="action-pill-btn is-primary" :disabled="!canPay" @click="handlePay">
          立即支付
        </el-button>
        <el-button v-if="hasOrder" class="action-pill-btn" @click="handleViewOrder">
          查看订单
        </el-button>
        <el-button v-if="!['QUEUING', 'RELEASING'].includes(status)" class="action-pill-btn" @click="handleClose">
          关闭
        </el-button>
      </div>
    </div>
  </AppDialog>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import AppDialog from '@/components/common/AppDialog.vue'
import {
  Check,
  CircleCheck,
  CircleClose,
  Clock,
  Loading,
  Timer,
  Warning
} from '@element-plus/icons-vue'
import { getOrderPaymentState } from '@/utils/orderCountdown'

const props = defineProps({
  modelValue: {
    type: Boolean,
    default: false
  },
  state: {
    type: Object,
    default: () => ({})
  }
})

const emit = defineEmits(['close', 'retry', 'pay', 'view-order'])
const status = computed(() => props.state?.status || 'QUEUING')
const now = ref(Date.now())
const hasOrder = computed(() => status.value === 'SUCCESS' && Boolean(props.state?.orderId))
const paymentState = computed(() => getOrderPaymentState({
  orderNo: props.state?.orderNo,
  expireTime: props.state?.expireTime,
  now: now.value
}))
const canPay = computed(() => hasOrder.value && paymentState.value.payable)
let countdownTimer = null

const resultIcon = computed(() => {
  if (status.value === 'SUCCESS' || status.value === 'CANCELLED') return CircleCheck
  if (status.value === 'FAILED') return CircleClose
  if (status.value === 'TIMEOUT') return Warning
  return Timer
})

const resultMeta = computed(() => {
  const map = {
    QUEUING: {
      title: '正在排队',
      subtitle: props.state?.message || '系统正在确认库存，请稍候。'
    },
    SUCCESS: {
      title: '秒杀成功',
      subtitle: props.state?.message || '订单已创建，请在有效期内完成支付。'
    },
    RELEASING: {
      title: '正在释放库存',
      subtitle: props.state?.message || '订单已取消，正在恢复秒杀库存与参与资格。'
    },
    CANCELLED: {
      title: '已放弃抢购',
      subtitle: props.state?.message || '库存资格已释放。'
    },
    FAILED: {
      title: '秒杀失败',
      subtitle: props.state?.message || '本次秒杀未成功，可以关注后续活动。'
    },
    TIMEOUT: {
      title: '查询暂时超时',
      subtitle: props.state?.message || '排队结果还没有返回，可继续查询。'
    }
  }
  return map[status.value] || map.QUEUING
})

const handleClose = () => {
  emit('close')
}

const stopCountdownTimer = () => {
  if (countdownTimer !== null) {
    window.clearInterval(countdownTimer)
    countdownTimer = null
  }
}

const syncCountdownTimer = () => {
  stopCountdownTimer()
  now.value = Date.now()
  if (!props.modelValue || !hasOrder.value) return
  countdownTimer = window.setInterval(() => {
    now.value = Date.now()
  }, 1000)
}

const handlePay = () => {
  now.value = Date.now()
  if (!canPay.value) return
  emit('pay', props.state.orderId)
}

const handleViewOrder = () => {
  if (!hasOrder.value) return
  emit('view-order', props.state.orderId)
}

watch(
  [
    () => props.modelValue,
    () => props.state?.status,
    () => props.state?.orderId,
    () => props.state?.expireTime
  ],
  syncCountdownTimer,
  { immediate: true }
)

onBeforeUnmount(stopCountdownTimer)
</script>

<style scoped lang="scss">
.seckill-result-content {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 8px 0;
}

.result-reference {
  margin: 0 0 20px;
  color: var(--gray-600, #4e5969);
  font-size: 13.5px;
  word-break: break-all;
  width: 100%;
  background: var(--surface-soft, #f7f8fa);
  border-radius: var(--radius-md, 12px);
  padding: 12px 16px;

  p {
    margin: 4px 0 0;
    &:first-child {
      margin-top: 0;
    }
  }

  .ref-val {
    font-weight: 600;
    color: var(--gray-900, #1d2129);
  }
}

.payment-countdown {
  color: var(--warning, #ff7d00);
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  margin-top: 6px !important;
}

.dialog-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 12px;
  width: 100%;
}

.action-pill-btn {
  min-height: 40px;
  border-radius: var(--radius-full, 999px);
  padding: 0 20px;
  font-weight: 600;
  margin: 0 !important;

  &.is-primary {
    background: var(--brand-gradient, linear-gradient(135deg, #ff6a00 0%, #ffb300 100%));
    border: none;
  }
}

@media (max-width: 540px) {
  .dialog-actions {
    flex-direction: column;

    .action-pill-btn {
      width: 100%;
    }
  }
}
</style>
