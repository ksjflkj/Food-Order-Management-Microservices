<template>
  <section id="tech" class="tech">
    <div class="portal-container">
      <div class="section-head reveal">
        <h2>用主流技术，做扎实工程</h2>
      </div>

      <div class="tech-groups reveal">
        <div v-for="group in groups" :key="group.title" class="tech-group">
          <h3>{{ group.title }}</h3>
          <div class="badges">
            <span v-for="item in group.items" :key="item" class="badge">{{ item }}</span>
          </div>
        </div>
      </div>

      <div class="highlight-strip reveal">
        <div v-for="h in highlights" :key="h.title" class="highlight-item">
          <span class="hl-icon">
            <el-icon :size="18"><component :is="h.icon" /></el-icon>
          </span>
          <div>
            <div class="hl-title">{{ h.title }}</div>
            <div class="hl-desc">{{ h.desc }}</div>
          </div>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup>
const groups = [
  {
    title: '后端',
    items: ['Java 21', 'Spring Boot 4', 'Spring Cloud 2025', 'Spring Cloud Gateway', 'Nacos 3.2', 'OpenFeign', 'MyBatis-Plus', 'Spring Security + JWT', 'Spring AI (DeepSeek)']
  },
  {
    title: '前端',
    items: ['Vue 3', 'Vite', 'Pinia', 'Vue Router', 'Element Plus', 'ECharts', 'Axios', 'SCSS']
  },
  {
    title: '基础设施',
    items: ['MySQL 8.4 LTS', 'Redis 7.2', 'RocketMQ 5', 'Prometheus 3', 'Nginx', 'Docker Compose', 'Maven Wrapper']
  }
]

const highlights = [
  { icon: 'Key', title: '网关统一鉴权', desc: 'JWT 校验后剥离 token，透传 X-User-Id / X-Role 可信头，支持 token 版本号踢下线' },
  { icon: 'Lightning', title: '秒杀高并发链路', desc: '网关限流 + Redis 预扣库存 + 异步落库，专项压测交付' },
  { icon: 'Connection', title: '双路 SSE', desc: '通知长连接心跳保活 + AI 回复流式打字机，Redis 发布订阅跨实例广播' },
  { icon: 'User', title: '游客模式', desc: '未登录自动签发 GUEST Token，先逛后登录，转化路径不中断' }
]
</script>

<style scoped lang="scss">
.tech {
  padding: 96px 0;
  background: var(--portal-section-tech);
}

.section-head {
  text-align: center;
  margin-bottom: 48px;

  h2 {
    font-size: clamp(26px, 3vw, 36px);
    font-weight: 800;
    color: var(--gray-900);
    margin-top: 14px;
  }
}

.section-head h2 {
  margin-top: 16px;
}

.tech-groups {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 20px;

  @media (max-width: 860px) {
    grid-template-columns: 1fr;
  }
}

.tech-group {
  background: var(--gray-50);
  border: 1px solid var(--gray-100);
  border-radius: var(--radius-lg);
  padding: 24px;

  h3 {
    font-size: 15px;
    font-weight: 700;
    color: var(--gray-900);
    margin-bottom: 14px;
  }
}

.badges {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.badge {
  font-size: 12.5px;
  font-family: var(--font-mono);
  color: var(--gray-700);
  background: var(--surface);
  border: 1px solid var(--gray-200);
  border-radius: var(--radius-full);
  padding: 5px 13px;
  transition: color var(--duration-fast), border-color var(--duration-fast),
    background-color var(--duration-fast);

  &:hover {
    border-color: var(--brand-400);
    color: var(--text-brand);
  }
}

.highlight-strip {
  margin-top: 48px;
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;

  @media (max-width: 1000px) {
    grid-template-columns: repeat(2, 1fr);
  }

  @media (max-width: 560px) {
    grid-template-columns: 1fr;
  }
}

.highlight-item {
  display: flex;
  gap: 12px;
  align-items: flex-start;
  background: linear-gradient(150deg, var(--brand-50), var(--surface));
  border: 1px solid var(--brand-100);
  border-radius: var(--radius-md);
  padding: 18px;
}

.hl-icon {
  flex-shrink: 0;
  width: 36px;
  height: 36px;
  border-radius: var(--radius-sm);
  display: grid;
  place-items: center;
  background: var(--decorative-icon-bg);
  color: var(--decorative-icon-color);
  border: 1px solid var(--decorative-icon-border);
  box-shadow: var(--decorative-icon-shadow);
  box-sizing: border-box;
}

.hl-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--gray-900);
}

.hl-desc {
  margin-top: 4px;
  font-size: 12.5px;
  line-height: 1.7;
  color: var(--text-secondary);
}
</style>
