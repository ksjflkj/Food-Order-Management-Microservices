<template>
  <el-collapse>
    <el-collapse-item title="售后协调与人工恢复" name="operations">
      <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
      <el-button :loading="loading" :disabled="Boolean(busy)" @click="load">刷新协调记录</el-button>
      <el-alert v-if="pending" type="warning" title="上次恢复结果尚未确认，只能按原恢复请求重试。" :closable="false">
        <el-button :disabled="Boolean(busy)" @click="send(pending)">查询并重试原恢复</el-button>
      </el-alert>
      <h4>原效果进度</h4>
      <el-table :data="effects.records" empty-text="暂无独立效果记录">
        <el-table-column prop="effectKind" label="效果" />
        <el-table-column prop="status" label="状态" />
        <el-table-column prop="retryCount" label="重试次数" width="100" />
        <el-table-column prop="lastError" label="失败分类" />
        <el-table-column label="恢复" width="130"><template #default="{ row }">
          <el-button v-if="row.status === 'MANUAL_REVIEW'" :disabled="Boolean(busy) || Boolean(pending)" link type="primary" @click="resume('EFFECT', row.id, row.retryCount)">复核并恢复</el-button>
        </template></el-table-column>
      </el-table>
      <el-pagination v-if="effects.total > 10" :current-page="effectPage" :page-size="10" :total="effects.total" layout="prev, pager, next" @current-change="changeEffectPage" />
      <h4>逐笔支付退款</h4>
      <el-table :data="refunds.records" empty-text="暂无独立支付退款">
        <el-table-column prop="afterSaleNo" label="售后号" min-width="220" />
        <el-table-column label="金额" width="90"><template #default="{ row }">¥{{ cents(row.amountCents) }}</template></el-table-column>
        <el-table-column prop="status" label="资金状态" />
        <el-table-column prop="notifyStatus" label="到账回传" />
        <el-table-column prop="lastError" label="失败分类" />
        <el-table-column label="恢复" width="130"><template #default="{ row }">
          <el-button v-if="row.status === 'MANUAL_REVIEW'" :disabled="Boolean(busy) || Boolean(pending) || !canResumeRefund" link type="primary" @click="resume('REFUND', row.refundId, row.retryCount)">复核并恢复</el-button>
        </template></el-table-column>
      </el-table>
      <el-pagination v-if="refunds.total > 10" :current-page="refundPage" :page-size="10" :total="refunds.total" layout="prev, pager, next" @current-change="changeRefundPage" />
      <h4>支付库预算与退款记录核对</h4>
      <p>未知退款继续占用预算。此处核对支付记录，钱包到账及商家账务仍需对应核实。</p>
      <el-table :data="budgets" empty-text="暂无独立退款预算">
        <el-table-column prop="payNo" label="原支付号" />
        <el-table-column prop="payAttempt" label="支付尝试" width="90" />
        <el-table-column label="原实付"><template #default="{ row }">¥{{ cents(row.paidCents) }}</template></el-table-column>
        <el-table-column label="已退"><template #default="{ row }">¥{{ cents(row.refundedCents) }}</template></el-table-column>
        <el-table-column label="在途占用"><template #default="{ row }">¥{{ cents(row.reservedCents) }}</template></el-table-column>
        <el-table-column label="核对结果"><template #default="{ row }"><el-tag :type="row.balanced ? 'success' : 'danger'">{{ row.balanced ? '支付库一致' : '存在差异，禁止恢复' }}</el-tag></template></el-table-column>
      </el-table>
      <RefundReconciliationPanel :order-id="orderId" />
    </el-collapse-item>
  </el-collapse>
