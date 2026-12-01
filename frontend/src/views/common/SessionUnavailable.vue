<template>
  <main class="aux-polish session-unavailable">
    <el-result
      icon="warning"
      title="暂时无法验证会话"
      :sub-title="message"
    >
      <template #extra>
        <el-button type="primary" :loading="retrying" @click="retry">重试</el-button>
        <el-button :disabled="retrying" @click="router.push('/')">返回首页</el-button>
      </template>
    </el-result>
  </main>
</template>

<script setup>
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getSafeLoginRedirect } from '@/utils/routeRole'

const route = useRoute()
const router = useRouter()
const retrying = ref(false)
const message = ref('服务暂不可用，当前登录状态已保留。请检查网络后重试，无需重新登录。')

async function retry() {
  if (retrying.value) return
  const redirect = getSafeLoginRedirect(route.query.redirect, router)
  const target = redirect && router.resolve(redirect).name !== 'session-unavailable'
    ? redirect : '/app/home'
  retrying.value = true
  try {
    await router.replace(target)
  } catch {
    message.value = '页面加载失败，请检查网络后重试。当前登录状态仍已保留。'
  } finally {
    retrying.value = false
  }
}
</script>

<style scoped>
.session-unavailable {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 24px;
  background: var(--surface);
}
</style>
