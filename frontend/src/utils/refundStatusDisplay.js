const REFUND_STATUS_TEXT = {
  NONE: '',
  PENDING: '退款审核中',
  REJECTED: '退款被拒绝',
  ARBITRATING: '平台仲裁中',
  PROCESSING: '退款处理中',
  REFUNDED: '退款已到账'
}

const REFUND_STATUS_TYPE = {
  PENDING: 'warning',
  REJECTED: 'danger',
  ARBITRATING: 'warning',
  PROCESSING: 'primary',
  REFUNDED: 'success'
}

const REFUND_STATUS_HINT = {
  PENDING: '请等待商家审核',
  REJECTED: '可查看拒绝原因并申请平台介入',
  ARBITRATING: '平台正在处理退款争议',
  PROCESSING: '款项正在原路退回',
  REFUNDED: '款项已原路退回'
}

export function isZeroAmountRefund(status, amount) {
  return ['REFUNDED', 'SUCCESS'].includes(status) && amount !== null && amount !== undefined && amount !== '' && Number(amount) === 0
}

export function formatRefundStatus(status, amount) {
  if (isZeroAmountRefund(status, amount)) return '零实付商品已处理'
  return REFUND_STATUS_TEXT[status] || status || ''
}

export function refundStatusTagType(status) {
  return REFUND_STATUS_TYPE[status] || 'info'
}

export function refundStatusHint(status, amount) {
  if (isZeroAmountRefund(status, amount)) return '原订单实付为零，仅处理商品与资源；具体进度请查看售后记录'
  return REFUND_STATUS_HINT[status] || ''
}

export function hasRefundState(status) {
  return Boolean(status && status !== 'NONE')
}
