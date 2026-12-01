<template>
  <!-- 悬浮触发按钮 -->
  <button
    ref="triggerRef"
    v-if="!isOpen"
    class="cs-trigger"
    :class="{ 'cs-trigger--above-action': hasFixedBottomAction }"
    type="button"
    title="智能客服"
    aria-label="打开智能客服"
    @click="openChat"
  >
    <span class="cs-trigger-icon">
      <el-icon><component :is="assistantIcon" /></el-icon>
    </span>
    <span class="cs-trigger-label">{{ currentRole === 'ADMIN' ? '助手' : currentRole === 'MERCHANT' ? '助手' : '客服' }}</span>
    <span v-if="unreadCount > 0" class="cs-badge">{{ unreadCount }}</span>
  </button>

  <!-- 聊天窗口 -->
  <div v-show="isOpen" class="cs-window aux-polish" role="dialog" :aria-label="assistantName" @keydown.esc.stop="minimizeChat">
    <!-- 头部 -->
    <div class="cs-header">
      <div class="cs-header-info">
        <div class="cs-avatar"><el-icon><component :is="assistantIcon" /></el-icon></div>
        <div>
          <div class="cs-name">{{ assistantName }}</div>
          <div class="cs-status">
            <span class="cs-status-dot"></span>
            {{ isLoading ? '正在回复' : historyUnavailable ? '历史暂不可用' : '等待咨询' }}
          </div>
        </div>
      </div>
      <div class="cs-header-actions">
        <button class="cs-btn-icon" type="button" title="清空会话" aria-label="清空会话" :disabled="isLoading || isHistoryLoading" @click="handleClearSession">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
            <path d="M3 6h18M8 6V4h8v2M19 6v14a2 2 0 01-2 2H7a2 2 0 01-2-2V6"/>
          </svg>
        </button>
        <button class="cs-btn-icon" type="button" title="最小化" aria-label="最小化" @click="minimizeChat">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
            <path d="M5 12h14"/>
          </svg>
        </button>
      </div>
    </div>

    <div v-if="currentRole === 'USER' && (pythonAvailable || pythonActive)" class="cs-experiment-bar">
      <span>{{ pythonActive ? (pythonProposalStage === 'NONE' ? '只读实验会话 · 独立历史' : '受控提案实验 · 独立历史') : '普通会话' }}</span>
      <button type="button" :disabled="isLoading || isHistoryLoading" :aria-pressed="pythonActive" @click="switchConversationMode">
        {{ pythonActive ? '切回普通会话' : (pythonProposalStage === 'NONE' ? '开启只读实验' : '开启提案实验') }}
      </button>
      <small v-if="pythonActive">{{ !pythonAvailable ? '实验会话当前不可用，请切回普通会话。' : pythonProposalStage === 'NONE' ? '仅查询订单、商家和菜品；不执行写操作。' : '只生成待本人确认的方案；点击确认后才执行。' }}</small>
    </div>

    <div v-if="currentRole === 'MERCHANT' && merchantScopeOptions.length" class="cs-scope-bar">
      <span>查询范围</span>
      <el-select
        v-model="selectedMerchantId"
        class="cs-scope-select"
        size="small"
        aria-label="助手查询门店范围"
        :disabled="isInteractionDisabled"
      >
        <el-option label="全部门店" :value="ALL_MERCHANTS" />
        <el-option
          v-for="merchant in merchantScopeOptions"
          :key="merchant.id"
          :label="merchant.shopName"
          :value="merchant.id"
        />
      </el-select>
    </div>

    <!-- 消息列表 -->
    <div ref="messagesRef" class="cs-messages" aria-live="polite">
      <!-- 欢迎消息 -->
      <div v-if="messages.length === 0" class="cs-welcome">
        <div class="cs-welcome-icon"><el-icon><ChatDotRound /></el-icon></div>
        <div class="cs-welcome-text" v-if="currentRole === 'ADMIN'">
          你好管理员！我是平台管理助手，可以查看运营数据、分析订单趋势、提供策略建议。
        </div>
        <div class="cs-welcome-text" v-else-if="currentRole === 'MERCHANT'">
          你好老板！我是你的运营助手，可以查看订单、分析经营数据和生成差评回复草稿。
        </div>
        <div class="cs-welcome-text" v-else-if="pythonActive">
          这是单独保存历史的实验会话，可以查询订单、商家和菜品。提案仅在下方选择界面提交，文字不会代替你的选择或确认。
        </div>
        <div class="cs-welcome-text" v-else-if="currentOrderId">
          我检测到你正在查看订单详情，可以为你解答关于这笔订单的任何问题哦～
        </div>
        <div class="cs-welcome-text" v-else-if="currentMerchantId">
          我检测到你正在查看商家详情，可以为你推荐菜品、查看评价和活动信息～
        </div>
        <div class="cs-welcome-text" v-else>
          你好！我是小饿，可以帮你查询订单、查看优惠券、处理售后等，问我吧！
        </div>
        <div class="cs-quick-actions">
          <button
            v-for="q in quickQuestions"
            :key="q.intent || q.label"
            class="cs-quick-btn"
            type="button"
            :disabled="isInteractionDisabled"
            @click="sendQuickMessage(q)"
          >{{ q.label }}</button>
        </div>
      </div>

      <!-- 消息气泡 -->
      <div
        v-for="(msg, index) in messages"
        :key="index"
        class="cs-message"
        :class="msg.role"
      >
        <div v-if="msg.role === 'assistant'" class="cs-msg-avatar">
          <el-icon><component :is="assistantIcon" /></el-icon>
        </div>
        <div class="cs-bubble-wrapper" :class="{ 'has-results': hasAssistantResults(msg) }">
          <div class="cs-bubble" :class="msg.role">
            <template v-if="msg.role === 'assistant'">
              <div
                class="cs-md-content"
                :aria-busy="msg.streaming ? 'true' : 'false'"
                v-html="renderMarkdown(msg.content)"
              ></div>
              <span v-if="msg.streaming" class="cs-cursor">|</span>
            </template>
            <span v-else>{{ msg.content }}</span>
          </div>
          <AssistantResultList
            v-if="msg.role === 'assistant'"
            :tool-results="msg.toolResults"
            :references="msg.references"
            :role="currentRole"
            @navigate="handleAssistantNavigation"
          />
          <AssistantCopilotResultList
            v-if="msg.role === 'assistant'"
            :tool-results="msg.toolResults"
            :role="currentRole"
            @navigate="handleAssistantNavigation"
          />
          <AssistantActionCard
            v-if="msg.role === 'assistant' && msg.action"
            :action="msg.action"
            :busy="isAssistantActionBusy(msg.action.actionId)"
            @confirm="handleAssistantActionConfirm(msg)"
            @cancel="handleAssistantActionCancel(msg)"
            @refresh="handleAssistantActionRefresh(msg)"
            @navigate="handleAssistantNavigation"
            @restart="handleAssistantRefundRestart"
          />
          <div class="cs-msg-time">{{ formatTime(msg.createdAt) }}</div>
        </div>
      </div>

    </div>

    <AssistantProposalComposer
      v-if="pythonActive && pythonAvailable && pythonProposalStage !== 'NONE'"
      :key="`${userStore.userInfo?.id}:${pythonConversationId}:${pythonProposalStage}:${currentOrderId || ''}`"
      :stage="pythonProposalStage" :dishes="proposalDishes" :order-id="currentOrderId"
      :disabled="isInteractionDisabled" @submit="handleProposalSelection"
    />

    <!-- 输入区域 -->
    <div class="cs-input-area">
      <textarea
        ref="inputRef"
        v-model="inputText"
        class="cs-input"
        placeholder="输入您的问题..."
        aria-label="消息内容"
        :disabled="isInteractionDisabled"
        @keydown.enter.exact.prevent="handleSend()"
        @input="autoResize"
        rows="1"
      ></textarea>
      <button
        class="cs-send-btn"
        type="button"
        aria-label="发送消息"
        :disabled="!inputText.trim() || isInteractionDisabled"
        @click="handleSend()"
      >
        <svg v-if="!isLoading" viewBox="0 0 24 24" fill="currentColor">
          <path d="M2.01 21L23 12 2.01 3 2 10l15 2-15 2z"/>
        </svg>
        <div v-else class="cs-send-loading"></div>
      </button>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, nextTick, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  cancelAssistantAction,
  clearChatSession,
  confirmAssistantAction,
  getAssistantAction,
  getAssistantCapabilities,
  getChatHistory,
  sendAssistantTurnStream,
  sendAssistantTurn,
} from '@/api/chat'
import { loadExperimentConversation, saveExperimentConversation } from '@/utils/assistantExperiment'
import { proposalStage } from '@/utils/assistantProposal'
import { CONFIRMABLE_ACTION_STATUSES, rememberAction } from '@/utils/assistantActions'
import { useUserStore } from '@/stores/user'
import { isSafeAssistantNavigation, resolveChatPageContext } from '@/utils/chatContext'
import {
  loadMarkdownRenderer,
  markdownReady,
  renderAssistantMarkdown
} from '@/utils/markdownRenderer'
import { ElMessageBox, ElMessage } from 'element-plus'
import AssistantResultList from '@/components/business/AssistantResultList.vue'
import AssistantCopilotResultList from '@/components/business/AssistantCopilotResultList.vue'
import AssistantActionCard from '@/components/business/AssistantActionCard.vue'
import AssistantProposalComposer from '@/components/business/AssistantProposalComposer.vue'

