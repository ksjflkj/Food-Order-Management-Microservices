<template>
  <section class="withdrawal-overview" aria-label="提现付款阶段统计">
    <el-alert v-if="!overview" title="付款阶段统计暂不可用，请刷新回查。" type="warning" :closable="false" />
    <template v-else>
      <p>逐单归属提现占用 ¥{{ money(overview.attributedHoldAmount) }} · 查询时间 {{ time(overview.queriedAt) }}（上海时间）</p>
      <div class="queue-grid">
        <div v-for="queue in visibleQueues" :key="queue.value" class="queue-item">
          <strong>{{ queue.label }}</strong>
          <span v-if="overview.queues?.[queue.value]">{{ overview.queues[queue.value].count }} 笔 · ¥{{ money(overview.queues[queue.value].amount) }}</span>
          <span v-else>暂不可用</span>
        </div>
      </div>
      <p class="hint">审核通过后仍等待实际付款；证据、异常和付款队列可能重叠，不能相加。历史已付款核账单独列示。</p>
    </template>
  </section>
</template>

<script setup>
import { withdrawalQueues } from '@/utils/withdrawalProtocol'
defineProps({ overview: { type: Object, default: null } })
const visibleQueues = withdrawalQueues.filter(q => !['ALL', 'HISTORY', 'HISTORY_NOT_PAID', 'HISTORY_DISCREPANCY'].includes(q.value))
const money = value => Number(value || 0).toFixed(2)
const time = value => value ? new Date(value).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false }) : '-'
</script>

<style scoped>
.withdrawal-overview { margin: 16px 0; }
.queue-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 12px; }
.queue-item { display: flex; flex-direction: column; gap: 8px; padding: 14px; border: 1px solid var(--border-default); border-radius: var(--radius-md); background: var(--surface-raised); }
.hint { color: var(--text-secondary); font-size: 13px; }
</style>
