<template>
  <AppDialog v-model="visible" title="营业与配送规则" :subtitle="merchant?.shopName" width="760px"
    :loading="loading" :confirm-loading="saving" :confirm-disabled="loading || !!loadError"
    confirm-text="保存规则" @confirm="save">
    <el-alert v-if="loadError" :title="loadError" type="error" :closable="false" show-icon />
    <el-button v-if="loadError" @click="load">重新加载</el-button>
    <el-alert v-else title="规则更新后，新计价订单需重新报价确认。已创建订单保留已确认的费用。"
      type="info" :closable="false" class="rule-notice" />
    <el-form v-if="!loadError" :model="form" label-position="top">
      <el-form-item label="营业时区">
        <el-select v-model="form.timezone" aria-label="营业时区">
          <el-option label="中国标准时间（Asia/Shanghai）" value="Asia/Shanghai" />
        </el-select>
      </el-form-item>
      <el-form-item label="营业时段">
        <div class="periods">
          <p class="hint">结束时间早于开始时间表示次日结束；全天营业填写 00:00 至 24:00。</p>
          <div v-for="(period, index) in form.hours" :key="index" class="period">
            <el-select v-model="period.dayOfWeek" :aria-label="`第${index + 1}段星期`">
              <el-option v-for="(day, i) in weekdays" :key="day" :value="i + 1" :label="day" />
            </el-select>
            <el-input v-model="period.start" placeholder="10:00" :aria-label="`第${index + 1}段开始时间`" maxlength="5" />
            <span>至</span>
            <el-input v-model="period.end" placeholder="14:00" :aria-label="`第${index + 1}段结束时间`" maxlength="5" />
            <el-button type="danger" plain :aria-label="`删除第${index + 1}时段`" @click="form.hours.splice(index, 1)">删除</el-button>
          </div>
          <el-button :disabled="form.hours.length >= 28" @click="form.hours.push({ dayOfWeek: 1, start: '10:00', end: '14:00' })">添加营业时段</el-button>
        </div>
      </el-form-item>
      <el-form-item label="支持的履约方式">
        <el-checkbox-group v-model="form.modes">
          <el-checkbox value="DELIVERY">商家配送</el-checkbox><el-checkbox value="PICKUP">到店自提</el-checkbox>
        </el-checkbox-group>
      </el-form-item>
      <el-form-item label="配送服务区域">
        <el-input v-model="areas" type="textarea" :rows="2" placeholder="填写已约定的服务区域编码，用逗号分隔，如 CAMPUS_A、CAMPUS_B" />
        <p class="hint">最多 100 个区域，使用大写字母、数字、下划线或连字符。自提无需配送区域。</p>
      </el-form-item>
      <div class="fees">
        <el-form-item label="配送起送金额（元）"><el-input-number v-model="form.deliveryMinimum" :min="0" :max="99999.99" :precision="2" /></el-form-item>
        <el-form-item label="自提起送金额（元）"><el-input-number v-model="form.pickupMinimum" :min="0" :max="99999.99" :precision="2" /></el-form-item>
        <el-form-item label="固定配送费（元）"><el-input-number v-model="form.deliveryFee" :min="0" :max="99999.99" :precision="2" /></el-form-item>
      </div>
      <p class="hint">起送金额按优惠前商品金额判断，不含包装费和配送费。临时休息仍由店铺营业开关控制。</p>
    </el-form>
  </AppDialog>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import AppDialog from '@/components/common/AppDialog.vue'
import { getBusinessRules, saveBusinessRules } from '@/api/merchant'

const props = defineProps({ modelValue: Boolean, merchant: Object })
const emit = defineEmits(['update:modelValue'])
const visible = computed({ get: () => props.modelValue, set: value => emit('update:modelValue', value) })
const loading = ref(false)
const saving = ref(false)
const loadError = ref('')
const areas = ref('')
const weekdays = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']
const defaults = () => ({ expectedVersion: 0, timezone: 'Asia/Shanghai', hours: [], modes: ['DELIVERY'],
  serviceAreaCodes: [], deliveryMinimum: 0, pickupMinimum: 0, deliveryFee: 0 })
