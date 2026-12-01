<template>
  <div class="console-section-header">
    <div class="console-section-header__copy">
      <h2>{{ title }}</h2>
      <p v-if="description">{{ description }}</p>
    </div>
    <div v-if="$slots.default" class="console-section-header__actions">
      <slot />
    </div>
  </div>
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
  }
})
</script>

<style scoped lang="scss">
.console-section-header {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--space-4);
  margin-bottom: var(--space-3);
}

.console-section-header__copy {
  min-width: 0;
  display: flex;
  align-items: baseline;
  gap: var(--space-3);

  h2 {
    display: flex;
    align-items: center;
    gap: var(--space-2);
    color: var(--text-primary);
    font-size: 16px;
    font-weight: 700;
    line-height: 1.4;
    letter-spacing: 0;

    &::before {
      content: '';
      width: 3px;
      height: 15px;
      border-radius: var(--radius-full);
      background: var(--brand-500);
    }
  }

  p {
    color: var(--text-secondary);
    font-size: 12px;
  }
}

.console-section-header__actions {
  flex-shrink: 0;
}

@media (max-width: 520px) {
  .console-section-header,
  .console-section-header__copy {
    align-items: flex-start;
    flex-direction: column;
  }

  .console-section-header__copy {
    gap: var(--space-1);
  }
}
</style>