// 将 Markdown 文本渲染为 HTML（实时调用）。
// marked + dompurify 在面板首次打开时才加载，此处读取 markdownReady
// 让渲染器就绪后模板自动从纯文本兜底切换为富文本。
function renderMarkdown(text) {
  void markdownReady.value
  return renderAssistantMarkdown(text)
}

const userStore = useUserStore()
const route = useRoute()
const router = useRouter()

// 自动感知当前角色（根据路由前缀）
const currentRole = computed(() => {
  if (route.path.startsWith('/merchant')) return 'MERCHANT'
  if (route.path.startsWith('/admin')) return 'ADMIN'
  return 'USER'
})

// 自动从路由中感知当前页面上下文
const ALL_MERCHANTS = '__ALL__'
const selectedMerchantId = ref(ALL_MERCHANTS)
const merchantScopeOptions = computed(() => {
  const merchants = Array.isArray(userStore.myMerchants) ? userStore.myMerchants : []
  return merchants
    .map(merchant => ({
      id: Number(merchant?.id),
      shopName: String(merchant?.shopName || `门店 ${merchant?.id || ''}`).trim(),
    }))
    .filter(merchant => Number.isInteger(merchant.id) && merchant.id > 0)
})
watch(merchantScopeOptions, merchants => {
  if (merchants.length === 1) {
    selectedMerchantId.value = merchants[0].id
    return
  }
  if (!merchants.some(merchant => merchant.id === selectedMerchantId.value)) {
    selectedMerchantId.value = ALL_MERCHANTS
  }
}, { immediate: true })

const currentPageContext = computed(() => resolveChatPageContext(route))
const currentOrderId = computed(() => currentPageContext.value.orderId)
const currentMerchantId = computed(() => currentRole.value === 'MERCHANT'
  ? (selectedMerchantId.value === ALL_MERCHANTS ? null : selectedMerchantId.value)
  : currentPageContext.value.merchantId)
const hasFixedBottomAction = computed(() => route.path === '/app/cart')

