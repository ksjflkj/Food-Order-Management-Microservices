<template>
  <div class="aux-polish coupon-center portal-container">
    <div class="page-title">
      <h1>领券中心</h1>
      <p>先领券，再下单，更划算</p>
    </div>

    <nav class="sub-nav">
      <router-link
        v-for="tab in tabs"
        :key="tab.path"
        :to="tab.path"
        class="sub-nav-item"
        active-class="is-active"
      >
        {{ tab.label }}
      </router-link>
    </nav>

    <router-view />
  </div>
</template>

<script setup>
const tabs = [
  { path: '/app/coupon/available', label: '去领券' },
  { path: '/app/coupon/my', label: '我的卡包' },
  { path: '/app/coupon/activities', label: '进行中的活动' }
]
</script>

<style scoped lang="scss">
.coupon-center {
  padding-top: 32px;
  padding-bottom: 56px;
}

.page-title {
  margin-bottom: 18px;

  h1 {
    font-size: 24px;
    font-weight: 800;
    color: var(--gray-900);
  }

  p {
    margin-top: 4px;
    font-size: 13px;
    color: var(--text-secondary);
  }
}

.sub-nav {
  display: flex;
  gap: 8px;
  margin-bottom: 22px;
  overflow-x: auto;
}

.sub-nav-item {
  flex: 0 0 auto;
  padding: 8px 20px;
  border-radius: var(--radius-full);
  font-size: 14px;
  color: var(--gray-700);
  background: var(--surface-raised);
  border: 1px solid var(--border-default);
  transition: color var(--duration-fast) var(--ease-out),
    border-color var(--duration-fast) var(--ease-out),
    background-color var(--duration-fast) var(--ease-out);

  &:hover {
    color: var(--text-brand);
    border-color: var(--brand-400);
  }

  &.is-active {
    color: var(--action-primary-text);
    background: var(--action-primary-bg);
    border-color: transparent;
    font-weight: 600;
  }
}

@media (max-width: 560px) {
  .coupon-center {
    padding-top: var(--space-6);
  }

  .sub-nav {
    padding-bottom: var(--space-2);
  }
}
</style>
