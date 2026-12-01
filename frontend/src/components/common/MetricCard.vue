<template>
  <article
    class="metric-card"
    :class="[`metric-card--${variant}`, `metric-card--${tone}`, { 'metric-card--long-value': String(value).length > 10 }]"
    :aria-label="accessibleLabel"
  >
    <div v-if="variant === 'inverse' && decorationIcon" class="metric-card__decoration" aria-hidden="true">
      <el-icon><component :is="decorationIcon" /></el-icon>
    </div>

    <div v-if="variant !== 'inverse' && icon" class="metric-card__icon" aria-hidden="true">
      <el-icon><component :is="icon" /></el-icon>
    </div>

    <div class="metric-card__body">
      <div class="metric-card__label-row">
        <span class="metric-card__label">{{ label }}</span>
        <span v-if="badge" class="metric-card__badge">{{ badge }}</span>
      </div>

      <div class="metric-card__value-row">
        <span v-if="prefix" class="metric-card__prefix">{{ prefix }}</span>
        <span class="metric-card__value">{{ value }}</span>
        <span v-if="unit" class="metric-card__unit">{{ unit }}</span>
      </div>

      <div v-if="hint" class="metric-card__hint">
        <el-icon v-if="footerIcon"><component :is="footerIcon" /></el-icon>
        <span>{{ hint }}</span>
      </div>
      <div v-if="$slots.actions" class="metric-card__actions"><slot name="actions" /></div>
    </div>
  </article>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  label: {
    type: String,
    required: true
  },
  value: {
    type: [String, Number],
    required: true
  },
  prefix: {
    type: String,
    default: ''
  },
  unit: {
    type: String,
    default: ''
  },
  hint: {
    type: String,
    default: ''
  },
  badge: {
    type: String,
    default: ''
  },
  icon: {
    type: [String, Object, Function],
    default: null
  },
  decorationIcon: {
    type: [String, Object, Function],
    default: null
  },
  footerIcon: {
    type: [String, Object, Function],
    default: null
  },
  variant: {
    type: String,
    default: 'default',
    validator: value => ['default', 'inverse', 'urgent'].includes(value)
  },
  tone: {
    type: String,
    default: 'neutral',
    validator: value => ['neutral', 'brand', 'success', 'warning', 'danger', 'info'].includes(value)
  }
})

const accessibleLabel = computed(
  () => `${props.label}：${props.prefix}${props.value}${props.unit}`
)
</script>

<style scoped lang="scss">
.metric-card {
  position: relative;
  min-width: 0;
  min-height: 148px;
  display: flex;
  align-items: flex-start;
  gap: var(--space-4);
  padding: var(--space-5);
  overflow: hidden;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  background: var(--surface-raised);
  color: var(--text-primary);
  transition: border-color var(--duration-fast) var(--ease-out),
    background-color var(--duration-fast) var(--ease-out);
}

.metric-card__icon {
  width: 44px;
  height: 44px;
  flex: 0 0 44px;
  display: grid;
  place-items: center;
  border-radius: var(--radius-md);
  background: var(--surface-soft);
  color: var(--text-secondary);
  font-size: 22px;
}

.metric-card__body {
  min-width: 0;
  flex: 1;
}

.metric-card__label-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.metric-card__label {
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: 600;
}

.metric-card__badge {
  padding: 3px 8px;
  border-radius: var(--radius-full);
  background: var(--status-danger-soft);
  color: var(--text-danger);
  font-size: 11px;
  font-weight: 700;
  line-height: 1.2;
}

.metric-card__value-row {
  min-width: 0;
  display: flex;
  align-items: baseline;
  gap: var(--space-1);
  margin: var(--space-2) 0 6px;
  font-family: var(--font-display);
  font-variant-numeric: tabular-nums;
}

.metric-card__value {
  min-width: 0;
  color: var(--text-primary);
  font-size: 30px;
  font-weight: 700;
  line-height: 1.1;
  letter-spacing: 0;
  overflow-wrap: anywhere;
}

.metric-card__prefix {
  color: var(--text-secondary);
  font-size: 18px;
  font-weight: 600;
}

.metric-card__unit {
  color: var(--text-secondary);
  font-size: 14px;
  font-weight: 600;
}

.metric-card__hint {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--text-secondary);
  font-size: 12px;
  line-height: 1.5;
}

.metric-card__hint .el-icon { flex-shrink: 0; }
.metric-card__actions { margin-top: var(--space-2); }

.metric-card--brand .metric-card__icon {
  background: var(--brand-50);
  color: var(--brand-600);
}

.metric-card--success .metric-card__icon {
  background: var(--status-success-soft);
  color: var(--success);
}

.metric-card--warning .metric-card__icon {
  background: var(--status-warning-soft);
  color: var(--warning);
}

.metric-card--danger .metric-card__icon,
.metric-card--urgent .metric-card__icon {
  background: var(--status-danger-soft);
  color: var(--danger);
}

.metric-card--info .metric-card__icon {
  background: var(--status-info-soft);
  color: var(--info);
}

.metric-card--urgent {
  border-color: var(--status-danger-border);

  .metric-card__value {
    color: var(--text-danger);
  }
}

.metric-card--inverse {
  align-items: stretch;
  padding: 22px var(--space-6);
  border-color: var(--console-kpi-border);
  background: var(--console-kpi-bg);
  color: var(--text-inverse);

  .metric-card__label,
  .metric-card__prefix,
  .metric-card__unit {
    color: var(--console-kpi-muted);
  }

  .metric-card__value {
    color: var(--text-inverse);
    font-size: 44px;
  }

  .metric-card__hint {
    align-self: flex-start;
    width: fit-content;
    margin-top: var(--space-3);
    padding: 5px var(--space-3);
    border-radius: var(--radius-full);
    background: var(--console-kpi-soft);
    color: var(--text-inverse);
    font-weight: 600;
  }
}

.metric-card__decoration {
  position: absolute;
  right: -14px;
  bottom: -24px;
  color: var(--console-kpi-decor);
  font-size: 140px;
  line-height: 1;
  pointer-events: none;
  transform: rotate(-12deg);
}

.metric-card--inverse .metric-card__body {
  position: relative;
  z-index: 1;
}

.metric-card--long-value {
  flex-wrap: wrap;

  .metric-card__body { flex-basis: 100%; }
  .metric-card__value { font-size: clamp(22px, 3vw, 28px); }
}

@media (max-width: 520px) {
  .metric-card {
    min-height: 136px;
    padding: var(--space-4);
  }

  .metric-card--inverse:not(.metric-card--long-value) .metric-card__value {
    font-size: 38px;
  }
}
</style>
