<template>
  <div
    v-if="loading"
    class="async-state async-state--loading"
    role="status"
    aria-live="polite"
    aria-busy="true"
  >
    <el-skeleton animated :rows="rows" />
    <span class="visually-hidden">{{ loadingText }}</span>
  </div>

  <div v-else-if="error" class="async-state async-state--error" role="alert">
    <el-icon class="async-state__icon"><WarningFilled /></el-icon>
    <div class="async-state__content">
      <h3>{{ title }}</h3>
      <p>{{ error }}</p>
    </div>
    <el-button plain :icon="RefreshRight" class="async-state__retry" @click="$emit('retry')">
      重新加载
    </el-button>
  </div>
</template>

<script setup>
import { RefreshRight, WarningFilled } from '@element-plus/icons-vue'

defineProps({
  loading: {
    type: Boolean,
    default: false,
  },
  error: {
    type: String,
    default: '',
  },
  title: {
    type: String,
    default: '内容加载失败',
  },
  loadingText: {
    type: String,
    default: '内容加载中',
  },
  rows: {
    type: Number,
    default: 3,
  },
})

defineEmits(['retry'])
</script>

<style scoped>
.async-state {
  min-height: 168px;
  border-radius: var(--radius-md);
}

.async-state--loading {
  padding: var(--space-6);
  background: var(--surface-raised);
  border: 1px solid var(--border-default);
}

.async-state--error {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--space-4);
  padding: var(--space-6);
  color: var(--text-secondary);
  background: var(--status-danger-soft);
  border: 1px solid var(--status-danger-border);
}

.async-state__icon {
  flex: 0 0 auto;
  font-size: 24px;
  color: var(--danger);
}

.async-state__content {
  min-width: 0;
  max-width: 560px;
}

.async-state__content h3,
.async-state__content p {
  margin: 0;
}

.async-state__content h3 {
  font-size: 15px;
  color: var(--text-primary);
}

.async-state__content p {
  margin-top: var(--space-1);
  font-size: 13px;
  line-height: 1.6;
}

.async-state__retry {
  flex: 0 0 auto;
  min-height: 44px;
}

@media (max-width: 540px) {
  .async-state--error {
    align-items: flex-start;
    flex-direction: column;
  }

  .async-state__retry {
    width: 100%;
  }
}
</style>
