<template>
  <section v-if="cards.length" class="copilot-results" aria-label="运营分析结果">
    <article v-for="card in cards" :key="card.key" class="copilot-result">
      <header class="copilot-header">
        <span class="copilot-heading">
          <el-icon aria-hidden="true"><TrendCharts /></el-icon>
          <strong>{{ card.title }}</strong>
        </span>
        <time v-if="card.queriedAt" :datetime="card.queriedAt">{{ formatTime(card.queriedAt) }}</time>
      </header>

      <p v-if="card.sources.length" class="copilot-sources">
        数据来源：{{ card.sources.join('、') }}
      </p>

      <div
        v-if="card.partialFailures.length"
        class="copilot-partial-failures"
        role="status"
        aria-live="polite"
      >
        <span class="copilot-partial-heading">
          <el-icon aria-hidden="true"><WarningFilled /></el-icon>
          <strong>部分数据暂不可用</strong>
        </span>
        <ul>
          <li v-for="failure in card.partialFailures" :key="`${card.key}:failure:${failure.module}`">
            <strong>{{ failure.label }}</strong>
            <span>{{ failure.message }}</span>
          </li>
        </ul>
      </div>

      <div v-if="card.metrics.length" class="copilot-metrics">
        <span
          v-for="metric in card.metrics"
          :key="metric.label"
          class="copilot-metric"
          :class="`is-${safeTone(metric.tone)}`"
        >
          <small>{{ metric.label }}</small>
          <strong>{{ metric.value }}</strong>
        </span>
      </div>

      <p v-if="!card.items.length && card.emptyMessage" class="copilot-empty">
        {{ card.emptyMessage }}
      </p>

      <ul v-if="card.items.length" :id="itemListId(card)" class="copilot-items">
        <li v-for="item in visibleItems(card)" :key="`${card.key}:${item.id}`">
          <span class="copilot-item-main">
            <span class="copilot-item-title">
              <strong>{{ item.title }}</strong>
              <small v-if="item.badge">{{ item.badge }}</small>
            </span>
            <span v-if="item.description" class="copilot-item-description">{{ item.description }}</span>
          </span>
          <button
            v-if="item.path"
            class="copilot-icon-button"
            type="button"
            :title="`打开${item.title}`"
            :aria-label="`打开${item.title}`"
            @click="$emit('navigate', item.path)"
          >
            <el-icon><ArrowRight /></el-icon>
          </button>
        </li>
      </ul>

      <button
        v-if="hasItemOverflow(card)"
        class="copilot-items-toggle"
        type="button"
        :aria-controls="itemListId(card)"
        :aria-expanded="isCardExpanded(card)"
        @click="toggleCard(card.key)"
      >
        <span>{{ isCardExpanded(card) ? '收起明细' : `展开其余 ${hiddenItemCount(card)} 条明细` }}</span>
        <el-icon aria-hidden="true">
          <ArrowUp v-if="isCardExpanded(card)" />
          <ArrowDown v-else />
        </el-icon>
      </button>

      <div v-if="card.drafts.length" class="copilot-drafts">
        <section v-for="draft in card.drafts" :key="`${card.key}:draft:${draft.id}`" class="copilot-draft">
          <div class="copilot-draft-header">
            <strong>{{ draft.label }}</strong>
            <button type="button" @click="copyDraft(draft.content)">
              <el-icon><DocumentCopy /></el-icon>
              复制草稿
            </button>
          </div>
          <p>{{ draft.content }}</p>
        </section>
      </div>

      <p v-if="card.boundaryNotice" class="copilot-boundary">
        <el-icon aria-hidden="true"><InfoFilled /></el-icon>
        <span>{{ card.boundaryNotice }}</span>
      </p>

      <button
        v-if="card.navigation"
        class="copilot-navigation"
        type="button"
        @click="$emit('navigate', card.navigation.path)"
      >
        <span>{{ card.navigation.label }}</span>
        <el-icon><ArrowRight /></el-icon>
      </button>
    </article>
  </section>
</template>

