<template><router-link :to="scope === 'MERCHANT' ? '/merchant/messages' : '/app/messages'" class="chat-bell" :aria-label="`${scope === 'MERCHANT' ? '客户消息' : '商家消息'}，${count}条未读`"><el-badge :value="count" :hidden="!count" :max="99"><el-icon :size="19"><ChatDotRound /></el-icon></el-badge></router-link></template>
<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { ChatDotRound } from '@element-plus/icons-vue'
import { getMerchantChatUnread } from '@/api/merchantChat'
import { subscribeMerchantChat } from '@/utils/merchantChat'
import { hasRealAuthToken } from '@/utils/auth'
import { onSignedOut } from '@/utils/authSession'
const props = defineProps({ scope: { type: String, default: 'USER' } })
const count = ref(0)
let active = true, timer, unsubscribe, unsubscribeLogout, busy = false
async function refresh() {
  if (!active || busy || !hasRealAuthToken() || document.visibilityState !== 'visible') return
  busy = true
  try { const result = await getMerchantChatUnread(props.scope); if (active && result.code === 200) count.value = result.data }
  catch {} finally { busy = false }
}
function schedule() { timer = setTimeout(async () => { await refresh(); if (active) schedule() }, 30000) }
onMounted(() => { refresh(); schedule(); unsubscribe = subscribeMerchantChat(refresh); unsubscribeLogout = onSignedOut(() => { active=false; count.value=0; clearTimeout(timer) }); document.addEventListener('visibilitychange',refresh) })
onUnmounted(() => { active=false; clearTimeout(timer); unsubscribe?.(); unsubscribeLogout?.(); document.removeEventListener('visibilitychange',refresh) })
</script>
<style scoped>.chat-bell { display: inline-flex; align-items: center; justify-content: center; width: 36px; height: 36px; color: var(--gray-600); border-radius: 10px; }.chat-bell:hover { background: var(--el-color-primary-light-9); color: var(--el-color-primary); }</style>
