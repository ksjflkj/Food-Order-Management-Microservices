<template>
  <slot :open="open">
    <el-button
      :size="buttonSize"
      :plain="buttonPlain"
      :type="buttonType"
      class="contact-trigger-btn"
      @click="open"
    >
      <el-icon class="btn-icon"><Phone /></el-icon>
      <span>{{ buttonText }}</span>
    </el-button>
  </slot>

  <AppDialog
    v-model="visible"
    title="联系商家"
    :subtitle="contact?.shopName || merchantName"
    width="440px"
    :show-footer="false"
  >
    <div v-loading="loading" class="merchant-contact">
      <!-- 软提示警告条 -->
      <div v-if="error" class="contact-notice" role="alert">
        <el-icon class="notice-icon"><WarningFilled /></el-icon>
        <span class="notice-text">{{ error }}</span>
      </div>

      <!-- 快捷联系方式列表 -->
      <div class="contact-card-list">
        <!-- 电话联系卡片 -->
        <div class="contact-card">
          <div class="card-icon phone-icon">
            <el-icon :size="20"><PhoneFilled /></el-icon>
          </div>
          <div class="card-info">
            <div class="card-title">电话联系</div>
            <div class="card-val" :class="{ 'is-empty': !contact?.phone }">
              {{ loginRequired ? '登录后查看联系电话' : formattedPhone || '商家暂未提供电话' }}
            </div>
            <div v-if="contact?.phone && !phoneLink" class="card-tip">
              电话格式不可直接拨打
            </div>
          </div>
          <div class="card-actions">
            <el-button
              v-if="contact?.phone"
              size="small"
              plain
              class="action-btn copy-btn"
              :class="{ 'is-copied': copied }"
              @click="copyPhone"
            >
              <el-icon><component :is="copied ? Check : CopyDocument" /></el-icon>
              <span>{{ copied ? '已复制' : '复制' }}</span>
            </el-button>
            <a
              v-if="phoneLink"
              :href="phoneLink"
              class="call-link-btn"
              title="呼叫商家"
            >
              <el-icon><Phone /></el-icon>
              <span>呼叫</span>
            </a>
          </div>
        </div>

        <!-- 在线沟通卡片 -->
        <div class="contact-card">
          <div class="card-icon chat-icon">
            <el-icon :size="20"><ChatDotRound /></el-icon>
          </div>
          <div class="card-info">
            <div class="card-title">
              <span>在线沟通</span>
              <span v-if="contact?.chatAvailable" class="status-tag is-online">可沟通</span>
              <span v-else-if="!loginRequired" class="status-tag is-offline">暂未开通</span>
            </div>
            <div class="card-sub">
              {{ loginRequired ? '登录后可向商家发送在线咨询' : contact?.chatAvailable ? '在线沟通订单进度与留言' : '在线聊天未开放，建议电话联系' }}
            </div>
          </div>
          <div class="card-actions">
            <el-button
              type="primary"
              size="small"
              class="action-btn chat-btn"
              :disabled="(!contact?.chatAvailable && !loginRequired) || loading"
              :loading="creating"
              @click="startChat"
            >
              <el-icon v-if="!creating"><ChatDotRound /></el-icon>
              <span>{{ loginRequired ? '去登录' : '发消息' }}</span>
            </el-button>
          </div>
        </div>
      </div>

      <div class="contact-footer-hint">
        如遇餐品或配送问题，请及时联系商家协商处理
      </div>
    </div>
  </AppDialog>
</template>

<script setup>
import { computed, ref, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Phone, PhoneFilled, ChatDotRound, CopyDocument, Check, WarningFilled } from '@element-plus/icons-vue'
import AppDialog from '@/components/common/AppDialog.vue'
import { getMerchantContact, getOrderMerchantContact, createMerchantConversation } from '@/api/merchantChat'
import { merchantPhoneLink } from '@/utils/merchantChat'
import { hasRealAuthToken } from '@/utils/auth'

const props = defineProps({
  merchantId: [Number, String],
  merchantName: String,
  phone: String,
  orderId: [Number, String],
  buttonText: {
    type: String,
    default: '联系商家'
  },
  buttonSize: {
    type: String,
    default: 'small'
  },
  buttonPlain: {
    type: Boolean,
    default: true
  },
  buttonType: {
    type: String,
    default: ''
  }
})

const router = useRouter()
const visible = ref(false)
const loading = ref(false)
const creating = ref(false)
const contact = ref(null)
const error = ref('')
const copied = ref(false)
const copyFailed = ref(false)
const loginRequired = ref(false)
const phoneLink = computed(() => merchantPhoneLink(contact.value?.phone))
const formattedPhone = computed(() => {
  const p = contact.value?.phone
  if (!p) return ''
  const trimmed = String(p).trim()
  if (/^1\d{10}$/.test(trimmed)) {
    return `${trimmed.slice(0, 3)} ${trimmed.slice(3, 7)} ${trimmed.slice(7)}`
  }
  return trimmed
})

let copyTimer = null