// 客服名称和图标（三端不同身份）
const assistantName = computed(() => {
  if (currentRole.value === 'ADMIN') return '平台管理助手'
  if (currentRole.value === 'MERCHANT') return '商家运营助手'
  return '小饿智能客服'
})
const assistantIcon = computed(() => {
  if (currentRole.value === 'ADMIN') return 'DataBoard'
  if (currentRole.value === 'MERCHANT') return 'TrendCharts'
  return 'Service'
})

const isOpen = ref(false)
const messages = ref([])
const inputText = ref('')
const isLoading = ref(false)
const isHistoryLoading = ref(false)
const unreadCount = ref(0)
const messagesRef = ref(null)
const inputRef = ref(null)
const conversationId = ref(createClientId('conversation'))
const pythonConversationId = ref(null)
const pythonAvailable = ref(false)
const pythonProposalStage = ref('NONE')
const pythonStreamAvailable = ref(false)
const pythonActive = ref(false)
const historyUnavailable = ref(false)
const proposalDishes = computed(() => {
  const dishes = new Map()
  for (const message of messages.value) for (const result of message.toolResults || []) {
    if (result.kind !== 'DISH' || !result.data) continue
    for (const dish of Array.isArray(result.data) ? result.data : [result.data]) {
      if (dish?.id && Array.isArray(dish.skus)) dishes.set(String(dish.id), dish)
    }
  }
  return [...dishes.values()]
})
let sessionGeneration = 0
const actionBusyIds = ref(new Set())
let activeAssistantRequest = null
const ACTION_STORAGE_PREFIX = 'foodorder:assistant-actions'
const isInteractionDisabled = computed(() => isLoading.value || isHistoryLoading.value
  || (pythonActive.value && (!pythonAvailable.value || historyUnavailable.value)))

watch(() => [userStore.userInfo?.id, userStore.userInfo?.username, currentRole.value], () => {
  sessionGeneration++
  activeAssistantRequest?.abort()
  activeAssistantRequest = null
  pythonActive.value = false
  pythonAvailable.value = false
  pythonProposalStage.value = 'NONE'
  pythonStreamAvailable.value = false
  pythonConversationId.value = null
  messages.value = []
  historyUnavailable.value = false
  isLoading.value = false
  isHistoryLoading.value = false
  isOpen.value = false
  unreadCount.value = 0
  conversationId.value = createClientId('conversation')
})

async function switchConversationMode() {
  if (isLoading.value || isHistoryLoading.value || (!pythonActive.value && !pythonAvailable.value)) return
  sessionGeneration++
  pythonActive.value = !pythonActive.value
  if (pythonActive.value && !pythonConversationId.value) {
    pythonConversationId.value = loadExperimentConversation(sessionStorage, userStore.userInfo.id,
      () => createClientId('conversation'))
  }
  messages.value = []
  historyUnavailable.value = false
  await loadHistory()
  await nextTick(scrollToBottom)
}

// 快捷问题（根据角色 + 页面动态显示）
const quickQuestions = computed(() => {
  if (pythonActive.value) {
    return [{ label: '查询我最近的订单' }, { label: '搜索在售菜品' }, { label: '查找商家' }]
  }
  if (currentRole.value === 'ADMIN') {
    return [
      { label: '平台今日运营数据概览', intent: 'ADMIN_PLATFORM_OVERVIEW' },
      { label: '筛选最近的异常订单', intent: 'ADMIN_ORDER_RISKS' },
      { label: '生成运营策略草稿', intent: 'ADMIN_PLATFORM_OVERVIEW' },
      { label: '平台当前管理待办', intent: 'ADMIN_WORK_QUEUE' },
      { label: '查看整单退款积压', intent: 'ADMIN_REFUND_QUEUE' },
      { label: '查看平台结算健康', intent: 'ADMIN_SETTLEMENT_HEALTH' },
    ]
  }
  if (currentRole.value === 'MERCHANT') {
    if (route.path.startsWith('/merchant/shop')) {
      return [{ label: '查看我的门店营业状态', intent: 'MERCHANT_SHOP_STATUS' }]
    }
    if (route.path.startsWith('/merchant/dish')) {
      return [{ label: '检查菜品目录健康度', intent: 'MERCHANT_CATALOG_HEALTH' }]
    }
    if (route.path.startsWith('/merchant/marketing')) {
      return [{ label: '检查营销活动健康度', intent: 'MERCHANT_MARKETING_HEALTH' }]
    }
    if (route.path.startsWith('/merchant/settlement')) {
      return [{ label: '查看资金结算摘要', intent: 'MERCHANT_SETTLEMENT_SUMMARY' }]
    }
    return [
      { label: '查看当前待处理订单', intent: 'MERCHANT_ORDER_WORKLOAD' },
      { label: '查看最近7天销售趋势', intent: 'MERCHANT_SALES_TRENDS' },
      { label: '分析近7天热销和低库存菜品', intent: 'MERCHANT_BUSINESS_INSIGHTS' },
      { label: '分析各门店近期低分评价', intent: 'MERCHANT_REVIEW_INSIGHTS' },
      { label: '根据经营数据生成活动建议', intent: 'MERCHANT_ACTIVITY_SUGGESTION' },
    ]
  }
  if (currentOrderId.value) {
    return [
      { label: '这个订单什么时候能送达？' },
      { label: '我想申请退款' },
      { label: '查看我所有的订单' },
      { label: '有可用的优惠券吗？' },
    ]
  }
  if (currentMerchantId.value) {
    return [
      { label: '这个商家有什么推荐菜？' },
      { label: '这家店评价怎么样？' },
      { label: '这家店有什么优惠活动？' },
      { label: '帮我看看适合点什么' },
    ]
  }
  return [
    { label: '查询我最近的订单' },
    { label: '我有哪些可用优惠券？' },
    { label: '如何申请退款？' },
    { label: '你可以帮我做什么？' },
  ]
})

