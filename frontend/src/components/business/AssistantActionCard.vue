<template>
  <section class="assistant-action" :class="`is-${statusTone}`" :aria-label="actionTitle">
    <header class="assistant-action-header">
      <div class="header-left">
        <span class="assistant-action-icon" aria-hidden="true">
          <el-icon>
            <Loading v-if="status === 'EXECUTING'" class="is-loading" />
            <CircleCheck v-else-if="status === 'SUCCEEDED'" />
            <Warning v-else-if="isProblemStatus" />
            <DocumentChecked v-else-if="['SUBMIT_REFUND_REQUEST', 'SUBMIT_AFTER_SALE_REQUEST'].includes(action.type)" />
            <ShoppingCart v-else />
          </el-icon>
        </span>
        <div class="assistant-action-heading">
          <strong>{{ actionTitle }}</strong>
        </div>
      </div>
      <span class="status-pill" :class="`tone-${statusTone}`">{{ statusLabel }}</span>
    </header>

    <AssistantOrderPreviewCard
      v-if="action.type === 'CREATE_ORDER'"
      :summary="action.summary || {}"
    />
    <AssistantRefundPreviewCard
      v-else-if="action.type === 'SUBMIT_REFUND_REQUEST'"
      :summary="action.summary || {}"
    />
    <AssistantAfterSalePreviewCard v-else-if="action.type === 'SUBMIT_AFTER_SALE_REQUEST'" :summary="action.summary || {}" />
    <div v-else class="cart-preview">
      <div class="cart-preview-main">
        <strong class="dish-title">{{ action.summary?.dishName || '购物车商品' }}</strong>
        <span v-if="action.summary?.selectedSpecs" class="dish-specs">{{ action.summary.selectedSpecs }}</span>
      </div>
      <span class="cart-preview-change">
        {{ quantityChangeLabel }}
      </span>
    </div>

    <p v-if="action.summary?.errorMessage" class="assistant-action-error" role="alert">
      {{ action.summary.errorMessage }}
    </p>

    <div class="assistant-action-buttons">
      <button
        v-if="canConfirm"
        class="assistant-action-button is-primary"
        type="button"
        :disabled="busy"
        @click="$emit('confirm', action)"
      >
        <el-icon v-if="busy"><Loading class="is-loading" /></el-icon>
        <el-icon v-else><CircleCheck /></el-icon>
        {{ busy ? '处理中' : confirmLabel }}
      </button>
      <button
        v-if="status === 'PENDING_CONFIRMATION'"
        class="assistant-action-button is-secondary"
        type="button"
        :disabled="busy"
        @click="$emit('cancel', action)"
      >
        取消
      </button>
      <button
        v-if="status === 'EXECUTING' || (['PENDING_CONFIRMATION', 'RETRYABLE'].includes(status) && !action.confirmationToken)"
        class="assistant-action-button is-secondary"
        type="button"
        :disabled="busy"
        @click="$emit('refresh', action)"
      >
        刷新状态
      </button>
      <button
        v-if="canRestartRefund"
        class="assistant-action-button is-secondary"
        type="button"
        :disabled="busy"
        @click="$emit('restart', action)"
      >
        重新查询资格
      </button>
      <button
        v-if="resultPath"
        class="assistant-action-button is-primary"
        type="button"
        @click="$emit('navigate', resultPath)"
      >
        {{ resultPathLabel }}
        <el-icon><ArrowRight /></el-icon>
      </button>
    </div>
  </section>
</template>

<script setup>
import { computed } from 'vue'
import { ArrowRight, CircleCheck, DocumentChecked, Loading, ShoppingCart, Warning } from '@element-plus/icons-vue'
import AssistantOrderPreviewCard from '@/components/business/AssistantOrderPreviewCard.vue'
import AssistantRefundPreviewCard from '@/components/business/AssistantRefundPreviewCard.vue'
import AssistantAfterSalePreviewCard from '@/components/business/AssistantAfterSalePreviewCard.vue'

