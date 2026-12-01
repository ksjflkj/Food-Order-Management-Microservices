<template>
  <header class="landing-nav" :class="{ scrolled, 'is-hidden': hidden }">
    <div class="portal-container nav-inner">
      <a class="brand" href="#top">
        <span class="brand-logo">饿</span>
        <span class="brand-name">小饿点餐</span>
        <span class="brand-tag">FoodOrder</span>
      </a>

      <nav class="anchor-links">
        <a href="#product">产品体验</a>
        <a href="#arch">微服务架构</a>
        <a href="#tech">技术栈</a>
      </nav>

      <div class="nav-actions">
        <button
          class="theme-btn"
          type="button"
          :title="isDark ? '切换浅色' : '切换深色'"
          :aria-label="isDark ? '切换浅色' : '切换深色'"
          @click="toggleTheme"
        >
          <el-icon :size="17">
            <Sunny v-if="isDark" />
            <Moon v-else />
          </el-icon>
        </button>
        <router-link to="/merchant/home" class="ghost-btn">商家入口</router-link>
        <router-link to="/admin/home" class="ghost-btn">管理入口</router-link>
        <router-link to="/app/home" class="primary-btn">进入点餐</router-link>
      </div>
    </div>
  </header>
</template>

<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { isDark, toggleTheme } from '@/utils/theme'

const scrolled = ref(false)
const hidden = ref(false)
let lastScrollY = 0
let scrollFrame = 0

const updateScrollState = () => {
  const currentScrollY = Math.max(window.scrollY, 0)
  const delta = currentScrollY - lastScrollY

  scrolled.value = currentScrollY > 24

  if (currentScrollY <= 24) {
    hidden.value = false
    lastScrollY = currentScrollY
  } else if (delta > 8) {
    hidden.value = true
    lastScrollY = currentScrollY
  } else if (delta < -8) {
    hidden.value = false
    lastScrollY = currentScrollY
  }

  scrollFrame = 0
}

const onScroll = () => {
  if (!scrollFrame) {
    scrollFrame = window.requestAnimationFrame(updateScrollState)
  }
}

onMounted(() => {
  lastScrollY = Math.max(window.scrollY, 0)
  window.addEventListener('scroll', onScroll, { passive: true })
  updateScrollState()
})
onUnmounted(() => {
  window.removeEventListener('scroll', onScroll)
  if (scrollFrame) window.cancelAnimationFrame(scrollFrame)
})
</script>

<style scoped lang="scss">
.landing-nav {
  --nav-copy: #fff;
  --nav-muted: rgba(255, 255, 255, 0.78);
  --nav-subtle: rgba(255, 255, 255, 0.48);
  --nav-control-border: rgba(255, 255, 255, 0.24);
  --nav-control-border-hover: rgba(255, 255, 255, 0.6);
  --nav-control-hover-bg: rgba(255, 255, 255, 0.08);

  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  z-index: var(--z-sticky);
  height: var(--portal-nav-height);
  color: var(--nav-copy);
  will-change: transform;
  transition: transform var(--duration-base) var(--ease-out),
    opacity var(--duration-fast) var(--ease-out),
    background-color var(--duration-base), border-color var(--duration-base),
    box-shadow var(--duration-base);

  &.is-hidden {
    opacity: 0;
    pointer-events: none;
    transform: translateY(calc(-100% - 1px));
  }

  &.scrolled {
    --nav-copy: var(--text-primary);
    --nav-muted: var(--text-primary);
    --nav-subtle: var(--text-secondary);
    --nav-control-border: var(--border-strong);
    --nav-control-border-hover: var(--border-interactive);
    --nav-control-hover-bg: var(--surface-hover);

    background: var(--surface);
    border-bottom: 1px solid var(--border-default);
    box-shadow: var(--shadow-1);
  }
}

@supports ((-webkit-backdrop-filter: blur(1px)) or (backdrop-filter: blur(1px))) {
  .landing-nav.scrolled {
    background: var(--nav-glass);
    -webkit-backdrop-filter: saturate(160%) blur(18px);
    backdrop-filter: saturate(160%) blur(18px);
  }
}

.nav-inner {
  height: 100%;
  display: flex;
  align-items: center;
  gap: 32px;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
  color: var(--nav-copy);
}

.brand-logo {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  background: var(--brand-gradient);
  color: var(--text-inverse);
  font-weight: 800;
  font-size: 18px;
  display: grid;
  place-items: center;
  box-shadow: var(--shadow-brand);
}

.brand-name {
  font-size: 18px;
  font-weight: 700;
  white-space: nowrap;
}

.brand-tag {
  font-size: 12px;
  color: var(--nav-subtle);
  font-family: var(--font-mono);
  margin-top: 3px;
}

.anchor-links {
  flex: 1;
  display: flex;
  gap: 28px;

  a {
    font-size: 14px;
    color: var(--nav-muted);
    transition: color var(--duration-fast);

    &:hover {
      color: var(--nav-copy);
    }
  }

  @media (max-width: 900px) {
    display: none;
  }
}

.nav-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-left: auto;
}

.theme-btn {
  width: 44px;
  height: 44px;
  border-radius: var(--radius-full);
  border: 1px solid var(--nav-control-border);
  background: transparent;
  color: var(--nav-muted);
  display: grid;
  place-items: center;
  cursor: pointer;
  transition: color var(--duration-fast), border-color var(--duration-fast),
    background-color var(--duration-fast);

  &:hover {
    border-color: var(--nav-control-border-hover);
    background: var(--nav-control-hover-bg);
    color: var(--nav-copy);
  }
}

.ghost-btn {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding: 7px 16px;
  border-radius: var(--radius-full);
  font-size: 13px;
  color: var(--nav-muted);
  border: 1px solid var(--nav-control-border);
  background: transparent;
  transition: color var(--duration-fast), border-color var(--duration-fast),
    background-color var(--duration-fast);

  &:hover {
    border-color: var(--nav-control-border-hover);
    background: var(--nav-control-hover-bg);
    color: var(--nav-copy);
  }

  @media (max-width: 680px) {
    display: none;
  }
}

.primary-btn {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding: 8px 20px;
  border-radius: var(--radius-full);
  font-size: 14px;
  font-weight: 600;
  color: var(--text-inverse);
  background: var(--brand-gradient);
  box-shadow: var(--shadow-brand);
  transition: transform var(--duration-fast);
  white-space: nowrap;

  &:hover {
    transform: translateY(-1px);
  }
}

@media (max-width: 520px) {
  .nav-inner {
    gap: 12px;
  }

  .brand {
    gap: 8px;
  }

  .brand-tag {
    display: none;
  }

  .primary-btn {
    padding: 8px 14px;
  }
}
</style>