const isLoggedIn = computed(() => !!userStore.userInfo && !userStore.isGuest)

// 打开聊天窗口
const triggerRef = ref(null)
async function minimizeChat() {
  isOpen.value = false
  await nextTick()
  triggerRef.value?.focus()
}
function handlePageEscape(event) {
  if (event.key !== 'Escape' || !isOpen.value || event.defaultPrevented) return
  const hasModal = [...document.querySelectorAll('.el-dialog,.el-drawer,.el-message-box')]
    .some(element => element.getClientRects().length && getComputedStyle(element).visibility !== 'hidden')
  if (!hasModal) minimizeChat()
}
onMounted(() => document.addEventListener('keydown', handlePageEscape))
onBeforeUnmount(() => document.removeEventListener('keydown', handlePageEscape))
async function openChat() {
  if (!isLoggedIn.value) {
    ElMessage.warning('请先登录后再使用智能客服')
    return
  }
  isOpen.value = true
  const generation = sessionGeneration
  isHistoryLoading.value = true
  if (currentRole.value === 'USER') {
    try {
      const capabilities = await getAssistantCapabilities()
      if (generation !== sessionGeneration) return
      pythonAvailable.value = capabilities.code === 200 && capabilities.data?.pythonSyncAvailable === true
      pythonStreamAvailable.value = pythonAvailable.value && capabilities.data?.pythonStreamAvailable === true
      pythonProposalStage.value = pythonAvailable.value ? proposalStage(capabilities.data?.pythonProposalStage) : 'NONE'
    } catch {
      if (generation === sessionGeneration) { pythonAvailable.value = false; pythonProposalStage.value = 'NONE'; pythonStreamAvailable.value = false }
    }
  }
  if (generation !== sessionGeneration) return
  isHistoryLoading.value = false
  unreadCount.value = 0
  // 与历史消息并行拉取 markdown 渲染器，失败则保持纯文本兜底
  loadMarkdownRenderer().catch(() => {})
  // 加载历史消息
  if (messages.value.length === 0 || historyUnavailable.value) {
    await loadHistory()
  }
  await nextTick()
  scrollToBottom()
  inputRef.value?.focus()
}

// 加载历史消息
async function loadHistory() {
  const generation = sessionGeneration
  const targetMessages = messages.value
  const initialMessageCount = targetMessages.length
  isHistoryLoading.value = true
  historyUnavailable.value = false
  try {
    const res = await getChatHistory(pythonActive.value ? pythonConversationId.value : undefined)
    const canApplyHistory = generation === sessionGeneration && messages.value === targetMessages
      && targetMessages.length === initialMessageCount
    if (canApplyHistory && res.code === 200 && res.data?.length > 0) {
      messages.value = res.data.map(m => ({
        ...m,
        createdAt: m.createdAt ? new Date(m.createdAt) : new Date(),
      }))
    }
  } catch (e) {
    if (generation === sessionGeneration && pythonActive.value) {
      historyUnavailable.value = true
      ElMessage.error(e.message || '实验历史加载失败，请重新打开会话后重试')
    }
  } finally {
    if (generation === sessionGeneration) isHistoryLoading.value = false
  }
  if (generation === sessionGeneration && currentRole.value === 'USER') {
    await restoreAssistantActions()
  }
}

// 发送消息
async function handleSend(intent = null) {
  const text = inputText.value.trim()
  if (!text || isInteractionDisabled.value) return

  // 二次检查：防止 token 过期后仍然发送
  if (!isLoggedIn.value) {
    ElMessage.warning('请先登录后再使用智能客服')
    isOpen.value = false
    return
  }

  // 推入用户消息
  messages.value.push({
    role: 'user',
    content: text,
    createdAt: new Date(),
  })
  inputText.value = ''
  await nextTick()
  scrollToBottom()
  resetInputHeight()

  isLoading.value = true

  // 自动感知当前页面的上下文（仅传递辅助查询字段，角色由服务端从 JWT 中解析）
  const ctx = {
    orderId: currentOrderId.value,
    merchantId: currentMerchantId.value,
    // userRole 已移除，后端不再接受前端传值
  }

  await sendStructuredMessage(text, ctx, intent)
}

async function handleProposalSelection(selection) {
  if (!pythonActive.value || !pythonAvailable.value || !isLoggedIn.value || isInteractionDisabled.value
    || selection.stage !== pythonProposalStage.value) return
  const label = { CART: '加购', ORDER: '配送下单', AFTER_SALE: '售后申请' }[selection.stage]
  const text = `请按我的明确选择生成${label}待确认方案。`
  messages.value.push({ role: 'user', content: text, createdAt: new Date() })
  isLoading.value = true
  await sendStructuredMessage(text, { orderId: currentOrderId.value, merchantId: currentMerchantId.value }, null, selection)
}

