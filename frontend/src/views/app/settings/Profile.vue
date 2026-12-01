<template>
  <section class="aux-polish settings-panel">
    <header class="panel-head">
      <div class="panel-heading">
        <span class="panel-head-icon" aria-hidden="true">
          <el-icon><User /></el-icon>
        </span>
        <div>
          <h2 class="panel-title">基本信息</h2>
          <p class="panel-desc">头像与基本资料会展示在你的订单和评价中，请如实填写。</p>
        </div>
      </div>
    </header>

    <AsyncState v-if="infoLoading || infoError" :loading="infoLoading" :error="infoError" title="个人资料加载失败" @retry="loadUserInfo" />
    <el-form v-else :model="profileForm" label-position="top" class="panel-form">
      <div class="avatar-row">
        <el-upload
          aria-label="更换头像"
          class="avatar-upload"
          :show-file-list="false"
          :auto-upload="false"
          :on-change="handleAvatarChange"
          accept="image/*"
        >
          <div class="avatar-shell">
            <el-avatar :size="88" :src="checkAvatarUrl(profileForm.avatar)" class="avatar-img">
              <span class="avatar-fallback">{{ profileForm.nickname?.charAt(0) || profileForm.username?.charAt(0) || 'U' }}</span>
            </el-avatar>
            <div class="avatar-mask">
              <el-icon v-if="uploadLoading" class="is-loading" :size="20"><Loading /></el-icon>
              <el-icon v-else :size="20"><Camera /></el-icon>
              <span class="mask-text">{{ uploadLoading ? '上传中' : '更换' }}</span>
            </div>
          </div>
        </el-upload>

        <div class="avatar-meta">
          <span class="avatar-name">{{ profileForm.nickname || profileForm.username || '未设置昵称' }}</span>
          <span class="avatar-hint">点击头像即可更换，支持 JPG / PNG / GIF，大小不超过 2MB</span>
        </div>
      </div>

      <div class="form-grid">
        <el-form-item label="用户名">
          <el-input v-model="profileForm.username" disabled />
          <div class="field-hint">用户名是账号的唯一标识，不支持修改</div>
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="profileForm.email" placeholder="请输入您的邮箱地址" />
        </el-form-item>
        <el-form-item label="昵称" class="span-full">
          <el-input v-model="profileForm.nickname" placeholder="请输入您的昵称" maxlength="20" show-word-limit />
        </el-form-item>
      </div>

      <footer class="panel-foot">
        <button type="button" class="btn btn-brand" @click="handleUpdateProfile" :disabled="profileLoading">
          <template v-if="profileLoading">
            <el-icon class="is-loading"><Loading /></el-icon>
            <span>保存中…</span>
          </template>
          <template v-else>保存修改</template>
        </button>
      </footer>
    </el-form>
  </section>
</template>

<script setup>
import { reactive, ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { Camera, Loading, User } from '@element-plus/icons-vue'
import { getCurrentUser, updateUserInfo, uploadAvatar } from '@/api/user'
import AsyncState from '@/components/common/AsyncState.vue'

const profileForm = reactive({
  id: '',
  username: '',
  nickname: '',
  phone: '',
  email: '',
  avatar: ''
})
const profileLoading = ref(false)
const uploadLoading = ref(false)
const infoLoading = ref(true)
const infoError = ref('')

const checkAvatarUrl = (url) => {
    if (!url) return ''
    if (url.startsWith('/static/')) return url
    if (url.startsWith('file://') || /^[A-Za-z]:/.test(url)) return ''
    return url
}

const loadUserInfo = async () => {
  infoLoading.value = true
  infoError.value = ''
  try {
    const res = await getCurrentUser()
    if (res.code !== 200 || !res.data) throw new Error(res.message || '个人资料加载失败')
    Object.assign(profileForm, res.data)
  } catch (error) {
    infoError.value = error.message || '个人资料暂不可用，请重新加载'
  } finally { infoLoading.value = false }
}

const handleUpdateProfile = async () => {
  if (infoLoading.value || infoError.value || profileLoading.value) return
  profileLoading.value = true
  try {
    const res = await updateUserInfo({
      nickname: profileForm.nickname,
      email: profileForm.email,
      avatar: profileForm.avatar
    })
    if (res.code === 200) {
      ElMessage.success('更新成功')
    } else {
      ElMessage.error(res.message || '更新失败')
    }
  } catch (error) {
    ElMessage.error('更新失败')
  } finally {
    profileLoading.value = false
  }
}

const handleAvatarChange = async (file) => {
  const isImage = file.raw.type.startsWith('image/')
  const isLt2M = file.raw.size / 1024 / 1024 < 2
  if (!isImage) return ElMessage.error('只能上传图片文件')
  if (!isLt2M) return ElMessage.error('图片大小不能超过2MB')

  uploadLoading.value = true
  try {
    const formData = new FormData()
    formData.append('file', file.raw)
    const res = await uploadAvatar(formData)
    if (res.code === 200) {
      profileForm.avatar = res.data
      ElMessage.success('头像上传成功')
      await handleUpdateProfile()
    } else {
      ElMessage.error(res.message || '上传失败')
    }
  } catch (error) {
    ElMessage.error('上传失败')
  } finally {
    uploadLoading.value = false
  }
}

onMounted(() => {
  loadUserInfo()
})
</script>

<style scoped lang="scss">
/* ---- 头像区 ---- */
.avatar-row {
  display: flex;
  align-items: center;
  gap: 20px;
  padding: 4px 0 26px;
  margin-bottom: 26px;
  border-bottom: 1px dashed var(--border-default);
}

.avatar-upload :deep(.el-upload) {
  display: block;
  border-radius: var(--radius-full);

  &:focus-visible {
    outline: none;
    box-shadow: var(--focus-ring);
  }
}

.avatar-shell {
  position: relative;
  width: 88px;
  height: 88px;
  border-radius: var(--radius-full);
  overflow: hidden;
  cursor: pointer;
  box-shadow: 0 0 0 3px var(--surface), 0 0 0 4px var(--border-default), var(--shadow-1);
  transition: box-shadow var(--duration-fast) var(--ease-out), transform var(--duration-fast) var(--ease-out);

  &:hover {
    box-shadow: 0 0 0 3px var(--surface), 0 0 0 4px var(--brand-500), var(--shadow-2);
    transform: translateY(-1px);
  }
}

.avatar-img {
  display: block;
  background: var(--surface-soft);
}

.avatar-fallback {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 32px;
  font-weight: 700;
  color: var(--text-brand);
  background: var(--surface-selected);
}

.avatar-mask {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  border-radius: var(--radius-full);
  background: color-mix(in srgb, var(--ink-950) 52%, transparent);
  color: var(--text-inverse);
  opacity: 0;
  transition: opacity var(--duration-fast) ease;
  backdrop-filter: blur(2px);
}

.avatar-shell:hover .avatar-mask {
  opacity: 1;
}

.mask-text {
  font-size: 12px;
  font-weight: 600;
}

.avatar-meta {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.avatar-name {
  font-size: 16px;
  font-weight: 700;
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.avatar-hint {
  font-size: 12.5px;
  color: var(--text-secondary);
  line-height: 1.6;
}

/* ---- 表单 ---- */
.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 4px 24px;

  @media (max-width: 760px) {
    grid-template-columns: 1fr;
  }
}

.span-full {
  grid-column: 1 / -1;
}

.field-hint {
  width: 100%;
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--text-secondary);
}

@media (max-width: 760px) {
  .avatar-row {
    flex-direction: column;
    text-align: center;
  }

  .panel-foot .btn {
    width: 100%;
  }
}
</style>
