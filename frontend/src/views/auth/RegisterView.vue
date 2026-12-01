<template>
  <div class="auth-view-content">
    <el-alert v-if="formError" class="auth-error" :title="formError" type="error" :closable="false" show-icon />
    <el-form :model="form" size="large" @submit.prevent="handleRegister">
      <el-form-item>
        <el-input
          v-model.trim="form.username"
          aria-label="用户名" placeholder="用户名"
          autocomplete="username"
          :prefix-icon="User"
        />
      </el-form-item>
      <el-form-item>
        <el-input
          v-model.trim="form.phone"
          aria-label="手机号" placeholder="手机号"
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
            :disabled="codeCountdown > 0 || sendingCode"
            :loading="sendingCode"
            @click="handleSendCode"
          >
            {{ codeCountdown > 0 ? `${codeCountdown}s 后重发` : '获取验证码' }}
          </el-button>
        </div>
      </el-form-item>
      <el-form-item>
        <el-input
          v-model.trim="form.password"
          type="password"
          aria-label="密码（至少 6 位）" placeholder="密码（至少 6 位）"
          show-password
          autocomplete="new-password"
          :prefix-icon="Lock"
        />
      </el-form-item>
      <el-form-item>
        <el-input
          v-model.trim="form.confirmPassword"
          type="password"
          aria-label="确认密码" placeholder="确认密码"
          show-password
          autocomplete="new-password"
          :prefix-icon="Lock"
        />
      </el-form-item>
      <el-form-item>
        <el-input
          v-model.trim="form.email"
          aria-label="邮箱（选填）" placeholder="邮箱（选填）"
          autocomplete="email"
          :prefix-icon="Postcard"
        />
      </el-form-item>

      <el-button
        type="primary"
        size="large"
        class="submit-btn"
        :loading="loading"
        native-type="submit"
      >
        注 册
      </el-button>
    </el-form>

    <div class="auth-links">
      <span>已有账号？<router-link to="/auth/login" class="text-link">直接登录</router-link></span>
    </div>
  </div>
</template>

<script setup>
import { onUnmounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { User, Lock, Iphone, Message, Postcard } from '@element-plus/icons-vue'
import { register, sendRegisterCode } from '@/api/auth'

const router = useRouter()
const formError = ref('')
const showError = message => { formError.value = message; ElMessage.error(message) }
const loading = ref(false)
const sendingCode = ref(false)
const codeCountdown = ref(0)
let codeTimer = null
onUnmounted(() => clearInterval(codeTimer))

const form = reactive({
  username: '',
  password: '',
  confirmPassword: '',
  phone: '',
  code: '',
  email: ''
})

const PHONE_PATTERN = /^1[3-9]\d{9}$/

function validateForm() {
  if (!form.username) {
    showError('用户名不可为空')
    return false
  }
  if (!PHONE_PATTERN.test(form.phone)) {
    showError('请输入正确的手机号')
    return false
  }
  if (!form.code) {
    showError('请输入短信验证码')
    return false
  }
  if (!form.password || form.password.length < 6) {
    showError('密码至少 6 位')
    return false
  }
  if (form.password !== form.confirmPassword) {
    showError('两次输入的密码不一致')
    return false
  }
  return true
}

async function handleSendCode() {
  if (!PHONE_PATTERN.test(form.phone)) {
    showError('请先输入正确的手机号')
    return
  }
  formError.value = ''
  sendingCode.value = true
  try {
    const res = await sendRegisterCode(form.phone)
    if (res.code === 200) {
      ElMessage.success(res.message && res.message !== 'success' ? res.message : '验证码请求已受理，请留意短信')
      codeCountdown.value = 60
      clearInterval(codeTimer)
      codeTimer = setInterval(() => {
        codeCountdown.value--
        if (codeCountdown.value <= 0) clearInterval(codeTimer)
      }, 1000)
    } else {
      showError(res.message || '发送失败')
    }
  } catch (e) {
    showError(e.message || '发送失败')
  } finally {
    sendingCode.value = false
  }
}

async function handleRegister() {
  if (!validateForm() || loading.value) return
  formError.value = ''
  loading.value = true
  try {
    const res = await register({
      username: form.username,
      password: form.password,
      phone: form.phone,
      code: form.code,
      email: form.email || undefined
    })
    if (res.code === 200) {
      ElMessage.success('注册成功！请登录')
      router.push('/auth/login')
    } else {
      showError(res.message || '注册失败')
    }
  } catch (e) {
    showError(e.message || '注册失败')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped lang="scss">
.code-row {
  display: flex;
  gap: 10px;
  width: 100%;
}

.code-btn {
  flex-shrink: 0;
  width: 116px;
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
  color: var(--gray-700);
}

.text-link {
  color: var(--brand-500);

  &:hover {
    color: var(--brand-600);
  }
}
</style>
