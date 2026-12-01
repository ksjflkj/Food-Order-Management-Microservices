const META = {
  DRAFT: { label: '草稿', type: 'info' },
  PENDING_REVIEW: { label: '待审核', type: 'warning' },
  REJECTED: { label: '已驳回', type: 'danger' },
  APPROVED: { label: '审核通过·预热中', type: 'warning' },
  READY: { label: '即将开始', type: 'primary' },
  RUNNING: { label: '进行中', type: 'success' },
  ENDED: { label: '已结束', type: 'info' },
  CANCELLED: { label: '已取消', type: 'info' },
  TERMINATED: { label: '紧急终止', type: 'danger' }
}

const SUCCESS_AUDIT_ACTIONS = new Set([
  'CREATE', 'UPDATE', 'SUBMIT', 'APPROVE', 'WARMUP_SUCCESS', 'START', 'END'
])
const WARNING_AUDIT_ACTIONS = new Set(['WITHDRAW'])
const DANGER_AUDIT_ACTIONS = new Set(['REJECT', 'CANCEL', 'WARMUP_FAILED', 'TERMINATE'])

const AUDIT_ACTION_MAP = {
  CREATE: '创建活动',
  UPDATE: '修改活动',
  SUBMIT: '提交审核',
  WITHDRAW: '撤回审核',
  APPROVE: '审核通过',
  REJECT: '审核驳回',
  WARMUP_SUCCESS: '缓存预热完成',
  WARMUP_FAILED: '缓存预热失败',
  START: '秒杀正式开抢',
  END: '秒杀自然结束',
  CANCEL: '取消活动',
  TERMINATE: '紧急终止活动'
}

const OPERATOR_ROLE_MAP = {
  MERCHANT: '商家',
  ADMIN: '平台管理',
  SYSTEM: '系统自动化',
  USER: '用户'
}

const WARMUP_STATUS_MAP = {
  SUCCESS: { label: '缓存已预热', type: 'success' },
  FAILED: { label: '预热失败', type: 'danger' },
  PENDING: { label: '预热中', type: 'warning' },
  NOT_WARMED: { label: '未预热', type: 'info' }
}

export const getSeckillStatusMeta = status => META[status] || { label: status || '未知', type: 'info' }
export const formatSeckillStatus = status => META[status]?.label || status || '-'

export const formatSeckillAuditAction = action => AUDIT_ACTION_MAP[action] || action || '-'
export const formatOperatorRole = role => OPERATOR_ROLE_MAP[role] || role || '-'
export const formatWarmupStatus = status => WARMUP_STATUS_MAP[status] || { label: status || '-', type: 'info' }

export const formatStatusTransition = (fromStatus, toStatus) => {
  if (!fromStatus && !toStatus) return ''
  const from = fromStatus ? (META[fromStatus]?.label || fromStatus) : '初始创建'
  const to = toStatus ? (META[toStatus]?.label || toStatus) : '-'
  return `${from} → ${to}`
}

export const canMerchantEdit = status => ['DRAFT', 'REJECTED'].includes(status)
export const canMerchantSubmit = canMerchantEdit
export const canMerchantWithdraw = status => status === 'PENDING_REVIEW'
export const canMerchantCancel = status => ['DRAFT', 'REJECTED'].includes(status)
export const canAdminReview = status => status === 'PENDING_REVIEW'
export const canAdminTerminate = status => ['APPROVED', 'READY', 'RUNNING'].includes(status)

export const getSeckillAuditType = action => {
  if (SUCCESS_AUDIT_ACTIONS.has(action)) return 'success'
  if (WARNING_AUDIT_ACTIONS.has(action)) return 'warning'
  if (DANGER_AUDIT_ACTIONS.has(action)) return 'danger'
  return 'info'
}

export const getEffectiveSeckillStatus = (activity, now = Date.now()) => {
  const status = activity?.status
  if (!['READY', 'RUNNING'].includes(status)) return status

  const endTime = new Date(activity?.endTime).getTime()
  if (Number.isFinite(endTime) && now >= endTime) return 'ENDED'

  const startTime = new Date(activity?.startTime).getTime()
  if (status === 'READY' && Number.isFinite(startTime) && now >= startTime) return 'RUNNING'

  return status
}

export const getCountdown = (target, now = Date.now()) => {
  const milliseconds = Math.max(0, new Date(target).getTime() - now)
  const totalSeconds = Math.floor(milliseconds / 1000)
  const hours = Math.floor(totalSeconds / 3600)
  const minutes = Math.floor((totalSeconds % 3600) / 60)
  const seconds = totalSeconds % 60
  const pad = value => String(value).padStart(2, '0')
  return {
    expired: milliseconds <= 0,
    totalSeconds,
    text: `${pad(hours)}:${pad(minutes)}:${pad(seconds)}`
  }
}