const props = defineProps({
  action: {
    type: Object,
    required: true,
  },
  busy: {
    type: Boolean,
    default: false,
  },
})

defineEmits(['confirm', 'cancel', 'refresh', 'navigate', 'restart'])

const status = computed(() => props.action.status || 'PENDING_CONFIRMATION')
const canConfirm = computed(() => Boolean(props.action.confirmationToken) && ['PENDING_CONFIRMATION', 'RETRYABLE'].includes(status.value)
  && (props.action.type !== 'SUBMIT_AFTER_SALE_REQUEST' || Array.isArray(props.action.summary?.items)
    && (props.action.summary.items.length > 0 || Number(props.action.summary.goodsRefund) === 0
      && (Number(props.action.summary.packagingRefund) > 0 || Number(props.action.summary.deliveryRefund) > 0))
    && props.action.summary.items.every(item => item && item.orderItemId && Number.isInteger(item.quantity) && item.quantity > 0)))
const isProblemStatus = computed(() => ['FAILED', 'RETRYABLE', 'CANCELLED', 'EXPIRED'].includes(status.value))
const actionTitle = computed(() => ({
  CREATE_ORDER: '确认订单',
  ADD_TO_CART: '确认加入购物车',
  UPDATE_CART: '确认修改数量',
  REMOVE_CART: '确认移出购物车',
  SUBMIT_REFUND_REQUEST: '确认退款申请',
  SUBMIT_AFTER_SALE_REQUEST: '确认售后方案',
}[props.action.type] || '确认助手动作'))

const statusLabel = computed(() => ['SUBMIT_REFUND_REQUEST', 'SUBMIT_AFTER_SALE_REQUEST'].includes(props.action.type) && status.value === 'SUCCEEDED'
  ? '申请已提交'
  : ({
  PENDING_CONFIRMATION: '待确认',
  EXECUTING: '处理中',
  SUCCEEDED: '已完成',
  FAILED: '执行失败',
  RETRYABLE: '可重试',
  CANCELLED: '已取消',
  EXPIRED: '已过期',
}[status.value] || status.value))

const statusTone = computed(() => ({
  SUCCEEDED: 'success',
  FAILED: 'danger',
  RETRYABLE: 'warning',
  EXPIRED: 'warning',
  CANCELLED: 'muted',
  EXECUTING: 'info',
}[status.value] || 'pending'))

const confirmLabel = computed(() => status.value === 'RETRYABLE'
  ? '重试执行'
  : ({
      CREATE_ORDER: '确认下单',
      ADD_TO_CART: '确认加入',
      UPDATE_CART: '确认修改',
      REMOVE_CART: '确认移出',
      SUBMIT_REFUND_REQUEST: '提交申请',
      SUBMIT_AFTER_SALE_REQUEST: '提交售后申请',
    }[props.action.type] || '确认执行'))

const resultPath = computed(() => status.value === 'SUCCEEDED'
  ? props.action.summary?.orderPath || props.action.summary?.cartPath || null
  : null)

const resultPathLabel = computed(() => ['SUBMIT_REFUND_REQUEST', 'SUBMIT_AFTER_SALE_REQUEST'].includes(props.action.type)
  ? '查看退款进度'
  : props.action.type === 'CREATE_ORDER' ? '查看订单' : '查看购物车')

const canRestartRefund = computed(() => ['SUBMIT_REFUND_REQUEST', 'SUBMIT_AFTER_SALE_REQUEST'].includes(props.action.type)
  && ['FAILED', 'EXPIRED', 'CANCELLED'].includes(status.value))

const quantityChangeLabel = computed(() => {
  const expected = props.action.summary?.expectedQuantity
  const target = props.action.summary?.targetQuantity
  if (props.action.type === 'REMOVE_CART') return `数量 ${expected ?? '--'} → 0`
  return `数量 ${expected ?? '--'} → ${target ?? '--'}`
})
</script>

