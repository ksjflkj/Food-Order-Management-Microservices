<template>
  <div class="auth-view-content">
    <el-alert v-if="formError" class="auth-error" :title="formError" type="error" :closable="false" show-icon />
    <el-form :model="form" size="large" @submit.prevent="handleLogin">
      <el-form-item>
        <el-input
          v-model.trim="form.account"
          aria-label="用户名 / 手机号" placeholder="用户名 / 手机号"
          autocomplete="username"
          :prefix-icon="User"
        />
      </el-form-item>
      <el-form-item>
        <el-input
          v-model.trim="form.password"
          type="password"
          aria-label="密码" placeholder="密码"
          autocomplete="current-password"
          show-password
          :prefix-icon="Lock"
          @keyup.enter="handleLogin"
        />
      </el-form-item>

      <!-- 图形验证码（分级安全挑战） -->
      <transition name="captcha-fade">
        <el-form-item v-if="showCaptcha" class="captcha-form-item">
          <div class="captcha-row">
            <el-input
              ref="captchaInputRef"
              v-model.trim="form.captchaAnswer"
              aria-label="图形验证码" placeholder="图形验证码"
              maxlength="10"
              autocomplete="off"
              :prefix-icon="Key"
              @keyup.enter="handleLogin"
            />
            <button
              class="captcha-img-box"
              type="button"
              aria-label="更换图形验证码"
              :disabled="captchaLoading"
              :class="{ 'is-loading': captchaLoading }"
              title="看不清？点击更换验证码"
              @click="fetchCaptcha"
            >
              <img
                v-if="captchaImageSrc"
                :src="captchaImageSrc"
                alt="验证码"
                class="captcha-img"
              />
              <div v-else class="captcha-placeholder">
                <el-icon :size="15" class="is-loading"><Loading /></el-icon>
                <span>加载中</span>
              </div>
              <div class="captcha-refresh-overlay">
                <el-icon :size="13"><RefreshRight /></el-icon>
              </div>
            </button>
          </div>
        </el-form-item>
      </transition>

      <div class="options-row">
        <el-checkbox v-model="rememberMe">记住我</el-checkbox>
        <router-link to="/auth/forgot-password" class="text-link">忘记密码？</router-link>
      </div>

      <el-button
        type="primary"
        size="large"
        class="submit-btn"
        :loading="loading"
        native-type="submit"
      >
        登 录
      </el-button>
    </el-form>

    <div class="auth-links">
      <span>还没有账号？<router-link to="/auth/register" class="text-link">立即注册</router-link></span>
      <button type="button" class="browse-link" @click="handleBrowse">暂不登录，先逛逛 →</button>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { User, Lock, Key, RefreshRight, Loading } from '@element-plus/icons-vue'
import { getImageCaptcha, login } from '@/api/auth'
import { setToken } from '@/utils/auth'
import { useUserStore } from '@/stores/user'
import { getDefaultRouteByRole, getSafeLoginRedirect } from '@/utils/routeRole'

const router = useRouter()
const formError = ref('')
const showError = message => { formError.value = message; ElMessage.error(message) }
const route = useRoute()
const userStore = useUserStore()

const rememberMe = ref(false)
const loading = ref(false)
const showCaptcha = ref(false)
const captchaLoading = ref(false)
const captchaInputRef = ref(null)

const captchaData = reactive({
  captchaId: '',
  imageBase64: ''
})

const form = reactive({
  account: '',
  password: '',
  captchaAnswer: ''
})

const captchaImageSrc = computed(() => {
  if (!captchaData.imageBase64) return ''
  if (captchaData.imageBase64.startsWith('data:')) {
    return captchaData.imageBase64
  }
  return `data:image/png;base64,${captchaData.imageBase64}`
})

const fetchCaptcha = async () => {
  if (captchaLoading.value) return
  captchaLoading.value = true
  form.captchaAnswer = ''
  try {
    const res = await getImageCaptcha()
    if (res.code === 200 && res.data) {
      captchaData.captchaId = res.data.captchaId || ''
      captchaData.imageBase64 = res.data.imageBase64 || ''
    } else {
      showError(res.message || '获取图形验证码失败')
    }
  } catch (error) {
    showError(error.message || '获取图形验证码失败，请重试')
  } finally {
    captchaLoading.value = false
    nextTick(() => {
      captchaInputRef.value?.focus?.()
    })
  }
}

