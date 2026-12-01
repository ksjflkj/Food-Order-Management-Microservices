<template>
  <section v-if="items.length" class="assistant-results" aria-label="查询结果">
    <article v-for="item in visibleItems" :key="item.key" class="assistant-result">
      <img
        v-if="item.image && !failedImages.has(item.key)"
        class="assistant-result-image"
        :src="item.image"
        :alt="item.title"
        width="48"
        height="48"
        loading="lazy"
        @error="markImageFailed(item.key)"
      />
      <span v-else class="assistant-result-image assistant-result-placeholder" aria-hidden="true">
        <el-icon><Shop v-if="item.kind === 'MERCHANT'" /><Food v-else /></el-icon>
      </span>

      <span class="assistant-result-main">
        <strong class="assistant-result-title">{{ item.title }}</strong>
        <span class="assistant-result-meta">
          <template v-if="item.kind === 'MERCHANT'">
            <span v-if="item.rating != null" class="assistant-result-rating">
              <el-icon aria-hidden="true"><StarFilled /></el-icon>
              {{ formatRating(item.rating) }}
            </span>
            <span v-if="item.isOpen != null">{{ item.isOpen === 1 ? '营业中' : '休息中' }}</span>
          </template>
          <template v-else>
            <span v-if="item.price != null" class="assistant-result-price">{{ formatMoney(item.price) }}</span>
            <span v-if="item.stock != null">库存 {{ item.stock }}</span>
            <span v-if="item.specCount > 0">{{ item.specCount }} 组规格</span>
          </template>
        </span>
      </span>

      <button
        v-if="item.path"
        class="assistant-result-link"
        type="button"
        :title="`查看${item.title}`"
        :aria-label="`查看${item.title}`"
        @click="$emit('navigate', item.path)"
      >
        <el-icon><ArrowRight /></el-icon>
      </button>
    </article>

    <button
      v-if="hasDishOverflow"
      class="assistant-results-toggle"
      type="button"
      :aria-expanded="dishesExpanded"
      @click="dishesExpanded = !dishesExpanded"
    >
      <span>{{ dishesExpanded ? '收起菜品' : `展开其余 ${hiddenDishCount} 道菜品` }}</span>
      <el-icon aria-hidden="true">
        <ArrowUp v-if="dishesExpanded" />
        <ArrowDown v-else />
      </el-icon>
    </button>

    <button
      v-if="hasOrderOverflow"
      class="assistant-results-toggle"
      type="button"
      :aria-expanded="ordersExpanded"
      @click="ordersExpanded = !ordersExpanded"
    >
      <span>{{ ordersExpanded ? '收起订单' : `展开其余 ${hiddenOrderCount} 条订单` }}</span>
      <el-icon aria-hidden="true">
        <ArrowUp v-if="ordersExpanded" />
        <ArrowDown v-else />
      </el-icon>
    </button>
  </section>
</template>

<script setup>
import { computed, ref } from 'vue'
import { ArrowDown, ArrowRight, ArrowUp, Food, Shop, StarFilled } from '@element-plus/icons-vue'
import { isSafeAssistantNavigation } from '@/utils/chatContext'

const props = defineProps({
  toolResults: {
    type: Array,
    default: () => [],
  },
  references: {
    type: Array,
    default: () => [],
  },
  role: {
    type: String,
    default: 'USER',
  },
})

defineEmits(['navigate'])

const failedImages = ref(new Set())
const dishesExpanded = ref(false)
const ordersExpanded = ref(false)
const COLLAPSED_DISH_LIMIT = 3
const COLLAPSED_ORDER_LIMIT = 3
const catalogResultKinds = {
  MERCHANT: 'MERCHANT',
  DISH: 'DISH',
}

const items = computed(() => {
  const referenceMap = new Map(
    props.references.map(reference => [`${reference.type}:${String(reference.id)}`, reference])
  )
  const resultMap = new Map()

  for (const result of props.toolResults) {
    if (!result?.data) continue
    const kind = catalogResultKinds[result.kind]
    if (!kind) continue
    const records = Array.isArray(result.data) ? result.data : [result.data]
    for (const record of records) {
      const item = toResultItem(kind, record, referenceMap)
      if (item) resultMap.set(item.key, item)
    }
  }

  for (const reference of props.references) {
    const key = `${reference.type}:${String(reference.id)}`
    if (!resultMap.has(key)) {
      const path = safeAssistantPath(reference.path)
      if (path) {
        resultMap.set(key, {
          key,
          kind: reference.type,
          title: reference.label || '查看详情',
          path,
        })
      }
    }
  }

  return [...resultMap.values()]
})

const dishCount = computed(() => items.value.filter(item => item.kind === 'DISH').length)
const hasDishOverflow = computed(() => dishCount.value > COLLAPSED_DISH_LIMIT)
const hiddenDishCount = computed(() => Math.max(dishCount.value - COLLAPSED_DISH_LIMIT, 0))

