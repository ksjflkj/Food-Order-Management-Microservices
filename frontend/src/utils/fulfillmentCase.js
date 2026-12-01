export const fulfillmentWorkbenchEnabled = import.meta.env?.VITE_FULFILLMENT_EXCEPTION_WORKBENCH_ENABLED === 'true'
export const caseActions = Object.freeze({ UPDATE_ESTIMATE: '调整最新预计', CLAIM_EXCEPTION: '认领异常', RELEASE_EXCEPTION: '释放异常认领',
  TAKEOVER_EXCEPTION: '接管异常', FOLLOW_UP_EXCEPTION: '追加异常跟进', RESOLVE_ISSUE: '解决此问题', CONTACT_PICKUP: '登记自提联系',
  VERIFY_PICKUP_CONTACT: '回查聊天联系证据', PROPOSE_PICKUP_RESCHEDULE: '提出改约', CONFIRM_PICKUP_RESCHEDULE: '确认改约',
  REJECT_PICKUP_RESCHEDULE: '拒绝改约', CLAIM_PICKUP_CASE: '认领自提案件', RELEASE_PICKUP_CASE: '释放自提认领',
  TAKEOVER_PICKUP_CASE: '接管自提案件', RECORD_PICKUP_DISPOSITION: '登记餐品不可交付', RESTORE_PICKUP: '检查后恢复交付',
  LINK_FULFILLMENT_AFTER_SALE: '关联原售后', REFUND_FULFILLMENT_REMAINING: '裁决全部剩余退款', RECORD_FULFILLMENT_COMPENSATION: '登记独立补偿诉求' })
export const issueTypes = Object.freeze({ PREPARATION_DELAY: '出餐延误', DELIVERY_DELAY: '送达延误', UNABLE_TO_DELIVER: '无法交付',
  NOT_RECEIVED: '未收到餐品', PICKUP_UNCLAIMED: '自提未领取', OTHER: '其他履约问题' })
export const caseLabels = Object.freeze({ WAITING: '保留中', CONTACT_DUE: '待联系', FOLLOWING: '跟进中', MANUAL_REQUIRED: '待平台人工处理', CLOSED: '已关闭',
  ACTIVE: '持续跟踪', ENDED: '延误已结束', STOPPED: '跟踪已停止', MERCHANT: '商家', USER: '用户', ADMIN: '管理员', PLATFORM: '平台', UNDETERMINED: '责任待定',
  AVAILABLE: '餐品可交付', UNDELIVERABLE: '餐品不可交付', PENDING: '待用户确认', ACCEPTED: '用户已确认', REJECTED: '用户已拒绝', EXPIRED: '已过期', SUPERSEDED: '已被新提议替代',
  PHONE: '电话', CHAT: '聊天', NOT_REACHED: '未联系上', INFORMED: '已告知', WAITING_REPLY: '等待回复', USER_REQUESTED_RESCHEDULE: '用户提出改约意向',
  RECORDED_ONLY: '仅登记', PENDING_VERIFICATION: '待证据回查', VERIFIED: '证据已核验', REQUESTED: '已登记诉求', UNDER_REVIEW: '审核中', DECLINED: '未批准', REFERRED: '转原处理渠道',
  PROCESSING: '投递处理中', SUCCEEDED: '站内持久化成功', INVALID: '已失效', RESOLVED: '已解决', DONE: '已结束', FULL_REMAINING_REFUND: '全部剩余退款收尾', LEGAL_PICKUP: '已合法核销',
  PREPARATION: '出餐', PREPARING: '已进入制作', NOT_STARTED: '尚未开始制作', DELIVERY: '配送', PICKUP_CASE: '自提案件', ISSUE: '履约问题', DELAY: '延误', REFUND_COMPLETED: '原退款及资源已完成', FACT_CONFIRMED: '事实已确认', NO_FURTHER_ACTION: '无需后续操作', UNKNOWN: '责任不明' })
export const caseLabel = value => caseLabels[value] || issueTypes[value] || value || '—'
export const noticeLabels = Object.freeze({ PENDING: '待投递', PROCESSING: '投递处理中', SUCCEEDED: '站内持久化成功', INVALID: '已失效' })