async function sendStructuredMessage(text, ctx, intent, proposalSelection = null) {
  const generation = sessionGeneration
  const message = reactive({
    role: 'assistant',
    content: '',
    createdAt: new Date(),
    messageId: null,
    references: [],
    toolResults: [],
    action: null,
    streaming: true,
  })
  messages.value.push(message)
  await nextTick()
  scrollToBottom()

  try {
    const identifiers = {
      clientMessageId: proposalSelection ? `proposal-${proposalSelection.selectionId}` : createClientId('message'),
      conversationId: pythonActive.value ? pythonConversationId.value : conversationId.value,
      intent,
      experimentalSession: pythonActive.value,
      ...(proposalSelection ? { proposalSelection } : {}),
    }
    let request
    if (pythonActive.value && (!pythonStreamAvailable.value || proposalSelection)) {
      const controller = new AbortController()
      request = {
        promise: sendAssistantTurn(text, ctx, identifiers, { signal: controller.signal }).then(response => response.data),
        abort: () => controller.abort(),
      }
    } else {
      request = sendAssistantTurnStream(text, ctx, identifiers, delta => {
        if (generation !== sessionGeneration) return
        message.content += delta
        nextTick(scrollToBottom)
      })
    }
    activeAssistantRequest = request
    const turn = await request.promise
    if (generation !== sessionGeneration) return
    message.content = turn.content || message.content
    message.messageId = turn.messageId
    message.references = Array.isArray(turn.references) ? turn.references : []
    message.toolResults = Array.isArray(turn.toolResults) ? turn.toolResults : []
    message.action = turn.action || null
    if (message.action) rememberAssistantAction(message.action)
    if (!isOpen.value) unreadCount.value++
  } catch (err) {
    if (generation !== sessionGeneration || err.name === 'AbortError' || err.code === 'ERR_CANCELED') return
    console.error('智能助手请求失败:', err.code || err.name || 'REQUEST_FAILED')
    const errorMessage = err.message || '抱歉，网络出了点小问题，请稍后重试。'
    message.content = message.content
      ? `${message.content}\n\n> ${errorMessage}`
      : errorMessage
  } finally {
    message.streaming = false
    if (generation === sessionGeneration) {
      activeAssistantRequest = null
      isLoading.value = false
    }
    await nextTick()
    scrollToBottom()
  }
}

// 快捷问题点击
function sendQuickMessage(question) {
  const text = typeof question === 'string' ? question : question?.label
  const intent = typeof question === 'object' ? question?.intent ?? null : null
  if (!text) return
  inputText.value = text
  handleSend(intent)
}

// 清空会话
async function handleClearSession() {
  if (isLoading.value || isHistoryLoading.value) return
  let generation = sessionGeneration
  try {
    await ElMessageBox.confirm('确定要清空当前对话吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning',
      modalClass: 'cs-clear-session-modal',
    })
    if (generation !== sessionGeneration) return
    isHistoryLoading.value = true
    activeAssistantRequest?.abort()
    activeAssistantRequest = null
    await clearChatSession(pythonActive.value ? pythonConversationId.value : undefined)
    if (generation !== sessionGeneration) return
    sessionGeneration++
    generation = sessionGeneration
    messages.value = []
    historyUnavailable.value = false
    clearRememberedAssistantActions()
    if (pythonActive.value) {
      pythonConversationId.value = createClientId('conversation')
      saveExperimentConversation(sessionStorage, userStore.userInfo.id, pythonConversationId.value)
    } else {
      conversationId.value = createClientId('conversation')
    }
    isLoading.value = false
    ElMessage.success('会话已清空')
  } catch (error) {
    if (generation === sessionGeneration && error !== 'cancel' && error !== 'close') {
      ElMessage.error(error.message || '清空会话失败，请稍后重试')
    }
  } finally {
    if (generation === sessionGeneration) isHistoryLoading.value = false
  }
}

onBeforeUnmount(() => {
  sessionGeneration++
  activeAssistantRequest?.abort()
})

function hasAssistantResults(message) {
  return Boolean(message?.action)
    || (Array.isArray(message?.references) && message.references.length > 0)
    || (Array.isArray(message?.toolResults) && message.toolResults.some(result => result?.data))
}

async function handleAssistantNavigation(path) {
  if (!isSafeAssistantNavigation(path, currentRole.value)) return
  await router.push(path)
  isOpen.value = false
}

function isAssistantActionBusy(actionId) {
  return actionBusyIds.value.has(actionId)
}

function setAssistantActionBusy(actionId, busy) {
  const next = new Set(actionBusyIds.value)
  if (busy) next.add(actionId)
  else next.delete(actionId)
  actionBusyIds.value = next
}

async function handleAssistantActionConfirm(message) {
  const action = message.action
  if (!action?.actionId || !action.confirmationToken || isAssistantActionBusy(action.actionId)) return
  setAssistantActionBusy(action.actionId, true)
  try {
    const response = await confirmAssistantAction(action.actionId, action.confirmationToken)
    applyAssistantActionState(message, response.data)
    showAssistantActionFeedback(message.action)
  } catch (error) {
    showAssistantActionError(message, error, '动作确认失败，请稍后重试')
  } finally {
    setAssistantActionBusy(action.actionId, false)
    await nextTick()
    scrollToBottom()
  }
}

async function handleAssistantActionCancel(message) {
  const action = message.action
  if (!action?.actionId || isAssistantActionBusy(action.actionId)) return
  setAssistantActionBusy(action.actionId, true)
  try {
    const response = await cancelAssistantAction(action.actionId)
    applyAssistantActionState(message, response.data)
    ElMessage.success('动作已取消')
  } catch (error) {
    showAssistantActionError(message, error, '取消失败，请稍后重试')
  } finally {
    setAssistantActionBusy(action.actionId, false)
  }
}

async function handleAssistantActionRefresh(message) {
  const action = message.action
  if (!action?.actionId || isAssistantActionBusy(action.actionId)) return
  setAssistantActionBusy(action.actionId, true)
  try {
    const response = await getAssistantAction(action.actionId)
    applyAssistantActionState(message, response.data)
  } catch (error) {
    showAssistantActionError(message, error, '状态查询失败，请稍后重试')
  } finally {
    setAssistantActionBusy(action.actionId, false)
  }
}

function showAssistantActionError(message, error, fallback) {
  if (Number(error.code || error.response?.data?.code) === 410 && message.action) {
    const errorMessage = message.action.type === 'CREATE_ORDER'
      ? '报价已过期，请重新请求配送报价并确认费用'
      : '动作已过期，请重新发起操作'
    applyAssistantActionState(message, {
      ...message.action, status: 'EXPIRED',
      summary: { ...message.action.summary, errorMessage }
    })
    ElMessage.warning(errorMessage)
    return
  }
  ElMessage.error(error.message || fallback)
}

