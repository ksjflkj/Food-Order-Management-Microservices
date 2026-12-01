const blockingRefunds = new Set(['PENDING', 'ARBITRATING', 'PROCESSING', 'REFUNDED'])
const terminal = new Set(['COMPLETED', 'RECEIVED', 'REFUNDED', 'CANCELLED'])
export const fulfillmentLabels = Object.freeze({ NOT_STARTED: '待制作', PREPARING: '制作中', READY: '已出餐',
  NOT_READY: '待出餐', WAIT_DISPATCH: '待配送', DELIVERING: '配送中', DELIVERED: '已送达', WAIT_PICKUP: '待自提', PICKED_UP: '已取餐' })
export const actionLabels = Object.freeze({ ACCEPT: '接单', START: '开始制作', READY: '完成出餐', DISPATCH: '开始配送',
  DELIVER: '标记送达', PICKUP: '核销自提', CONFIRM: '确认收货', REJECT: '拒单并退款', REPORT_ISSUE: '报告履约异常',
  RESOLVE_ISSUE: '解决争议', REISSUE_CODE: '重新签发自提码', AUTO_CONFIRM: '送达超时确认', PICKUP_REMINDER: '自提超时提醒' })

export function fulfillmentHint(order) {
  if (order?.fulfillmentVersion !== 1 || terminal.has(order.status)) return ''
  if (order.openIssueCount > 0) return '履约异常尚未解决，请等待处理后再完成订单'
  if (order.preparationStatus === 'NOT_STARTED' && order.status === 'ACCEPTED') return '商家已接单，等待开始制作'
  if (order.preparationStatus === 'PREPARING') return '餐品正在制作，出餐后将更新履约进度'
  return ({ WAIT_DISPATCH: '餐品已出餐，等待商家开始配送', DELIVERING: '餐品配送中，请等待送达',
    DELIVERED: '商家已标记送达，请核对餐品后确认收货', WAIT_PICKUP: '餐品已出餐，到店后展示自提码，由商家核销完成订单' })[order.deliveryStatus] || ''
}

export function fulfillmentActions(order, role) {
  if (Array.isArray(order?.allowedFulfillmentActions)) return order.allowedFulfillmentActions.filter(action => action !== 'RESOLVE_ISSUE')
  if (order?.fulfillmentVersion !== 1 || terminal.has(order.status)) return []
  const available = ['REPORT_ISSUE']
  if (blockingRefunds.has(order.refundStatus)) return available
  if (role === 'MERCHANT') {
    if (order.status === 'PAID' && (!order.refundStatus || order.refundStatus === 'NONE')) available.push('ACCEPT', 'REJECT')
    if (order.status === 'ACCEPTED' && order.preparationStatus === 'NOT_STARTED') available.push('START', 'REJECT')
    if (order.status === 'ACCEPTED' && order.preparationStatus === 'PREPARING') available.push('READY')
    if (order.deliveryStatus === 'WAIT_DISPATCH') available.push('DISPATCH')
    if (order.deliveryStatus === 'DELIVERING') available.push('DELIVER')
    if (order.deliveryStatus === 'WAIT_PICKUP' && order.openIssueCount === 0) available.push('PICKUP')
  } else if (role === 'USER') {
    if (order.deliveryStatus === 'WAIT_PICKUP') available.push('REISSUE_CODE')
    if (order.deliveryStatus === 'DELIVERED' && order.openIssueCount === 0) available.push('CONFIRM')
  }
  return available
}

export function safePendingFulfillment(action, command) {
  const { pickupCode, ...safe } = command
  return { action, command: safe }
}
