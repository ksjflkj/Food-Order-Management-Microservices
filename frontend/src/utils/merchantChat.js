export function merchantPhoneLink(value) {
  const raw = String(value || '').trim()
  if (!/^[+\d\s()-]+$/.test(raw)) return null
  const phone = raw.replace(/[\s()-]/g, '')
  return /^\+?\d{3,30}$/.test(phone) ? `tel:${phone}` : null
}

export function mergeMerchantMessages(current, incoming) {
  const messages = new Map(current.map(message => [String(message.seq), message]))
  for (const message of incoming) messages.set(String(message.seq), message)
  return [...messages.values()].sort((a, b) => Number(a.seq) - Number(b.seq))
}

export function merchantChatRoute(bizType, id) {
  if (!/^[1-9]\d*$/.test(String(id))) return ''
  if (bizType === 'MERCHANT_CHAT_USER') return `/app/messages/${id}`
  if (bizType === 'MERCHANT_CHAT_MERCHANT') return `/merchant/messages/${id}`
  return ''
}

const listeners = new Set()
export function notifyMerchantChatChanged() { for (const listener of listeners) listener() }
export function subscribeMerchantChat(callback) { listeners.add(callback); return () => listeners.delete(callback) }
