<template>
  <section v-if="order.fulfillmentVersion === 1" class="fulfillment-panel" aria-label="履约进度">
    <h3>{{ order.fulfillmentMode === 'PICKUP' ? '到店自提' : '配送履约' }}</h3>
    <p>{{ fulfillmentLabels[order.preparationStatus] }} · {{ fulfillmentLabels[order.deliveryStatus] }}</p>
    <p v-if="order.estimatedReadyTime && !order.fulfillmentPromise?.enrolled">原协议预计出餐：{{ date(order.estimatedReadyTime) }}</p>
    <FulfillmentCasePanel :order="order" :role="role" :history="history" :applied-request-no="appliedRequestNo" :disabled="Boolean(busy) || Boolean(pending)" @execute="runExtended" />
    <el-alert v-if="order.openIssueCount" :title="`有 ${order.openIssueCount} 项未解决争议，暂不能完成订单`" type="warning" :closable="false" />
    <el-alert v-if="error" :title="error" type="warning" :closable="false" />
    <div v-if="pending" class="fulfillment-actions">
      <el-input v-if="pending.action === 'PICKUP' && !original" v-model.trim="inputCode" maxlength="8" autocomplete="off" placeholder="重新填写原操作的自提码" />
      <el-button :loading="Boolean(busy)" @click="recover">查询上次操作结果</el-button>
      <el-button :disabled="Boolean(busy)" @click="retry">重试原操作</el-button>
      <span>上次操作结果未确认，请先查询。</span>
    </div>
    <template v-else>
      <div v-if="available.length" class="fulfillment-inputs">
        <el-input v-model.trim="reason" maxlength="500" placeholder="报告异常、拒单或解决争议时填写原因" aria-label="履约处理原因" />
        <el-input v-if="available.includes('PICKUP')" v-model.trim="inputCode" maxlength="8" autocomplete="off" placeholder="请输入用户展示的 8 位自提码" aria-label="自提核销码" />
        <template v-if="available.includes('ACCEPT')">
          <template v-if="order.fulfillmentPromise?.enrolled"><el-date-picker v-model="promisedReadyAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" placeholder="承诺出餐时间（北京时间，必填）" aria-label="承诺出餐时间" /><el-date-picker v-if="order.fulfillmentMode === 'DELIVERY'" v-model="promisedDeliveryAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" placeholder="承诺送达时间（北京时间，必填）" aria-label="承诺送达时间" /></template>
          <el-date-picker v-else v-model="estimatedReadyTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" placeholder="预计出餐时间（默认 30 分钟）" />
        </template>
        <el-select v-if="available.includes('REPORT_ISSUE') && order.fulfillmentExceptionEnrolled" v-model="issueType" aria-label="履约问题类型"><el-option v-for="(label, value) in issueTypes" :key="value" :label="label" :value="value" /></el-select>
      </div>
      <div class="fulfillment-actions">
        <el-button v-for="action in available" :key="action" :loading="busy === action" :disabled="Boolean(busy)" @click="run(action)">{{ actionLabels[action] }}</el-button>
        <el-button v-if="canReadCode"
          :disabled="Boolean(busy)" @click="showCode">查看自提码</el-button>
      </div>
    </template>
    <ul class="fulfillment-timeline">
      <li v-for="[label, time] in times" :key="label">{{ label }}：{{ date(time) }}</li>
    </ul>
    <div v-for="issue in history.issues" :key="issue.id" class="fulfillment-issue">
      <strong>{{ issue.status === 'OPEN' ? '待处理' : '已解决' }} · {{ issue.reporterType }}</strong>
      <p>{{ issue.reason }}</p><p v-if="issue.resolution">处理结果：{{ issue.resolution }}</p>
      <small>责任方：商家 {{ issue.responsibleId }} · {{ date(issue.createTime) }}</small>
      <el-button v-if="role === 'ADMIN' && issue.status === 'OPEN' && !pending && !history.exceptions?.issues?.some(row => row.issueId === issue.id)" :disabled="Boolean(busy)" @click="run('RESOLVE_ISSUE', issue.id)">解决此争议</el-button>
    </div>
    <details><summary>操作记录（最近 100 项）</summary>
      <p v-for="action in history.actions" :key="action.requestNo">{{ date(action.createTime) }} · {{ action.actorType }} · {{ actionLabels[action.action] }} · {{ action.resultStatus === 'DENIED' ? action.resultMessage : '已执行' }}</p>
    </details>
    <el-dialog v-model="codeVisible" title="自提码" width="420px" @closed="displayCode = null">
      <template v-if="displayCode"><p class="pickup-code">{{ displayCode.code }}</p><p>到店后向商家展示，核销后订单完成。</p><p>有效期至 {{ date(displayCode.expiresAt) }}</p></template>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, onUnmounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { executeFulfillment, getFulfillmentHistory, getFulfillmentRequest, getPickupCode } from '@/api/orderFulfillment'
