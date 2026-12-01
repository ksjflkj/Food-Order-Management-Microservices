const CENT = 0.01

function toMoneyFloor(value) {
  const amount = Number(value || 0)
  if (!Number.isFinite(amount) || amount <= 0) return 0
  return Math.floor(amount * 100) / 100
}

export function getWithdrawAmountBounds(availableBalance) {
  const max = toMoneyFloor(availableBalance)
  if (max < CENT) {
    return { min: 0, max: 0, disabled: true }
  }
  return { min: CENT, max, disabled: false }
}

export function normalizeWithdrawAmount(amount, availableBalance) {
  const bounds = getWithdrawAmountBounds(availableBalance)
  if (bounds.disabled) return 0
  return Math.min(toMoneyFloor(amount), bounds.max)
}

export function canSubmitWithdraw({
  merchantId,
  amount,
  availableBalance,
  accountName,
  accountNo,
  bankName
} = {}) {
  const bounds = getWithdrawAmountBounds(availableBalance)
  const withdrawAmount = Number(amount || 0)
  return Boolean(
    merchantId &&
    !bounds.disabled &&
    withdrawAmount >= bounds.min &&
    withdrawAmount <= bounds.max &&
    String(accountName || '').trim() &&
    String(accountNo || '').trim() &&
    String(bankName || '').trim()
  )
}