export function fulfillmentTime(value, offset = false) {
  if (!value) return '尚无记录'
  if (!offset) return String(value).replace('T', ' ').slice(0, 19)
  const date = new Date(value)
  if (Number.isNaN(date.valueOf())) return '时间格式无效'
  return new Intl.DateTimeFormat('zh-CN', { timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false }).format(date)
}
export function offsetTime(value) {
  if (!value || !/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d$/.test(value) || Number.isNaN(Date.parse(`${value}+08:00`))) throw new Error('请填写完整时间（北京时间）')
  return `${value}+08:00`
}
export function exceptionTargets(order, history) {
  const items = []
  const detail = history.pickup?.detail || order.pickupCase?.detail
  if (detail) items.push({ type: 'PICKUP_CASE', id: detail.orderId, version: detail.rowVersion, claimedBy: detail.claimedBy, status: detail.stage, foodStatus: detail.foodStatus, label: `自提案件 · ${caseLabel(detail.stage)}` })
  for (const row of history.exceptions?.issues || []) items.push({ type: 'ISSUE', id: row.issueId, version: row.rowVersion, claimedBy: row.claimedBy, status: row.handlingStatus, platform: true, label: `问题 #${row.issueId} · ${caseLabel(row.issueType)}` })
  for (const row of history.exceptions?.delays || []) items.push({ type: 'DELAY', id: row.id, version: row.rowVersion, claimedBy: row.claimedBy, status: row.trackingStatus, platform: Boolean(row.escalatedAt), label: `延误 #${row.id} · ${caseLabel(row.phase)} · ${caseLabel(row.trackingStatus)}` })
  return items.map(row => ({ ...row, key: `${row.type}:${row.id}` }))
}
export function targetActions(allowed, target, role, userId) {
  return allowed.filter(action => {
    if (!caseActions[action]) return false
    if (action === 'UPDATE_ESTIMATE') return true
    if (!target) return false
    const pickup = action.includes('PICKUP')
    if (pickup && target.type !== 'PICKUP_CASE') return false
    if (action.includes('EXCEPTION') && target.type === 'PICKUP_CASE') return false
    if (action === 'RESOLVE_ISSUE' && target.type !== 'ISSUE') return false
    if (action === 'RESOLVE_ISSUE' && target.status === 'RESOLVED') return false
    if (action === 'RESTORE_PICKUP' && target.status !== 'MANUAL_REQUIRED') return false
    if (action === 'PROPOSE_PICKUP_RESCHEDULE' && (!['WAITING', 'CONTACT_DUE', 'FOLLOWING'].includes(target.status) || target.foodStatus !== 'AVAILABLE')) return false
    if (action === 'REFUND_FULFILLMENT_REMAINING' && (target.type === 'PICKUP_CASE' ? target.status !== 'MANUAL_REQUIRED' : ['RESOLVED', 'ENDED', 'STOPPED'].includes(target.status))) return false
    const claim = action.startsWith('CLAIM_'), takeover = action.startsWith('TAKEOVER_'), release = action.startsWith('RELEASE_')
    if ((claim || takeover || release) && action.includes('EXCEPTION') && (!target.platform || ['RESOLVED', 'ENDED', 'STOPPED'].includes(target.status))) return false
    if (claim) return role === 'ADMIN' && !target.claimedBy
    if (takeover) return role === 'ADMIN' && target.claimedBy && String(target.claimedBy) !== String(userId)
    if (role === 'ADMIN' && action === 'FOLLOW_UP_EXCEPTION' && ['RESOLVED', 'ENDED', 'STOPPED'].includes(target.status)) return true
    if (role === 'ADMIN') return String(target.claimedBy) === String(userId)
    return true
  })
}
function id(value, name) {
  const number = Number(value)
  if (!Number.isSafeInteger(number) || number <= 0) throw new Error(`请填写有效的${name}`)
  return number
}
export function caseCommand(action, form, target, pickup, preview, context = {}) {
  if (!form.reason?.trim()) throw new Error('请填写处理原因')
  const result = { reason: form.reason.trim() }
  if (action === 'UPDATE_ESTIMATE') {
    const ready = context.order?.preparationStatus === 'READY' ? context.promise?.estimatedReadyAt : offsetTime(form.readyAt)
    if (!ready) throw new Error('请刷新原预计时间后重试')
    return { ...result, estimatedReadyAt: ready, estimatedDeliveryAt: context.order?.fulfillmentMode === 'DELIVERY' ? offsetTime(form.deliveryAt) : null }
  }
  if (!target || !Number.isSafeInteger(target.version)) throw new Error('请刷新后选择处理目标')
  if (action.includes('EXCEPTION') || action === 'RESOLVE_ISSUE') {
    result.exception = { targetType: target.type, targetId: target.id, expectedVersion: target.version }
    if (action === 'FOLLOW_UP_EXCEPTION' && form.nextFollowupAt) result.exception.nextFollowupAt = offsetTime(form.nextFollowupAt)
    if (action === 'RESOLVE_ISSUE') {
      if (!form.basis?.trim()) throw new Error('请填写责任判断依据')
      Object.assign(result.exception, { resultCode: form.resultCode, liabilityType: form.liabilityType, responsibilityBasis: form.basis.trim() }); result.issueId = target.id
    }
  } else if (action.includes('PICKUP')) {
    result.pickup = { expectedVersion: target.version }
    if (action === 'CONTACT_PICKUP') {
      Object.assign(result.pickup, { channel: form.channel, contactResult: form.contactResult, contactedAt: offsetTime(form.contactedAt) })
      if (form.channel === 'CHAT') Object.assign(result.pickup, { conversationId: id(form.conversationId, '会话ID'), messageId: id(form.messageId, '消息ID') })
    }
    if (action === 'VERIFY_PICKUP_CONTACT') result.pickup.contactId = id(form.contactId, '联系记录ID')
    if (['PROPOSE_PICKUP_RESCHEDULE', 'RESTORE_PICKUP'].includes(action)) result.pickup.proposedDeadline = offsetTime(form.proposedDeadline)
    if (['CONFIRM_PICKUP_RESCHEDULE', 'REJECT_PICKUP_RESCHEDULE'].includes(action)) {
      const proposal = pickup?.proposals?.find(row => row.id === pickup.detail.currentProposalId && row.status === 'PENDING')
      if (!proposal) throw new Error('请刷新后查看当前待确认提议')
      Object.assign(result.pickup, { proposalId: proposal.id, proposalVersion: proposal.rowVersion })
    }
    if (action === 'RECORD_PICKUP_DISPOSITION') result.pickup.foodDisposition = 'UNDELIVERABLE'
    if (['RESTORE_PICKUP', 'RECORD_PICKUP_DISPOSITION'].includes(action)) {
      if (!form.basis?.trim()) throw new Error('请填写餐品检查或处置依据')
      result.pickup.basis = form.basis.trim()
      result.pickup.inspectedAt = offsetTime(form.inspectedAt)
    }
  } else {
    if (!form.basis?.trim()) throw new Error('请填写关联、裁决或补偿依据')
    result.resolution = { targetType: target.type, targetId: target.id, expectedVersion: target.version, basis: form.basis.trim() }
    if (action === 'LINK_FULFILLMENT_AFTER_SALE') result.resolution.afterSaleId = id(form.afterSaleId, '原售后ID')
    if (action === 'REFUND_FULFILLMENT_REMAINING') {
      if (!preview?.plan || !preview.confirmationDigest || preview.targetVersion !== target.version) throw new Error('请先获取当前目标的退款预览')
      Object.assign(result.resolution, { expectedAccountVersion: preview.plan.version, previewDigest: preview.confirmationDigest })
      result.expectedVersion = preview.plan.fulfillmentVersion
    }
    if (action === 'RECORD_FULFILLMENT_COMPENSATION') {
      if (!/^\d{1,8}(\.\d{1,2})?$/.test(String(form.compensationAmount)) || Number(form.compensationAmount) <= 0) throw new Error('请填写正数补偿金额，最多两位小数')
      Object.assign(result.resolution, { compensationAmount: form.compensationAmount, borneBy: form.borneBy, compensationStatus: form.compensationStatus })
    }
  }
  return result
}