const orderCount = computed(() => items.value.filter(item => item.kind === 'ORDER').length)
const hasOrderOverflow = computed(() => orderCount.value > COLLAPSED_ORDER_LIMIT)
const hiddenOrderCount = computed(() => Math.max(orderCount.value - COLLAPSED_ORDER_LIMIT, 0))
const visibleItems = computed(() => {
  let visibleDishCount = 0
  const filteredDishes = items.value.filter(item => {
    if (dishesExpanded.value || !hasDishOverflow.value) return true
    if (item.kind !== 'DISH') return true
    visibleDishCount += 1
    return visibleDishCount <= COLLAPSED_DISH_LIMIT
  })

  if (ordersExpanded.value || !hasOrderOverflow.value) return filteredDishes

  let visibleOrderCount = 0
  return filteredDishes.filter(item => {
    if (item.kind !== 'ORDER') return true
    visibleOrderCount += 1
    return visibleOrderCount <= COLLAPSED_ORDER_LIMIT
  })
})

function toResultItem(kind, record, referenceMap) {
  if (!record?.id) return null
  const key = `${kind}:${String(record.id)}`
  const reference = referenceMap.get(key)
  const fallbackPath = kind === 'MERCHANT'
    ? `/app/merchant/${record.id}`
    : record.merchantId ? `/app/merchant/${record.merchantId}` : null

  return {
    key,
    kind,
    title: (kind === 'MERCHANT' ? record.shopName : record.name) || '未命名结果',
    image: safeImageUrl(kind === 'MERCHANT' ? record.shopLogo : record.image),
    path: safeAssistantPath(reference?.path || fallbackPath),
    rating: record.rating,
    isOpen: record.isOpen,
    price: record.price,
    stock: record.stock,
    specCount: Array.isArray(record.specGroups) ? record.specGroups.length : 0,
  }
}

function safeAssistantPath(path) {
  return isSafeAssistantNavigation(path, props.role) ? path : null
}

function safeImageUrl(url) {
  return /^(https?:\/\/|\/static\/)/i.test(url || '') ? url : null
}

function markImageFailed(key) {
  failedImages.value = new Set([...failedImages.value, key])
}

function formatRating(value) {
  const rating = Number(value)
  return Number.isFinite(rating) ? rating.toFixed(1) : value
}

function formatMoney(value) {
  const amount = Number(value)
  return Number.isFinite(amount) ? `¥${amount.toFixed(2)}` : `¥${value}`
}
</script>

<style scoped>
.assistant-results {
  display: grid;
  width: 100%;
  gap: 8px;
}

.assistant-result {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  background: var(--surface, #ffffff);
  border: 1px solid var(--border-default, #e5e6eb);
  border-radius: var(--radius-md, 10px);
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.02);
  transition: all var(--duration-fast, 0.15s) ease;

  &:hover {
    border-color: var(--border-strong, #c9cdd4);
    transform: translateY(-1px);
    box-shadow: 0 4px 12px rgba(0, 0, 0, 0.05);

    .assistant-result-link {
      background: var(--brand-50, #fff8f2);
      color: var(--brand-600, #ff6a00);
      transform: translateX(1px);
    }
  }
}

.assistant-result-image {
  width: 46px;
  height: 46px;
  flex: 0 0 46px;
  border-radius: 8px;
  object-fit: cover;
  background: var(--gray-100, #f2f3f5);
}

.assistant-result-placeholder {
  display: grid;
  place-items: center;
  color: var(--brand-500, #ff6a00);
  background: var(--brand-50, #fff8f2);
  font-size: 20px;
}

.assistant-result-main {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  gap: 4px;
}

.assistant-result-title {
  color: var(--gray-900, #1d2129);
  font-size: 13.5px;
  font-weight: 700;
  line-height: 1.3;
  overflow-wrap: anywhere;
}

.assistant-result-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
  color: var(--gray-500, #86909c);
  font-size: 12px;
  line-height: 1.4;
}

.assistant-result-rating {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: var(--gray-800, #272e3b);
  font-weight: 600;
}

.assistant-result-rating .el-icon {
  color: var(--rating-color, #ff7d00);
}

.assistant-result-price {
  color: var(--brand-600, #ff6a00);
  font-variant-numeric: tabular-nums;
  font-weight: 800;
  font-size: 13px;
}

.assistant-result-link {
  display: grid;
  width: 28px;
  height: 28px;
  flex: 0 0 28px;
  place-items: center;
  padding: 0;
  color: var(--gray-400, #a9b0bb);
  background: var(--gray-100, #f2f3f5);
  border: none;
  border-radius: var(--radius-full, 999px);
  cursor: pointer;
  transition: all var(--duration-fast, 0.15s) ease;
}

.assistant-result-link:focus-visible {
  outline: none;
  box-shadow: var(--focus-ring);
}

.assistant-results-toggle {
  display: flex;
  width: 100%;
  min-height: 44px;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 0 12px;
  color: var(--brand-600, #ff6a00);
  background: var(--surface, #ffffff);
  border: 1px solid var(--border-default, #e5e6eb);
  border-radius: var(--radius-md, 8px);
  cursor: pointer;
  font: inherit;
  font-size: 12px;
  font-weight: 600;
  transition: all var(--duration-fast, 0.15s) ease;
}

.assistant-results-toggle:hover {
  background: var(--brand-50, #fff8f2);
  border-color: var(--brand-100, #ffebd8);
}

.assistant-results-toggle:focus-visible {
  outline: none;
  box-shadow: var(--focus-ring);
}

@media (max-width: 480px) {
  .assistant-result {
    align-items: center;
  }
}
</style>
