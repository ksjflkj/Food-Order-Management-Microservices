<template>
  <section class="aux-polish user-settings portal-container" aria-labelledby="settings-page-title">
    <header class="page-head">
      <h1 id="settings-page-title">个人设置</h1>
      <p>管理个人资料、登录密码与绑定手机。</p>
    </header>

    <div class="settings-layout">
      <aside class="settings-sidebar">
        <div class="sidebar-head">
          <span>账户设置</span>
          <small>{{ navItems.length }} 项</small>
        </div>

        <nav class="settings-nav" aria-label="个人设置导航">
          <router-link
            v-for="item in navItems"
            :key="item.path"
            :to="item.path"
            class="nav-item"
            active-class="is-active"
          >
            <span class="nav-icon" aria-hidden="true">
              <el-icon><component :is="item.icon" /></el-icon>
            </span>
            <span class="nav-copy">
              <span class="nav-title">{{ item.label }}</span>
              <span class="nav-desc">{{ item.description }}</span>
            </span>
            <el-icon class="nav-arrow" aria-hidden="true"><ArrowRight /></el-icon>
          </router-link>
        </nav>
      </aside>

      <div class="settings-content">
        <router-view v-slot="{ Component, route }">
          <transition name="settings-panel">
            <component :is="Component" :key="route.name" />
          </transition>
        </router-view>
      </div>
    </div>
  </section>
</template>

<script setup>
const navItems = [
  {
    path: '/app/settings/profile',
    label: '基本信息',
    description: '头像、昵称与邮箱',
    icon: 'User'
  },
  {
    path: '/app/settings/password',
    label: '登录密码',
    description: '更新账号登录密码',
    icon: 'Lock'
  },
  {
    path: '/app/settings/phone',
    label: '手机绑定',
    description: '管理安全验证手机',
    icon: 'Iphone'
  }
]
</script>

<style scoped lang="scss">
.user-settings {
  padding-top: 40px;
  padding-bottom: 64px;
}

.page-head {
  margin-bottom: 28px;

  h1 {
    margin: 8px 0 0;
    color: var(--text-primary);
    font-size: 28px;
    font-weight: 700;
    line-height: 1.3;
  }

  p {
    margin: 8px 0 0;
    color: var(--text-secondary);
    font-size: 14px;
    line-height: 1.6;
  }
}

.page-eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--text-brand);
  font-size: 12px;
  font-weight: 700;
}

.settings-layout {
  display: grid;
  grid-template-columns: 236px minmax(0, 1fr);
  align-items: start;
  gap: 24px;
}

.settings-sidebar {
  position: sticky;
  top: calc(var(--portal-nav-height) + 20px);
  padding: 12px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--surface);
  box-shadow: var(--shadow-1);
}

.sidebar-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 36px;
  padding: 0 10px 8px;
  color: var(--text-primary);
  font-size: 13px;
  font-weight: 700;

  small {
    color: var(--text-secondary);
    font-family: var(--font-mono);
    font-size: 11px;
    font-weight: 500;
  }
}