async function open() {
  visible.value = true
  error.value = ''
  copied.value = false
  copyFailed.value = false
  contact.value = {
    phone: null,
    shopName: props.merchantName,
    chatAvailable: false
  }
  loginRequired.value = !hasRealAuthToken()

  // 联系信息仅从需要登录的接口读取，不信任浏览列表或历史页面中的电话。
  if (loginRequired.value) {
    loading.value = false
    return
  }

  loading.value = true
  try {
    const result = await (props.orderId ? getOrderMerchantContact(props.orderId) : getMerchantContact(props.merchantId))
    if (result.code !== 200) throw new Error(result.message)
    contact.value = result.data
  } catch (e) {
    error.value = e.message || '联系信息加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

async function copyPhone() {
  if (!contact.value?.phone) return
  try {
    await navigator.clipboard.writeText(contact.value.phone)
    copied.value = true
    copyFailed.value = false
    ElMessage.success('电话已复制')
    if (copyTimer) clearTimeout(copyTimer)
    copyTimer = setTimeout(() => {
      copied.value = false
    }, 2000)
  } catch {
    copyFailed.value = true
    ElMessage.info(`商家电话：${contact.value.phone}`)
  }
}

async function startChat() {
  if (!hasRealAuthToken()) {
    ElMessage.warning('请先登录后联系商家')
    router.push('/auth/login')
    return
  }
  if (creating.value) return
  creating.value = true
  try {
    const result = await createMerchantConversation({
      merchantId: Number(props.merchantId || contact.value?.merchantId),
      ...(props.orderId ? { orderId: Number(props.orderId) } : {})
    })
    if (result.code !== 200) throw new Error(result.message)
    visible.value = false
    await router.push(`/app/messages/${result.data.id}`)
  } catch (e) {
    error.value = e.message || '暂时无法进入聊天'
  } finally {
    creating.value = false
  }
}

onUnmounted(() => {
  if (copyTimer) clearTimeout(copyTimer)
})
</script>

<style scoped lang="scss">
.contact-trigger-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.merchant-contact {
  padding: 4px 0 8px;
}

/* 提示通知条 */
.contact-notice {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 14px;
  border-radius: var(--radius-md, 8px);
  background: rgba(245, 158, 11, 0.08);
  border: 1px solid rgba(245, 158, 11, 0.22);
  color: #d97706;
  font-size: 13px;
  line-height: 1.4;
  margin-bottom: 14px;

  .notice-icon {
    font-size: 15px;
    flex-shrink: 0;
  }
}

/* 卡片列表 */
.contact-card-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.contact-card {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 14px 16px;
  border-radius: var(--radius-lg, 12px);
  background: var(--gray-50, #f8f9fa);
  border: 1px solid var(--gray-100, #f0f0f0);
  transition: all 0.2s ease;

  &:hover {
    background: var(--surface, #fff);
    border-color: var(--gray-200, #e2e8f0);
    box-shadow: 0 2px 8px rgba(0, 0, 0, 0.04);
  }
}

.card-icon {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  flex-shrink: 0;

  &.phone-icon {
    background: rgba(16, 185, 129, 0.12);
    color: #10b981;
  }

  &.chat-icon {
    background: rgba(255, 125, 0, 0.12);
    color: var(--brand-500, #ff7d00);
  }
}

.card-info {
  flex: 1;
  min-width: 0;
}

.card-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--gray-900, #1f2937);
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 4px;
}

.card-val {
  font-size: 14px;
  font-weight: 600;
  font-family: var(--font-mono, monospace);
  color: var(--gray-900, #111827);
  letter-spacing: 0.2px;
  white-space: nowrap;
  user-select: text;

  &.is-empty {
    font-size: 13px;
    font-weight: 400;
    font-family: inherit;
    color: var(--gray-400, #9ca3af);
    white-space: normal;
  }
}

.card-sub {
  font-size: 12px;
  color: var(--gray-500, #6b7280);
  line-height: 1.4;
}

.card-tip {
  font-size: 11px;
  color: var(--gray-400, #9ca3af);
  margin-top: 2px;
}

.status-tag {
  font-size: 11px;
  font-weight: 500;
  padding: 1px 7px;
  border-radius: 10px;
  line-height: 1.5;

  &.is-online {
    background: rgba(16, 185, 129, 0.12);
    color: #059669;
  }

  &.is-offline {
    background: var(--gray-200, #e5e7eb);
    color: var(--gray-500, #6b7280);
  }
}

.card-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.action-btn {
  font-weight: 500;
  padding: 0 8px;
  height: 28px;
  font-size: 12px;

  &.is-copied {
    color: #10b981;
    border-color: rgba(16, 185, 129, 0.3);
    background: rgba(16, 185, 129, 0.06);
  }
}

.chat-btn {
  padding: 0 12px;
  background: var(--brand-500, #ff7d00);
  border-color: var(--brand-500, #ff7d00);

  &:hover:not(:disabled) {
    background: var(--brand-600, #ea580c);
    border-color: var(--brand-600, #ea580c);
  }
}

.call-link-btn {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  height: 28px;
  padding: 0 8px;
  font-size: 12px;
  font-weight: 600;
  color: #10b981;
  background: rgba(16, 185, 129, 0.1);
  border-radius: 6px;
  text-decoration: none;
  transition: all 0.15s ease;

  &:hover {
    background: rgba(16, 185, 129, 0.2);
    color: #059669;
  }
}

.contact-footer-hint {
  margin-top: 16px;
  text-align: center;
  font-size: 12px;
  color: var(--gray-400, #9ca3af);
  line-height: 1.5;
}
</style>
