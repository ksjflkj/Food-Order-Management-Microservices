<template>
  <div class="merchant-chat-page aux-polish" :class="{ 'portal-container': scope === 'USER' }">
    <header class="chat-heading"><div><h1>{{ scope === 'USER' ? '商家消息' : '客户消息' }}</h1><p>咨询与订单沟通，商家暂未回复时可以留言。</p></div><el-button @click="retry">刷新</el-button></header>
    <div v-if="error" class="chat-alert"><el-alert :title="error" type="warning" :closable="false" /><el-button @click="retry">重新加载会话</el-button></div>
    <div class="chat-layout">
      <aside class="conversations">
        <div class="filters">
          <el-select v-if="scope === 'MERCHANT'" v-model="merchantId" placeholder="全部门店" clearable @change="reloadList">
            <el-option v-for="shop in shops" :key="shop.id" :value="shop.id" :label="shop.shopName" />
          </el-select>
          <el-checkbox v-model="unreadOnly" @change="reloadList">仅未读</el-checkbox>
          <p>未读消息 {{ unread }}</p>
        </div>
        <el-empty v-if="!error && !conversations.length && !listLoading" description="暂无会话，在线聊天可能尚未开放" :image-size="70" />
        <button v-for="chat in conversations" :key="chat.id" class="conversation" :class="{ active: String(chat.id) === String(route.params.id) }" @click="select(chat.id)">
          <strong>{{ chat.shopName }}</strong><span v-if="chat.unreadCount" class="unread">{{ chat.unreadCount }}</span>
          <small>{{ chat.orderNo ? `订单 ${chat.orderNo}` : '店铺咨询' }}{{ scope === 'MERCHANT' ? ` · 会话 #${chat.id}` : '' }}</small>
        </button>
        <el-button v-if="moreConversations" :loading="listLoading" @click="loadList(true)">更多会话</el-button>
      </aside>
      <section class="chat-room" v-loading="roomLoading">
        <template v-if="selected">
          <header class="room-heading"><strong>{{ selected.shopName }}{{ scope === 'MERCHANT' ? ` · 客户会话 #${selected.id}` : '' }}</strong><p v-if="selected.orderId">关联订单 {{ selected.orderNo }} <router-link :to="`${scope === 'USER' ? '/app' : '/merchant'}/orders/${selected.orderId}`">查看订单</router-link></p></header>
          <div ref="messageArea" class="messages" aria-label="聊天记录" @scroll="readScrolledMessages">
            <el-button v-if="moreHistory" :loading="historyLoading" @click="loadHistory">加载更早消息</el-button>
            <el-empty v-if="!messages.length" description="还没有消息，发送文字开始沟通" :image-size="60" />
            <article v-for="message in messages" :key="message.seq" class="message" :class="{ own: message.senderSide === scope }">
              <small>{{ message.senderSide === scope ? '我' : scope === 'USER' ? '商家' : '客户' }} · {{ message.createTime?.replace('T', ' ') }}</small>
              <p>{{ message.body }}</p>
              <small v-if="message.senderSide === scope">{{ Number(message.seq) <= Number(scope === 'USER' ? selected.merchantReadSeq : selected.userReadSeq) ? '已读' : '已发送' }}</small>
            </article>
          </div>
          <footer class="composer">
            <el-alert v-if="pending" title="正在确认原消息结果，请使用原消息重试，避免重复发送。" type="warning" :closable="false" />
            <p v-if="!selected.sendAllowed" class="muted">当前会话仅可查阅，聊天发送尚未开放或门店接待状态已变更。</p>
            <el-input v-model="draft" type="textarea" :rows="3" maxlength="1000" show-word-limit placeholder="输入文字，退款诉求请在订单中申请售后" :disabled="!!pending || !selected.sendAllowed" />
            <div class="send-row"><span class="muted">聊天沟通不改变售后处理期限。</span><el-button v-if="pending" :loading="sending" @click="resolvePending">确认原消息</el-button><el-button type="primary" :loading="sending" :disabled="(!draft.trim() && !pending) || (!selected.sendAllowed && !pending)" @click="send">{{ pending ? '重试原消息' : '发送' }}</el-button></div>
          </footer>
        </template>
        <el-empty v-else-if="!error" description="选择一个会话查看消息" />
      </section>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import * as api from '@/api/merchantChat'
