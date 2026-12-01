<template>
  <div class="order-preview">
    <div class="order-preview-head">
      <div>
        <span class="order-preview-label">订单预览</span>
        <strong>{{ summary.merchantName || '当前商家' }}</strong>
      </div>
      <strong class="order-preview-total">{{ formatMoney(summary.payableAmount) }}</strong>
    </div>

    <div class="order-preview-items">
      <div v-for="item in visibleItems" :key="item.cartItemId || `${item.dishId}-${item.skuId}`" class="order-preview-item">
        <span class="order-preview-item-main">
          <strong>{{ item.dishName }}</strong>
          <small v-if="item.selectedSpecs">{{ item.selectedSpecs }}</small>
        </span>
        <span class="order-preview-quantity">×{{ item.quantity }}</span>
        <span class="order-preview-amount">{{ formatMoney(item.amount) }}</span>
      </div>
      <div v-if="remainingItemCount > 0" class="order-preview-more">
        另有 {{ remainingItemCount }} 项
      </div>
    </div>

    <OrderChargeSummary v-if="summary.charges" :charges="summary.charges" />
    <dl class="order-preview-details">
      <div>
        <dt>配送</dt>
        <dd>{{ summary.deliveryAreaSummary || (summary.addressId ? '配送地址已确认（详细地址省略）' : '地址待确认') }}</dd>
      </div>
      <div>
        <dt>联系人</dt>
        <dd>{{ contactSummary }}</dd>
      </div>
      <div v-if="!summary.charges">
        <dt>商品金额</dt>
        <dd>{{ formatMoney(summary.originalAmount) }}</dd>
      </div>
      <div v-if="!summary.charges && Number(summary.activityDiscount || 0) > 0">
        <dt>活动优惠</dt>
        <dd class="order-preview-discount">-{{ formatMoney(summary.activityDiscount) }}</dd>
      </div>
      <div v-if="!summary.charges && summary.couponId != null">
        <dt>优惠券 #{{ summary.couponId }}</dt>
        <dd class="order-preview-discount">-{{ formatMoney(summary.couponDiscount) }}</dd>
      </div>
      <div v-if="!summary.charges && Number(summary.discountAmount || 0) > 0">
        <dt>优惠合计</dt>
        <dd class="order-preview-discount">-{{ formatMoney(summary.discountAmount) }}</dd>
      </div>
      <div>
        <dt>预览有效期</dt>
        <dd><time :datetime="summary.expiresAt">{{ formatExpiry(summary.expiresAt) }}</time></dd>
      </div>
    </dl>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import OrderChargeSummary from '@/components/business/OrderChargeSummary.vue'

const props = defineProps({
  summary: {
    type: Object,
    required: true,
  },
})

const visibleItems = computed(() => Array.isArray(props.summary.items)
  ? props.summary.items.slice(0, 5)
  : [])
const remainingItemCount = computed(() => Math.max(
  0,
  (Array.isArray(props.summary.items) ? props.summary.items.length : 0) - visibleItems.value.length,
))
const contactSummary = computed(() => [
  props.summary.maskedContactName,
  props.summary.maskedContactPhone,
].filter(Boolean).join(' '))

function formatMoney(value) {
  const amount = Number(value)
  return Number.isFinite(amount) ? `¥${amount.toFixed(2)}` : '¥--'
}

function formatExpiry(value) {
  if (!value) return '待确认'
  const expiresAt = new Date(value)
  if (Number.isNaN(expiresAt.getTime())) return '待确认'
  return new Intl.DateTimeFormat('zh-CN', {
    month: 'numeric',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).format(expiresAt)
}
</script>

<style scoped>
.order-preview {
  display: grid;
  gap: 10px;
}

.order-preview-head,
.order-preview-item,
.order-preview-details > div {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.order-preview-head > div,
.order-preview-item-main {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 2px;
}

.order-preview-label,
.order-preview-item small,
.order-preview-more,
.order-preview-details dt {
  color: var(--text-tertiary);
  font-size: 12px;
  line-height: 1.4;
}

.order-preview-head strong,
.order-preview-item strong {
  color: var(--text-primary);
  font-size: 13px;
  line-height: 1.4;
  overflow-wrap: anywhere;
}

.order-preview-total {
  flex: 0 0 auto;
  color: var(--brand-600) !important;
  font-size: 17px !important;
  font-variant-numeric: tabular-nums;
}

.order-preview-items {
  display: grid;
  gap: 6px;
  padding: 8px 0;
  border-top: 1px solid var(--border-subtle);
  border-bottom: 1px solid var(--border-subtle);
}

.order-preview-quantity,
.order-preview-amount,
.order-preview-details dd {
  margin: 0;
  color: var(--text-secondary);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.order-preview-quantity {
  flex: 0 0 28px;
  text-align: center;
}

.order-preview-amount {
  flex: 0 0 58px;
  text-align: right;
}

.order-preview-details {
  display: grid;
  gap: 5px;
  margin: 0;
}

.order-preview-details dd {
  max-width: 72%;
  text-align: right;
  overflow-wrap: anywhere;
}

.order-preview-discount {
  color: var(--success) !important;
}
</style>