import { fulfillmentActions, fulfillmentLabels, actionLabels, safePendingFulfillment } from '@/utils/orderFulfillment'
import { parseTokenPayload } from '@/utils/auth'
import FulfillmentCasePanel from '@/components/business/FulfillmentCasePanel.vue'
import { caseActions, issueTypes, offsetTime } from '@/utils/fulfillmentCase'
const props = defineProps({ order: { type: Object, required: true }, role: { type: String, required: true } })
const emit = defineEmits(['changed'])
const busy = ref(''), reason = ref(''), inputCode = ref(''), estimatedReadyTime = ref(null), error = ref('')
const promisedReadyAt = ref(null), promisedDeliveryAt = ref(null), issueType = ref('OTHER')
const appliedRequestNo = ref('')
const history = ref({ actions: [], issues: [] }), pending = ref(null), displayCode = ref(null), codeVisible = ref(false)
let active = true, sequence = 0, contextVersion = 0, original = null
let currentOrderId, currentRole
const available = computed(() => fulfillmentActions(props.order, props.role).filter(action => !caseActions[action]))
const canReadCode = computed(() => props.role === 'USER' && props.order.deliveryStatus === 'WAIT_PICKUP' && props.order.openIssueCount === 0 &&
  (!Array.isArray(props.order.allowedFulfillmentActions) || props.order.allowedFulfillmentActions.includes('REISSUE_CODE')) && !props.order.fulfillmentResolution?.progress?.activeAfterSaleId &&
  !['PENDING', 'ARBITRATING', 'PROCESSING', 'REFUNDED'].includes(props.order.refundStatus) &&
  (!props.order.pickupCase?.detail || ['WAITING', 'CONTACT_DUE', 'FOLLOWING'].includes(props.order.pickupCase.detail.stage) && props.order.pickupCase.detail.foodStatus === 'AVAILABLE'))
const storageKey = () => `foodorder:fulfillment:${parseTokenPayload()?.userId}:${props.role}:${props.order.id}`
const date = value => String(value || '-').replace('T', ' ').slice(0, 19)
const times = computed(() => [['开始制作', props.order.preparationStartedTime], ['出餐', props.order.readyTime],
  ['开始配送', props.order.dispatchedTime], ['实际送达', props.order.deliveredTime], ['实际取餐', props.order.pickedUpTime],
  ['订单完成', props.order.completedTime]].filter(([, time]) => time))