const form = reactive(defaults())
let loadSequence = 0
const requestMessage = (error, fallback) => error.message && !/Request failed|Network Error|timeout|ECONN/i.test(error.message)
  ? error.message : fallback

async function load() {
  const sequence = ++loadSequence
  const id = props.merchant?.id
  loading.value = true
  loadError.value = ''
  Object.assign(form, defaults())
  areas.value = ''
  try {
    const result = await getBusinessRules(id)
    if (sequence !== loadSequence) return
    if (result.code !== 200 || !result.data) throw new Error(result.message || '规则加载失败')
    Object.assign(form, result.data.configuration || defaults(), { expectedVersion: result.data.version })
    areas.value = form.serviceAreaCodes.join(', ')
  } catch (error) {
    if (sequence === loadSequence) loadError.value = requestMessage(error, '经营规则暂时加载失败，请重新加载')
  } finally {
    if (sequence === loadSequence) loading.value = false
  }
}

async function save() {
  if (loading.value || saving.value || loadError.value) return
  const id = props.merchant?.id
  const serviceAreaCodes = areas.value.split(/[,，、\s]+/).filter(Boolean)
  if (!form.hours.length || !form.modes.length) {
    ElMessage.warning('请配置营业时段和履约方式')
    return
  }
  if (serviceAreaCodes.length > 100 || serviceAreaCodes.some(code => !/^[A-Z0-9][A-Z0-9_-]{0,31}$/.test(code))) {
    ElMessage.warning('配送区域最多 100 个，每个最多 32 位，只能使用大写字母、数字、下划线或连字符')
    return
  }
  const timePattern = /^(?:[01]\d|2[0-3]):[0-5]\d$/
  if (form.hours.some(period => !timePattern.test(period.start)
    || !(timePattern.test(period.end) || period.end === '24:00') || period.start === period.end)) {
    ElMessage.warning('请输入有效营业时间，开始时间为 00:00～23:59，结束时间可为 24:00，开始与结束不能相同')
    return
  }
  if (['deliveryMinimum', 'pickupMinimum', 'deliveryFee'].some(field => form[field] == null
    || !Number.isFinite(form[field]) || form[field] < 0)) {
    ElMessage.warning('请填写起送金额和配送费，无费用请填 0')
    return
  }
  saving.value = true
  try {
    const result = await saveBusinessRules(id, { ...form, serviceAreaCodes })
    if (result.code !== 200) throw new Error(result.message || '保存失败')
    form.expectedVersion = result.data.version
    ElMessage.success('经营规则已保存')
    visible.value = false
  } catch (error) {
    ElMessage.error(requestMessage(error, '经营规则保存失败，请重试'))
    // 版本冲突不自动覆盖用户草稿；显式重新加载后再编辑。
    if (error.code === 409 || error.response?.data?.code === 409 || error.message?.includes('重新加载')) {
      loadError.value = '其他操作已更新规则。请重新加载最新内容后编辑。'
    }
  } finally {
    saving.value = false
  }
}

watch(() => [props.modelValue, props.merchant?.id], ([open]) => {
  if (open) load()
  else ++loadSequence
})
</script>

<style scoped>
.rule-notice { margin-bottom: 20px; }
.periods { width: 100%; }
.period { display: grid; grid-template-columns: 100px 1fr auto 1fr auto; align-items: center; gap: 8px; margin-bottom: 10px; }
.fees { display: flex; gap: 16px; flex-wrap: wrap; }
.hint { color: var(--text-secondary); font-size: 13px; line-height: 1.6; margin: 6px 0 12px; }
@media (max-width: 540px) {
  .period { grid-template-columns: 1fr 1fr; }
  .period > span { display: none; }
  .fees { display: block; }
}
</style>
