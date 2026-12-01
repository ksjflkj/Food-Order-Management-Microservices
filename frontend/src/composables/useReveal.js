import { onMounted, onUnmounted } from 'vue'

/**
 * 滚动入场动画：首次进入后保留内容，避免反复隐藏已读信息。
 * 用法：const rootRef = ref(null); useReveal(rootRef)
 */
export function useReveal(rootRef) {
  let observer = null

  onMounted(() => {
    const root = rootRef?.value || document
    const revealElements = [...root.querySelectorAll('.reveal')]
    const revealImmediately = () => {
      revealElements.forEach((element) => element.classList.add('is-visible'))
    }

    if (typeof IntersectionObserver === 'undefined' || window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches) {
      revealImmediately()
      return
    }

    try {
      observer = new IntersectionObserver(
        (entries) => {
          entries.forEach((entry) => {
            if (entry.isIntersecting) {
              entry.target.classList.add('is-visible')
              observer?.unobserve(entry.target)
            }
          })
        },
        { threshold: [0, 0.15] }
      )
      revealElements.forEach((element) => observer.observe(element))
    } catch {
      revealImmediately()
    }
  })

  onUnmounted(() => observer?.disconnect())
}
