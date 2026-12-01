<template>
  <div class="aux-polish not-found">
    <div class="nf-code">404</div>
    <p>你访问的页面不存在，或者已经被移动到了别处。</p>
    <div class="nf-actions">
      <el-button @click="router.back()">返回上一页</el-button>
      <el-button type="primary" @click="router.push('/')">回到项目主页</el-button>
    </div>
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router'

const router = useRouter()
</script>

<style scoped lang="scss">
.not-found {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  background: var(--gray-50);

  p {
    color: var(--text-secondary);
  }
}

.nf-code {
  font-size: 120px;
  font-weight: 800;
  line-height: 1;
}

.nf-actions {
  margin-top: 18px;
}
</style>

.nf-code { color: var(--text-brand); }
