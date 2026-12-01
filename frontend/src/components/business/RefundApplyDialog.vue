<template>
  <AppDialog
    :model-value="modelValue"
    :title="isAfterSales ? '申请售后' : '申请退款'"
    :subtitle="isAfterSales ? '订单已送达，提交问题说明由商家跟进售后' : '订单尚未配送，申请退款退还实付金额'"
    :icon="Warning"
    width="520px"
    :confirm-loading="submitting"
    :confirm-disabled="!canSubmit"
    confirm-text="提交申请"
    @update:model-value="emit('update:modelValue', $event)"
    @confirm="handleSubmit"
    @closed="resetForm"
  >
    <el-form label-position="top" @submit.prevent>
      <el-form-item label="申请原因" required>
        <el-radio-group v-model="selectedReason" class="reason-options" aria-label="申请原因">
          <el-radio v-for="option in options" :key="option.value" :value="option.value" border>
            {{ option.label }}
          </el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item :label="selectedReason === 'OTHER' ? '补充说明' : '问题说明'" :required="selectedReason === 'OTHER'">
        <el-input
          v-model="details"
          type="textarea"
          :rows="4"
          maxlength="120"
          show-word-limit
          :placeholder="selectedReason === 'OTHER' ? '请说明具体原因' : '可补充问题细节，便于商家处理'"
          aria-label="申请补充说明"
        />
      </el-form-item>
    </el-form>
  </AppDialog>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import AppDialog from '@/components/common/AppDialog.vue'
import { Warning } from '@element-plus/icons-vue'
import { AFTER_SALES_REASON_OPTIONS, REFUND_REASON_OPTIONS } from '@/utils/refundReasonOptions'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  order: { type: Object, default: () => ({}) },
  submitting: { type: Boolean, default: false }
})

const emit = defineEmits(['update:modelValue', 'submit'])
const selectedReason = ref('')
const details = ref('')
const isAfterSales = computed(() => props.order?.refundMode === 'AFTER_SALES')
const options = computed(() => isAfterSales.value ? AFTER_SALES_REASON_OPTIONS : REFUND_REASON_OPTIONS)
const canSubmit = computed(() => Boolean(selectedReason.value)
  && (selectedReason.value !== 'OTHER' || Boolean(details.value.trim()))
  && !props.submitting)

watch(() => props.modelValue, (visible) => {
  if (visible) resetForm()
})

function handleSubmit() {
  if (!canSubmit.value) return
  emit('submit', {
    reasonCode: selectedReason.value,
    details: details.value.trim() || null,
  })
}

function resetForm() {
  selectedReason.value = ''
  details.value = ''
}
</script>

<style scoped>
.reason-options {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  width: 100%;
  gap: 12px;
}

.reason-options :deep(.el-radio) {
  width: 100%;
  min-height: 44px;
  margin: 0;
}

@media (max-width: 540px) {
  .reason-options {
    grid-template-columns: 1fr;
  }
}
</style>
