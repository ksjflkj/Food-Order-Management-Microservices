<template>
  <div class="merchant-location-view">
    <template v-if="location">
      <el-button size="small" plain @click="visible = true">查看地图位置</el-button>
      <a :href="navigation" target="_blank" rel="noopener noreferrer">高德导航到店 ↗</a>
      <AmapLocationDialog v-model="visible" :location="location" :address="merchant.address" read-only />
    </template>
    <span v-else class="location-missing">商家暂未设置地图位置</span>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import AmapLocationDialog from '@/components/business/AmapLocationDialog.vue'
import { amapNavigationUrl, merchantLocation } from '@/utils/merchantLocation'
const props = defineProps({ merchant: { type: Object, required: true } })
const visible = ref(false)
const location = computed(() => merchantLocation(props.merchant))
const navigation = computed(() => amapNavigationUrl(location.value, props.merchant.shopName))
watch(() => props.merchant.id, () => { visible.value = false })
</script>

<style scoped>
.merchant-location-view { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; margin-top: 10px; }
a { color: var(--brand-600); font-size: 13px; }
.location-missing { color: var(--text-secondary); font-size: 12px; }
</style>
