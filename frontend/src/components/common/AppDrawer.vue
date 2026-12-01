<template>
  <el-drawer
    v-model="visible"
    :title="title"
    :size="effectiveSize"
    :direction="direction"
    :destroy-on-close="destroyOnClose"
    :append-to-body="appendToBody"
    :show-close="false"
    :lock-scroll="false"
    class="app-drawer-wrapper"
    @open="$emit('open')"
    @opened="$emit('opened')"
    @close="$emit('close')"
    @closed="$emit('closed')"
  >
    <!-- 自定义抽屉头部 -->
    <template #header>
      <div class="app-drawer-header-wrap">
        <div class="app-drawer-header">
          <slot name="header">
            <div class="header-left">
              <div v-if="icon" class="header-icon-box">
                <el-icon><component :is="icon" /></el-icon>
              </div>
              <div class="header-text-group">
                <div class="header-title">
                  <slot name="title">{{ title }}</slot>
                </div>
                <div v-if="subtitle || $slots.subtitle" class="header-subtitle">
                  <slot name="subtitle">{{ subtitle }}</slot>
                </div>
              </div>
            </div>
          </slot>

          <div class="header-controls">
            <slot name="header-extra" />
            <button
              v-if="showClose"
              type="button"
              class="control-btn close-btn"
              title="关闭抽屉"
              aria-label="关闭抽屉"
              @click="visible = false"
            >
              <el-icon><Close /></el-icon>
            </button>
          </div>
        </div>

        <!-- 吸顶子头部区域（放置 Tab 导航栏与工具栏） -->
        <div v-if="$slots['sub-header']" class="app-drawer-sub-header">
          <slot name="sub-header" />
        </div>
      </div>
    </template>

    <!-- 抽屉主体 -->
    <div v-loading="loading" class="app-drawer-body">
      <slot />
    </div>

    <!-- 自定义抽屉底部 -->
    <template v-if="$slots.footer" #footer>
      <div class="app-drawer-footer">
        <slot name="footer" />
      </div>
    </template>
  </el-drawer>
</template>

<script setup>
import { computed } from 'vue'
import { Close } from '@element-plus/icons-vue'

const props = defineProps({
  modelValue: {
    type: Boolean,
    default: false
  },
  title: {
    type: String,
    default: ''
  },
  subtitle: {
    type: String,
    default: ''
  },
  icon: {
    type: [Object, Function, String],
    default: null
  },
  size: {
    type: String,
    default: '440px'
  },
  direction: {
    type: String,
    default: 'rtl'
  },
  loading: {
    type: Boolean,
    default: false
  },
  destroyOnClose: {
    type: Boolean,
    default: false
  },
  appendToBody: {
    type: Boolean,
    default: true
  },
  showClose: {
    type: Boolean,
    default: true
  }
})

const emit = defineEmits([
  'update:modelValue',
  'open',
  'opened',
  'close',
  'closed'
])

const visible = computed({
  get: () => props.modelValue,
  set: (val) => emit('update:modelValue', val)
})

const effectiveSize = computed(() => {
  return props.size
})
</script>

<style scoped lang="scss">
:deep(.el-drawer) {
  background: var(--surface, #ffffff);
  border-left: 1px solid var(--border-default, rgba(0, 0, 0, 0.08));
  box-shadow: -10px 0 40px rgba(0, 0, 0, 0.08);
  display: flex;
  flex-direction: column;
  max-width: 100vw;

  .el-drawer__header {
    padding: 0 !important;
    margin: 0 !important;
    margin-bottom: 0 !important;
    border-bottom: none !important;
  }

  .el-drawer__body {
    padding: 0 !important;
    flex: 1;
    overflow: hidden;
    display: flex;
    flex-direction: column;
  }

  .el-drawer__footer {
    padding: 0 !important;
    margin: 0 !important;
  }
}

.app-drawer-header-wrap {
  display: flex;
  flex-direction: column;
  background: var(--surface, #ffffff);
  border-bottom: 1px solid var(--border-subtle, rgba(0, 0, 0, 0.06));
}

.app-drawer-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14px 16px 8px;
}

.app-drawer-sub-header {
  padding: 0 16px 6px;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.header-icon-box {
  width: 36px;
  height: 36px;
  border-radius: var(--radius-md, 10px);
  background: var(--brand-50, #fff8f2);
  color: var(--brand-500, #ff6a00);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  flex-shrink: 0;
  border: 1px solid color-mix(in srgb, var(--brand-500) 15%, transparent);
}

.header-text-group {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.header-title {
  font-size: 16px;
  font-weight: 700;
  color: var(--gray-900, #1d2129);
  line-height: 1.3;
  letter-spacing: -0.01em;
}

.header-subtitle {
  font-size: 12px;
  color: var(--gray-500, #86909c);
  margin-top: 2px;
}

.header-controls {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.control-btn {
  width: 32px;
  height: 32px;
  border-radius: var(--radius-full, 999px);
  border: 1px solid transparent;
  background: transparent;
  color: var(--gray-500, #86909c);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  font-size: 15px;
  transition: all var(--duration-fast, 0.15s) ease;

  &:hover {
    background: var(--gray-100, #f2f3f5);
    color: var(--gray-800, #1d2129);
  }

  &.close-btn:hover {
    background: rgba(245, 63, 63, 0.08);
    color: var(--danger, #f53f3f);
  }
}

.app-drawer-body {
  flex: 1;
  overflow-y: auto;
  scrollbar-gutter: stable;
  padding: 4px 6px 16px;
  background: var(--surface, #ffffff);
  color: var(--text-primary, #1d2129);
}

.app-drawer-footer {
  padding: 10px 16px;
  background: var(--surface, #ffffff);
  border-top: 1px solid var(--border-subtle, rgba(0, 0, 0, 0.06));
}

@media (max-width: 768px) {
  :deep(.el-drawer) {
    width: 100vw !important;
  }

  .app-drawer-header {
    padding: 12px 14px 6px;
  }

  .app-drawer-sub-header {
    padding: 0 14px 6px;
  }

  .app-drawer-body {
    padding: 4px 4px 12px;
  }

  .app-drawer-footer {
    padding: 10px 16px;
  }
}
</style>