function savePending(value) {
  pending.value = value
  try { value ? sessionStorage.setItem(storageKey(), JSON.stringify(value)) : sessionStorage.removeItem(storageKey()) } catch { /* 内存仍保留原请求 */ }
}
async function loadHistory() {
  const current = ++sequence
  try { const res = await getFulfillmentHistory(props.role, props.order.id); if (active && current === sequence) history.value = res.data }
  catch { if (active && current === sequence) error.value = '操作记录加载失败，请刷新订单详情' }
}
watch([() => props.order.id, () => props.role, () => props.order.fulfillmentRowVersion], () => {
  contextVersion++
  if (currentOrderId !== props.order.id || currentRole !== props.role) {
    currentOrderId = props.order.id; currentRole = props.role; original = null; inputCode.value = ''; reason.value = ''; error.value = ''; history.value = { actions: [], issues: [] }
    promisedReadyAt.value = null; promisedDeliveryAt.value = null; estimatedReadyTime.value = null; issueType.value = 'OTHER'; appliedRequestNo.value = ''
  }
  displayCode.value = null; codeVisible.value = false
  if (props.order.fulfillmentVersion !== 1) return
  try { pending.value = JSON.parse(sessionStorage.getItem(storageKey()) || 'null') } catch { pending.value = null }
  loadHistory()
}, { immediate: true })
async function runExtended(action, extra) { await run(action, null, extra) }
async function run(action, issueId, extra = {}) {
  if (busy.value || pending.value) return
  if (['REPORT_ISSUE', 'RESOLVE_ISSUE', 'REJECT'].includes(action) && !(extra.reason || reason.value)) { error.value = '请先填写原因或处理结果'; return }
  if (action === 'PICKUP' && !/^[A-Z2-9]{8}$/.test(inputCode.value)) { error.value = '请输入 8 位自提码'; return }
  let promiseInput = {}
  try { if (action === 'ACCEPT' && props.order.fulfillmentPromise?.enrolled) promiseInput = { promisedReadyAt: offsetTime(promisedReadyAt.value), promisedDeliveryAt: props.order.fulfillmentMode === 'DELIVERY' ? offsetTime(promisedDeliveryAt.value) : null } }
  catch (failure) { error.value = failure.message; return }
  const command = { requestNo: `web-${crypto.randomUUID()}`, expectedVersion: props.order.fulfillmentRowVersion,
    reason: ['REPORT_ISSUE', 'RESOLVE_ISSUE', 'REJECT'].includes(action) ? reason.value : null,
    pickupCode: action === 'PICKUP' ? inputCode.value : null, estimatedReadyTime: action === 'ACCEPT' && !props.order.fulfillmentPromise?.enrolled ? estimatedReadyTime.value : null, issueId: issueId || null,
    ...(action === 'REPORT_ISSUE' && props.order.fulfillmentExceptionEnrolled ? { exception: { issueType: issueType.value } } : {}), ...promiseInput, ...structuredClone(extra) }
  original = { action, command }; savePending(safePendingFulfillment(action, command)); await send(original)
}
async function send(value) {
  const orderId = props.order.id, role = props.role, key = storageKey()
  busy.value = value.action; error.value = ''
  try {
    await executeFulfillment(role, orderId, value.action, value.command)
    if (!active || props.order.id !== orderId || props.role !== role) { try { sessionStorage.removeItem(key) } catch {} return }
    savePending(null); original = null; inputCode.value = ''; reason.value = ''; appliedRequestNo.value = value.command.requestNo
    ElMessage.success(value.action === 'REFUND_FULFILLMENT_REMAINING' ? '已提交原售后，请继续查询退款及资源进度' : caseActions[value.action] ? '处理记录已保存' : '履约操作已完成'); emit('changed'); await loadHistory()
  } catch (failure) {
    if (!active || props.order.id !== orderId || props.role !== role) return
    if (failure.code >= 400 && failure.code < 500 && failure.outcome !== 'UNKNOWN') {
      savePending(null); original = null; inputCode.value = ''; emit('changed'); await loadHistory()
    }
    error.value = pending.value ? '操作结果尚未确认，请查询原操作结果或重试原操作' : failure.message || '履约操作失败'
  } finally { busy.value = '' }
}
async function recover() {
  if (busy.value || !pending.value) return
  const orderId = props.order.id, role = props.role, key = storageKey(), requestNo = pending.value.command.requestNo
  busy.value = 'RECOVER'
  try {
    const res = await getFulfillmentRequest(props.role, props.order.id, requestNo)
    if (!active || props.order.id !== orderId || props.role !== role) { if (res.data) { try { sessionStorage.removeItem(key) } catch {} } return }
    if (pending.value?.command.requestNo !== requestNo) return
    if (res.data) { error.value = res.data.resultStatus === 'DENIED' ? res.data.resultMessage : ''; if (res.data.resultStatus === 'APPLIED') appliedRequestNo.value = requestNo; savePending(null); original = null; inputCode.value = ''; emit('changed'); await loadHistory() }
    else { error.value = '原操作尚未提交，可按原请求重试'; return true }
  } catch (failure) { if (active && props.order.id === orderId && props.role === role) error.value = failure.message || '结果查询失败，请稍后重试' }
  finally { busy.value = '' }
}
async function retry() {
  if (busy.value || !pending.value) return
  const requestNo = pending.value.command.requestNo
  if (!await recover() || pending.value?.command.requestNo !== requestNo) return
  const value = original || { action: pending.value.action, command: { ...pending.value.command, pickupCode: null } }
  if (value.action === 'PICKUP' && !value.command.pickupCode) {
    if (!/^[A-Z2-9]{8}$/.test(inputCode.value)) { error.value = '请重新填写与原操作相同的自提码'; return }
    value.command.pickupCode = inputCode.value
  }
  await send(value)
}
async function showCode() {
  if (busy.value || !canReadCode.value) return
  const context = contextVersion
  busy.value = 'CODE'; error.value = ''
  try { const res = await getPickupCode(props.order.id); if (active && context === contextVersion) { displayCode.value = res.data; codeVisible.value = true } }
  catch (failure) { if (active && context === contextVersion) error.value = failure.message || '自提码获取失败' } finally { busy.value = '' }
}
onUnmounted(() => { active = false; sequence++; displayCode.value = null; inputCode.value = ''; original = null })
</script>

<style scoped>
.fulfillment-panel { padding: 24px; margin: 16px 0; background: var(--el-bg-color, #fff); border: 1px solid var(--el-border-color-light, #ddd); border-radius: 16px; }
.fulfillment-actions, .fulfillment-inputs { display: flex; flex-wrap: wrap; gap: 12px; margin: 16px 0; }
.fulfillment-inputs .el-input { max-width: 440px; }.fulfillment-issue { padding: 12px 0; border-top: 1px solid var(--el-border-color-light); }
.pickup-code { font-size: 32px; letter-spacing: 8px; text-align: center; font-family: monospace; }.fulfillment-timeline { line-height: 1.8; }
</style>
