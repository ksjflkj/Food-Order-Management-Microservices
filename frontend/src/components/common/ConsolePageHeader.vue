<template>
  <header class="console-page-header">
    <div class="console-page-header__main">
      <div v-if="icon || $slots.icon" class="console-page-header__icon" aria-hidden="true">
        <slot name="icon">
          <el-icon :size="22"><component :is="icon" /></el-icon>
        </slot>
      </div>

      <div class="console-page-header__copy">
        <h1>{{ title }}</h1>
        <p v-if="description">{{ description }}</p>
      </div>
    </div>

    <div v-if="$slots.status || $slots.actions" class="console-page-header__aside">
      <div v-if="$slots.status" class="console-page-header__status">
        <slot name="status" />
      </div>
      <div v-if="$slots.actions" class="console-page-header__actions">
        <slot name="actions" />
      </div>
    </div>
  </header>
</template>

<script setup>
defineProps({
  title: {
    type: String,
    required: true
  },
  description: {
    type: String,
    default: ''
  },
  icon: {
    type: [String, Object, Function],
    default: null
  }
})
</script>

<style scoped lang="scss">
.console-page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-4);
  margin-bottom: var(--space-6);
}

.console-page-header__main,
.console-page-header__aside,
.console-page-header__status,
.console-page-header__actions {
  display: flex;
  align-items: center;
}

.console-page-header__main {
  min-width: 0;
  gap: var(--space-3);
}

.console-page-header__icon {
  width: 44px;
  height: 44px;
  flex: 0 0 44px;
  display: grid;
  place-items: center;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  background: var(--brand-50);
  color: var(--brand-600);
}

.console-page-header__copy {
  min-width: 0;

  h1 {
    color: var(--text-primary);
    font-size: 19px;
    font-weight: 700;
    line-height: 1.35;
    letter-spacing: 0;
  }

  p {
    margin-top: 2px;
    color: var(--text-secondary);
    font-size: 13px;
    line-height: 1.5;
  }
}

.console-page-header__aside {
  flex-shrink: 0;
  gap: var(--space-3);
}

.console-page-header__status,
.console-page-header__actions {
  gap: var(--space-2);
}

@media (max-width: 720px) {
  .console-page-header {
    align-items: flex-start;
    flex-direction: column;
  }

  .console-page-header__aside {
    width: 100%;
    justify-content: space-between;
  }
}

@media (max-width: 520px) {
  .console-page-header__aside {
    align-items: stretch;
    flex-direction: column;
  }

  .console-page-header__actions {
    width: 100%;
  }
}
</style>
