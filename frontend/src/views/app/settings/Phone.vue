<template>
  <section class="aux-polish settings-panel">
    <header class="panel-head">
      <div class="panel-heading">
        <span class="panel-head-icon" aria-hidden="true">
          <el-icon><Iphone /></el-icon>
        </span>
        <div>
          <h2 class="panel-title">手机绑定</h2>
          <p class="panel-desc">手机号用于登录、找回密码及接收订单等重要通知。</p>
        </div>
      </div>
    </header>

    <AsyncState v-if="infoLoading || infoError" :loading="infoLoading" :error="infoError" title="绑定手机信息加载失败" @retry="loadUserInfo" />
    <template v-else>
    <div class="phone-current">
      <div class="phone-current-icon">
        <el-icon :size="22"><Iphone /></el-icon>
      </div>
      <div class="phone-current-meta">
        <span class="phone-label">当前绑定手机号</span>
        <span class="phone-number">{{ maskedPhone }}</span>
      </div>
      <span class="phone-tag" :class="{ 'is-unbound': !profileForm.phone }">
        <span class="tag-dot" />
        {{ profileForm.phone ? '已绑定' : '未绑定' }}
      </span>
    </div>

    <h3 class="panel-sub">更换手机号</h3>

    <el-form :model="phoneForm" :rules="phoneRules" ref="phoneFormRef" label-position="top" class="panel-form narrow-form">
      <el-form-item label="原手机号" prop="oldPhone">
        <el-input v-model="phoneForm.oldPhone" type="tel" autocomplete="tel" inputmode="numeric" placeholder="请输入当前绑定的手机号" />
      </el-form-item>

      <el-form-item label="新手机号" prop="phone">
        <el-input v-model="phoneForm.phone" type="tel" autocomplete="tel" inputmode="numeric" placeholder="请输入新的手机号" />
      </el-form-item>

      <el-form-item label="验证码" prop="code">
        <div class="code-group">
          <el-input v-model="phoneForm.code" inputmode="numeric" autocomplete="one-time-code" placeholder="请输入6位验证码" maxlength="6" class="code-input" />
          <button
            type="button"
            class="btn btn-ghost code-btn"
            @click="handleSendCode"
            :disabled="codeCountdown > 0"
          >
            {{ codeCountdown > 0 ? `${codeCountdown}s 后重试` : '获取验证码' }}
          </button>
        </div>
        <div class="field-hint">验证码将发送至新手机号，10 分钟内有效</div>
      </el-form-item>

      <div class="panel-foot">
        <button type="button" class="btn btn-brand" @click="handleUpdatePhone" :disabled="phoneLoading">
          <template v-if="phoneLoading">
            <span class="loading-spinner"></span>
            <span>绑定中…</span>
          </template>
          <template v-else>立即绑定</template>
        </button>
      </div>
    </el-form>
    </template>
  </section>
</template>

<script setup>
import { reactive, ref, computed, onMounted, onUnmounted } from 'vue'
import { ElMessage } from 'element-plus'
import { Iphone } from '@element-plus/icons-vue'
import { getCurrentUser, sendPhoneCode, updatePhone } from '@/api/user'
import AsyncState from '@/components/common/AsyncState.vue'

const profileForm = reactive({
  phone: ''
})

const phoneFormRef = ref(null)
const phoneForm = reactive({
  oldPhone: '',
  phone: '',
  code: ''
})
const phoneLoading = ref(false)
const codeCountdown = ref(0)
const infoLoading = ref(true)
const infoError = ref('')
let codeTimer = null
onUnmounted(() => clearInterval(codeTimer))

// 手机号脱敏：保留前 3 位和后 4 位，中间替换为 ****
const maskedPhone = computed(() => {
  const phone = profileForm.phone
  if (!phone) return '尚未绑定'
  return phone.replace(/^(\d{3})\d{4}(\d{4})$/, '$1****$2')
})

const phoneRules = {
  oldPhone: [
    { required: true, message: '请输入原手机号', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '手机号格式不正确', trigger: 'blur' }
  ],
  phone: [
    { required: true, message: '请输入新手机号', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '手机号格式不正确', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (value && value === phoneForm.oldPhone) {
          callback(new Error('新手机号不能与原手机号相同'))
        } else {
          callback()
        }
      },
      trigger: 'blur'
    }
  ],
  code: [
    { required: true, message: '请输入验证码', trigger: 'blur' },
    { pattern: /^\d{6}$/, message: '验证码为6位数字', trigger: 'blur' }
  ]
}

