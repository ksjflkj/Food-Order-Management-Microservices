export function withdrawalProgress(row) {
  if (row.status === 'PENDING') return '待审核'
  if (row.status === 'REJECTED') return '已驳回'
  if (row.protocolVersion !== 2) return {
    PAID: '历史付款已核实',
    NOT_PAID: '历史未付款，待受控更正',
    DISCREPANCY: '历史付款存在差异'
  }[row.historyPaymentStatus] || '历史审核通过，付款待核实'
  return {
    READY: '审核通过，待办理出款',
    PROCESSING: '办理中',
    UNKNOWN: '付款结果待核实',
    SUCCEEDED: '已确认打款',
    FAILED: '出款失败，申请关闭',
    CANCELLED: '未出款终止'
  }[row.payoutStatus] || '付款状态待核查'
}

export function withdrawalReviewPayload(row, requestNo, reason, approve) {
  return {
    id: row.id,
    ...(row.protocolVersion === 2 ? { requestNo, expectedVersion: row.version } : {}),
    ...(approve ? { reason } : { rejectReason: reason })
  }
}

export const withdrawalQueues = [
  ['ALL', '全部提现'], ['PENDING_REVIEW', '待审核'], ['READY', '待办理'],
  ['PROCESSING', '办理中'], ['UNKNOWN', '结果待核实'], ['PENDING_EVIDENCE', '证据待复核'],
  ['OPEN_EXCEPTION', '异常待核查'], ['SUCCEEDED', '已确认打款'], ['FAILED', '确定失败'],
  ['CANCELLED', '未出款终止'], ['HISTORY', '历史核账'], ['HISTORY_UNVERIFIED', '历史付款待核实'],
  ['HISTORY_PAID', '历史付款已核实'], ['HISTORY_NOT_PAID', '历史未付款'], ['HISTORY_DISCREPANCY', '历史差异']
].map(([value, label]) => ({ value, label }))

export function withdrawalProgressTone(row) {
  if (row.status === 'REJECTED' || row.payoutStatus === 'FAILED') return 'danger'
  if (row.payoutStatus === 'SUCCEEDED' || row.historyPaymentStatus === 'PAID') return 'success'
  if (row.payoutStatus === 'CANCELLED') return 'info'
  return 'warning'
}

export function withdrawalExplanation(row) {
  if (row.status === 'REJECTED') return row.rejectReason || '审核已驳回，原占用按规则释放'
  if (row.payoutStatus === 'FAILED') return '已确认没有外部付款；原占用按追偿与释放规则处理，申请关闭'
  if (row.payoutStatus === 'CANCELLED') return '确认未开始且没有外部付款，原出款授权已终止'
  if (row.payoutStatus === 'UNKNOWN') return '继续核查同一原出款，资金保持冻结'
  if (row.payoutStatus === 'SUCCEEDED') return '独立复核已确认付款；实际付款与确认记账时间分别列示'
  return row.paymentExplanation || row.reviewReason || ''
}
