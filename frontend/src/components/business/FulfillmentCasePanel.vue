<template>
  <div class="case-panel">
    <div class="case-heading"><h4>承诺与实际进度</h4><span>时间均为北京时间</span></div>
    <el-alert v-if="!promise?.enrolled" title="未纳入新承诺规则，缺失承诺不表示按时" type="info" :closable="false" />
    <template v-else>
      <p>规则 {{ promise.ruleVersion }} · 来源 {{ promise.source }} · 原时区 {{ promise.sourceZone }}</p>
      <table class="promise-table"><thead><tr><th>阶段</th><th>原承诺</th><th>最新预计</th><th>实际</th></tr></thead><tbody>
        <tr><th>出餐</th><td>{{ time(promise.promisedReadyAt, true) }}</td><td>{{ time(promise.estimatedReadyAt, true) }}</td><td>{{ time(order.readyTime) }}</td></tr>
        <tr v-if="order.fulfillmentMode === 'DELIVERY'"><th>送达</th><td>{{ time(promise.promisedDeliveryAt, true) }}</td><td>{{ time(promise.estimatedDeliveryAt, true) }}</td><td>{{ time(order.deliveredTime) }}</td></tr>
      </tbody></table>
    </template>
    <article v-for="delay in history.exceptions?.delays || []" :key="delay.id" class="case-record">
      <strong>{{ caseLabel(delay.phase) }}延误 #{{ delay.id }} · {{ caseLabel(delay.trackingStatus) }}</strong>
      <p>原到期 {{ time(delay.originalDueAt, true) }} · 发现 {{ time(delay.detectedAt, true) }} · 结束 {{ time(delay.endedAt, true) }}</p>
      <p>处理：{{ caseLabel(delay.handlingStatus) }} · 认领人 {{ delay.claimedBy || '待认领' }} · 下次跟进 {{ time(delay.nextFollowupAt, true) }}</p><p>{{ delay.lastNote }}</p>
    </article>
    <article v-if="pickup?.detail" class="case-record">
      <h4>自提保留与联系 · {{ caseLabel(pickup.detail.stage) }}</h4>
      <p>最初截止：{{ time(pickup.detail.originalDeadline, true) }} · 当前截止：{{ time(pickup.detail.effectiveDeadline, true) }}</p>
      <p>{{ caseLabel(pickup.detail.foodStatus) }} · 认领人 {{ pickup.detail.claimedBy || '待认领' }} · 已登记联系 {{ pickup.detail.contactCount }} 次</p>
      <p v-if="pickup.rule">规则 {{ pickup.rule.ruleVersion }} · 初始保留 {{ pickup.rule.retentionSeconds }} 秒 · 最长保留 {{ pickup.rule.maxRetentionSeconds }} 秒</p>
      <p v-if="pickup.detail.manualReason">人工处理原因：{{ pickup.detail.manualReason }}</p>
      <p v-if="pickup.detail.closedReason">关闭原因：{{ caseLabel(pickup.detail.closedReason) }}</p>
      <el-alert v-if="currentProposal" :title="`待核对改约：保留至 ${time(currentProposal.proposedDeadline, true)}；确认有效期至 ${time(currentProposal.expiresAt, true)}`" type="warning" :closable="false" />
      <div v-if="role === 'USER' && currentProposal && !disabled" class="proposal-actions"><el-button v-if="extended.includes('CONFIRM_PICKUP_RESCHEDULE')" @click="chooseProposal('CONFIRM_PICKUP_RESCHEDULE')">核对并确认改约</el-button><el-button v-if="extended.includes('REJECT_PICKUP_RESCHEDULE')" @click="chooseProposal('REJECT_PICKUP_RESCHEDULE')">核对并拒绝改约</el-button></div>
      <p>打开聊天或拨打电话后，请根据实际情况登记；联系意向须由用户在订单页面确认改约。</p>
      <router-link v-if="role !== 'ADMIN'" :to="role === 'USER' ? '/app/messages' : '/merchant/messages'">打开现有聊天</router-link>
      <details><summary>联系、改约及处置记录（各最近 100 项）</summary>
        <p v-for="contact in pickup.contacts" :key="`contact-${contact.id}`">联系 #{{ contact.id }} · {{ time(contact.contactedAt, true) }} · {{ caseLabel(contact.channel) }} · {{ caseLabel(contact.contactResult) }} · {{ caseLabel(contact.verificationStatus) }} · {{ contact.note }}
          <router-link v-if="contact.conversationId && role !== 'ADMIN'" :to="`${role === 'USER' ? '/app' : '/merchant'}/messages/${contact.conversationId}`">查看引用会话 #{{ contact.conversationId }} / 消息 #{{ contact.messageId }}</router-link>
        </p>
        <p v-for="proposal in pickup.proposals" :key="`proposal-${proposal.id}`">改约 #{{ proposal.id }} · {{ caseLabel(proposal.status) }} · 提议截止 {{ time(proposal.proposedDeadline, true) }} · 确认有效期 {{ time(proposal.expiresAt, true) }} · {{ proposal.reason }}</p>
        <p v-for="event in pickup.events" :key="`event-${event.id}`">{{ time(event.createdAt, true) }} · {{ actionLabels[event.action] || caseActions[event.action] || event.action }} · {{ event.actorType }} #{{ event.actorId }} · {{ event.reason }} · {{ event.basis }}<span v-if="event.inspectedAt"> · 实物检查 {{ time(event.inspectedAt, true) }}</span></p>
      </details>
    </article>
    <article v-if="resolution?.progress" class="case-record">
      <h4>原售后联动进度</h4>
      <p>剩余商品 {{ resolution.progress.remainingQuantity }} 件 · 商品 ¥{{ money(resolution.progress.goodsRemaining) }} · 包装 ¥{{ money(resolution.progress.packagingRemaining) }} · 配送 ¥{{ money(resolution.progress.deliveryRemaining) }}</p>
      <p>资源恢复：{{ resolution.progress.resourcesCompleted ? '已完成' : '尚无完成记录' }} · 全部剩余退款收尾：{{ resolution.progress.fullRemainingRefundCompleted ? '已完成' : '尚未完成' }}</p>
      <p v-if="resolution.progress.activeAfterSaleId">已有活动售后 #{{ resolution.progress.activeAfterSaleId }}，请继续原申请。</p>
      <p v-for="link in resolution.links" :key="link.id">{{ link.afterSaleNo }} · {{ afterSaleLabels[link.status] || link.status }} · 用户退款 ¥{{ money(link.userRefund) }} · 补贴撤回 ¥{{ money(link.platformSubsidyWithdrawal) }} · 资源 {{ link.resourceCompleted ? '已完成' : '待恢复' }} · 待处理效果 {{ link.pendingEffects }} 项
        <router-link :to="salePath(link.afterSaleId)">查看原售后</router-link>
      </p>
      <details><summary>独立补偿诉求（登记不表示付款）</summary><p v-for="item in resolution.compensations" :key="item.id">{{ time(item.createdAt, true) }} · ¥{{ money(item.requestedAmount) }} · {{ caseLabel(item.borneBy) }}承担 · {{ caseLabel(item.status) }} · {{ item.basis }}</p></details>
    </article>
    <div v-if="!disabled && extended.length" class="case-record">
      <h4>履约异常处理</h4>
      <el-form ref="formElement" label-position="top" class="case-form" @submit.prevent="submit">
        <el-form-item v-if="targets.length" label="处理目标"><el-select v-model="targetKey" aria-label="处理目标"><el-option v-for="row in targets" :key="row.key" :label="row.label" :value="row.key" /></el-select></el-form-item>
        <el-form-item label="操作"><el-select v-model="action" aria-label="异常处理操作"><el-option v-for="value in actions" :key="value" :label="caseActions[value]" :value="value" /></el-select><p v-if="!actions.length">当前目标没有可执行操作，请核对认领状态或刷新。</p></el-form-item>
        <template v-if="action">
          <p v-if="target">目标版本 {{ target.version }} · 认领人 {{ target.claimedBy || '待认领' }}；服务端将再次核对身份和版本。</p>
          <el-form-item label="处理原因"><el-input v-model="form.reason" maxlength="500" type="textarea" aria-label="异常处理原因" /></el-form-item>
          <template v-if="action === 'UPDATE_ESTIMATE'">
            <el-form-item v-if="order.preparationStatus !== 'READY'" label="最新预计出餐"><el-date-picker v-model="form.readyAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" aria-label="最新预计出餐" /></el-form-item>
            <el-form-item v-if="order.fulfillmentMode === 'DELIVERY'" label="最新预计送达"><el-date-picker v-model="form.deliveryAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" aria-label="最新预计送达" /></el-form-item>
          </template>
          <el-form-item v-if="action === 'FOLLOW_UP_EXCEPTION'" label="下次跟进（承担跟进时必填；仅追加记录时留空）"><el-date-picker v-model="form.nextFollowupAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" /></el-form-item>
          <template v-if="action === 'RESOLVE_ISSUE'">
            <el-form-item label="处理结果"><el-select v-model="form.resultCode"><el-option v-for="value in ['FACT_CONFIRMED', 'NO_FURTHER_ACTION', 'OTHER', 'REFUND_COMPLETED']" :key="value" :label="caseLabel(value)" :value="value" /></el-select></el-form-item>
            <el-form-item label="责任方"><el-select v-model="form.liabilityType"><el-option v-for="value in ['MERCHANT', 'USER', 'PLATFORM', 'UNKNOWN']" :key="value" :label="caseLabel(value)" :value="value" /></el-select></el-form-item>
          </template>
          <template v-if="action === 'CONTACT_PICKUP'">
            <el-form-item label="联系渠道"><el-select v-model="form.channel"><el-option label="电话" value="PHONE" /><el-option v-if="role === 'MERCHANT'" label="聊天" value="CHAT" /></el-select></el-form-item>
            <el-form-item label="实际联系结果"><el-select v-model="form.contactResult"><el-option v-for="value in ['NOT_REACHED', 'INFORMED', 'WAITING_REPLY', 'USER_REQUESTED_RESCHEDULE']" :key="value" :label="caseLabel(value)" :value="value" /></el-select></el-form-item>
            <el-form-item label="实际联系时间"><el-date-picker v-model="form.contactedAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" /></el-form-item>
            <template v-if="form.channel === 'CHAT'"><el-form-item label="原会话ID"><el-input v-model="form.conversationId" inputmode="numeric" /></el-form-item><el-form-item label="原消息ID"><el-input v-model="form.messageId" inputmode="numeric" /></el-form-item></template>
          </template>
          <el-form-item v-if="action === 'VERIFY_PICKUP_CONTACT'" label="待回查联系记录ID"><el-select v-model="form.contactId"><el-option v-for="row in (pickup?.contacts || []).filter(row => row.channel === 'CHAT' && row.verificationStatus === 'PENDING_VERIFICATION')" :key="row.id" :label="`联系 #${row.id}`" :value="row.id" /></el-select></el-form-item>
          <el-form-item v-if="['PROPOSE_PICKUP_RESCHEDULE', 'RESTORE_PICKUP'].includes(action)" label="拟保留截止（北京时间）"><el-date-picker v-model="form.proposedDeadline" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" /></el-form-item>
          <el-form-item v-if="['RESTORE_PICKUP', 'RECORD_PICKUP_DISPOSITION'].includes(action)" label="实际检查或处置时间"><el-date-picker v-model="form.inspectedAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" /></el-form-item>
          <el-alert v-if="['CONFIRM_PICKUP_RESCHEDULE', 'REJECT_PICKUP_RESCHEDULE'].includes(action) && currentProposal" :title="`本次仅处理提议 #${currentProposal.id}，截止 ${time(currentProposal.proposedDeadline, true)}`" type="warning" :closable="false" />
          <el-form-item v-if="action === 'LINK_FULFILLMENT_AFTER_SALE'" label="同订单原售后ID"><el-input v-model="form.afterSaleId" inputmode="numeric" /></el-form-item>
          <template v-if="action === 'RECORD_FULFILLMENT_COMPENSATION'">
            <el-form-item label="诉求金额（元）"><el-input v-model="form.compensationAmount" inputmode="decimal" /></el-form-item>
            <el-form-item label="承担方"><el-select v-model="form.borneBy"><el-option v-for="value in borneOptions" :key="value" :label="caseLabel(value)" :value="value" /></el-select></el-form-item>
            <el-form-item label="登记状态"><el-select v-model="form.compensationStatus"><el-option v-for="value in (role === 'ADMIN' ? ['REQUESTED', 'UNDER_REVIEW', 'DECLINED', 'REFERRED'] : ['REQUESTED'])" :key="value" :label="caseLabel(value)" :value="value" /></el-select></el-form-item>
          </template>
          <el-form-item v-if="needsBasis" label="责任、检查或处置依据"><el-input v-model="form.basis" maxlength="500" type="textarea" aria-label="处置依据" /></el-form-item>
          <template v-if="action === 'REFUND_FULFILLMENT_REMAINING'">
            <el-button :loading="previewing" @click="previewRefund">获取原售后剩余退款预览</el-button>
            <div v-if="preview" class="refund-preview"><p v-if="preview.activeAfterSaleId">已有活动售后 #{{ preview.activeAfterSaleId }}。<router-link :to="salePath(preview.activeAfterSaleId)">继续原申请</router-link></p>
              <template v-if="preview.plan"><p>用户退款 ¥{{ money(preview.plan.userRefund) }} · 补贴撤回 ¥{{ money(preview.plan.platformSubsidyWithdrawal) }} · 商家调整 ¥{{ money(preview.plan.merchantAdjustment) }}</p><p>商品 ¥{{ money(preview.plan.goodsRefund) }} · 包装 ¥{{ money(preview.plan.packagingRefund) }} · 配送 ¥{{ money(preview.plan.deliveryRefund) }}</p><p>资源阶段 {{ caseLabel(preview.plan.resourceStage) }} · 库存处理 {{ preview.plan.restoreStock ? '按原售后恢复' : '不恢复' }} · 共 {{ preview.plan.items?.length || 0 }} 项原明细</p><p v-for="item in preview.plan.items" :key="item.orderItemId">原商品项 #{{ item.orderItemId }} · 数量 {{ item.quantity }}</p><el-checkbox v-model="confirmed">已核对原售后金额、资源阶段和裁决依据，确认提交全部剩余退款</el-checkbox></template>
            </div>
          </template>
          <el-alert v-if="error" :title="error" type="warning" :closable="false" />
          <el-button type="primary" native-type="submit" :disabled="previewing || (action === 'REFUND_FULFILLMENT_REMAINING' && (!preview?.plan || !confirmed))">{{ caseActions[action] }}</el-button>
        </template>
      </el-form>
    </div>
    <details v-if="history.estimateChanges?.length || history.exceptions"><summary>预计变更、异常跟进和通知记录</summary>
      <p v-for="row in history.estimateChanges" :key="`estimate-${row.id || row.requestNo}`">{{ time(row.createdAt, true) }} · {{ row.reason }} · 出餐 {{ time(row.readyAt, true) }} · 送达 {{ time(row.deliveryAt, true) }}</p>
      <p v-for="row in history.exceptions?.issues || []" :key="`issue-${row.issueId}`">问题 #{{ row.issueId }} · {{ caseLabel(row.issueType) }} · {{ caseLabel(row.handlingStatus) }} · 认领人 {{ row.claimedBy || '待认领' }} · {{ caseLabel(row.resultCode) }} · {{ row.responsibilityBasis }}</p>
      <p v-for="row in history.exceptions?.followups || []" :key="`follow-${row.id}`">{{ time(row.createdAt, true) }} · {{ caseLabel(row.targetType) }} #{{ row.targetId }} · {{ caseActions[row.action] || row.action }} · {{ row.reason }} · 下次跟进 {{ time(row.nextFollowupAt, true) }}</p>
      <p v-for="row in history.exceptions?.notices || []" :key="`notice-${row.id}`">通知 #{{ row.id }} · {{ caseLabel(row.targetType) }} #{{ row.targetId }} · {{ row.phase }} · 第 {{ row.sequenceNo }} 次 · {{ noticeLabels[row.status] || row.status }} · 站内持久化 {{ time(row.persistedAt, true) }}</p><p>站内持久化、外部送达和用户已读各自记录。</p>
    </details>
  </div>