function validateForm() {
  if (!form.account) {
    showError('请输入用户名或手机号')
    return false
  }
  if (!form.password) {
    showError('请输入密码')
    return false
  }
  if (showCaptcha.value && !form.captchaAnswer) {
    showError('请输入图形验证码')
    captchaInputRef.value?.focus?.()
    return false
  }
  return true
}

// 暂不登录：游客 token 已由路由守卫自动申请，直接进入 C 端
const handleBrowse = () => {
  router.push('/app/home')
}

const handleLogin = async () => {
  if (!validateForm() || loading.value) return
  formError.value = ''
  loading.value = true
  try {
    const payload = {
      account: form.account,
      password: form.password
    }
    if (showCaptcha.value && captchaData.captchaId) {
      payload.captchaId = captchaData.captchaId
      payload.captchaAnswer = form.captchaAnswer
    }

    const res = await login(payload)

    if (res.code === 200) {
      setToken(res.data.token)
      await userStore.fetchUserInfo()
      ElMessage.success('登录成功')
      // 仅跳回合法站内页面；无效来源按角色回首页，硬跳转确保状态干净。
      const target = getSafeLoginRedirect(route.query.redirect, router)
        || getDefaultRouteByRole(userStore.userInfo?.role, {
            hasApprovedMerchant: userStore.hasApprovedMerchant
          })
      window.location.href = target
    } else if (res.code === 428) {
      showCaptcha.value = true
      await fetchCaptcha()
      ElMessage.warning(res.message || '请完成图形验证')
    } else {
      // 其他失败，如果当前处于验证码模式，图形验证码在服务端单次消费后已失效，必须刷新换新图
      if (showCaptcha.value) {
        await fetchCaptcha()
      }
      showError(res.message || '登录失败')
    }
  } catch (error) {
    // 428 Precondition Required: 触发分级图形验证码挑战（或验证码错误/已过期）
    if (error.status === 428 || error.code === 428) {
      showCaptcha.value = true
      await fetchCaptcha()
      ElMessage.warning(error.message || '请完成图形验证')
    } else {
      // 400 凭据错误或 429 限流等：若已在验证码模式，验证码已被消费，换新图
      if (showCaptcha.value) {
        await fetchCaptcha()
      }
      showError(error.message || '登录失败')
    }
  } finally {
    loading.value = false
  }
}
</script>

<style scoped lang="scss">
.captcha-form-item {
  margin-bottom: 18px;
}

.captcha-row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
}

.captcha-img-box {
  position: relative;
  width: 120px;
  height: 40px;
  flex-shrink: 0;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-default);
  background: #ffffff;
  overflow: hidden;
  cursor: pointer;
  display: grid;
  place-items: center;
  user-select: none;
  transition: border-color var(--duration-fast), box-shadow var(--duration-fast);

  &:hover {
    border-color: var(--brand-500);

    .captcha-refresh-overlay {
      opacity: 1;
    }
  }

  &.is-loading {
    cursor: wait;
    pointer-events: none;
  }
}

.captcha-img {
  width: 100%;
  height: 100%;
  object-fit: fill;
  display: block;
}

.captcha-placeholder {
  display: flex;
  align-items: center;
  gap: 4px;
  color: var(--gray-500);
  font-size: 11.5px;
}

.captcha-refresh-overlay {
  position: absolute;
  right: 2px;
  bottom: 2px;
  background: rgba(0, 0, 0, 0.45);
  color: #ffffff;
  border-radius: 4px;
  padding: 1px 4px;
  display: flex;
  align-items: center;
  justify-content: center;
  opacity: 0;
  transition: opacity var(--duration-fast);
}

.captcha-fade-enter-active,
.captcha-fade-leave-active {
  transition: opacity 0.25s var(--ease-out), transform 0.25s var(--ease-out);
}

.captcha-fade-enter-from,
.captcha-fade-leave-to {
  opacity: 0;
  transform: translateY(-6px);
}

.options-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 18px;
}

.text-link {
  font-size: 13px;
  color: var(--brand-500);

  &:hover {
    color: var(--brand-600);
  }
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
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: var(--gray-700);
}

.browse-link {
  border: none;
  background: transparent;
  color: var(--gray-400);
  font-size: 12.5px;
  cursor: pointer;
  text-decoration: underline dashed;
  text-underline-offset: 3px;

  &:hover {
    color: var(--gray-700);
  }
}
</style>