<style scoped lang="scss">
.assistant-action {
  display: flex;
  flex-direction: column;
  width: 100%;
  gap: 12px;
  padding: 14px 16px;
  background: var(--surface, #ffffff);
  border: 1px solid var(--border-default, #e5e6eb);
  border-radius: var(--radius-lg, 12px);
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.03);
  transition: border-color var(--duration-fast, 0.15s) ease, box-shadow var(--duration-fast, 0.15s) ease;

  &:hover {
    border-color: var(--border-strong, #c9cdd4);
    box-shadow: 0 4px 12px rgba(0, 0, 0, 0.06);
  }
}

.assistant-action-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.assistant-action-icon {
  display: grid;
  width: 28px;
  height: 28px;
  flex: 0 0 28px;
  place-items: center;
  color: var(--brand-600, #ff6a00);
  background: var(--brand-50, #fff8f2);
  border-radius: var(--radius-full, 999px);
  font-size: 14px;
}

.is-success .assistant-action-icon {
  color: var(--success, #00b42a);
  background: var(--status-success-soft, #e8ffea);
}

.is-danger .assistant-action-icon {
  color: var(--danger, #f53f3f);
  background: var(--status-danger-soft, #ffece8);
}

.is-warning .assistant-action-icon {
  color: var(--warning, #ff7d00);
  background: var(--status-warning-soft, #fff7e8);
}

.assistant-action-heading strong {
  color: var(--gray-900, #1d2129);
  font-size: 14px;
  font-weight: 700;
  line-height: 1.3;
}

.status-pill {
  padding: 2px 8px;
  border-radius: var(--radius-full, 999px);
  font-size: 11.5px;
  font-weight: 600;
  line-height: 16px;
  background: var(--surface-strong);
  color: var(--gray-700);

  &.tone-pending {
    background: var(--brand-50);
    color: var(--brand-500);
  }
  &.tone-success {
    background: var(--status-success-soft);
    color: var(--success);
  }
  &.tone-danger {
    background: var(--status-danger-soft);
    color: var(--danger);
  }
  &.tone-warning {
    background: var(--status-warning-soft);
    color: var(--warning);
  }
}

.cart-preview {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 12px;
  background: var(--surface-soft);
  border-radius: var(--radius-md, 8px);
}

.cart-preview-main {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.dish-title {
  color: var(--gray-900);
  font-size: 13.5px;
  font-weight: 600;
  overflow-wrap: anywhere;
}

.dish-specs {
  color: var(--gray-500);
  font-size: 12px;
}

.cart-preview-change {
  flex-shrink: 0;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--brand-500);
  font-family: var(--font-mono, monospace);
}

.assistant-action-error {
  margin: 0;
  padding: 8px 10px;
  color: var(--danger);
  background: var(--status-danger-soft);
  border-radius: var(--radius-sm, 6px);
  font-size: 12px;
  line-height: 1.5;
}

.assistant-action-buttons {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 2px;
}

.assistant-action-button {
  display: inline-flex;
  min-height: 44px;
  flex: 1;
  align-items: center;
  justify-content: center;
  gap: 5px;
  padding: 0 14px;
  border-radius: var(--radius-full, 999px);
  font: inherit;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  transition: all var(--duration-fast, 0.15s) ease;

  &.is-primary {
    color: var(--text-inverse);
    background: var(--brand-gradient);
    border: none;
    box-shadow: var(--shadow-brand);

    &:hover:not(:disabled) {
      opacity: 0.92;
      transform: translateY(-1px);
    }
  }

  &.is-secondary {
    color: var(--gray-700);
    background: var(--surface-strong);
    border: none;

    &:hover:not(:disabled) {
      background: var(--border-default);
      color: var(--gray-900);
    }
  }

  &:disabled {
    opacity: 0.5;
    cursor: not-allowed;
    transform: none !important;
  }
}

@media (prefers-reduced-motion: reduce) {
  .assistant-action,
  .assistant-action-button {
    transition: none;
  }
}
</style>
