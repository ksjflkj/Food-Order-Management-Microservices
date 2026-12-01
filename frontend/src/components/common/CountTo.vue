<template>
  <span ref="el">{{ display }}{{ suffix }}</span>
</template>

<script setup>
import { onMounted, onUnmounted, ref } from 'vue'

const props = defineProps({
  value: { type: Number, required: true },
  duration: { type: Number, default: 1400 },
  suffix: { type: String, default: '' }
})

const el = ref(null)
const display = ref(0)
let observer = null
let started = false
let frame = null
let destroyed = false
let motionQuery = null
function finish() {
  if (frame !== null) cancelAnimationFrame(frame)
  frame = null
  display.value = props.value
  observer?.disconnect()
}

function start() {
  if (started) return
  started = true
  if (motionQuery?.matches) { finish(); return }
  const startTime = performance.now()
  const tick = (now) => {
    if (destroyed) return
    const progress = Math.min((now - startTime) / props.duration, 1)
    // easeOutCubic
    const eased = 1 - Math.pow(1 - progress, 3)
    display.value = Math.round(props.value * eased)
    if (progress < 1) frame = requestAnimationFrame(tick)
  }
  frame = requestAnimationFrame(tick)
}

onMounted(() => {
  motionQuery = window.matchMedia?.('(prefers-reduced-motion: reduce)')
  motionQuery?.addEventListener?.('change', finish)
  if (motionQuery?.matches || typeof IntersectionObserver === 'undefined') { finish(); return }
  observer = new IntersectionObserver(
    (entries) => {
      if (entries[0].isIntersecting) {
        start()
        observer.disconnect()
      }
    },
    { threshold: 0.4 }
  )
  observer.observe(el.value)
})

onUnmounted(() => {
  destroyed = true
  observer?.disconnect()
  if (frame !== null) cancelAnimationFrame(frame)
  motionQuery?.removeEventListener?.('change', finish)
})
</script>
