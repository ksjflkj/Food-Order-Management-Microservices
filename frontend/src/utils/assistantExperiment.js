const CONVERSATION_PATTERN = /^[A-Za-z0-9_-]{1,64}$/

export function experimentConversationKey(userId) {
  return `foodorder:assistant-experiment:${String(userId)}:USER`
}

export function loadExperimentConversation(storage, userId, createId) {
  const key = experimentConversationKey(userId)
  try {
    const saved = storage.getItem(key)
    if (saved && CONVERSATION_PATTERN.test(saved)) return saved
  } catch { /* 禁用存储时仍可使用当前会话。 */ }
  const conversationId = createId()
  saveExperimentConversation(storage, userId, conversationId)
  return conversationId
}

export function saveExperimentConversation(storage, userId, conversationId) {
  if (!CONVERSATION_PATTERN.test(conversationId)) throw new Error('实验会话编号不合法')
  try { storage.setItem(experimentConversationKey(userId), conversationId) } catch { /* 当前会话仍可使用。 */ }
}
