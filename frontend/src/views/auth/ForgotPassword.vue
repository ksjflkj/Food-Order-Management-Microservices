<template>
  <div class="auth-view-content">
    <el-alert v-if="formError" class="auth-error" :title="formError" type="error" :closable="false" show-icon />
    <el-steps :active="step - 1" align-center finish-status="success" class="reset-steps">
      <el-step title="验证手机" />
      <el-step title="设置新密码" />
    </el-steps>

    <!-- 第一步：手机号 + 验证码 -->
    <el-form v-if="step === 1" :model="form" size="large" @submit.prevent="handleVerify">
      <el-form-item>
        <el-input
          v-model.trim="form.phone"
          aria-label="注册手机号" placeholder="注册手机号"
          maxlength="11"
          :prefix-icon="Iphone"
        />
      </el-form-item>
      <el-form-item>
        <div class="code-row">
          <el-input
            v-model.trim="form.code"
            aria-label="短信验证码" placeholder="短信验证码"
            maxlength="6"
            :prefix-icon="Message"
          />
          <el-button
            class="code-btn"
            :disabled="countdown > 0 || sendLoading"
            :loading="sendLoading"
            @click="handleSendCode"
          >
            {{ countdown > 0 ? `${countdown}s 后重发` : '获取验证码' }}
          </el-button>
        </div>
      </el-form-item>

      <el-button type="primary" size="large" class="submit-btn" native-type="submit">
        下一步
      </el-button>
    </el-form>

    <!-- 第二步：新密码 -->
    <el-form v-else :model="form" size="large" @submit.prevent="handleReset">
      <p class="verified-tip">已验证手机号 {{ maskPhone(form.phone) }}</p>
      <el-form-item>
        <el-input
          v-model.trim="form.newPassword"
          type="password"
          aria-label="新密码（至少 6 位）" placeholder="新密码（至少 6 位）"
          show-password
          autocomplete="new-password"
          :prefix-icon="Lock"
        />
      </el-form-item>
      <el-form-item>
        <el-input
          v-model.trim="form.confirmPassword"
          type="password"
          aria-label="确认新密码" placeholder="确认新密码"
          show-password
          autocomplete="new-password"
          :prefix-icon="Lock"
        />
      </el-form-item>

      <el-button
        type="primary"
        size="large"
        class="submit-btn"
        :loading="resetLoading"
        native-type="submit"
      >
        重置密码
      </el-button>
    </el-form>

    <div class="auth-links">
      <router-link to="/auth/login" class="text-link">← 返回登录</router-link>
    </div>
  </div>
</template>

<script setup>
import { onUnmounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Iphone, Message, Lock } from '@element-plus/icons-vue'
import { sendResetCode, resetPassword } from '@/api/auth'

const router = useRouter()
const formError = ref('')
const showError = message => { formError.value = message; ElMessage.error(message) }
const step = ref(1)
const countdown = ref(0)
const sendLoading = ref(false)
const resetLoading = ref(false)
let timer = null

const form = reactive({
  phone: '',
  code: '',
  newPassword: '',
  confirmPassword: ''
})

const PHONE_PATTERN = /^1[3-9]\d{9}$/

const maskPhone = (phone) => {
  if (!phone || phone.length < 7) return phone
  return `${phone.slice(0, 3)}****${phone.slice(-4)}`
}

function startCountdown() {
  countdown.value = 60
  timer = setInterval(() => {
    countdown.value--
    if (countdown.value <= 0) clearInterval(timer)
  }, 1000)
}

async function handleSendCode() {
  if (!PHONE_PATTERN.test(form.phone)) {
    showError('请输入正确的手机号')
    return
  }
  formError.value = ''
  sendLoading.value = true
  try {
    const res = await sendResetCode(form.phone)
    if (res.code === 200) {
      ElMessage.success(res.message && res.message !== 'success' ? res.message : '验证码请求已受理，请留意短信')
      startCountdown()
    } else {
      showError(res.message || '发送失败')
    }
  } catch (e) {
    showError(e.message || '发送失败')
  } finally {
    sendLoading.value = false
  }
}

function handleVerify() {
  if (!PHONE_PATTERN.test(form.phone)) {
    showError('请输入正确的手机号')
    return
  }
  if (!form.code) {
    showError('请输入短信验证码')
    return
  }
  step.value = 2
}

async function handleReset() {
  if (!form.newPassword || form.newPassword.length < 6) {
    showError('新密码至少 6 位')
    return
  }
  if (form.newPassword !== form.confirmPassword) {
    showError('两次输入的密码不一致')
    return
  }
  formError.value = ''
  resetLoading.value = true
  try {
    const res = await resetPassword({
      phone: form.phone,
      code: form.code,
      newPassword: form.newPassword
    })
    if (res.code === 200) {
      ElMessage.success('密码重置成功！请使用新密码登录')
      router.push('/auth/login')
    } else {
      showError(res.message || '重置失败')
      if (res.message?.includes('验证码')) step.value = 1
    }
  } catch (e) {
    showError(e.message || '重置失败')
    if (e.message?.includes('验证码')) step.value = 1
  } finally {
    resetLoading.value = false
  }
}

onUnmounted(() => timer && clearInterval(timer))
</script>

<style scoped lang="scss">
.reset-steps {
  margin-bottom: 26px;
}

.code-row {
  display: flex;
  gap: 10px;
  width: 100%;
}

.code-btn {
  flex-shrink: 0;
  width: 116px;
}

.verified-tip {
  font-size: 13px;
  color: var(--gray-500);
  margin-bottom: 14px;
}

.submit-btn {
  width: 100%;
  font-weight: 700;
  letter-spacing: 0;
  background: var(--brand-500);
  border: none;
  box-shadow: none;

  &:hover {
    background: var(--brand-600);
  }
}

.auth-links {
  margin-top: 20px;
  text-align: center;
  font-size: 13px;
}

.text-link {
  color: var(--brand-500);

  &:hover {
    color: var(--brand-600);
  }
}
</style>
