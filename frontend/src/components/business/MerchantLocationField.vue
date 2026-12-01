<template>
  <div class="location-field">
    <div class="location-actions">
      <el-button :disabled="disabled" plain @click="visible = true">{{ current ? '重新选择地图位置' : '在地图上选点' }}</el-button>
      <el-button v-if="current" :disabled="disabled" text @click="$emit('update:modelValue', null)">清除位置</el-button>
    </div>
    <p v-if="current" class="location-hint">已设置：{{ current.longitude.toFixed(6) }}, {{ current.latitude.toFixed(6) }}（GCJ-02）</p>
    <p v-else class="location-hint">{{ addressChanged ? '详细地址已修改，请重新选点。' : '选填。设置后，顾客可查看位置并导航到店。' }}</p>
    <AmapLocationDialog v-model="visible" :location="current" :address="address" @select="select" />
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import AmapLocationDialog from '@/components/business/AmapLocationDialog.vue'
import { merchantLocation } from '@/utils/merchantLocation'

const props = defineProps({
  modelValue: { type: Object, default: null },
  address: { type: String, default: '' },
  disabled: Boolean
})
const emit = defineEmits(['update:modelValue'])
const visible = ref(false)
const addressChanged = ref(false)
const current = computed(() => merchantLocation(props.modelValue))
function select(location) {
  addressChanged.value = false
  emit('update:modelValue', location)
}
watch(() => props.address, (value, oldValue) => {
  if (value !== oldValue) visible.value = false
  if (value !== oldValue && current.value) {
    addressChanged.value = true
    emit('update:modelValue', null)
  }
})
</script>

<style scoped>
.location-field { width: 100%; }
.location-actions { display: flex; flex-wrap: wrap; gap: 8px; }
.location-hint { margin: 8px 0 0; color: var(--text-secondary); font-size: 12px; line-height: 1.6; }
</style>
