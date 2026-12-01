<template>
  <div class="refund-preview">
    <div class="refund-preview-head">
      <div>
        <span class="refund-preview-label">退款申请预览</span>
        <strong>{{ summary.merchantName || '订单商家' }}</strong>
      </div>
      <strong class="refund-preview-total">{{ formatMoney(summary.orderAmount) }}</strong>
    </div>

    <dl class="refund-preview-details">
      <div>
        <dt>订单</dt>
        <dd>{{ summary.orderNo || `#${summary.orderId || '--'}` }}</dd>
      </div>
      <div>
        <dt>申请类型</dt>
        <dd>{{ refundModeLabel }}</dd>
      </div>
      <div>
        <dt>申请原因</dt>
        <dd>{{ summary.reason || summary.reasonLabel || '待确认' }}</dd>
      </div>
      <div v-if="summary.applicationDeadline">
        <dt>申请截止</dt>
        <dd><time :datetime="summary.applicationDeadline">{{ formatDateTime(summary.applicationDeadline) }}</time></dd>
      </div>
      <div>
        <dt>预览有效期</dt>
        <dd><time :datetime="summary.expiresAt">{{ formatDateTime(summary.expiresAt) }}</time></dd>
      </div>
    </dl>

    <p class="refund-preview-notice">
      提交后由商家审核，不代表退款成功或资金已到账。
    </p>
  </div>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  summary: {
    type: Object,
    required: true,
  },
})

const refundModeLabel = computed(() => ({
  REFUND: '退款申请',
  AFTER_SALES: '售后申请',
  AUTO_CANCEL: '取消订单',
}[props.summary.refundMode] || '退款申请'))

function formatMoney(value) {
  const amount = Number(value)
  return Number.isFinite(amount) ? `¥${amount.toFixed(2)}` : '¥--'
}

function formatDateTime(value) {
  if (!value) return '待确认'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '待确认'
  return new Intl.DateTimeFormat('zh-CN', {
    month: 'numeric',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).format(date)
}
</script>

<style scoped>
.refund-preview {
  display: grid;
  gap: 10px;
}

.refund-preview-head,
.refund-preview-details > div {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.refund-preview-head > div {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 2px;
}

.refund-preview-label,
.refund-preview-details dt {
  color: var(--text-tertiary);
  font-size: 12px;
  line-height: 1.4;
}

.refund-preview-head strong {
  color: var(--text-primary);
  font-size: 13px;
  line-height: 1.4;
  overflow-wrap: anywhere;
}

.refund-preview-total {
  flex: 0 0 auto;
  color: var(--brand-600) !important;
  font-size: 17px !important;
  font-variant-numeric: tabular-nums;
}

.refund-preview-details {
  display: grid;
  gap: 6px;
  margin: 0;
  padding: 8px 0;
  border-top: 1px solid var(--border-subtle);
  border-bottom: 1px solid var(--border-subtle);
}

.refund-preview-details dd {
  max-width: 70%;
  margin: 0;
  color: var(--text-secondary);
  font-size: 12px;
  line-height: 1.5;
  text-align: right;
  overflow-wrap: anywhere;
}

.refund-preview-notice {
  margin: 0;
  padding: 8px;
  color: var(--text-secondary);
  background: var(--status-warning-soft);
  border-radius: 6px;
  font-size: 12px;
  line-height: 1.5;
}
</style>
