<template>
  <div class="placeholder-page">
    <div class="placeholder-card">
      <div class="placeholder-icon" aria-hidden="true">
        <el-icon><Tools /></el-icon>
      </div>
      <h2>{{ route.meta.title || '页面' }}</h2>
      <p>
        该页面属于
        <el-tag size="small" effect="plain" type="warning">{{ route.meta.phase || '后续' }} 阶段</el-tag>
        的开发计划，正在按新版设计逐步实现。
      </p>
      <div class="placeholder-actions">
        <el-button @click="router.back()">返回上一页</el-button>
        <el-button type="primary" @click="router.push('/app/home')">回到首页</el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { useRoute, useRouter } from 'vue-router'
import { Tools } from '@element-plus/icons-vue'

const route = useRoute()
const router = useRouter()
</script>

<style scoped lang="scss">
.placeholder-page {
  min-height: 60vh;
  display: grid;
  place-items: center;
  padding: 40px 20px;
}

.placeholder-card {
  text-align: center;
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  padding: 56px 64px;

  h2 {
    font-size: 22px;
    margin-bottom: 10px;
    color: var(--gray-900);
  }

  p {
    color: var(--gray-500);
    font-size: 14px;
  }
}

.placeholder-icon {
  display: grid;
  place-items: center;
  width: 64px;
  height: 64px;
  margin: 0 auto 14px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  background: var(--surface-strong);
  color: var(--text-secondary);
  font-size: 28px;
}

.placeholder-actions {
  display: flex;
  justify-content: center;
  gap: 12px;
  margin-top: 26px;

  :deep(.el-button) {
    min-height: 44px;
    margin-left: 0;
  }
}

@media (max-width: 540px) {
  .placeholder-page {
    padding: 24px 0;
  }

  .placeholder-card {
    width: 100%;
    padding: 40px 20px;
  }

  .placeholder-actions {
    flex-direction: column-reverse;

    :deep(.el-button) {
      width: 100%;
    }
  }
}
</style>
