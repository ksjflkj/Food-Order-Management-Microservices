<template>
  <div class="aux-polish coupon-page">
    <AsyncState
      v-if="loading || loadError"
      :loading="loading"
      :error="loadError"
      title="活动加载失败"
      loading-text="活动加载中"
      @retry="loadActiveActivities"
    />

    <div v-else-if="activeActivities.length" class="ticket-grid">
      <article v-for="act in activeActivities" :key="act.id" class="ticket activity-ticket">
        <div class="ticket-stub">
          <el-icon class="stub-icon"><Present /></el-icon>
          <div class="stub-type">满减活动</div>
        </div>

        <div class="ticket-body">
          <div class="ticket-info">
            <div class="ticket-name">{{ act.name }}</div>
            <div class="ticket-tags">
              <span class="tag rule-tag">
                <el-icon><PriceTag /></el-icon>
                {{ act.description }}
              </span>
            </div>
            <div class="ticket-meta">
              <span class="meta-item">
                <el-icon><Shop /></el-icon>
                {{ act.merchantName || '平台活动' }}
              </span>
              <span class="meta-item">
                <el-icon><Clock /></el-icon>
                {{ formatTime(act.startTime) }} - {{ formatTime(act.endTime) }}
              </span>
            </div>
          </div>

          <div class="ticket-action">
            <span class="live-badge"><span class="live-dot"></span>火热进行中</span>
          </div>
        </div>
      </article>
    </div>

    <el-empty v-else description="暂无进行中的活动" :image-size="140" />
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { getActiveActivities } from '@/api/coupon'
import { Clock, Present, PriceTag, Shop } from '@element-plus/icons-vue'
import AsyncState from '@/components/common/AsyncState.vue'

const activeActivities = ref([])
const loading = ref(true)
const loadError = ref('')

const loadActiveActivities = async () => {
  loading.value = true
  loadError.value = ''
  try {
    const res = await getActiveActivities()
    activeActivities.value = res.data || []
  } catch (e) {
    loadError.value = e.message || '活动加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

const formatTime = (time) => {
  if (!time) return '-'
  return String(time).replace('T', ' ').slice(0, 10)
}

onMounted(() => {
  loadActiveActivities()
})
</script>

<style scoped>
.coupon-page {
  animation: fadeIn 0.4s var(--ease-out);
}

.ticket-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(380px, 1fr));
  gap: 16px;
}

/* ---- 票券造型（与优惠券同语言，warning 色系点缀） ---- */
.ticket {
  --stub-w: 112px;
  position: relative;
  display: flex;
  min-height: 128px;
  background: var(--surface-raised);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-1);
  overflow: hidden;
  transition: transform var(--duration-base) var(--ease-out),
              box-shadow var(--duration-base) var(--ease-out);
}
.ticket:hover {
  transform: translateY(-2px);
  box-shadow: var(--shadow-2);
}

/* 打孔缺口 */
.ticket::before,
.ticket::after {
  content: '';
  position: absolute;
  left: var(--stub-w);
  width: 14px;
  height: 14px;
  border-radius: var(--radius-full);
  background: var(--bg-page);
  transform: translateX(-50%);
  z-index: 2;
}
.ticket::before { top: -7px; }
.ticket::after { bottom: -7px; }

/* 面额区：活动票使用稳定的 warning 色 */
.ticket-stub {
  flex: 0 0 var(--stub-w);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  background: var(--action-primary-bg);
  color: var(--action-primary-text);
  padding: 12px 8px;
}
.stub-icon {
  font-size: 32px;
}
.stub-type {
  font-size: 12px;
  line-height: 1;
  padding: 4px 10px;
  border-radius: var(--radius-full);
  background: transparent;
}

/* 信息区 */
.ticket-body {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 16px 18px;
  border-left: 1px dashed var(--gray-200);
}
.ticket-info {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.ticket-name {
  font-size: 16px;
  font-weight: 700;
  color: var(--gray-900);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.ticket-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.tag {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  line-height: 1;
  padding: 4px 8px;
  border-radius: var(--radius-full);
}
.rule-tag {
  color: var(--text-brand);
  background: color-mix(in srgb, var(--warning) 12%, transparent);
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.rule-tag .el-icon {
  font-size: 13px;
}
.ticket-meta {
  display: flex;
  flex-wrap: wrap;
  column-gap: 14px;
  row-gap: 4px;
}
.meta-item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--text-secondary);
  font-variant-numeric: tabular-nums;
}
.meta-item .el-icon {
  font-size: 13px;
  color: var(--text-secondary);
}

/* 状态区：进行中徽标 */
.ticket-action {
  flex-shrink: 0;
  display: flex;
  align-items: center;
}
.live-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 600;
  line-height: 1;
  padding: 8px 14px;
  border-radius: var(--radius-full);
  color: var(--text-brand);
  background: color-mix(in srgb, var(--warning) 12%, transparent);
}
.live-dot {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-full);
  background: var(--warning);
}

@keyframes fadeIn {
  from { opacity: 0; transform: translateY(10px); }
  to { opacity: 1; transform: translateY(0); }
}

@media (max-width: 480px) {
  .ticket-grid {
    grid-template-columns: 1fr;
  }
  .ticket-body {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
