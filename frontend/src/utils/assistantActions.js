export const CONFIRMABLE_ACTION_STATUSES = new Set(['PENDING_CONFIRMATION', 'RETRYABLE', 'EXECUTING'])

// 原提案重查不重发令牌；仅保留同一动作曾经收到的令牌，终态必须清除。
export function rememberAction(action, previous) {
  const sameAction = previous?.actionId === action.actionId && previous?.type === action.type
  return { ...action, confirmationToken: CONFIRMABLE_ACTION_STATUSES.has(action.status)
    ? action.confirmationToken || (sameAction ? previous.confirmationToken : null) || null
    : null }
}
