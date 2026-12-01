export const settlementPoolLabels = Object.freeze({ pending: '待结算', available: '可提现', afterSale: '售后冻结', withdrawHold: '提现冻结', debt: '待追偿', withdrawn: '已提现', earned: '累计应得' })
const eventLabels = Object.freeze({ D_BASELINE: '完成收入', C_BASELINE: '完成收入', D_RELEASE: '到期释放', D_RESERVE_RELEASE: '追偿抵扣与释放', D_HOLD_FREEZE: '售后冻结', C_HOLD_FREEZE: '售后冻结', D_HOLD_RELEASE: '售后释放', C_HOLD_RELEASE: '售后释放', D_ADJUSTMENT: '售后净调整', C_ADJUSTMENT: '售后净调整', ORDER_SETTLE: '订单结算', ORDER_REFUND: '退款冲回', WITHDRAW_APPLY: '申请提现', WITHDRAW_SUCCESS: '已提现记账', WITHDRAW_REJECT: '提现驳回', WITHDRAW_FAILED: '确定未付款，关闭并处理冻结', WITHDRAW_CANCELLED: '未出款终止并处理冻结', WITHDRAW_RECLASSIFY: '历史未付款本金转入提现冻结' })
export function settlementEventText(value) { return eventLabels[value] || value || '—' }
export function settlementRuleLabel(value) {
  if (/^D2_86400_\d+_\d+$/.test(value || '')) return `商品收入计佣 ${Number(value.split('_')[2]) / 100}% · 完成后24小时`
  if (/^D1_\d+_\d+$/.test(value || '')) return '历史总收入计佣'
  return value || '—'
}
export function centsText(value) {
  if (value === null || value === undefined || !Number.isSafeInteger(Number(value))) return '—'
  return (Number(value) / 100).toFixed(2)
}
export function statementBalances(value) {
  try { const data = typeof value === 'string' ? JSON.parse(value) : value; return data && Object.keys(settlementPoolLabels).every(key => Number.isSafeInteger(data[key])) ? data : null } catch { return null }
}
export function createSettlementRequestGuard() { let revision = 0; return { next: () => ++revision, current: id => id === revision } }