<script setup>
import { computed, ref } from 'vue'
import {
  ArrowDown,
  ArrowRight,
  ArrowUp,
  DocumentCopy,
  InfoFilled,
  TrendCharts,
  WarningFilled,
} from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { isSafeAssistantNavigation } from '@/utils/chatContext'

const props = defineProps({
  toolResults: {
    type: Array,
    default: () => [],
  },
  role: {
    type: String,
    required: true,
  },
})

defineEmits(['navigate'])

const COLLAPSED_ITEM_LIMIT = 3
const expandedCardKeys = ref(new Set())
const cards = computed(() => props.toolResults
  .filter(result => result?.kind === 'COPILOT' && result.data)
  .map((result, index) => normalizeCard(result.data, index))
  .filter(Boolean))

function normalizeCard(data, index) {
  const kind = String(data.kind || 'copilot')
  const navigation = data.navigation && isSafeAssistantNavigation(data.navigation.path, props.role)
    ? data.navigation
    : null
  const items = Array.isArray(data.items)
    ? data.items
        .filter(item => item?.title)
        .map(item => ({
          ...item,
          path: isSafeAssistantNavigation(item.path, props.role) ? item.path : null,
        }))
    : []
  const partialFailures = Array.isArray(data.partialFailures)
    ? data.partialFailures
        .filter(failure => failure?.label)
        .map((failure, failureIndex) => ({
          module: String(failure.module || failureIndex),
          label: String(failure.label),
          message: String(failure.message || '该模块暂时不可用，请稍后重试'),
        }))
    : []
  return {
    key: `${kind}:${index}`,
    kind,
    title: String(data.title || '运营分析'),
    queriedAt: data.queriedAt || null,
    sources: Array.isArray(data.sources) ? data.sources.filter(Boolean).map(String) : [],
    metrics: Array.isArray(data.metrics) ? data.metrics.filter(metric => metric?.label) : [],
    items,
    drafts: Array.isArray(data.drafts)
      ? data.drafts.filter(draft => draft?.content && draft?.label)
      : [],
    partialFailures,
    emptyMessage: emptyMessage(kind, partialFailures.length > 0),
    navigation,
    boundaryNotice: data.boundaryNotice || '',
  }
}

function emptyMessage(kind, hasPartialFailures) {
  if (kind === 'get_admin_work_queue') {
    return hasPartialFailures
      ? '已返回的可用模块中没有待办；暂不可用模块的状态未知。'
      : '当前查询范围内没有待办。'
  }
  if (kind === 'get_admin_refund_queue') return '当前筛选范围内没有退款记录。'
  if (kind === 'get_admin_settlement_health') return '当前查询范围内没有近期资金记录。'
  return ''
}

function isCardExpanded(card) {
  return expandedCardKeys.value.has(card.key)
}

function hasItemOverflow(card) {
  return card.items.length > COLLAPSED_ITEM_LIMIT
}

function hiddenItemCount(card) {
  return Math.max(card.items.length - COLLAPSED_ITEM_LIMIT, 0)
}

function visibleItems(card) {
  return isCardExpanded(card) ? card.items : card.items.slice(0, COLLAPSED_ITEM_LIMIT)
}

function itemListId(card) {
  return `copilot-items-${card.key.replace(/[^a-zA-Z0-9_-]/g, '-')}`
}

function toggleCard(key) {
  const next = new Set(expandedCardKeys.value)
  next.has(key) ? next.delete(key) : next.add(key)
  expandedCardKeys.value = next
}

function safeTone(tone) {
  return ['info', 'success', 'warning', 'danger'].includes(tone) ? tone : 'info'
}

