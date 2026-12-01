<template>
  <div class="aux-polish guest-notice">
    <div class="notice-card">
      <div class="notice-icon">
        <el-icon :size="30"><Lock /></el-icon>
      </div>
      <h2>这个页面需要登录</h2>
      <p>你当前是游客身份，可以自由浏览商家与菜品。<br />登录后即可下单、查看订单和使用钱包等功能。</p>
      <div class="notice-actions">
        <el-button size="large" @click="router.push('/app/home')">继续逛逛</el-button>
        <el-button size="large" type="primary" @click="goLogin">去登录</el-button>
      </div>
      <router-link to="/auth/register" class="register-link">还没有账号？立即注册</router-link>
    </div>
  </div>
</template>

<script setup>
import { useRoute, useRouter } from 'vue-router'
import { Lock } from '@element-plus/icons-vue'

const route = useRoute()
const router = useRouter()

function goLogin() {
  const from = route.query.from
  router.push(from ? `/auth/login?redirect=${encodeURIComponent(from)}` : '/auth/login')
}
</script>

<style scoped lang="scss">
.guest-notice {
  min-height: 60vh;
  display: grid;
  place-items: center;
  padding: 40px 20px;
}

.notice-card {
  text-align: center;
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  padding: 56px 64px;

  h2 {
    font-size: 22px;
    color: var(--gray-900);
    margin-bottom: 12px;
  }

  p {
    color: var(--text-secondary);
    font-size: 14px;
    line-height: 1.9;
  }
}

.notice-icon {
  width: 64px;
  height: 64px;
  margin: 0 auto 16px;
  border-radius: var(--radius-lg);
  display: grid;
  place-items: center;
  border: 1px solid var(--border-default);
  background: var(--surface-strong);
  color: var(--text-secondary);
}

.notice-actions {
  display: flex;
  justify-content: center;
  gap: 12px;
  margin-top: 26px;

  :deep(.el-button) {
    min-height: 44px;
    margin-left: 0;
  }
}

.register-link {
  display: inline-block;
  margin-top: 18px;
  font-size: 13px;
  color: var(--text-brand);

  &:hover {
    color: var(--text-brand);
  }
}

@media (max-width: 540px) {
  .guest-notice {
    min-height: 55vh;
    padding: 24px 0;
  }

  .notice-card {
    width: 100%;
    padding: 40px 20px;
  }

  .notice-actions {
    flex-direction: column-reverse;

    :deep(.el-button) {
      width: 100%;
    }
  }
}
</style>
