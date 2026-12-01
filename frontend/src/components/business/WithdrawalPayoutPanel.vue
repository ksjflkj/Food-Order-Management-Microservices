<template>
  <section aria-label="提现办理与付款复核" class="payout-panel" v-loading="loading">
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <template v-if="detail">
      <div class="heading"><h3>{{ withdrawalProgress(detail.withdraw) }}</h3><el-button @click="load">刷新原出款</el-button></div>
      <p>原出款号：{{ detail.withdraw.payoutNo }} · 本金 ¥{{ money(detail.withdraw.amount) }} · 经办人 {{ detail.handlerId || '尚未认领' }}</p>
      <p>收款快照：{{ detail.withdraw.accountName }} · {{ detail.withdraw.accountNo }} · {{ detail.withdraw.bankName }}</p>
      <p>实际付款时间：{{ time(detail.paidTime) }}；确认记账时间：{{ time(detail.confirmedTime) }}</p>
      <p v-if="detail.withdraw.payoutStatus === 'UNKNOWN'">首次进入待核实：{{ time(detail.unknownSince) }}。继续核查原付款记录，保留冻结。</p>
      <p v-if="detail.holdOutcome === 'RELEASED'">实际追偿抵扣 ¥{{ cents(detail.offsetCents) }}；留待恢复资金 ¥{{ cents(detail.reservedCents) }}。</p>
      <el-alert v-if="detail.openExceptionCount" type="warning" :closable="false" title="此单存在未解决异常。请单独核账，不能通过普通确认、释放或再次付款处理差异。" />
      <el-alert v-if="pending" type="warning" :closable="false" title="上次请求结果尚未确认。请先回查原请求。" />
      <el-button v-if="pending" :loading="busy" @click="recover">回查原请求</el-button>

      <el-form label-position="top" class="action-form">
        <el-form-item label="本次操作或复核依据"><el-input v-model="reason" type="textarea" maxlength="200" show-word-limit placeholder="填写核对依据，不复制完整银行账号" /></el-form-item>
        <template v-if="allowed('start')">
          <el-form-item label="付款渠道"><el-select v-model="startChannel" @change="startPayer = ''"><el-option v-for="channel in Object.keys(detail.startAccounts)" :key="channel" :label="channel" :value="channel" /></el-select></el-form-item>
          <el-form-item label="平台付款账户引用"><el-select v-model="startPayer"><el-option v-for="payer in detail.startAccounts[startChannel] || []" :key="payer" :label="payer" :value="payer" /></el-select></el-form-item>
          <el-alert type="warning" :closable="false" title="先让系统成功记录开始办理，再在实际渠道按原出款号核对并办理。系统不代办银行转账。" />
        </template>
        <el-checkbox v-if="allowed('takeover')" v-model="checkedOriginal">已核查原渠道付款记录，接管后继续核查同一出款，不再次转账</el-checkbox>
        <el-checkbox v-if="allowed('cancel-before-start')" v-model="noExternalPayment">已确认此单未开始办理且没有任何外部付款</el-checkbox>
        <div class="actions">
          <el-button v-for="action in actions" :key="action" :disabled="busy || !!pending" @click="performAction(action)">{{ actionLabels[action] }}</el-button>
          <el-button v-if="allowed('recipient')" :disabled="busy || !!pending" @click="perform('recipient')">受控查看原收款信息</el-button>
        </div>
      </el-form>
      <el-alert v-if="recipient" type="info" :closable="true" @close="recipient = null" :title="`${recipient.accountName} · ${recipient.accountNo} · ${recipient.bankName}`" description="本次查看已审计。刷新或关闭后清除完整收款信息。" />

      <el-collapse v-if="allowed('evidence')" v-model="expanded">
        <el-collapse-item title="登记付款结果依据（登记本身不改变资金）" name="evidence">
          <el-form label-position="top" class="evidence-form">
            <el-form-item label="结果主张"><el-select v-model="form.claim" @change="changeClaim"><el-option label="成功付款" value="SUCCESS" /><el-option label="确定未付款" value="FAILURE" /><el-option label="结果未知" value="UNKNOWN" /></el-select></el-form-item>
            <el-form-item label="渠道事实"><el-select v-model="form.channelResult"><el-option v-for="(label, value) in outcomeLabels" :key="value" :label="label" :value="value" /></el-select></el-form-item>
            <el-form-item label="实际渠道和付款账户引用"><el-input :model-value="`${detail.channel || '-'} / ${detail.payerAccountRef || '-'}`" readonly /></el-form-item>
            <el-form-item label="渠道流水或核查引用"><el-input v-model="form.channelTransactionNo" maxlength="150" /></el-form-item>
            <el-form-item label="实际凭证金额（元）"><el-input v-model="form.amount" /></el-form-item>
            <el-form-item label="币种"><el-input v-model="form.currency" maxlength="3" /></el-form-item>
            <el-form-item label="收款快照摘要"><el-input v-model="form.recipientDigest" maxlength="64" placeholder="受控查看原收款信息后取得；差异证据保留其真实摘要" /></el-form-item>
            <el-form-item label="实际付款时间（上海时间，确定未付款时留空）"><el-input v-model="form.paidTime" type="datetime-local" /></el-form-item>
            <el-form-item label="可核查证据来源引用"><el-input v-model="form.sourceRef" maxlength="200" placeholder="私有渠道记录引用，不填写完整账号或公开附件地址" /></el-form-item>
          </el-form>
          <el-button type="primary" :disabled="busy || !!pending" @click="perform('evidence')">保存结果依据，等待独立复核</el-button>
        </el-collapse-item>
      </el-collapse>

      <h4>付款依据与独立复核</h4>
      <el-table :data="detail.evidence" aria-label="提现付款依据">
        <el-table-column prop="id" label="证据 ID" width="90" />
        <el-table-column label="主张/渠道事实" min-width="155"><template #default="{ row }">{{ row.claim }} / {{ outcomeLabels[row.channelResult] || row.channelResult }}</template></el-table-column>
        <el-table-column label="金额" width="110"><template #default="{ row }">{{ row.currency }} {{ money(row.amount) }}</template></el-table-column>
        <el-table-column prop="channelTransactionNo" label="渠道流水引用" min-width="140" />
        <el-table-column prop="sourceRef" label="证据来源引用" min-width="150" />
        <el-table-column label="登记/复核人" width="135"><template #default="{ row }">{{ row.registeredBy }} / {{ row.verifiedBy || '-' }}</template></el-table-column>
        <el-table-column prop="verdict" label="复核结论" width="110" />
        <el-table-column prop="verdictReason" label="复核依据" min-width="140" />
        <el-table-column label="复核" width="160"><template #default="{ row }"><template v-if="row.canVerify"><el-button link :disabled="busy || !!pending" @click="perform('verify', { evidence: row, accept: true })">采信</el-button><el-button link :disabled="busy || !!pending" @click="perform('verify', { evidence: row, accept: false })">驳回证据</el-button></template><span v-else>{{ row.verdict === 'PENDING' ? '需另一名管理员' : '已复核' }}</span></template></el-table-column>
      </el-table>
      <p v-if="detail.hasMoreEvidence">当前仅展示最近 100 条依据。旧证据保留于原审计记录。</p>
    </template>
  </section>
