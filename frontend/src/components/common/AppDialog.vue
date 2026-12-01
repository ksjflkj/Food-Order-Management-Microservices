<template>
  <el-dialog
    v-model="visible"
    :title="title"
    :width="effectiveWidth"
    :fullscreen="isFullscreen"
    :destroy-on-close="destroyOnClose"
    :close-on-click-modal="closeOnClickModal && !closeDisabled"
    :close-on-press-escape="!closeDisabled"
    :append-to-body="appendToBody"
    :top="isFullscreen ? '0' : top"
    :show-close="false"
    :lock-scroll="false"
    class="app-dialog-wrapper"
    :class="{ 'is-fullscreen': isFullscreen }"
    @open="$emit('open')"
    @opened="$emit('opened')"
    @close="handleDialogClose"
    @closed="$emit('closed')"
  >
    <!-- 自定义精致头部 -->
    <template #header>
      <div class="app-dialog-header">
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
          <button
            v-if="showFullscreen"
            type="button"
            class="control-btn"
            :title="isFullscreen ? '还原窗口' : '全屏显示'"
            :aria-label="isFullscreen ? '还原窗口' : '全屏显示'"
            @click="toggleFullscreen"
          >
            <el-icon><FullScreen /></el-icon>
          </button>
          <button
            type="button"
            class="control-btn close-btn"
            :disabled="closeDisabled"
            title="关闭 (Esc)"
            aria-label="关闭弹窗"
            @click="handleCancel"
          >
            <el-icon :size="16"><Close /></el-icon>
          </button>
        </div>
      </div>
    </template>

    <!-- 弹窗主体 (支持最大高度、平滑滚动与加载态) -->
    <div
      v-loading="loading"
      class="app-dialog-body"
      :class="{ 'is-scrollable': scrollable }"
      :style="bodyStyle"
    >
      <slot />
    </div>

    <!-- 自定义/内置底部 -->
    <template v-if="showFooter" #footer>
      <slot name="footer">
        <div class="app-dialog-footer">
          <div class="footer-extra">
            <slot name="footer-extra" />
          </div>
          <div class="footer-actions">
            <el-button v-if="showCancel" class="cancel-btn" :disabled="closeDisabled" @click="handleCancel">
              {{ cancelText }}
            </el-button>
            <el-button
              v-if="showConfirm"
              type="primary"
              class="confirm-btn"
              :loading="confirmLoading"
              :disabled="confirmDisabled"
              @click="handleConfirm"
            >
              {{ confirmText }}
            </el-button>
          </div>
        </div>
      </slot>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { Close, FullScreen } from '@element-plus/icons-vue'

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
  width: {
    type: String,
    default: '600px'
  },
  fullscreen: {
    type: Boolean,
    default: false
  },
  showFullscreen: {
    type: Boolean,
    default: false
  },
  loading: {
    type: Boolean,
    default: false
  },
  confirmLoading: {
    type: Boolean,
    default: false
  },
  confirmText: {
    type: String,
    default: '确定'
  },
  cancelText: {
    type: String,
    default: '取消'
  },
  showFooter: {
    type: Boolean,
    default: true
  },
  showCancel: {
    type: Boolean,
    default: true
  },
  showConfirm: {
    type: Boolean,
    default: true
  },
  confirmDisabled: {
    type: Boolean,
    default: false
  },
  closeDisabled: {
    type: Boolean,
    default: false
  },
  destroyOnClose: {
    type: Boolean,
    default: true
  },
  closeOnClickModal: {
    type: Boolean,
    default: false
  },
  appendToBody: {
    type: Boolean,
    default: true
  },
  top: {
    type: String,
    default: '8vh'
  },
  maxBodyHeight: {
    type: String,
    default: '62vh'
  },
  scrollable: {
    type: Boolean,
    default: true
  }
})

const emit = defineEmits([
  'update:modelValue',
  'confirm',
  'cancel',
  'open',
  'opened',
  'close',
  'closed'
])

const isFullscreen = ref(props.fullscreen)

watch(
  () => props.fullscreen,
  (val) => {
    isFullscreen.value = val
  }
)

const visible = computed({
  get: () => props.modelValue,
  set: (val) => {
    if (!val && props.closeDisabled) return
    emit('update:modelValue', val)
  }
})

const effectiveWidth = computed(() => {
  if (isFullscreen.value) return '100vw'
  return props.width
})

const bodyStyle = computed(() => {
  if (isFullscreen.value) {
    return {
      maxHeight: 'calc(100vh - 140px)',
      minHeight: 'calc(100vh - 140px)'
    }
  }
  if (!props.scrollable) return {}
  return {
    maxHeight: `min(${props.maxBodyHeight}, max(96px, calc(100dvh - 240px)))`
  }
})

