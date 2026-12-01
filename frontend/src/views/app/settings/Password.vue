<template>
  <section class="aux-polish settings-panel">
    <header class="panel-head">
      <div class="panel-heading">
        <span class="panel-head-icon" aria-hidden="true">
          <el-icon><Lock /></el-icon>
        </span>
        <div>
          <h2 class="panel-title">登录密码</h2>
          <p class="panel-desc">建议使用字母与数字组合的强密码，定期更换可以更好地保护账号安全。</p>
        </div>
      </div>
    </header>

    <el-form :model="passwordForm" :rules="passwordRules" ref="passwordFormRef" label-position="top" class="panel-form narrow-form">
      <el-form-item label="原密码" prop="oldPassword">
        <el-input v-model="passwordForm.oldPassword" type="password" autocomplete="current-password" placeholder="请输入当前使用的密码" show-password />
      </el-form-item>

      <div class="form-divider" />

      <el-form-item label="新密码" prop="newPassword">
        <el-input v-model="passwordForm.newPassword" type="password" autocomplete="new-password" placeholder="请输入新的登录密码" show-password />
        <div class="field-hint">密码长度须在 6-20 个字符之间</div>
      </el-form-item>

      <el-form-item label="确认新密码" prop="confirmPassword">
        <el-input v-model="passwordForm.confirmPassword" type="password" autocomplete="new-password" placeholder="请再次输入新密码" show-password />
      </el-form-item>

      <div class="notice-row">
        <el-icon :size="14"><InfoFilled /></el-icon>
        <span>密码修改成功后，需要使用新密码重新登录。</span>
      </div>

      <div class="panel-foot">
        <button type="button" class="btn btn-brand" @click="handleChangePassword" :disabled="passwordLoading">
          <template v-if="passwordLoading">
            <span class="loading-spinner"></span>
            <span>提交中…</span>
          </template>
          <template v-else>确认修改密码</template>
        </button>
      </div>
    </el-form>
  </section>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Lock, InfoFilled } from '@element-plus/icons-vue'
import { changePassword } from '@/api/user'

const passwordFormRef = ref(null)
const passwordForm = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: ''
})
const passwordLoading = ref(false)

const validateConfirmPassword = (rule, value, callback) => {
  if (value !== passwordForm.newPassword) {
    callback(new Error('两次输入的密码不一致'))
  } else {
    callback()
  }
}

const passwordRules = {
  oldPassword: [{ required: true, message: '请输入原密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, max: 20, message: '密码长度6-20个字符', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    { validator: validateConfirmPassword, trigger: 'blur' }
  ]
}

const handleChangePassword = async () => {
  if (!passwordFormRef.value) return
  await passwordFormRef.value.validate(async (valid) => {
    if (valid) {
      passwordLoading.value = true
      try {
        const res = await changePassword({
          oldPassword: passwordForm.oldPassword,
          newPassword: passwordForm.newPassword
        })
        if (res.code === 200) {
          ElMessage.success('密码修改成功，请重新登录')
          passwordForm.oldPassword = ''
          passwordForm.newPassword = ''
          passwordForm.confirmPassword = ''
        } else {
          ElMessage.error(res.message || '修改失败')
        }
      } catch (error) {
        ElMessage.error('修改失败')
      } finally {
        passwordLoading.value = false
      }
    }
  })
}
</script>

<style scoped lang="scss">
/* ---- 窄表单 ---- */
.narrow-form {
  max-width: 480px;
}

.form-divider {
  height: 1px;
  background: var(--border-subtle);
  margin: 4px 0 22px;
}

/* ---- 重新登录提示 ---- */
.notice-row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-top: 4px;
  padding: 10px 14px;
  border-radius: var(--radius-md);
  background: var(--status-info-soft);
  color: var(--text-secondary);
  font-size: 12.5px;
  line-height: 1.6;

  .el-icon {
    flex-shrink: 0;
    margin-top: 3px;
  }
}

@media (max-width: 760px) {
  .narrow-form {
    max-width: none;
  }
}
</style>