const loadUserInfo = async () => {
  infoLoading.value = true
  infoError.value = ''
  try {
    const res = await getCurrentUser()
    if (res.code !== 200 || !res.data) throw new Error(res.message || '绑定手机信息加载失败')
    profileForm.phone = res.data.phone
  } catch (error) {
    infoError.value = error.message || '绑定手机信息暂不可用，请重新加载'
  } finally { infoLoading.value = false }
}

const handleSendCode = async () => {
  if (infoLoading.value || infoError.value || codeCountdown.value > 0) return
  if (!phoneForm.oldPhone || !/^1[3-9]\d{9}$/.test(phoneForm.oldPhone)) {
    ElMessage.warning('请先填写正确的原手机号')
    return
  }
  if (!/^1[3-9]\d{9}$/.test(phoneForm.phone)) {
    ElMessage.warning('请输入正确的新手机号')
    return
  }
  try {
    const res = await sendPhoneCode(phoneForm.phone)
    if (res.code === 200) {
      ElMessage.success('验证码已发送')
      codeCountdown.value = 60
      clearInterval(codeTimer)
      codeTimer = setInterval(() => {
        codeCountdown.value--
        if (codeCountdown.value <= 0) {
          clearInterval(codeTimer)
        }
      }, 1000)
    } else {
      ElMessage.error(res.message || '发送失败')
    }
  } catch (error) {
    ElMessage.error('发送失败')
  }
}

const handleUpdatePhone = async () => {
  if (infoLoading.value || infoError.value || phoneLoading.value) return
  if (!phoneFormRef.value) return
  await phoneFormRef.value.validate(async (valid) => {
    if (valid) {
      phoneLoading.value = true
      try {
        const res = await updatePhone({
          oldPhone: phoneForm.oldPhone,
          phone: phoneForm.phone,
          code: phoneForm.code
        })
        if (res.code === 200) {
          ElMessage.success('手机号修改成功')
          profileForm.phone = phoneForm.phone
          phoneForm.oldPhone = ''
          phoneForm.phone = ''
          phoneForm.code = ''
        } else {
          ElMessage.error(res.message || '绑定失败')
        }
      } catch (error) {
        ElMessage.error('绑定失败')
      } finally {
        phoneLoading.value = false
      }
    }
  })
}

onMounted(() => {
  loadUserInfo()
})
</script>

<style scoped lang="scss">
/* ---- 当前绑定状态行 ---- */
.phone-current {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 2px 0 28px;
  border-bottom: 1px solid var(--border-subtle);
}

.phone-current-icon {
  flex-shrink: 0;
  width: 44px;
  height: 44px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--radius-sm);
  background: var(--surface-soft);
  color: var(--text-secondary);
}

.phone-current-meta {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.phone-label {
  font-size: 12px;
  color: var(--text-secondary);
}

.phone-number {
  font-family: var(--font-mono);
  font-size: 18px;
  font-weight: 700;
  letter-spacing: 0;
  color: var(--text-primary);
}

.phone-tag {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 12px;
  border-radius: var(--radius-full);
  background: color-mix(in srgb, var(--success) 12%, transparent);
  color: var(--text-success);
  font-size: 12px;
  font-weight: 600;
}

.tag-dot {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-full);
  background: var(--success);
}

.phone-tag.is-unbound {
  background: var(--surface-strong);
  color: var(--text-secondary);

  .tag-dot {
    background: var(--text-disabled);
  }
}

/* ---- 更换手机号小节 ---- */
.panel-sub {
  margin: 28px 0 18px;
  font-size: 14px;
  font-weight: 700;
  color: var(--text-primary);
}

.narrow-form {
  max-width: 480px;
}

/* ---- 验证码行 ---- */
.code-group {
  display: flex;
  align-items: stretch;
  gap: 10px;
  width: 100%;
}

.code-input {
  flex: 1;
}

.code-input :deep(.el-input__inner) {
  font-family: var(--font-mono);
  letter-spacing: 0;
}

.code-btn {
  flex-shrink: 0;
  min-width: 112px;
  min-height: 44px;
  padding: 0 14px;
  font-size: 13px;

  &:disabled {
    font-variant-numeric: tabular-nums;
  }
}

@media (max-width: 760px) {
  .narrow-form {
    max-width: none;
  }

  .phone-current {
    flex-wrap: wrap;
  }

  .code-group {
    flex-direction: column;
  }

  .code-btn {
    width: 100%;
  }

}
</style>