const toggleFullscreen = () => {
  isFullscreen.value = !isFullscreen.value
}

const handleConfirm = () => {
  emit('confirm')
}

const handleCancel = () => {
  if (props.closeDisabled) return
  visible.value = false
  emit('cancel')
}

const handleDialogClose = () => {
  emit('close')
}
</script>

<style lang="scss">
.el-dialog.app-dialog-wrapper {
  border-radius: var(--radius-xl, 16px);
  overflow: hidden;
  background: var(--surface, #ffffff);
  border: 1px solid var(--border-default, #e5e6eb);
  box-shadow: 0 20px 48px rgba(0, 0, 0, 0.14);
  padding: 0;
  display: flex;
  flex-direction: column;
  max-width: 94vw;

  &.is-fullscreen {
    border-radius: 0;
    max-width: 100vw;
    border: none;
    box-shadow: none;
  }

  .el-dialog__header {
    padding: 0;
    margin: 0;
  }

  .el-dialog__body {
    padding: 0;
  }

  .el-dialog__footer {
    padding: 0;
    margin: 0;
  }
}

</style>

<style scoped lang="scss">
.app-dialog-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 18px 24px;
  background: var(--surface, #ffffff);
  border-bottom: 1px solid var(--border-subtle, #f2f3f5);
}

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.header-icon-box {
  width: 38px;
  height: 38px;
  border-radius: var(--radius-md, 10px);
  background: var(--brand-50, #fff8f2);
  color: var(--brand-500, #ff6a00);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 19px;
  flex-shrink: 0;
  border: 1px solid color-mix(in srgb, var(--brand-500) 15%, transparent);
}

.header-text-group {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.header-title {
  overflow-wrap: anywhere;
  font-size: 16px;
  font-weight: 700;
  color: var(--gray-900, #1d2129);
  line-height: 1.3;
  letter-spacing: -0.01em;
}

.header-subtitle {
  overflow-wrap: anywhere;
  font-size: 12px;
  color: var(--text-secondary);
  margin-top: 3px;
}

.header-controls {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.control-btn {
  width: 44px;
  height: 44px;
  border-radius: var(--radius-full, 999px);
  border: 1px solid var(--border-default, #e5e6eb);
  background: var(--surface-soft, #f7f8fa);
  color: var(--gray-700, #4e5969);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  font-size: 15px;
  transition: background-color var(--duration-fast), border-color var(--duration-fast), color var(--duration-fast);

  &:hover {
    background: var(--gray-200, #e5e6eb);
    color: var(--gray-900, #1d2129);
  }

  &.close-btn {
    width: 44px;
    height: 44px;
    background: var(--gray-100, #f2f3f5);
    border: 1px solid var(--border-default, #e5e6eb);
    color: var(--gray-700, #4e5969);
    font-weight: 700;
    box-shadow: 0 1px 3px rgba(0, 0, 0, 0.05);

    &:hover {
      background: rgba(245, 63, 63, 0.12);
      color: var(--danger, #f53f3f);
      border-color: rgba(245, 63, 63, 0.28);
      transform: scale(1.06);
      box-shadow: 0 2px 6px rgba(245, 63, 63, 0.18);
    }

    &:active {
      transform: scale(0.96);
    }
  }
}

.app-dialog-body {
  padding: 24px;
  color: var(--text-primary, #1d2129);
  background: var(--surface, #ffffff);

  &.is-scrollable {
    overflow-y: auto;
    scrollbar-gutter: stable;
  }
}

.app-dialog-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 24px;
  background: var(--surface, #ffffff);
  border-top: 1px solid var(--border-subtle, #f2f3f5);
}

.footer-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-left: auto;
}

.cancel-btn,
.confirm-btn {
  min-width: 88px;
  min-height: 44px;
  font-weight: 600;
  border-radius: var(--radius-full, 999px);
}

.confirm-btn {
  background: var(--action-primary-bg);
  color: var(--action-primary-text);
  border: none;

  &:hover {
    opacity: 0.92;
    transform: translateY(-0.5px);
  }

  &.is-disabled {
    background: var(--surface-strong);
    color: var(--text-secondary);
    border: 1px solid var(--border-default);
    transform: none;
    cursor: not-allowed;
  }
}

@media (max-width: 768px) {
  .app-dialog-header {
    padding: 16px;
  }

  .app-dialog-body {
    padding: 16px;
  }

  .app-dialog-footer {
    padding: 12px 16px;
  }
}
</style>
