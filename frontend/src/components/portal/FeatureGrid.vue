<template>
  <section id="features" class="features">
    <div class="portal-container">
      <div class="section-head reveal">
        <span class="eyebrow">Features</span>
        <h2>一个平台，服务三种角色</h2>
        <p>用户点餐、商家经营、平台运营，全部业务能力由 13 个微服务支撑</p>
      </div>

      <div class="feature-grid">
        <div
          v-for="(f, i) in features"
          :key="f.title"
          class="feature-card reveal"
          :style="{ animationDelay: `${(i % 4) * 0.08}s` }"
        >
          <div
            class="feature-icon"
            :style="{ '--feature-icon-bg': f.bg, '--feature-icon-color': f.color }"
          >
            <el-icon :size="24"><component :is="f.icon" /></el-icon>
          </div>
          <h3>{{ f.title }}</h3>
          <p>{{ f.desc }}</p>
          <span class="feature-service">{{ f.service }}</span>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup>
const features = [
  {
    icon: 'Food',
    title: '在线点餐',
    desc: '浏览商家与菜品、SKU 规格选择、购物车、下单支付、订单实时追踪',
    service: 'product / order / payment',
    bg: 'var(--brand-100)',
    color: 'var(--brand-600)'
  },
  {
    icon: 'Timer',
    title: '限时秒杀',
    desc: '高并发抢购链路，网关 300 QPS 限流 + Redis 预扣库存，商家创建、平台审核',
    service: 'seckill / gateway',
    bg: '#f3ecff',
    color: '#7a3cff'
  },
  {
    icon: 'Ticket',
    title: '营销体系',
    desc: '优惠券领取核销、满减活动、积分签到与兑换，平台与商家双端投放',
    service: 'marketing',
    bg: '#ffecf0',
    color: '#f5426b'
  },
  {
    icon: 'Wallet',
    title: '钱包与结算',
    desc: '用户钱包充值消费流水，商家营收结算与提现审核，资金链路闭环',
    service: 'wallet / payment',
    bg: '#e6f7ee',
    color: '#00994d'
  },
  {
    icon: 'Shop',
    title: '商家工作台',
    desc: '菜品与分类管理、订单接拒单、评价回复、ECharts 经营数据统计',
    service: 'merchant / product',
    bg: '#e9f1ff',
    color: '#165dff'
  },
  {
    icon: 'Monitor',
    title: '平台运营',
    desc: '用户与商家管理、入驻与秒杀审核、订单仲裁、全局营销与内容治理',
    service: 'auth-user / review',
    bg: '#eef1f6',
    color: '#4e5969'
  },
  {
    icon: 'Service',
    title: 'AI 智能客服',
    desc: '接入大模型的"小饿"助手，SSE 流式输出，三端角色感知与业务上下文注入',
    service: 'ai-chat',
    bg: '#e5f8fb',
    color: '#0aa5bf'
  },
  {
    icon: 'BellFilled',
    title: '实时通知',
    desc: 'SSE 长连接推送订单与系统消息，Redis 发布订阅跨实例广播，断线自动降级轮询',
    service: 'notification',
    bg: '#fff3e0',
    color: '#e88400'
  }
]
</script>

<style scoped lang="scss">
.features {
  padding: 96px 0;
  background: var(--gray-50);
}

.section-head {
  text-align: center;
  margin-bottom: 56px;

  h2 {
    font-size: clamp(26px, 3vw, 36px);
    font-weight: 800;
    color: var(--gray-900);
    margin-top: 16px;
  }

  p {
    margin-top: 10px;
    color: var(--gray-500);
    font-size: 15px;
  }
}

.feature-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 20px;

  @media (max-width: 1000px) {
    grid-template-columns: repeat(2, 1fr);
  }

  @media (max-width: 560px) {
    grid-template-columns: 1fr;
  }
}

.feature-card {
  background: var(--surface);
  border-radius: var(--radius-lg);
  padding: 26px 22px;
  border: 1px solid var(--gray-100);
  transition: transform var(--duration-base) var(--ease-out),
    box-shadow var(--duration-base) var(--ease-out);

  &:hover {
    transform: translateY(-6px);
    box-shadow: var(--shadow-3);
  }

  h3 {
    margin-top: 16px;
    font-size: 17px;
    font-weight: 700;
    color: var(--gray-900);
  }

  p {
    margin-top: 8px;
    font-size: 13px;
    line-height: 1.8;
    color: var(--gray-500);
    min-height: 70px;
  }
}

.feature-icon {
  width: 48px;
  height: 48px;
  border-radius: var(--radius-md);
  display: grid;
  place-items: center;
  background: var(--feature-icon-bg);
  color: var(--feature-icon-color);
  border: 1px solid transparent;
  box-sizing: border-box;
}

html.dark .features .feature-icon {
  background: var(--decorative-icon-bg);
  color: var(--decorative-icon-color);
  border-color: var(--decorative-icon-border);
  box-shadow: var(--decorative-icon-shadow);
}

.feature-service {
  display: inline-block;
  margin-top: 10px;
  font-size: 11px;
  font-family: var(--font-mono);
  color: var(--gray-400);
  background: var(--gray-50);
  border: 1px solid var(--gray-100);
  border-radius: var(--radius-full);
  padding: 3px 10px;
}
</style>
