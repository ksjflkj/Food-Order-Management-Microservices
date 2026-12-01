<template>
  <el-tag :type="meta.type" effect="light" round>
    {{ meta.label }}
  </el-tag>
</template>

<script setup>
import { computed } from 'vue'
import { getSeckillStatusMeta } from '@/utils/seckillStatus'

const props = defineProps({
  status: {
    type: String,
    default: ''
  }
})

const meta = computed(() => getSeckillStatusMeta(props.status))
</script>