import { getAllMyMerchants } from '@/api/merchant'
import { mergeMerchantMessages, subscribeMerchantChat, notifyMerchantChatChanged } from '@/utils/merchantChat'
import { parseTokenPayload, hasRealAuthToken } from '@/utils/auth'
import { onSignedOut } from '@/utils/authSession'

const route = useRoute()
const router = useRouter()
const scope = computed(() => route.path.startsWith('/merchant/') ? 'MERCHANT' : 'USER')
const conversations = ref([]), selected = ref(null), messages = ref([]), shops = ref([])
const merchantId = ref(null), unreadOnly = ref(false), unread = ref(0)
const error = ref(''), draft = ref(''), pending = ref(null), messageArea = ref(null)
const listLoading = ref(false), roomLoading = ref(false), sending = ref(false), historyLoading = ref(false)
const moreHistory = ref(false), moreConversations = ref(false)
let active = true, timer, generation = 0, refreshing = false, failures = 0, reading = false
// 本地发送回执可能领先于补查结果，显示列表的最大序号不能充当连续已同步游标。
let syncedSeq = 0
let listKey = '', listVersion = 0, listExpanded = false, listRefresh = null
let unsubscribe, unsubscribeLogout
const pendingKey = () => `merchant-chat-pending:${parseTokenPayload()?.userId}:${scope.value}:${route.params.id}`
function checked(result) { if (result.code !== 200) { const e = new Error(result.message || '消息暂不可用'); e.code = result.code; throw e } return result.data }
function keepPending(value) { pending.value = value; if (value) sessionStorage.setItem(pendingKey(), JSON.stringify(value)); else sessionStorage.removeItem(pendingKey()) }
function conversationQuery() { return { scope: scope.value, merchantId: merchantId.value || undefined, unreadOnly: unreadOnly.value } }
async function loadList(more = false) {
  if (!active) return
  const query = conversationQuery(), key = JSON.stringify(query)
  if (key !== listKey) {
    listKey = key; listVersion++; listExpanded = false; listRefresh = null
    conversations.value = []; moreConversations.value = false; listLoading.value = false
    more = false
  }
  if (listLoading.value || (more && !moreConversations.value)) return
  listLoading.value = true
  const version = listVersion
  const current = () => active && version === listVersion && key === JSON.stringify(conversationQuery())
  if (more) listRefresh = null
  const scan = more ? null : (listRefresh ??= { rows: [], beforeId: undefined, oldestId: listExpanded ? conversations.value.at(-1)?.id : null })
  let beforeId = more ? conversations.value.at(-1)?.id : scan.beforeId
  try {
    // 重查到已浏览边界后才替换；只拼接新首页会漏掉夹在新旧列表之间的会话。
    // 每轮最多五页，长列表下一轮续查，不能把自动刷新变成无界请求。
    for (let page = 0; page < (more ? 1 : 5); page++) {
      const rows = checked(await api.getMerchantConversations({ ...query, ...(beforeId == null ? {} : { beforeId }) }))
      if (!current()) return
      const entries = rows.slice(0, 50), hasMore = rows.length > 50
      if (more) {
        conversations.value = [...conversations.value, ...entries]
        moreConversations.value = hasMore; listExpanded = true
        return
      }
      scan.rows.push(...entries)
      scan.beforeId = entries.at(-1)?.id
      if (!hasMore || scan.oldestId == null || Number(scan.beforeId) <= Number(scan.oldestId)) {
        conversations.value = scan.rows; moreConversations.value = hasMore; listRefresh = null
        return
      }
      beforeId = scan.beforeId
    }
  } catch (e) { if (current()) throw e }
  finally { if (version === listVersion) listLoading.value = false }
}
async function reloadList() { try { await loadList() } catch (e) { error.value = e.message } }
function select(id) { router.push(`${scope.value === 'USER' ? '/app' : '/merchant'}/messages/${id}`) }
async function loadRoom() {
  const g = ++generation
  selected.value = null; messages.value = []; pending.value = null; draft.value = ''; error.value = ''; syncedSeq = 0
  roomLoading.value = !!route.params.id
  if (!route.params.id) return
  const id = route.params.id, currentScope = scope.value
  try {
    const chat = checked(await api.getMerchantConversation(id, currentScope))
    const rows = checked(await api.getMerchantMessages(id, { scope: currentScope }))
    if (!active || g !== generation) return
    selected.value = chat; messages.value = rows; moreHistory.value = rows.length === 50
    syncedSeq = Number(rows.at(-1)?.seq || 0)
    try {
      const saved = JSON.parse(sessionStorage.getItem(pendingKey()) || 'null')
      if (saved && /^[A-Za-z0-9][A-Za-z0-9._:-]{7,99}$/.test(saved.requestNo) && typeof saved.body === 'string' && saved.body.trim() && saved.body.length <= 1000) {
        pending.value = saved
        draft.value = saved.body
      } else sessionStorage.removeItem(pendingKey())
    } catch { pending.value = null }
    await nextTick()
    if (messageArea.value) messageArea.value.scrollTop = messageArea.value.scrollHeight
    await markVisibleRead(g)
  } catch (e) { if (g === generation) error.value = e.message }
  finally { if (g === generation) roomLoading.value = false }
}
async function retry() {
  if (!selected.value && route.params.id) await loadRoom()
  await refresh()
}
async function markVisibleRead(g = generation) {
  if (!active || g !== generation || reading || !selected.value || document.visibilityState !== 'visible' || !atBottom()) return
  const seq = syncedSeq, id = selected.value.id
  if (seq <= Number(scope.value === 'USER' ? selected.value.userReadSeq : selected.value.merchantReadSeq)) return
  reading = true
  try {
    checked(await api.readMerchantMessages(id, scope.value, seq))
    if (g !== generation) return
    if (scope.value === 'USER') selected.value.userReadSeq = seq; else selected.value.merchantReadSeq = seq
    notifyMerchantChatChanged()
  } finally { reading = false }
}
function atBottom() { const area=messageArea.value; return !!area && area.scrollHeight-area.scrollTop-area.clientHeight < 64 }
function readScrolledMessages() { markVisibleRead().catch(e => { error.value=e.message }) }
async function refresh() {
  if (!active || refreshing || roomLoading.value || !hasRealAuthToken() || document.visibilityState !== 'visible') return
  refreshing = true
  const g = generation, id = selected.value?.id, currentScope = scope.value
  try {
    if (id) {
      const wasAtBottom = atBottom()
      let after = syncedSeq
      // 每次最多补查五页；未完成的部分下一轮继续，避免一口气加载无限历史。
      for (let page = 0; page < 5; page++) {
        const rows = checked(await api.getMerchantMessages(id, { scope: currentScope, after }))
        if (!active || g !== generation) return
        messages.value = mergeMerchantMessages(messages.value, rows)
        if (rows.length) { after = Number(rows.at(-1).seq); syncedSeq = after }
        if (rows.length < 50) break
      }
      const chat = checked(await api.getMerchantConversation(id, currentScope))
      if (!active || g !== generation) return
      selected.value = chat
      await nextTick()
      if (wasAtBottom && messageArea.value) messageArea.value.scrollTop = messageArea.value.scrollHeight
      await markVisibleRead(g)
    }
    await loadList()
    const count = checked(await api.getMerchantChatUnread(currentScope))
    if (active && g === generation) { unread.value = count; failures = 0; error.value = '' }
  } catch (e) {
    if (active && g === generation) {
      failures++; error.value = e.message
      if ([401,403,404].includes(Number(e.code)) && id) { selected.value = null; messages.value = [] }
    }
  } finally { refreshing = false }
}
async function loadHistory() {
  if (historyLoading.value || !selected.value) return
  historyLoading.value = true
  const g = generation
  try {
    const rows = checked(await api.getMerchantMessages(selected.value.id, { scope: scope.value, before: messages.value[0]?.seq }))
    if (g !== generation) return
    messages.value = mergeMerchantMessages(rows, messages.value); moreHistory.value = rows.length === 50
  } catch (e) { error.value = e.message }
  finally { historyLoading.value = false }
}
async function resolvePending() {
  if (!pending.value || sending.value || !selected.value) return
  sending.value = true
  const g = generation, original = pending.value, key = pendingKey()
  try {
    const found = checked(await api.getMerchantMessageResult(selected.value.id, scope.value, original.requestNo))
    if (found && g === generation) { messages.value = mergeMerchantMessages(messages.value, [found]); keepPending(null); draft.value = '' }
    else if (!found && g === generation) error.value = '暂未查询到原消息，可使用同一消息重试。'
    if (found) sessionStorage.removeItem(key)
  } catch (e) { if (g === generation) error.value = e.message }
  finally { sending.value = false }
}
async function send() {
  if (!selected.value || sending.value) return
  if (!pending.value) {
    if (!draft.value.trim() || draft.value.length > 1000 || !selected.value.sendAllowed) return
    keepPending({ requestNo: crypto.randomUUID(), body: draft.value })
  }
  const g = generation, id = selected.value.id, currentScope = scope.value, original = pending.value, key = pendingKey()
  sending.value = true; error.value = ''
  try {
    const message = checked(await api.sendMerchantMessage(id, currentScope, original))
    sessionStorage.removeItem(key)
    if (g !== generation) return
    messages.value = mergeMerchantMessages(messages.value, [message]); keepPending(null); draft.value = ''
    await nextTick(); if (messageArea.value) messageArea.value.scrollTop = messageArea.value.scrollHeight
    notifyMerchantChatChanged()
  } catch (e) { if (g === generation) error.value = `${e.message || '响应未确认'}，可确认或重试原消息。` }
  finally { sending.value = false }
}
function schedule() { timer = setTimeout(async () => { await refresh(); if (active) schedule() }, Math.min(30000, 5000 * 2 ** Math.min(failures, 3))) }
watch(() => route.fullPath, async () => { await loadRoom(); await reloadList() })
onMounted(async () => {
  unsubscribe = subscribeMerchantChat(() => { refresh() })
  unsubscribeLogout = onSignedOut(() => { active = false; generation++; clearTimeout(timer); selected.value = null; messages.value = []; conversations.value = []; pending.value = null })
  document.addEventListener('visibilitychange', refresh)
  if (scope.value === 'MERCHANT') { try { const result = await getAllMyMerchants(); shops.value = result.data || [] } catch {} }
  await loadRoom(); await refresh(); schedule()
})
onUnmounted(() => { active = false; generation++; clearTimeout(timer); unsubscribe?.(); unsubscribeLogout?.(); document.removeEventListener('visibilitychange', refresh) })
</script>