</template>

<script setup>
import { computed, nextTick, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { parseTokenPayload } from '@/utils/auth'
import { previewFulfillmentRefund } from '@/api/orderFulfillment'
import { actionLabels } from '@/utils/orderFulfillment'
import { caseActions, caseLabel, noticeLabels, exceptionTargets, targetActions, caseCommand, fulfillmentTime as time } from '@/utils/fulfillmentCase'
import { afterSaleLabels } from '@/utils/afterSale'
const props = defineProps({ order: { type: Object, required: true }, role: { type: String, required: true }, history: { type: Object, required: true }, appliedRequestNo: String, disabled: Boolean })
const emit = defineEmits(['execute']), route = useRoute()
const targetKey = ref(''), action = ref(''), preview = ref(null), previewing = ref(false), confirmed = ref(false), error = ref('')
const formElement = ref(null)
const emptyForm = () => ({ reason: '', basis: '', readyAt: null, deliveryAt: null, nextFollowupAt: null, channel: 'PHONE', contactResult: 'NOT_REACHED', contactedAt: null,
  conversationId: '', messageId: '', contactId: null, proposedDeadline: null, inspectedAt: null, afterSaleId: '', resultCode: 'FACT_CONFIRMED', liabilityType: 'UNKNOWN', compensationAmount: '', borneBy: props.role === 'MERCHANT' ? 'MERCHANT' : 'UNDETERMINED', compensationStatus: 'REQUESTED' })
const form = reactive(emptyForm())
const promise = computed(() => props.history.promise || props.order.fulfillmentPromise)
const pickup = computed(() => props.history.pickup || props.order.pickupCase)
const resolution = computed(() => props.history.resolution || props.order.fulfillmentResolution)
const currentProposal = computed(() => pickup.value?.proposals?.find(row => row.id === pickup.value.detail.currentProposalId && row.status === 'PENDING'))
const targets = computed(() => exceptionTargets(props.order, props.history))
const target = computed(() => targets.value.find(row => row.key === targetKey.value))
const extended = computed(() => (props.order.allowedFulfillmentActions || []).filter(value => caseActions[value]))
const actions = computed(() => targetActions(extended.value, target.value, props.role, parseTokenPayload()?.userId))
const borneOptions = computed(() => props.role === 'USER' ? ['UNDETERMINED'] : props.role === 'MERCHANT' ? ['MERCHANT'] : ['UNDETERMINED', 'MERCHANT', 'PLATFORM'])
const needsBasis = computed(() => ['RESOLVE_ISSUE', 'RECORD_PICKUP_DISPOSITION', 'RESTORE_PICKUP', 'LINK_FULFILLMENT_AFTER_SALE', 'REFUND_FULFILLMENT_REMAINING', 'RECORD_FULFILLMENT_COMPENSATION'].includes(action.value))
const snapshot = () => JSON.stringify([props.order.id, props.role, props.order.fulfillmentRowVersion, target.value, form, action.value, props.disabled])
const money = value => Number(value || 0).toFixed(2)
const salePath = id => ({ path: `/${props.role === 'USER' ? 'app' : props.role.toLowerCase()}/orders/${props.order.id}`, query: { afterSaleId: id } })
let generation = 0, active = true
async function chooseProposal(value) {
  targetKey.value = `PICKUP_CASE:${pickup.value.detail.orderId}`
  await nextTick()
  if (!props.disabled && actions.value.includes(value)) { action.value = value; formElement.value?.$el?.scrollIntoView({ block: 'start', behavior: 'smooth' }) }
}
watch([() => props.order.id, () => props.role], () => { Object.assign(form, emptyForm()); targetKey.value = `${route.query.targetType || ''}:${route.query.targetId || ''}` }, { immediate: true })
watch(() => props.appliedRequestNo, value => { if (value) Object.assign(form, emptyForm()) })
watch(targets, rows => { if (!rows.some(row => row.key === targetKey.value)) targetKey.value = rows[0]?.key || '' }, { immediate: true })
watch(actions, values => { if (!values.includes(action.value)) action.value = values[0] || '' }, { immediate: true })
watch(snapshot, () => { generation++; preview.value = null; confirmed.value = false; error.value = '' })
async function previewRefund() {
  if (previewing.value || props.disabled) return
  previewing.value = true; preview.value = null; confirmed.value = false; error.value = ''
  const context = snapshot(), request = ++generation
  try {
    if (!target.value || !form.basis.trim()) throw new Error('请选择处理目标并填写裁决依据')
    const response = await previewFulfillmentRefund(props.order.id, { targetType: target.value.type, targetId: target.value.id, expectedVersion: target.value.version, basis: form.basis.trim() })
    if (active && request === generation && context === snapshot()) preview.value = response.data
  } catch (failure) { if (active && request === generation) error.value = failure.message || '退款预览失败，请刷新订单后重试' }
  finally { if (active) previewing.value = false }
}
function submit() {
  if (props.disabled || previewing.value || !actions.value.includes(action.value)) return
  try {
    if (action.value === 'REFUND_FULFILLMENT_REMAINING' && !confirmed.value) throw new Error('请先核对退款预览并确认')
    const command = caseCommand(action.value, form, target.value, pickup.value, preview.value, { order: props.order, promise: promise.value })
    emit('execute', action.value, command); error.value = ''
  } catch (failure) { error.value = failure.message }
}
onUnmounted(() => { active = false; generation++; preview.value = null })
</script>

<style scoped>
.case-heading { display: flex; align-items: center; justify-content: space-between; gap: 16px; }.case-heading span { color: var(--el-text-color-secondary); font-size: 13px; }
.promise-table { width: 100%; border-collapse: collapse; margin: 16px 0; }.promise-table th, .promise-table td { padding: 12px; text-align: left; border-bottom: 1px solid var(--el-border-color-light); }
.case-record { padding: 16px 0; border-top: 1px solid var(--el-border-color-light); margin-top: 16px; overflow-wrap: anywhere; }.case-record p, details p { line-height: 1.8; }
.case-form { max-width: 780px; }.case-form .el-select { width: 100%; }.refund-preview { padding: 16px; background: var(--el-fill-color-light); margin: 12px 0; }.refund-preview .el-checkbox { height: auto; white-space: normal; }a { color: var(--el-color-primary); margin-left: 8px; }details { margin: 16px 0; }
.proposal-actions { display: flex; gap: 12px; margin: 12px 0; }
</style>
