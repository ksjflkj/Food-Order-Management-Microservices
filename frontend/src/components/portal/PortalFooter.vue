<template>
  <footer class="landing-footer">
    <div class="portal-container footer-inner">
      <div class="footer-brand">
        <div class="brand">
          <span class="brand-logo">饿</span>
          <span class="brand-name">小饿点餐</span>
        </div>
        <p>基于 Spring Cloud 的外卖点餐微服务平台<br />从单体到微服务的完整实战项目</p>
      </div>

      <div class="footer-col">
        <h4>快速进入</h4>
        <router-link to="/app/home">用户点餐端</router-link>
        <router-link to="/merchant/home">商家工作台</router-link>
        <router-link to="/admin/home">平台运营后台</router-link>
      </div>

      <div class="footer-col">
        <h4>了解项目</h4>
        <a href="#product">产品体验</a>
        <a href="#arch">微服务架构</a>
        <a href="#tech">技术栈</a>
      </div>

      <div class="footer-col">
        <h4>账号</h4>
        <router-link to="/auth/login">登录</router-link>
        <router-link to="/auth/register">注册</router-link>
        <router-link to="/auth/forgot-password">找回密码</router-link>
      </div>
    </div>

    <div class="footer-bar">
      <div class="portal-container">
        FoodOrder Microservices · Java 21 / Spring Boot 4 / Spring Cloud 2025 / Vue 3 · 学习实战项目
      </div>
    </div>
  </footer>
</template>

<style scoped lang="scss">
.landing-footer {
  background: var(--portal-footer-bg);
  color: var(--text-secondary);
  border-top: 1px solid var(--border-subtle);
}

.footer-inner {
  display: grid;
  grid-template-columns: 1.6fr 1fr 1fr 1fr;
  gap: 32px;
  padding: 56px 24px;

  @media (max-width: 760px) {
    grid-template-columns: 1fr 1fr;
  }

  @media (max-width: 520px) {
    grid-template-columns: 1fr;
    gap: 28px;
    padding-block: 44px;
  }
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
}

.brand-logo {
  width: 32px;
  height: 32px;
  border-radius: 9px;
  background: var(--brand-gradient);
  color: var(--text-inverse);
  font-weight: 800;
  display: grid;
  place-items: center;
}

.brand-name {
  color: var(--text-primary);
  font-weight: 700;
  font-size: 16px;
}

.footer-brand p {
  margin-top: 14px;
  font-size: 13px;
  line-height: 1.9;
}

.footer-col {
  display: flex;
  flex-direction: column;
  gap: 10px;

  h4 {
    color: var(--text-primary);
    font-size: 14px;
    margin-bottom: 4px;
  }

  a {
    font-size: 13px;
    color: var(--text-secondary);
    transition: color var(--duration-fast);

    &:hover {
      color: var(--text-primary);
    }

    @media (max-width: 520px) {
      display: inline-flex;
      align-items: center;
      min-height: 44px;
    }
  }
}

.footer-bar {
  border-top: 1px solid var(--border-default);
  padding: 18px 0;
  font-size: 12px;
  color: var(--text-secondary);
}
</style>