</template>
<script setup>
import { computed, onUnmounted, ref, watch } from 'vue'
import { ElMessageBox } from 'element-plus'
import { getAfterSaleEffects, getRefundProtocols, getRefundBudgetCheck, resumeAfterSaleEffect, resumeRefundProtocol } from '@/api/afterSale'
import { isDefiniteAfterSaleFailure } from '@/utils/afterSale'
import { parseTokenPayload } from '@/utils/auth'
import RefundReconciliationPanel from '@/components/business/RefundReconciliationPanel.vue'
const props = defineProps({ orderId: { type: [Number, String], required: true } })
const effects = ref({ records: [], total: 0 }), refunds = ref({ records: [], total: 0 }), budgets = ref([])
const effectPage = ref(1), refundPage = ref(1), error = ref(''), loading = ref(false), busy = ref(''), pending = ref(null)
let active = true, sequence = 0
const key = () => `foodorder:after-sale-ops:${parseTokenPayload()?.userId}:${props.orderId}`
const cents = value => (Number(value || 0) / 100).toFixed(2)
const canResumeRefund = computed(() => budgets.value.length > 0 && budgets.value.every(row => row.balanced))
function save(value) { pending.value = value; try { value ? sessionStorage.setItem(key(), JSON.stringify(value)) : sessionStorage.removeItem(key()) } catch {} }
async function load() {
  const orderId = props.orderId, request = ++sequence; loading.value = true
  const results = await Promise.allSettled([getAfterSaleEffects(orderId, effectPage.value), getRefundProtocols(orderId, refundPage.value), getRefundBudgetCheck(orderId)])
  if (!active || orderId !== props.orderId || request !== sequence) return
  const states = [effects, refunds, budgets], failures = []
  results.forEach((result, index) => { if (result.status === 'fulfilled') states[index].value = result.value.data; else { states[index].value = index === 2 ? [] : { records: [], total: 0 }; failures.push(result.reason?.message || '协调查询失败') } })
  if (failures.length) error.value = failures.join('；'); loading.value = false
}
watch(() => props.orderId, () => {
  sequence++; effectPage.value = 1; refundPage.value = 1; effects.value = { records: [], total: 0 }; refunds.value = { records: [], total: 0 }; budgets.value = []; error.value = ''
  try { pending.value = JSON.parse(sessionStorage.getItem(key()) || 'null') } catch { pending.value = null }
  load()
}, { immediate: true })
async function resume(source, id, retryCount) {
  if (busy.value || pending.value) return
  if (source === 'REFUND' && !canResumeRefund.value) { error.value = '支付预算核对未通过，请先核实差异'; return }
  const orderId = props.orderId; busy.value = 'CONFIRM'; error.value = ''
  try {
    const result = await ElMessageBox.prompt('请先核实失败原因及原业务事实，填写恢复说明。恢复后继续原请求，不改变退款金额。', '复核原任务后恢复',
      { inputValidator: value => Boolean(value?.trim()) && value.trim().length <= 120 || '请填写1至120字复核说明', confirmButtonText: '恢复原任务' })
    if (!active || orderId !== props.orderId) return
    const value = { source, id, command: { requestNo: `ops-${crypto.randomUUID()}`, expectedRetryCount: retryCount, reason: result.value.trim() } }
    save(value); await send(value)
  } catch (failure) { if (failure !== 'cancel' && failure !== 'close' && active && orderId === props.orderId) error.value = failure.message || '恢复未确认' }
  finally { busy.value = '' }
}
async function send(value) {
  if (!value || busy.value && busy.value !== 'CONFIRM') return
  const orderId = props.orderId, storedKey = key(); busy.value = 'RESUME'; error.value = ''
  try {
    if (value.source === 'EFFECT') await resumeAfterSaleEffect(orderId, value.id, value.command)
    else await resumeRefundProtocol(orderId, value.id, value.command)
    try { sessionStorage.removeItem(storedKey) } catch {}
    if (!active || orderId !== props.orderId) return
    save(null); await load()
  } catch (failure) {
    if (!active || orderId !== props.orderId) return
    if (isDefiniteAfterSaleFailure(failure)) { save(null); await load() }
    error.value = pending.value ? '恢复结果尚未确认，请按原请求重试' : failure.message || '恢复失败'
  } finally { busy.value = '' }
}
function changeEffectPage(value) { effectPage.value = value; load() }
function changeRefundPage(value) { refundPage.value = value; load() }
onUnmounted(() => { active = false; sequence++ })
</script>
