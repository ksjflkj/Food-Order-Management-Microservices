<template>
  <article class="seckill-activity-card">
    <div class="activity-cover">
      <img
        v-if="activity.dishImage"
        :src="activity.dishImage"
        :alt="activity.dishName || '秒杀菜品'"
        loading="lazy"
      >
      <div v-else class="activity-placeholder">
        <el-icon><Food /></el-icon>
        <span>限时秒杀</span>
      </div>
      <SeckillStatusTag class="status-tag" :status="effectiveStatus" />
    </div>

    <div class="activity-body">
      <div class="activity-heading">
        <h3>{{ activity.dishName || '秒杀菜品' }}</h3>
        <span class="merchant-name">
          <el-icon><Shop /></el-icon>
          {{ activity.merchantName || '平台商家' }}
        </span>
      </div>

      <div class="price-row">
        <strong class="seckill-price">
          <span class="price-symbol">￥</span>{{ formatPrice(activity.seckillPrice) }}
        </strong>
        <del>￥{{ formatPrice(activity.originalPrice) }}</del>
      </div>

      <div class="stock-row">
        <div class="stock-track" aria-hidden="true">
          <div
            class="stock-fill"
            :style="{
              width: `${Math.max(0, Math.min(100, Math.round((Number(activity.availableStock ?? 0) / Math.max(Number(activity.totalStock ?? activity.availableStock ?? 0), 1)) * 100)))}%`
            }"
          />
        </div>
        <span class="stock-text">剩余 {{ activity.availableStock ?? 0 }} 份</span>
      </div>

      <div class="countdown-pill">
        <el-icon><Timer /></el-icon>
        <span class="countdown-label">{{ countdownLabel }}</span>
        <span class="countdown-digits">{{ countdown.text }}</span>
      </div>

      <el-button
        class="purchase-button"
        type="primary"
        :loading="busy"
        :disabled="disabled"
        aria-label="抢购秒杀菜品"
        @click="handlePurchase"
      >
        {{ buttonLabel }}
      </el-button>
    </div>
  </article>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { getCountdown, getEffectiveSeckillStatus } from '@/utils/seckillStatus'
import SeckillStatusTag from './SeckillStatusTag.vue'

const props = defineProps({
  activity: {
    type: Object,
    required: true
  },
  busy: {
    type: Boolean,
    default: false
  },
  purchaseDisabled: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['purchase'])
const now = ref(Date.now())
let timer = null
const effectiveStatus = computed(() => getEffectiveSeckillStatus(props.activity, now.value))

const buttonLabel = computed(() => {
  if (props.busy) return '排队中'
  if (effectiveStatus.value === 'RUNNING' && Number(props.activity.availableStock) <= 0) return '已售罄'
  if (effectiveStatus.value === 'RUNNING' && props.purchaseDisabled) return '请选择地址'
  if (effectiveStatus.value === 'RUNNING') return '立即抢购'
  if (effectiveStatus.value === 'READY') return '即将开始'
  return '活动已结束'
})

const disabled = computed(() => props.busy
  || effectiveStatus.value !== 'RUNNING'
  || Number(props.activity.availableStock) <= 0
  || props.purchaseDisabled)

const countdownTarget = computed(() => {
  if (effectiveStatus.value === 'READY') return props.activity.startTime
  return props.activity.endTime
})

const countdownLabel = computed(() => (effectiveStatus.value === 'READY' ? '距开始' : '距结束'))
const countdown = computed(() => getCountdown(countdownTarget.value, now.value))

const formatPrice = value => Number(value || 0).toFixed(2)

const handlePurchase = () => {
  if (!disabled.value) {
    emit('purchase', props.activity)
  }
}

onMounted(() => {
  timer = window.setInterval(() => {
    now.value = Date.now()
  }, 1000)
})

onBeforeUnmount(() => {
  if (timer) {
    window.clearInterval(timer)
  }
})
</script>

<style scoped>
.seckill-activity-card {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  background: var(--surface);
  transition: border-color var(--duration-base) var(--ease-out),
    transform var(--duration-base) var(--ease-out);
}

.seckill-activity-card:hover {
  border-color: var(--border-strong);
  transform: translateY(-2px);
}

.activity-cover {
  position: relative;
  height: 170px;
  overflow: hidden;
  background: var(--surface-soft);
}

.activity-cover img {
  width: 100%;
  height: 100%;
  display: block;
  object-fit: cover;
}

.activity-placeholder {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: var(--text-secondary);
  font-size: 15px;
  font-weight: 800;
  letter-spacing: 0;
}

.activity-placeholder .el-icon {
  font-size: 34px;
}

.status-tag {
  position: absolute;
  top: 12px;
  right: 12px;
}

.activity-body {
  display: flex;
  flex-direction: column;
  flex: 1;
  padding: 16px;
}

.activity-heading {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.activity-heading h3 {
  margin: 0;
  color: var(--gray-900);
  font-size: 16px;
  font-weight: 700;
  line-height: 1.35;
}

.merchant-name {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--text-secondary);
  font-size: 12.5px;
  white-space: nowrap;
}

.price-row {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin-bottom: 12px;
}

.seckill-price {
  color: var(--text-danger);
  font-family: var(--font-display);
  font-variant-numeric: tabular-nums;
  font-size: 26px;
  font-weight: 700;
  line-height: 1;
}

.price-symbol {
  font-size: 15px;
  font-weight: 700;
}

.price-row del {
  color: var(--text-secondary);
  font-family: var(--font-display);
  font-variant-numeric: tabular-nums;
  font-size: 13px;
}

.stock-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}

.stock-track {
  flex: 1;
  height: 6px;
  border-radius: var(--radius-full);
  background: var(--gray-100);
  overflow: hidden;
}

.stock-fill {
  height: 100%;
  border-radius: var(--radius-full);
  background: var(--brand-500);
  transition: width var(--duration-slow) var(--ease-out);
}

.stock-text {
  flex-shrink: 0;
  color: var(--text-secondary);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.countdown-pill {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 14px;
  padding: 7px 12px;
  border-radius: var(--radius-full);
  background: var(--surface-inverse);
  color: var(--text-inverse);
  font-size: 12.5px;
}

.countdown-label {
  color: var(--console-kpi-muted);
  font-weight: 600;
}

.countdown-digits {
  margin-left: auto;
  font-family: var(--font-display);
  font-variant-numeric: tabular-nums;
  font-size: 14px;
  font-weight: 700;
  letter-spacing: 0;
}

.purchase-button {
  width: 100%;
  min-height: 44px;
  margin-top: auto;
  border: none;
  border-radius: var(--radius-md);
  font-size: 15px;
  font-weight: 700;
}

.purchase-button:not(.is-disabled) {
  background: var(--brand-500);
}

.purchase-button:not(.is-disabled):hover {
  background: var(--brand-600);
}

.purchase-button.is-disabled,
.purchase-button.is-disabled:hover {
  background: var(--surface-strong);
  color: var(--text-secondary);
  box-shadow: none;
}

@media (max-width: 640px) {
  .activity-cover {
    height: 150px;
  }

  .activity-heading {
    flex-direction: column;
    align-items: flex-start;
    gap: 4px;
  }

  .seckill-activity-card:hover {
    transform: none;
  }
}
</style>
