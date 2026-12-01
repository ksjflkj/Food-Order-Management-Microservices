<template>
  <section class="stats-bar">
    <div class="portal-container stats-inner">
      <div v-for="stat in stats" :key="stat.label" class="stat-item reveal">
        <div class="stat-value">
          <CountTo :value="stat.value" :suffix="stat.suffix" />
        </div>
        <div class="stat-label">{{ stat.label }}</div>
      </div>
    </div>
  </section>
</template>

<script setup>
import CountTo from '@/components/common/CountTo.vue'

const stats = [
  { value: 13, suffix: '', label: '微服务' },
  { value: 3, suffix: '', label: '端角色一体' },
  { value: 300, suffix: ' QPS', label: '秒杀网关限流' },
  { value: 2, suffix: '', label: 'SSE 实时通道' },
  { value: 25, suffix: '+', label: '业务接口模块' }
]
</script>

<style scoped lang="scss">
.stats-bar {
  background: var(--portal-section-primary);
  border-bottom: 1px solid var(--gray-100);
  padding: 44px 0;
}

.stats-inner {
  display: grid;
  grid-template-columns: repeat(5, 1fr);

  @media (max-width: 760px) {
    grid-template-columns: repeat(2, 1fr);
    row-gap: 28px;
  }
}

.stat-item {
  text-align: center;
  position: relative;

  & + &::before {
    content: '';
    position: absolute;
    left: 0;
    top: 50%;
    transform: translateY(-50%);
    width: 1px;
    height: 34px;
    background: var(--gray-100);

    @media (max-width: 760px) {
      display: none;
    }
  }
}

.stat-value {
  font-family: var(--font-display);
  font-size: clamp(30px, 3.2vw, 44px);
  font-weight: 700;
  letter-spacing: 0;
  font-variant-numeric: tabular-nums;
  color: var(--text-brand);
}

.stat-label {
  margin-top: 4px;
  font-size: 13px;
  color: var(--text-secondary);
  letter-spacing: 0;
}
</style>