.settings-nav {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.nav-item {
  position: relative;
  display: grid;
  grid-template-columns: 36px minmax(0, 1fr) 16px;
  align-items: center;
  gap: 10px;
  min-height: 64px;
  padding: 8px 10px;
  border-radius: var(--radius-sm);
  color: var(--text-secondary);
  transition: color var(--duration-fast) var(--ease-out),
    background-color var(--duration-fast) var(--ease-out);

  &::before {
    content: '';
    position: absolute;
    top: 14px;
    bottom: 14px;
    left: -12px;
    width: 3px;
    border-radius: 0 var(--radius-full) var(--radius-full) 0;
    background: var(--brand-500);
    opacity: 0;
    transform: scaleY(0.5);
    transition: opacity var(--duration-fast) var(--ease-out),
      transform var(--duration-fast) var(--ease-out);
  }

  &:hover {
    color: var(--text-primary);
    background: var(--surface-hover);
  }

  &:focus-visible {
    outline: none;
    box-shadow: var(--focus-ring);
  }

  &.is-active {
    color: var(--text-primary);
    background: var(--surface-selected);

    &::before {
      opacity: 1;
      transform: scaleY(1);
    }

    .nav-icon {
      color: var(--text-brand);
      background: var(--brand-100);
    }

    .nav-title {
      font-weight: 700;
    }

    .nav-arrow {
      color: var(--text-brand);
    }
  }
}

.nav-icon {
  width: 36px;
  height: 36px;
  display: grid;
  place-items: center;
  border-radius: var(--radius-sm);
  background: var(--surface-soft);
  color: var(--text-secondary);
  font-size: 17px;
  transition: color var(--duration-fast) var(--ease-out),
    background-color var(--duration-fast) var(--ease-out);
}

.nav-copy {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.nav-title {
  color: inherit;
  font-size: 14px;
  font-weight: 600;
  line-height: 1.3;
}

.nav-desc {
  overflow: hidden;
  color: var(--text-secondary);
  font-size: 11px;
  line-height: 1.35;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.nav-arrow {
  color: var(--text-secondary);
  font-size: 14px;
}

.settings-content {
  position: relative;
  min-width: 0;
  min-height: 520px;
}

.settings-content :deep(.settings-panel) {
  overflow: hidden;
  padding: 32px 36px 36px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--surface);
  box-shadow: var(--shadow-1);
}

.settings-content :deep(.panel-head) {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 30px;
  padding-bottom: 24px;
  border-bottom: 1px solid var(--border-subtle);
}

.settings-content :deep(.panel-heading) {
  display: flex;
  align-items: flex-start;
  gap: 14px;
}

.settings-content :deep(.panel-head-icon) {
  width: 40px;
  height: 40px;
  display: grid;
  place-items: center;
  flex-shrink: 0;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--surface-soft);
  color: var(--text-secondary);
  font-size: 18px;
}

.settings-content :deep(.panel-title) {
  margin: 0;
  color: var(--text-primary);
  font-size: 18px;
  font-weight: 700;
  line-height: 1.4;
}

.settings-content :deep(.panel-desc) {
  max-width: 620px;
  margin: 5px 0 0;
  color: var(--text-secondary);
  font-size: 13px;
  line-height: 1.65;
}

.settings-content :deep(.panel-form .el-form-item) {
  margin-bottom: 22px;
}

.settings-content :deep(.panel-form .el-form-item__label) {
  height: auto;
  padding-bottom: 8px;
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: 600;
  line-height: 1.4;
}

.settings-content :deep(.panel-form .el-input__wrapper) {
  min-height: 44px;
  padding: 0 14px;
  border-radius: var(--radius-sm);
  background: var(--surface-soft);
  box-shadow: 0 0 0 1px var(--border-default) inset;
  transition: background-color var(--duration-fast) var(--ease-out),
    box-shadow var(--duration-fast) var(--ease-out);
}

.settings-content :deep(.panel-form .el-input__wrapper:hover) {
  box-shadow: 0 0 0 1px var(--border-interactive) inset;
}

.settings-content :deep(.panel-form .el-input__wrapper.is-focus) {
  background: var(--surface);
  box-shadow: 0 0 0 1px var(--brand-500) inset,
    0 0 0 3px color-mix(in srgb, var(--brand-500) 14%, transparent);
}

.settings-content :deep(.panel-form .el-input__inner) {
  color: var(--text-primary);
  font-size: 14px;
}

.settings-content :deep(.panel-form .el-input__inner::placeholder) {
  color: var(--text-secondary);
}

.settings-content :deep(.panel-form .el-input.is-disabled .el-input__wrapper) {
  background: var(--surface-strong);
  box-shadow: 0 0 0 1px var(--border-subtle) inset;
}

.settings-content :deep(.field-hint) {
  width: 100%;
  margin-top: 7px;
  color: var(--text-secondary);
  font-size: 12px;
  line-height: 1.55;
}

.settings-content :deep(.narrow-form) {
  width: 100%;
  max-width: 480px;
  margin-inline: auto;
}

.settings-content :deep(.panel-foot) {
  display: flex;
  justify-content: flex-end;
  margin-top: 8px;
  padding-top: 24px;
  border-top: 1px solid var(--border-subtle);
}

.settings-content :deep(.btn) {
  min-height: 44px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  padding: 0 24px;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  font-family: inherit;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  transition: color var(--duration-fast) var(--ease-out),
    border-color var(--duration-fast) var(--ease-out),
    background-color var(--duration-fast) var(--ease-out),
    box-shadow var(--duration-fast) var(--ease-out);
}

.settings-content :deep(.btn:focus-visible) {
  outline: none;
  box-shadow: var(--focus-ring);
}

.settings-content :deep(.btn-brand) {
  min-width: 132px;
  border-color: var(--action-primary-bg);
  background: var(--action-primary-bg);
  color: var(--action-primary-text);
}

.settings-content :deep(.btn-brand:hover:not(:disabled)) {
  border-color: var(--action-primary-bg);
  background: var(--action-primary-bg);
  box-shadow: var(--shadow-brand);
}

.settings-content :deep(.btn-ghost) {
  border-color: var(--border-default);
  background: var(--surface);
  color: var(--text-secondary);
}

.settings-content :deep(.btn-ghost:hover:not(:disabled)) {
  border-color: var(--border-interactive);
  background: var(--surface-hover);
  color: var(--text-primary);
}

.settings-content :deep(.btn:disabled) {
  cursor: not-allowed;
  opacity: 0.5;
}

.settings-content :deep(.loading-spinner) {
  width: 14px;
  height: 14px;
  display: inline-block;
  border: 2px solid color-mix(in srgb, var(--text-inverse) 35%, transparent);
  border-top-color: var(--text-inverse);
  border-radius: var(--radius-full);
  animation: settings-spin 0.8s linear infinite;
}

.settings-panel-enter-active,
.settings-panel-leave-active {
  transition: opacity 180ms var(--ease-out), transform 180ms var(--ease-out);
}

.settings-panel-leave-active {
  position: absolute;
  inset: 0 auto auto 0;
  width: 100%;
  pointer-events: none;
}

.settings-panel-enter-from,
.settings-panel-leave-to {
  opacity: 0;
  transform: translate3d(0, 6px, 0);
}

@keyframes settings-spin {
  to {
    transform: rotate(360deg);
  }
}

@media (max-width: 760px) {
  .user-settings {
    padding-top: 28px;
    padding-bottom: 48px;
  }

  .page-head {
    margin-bottom: 20px;

    h1 {
      font-size: 24px;
    }
  }

  .settings-layout {
    grid-template-columns: minmax(0, 1fr);
    gap: 16px;
  }

  .settings-sidebar {
    position: static;
    padding: 6px;
  }

  .sidebar-head {
    display: none;
  }

  .settings-nav {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 4px;
  }

  .nav-item {
    display: flex;
    min-width: 0;
    min-height: 72px;
    flex-direction: column;
    justify-content: center;
    gap: 6px;
    padding: 7px 4px;
    text-align: center;

    &::before {
      inset: auto 16px -6px;
      width: auto;
      height: 3px;
      border-radius: var(--radius-full) var(--radius-full) 0 0;
      transform: scaleX(0.5);
    }

    &.is-active::before {
      transform: scaleX(1);
    }
  }

  .nav-icon {
    width: 32px;
    height: 32px;
    font-size: 16px;
  }

  .nav-copy {
    gap: 0;
  }

  .nav-desc,
  .nav-arrow {
    display: none;
  }

  .settings-content {
    min-height: 0;
  }

  .settings-content :deep(.settings-panel) {
    padding: 24px 20px 28px;
  }

  .settings-content :deep(.panel-head) {
    margin-bottom: 24px;
    padding-bottom: 20px;
  }

  .settings-content :deep(.panel-head-icon) {
    width: 36px;
    height: 36px;
    font-size: 16px;
  }

  .settings-content :deep(.panel-title) {
    font-size: 17px;
  }

  .settings-content :deep(.panel-form .el-input__inner) {
    font-size: 16px;
  }

  .settings-content :deep(.panel-foot .btn) {
    width: 100%;
  }
}

@media (max-width: 480px) {
  .user-settings {
    padding-inline: 16px;
  }

  .page-eyebrow {
    font-size: 11px;
  }

  .page-head p {
    font-size: 13px;
  }

  .nav-title {
    font-size: 13px;
  }

  .settings-content :deep(.panel-heading) {
    gap: 12px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .nav-item,
  .nav-item::before,
  .nav-icon,
  .settings-panel-enter-active,
  .settings-panel-leave-active {
    transition: none;
  }

  .settings-content :deep(.loading-spinner) {
    animation-duration: 1.5s;
  }
}
</style>
