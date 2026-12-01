<template>
  <section aria-label="历史提现核账与异常处置" class="reconciliation-panel" v-loading="loading">
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <template v-if="detail">
      <div class="heading"><h3>{{ conclusionLabels[detail.conclusion] }} · {{ withdrawalProgress(detail.withdraw) }}</h3><el-button @click="load">刷新核账</el-button></div>
      <p>原提现 {{ detail.withdraw.id }} · 本金 ¥{{ money(detail.withdraw.amount) }} · 收款快照：{{ detail.withdraw.accountName }} / {{ detail.withdraw.accountNo }} / {{ detail.withdraw.bankName }}</p>
      <p v-if="detail.reclassified">原未付款本金已在当前账期重分类。后续办理请打开原提现的出款详情。</p>
      <el-descriptions :column="2" border>
        <el-descriptions-item label="逐单冻结 / 账户冻结">¥{{ money(detail.attributedHold) }} / ¥{{ money(detail.actualHold) }}</el-descriptions-item>
        <el-descriptions-item label="逐单已提现 / 账户已提现">¥{{ money(detail.attributedWithdrawn) }} / ¥{{ money(detail.actualWithdrawn) }}</el-descriptions-item>
        <el-descriptions-item label="资金归属及七池核验">{{ detail.balanced ? '一致' : '存在差异，须人工核查' }}</el-descriptions-item>
        <el-descriptions-item label="全门店未核实旧已通过单">{{ detail.unverifiedLegacyCount }}</el-descriptions-item>
        <el-descriptions-item label="原申请 / 原成功资金流水">{{ detail.originalApply?.id || '缺失' }} / {{ detail.originalSuccess?.id || '无' }}</el-descriptions-item>
        <el-descriptions-item label="原成功七池流水">{{ detail.originalSuccessLedger?.id || '无，须核查是否早于七池启用' }}</el-descriptions-item>
        <el-descriptions-item label="账户核查限制">{{ detail.restricted ? '限制中' : '无' }}{{ detail.manualHold ? '，含人工核查限制' : '' }}</el-descriptions-item>
        <el-descriptions-item label="核账批次">{{ detail.batchRef || '未配置' }}</el-descriptions-item>
        <el-descriptions-item label="备份恢复依据">{{ detail.backupRestoreRef || '未配置' }}</el-descriptions-item>
        <el-descriptions-item label="目标数据库身份">{{ detail.targetServerUuid }}</el-descriptions-item>
      </el-descriptions>
      <el-alert type="info" :closable="false" title="历史已付款只追加核账事实；确定未付款须先独立复核，再按原流水重分类。异常处置与账户解除限制各有独立依据和复核。" />
      <el-alert v-if="pending" type="warning" :closable="false" title="上次请求结果尚未确认，请先回查原请求。" />
      <el-button v-if="pending" :loading="busy" @click="recover">回查原请求</el-button>
      <el-form label-position="top" class="action-form">
        <el-form-item label="操作或独立复核依据"><el-input v-model="reason" type="textarea" maxlength="200" placeholder="填写原核查记录引用和依据，不复制完整银行账号" /></el-form-item>
        <el-checkbox v-if="allowed('reclassify-unpaid') && !detail.originalSuccessLedger" v-model="allowPreJournal">已确认原记录早于七池启用，逐单来源及账户基线已核验，采用原资金流水依据</el-checkbox>
        <div class="actions">
          <el-button v-for="action in actions" :key="action" :disabled="busy || !!pending" @click="performAction(action)">{{ actionLabels[action] }}</el-button>
          <el-button v-if="canReadRecipient" :disabled="busy || !!pending" @click="perform('recipient')">受控核查原收款信息</el-button>
        </div>
      </el-form>
      <el-alert v-if="recipient" type="info" :closable="true" @close="recipient = null" :title="`${recipient.accountName} / ${recipient.accountNo} / ${recipient.bankName}`" description="已留访问审计；刷新或关闭后清除完整信息。" />
      <el-collapse v-if="allowed('evidence')" v-model="expanded">
        <el-collapse-item title="登记核账或处置依据，等待另一名管理员复核" name="evidence">
          <el-form label-position="top" class="evidence-form">
            <el-form-item label="依据类型"><el-select v-model="form.evidenceType"><el-option v-if="detail.originalSuccess && (detail.withdraw.protocolVersion === 1 || detail.reclassified)" label="历史付款核账" value="HISTORY" /><el-option label="无效证据异常处置" value="EXCEPTION_RESOLUTION" /><el-option v-if="detail.restricted" label="账户限制解除" value="ACCOUNT_RELEASE" /></el-select></el-form-item>
            <template v-if="form.evidenceType === 'HISTORY'">
              <el-form-item label="主张"><el-select v-model="form.claim" @change="changeClaim"><el-option label="已付款" value="SUCCESS" /><el-option label="确定未付款" value="FAILURE" /><el-option label="尚未核实" value="UNKNOWN" /></el-select></el-form-item>
              <el-form-item label="实际渠道事实"><el-select v-model="form.channelResult"><el-option v-for="(label, value) in outcomeLabels" :key="value" :label="label" :value="value" /></el-select></el-form-item>
              <el-form-item label="渠道代码"><el-input v-model="form.channel" maxlength="80" /></el-form-item>
              <el-form-item label="平台付款账户引用"><el-input v-model="form.payerAccountRef" maxlength="100" /></el-form-item>
              <el-form-item label="渠道流水或核查引用"><el-input v-model="form.channelTransactionNo" maxlength="150" /></el-form-item>
              <el-form-item label="凭证金额（元）"><el-input v-model="form.amount" /></el-form-item>
              <el-form-item label="币种"><el-input v-model="form.currency" maxlength="3" /></el-form-item>
              <el-form-item label="凭证收款摘要"><el-input v-model="form.recipientDigest" maxlength="64" /></el-form-item>
              <el-form-item label="实际付款时间（上海时间，未付款留空）"><el-input v-model="form.paidTime" type="datetime-local" /></el-form-item>
            </template>
            <template v-else>
              <el-form-item v-if="form.evidenceType === 'EXCEPTION_RESOLUTION'" label="原异常 ID"><el-select v-model="form.exceptionId"><el-option v-for="item in detail.exceptions.filter(x => x.status === 'OPEN')" :key="item.id" :label="`${item.id} · ${item.reason}`" :value="item.id" /></el-select></el-form-item>
              <el-checkbox v-model="confirmed">有依据确认无未决或相反付款；部分付款及退汇须另行制定资金核账方案</el-checkbox>
            </template>
            <el-form-item label="可核查来源引用"><el-input v-model="form.sourceRef" maxlength="200" placeholder="私有核查记录引用，不填写完整账号" /></el-form-item>
          </el-form>
          <el-button type="primary" :disabled="busy || !!pending" @click="perform('evidence')">保存依据，等待独立复核</el-button>
        </el-collapse-item>
      </el-collapse>
      <h4>核账依据与独立复核</h4>
      <el-table :data="detail.evidence" aria-label="核账依据">
        <el-table-column prop="id" label="ID" width="75" />
        <el-table-column label="依据类型" min-width="140"><template #default="{ row }">{{ evidenceLabels[row.evidence_type] }}</template></el-table-column>
        <el-table-column label="原事实" min-width="230"><template #default="{ row }"><template v-if="row.evidence_type === 'HISTORY'">{{ row.claim }} / {{ outcomeLabels[row.channel_result] }}<br>{{ row.channel }} / {{ row.payer_account_ref }} / {{ row.channel_transaction_no }}<br>{{ row.currency }} {{ money(row.amount_cents / 100) }} · {{ time(row.paid_time) }}<br>收款摘要：{{ row.recipient_digest }}</template><span v-else>原异常 {{ row.exception_id || '-' }} · 账户版本 {{ row.expected_account_version }}</span></template></el-table-column>
        <el-table-column prop="source_ref" label="来源引用" min-width="150" />
        <el-table-column label="登记 / 复核人" width="130"><template #default="{ row }">{{ row.registered_by }} / {{ row.verified_by || '-' }}</template></el-table-column>
        <el-table-column label="结论与依据" min-width="150"><template #default="{ row }">{{ row.verdict }}<br>{{ row.verdict_reason }}</template></el-table-column>
        <el-table-column label="独立复核" width="145"><template #default="{ row }"><template v-if="row.canVerify"><el-button link :disabled="busy || !!pending" @click="perform('verify', { evidence: row, accept: true })">采信</el-button><el-button link :disabled="busy || !!pending" @click="perform('verify', { evidence: row, accept: false })">驳回依据</el-button></template><span v-else>{{ row.verdict === 'PENDING' ? '需另一名管理员' : '已复核' }}</span></template></el-table-column>
      </el-table>
      <p v-if="detail.hasMoreEvidence">展示最近 100 条依据，其余保留在原审计记录中。</p>
      <h4>原出款异常</h4>
      <el-table :data="detail.exceptions"><el-table-column prop="id" label="异常 ID" width="90" /><el-table-column prop="evidence_source" label="证据来源" width="110" /><el-table-column prop="evidence_id" label="原证据 ID" width="100" /><el-table-column prop="reason" label="原因" /><el-table-column prop="status" label="处置状态" width="110" /></el-table>
    </template>
  </section>
