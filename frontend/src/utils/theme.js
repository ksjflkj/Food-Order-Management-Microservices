import { ref } from 'vue'

const STORAGE_KEY = 'foodorder-theme'

function resolveInitial() {
  const saved = localStorage.getItem(STORAGE_KEY)
  if (saved === 'dark' || saved === 'light') return saved
  return window.matchMedia?.('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

/** 全局响应式主题状态，任意组件可直接引用 */
export const isDark = ref(false)

function apply(theme) {
  isDark.value = theme === 'dark'
  document.documentElement.classList.toggle('dark', isDark.value)
  const pageColor = getComputedStyle(document.documentElement).getPropertyValue('--bg-page').trim()
  if (pageColor) document.querySelector('meta[name="theme-color"]')?.setAttribute('content', pageColor)
}

export function initTheme() {
  apply(resolveInitial())
}

export function toggleTheme() {
  const next = isDark.value ? 'light' : 'dark'
  localStorage.setItem(STORAGE_KEY, next)
  apply(next)
}