function applyAssistantActionState(message, serverAction) {
  if (!serverAction) return
  const previous = message.action || {}
  const confirmationToken = CONFIRMABLE_ACTION_STATUSES.has(serverAction.status)
    ? previous.confirmationToken
    : null
  message.action = {
    ...previous,
    ...serverAction,
    confirmationToken,
  }
  rememberAssistantAction(message.action)
}

function showAssistantActionFeedback(action) {
  if (action.status === 'SUCCEEDED') {
    const successMessage = action.type === 'CREATE_ORDER'
      ? '订单已创建，尚未支付'
      : ['SUBMIT_REFUND_REQUEST', 'SUBMIT_AFTER_SALE_REQUEST'].includes(action.type)
        ? '退款申请已提交，等待商家审核'
        : '购物车已更新'
    ElMessage.success(successMessage)
  } else if (action.status === 'RETRYABLE') {
    ElMessage.warning(action.summary?.errorMessage || '暂未完成，可稍后重试')
  } else if (action.status === 'FAILED') {
    ElMessage.error(action.summary?.errorMessage || '执行失败，请重新生成操作')
  }
}

function handleAssistantRefundRestart(action) {
  if (isInteractionDisabled.value) return
  const orderId = action?.summary?.orderId || currentOrderId.value
  if (action?.type === 'SUBMIT_AFTER_SALE_REQUEST') {
    sendQuickMessage(`请重新查询订单 ${orderId} 的剩余售后商品和费用，等待我选择后再生成确认方案`)
    return
  }
  sendQuickMessage(orderId
    ? `请重新查询订单 ${orderId} 的退款资格`
    : '请重新查询我的订单退款资格')
}

async function restoreAssistantActions() {
  const generation = sessionGeneration
  const remembered = readRememberedAssistantActions()
  if (!remembered.length) return
  const restored = await Promise.all(remembered.map(async action => {
    try {
      const response = await getAssistantAction(action.actionId)
      const serverAction = response.data
      return {
        ...action,
        ...serverAction,
        confirmationToken: CONFIRMABLE_ACTION_STATUSES.has(serverAction.status)
          ? action.confirmationToken
          : null,
      }
    } catch {
      return null
    }
  }))
  if (generation !== sessionGeneration) return
  for (const action of restored.filter(Boolean)) {
    if (messages.value.some(message => message.action?.actionId === action.actionId)) continue
    messages.value.push({
      role: 'assistant',
      content: '此前的助手动作状态如下。',
      createdAt: action.createdAt ? new Date(action.createdAt) : new Date(),
      references: [],
      toolResults: [],
      action,
    })
  }
  writeRememberedAssistantActions(restored.filter(Boolean))
}

function rememberAssistantAction(action) {
  if (!action?.actionId) return
  const current = readRememberedAssistantActions()
  const remembered = current.filter(item => item.actionId !== action.actionId)
  remembered.push(rememberAction(action, current.find(item => item.actionId === action.actionId)))
  writeRememberedAssistantActions(remembered.slice(-5))
}

function readRememberedAssistantActions() {
  try {
    const value = sessionStorage.getItem(assistantActionStorageKey())
    const parsed = value ? JSON.parse(value) : []
    return Array.isArray(parsed) ? parsed.filter(item => item?.actionId
      && item.actionId.startsWith('act-py-') === pythonActive.value) : []
  } catch {
    return []
  }
}

function writeRememberedAssistantActions(actions) {
  try {
    sessionStorage.setItem(assistantActionStorageKey(), JSON.stringify(actions))
  } catch {
    // 浏览器禁用存储时仅影响刷新恢复，不影响当前确认流程
  }
}

function clearRememberedAssistantActions() {
  try {
    sessionStorage.removeItem(assistantActionStorageKey())
  } catch {
    // ignore
  }
}

function assistantActionStorageKey() {
  const userKey = `${ACTION_STORAGE_PREFIX}:${userStore.userInfo?.id || 'user'}`
  return pythonActive.value ? `${userKey}:python:${pythonConversationId.value}` : userKey
}

function createClientId(prefix) {
  const id = globalThis.crypto?.randomUUID?.()
    || `${Date.now()}-${Math.random().toString(16).slice(2)}`
  return `${prefix}-${id}`
}

// 自动滚到底部
function scrollToBottom() {
  if (messagesRef.value) {
    messagesRef.value.scrollTop = messagesRef.value.scrollHeight
  }
}

// textarea 自适应高度
function autoResize(e) {
  const el = e.target
  el.style.height = 'auto'
  el.style.height = Math.min(el.scrollHeight, 120) + 'px'
}

function resetInputHeight() {
  if (inputRef.value) {
    inputRef.value.style.height = 'auto'
  }
}

// 格式化时间
function formatTime(date) {
  if (!date) return ''
  const d = new Date(date)
  const now = new Date()
  const diffMs = now - d
  if (diffMs < 60000) return '刚刚'
  if (diffMs < 3600000) return Math.floor(diffMs / 60000) + '分钟前'
  return d.toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })
}
</script>

<style scoped>
.cs-input::placeholder { color: var(--text-secondary); opacity: 1; }
/* MessageBox 显示时会重写行内层级；只提升本窗口的清空确认遮罩。 */
:global(.cs-clear-session-modal) {
  z-index: 10010 !important;
}