function formatTime(value) {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return String(value)
  return date.toLocaleString('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  })
}

async function copyDraft(content) {
  try {
    await navigator.clipboard.writeText(content)
    ElMessage.success('草稿已复制')
  } catch {
    const textarea = document.createElement('textarea')
    textarea.value = content
    textarea.style.position = 'fixed'
    textarea.style.opacity = '0'
    document.body.appendChild(textarea)
    textarea.select()
    const copied = document.execCommand('copy')
    textarea.remove()
    copied ? ElMessage.success('草稿已复制') : ElMessage.error('复制失败，请重试')
  }
}
</script>

<style scoped>
.copilot-results {
  display: grid;
  width: 100%;
  gap: 10px;
}

.copilot-result {
  display: grid;
  gap: 10px;
  padding: 12px;
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: 8px;
}

.copilot-header,
.copilot-heading,
.copilot-partial-heading,
.copilot-draft-header,
.copilot-navigation,
.copilot-items-toggle,
.copilot-boundary,
.copilot-item-title {
  display: flex;
  align-items: center;
}

.copilot-header {
  justify-content: space-between;
  gap: 8px;
}

.copilot-heading {
  min-width: 0;
  gap: 6px;
  color: var(--text-primary);
  font-size: 14px;
}

.copilot-heading .el-icon {
  flex: 0 0 auto;
  color: var(--brand-600);
}

.copilot-header time,
.copilot-sources {
  color: var(--text-tertiary);
  font-size: 11px;
  line-height: 1.5;
}

.copilot-sources {
  margin: 0;
  overflow-wrap: anywhere;
}

.copilot-partial-failures {
  display: grid;
  gap: 6px;
  padding: 10px;
  color: var(--text-secondary);
  background: var(--status-warning-soft);
  border: 1px solid color-mix(in srgb, var(--warning) 28%, var(--border-default));
  border-radius: var(--radius-md, 8px);
  font-size: 12px;
  line-height: 1.5;
}

.copilot-partial-heading {
  gap: 6px;
  color: var(--text-primary);
}

.copilot-partial-heading .el-icon {
  flex: 0 0 auto;
  color: var(--warning);
}

.copilot-partial-failures ul {
  display: grid;
  gap: 4px;
  margin: 0;
  padding-left: 20px;
}

.copilot-partial-failures li {
  overflow-wrap: anywhere;
}

.copilot-partial-failures li strong::after {
  content: '：';
}

.copilot-metrics {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 6px;
}

.copilot-metric {
  display: grid;
  align-content: center;
  gap: 2px;
  padding: 8px 10px;
  background: var(--gray-50, #f7f8fa);
  border: 1px solid var(--border-subtle, #f2f3f5);
  border-radius: var(--radius-md, 8px);
}

.copilot-metric small {
  color: var(--text-tertiary);
  font-size: 11px;
}

.copilot-metric strong {
  color: var(--text-primary);
  font-size: 14px;
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}

.copilot-metric.is-success {
  background: var(--status-success-soft);
  border-color: color-mix(in srgb, var(--success) 20%, var(--border-default));
  strong { color: var(--success); }
}
.copilot-metric.is-warning {
  background: var(--status-warning-soft);
  border-color: color-mix(in srgb, var(--warning) 20%, var(--border-default));
  strong { color: var(--warning); }
}
.copilot-metric.is-danger {
  background: var(--status-danger-soft);
  border-color: color-mix(in srgb, var(--danger) 20%, var(--border-default));
  strong { color: var(--danger); }
}
.copilot-metric.is-info {
  background: var(--status-info-soft);
  border-color: color-mix(in srgb, var(--info) 20%, var(--border-default));
  strong { color: var(--info); }
}

.copilot-empty {
  margin: 0;
  padding: 12px;
  color: var(--text-secondary);
  background: var(--surface-strong);
  border: 1px dashed var(--border-default);
  border-radius: var(--radius-md, 8px);
  font-size: 12px;
  line-height: 1.5;
  text-align: center;
}

.copilot-items {
  display: grid;
  gap: 0;
  margin: 0;
  padding: 0;
  list-style: none;
  border-top: 1px solid var(--border-default);
}

.copilot-items li {
  display: flex;
  min-height: 48px;
  align-items: center;
  gap: 8px;
  padding: 8px 0;
  border-bottom: 1px solid var(--border-subtle, #f2f3f5);
}

.copilot-item-main {
  display: grid;
  min-width: 0;
  flex: 1;
  gap: 3px;
}

.copilot-item-title {
  flex-wrap: wrap;
  gap: 5px;
  color: var(--text-primary);
  font-size: 12px;
}

.copilot-item-title small {
  padding: 2px 5px;
  color: var(--text-secondary);
  background: var(--surface-strong);
  border-radius: 4px;
  font-size: 10px;
}

.copilot-item-description {
  color: var(--text-tertiary);
  font-size: 11px;
  line-height: 1.5;
  overflow-wrap: anywhere;
}

.copilot-icon-button {
  display: grid;
  width: 44px;
  height: 44px;
  flex: 0 0 44px;
  place-items: center;
  padding: 0;
  color: var(--gray-400, #86909c);
  background: var(--gray-100, #f2f3f5);
  border: 0;
  border-radius: var(--radius-full, 999px);
  cursor: pointer;
  transition: color var(--duration-fast, 0.15s) ease,
    background-color var(--duration-fast, 0.15s) ease;
}

.copilot-icon-button:hover {
  background: var(--brand-50, #fff8f2);
  color: var(--brand-600, #ff6a00);
}

.copilot-items-toggle {
  justify-content: center;
  width: 100%;
  min-height: 44px;
  gap: 6px;
  padding: 0 12px;
  color: var(--brand-600, #ff6a00);
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md, 8px);
  cursor: pointer;
  font: inherit;
  font-size: 12px;
  font-weight: 600;
  transition: color var(--duration-fast, 0.15s) ease,
    background-color var(--duration-fast, 0.15s) ease,
    border-color var(--duration-fast, 0.15s) ease;
}

.copilot-items-toggle:hover {
  background: var(--brand-50, #fff8f2);
  border-color: var(--brand-100, #ffebd8);
}

.copilot-drafts {
  display: grid;
  gap: 8px;
}

.copilot-draft {
  display: grid;
  gap: 6px;
  padding-top: 8px;
  border-top: 1px solid var(--border-subtle, #f2f3f5);
}

.copilot-draft-header {
  justify-content: space-between;
  gap: 8px;
  color: var(--text-primary);
  font-size: 12px;
}

.copilot-draft-header button,
.copilot-navigation {
  cursor: pointer;
  border-radius: var(--radius-sm, 6px);
}

.copilot-draft-header button {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 5px;
  min-height: 44px;
  padding: 0 10px;
  color: var(--brand-600, #ff6a00);
  background: var(--brand-50, #fff8f2);
  border: 1px solid color-mix(in srgb, var(--brand-500) 25%, transparent);
  font-size: 12px;
  font-weight: 500;
  transition: background-color var(--duration-fast, 0.15s) ease;

  &:hover {
    background: var(--brand-100, #ffebd8);
  }
}

.copilot-draft p {
  margin: 0;
  color: var(--text-secondary);
  font-size: 12px;
  line-height: 1.65;
  overflow-wrap: anywhere;
}

.copilot-boundary {
  align-items: flex-start;
  gap: 6px;
  margin: 0;
  color: var(--text-tertiary);
  font-size: 11px;
  line-height: 1.55;
}

.copilot-boundary .el-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  color: var(--warning);
}

.copilot-navigation {
  justify-content: space-between;
  width: 100%;
  min-height: 44px;
  padding: 0 12px;
  color: var(--text-primary);
  background: var(--surface-strong);
  border: 1px solid var(--border-default);
  font-size: 12px;
  font-weight: 600;
}

.copilot-navigation:hover {
  color: var(--brand-600);
  border-color: var(--brand-100);
}

.copilot-icon-button:focus-visible,
.copilot-items-toggle:focus-visible,
.copilot-draft-header button:focus-visible,
.copilot-navigation:focus-visible {
  outline: none;
  box-shadow: var(--focus-ring);
}

@media (max-width: 420px) {
  .copilot-header {
    align-items: flex-start;
    flex-direction: column;
  }

  .copilot-draft-header {
    align-items: flex-start;
    flex-direction: column;
  }

  .copilot-metrics {
    grid-template-columns: 1fr;
  }

  .copilot-draft-header button {
    width: 100%;
    justify-content: center;
  }
}

@media (prefers-reduced-motion: reduce) {
  .copilot-icon-button,
  .copilot-items-toggle,
  .copilot-draft-header button {
    transition: none;
  }
}
</style>
