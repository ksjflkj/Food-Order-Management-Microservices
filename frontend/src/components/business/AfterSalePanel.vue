<template>
  <section v-if="eligible && (overview.enabled || loading || error)" class="after-sale-panel" aria-label="售后服务">
    <div class="panel-heading">
      <h3>售后服务</h3>
      <el-button :disabled="Boolean(busy)" :loading="loading" @click="load">刷新售后</el-button>
    </div>
    <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
    <el-alert v-if="pending" title="上次操作结果尚未确认，请查询原请求或按原方案重试。" type="warning" :closable="false">
      <el-button :disabled="Boolean(busy)" @click="recover">查询原操作</el-button>
      <el-button :disabled="Boolean(busy)" @click="send(pending)">重试原操作</el-button>
    </el-alert>
    <template v-if="overview.enabled">
      <p>累计已退款：¥{{ money(overview.refundedAmount) }}</p>
      <el-button v-if="role === 'USER' && overview.canApply" type="primary" :disabled="Boolean(busy) || Boolean(pending)" @click="openApply">申请售后</el-button>
      <p v-if="role === 'USER' && !overview.canApply" class="muted">{{ overview.eligibilityMessage }}</p>
      <el-empty v-if="!loading && !history.records.length" description="暂无售后记录" :image-size="60" />
      <article v-for="sale in history.records" :key="sale.id" class="sale-record" :class="{ focused: String(sale.id) === String(focusAfterSaleId) }">
        <div class="panel-heading"><strong>{{ sale.afterSaleNo }}</strong><el-tag>{{ afterSaleLabels[sale.status] || sale.status }}</el-tag></div>
        <p>{{ afterSaleReasonLabels[sale.reasonCode] }}{{ sale.reasonDetails ? `：${sale.reasonDetails}` : '' }}</p>
        <p v-if="sale.decisionReason">审核说明：{{ sale.decisionReason }}</p>
        <div v-if="sale.handling" class="handling-progress">
          <p v-if="sale.status === 'REQUESTED'">商家应答截止：{{ afterSaleTime(sale.handling.merchantReplyDueAt) }}</p>
          <p v-if="sale.status === 'REJECTED'">原申请仲裁截止：{{ sale.handling.rejectionNoticePending ? '通知尚未确认，可按原申请申请仲裁' : afterSaleTime(sale.handling.arbitrationDueAt) }}</p>
          <p v-if="sale.status === 'ARBITRATING'">平台处理：{{ sale.handling.claimedBy ? `管理员 #${sale.handling.claimedBy} 正在处理` : '等待管理员认领' }} · 提醒时间：{{ afterSaleTime(sale.handling.platformRemindAt) }}</p>
          <p v-if="sale.handling.escalationReason === 'MERCHANT_TIMEOUT'">商家未在期限内应答，原申请已转平台处理。</p>
          <a v-if="afterSaleSupportUrl(sale.handling.supportUrl)" :href="afterSaleSupportUrl(sale.handling.supportUrl)" target="_blank" rel="noopener noreferrer">联系人工客服</a>
        </div>
        <p v-else class="muted">该记录沿用原处理规则，尚未设置独立处理期限。</p>
        <p v-if="role === 'USER' && sale.unavailableReasons?.ARBITRATE" class="muted">{{ sale.unavailableReasons.ARBITRATE }}</p>
        <p>商品 ¥{{ money(sale.goodsRefund) }} · 包装 ¥{{ money(sale.packagingRefund) }} · 配送 ¥{{ money(sale.deliveryRefund) }} · 用户退款 ¥{{ money(sale.userRefund) }}</p>
        <p v-if="role !== 'USER'">商家应得减少 ¥{{ money(sale.merchantAdjustment) }}，其中平台补贴撤回 ¥{{ money(sale.platformSubsidyWithdrawal) }}</p>
        <ul><li v-for="item in sale.items" :key="item.orderItemId">{{ itemName(item.orderItemId) }} × {{ item.quantity }}</li></ul>
        <p>{{ sale.restoreStock ? '未制作商品按批准数量恢复库存' : '已开始制作的商品不恢复库存' }}</p>
        <p v-if="['REFUNDED', 'RESOURCE_COMPLETED'].includes(sale.status)">{{ sale.resourceCompleted ? '资金及资源处理已完成' : '退款方案已处理，资源及账务仍在协调' }}</p>
        <div class="panel-actions">
          <el-button v-for="id in sale.evidenceFileIds" :key="id" :disabled="Boolean(busy)" @click="showEvidence(id)">查看凭证 #{{ id }}</el-button>
          <el-button v-for="action in afterSaleActions(role, sale, overview)" :key="action" :disabled="Boolean(busy) || Boolean(pending)" @click="runAction(sale, action)">
            {{ afterSaleActionLabels[action] }}
          </el-button>
        </div>
      </article>
      <el-pagination v-if="history.total > 10" :current-page="page" :page-size="10" :total="history.total" layout="prev, pager, next" @current-change="changePage" />
      <AfterSaleRecoveryPanel v-if="role === 'ADMIN'" :order-id="order.id" />
      <AfterSaleSettlementPanel v-if="role !== 'USER'" :order-id="order.id" :merchant-id="order.merchantId" :role="role" />
    </template>
    <el-dialog v-model="applyVisible" title="申请售后" width="760px" :close-on-click-modal="false" :close-on-press-escape="!busy && !pending" :show-close="!busy && !pending">
      <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
      <el-form label-width="100px" :disabled="Boolean(busy) || Boolean(pending)">
        <el-form-item v-for="item in overview.items || []" :key="item.orderItemId" :label="item.dishName">
          <el-input-number v-model="form.quantities[item.orderItemId]" :min="0" :max="item.remainingQuantity" :precision="0" />
          <span class="muted">可申请 {{ item.remainingQuantity }} 件，已处理 {{ item.refundedQuantity }} 件</span>
        </el-form-item>
        <el-form-item label="包装费"><el-input-number v-model="form.packagingRefund" :min="0" :max="Number(overview.packagingRemaining || 0)" :precision="2" :step="0.01" /></el-form-item>
        <el-form-item label="配送费"><el-input-number v-model="form.deliveryRefund" :min="0" :max="Number(overview.deliveryRemaining || 0)" :precision="2" :step="0.01" /></el-form-item>
        <el-form-item label="退款原因"><el-select v-model="form.reasonCode"><el-option v-for="code in overview.allowedReasons || []" :key="code" :value="code" :label="afterSaleReasonLabels[code]" /></el-select></el-form-item>
        <el-form-item label="补充说明"><el-input v-model="form.reasonDetails" type="textarea" maxlength="120" show-word-limit /></el-form-item>
        <el-form-item v-if="overview.evidenceUploadEnabled || drafts.length" label="私有凭证">
          <div>
            <p class="muted">最多5张PNG/JPEG图片，每张不超过5MB。提交后由本订单商家和平台审核。</p>
            <input v-if="overview.evidenceUploadEnabled" type="file" accept="image/png,image/jpeg" :disabled="Boolean(busy) || Boolean(pending)" aria-label="上传售后凭证" @change="uploadFile($event)" />
            <div v-for="file in drafts" :key="file.fileId" class="evidence-draft">
              <el-checkbox v-if="file.status === 'READY'" :model-value="form.evidenceFileIds.includes(file.fileId)" @change="selectEvidence(file.fileId, $event)">凭证 #{{ file.fileId }}</el-checkbox>
              <span v-else>凭证 #{{ file.fileId }} 未确认落盘</span>
              <el-button v-if="file.status === 'READY'" link @click="showEvidence(file.fileId)">查看</el-button>
              <label v-else class="muted">选择原文件重试<input type="file" accept="image/png,image/jpeg" :disabled="Boolean(busy) || Boolean(pending)" @change="uploadFile($event, file.requestNo)" /></label>
              <el-button link :disabled="Boolean(busy) || Boolean(pending)" @click="removeEvidence(file.fileId)">删除</el-button>
            </div>
          </div>
        </el-form-item>
      </el-form>
      <el-alert v-if="preview" type="info" :closable="false">
        <p>确认方案：商品 ¥{{ money(preview.goodsRefund) }} + 包装 ¥{{ money(preview.packagingRefund) }} + 配送 ¥{{ money(preview.deliveryRefund) }} = 退款 ¥{{ money(preview.userRefund) }}</p>
        <p>{{ preview.restoreStock ? '按选定商品数量恢复库存' : '商品已开始制作，不恢复库存' }}。部分退款不恢复整张优惠券。</p>
      </el-alert>
      <template #footer>
        <el-button :disabled="Boolean(busy) || Boolean(pending)" @click="applyVisible = false">取消</el-button>
        <el-button :disabled="Boolean(busy) || Boolean(pending)" :loading="busy === 'PREVIEW'" @click="makePreview">预览方案</el-button>
        <el-button type="primary" :disabled="!preview || Boolean(busy) || Boolean(pending)" @click="confirmApply">确认并提交</el-button>
      </template>
    </el-dialog>
    <el-dialog v-model="evidenceVisible" title="售后凭证" width="720px" @closed="clearEvidence">
      <img v-if="evidenceUrl" :src="evidenceUrl" alt="受控售后凭证" class="evidence-image" />
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, onUnmounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getAfterSaleOverview, getAfterSaleHistory, previewAfterSale, applyAfterSale, executeAfterSale, executeAfterSaleHandling, getAfterSaleRequest, getAfterSaleHandlingRequest, getEvidenceDrafts, uploadEvidence, readEvidence, deleteEvidence } from '@/api/afterSale'
import { afterSaleLabels, afterSaleActionLabels, afterSaleReasonLabels, afterSaleActions, afterSaleDraft, isDefiniteAfterSaleFailure, handlingActions, afterSaleTime, afterSaleSupportUrl } from '@/utils/afterSale'
import { parseTokenPayload } from '@/utils/auth'
import AfterSaleRecoveryPanel from '@/components/business/AfterSaleRecoveryPanel.vue'
import AfterSaleSettlementPanel from '@/components/business/AfterSaleSettlementPanel.vue'
const props = defineProps({ order: { type: Object, required: true }, role: { type: String, required: true }, focusAfterSaleId: { type: [String, Number], default: null } })
const emit = defineEmits(['changed'])
const eligible = computed(() => props.order.pricingVersion === 2 && props.order.fulfillmentVersion === 1)
const overview = ref({ enabled: false }), history = ref({ records: [], total: 0 }), page = ref(1), loading = ref(false), error = ref(''), busy = ref('')
const applyVisible = ref(false), preview = ref(null), proposal = ref(null), pending = ref(null), drafts = ref([])
const evidenceUrl = ref(''), evidenceVisible = ref(false)
const form = reactive({ quantities: {}, packagingRefund: 0, deliveryRefund: 0, reasonCode: '', reasonDetails: '', evidenceFileIds: [] })
let active = true, sequence = 0, generation = 0, draftSnapshot = '', currentIdentity = '', focusResolved = false, currentFocus = null
const identity = () => `${props.role}:${props.order.id}`
const storageKey = () => `foodorder:after-sale:${parseTokenPayload()?.userId}:${identity()}`
const money = value => Number(value || 0).toFixed(2)
const itemName = id => overview.value.items?.find(item => String(item.orderItemId) === String(id))?.dishName || `原商品 #${id}`
function invalidate() { generation++; preview.value = null; proposal.value = null }
watch(form, invalidate, { deep: true })
function savePending(value, key = storageKey()) {
  pending.value = value
  try { value ? sessionStorage.setItem(key, JSON.stringify(value)) : sessionStorage.removeItem(key) } catch { }
}
async function load() {
  if (!eligible.value) return
  const request = ++sequence, context = identity(), currentPage = page.value
  loading.value = true
  try {
    const next = (await getAfterSaleOverview(props.role, props.order.id)).data
    if (!active || context !== identity() || request !== sequence) return
    if (overview.value.version !== next.version || overview.value.fulfillmentVersion !== next.fulfillmentVersion) invalidate()
    overview.value = next
    if (next.enabled) {
      const result = await getAfterSaleHistory(props.role, props.order.id, currentPage, focusResolved ? undefined : props.focusAfterSaleId || undefined)
      if (!active || context !== identity() || request !== sequence) return
      history.value = result.data
      page.value = result.data.current || currentPage; focusResolved = true
      if (props.role === 'USER') {
        const result = await getEvidenceDrafts(props.order.id)
        if (!active || context !== identity() || request !== sequence) return
        drafts.value = result.data
      }
    }
  } catch (failure) { if (active && context === identity() && request === sequence) error.value = failure.message || '售后加载失败，请刷新重试' }
  finally { if (request === sequence) loading.value = false }
}
watch([() => props.order.id, () => props.role, () => props.order.fulfillmentRowVersion, () => props.order.status, () => props.focusAfterSaleId], () => {
  const context = identity(); invalidate(); clearEvidence()
  if (currentIdentity !== context) {
    currentIdentity = context; error.value = ''; page.value = 1; overview.value = { enabled: false }; history.value = { records: [], total: 0 }; drafts.value = []; applyVisible.value = false
    focusResolved = false
    try { pending.value = JSON.parse(sessionStorage.getItem(storageKey()) || 'null') } catch { pending.value = null }
  }
  if (currentFocus !== props.focusAfterSaleId) { currentFocus = props.focusAfterSaleId; focusResolved = false }
  if (eligible.value) load()
}, { immediate: true })
function openApply() {
  if (busy.value || pending.value || !overview.value.canApply) return
  Object.assign(form, { quantities: Object.fromEntries(overview.value.items.map(item => [item.orderItemId, 0])), packagingRefund: 0, deliveryRefund: 0,
    reasonCode: overview.value.allowedReasons?.[0] || '', reasonDetails: '', evidenceFileIds: [] })
  invalidate(); applyVisible.value = true; error.value = ''
}
async function makePreview() {
  if (busy.value || pending.value) return
  const context = identity(); error.value = ''; invalidate()
  try {
    const draft = afterSaleDraft(overview.value, form, `web-${crypto.randomUUID()}`), snapshot = JSON.stringify(form), version = generation
    busy.value = 'PREVIEW'
    const result = await previewAfterSale(props.order.id, draft)
    if (!active || context !== identity() || version !== generation || snapshot !== JSON.stringify(form)) return
    preview.value = result.data; proposal.value = { ...draft, expectedVersion: result.data.version, expectedFulfillmentVersion: result.data.fulfillmentVersion, previewDigest: result.data.previewDigest }; draftSnapshot = snapshot
  } catch (failure) { if (active && context === identity()) error.value = failure.message || '退款预览失败' }
  finally { busy.value = '' }
}
async function confirmApply() {
  if (busy.value || pending.value || !proposal.value) return
  if (draftSnapshot !== JSON.stringify(form) || proposal.value.expectedVersion !== overview.value.version || proposal.value.expectedFulfillmentVersion !== overview.value.fulfillmentVersion) {
    invalidate(); error.value = '方案或订单状态已变化，请重新预览确认'; return
  }
  const value = { action: 'APPLY', command: JSON.parse(JSON.stringify(proposal.value)) }
  savePending(value); await send(value)
}
async function runAction(sale, action) {
  if (busy.value || pending.value || !afterSaleActions(props.role, sale, overview.value).includes(action)) return
  const context = identity(), rootVersion = overview.value.version, fulfillmentVersion = overview.value.fulfillmentVersion, saleVersion = sale.rowVersion, handlingVersion = sale.handling?.version
  busy.value = 'CONFIRM'; error.value = ''
  try {
    let reason = null
    if (['REJECT', 'TAKEOVER'].includes(action)) reason = (await ElMessageBox.prompt(action === 'TAKEOVER' ? '请填写接管原因，原处理人的裁决权限将失效' : '请填写拒绝原因', afterSaleActionLabels[action], { inputValidator: value => Boolean(value?.trim()) && value.trim().length <= 120 || '请填写1至120字原因', confirmButtonText: '确认' })).value.trim()
    else await ElMessageBox.confirm(handlingActions.includes(action) ? `${afterSaleActionLabels[action]}：${sale.afterSaleNo}。` : `${afterSaleActionLabels[action]}：用户退款 ¥${money(sale.userRefund)}。${action === 'APPROVE' ? '批准后不能撤销，按原方案执行。' : ''}`, '确认售后操作', { type: 'warning', confirmButtonText: '确认' })
    if (!active || context !== identity()) return
    const value = { action, saleId: sale.id, command: handlingActions.includes(action) ? { requestNo: `web-${crypto.randomUUID()}`, expectedHandlingVersion: handlingVersion, reason } : { requestNo: `web-${crypto.randomUUID()}`, expectedVersion: rootVersion, expectedAfterSaleVersion: saleVersion, expectedFulfillmentVersion: fulfillmentVersion, reason, ...(handlingVersion == null ? {} : { expectedHandlingVersion: handlingVersion }) } }
    savePending(value); await send(value)
  } catch (failure) { if (failure !== 'cancel' && failure !== 'close' && active && context === identity()) error.value = failure.message || '售后操作失败' }
  finally { busy.value = '' }
}
async function send(value) {
  if (!value || busy.value && busy.value !== 'CONFIRM') return
  const context = identity(), key = storageKey(), orderId = props.order.id, role = props.role
  busy.value = value.action; error.value = ''
  try {
    if (value.action === 'APPLY') await applyAfterSale(orderId, value.command)
    else if (handlingActions.includes(value.action)) await executeAfterSaleHandling(orderId, value.saleId, value.action, value.command)
    else await executeAfterSale(role, orderId, value.saleId, value.action, value.command)
    try { sessionStorage.removeItem(key) } catch { }
    if (!active || context !== identity()) return
    savePending(null); applyVisible.value = false; invalidate(); ElMessage.success('售后操作已提交'); emit('changed'); await load()
  } catch (failure) {
    if (!active || context !== identity()) return
    if (isDefiniteAfterSaleFailure(failure)) { savePending(null); invalidate(); await load(); emit('changed') }
    error.value = pending.value ? '结果尚未确认，请查询原操作或重试原方案' : failure.message || '售后操作失败'
  } finally { busy.value = '' }
}
async function recover() {
  if (busy.value || !pending.value) return
  const context = identity(), original = pending.value.command.requestNo, key = storageKey()
  busy.value = 'RECOVER'; error.value = ''
  try {
    const result = await (handlingActions.includes(pending.value.action) ? getAfterSaleHandlingRequest(props.order.id, original) : getAfterSaleRequest(props.role, props.order.id, original))
    if (result.data) { try { sessionStorage.removeItem(key) } catch { } }
    if (!active || context !== identity() || pending.value?.command.requestNo !== original) return
    if (result.data) { savePending(null); applyVisible.value = false; invalidate(); emit('changed'); await load() }
    else error.value = '原操作尚未提交，可按原请求重试'
  } catch (failure) { if (active && context === identity()) error.value = failure.message || '原操作查询失败' }
  finally { busy.value = '' }
}
function selectEvidence(id, selected) { form.evidenceFileIds = selected ? [...new Set([...form.evidenceFileIds, id])] : form.evidenceFileIds.filter(value => value !== id) }
async function uploadFile(event, requestNo = `upload-${crypto.randomUUID()}`) {
  const file = event.target.files?.[0]; event.target.value = ''
  if (!file || busy.value || pending.value) return
  const context = identity(); busy.value = 'UPLOAD'; error.value = ''; invalidate()
  try {
    const result = await uploadEvidence(props.order.id, file, requestNo)
    if (!active || context !== identity()) return
    selectEvidence(result.data.fileId, true); await load()
  } catch (failure) { if (active && context === identity()) { error.value = failure.message || '上传未确认，可选择原文件重试或删除草稿'; await load() } }
  finally { busy.value = '' }
}
async function removeEvidence(id) {
  if (busy.value || pending.value) return
  const context = identity(); busy.value = 'DELETE'
  try { await deleteEvidence(id); if (active && context === identity()) { selectEvidence(id, false); await load() } }
  catch (failure) { if (active && context === identity()) error.value = failure.message || '凭证删除失败，可按原编号重试' }
  finally { busy.value = '' }
}
async function showEvidence(id) {
  if (busy.value) return
  const context = identity(); busy.value = 'EVIDENCE'; error.value = ''; clearEvidence()
  try { const blob = await readEvidence(id); if (active && context === identity()) { evidenceUrl.value = URL.createObjectURL(blob); evidenceVisible.value = true } }
  catch (failure) { if (active && context === identity()) error.value = failure.message || '凭证读取失败' }
  finally { busy.value = '' }
}
function clearEvidence() { if (evidenceUrl.value) URL.revokeObjectURL(evidenceUrl.value); evidenceUrl.value = ''; evidenceVisible.value = false }
function changePage(value) { focusResolved = true; page.value = value; load() }
const timer = setInterval(() => { if (active && eligible.value && overview.value.enabled && !busy.value && !pending.value) load() }, 5000)
onUnmounted(() => { active = false; sequence++; generation++; clearInterval(timer); clearEvidence() })
</script>

<style scoped>
.after-sale-panel { padding: 24px; margin: 16px 0; border: 1px solid var(--el-border-color-light); border-radius: 16px; background: var(--el-bg-color, #fff); }
.panel-heading { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 16px; }.panel-heading h3 { margin: 0; }
.panel-heading > strong { min-width: 0; overflow-wrap: anywhere; }
.sale-record { padding: 20px 0; border-top: 1px solid var(--el-border-color-light); margin-top: 20px; }.panel-actions { display: flex; flex-wrap: wrap; gap: 10px; }
.muted { color: var(--el-text-color-secondary); margin-left: 12px; }.evidence-draft { display: flex; align-items: center; gap: 10px; }.evidence-image { display: block; max-width: 100%; max-height: 70vh; margin: auto; }
.handling-progress { padding: 12px 16px; margin: 12px 0; border-radius: 10px; background: var(--el-fill-color-light); }.handling-progress p { margin: 6px 0; }
.sale-record.focused { border-left: 3px solid var(--el-color-primary); padding-left: 16px; }
</style>