/* ====== 悬浮触发按钮 ====== */
.cs-trigger {
  position: fixed;
  right: 24px;
  bottom: 80px;
  z-index: var(--z-dropdown, 100);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  width: 56px;
  height: 64px;
  background: var(--decorative-icon-bg);
  border: 1px solid var(--decorative-icon-border);
  border-radius: 16px;
  cursor: pointer;
  box-shadow: var(--decorative-icon-shadow);
  padding: 0;
  font-family: inherit;
  transition: transform var(--duration-fast) var(--ease-out),
    filter var(--duration-fast);
  justify-content: center;
  user-select: none;
}
.cs-trigger:hover {
  transform: translateY(-2px);
  filter: brightness(1.06);
}
.cs-trigger-icon {
  display: grid;
  place-items: center;
  font-size: 22px;
  line-height: 1;
  color: var(--decorative-icon-color);
}
.cs-trigger-label {
  font-size: 11px;
  font-weight: 600;
  color: var(--gray-900);
  letter-spacing: 0;
}
.cs-badge {
  position: absolute;
  top: -6px;
  right: -6px;
  background: var(--danger);
  color: var(--text-inverse);
  font-size: 10px;
  font-weight: 700;
  border-radius: 8px;
  padding: 1px 5px;
  min-width: 16px;
  text-align: center;
}

/* ====== 聊天窗口 ====== */
.cs-window {
  max-height: calc(100dvh - 24px);
  max-width: calc(100vw - 24px);
  position: fixed;
  right: 24px;
  bottom: 80px;
  z-index: var(--z-dropdown, 100);
  width: 380px;
  height: 560px;
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-3);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

/* 头部 */
.cs-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14px 16px;
  background: var(--surface-soft);
  border-bottom: 1px solid var(--border-default);
  flex-shrink: 0;
}
.cs-header-info {
  display: flex;
  align-items: center;
  gap: 10px;
}
.cs-avatar {
  width: 38px;
  height: 38px;
  background: var(--surface-strong);
  color: var(--text-secondary);
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
}
.cs-name {
  font-weight: 700;
  font-size: 14px;
  color: var(--gray-900);
}
.cs-status {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  color: var(--text-secondary);
  margin-top: 1px;
}
.cs-status-dot {
  width: 6px;
  height: 6px;
  background: var(--success);
  border-radius: 50%;
}
.cs-header-actions {
  display: flex;
  gap: 6px;
}
.cs-scope-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 40px;
  padding: 6px 14px;
  background: var(--surface);
  border-bottom: 1px solid var(--border-default);
  color: var(--text-secondary);
  font-size: 12px;
  flex-shrink: 0;
}
.cs-experiment-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 10px;
  padding: 10px 14px;
  border-bottom: 1px solid var(--border-default);
  background: var(--surface-soft);
  color: var(--text-secondary);
  font-size: 12px;
}
.cs-experiment-bar button {
  margin-left: auto;
  padding: 5px 9px;
  border: 1px solid var(--border-default);
  border-radius: 6px;
  background: var(--surface);
  color: inherit;
  cursor: pointer;
}
.cs-experiment-bar button:focus-visible { outline: 2px solid currentColor; outline-offset: 2px; }
.cs-experiment-bar button:disabled { cursor: wait; opacity: 0.6; }
.cs-experiment-bar small { width: 100%; color: var(--text-secondary); line-height: 1.5; }
.cs-scope-bar > span {
  flex: 0 0 auto;
}
.cs-scope-select {
  flex: 1;
  min-width: 0;
}
.cs-btn-icon {
  width: 40px;
  height: 40px;
  background: transparent;
  border: none;
  border-radius: 8px;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: background-color var(--duration-fast);
  padding: 6px;
  color: var(--gray-700);
}
.cs-btn-icon:hover {
  background: var(--surface-hover);
}
.cs-btn-icon svg {
  width: 16px;
  height: 16px;
}

/* 消息区 */
.cs-messages {
  flex: 1;
  overflow-y: auto;
  padding: 16px 14px;
  display: flex;
  flex-direction: column;
  gap: 12px;
  background: var(--surface-soft);
  scroll-behavior: smooth;
}
.cs-messages::-webkit-scrollbar { width: 4px; }
.cs-messages::-webkit-scrollbar-track { background: transparent; }
.cs-messages::-webkit-scrollbar-thumb { background: var(--border-strong); border-radius: 4px; }

/* 欢迎区 */
.cs-welcome {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  padding: 20px 10px;
  text-align: center;
}
.cs-welcome-icon {
  display: grid;
  place-items: center;
  width: 48px;
  height: 48px;
  border-radius: 50%;
  background: var(--surface-strong);
  color: var(--text-secondary);
  font-size: 24px;
}
.cs-welcome-text {
  font-size: 14px;
  color: var(--text-secondary);
  line-height: 1.5;
}
.cs-quick-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  justify-content: center;
  margin-top: 4px;
}
.cs-quick-btn {
  padding: 5px 12px;
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: 20px;
  font-size: 12px;
  color: var(--text-secondary);
  cursor: pointer;
  transition: color var(--duration-fast),
    background-color var(--duration-fast),
    border-color var(--duration-fast);
  font-weight: 500;
}
.cs-quick-btn:hover {
  background: var(--surface-hover);
  border-color: var(--border-strong);
  color: var(--text-primary);
}
.cs-quick-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
.cs-quick-btn:focus-visible,
.cs-btn-icon:focus-visible,
.cs-trigger:focus-visible,
.cs-send-btn:focus-visible {
  outline: none;
  box-shadow: var(--focus-ring);
}

/* 消息气泡 */
.cs-message {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}
.cs-message.user {
  flex-direction: row-reverse;
}
.cs-msg-avatar {
  width: 32px;
  height: 32px;
  background: var(--decorative-icon-bg);
  color: var(--decorative-icon-color);
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  flex-shrink: 0;
}
.cs-bubble-wrapper {
  display: flex;
  flex-direction: column;
  gap: 3px;
  max-width: 72%;
}
.cs-message.user .cs-bubble-wrapper { align-items: flex-end; }
.cs-message.assistant .cs-bubble-wrapper { align-items: flex-start; }
.cs-bubble-wrapper.has-results {
  width: calc(100% - 40px);
  max-width: calc(100% - 40px);
}

