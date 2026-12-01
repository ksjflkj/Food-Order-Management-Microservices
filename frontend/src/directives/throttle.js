/**
 * 自定义节流指令 v-throttle
 * 用法: <el-button v-throttle="1000" @click="handleSubmit">提交</el-button>
 * 默认延迟 1000ms，在捕获阶段拦截高频重复触发。
 */
export const throttle = {
  mounted(el, binding) {
    const delay = typeof binding.value === 'number' ? binding.value : 1000
    let lastTime = 0

    el._throttleHandler = (event) => {
      const now = Date.now()
      if (now - lastTime < delay) {
        event.preventDefault()
        event.stopImmediatePropagation()
        return false
      }
      lastTime = now
    }

    el.addEventListener('click', el._throttleHandler, true)
  },
  unmounted(el) {
    if (el._throttleHandler) {
      el.removeEventListener('click', el._throttleHandler, true)
      delete el._throttleHandler
    }
  }
}
