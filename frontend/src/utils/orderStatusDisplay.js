const STATUS_TEXT = {
  PENDING_PAYMENT: '待支付',
  PAID: '已支付，等待接单',
  ACCEPTED: '商家备餐中',
  READY_FOR_RECEIPT: '待收货',
  RECEIVED: '已确认收货',
  REFUND_PENDING: '退款审核中',
  REFUND_REJECTED: '退款已驳回',
  REFUND_ARBITRATING: '仲裁中',
  ARBITRATION_REJECTED: '申诉已驳回',
  REFUNDED: '已退款',
  COMPLETED: '已完成',
  CANCELLED: '已取消'
}

const STATUS_TAG_TYPE = {
  PENDING_PAYMENT: 'warning',
  PAID: 'primary',
  ACCEPTED: 'primary',
  READY_FOR_RECEIPT: 'warning',
  RECEIVED: 'success',
  REFUND_PENDING: 'warning',
  REFUND_REJECTED: 'danger',
  REFUND_ARBITRATING: 'warning',
  ARBITRATION_REJECTED: 'danger',
  REFUNDED: 'info',
  COMPLETED: 'success',
  CANCELLED: 'info'
}

const EMPTY_DESC = {
  PENDING_PAYMENT: '待支付的',
  PAID: '已支付的',
  ACCEPTED: '商家接单的',
  READY_FOR_RECEIPT: '待收货的',
  RECEIVED: '已收货的',
  REFUND_PENDING: '退款中的',
  REFUND_REJECTED: '退款被驳回的',
  REFUND_ARBITRATING: '仲裁中的',
  ARBITRATION_REJECTED: '申诉被驳回的',
  REFUNDED: '已退款的',
  COMPLETED: '已完成的',
  CANCELLED: '取消的'
}

export function formatStatus(status) {
  return STATUS_TEXT[status] || status || '未知状态'
}

export function statusTagType(status) {
  return STATUS_TAG_TYPE[status] || 'info'
}

export function formatEmptyDesc(status) {
  return EMPTY_DESC[status] || ''
}

const MERCHANT_STATUS_TEXT = {
  PENDING_PAYMENT: '等待买家付款',
  PAID: '待接单',
  ACCEPTED: '出餐中',
  READY_FOR_RECEIPT: '已出餐',
  COMPLETED: '已完成',
  RECEIVED: '已完成',
  CANCELLED: '已取消',
  REFUNDED: '已退款'
}

export function formatMerchantOrderStatus(status) {
  return MERCHANT_STATUS_TEXT[status] || formatStatus(status)
}