.cs-bubble {
  padding: 10px 14px;
  border-radius: 16px;
  font-size: 13.5px;
  line-height: 1.6;
  word-break: break-word;
}

/* Markdown 渲染内容样式 */
.cs-md-content {
  word-break: break-word;
}
.cs-md-content :deep(p) {
  margin: 0 0 6px 0;
}
.cs-md-content :deep(p:last-child) {
  margin-bottom: 0;
}
.cs-md-content :deep(ol),
.cs-md-content :deep(ul) {
  margin: 4px 0;
  padding-left: 20px;
}
.cs-md-content :deep(li) {
  margin-bottom: 3px;
}
.cs-md-content :deep(table) {
  width: 100%;
  margin: 6px 0;
  border-collapse: collapse;
  table-layout: fixed;
  font-size: 12px;
}
.cs-md-content :deep(th),
.cs-md-content :deep(td) {
  padding: 6px 8px;
  border: 1px solid var(--border-default);
  text-align: left;
  vertical-align: top;
  overflow-wrap: anywhere;
}
.cs-md-content :deep(th) {
  background: var(--surface-strong);
  color: var(--text-primary);
  font-weight: 600;
}
.cs-md-content :deep(strong) {
  font-weight: 600;
  color: var(--gray-900);
}
.cs-md-content :deep(em) {
  font-style: italic;
}
.cs-md-content :deep(code) {
  background: var(--bg-page);
  padding: 1px 4px;
  border-radius: 3px;
  font-size: 12px;
  color: var(--brand-600);
}
.cs-md-content :deep(h1),
.cs-md-content :deep(h2),
.cs-md-content :deep(h3),
.cs-md-content :deep(h4) {
  margin: 6px 0 4px;
  font-weight: 700;
  font-size: 14px;
  color: var(--gray-900);
}
.cs-md-content :deep(blockquote) {
  margin: 4px 0;
  padding: 4px 10px;
  border-left: 1px solid var(--border-default);
  background: color-mix(in srgb, var(--warning) 10%, transparent);
  color: var(--text-secondary);
}
.cs-bubble.user {
  background: var(--action-primary-bg);
  color: var(--action-primary-text);
  border-bottom-right-radius: 4px;
}
.cs-bubble.assistant {
  background: var(--surface);
  color: var(--gray-700);
  border-bottom-left-radius: 4px;
  border: 1px solid var(--border-subtle);
}
.cs-msg-time {
  font-size: 10px;
  color: var(--text-secondary);
}

/* 流式光标 */
.cs-cursor {
  display: inline-block;
  color: var(--brand-500);
  font-weight: 300;
}


/* 输入区域 */
.cs-input-area {
  display: flex;
  align-items: flex-end;
  gap: 8px;
  padding: 10px 14px 8px;
  background: var(--surface);
  border-top: 1px solid var(--gray-100);
  flex-shrink: 0;
}
.cs-input {
  flex: 1;
  border: 1.5px solid var(--gray-200);
  border-radius: 12px;
  padding: 8px 12px;
  min-height: 44px;
  font-size: 14px;
  resize: none;
  outline: none;
  line-height: 1.5;
  font-family: inherit;
  color: var(--gray-700);
  background: var(--bg-page);
  transition: border-color 0.2s;
  max-height: 120px;
  overflow-y: auto;
}
.cs-input:focus {
  border-color: var(--brand-500);
  background: var(--surface);
}
.cs-input:disabled { opacity: 0.6; cursor: not-allowed; }
.cs-send-btn {
  width: 44px;
  height: 44px;
  background: var(--action-primary-bg);
  border: 1px solid var(--action-primary-bg);
  border-radius: var(--radius-md);
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: background-color var(--duration-fast),
    border-color var(--duration-fast),
    opacity var(--duration-fast),
    transform var(--duration-fast);
  flex-shrink: 0;
  padding: 0;
}
.cs-send-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}
.cs-send-btn:not(:disabled):hover {
  background: var(--action-primary-bg);
  border-color: var(--action-primary-bg);
  transform: translateY(-1px);
}
.cs-send-btn svg {
  width: 18px;
  height: 18px;
  fill: var(--action-primary-text);
}
.cs-send-loading {
  width: 18px;
  height: 18px;
  border: 2px solid color-mix(in srgb, var(--text-inverse) 35%, transparent);
  border-top-color: var(--text-inverse);
  border-radius: 50%;
  animation: cs-spin 0.7s linear infinite;
}
@keyframes cs-spin {
  to { transform: rotate(360deg); }
}
/* 移动端响应式 */
@media (max-height: 640px) {
  .cs-window { bottom: 12px; right: 12px; }
  .cs-messages { min-height: 0; }
}
@media (max-width: 480px) {
  .cs-window {
    right: 0;
    bottom: 0;
    width: 100%;
    height: 70vh;
    border-radius: 20px 20px 0 0;
  }

  .cs-input {
    font-size: 16px;
  }
  .cs-trigger {
    right: 12px;
    bottom: 80px;
    width: 48px;
    height: 48px;
    border-radius: 50%;
  }
  .cs-trigger.cs-trigger--above-action {
    bottom: 180px;
  }
  .cs-trigger-label {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip: rect(0 0 0 0);
  }
}

@media (prefers-reduced-motion: reduce) {
  .cs-trigger,
  .cs-btn-icon,
  .cs-quick-btn,
  .cs-send-btn,
  .cs-input {
    transition: none;
  }

  .cs-messages {
    scroll-behavior: auto;
  }

  .cs-send-loading {
    animation-duration: 1.5s;
  }
}
</style>