</template>

<script setup>
import { computed, onUnmounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { withdrawalProgress } from '@/utils/withdrawalProtocol'
import { getWithdrawReconciliation, actWithdrawReconciliation, getReconciliationRecipient, registerReconciliationEvidence, verifyReconciliationEvidence, getWithdrawAction } from '@/api/settlement'
import { getOrCreatePendingRequest, getPendingRequest, clearPendingRequest, isDefinitiveRequestFailure, isMissingRequestResult } from '@/utils/pendingRequestKey'
const props = defineProps({ withdrawId: { type: Number, required: true } })
const emit = defineEmits(['changed'])
const user = useUserStore()
const detail = ref(null), recipient = ref(null), error = ref(''), loading = ref(false), busy = ref(false), pending = ref(null)
const reason = ref(''), allowPreJournal = ref(false), confirmed = ref(false), expanded = ref([])
const form = reactive({ evidenceType: 'HISTORY', exceptionId: null, claim: 'SUCCESS', channelResult: 'PAID', channel: '', payerAccountRef: '', channelTransactionNo: '', amount: '', currency: 'CNY', recipientDigest: '', paidTime: '', sourceRef: '' })
let generation = 0
const storageKey = () => `foodorder:withdraw-reconciliation:${user.userInfo?.id || 'unresolved'}:${props.withdrawId}`
const allowed = action => detail.value?.allowedActions?.includes(action)
const actions = computed(() => (detail.value?.allowedActions || []).filter(a => !['recipient', 'evidence'].includes(a)))
const actionLabels = { 'adopt-pending': '纳管原待审核申请', 'reclassify-unpaid': '重分类原未付款本金', 'restrict-account': '保留账户核查限制' }
const conclusionLabels = { UNVERIFIED: '付款未核实', PAID: '历史付款已核实', NOT_PAID: '已核实未付款', DISCREPANCY: '付款存在差异' }
const evidenceLabels = { HISTORY: '历史付款核账', EXCEPTION_RESOLUTION: '无效证据异常处置', ACCOUNT_RELEASE: '账户限制解除' }
const canReadRecipient = computed(() => allowed('recipient') && (detail.value?.caseOwnerId === user.userInfo?.id || detail.value?.evidence?.some(e => e.canVerify)))
const outcomeLabels = { PAID: '已核实全额付款', NOT_PAID: '确定没有付款', UNKNOWN: '结果不明', ACCEPTED: '受理回执，尚未核实付款', PARTIAL_PAYMENT: '部分付款，须异常核查', RETURNED: '退汇，须异常核查' }
const money = value => Number(value || 0).toFixed(2)
const cents = value => money(Number(value || 0) / 100)
const time = value => value ? new Date(value).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false }) : '-'
async function load() {
  const current = ++generation, id = props.withdrawId
  recipient.value = null; loading.value = true; error.value = ''
  pending.value = getPendingRequest(storageKey(), { keepUntilResolved: true })
  try {
    const res = await getWithdrawReconciliation(id)
    if (current !== generation) return
    detail.value = res.data
    if (!(detail.value.originalSuccess && (detail.value.withdraw.protocolVersion === 1 || detail.value.reclassified)) && form.evidenceType === 'HISTORY') form.evidenceType = detail.value.restricted ? 'ACCOUNT_RELEASE' : 'EXCEPTION_RESOLUTION'
    if (!form.amount) form.amount = money(detail.value.withdraw.amount)
    if (!form.recipientDigest && detail.value.evidence.length) form.recipientDigest = detail.value.evidence[0].recipient_digest
  } catch (e) { if (current === generation) { detail.value = null; error.value = e.message || '核账详情加载失败' } }
  finally { if (current === generation) loading.value = false }
}
function changeClaim() {
  form.channelResult = { SUCCESS: 'PAID', FAILURE: 'NOT_PAID', UNKNOWN: 'UNKNOWN' }[form.claim]
  if (form.claim !== 'SUCCESS') form.paidTime = ''
}
function payload(kind, extra = {}) {
  if (!user.userInfo?.id) throw new Error('管理员身份尚未确认，请刷新后重试')
  const value = detail.value
  const body = { expectedVersion: value.version, reason: reason.value.trim(), batchRef: value.batchRef, backupRestoreRef: value.backupRestoreRef,
    originalApplyRecordId: value.originalApply?.id || null, originalSuccessRecordId: value.originalSuccess?.id || null, originalSuccessLedgerId: value.originalSuccessLedger?.id || null,
    expectedAccountVersion: value.accountVersion, expectedPayoutVersion: value.withdraw.version }
  if (!body.reason) throw new Error('请填写本次核对或复核依据')
  if (kind === 'action') body.allowPreJournalSource = allowPreJournal.value
  if (kind === 'recipient') body.evidenceId = value.caseOwnerId === user.userInfo?.id ? null : value.evidence.find(e => e.canVerify)?.id
  if (kind === 'evidence') {
    if (!form.sourceRef.trim()) throw new Error('请填写可核查的来源引用')
    if (form.evidenceType === 'HISTORY') Object.assign(body, { ...form, amount: String(form.amount), paidTime: form.paidTime ? `${form.paidTime.length === 16 ? form.paidTime + ':00' : form.paidTime}+08:00` : null })
    else Object.assign(body, { evidenceType: form.evidenceType, exceptionId: form.evidenceType === 'EXCEPTION_RESOLUTION' ? form.exceptionId : null,
      sourceRef: form.sourceRef, confirmedNoUnresolvedPayment: confirmed.value })
  }
  if (kind === 'verify') Object.assign(body, { accept: extra.accept, expectedEvidenceVersion: extra.evidence.row_version })
  return { kind, action: extra.action || null, evidenceId: extra.evidence?.id || null, body }
}
async function execute(operation, requestNo, id) {
  const data = { ...operation.body, requestNo }
  if (operation.kind === 'recipient') return getReconciliationRecipient(id, data)
  if (operation.kind === 'evidence') return registerReconciliationEvidence(id, data)
  if (operation.kind === 'verify') return verifyReconciliationEvidence(id, operation.evidenceId, data)
  return actWithdrawReconciliation(id, operation.action, data)
}
async function submit(operation, requestNo, key, id, current) {
  const res = await execute(operation, requestNo, id)
  clearPendingRequest(key, requestNo)
  if (id !== props.withdrawId || current !== generation) return
  pending.value = null
  if (operation.kind === 'recipient') { recipient.value = res.data; form.recipientDigest = res.data.recipientDigest }
  else { ElMessage.success(res.data?.evidenceVerdict === 'CONFLICT' ? '差异依据已保留，继续核账' : '核账操作已记录'); await load(); emit('changed') }
}
async function perform(kind, extra = {}) {
  if (busy.value || pending.value || !detail.value) return
  busy.value = true
  const key = storageKey()
  const id = props.withdrawId, current = generation
  let requestNo
  try {
    const operation = payload(kind, extra)
    if (kind === 'verify' && extra.accept) await ElMessageBox.confirm('请核对证据来源、原收款快照和账户未决事项。历史付款复核只追加结论；解限依据须确认全账户没有未决付款或差异。', '独立核账复核')
    if (kind === 'action' && extra.action === 'reclassify-unpaid') await ElMessageBox.confirm(`将原已提现 ¥${money(detail.value.withdraw.amount)} 转为本单冻结。原成功流水 ${operation.body.originalSuccessRecordId} 保留，调整记入当前账期。`, '确认原本金重分类')
    if (id !== props.withdrawId || current !== generation) return
    requestNo = await getOrCreatePendingRequest(key, operation, { prefix: 'withdraw-recon', persistPayload: true, keepUntilResolved: true })
    if (id !== props.withdrawId || current !== generation) return
    pending.value = getPendingRequest(key, { keepUntilResolved: true })
    await submit(operation, requestNo, key, id, current)
  } catch (e) {
    if (e !== 'cancel' && e !== 'close') {
      if (requestNo && isDefinitiveRequestFailure(e)) clearPendingRequest(key, requestNo)
      if (id === props.withdrawId && current === generation) { pending.value = getPendingRequest(key, { keepUntilResolved: true }); error.value = e.message || '操作结果未确认，请回查原请求' }
    }
  } finally { busy.value = false }
}
const performAction = action => perform('action', { action })
async function recover() {
  const saved = pending.value
  if (!saved?.payload || busy.value || !user.userInfo?.id) return
  busy.value = true; const key = storageKey(), id = props.withdrawId, current = generation
  try {
    if (saved.payload.kind === 'recipient') await submit(saved.payload, saved.requestKey, key, id, current)
    else {
      try { await getWithdrawAction(id, saved.requestKey); clearPendingRequest(key, saved.requestKey); if (id === props.withdrawId && current === generation) { pending.value = null; await load(); emit('changed') } }
      catch (e) { if (!isMissingRequestResult(e)) throw e; if (id !== props.withdrawId || current !== generation) return; await submit(saved.payload, saved.requestKey, key, id, current) }
    }
  } catch (e) {
    if (isDefinitiveRequestFailure(e)) clearPendingRequest(key, saved.requestKey)
    if (id === props.withdrawId && current === generation) { await load(); if (id === props.withdrawId && key === storageKey()) error.value = e.message || '原请求结果仍未确认' }
  } finally { busy.value = false }
}
watch(() => [props.withdrawId, user.userInfo?.id], () => {
  detail.value = null; recipient.value = null; reason.value = ''; allowPreJournal.value = false; confirmed.value = false
  Object.assign(form, { evidenceType: 'HISTORY', exceptionId: null, claim: 'SUCCESS', channelResult: 'PAID', channel: '', payerAccountRef: '', channelTransactionNo: '', amount: '', currency: 'CNY', recipientDigest: '', paidTime: '', sourceRef: '' })
  void load()
}, { immediate: true })
onUnmounted(() => { generation++; recipient.value = null })
</script>

<style scoped>
.reconciliation-panel { min-width: 0; }
.heading, .actions { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; }
.heading { justify-content: space-between; }
.action-form, .evidence-form { margin: 18px 0; }
.evidence-form { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 16px; }
p { overflow-wrap: anywhere; }
.el-alert { margin: 12px 0; }
</style>
