/**
 * 自定义图片懒加载指令 v-lazy
 * 用法: <img v-lazy="imageUrl" alt="..." />
 */
const DEFAULT_PLACEHOLDER =
  'data:image/svg+xml,%3Csvg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1 1"%3E%3C/svg%3E'

export const lazy = {
  mounted(el, binding) {
    const realSrc = binding.value

    if (!realSrc) {
      el.src = DEFAULT_PLACEHOLDER
      return
    }

    el.src = DEFAULT_PLACEHOLDER
    el.style.transition = 'opacity 0.25s ease-in-out'
    el.style.opacity = '0.3'

    if (typeof window === 'undefined' || !window.IntersectionObserver) {
      el.src = realSrc
      el.style.opacity = '1'
      return
    }

    const observer = new IntersectionObserver(
      (entries, obs) => {
        entries.forEach((entry) => {
          if (entry.isIntersecting) {
            const img = new Image()
            img.src = realSrc
            img.onload = () => {
              el.src = realSrc
              el.style.opacity = '1'
            }
            img.onerror = () => {
              el.style.opacity = '1'
            }
            obs.unobserve(el)
          }
        })
      },
      {
        rootMargin: '50px 0px'
      }
    )

    el._lazyObserver = observer
    observer.observe(el)
  },
  updated(el, binding) {
    if (binding.oldValue !== binding.value && binding.value) {
      el.src = binding.value
      el.style.opacity = '1'
    }
  },
  unmounted(el) {
    if (el._lazyObserver) {
      el._lazyObserver.disconnect()
      delete el._lazyObserver
    }
  }
}
