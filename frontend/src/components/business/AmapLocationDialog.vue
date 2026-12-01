<template>
  <AppDialog
    :model-value="modelValue"
    :title="readOnly ? '店铺地图位置' : '设置店铺地图位置'"
    subtitle="高德地图 · GCJ-02 坐标"
    width="min(780px, calc(100vw - 24px))"
    :show-confirm="!readOnly"
    :confirm-disabled="!draft || loading || !!error || !configured"
    confirm-text="确认使用此位置"
    :cancel-text="readOnly ? '关闭' : '取消'"
    @update:model-value="$emit('update:modelValue', $event)"
    @confirm="confirm"
  >
    <p class="map-address">详细地址：{{ address || '请先填写店铺详细地址' }}</p>
    <p v-if="!configured" class="map-notice" role="status">暂未配置高德地图，仍可使用文字地址。</p>
    <div v-else-if="error" class="map-notice" role="alert">
      <p>{{ error }}</p>
      <el-button @click="retry">重新加载地图</el-button>
    </div>
    <template v-else>
      <p v-if="loading" role="status" class="map-notice">地图加载中…</p>
      <iframe
        v-if="modelValue"
        :key="attempt"
        ref="frame"
        class="map-frame"
        src="/amap/index.html"
        title="高德店铺位置地图"
        sandbox="allow-scripts"
        referrerpolicy="same-origin"
        @load="initializeFrame"
      />
      <p v-if="!readOnly" class="map-notice">搜索地址后选择候选地点，也可点击地图或拖动标记微调；确认后才会写入表单，不会覆盖门牌号。</p>
      <p v-if="draft" class="map-coordinates">经度 {{ draft.longitude.toFixed(6) }} / 纬度 {{ draft.latitude.toFixed(6) }}</p>
    </template>
  </AppDialog>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import AppDialog from '@/components/common/AppDialog.vue'
import { merchantLocation } from '@/utils/merchantLocation'

const props = defineProps({
  modelValue: Boolean,
  location: { type: Object, default: null },
  address: { type: String, default: '' },
  readOnly: Boolean
})
const emit = defineEmits(['update:modelValue', 'select'])
const key = String(import.meta.env.VITE_AMAP_KEY || '').trim()
const configured = /^[a-f\d]{32}$/i.test(key)
const frame = ref(null)
const draft = ref(null)
const loading = ref(false)
const error = ref('')
const attempt = ref(0)
let timer

function retry() {
  clearTimeout(timer)
  error.value = ''
  draft.value = merchantLocation(props.location)
  loading.value = configured
  attempt.value++
  if (configured) timer = setTimeout(() => {
    error.value = '地图暂时无法加载，请稍后重试；原有位置未被修改。'
    loading.value = false
  }, 20000)
}

function initializeFrame() {
  if (!props.modelValue || !configured || error.value) return
  // iframe 刻意没有 allow-same-origin，只传公开 Key 与本次位置，绝不传用户身份或安全密钥。
  frame.value?.contentWindow?.postMessage({
    type: 'foodorder-map:init', session: attempt.value, key,
    location: merchantLocation(props.location), address: props.address, readOnly: props.readOnly
  }, '*')
}

function receive(event) {
  if (!props.modelValue || error.value || event.origin !== 'null' || event.source !== frame.value?.contentWindow) return
  const data = event.data
  if (!data || data.session !== attempt.value) return
  if (data.type === 'foodorder-map:ready') {
    clearTimeout(timer)
    loading.value = false
  } else if (data.type === 'foodorder-map:error') {
    clearTimeout(timer)
    loading.value = false
    error.value = '地图暂时不可用，请检查地图配置或稍后重试；原有位置未被修改。'
  } else if (data.type === 'foodorder-map:selected' && !props.readOnly) {
    const location = merchantLocation(data.location)
    if (location) draft.value = location
  }
}

function confirm() {
  const location = merchantLocation(draft.value)
  if (!props.modelValue || !location || loading.value || error.value || !configured || props.readOnly) return
  emit('select', location)
  emit('update:modelValue', false)
}

watch(() => props.modelValue, visible => {
  if (visible) retry()
  else clearTimeout(timer)
}, { immediate: true })
onMounted(() => window.addEventListener('message', receive))
onBeforeUnmount(() => {
  clearTimeout(timer)
  window.removeEventListener('message', receive)
})
</script>

<style scoped>
.map-frame { box-sizing: border-box; width: 100%; height: 420px; border: 1px solid var(--border-default); border-radius: var(--radius-md); }
.map-address { margin: 0 0 12px; overflow-wrap: anywhere; color: var(--text-primary); }
.map-notice { color: var(--text-secondary); font-size: 13px; line-height: 1.7; margin: 10px 0; }
.map-coordinates { color: var(--text-primary); font-size: 13px; font-variant-numeric: tabular-nums; }
@media (max-width: 600px) { .map-frame { height: 360px; } }
</style>