</template>

<script setup>
import { computed, onUnmounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { withdrawalProgress } from '@/utils/withdrawalProtocol'
import { getMerchantPayout, actMerchantPayout, getPayoutRecipient, registerPayoutEvidence, verifyPayoutEvidence, getWithdrawAction } from '@/api/settlement'
import { getOrCreatePendingRequest, getPendingRequest, clearPendingRequest, isDefinitiveRequestFailure, isMissingRequestResult } from '@/utils/pendingRequestKey'
const props = defineProps({ withdrawId: { type: Number, required: true } })
const emit = defineEmits(['changed'])
const user = useUserStore()
const detail = ref(null), recipient = ref(null), error = ref(''), loading = ref(false), busy = ref(false), pending = ref(null)
const reason = ref(''), startChannel = ref(''), startPayer = ref(''), noExternalPayment = ref(false), checkedOriginal = ref(false), expanded = ref([])
const form = reactive({ claim: 'SUCCESS', channelResult: 'PAID', channelTransactionNo: '', amount: '', currency: 'CNY', recipientDigest: '', paidTime: '', sourceRef: '' })
let generation = 0
const storageKey = () => `foodorder:payout:${user.userInfo?.id || 'unresolved'}:${props.withdrawId}`
const allowed = action => detail.value?.allowedActions?.includes(action)
const actions = computed(() => (detail.value?.allowedActions || []).filter(a => !['recipient', 'evidence'].includes(a)))
const actionLabels = { claim: '认领办理', release: '释放认领', start: '记录开始办理', takeover: '核查接管原出款', 'cancel-before-start': '终止未出款授权', 'mark-unknown': '记录结果待核实' }
const outcomeLabels = { PAID: '已核实全额付款', NOT_PAID: '确定没有付款', UNKNOWN: '结果不明', ACCEPTED: '受理回执，尚未核实付款', PARTIAL_PAYMENT: '部分付款，须异常核查', RETURNED: '退汇，须异常核查' }
const money = value => Number(value || 0).toFixed(2)
const cents = value => money(Number(value || 0) / 100)
const time = value => value ? new Date(value).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false }) : '-'
async function load() {
  const current = ++generation, id = props.withdrawId
  recipient.value = null; loading.value = true; error.value = ''
  pending.value = getPendingRequest(storageKey(), { keepUntilResolved: true })
  try {
    const res = await getMerchantPayout(id)
    if (current !== generation) return
    detail.value = res.data
    if (!form.amount) form.amount = money(detail.value.withdraw.amount)
    if (!form.recipientDigest && detail.value.evidence.length) form.recipientDigest = detail.value.evidence[0].recipientDigest
  } catch (e) { if (current === generation) { detail.value = null; error.value = e.message || '原出款加载失败' } }
  finally { if (current === generation) loading.value = false }
}
function changeClaim() {
  form.channelResult = { SUCCESS: 'PAID', FAILURE: 'NOT_PAID', UNKNOWN: 'UNKNOWN' }[form.claim]
  if (form.claim !== 'SUCCESS') form.paidTime = ''
}
function payload(kind, extra = {}) {
  if (!user.userInfo?.id) throw new Error('管理员身份尚未确认，请刷新后重试')
  const body = { payoutNo: detail.value.withdraw.payoutNo, expectedVersion: detail.value.withdraw.version, reason: reason.value.trim() }
  if (!body.reason) throw new Error('请填写本次核对或复核依据')
  if (kind === 'action' && extra.action === 'start' && (!startChannel.value || !startPayer.value)) throw new Error('请选择实际付款渠道和平台付款账户引用')
  if (kind === 'evidence' && (!form.channelTransactionNo.trim() || !form.sourceRef.trim() || !form.recipientDigest.trim())) throw new Error('请填写渠道核查引用、证据来源及收款快照摘要')
  if (kind === 'evidence' && form.claim === 'SUCCESS' && !form.paidTime) throw new Error('成功付款依据需要实际付款时间')
  if (kind === 'action') Object.assign(body, { channel: startChannel.value || null, payerAccountRef: startPayer.value || null, confirmedNoExternalPayment: noExternalPayment.value, checkedOriginalPayout: checkedOriginal.value })
  if (kind === 'evidence') Object.assign(body, { ...form, amount: String(form.amount), channel: detail.value.channel, payerAccountRef: detail.value.payerAccountRef, paidTime: form.paidTime ? `${form.paidTime.length === 16 ? form.paidTime + ':00' : form.paidTime}+08:00` : null })
  if (kind === 'verify') Object.assign(body, { accept: extra.accept, expectedEvidenceVersion: extra.evidence.version })
  return { kind, action: extra.action || null, evidenceId: extra.evidence?.id || null, body }
}
async function execute(operation, requestNo, id) {
  const data = { ...operation.body, requestNo }
  if (operation.kind === 'recipient') return getPayoutRecipient(id, data)
  if (operation.kind === 'evidence') return registerPayoutEvidence(id, data)
  if (operation.kind === 'verify') return verifyPayoutEvidence(id, operation.evidenceId, data)
  return actMerchantPayout(id, operation.action, data)
}
async function submit(operation, requestNo, key, id, current) {
  const res = await execute(operation, requestNo, id)
  clearPendingRequest(key, requestNo)
  if (id !== props.withdrawId || current !== generation) return
  pending.value = null
  if (operation.kind === 'recipient') { recipient.value = res.data; form.recipientDigest = res.data.recipientDigest }
  else { ElMessage.success(res.data?.evidenceVerdict === 'CONFLICT' ? '依据已保留，进入异常核查' : '原出款操作已记录'); await load(); emit('changed') }
}
async function perform(kind, extra = {}) {
  if (busy.value || pending.value || !detail.value) return
  busy.value = true
  const key = storageKey()
  const id = props.withdrawId, current = generation
  let requestNo
  try {
    const operation = payload(kind, extra)
    if (kind === 'verify' && extra.accept) await ElMessageBox.confirm('采信会根据凭证确认成功、确定失败或未知。确认已核查原渠道与收款快照，并且与登记人不同。', '独立付款复核')
    if (id !== props.withdrawId || current !== generation) return
    requestNo = await getOrCreatePendingRequest(key, operation, { prefix: 'payout', persistPayload: true, keepUntilResolved: true })
    if (id !== props.withdrawId || current !== generation) return
    if (id === props.withdrawId && current === generation) pending.value = getPendingRequest(key, { keepUntilResolved: true })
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
  detail.value = null; recipient.value = null; reason.value = ''; startChannel.value = ''; startPayer.value = ''; noExternalPayment.value = false; checkedOriginal.value = false
  Object.assign(form, { claim: 'SUCCESS', channelResult: 'PAID', channelTransactionNo: '', amount: '', currency: 'CNY', recipientDigest: '', paidTime: '', sourceRef: '' })
  void load()
}, { immediate: true })
onUnmounted(() => { generation++; recipient.value = null })
</script>

<style scoped>
.payout-panel { min-width: 0; }
.heading, .actions { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; }
.heading { justify-content: space-between; }
.action-form, .evidence-form { margin: 18px 0; }
.evidence-form { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 16px; }
p { overflow-wrap: anywhere; }
.el-alert { margin: 12px 0; }
</style>