<style scoped>
.merchant-chat-page { padding-top: 28px; padding-bottom: 32px; }
.chat-heading { display: flex; justify-content: space-between; align-items: center; margin-bottom: 20px; }
.chat-heading h1 { margin: 0; font-size: 24px; }
.chat-heading p,.muted { color: var(--text-secondary); font-size: 13px; }
.chat-alert { margin-bottom: 12px; }
.chat-layout { display: grid; grid-template-columns: 300px minmax(0,1fr); border: 1px solid var(--border-default); border-radius: 16px; overflow: hidden; background: var(--surface); }
.conversations { border-right: 1px solid var(--border-default); padding: 14px; max-height: 700px; overflow: auto; }
.filters { display: grid; gap: 10px; margin-bottom: 16px; }
.conversation { display: block; text-align: left; width: 100%; padding: 15px 12px; margin: 4px 0; border: 0; border-radius: 10px; color: var(--text-primary); background: transparent; cursor: pointer; }
.conversation:hover,.conversation.active { background: var(--el-color-primary-light-9); }
.conversation small { display: block; margin-top: 8px; color: var(--text-secondary); overflow-wrap: anywhere; }
.unread { float: right; color: var(--text-danger); }
.chat-room { min-width: 0; display: flex; flex-direction: column; min-height: 600px; }
.room-heading { padding: 18px 24px; border-bottom: 1px solid var(--border-default); }
.room-heading p { font-size: 13px; color: var(--text-secondary); }
.messages { height: 400px; overflow: auto; padding: 20px; display: flex; flex-direction: column; gap: 18px; }
.message { align-self: flex-start; max-width: 80%; }
.message.own { align-self: flex-end; }
.message small { color: var(--text-secondary); font-size: 12px; }
.message p { margin: 6px 0; padding: 12px 16px; border-radius: 12px; background: var(--surface-soft); white-space: pre-wrap; overflow-wrap: anywhere; }
.message.own p { background: var(--el-color-primary-light-9); }
.composer { padding: 16px 20px; border-top: 1px solid var(--border-default); }
.send-row { display: flex; align-items: center; gap: 12px; justify-content: space-between; padding-top: 12px; }
.chat-alert { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; }
@media (max-width: 960px) {
  .chat-layout { grid-template-columns: minmax(0,1fr); }
  .conversations { max-height: 220px; border-right: 0; border-bottom: 1px solid var(--border-default); }
  .chat-heading { flex-wrap: wrap; gap: 12px; align-items: flex-start; }
  .messages { height: min(50dvh,400px); }
  .send-row { flex-wrap: wrap; }
}
</style>
