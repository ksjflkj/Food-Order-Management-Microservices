<template>
  <div class="aux-polish coupon-page">
    <AsyncState
      v-if="loading || loadError"
      :loading="loading"
      :error="loadError"
      title="卡包加载失败"
      loading-text="卡包加载中"
      @retry="loadMyCoupons"
    />

    <div v-else-if="myCoupons.length" class="ticket-grid">
      <article
        v-for="coupon in myCoupons"
        :key="coupon.id"
        class="ticket"
        :class="getCouponCardClass(coupon)"
      >
        <div class="ticket-stub">
          <div class="stub-value">
            <span v-if="coupon.type === 'DISCOUNT'">{{ coupon.value / 10 }}<small>折</small></span>
            <span v-else><small>¥</small>{{ coupon.value }}</span>
          </div>
          <div class="stub-type">
            {{ coupon.type === 'DISCOUNT' ? '折扣券' : coupon.type === 'REDUCE' ? '满减券' : '代金券' }}
          </div>
        </div>

        <div class="ticket-body">
          <div class="ticket-info">
            <div class="ticket-name">{{ coupon.name }}</div>
            <div class="ticket-meta">
              <span class="meta-item">
                <el-icon><Shop /></el-icon>
                {{ formatCouponScope(coupon) }}
              </span>
              <span class="meta-item">
                <el-icon><Clock /></el-icon>
                有效期至 {{ formatTime(coupon.endTime) }}
              </span>
            </div>
            <div class="ticket-tags">
              <span class="tag threshold-tag">满{{ coupon.minAmount }}元可用</span>
            </div>
          </div>

          <div class="ticket-action">
            <span v-if="getCouponDisplayStatus(coupon) === 'AVAILABLE'" class="status-pill">
              <el-icon><CircleCheck /></el-icon>可使用
            </span>
            <div v-else-if="getCouponDisplayStatus(coupon) === 'USED'" class="stamp used-stamp">已使用</div>
            <div v-else-if="getCouponDisplayStatus(coupon) === 'NOT_STARTED'" class="stamp pending-stamp">未开始</div>
            <div v-else-if="getCouponDisplayStatus(coupon) === 'DISABLED'" class="stamp disabled-stamp">不可用</div>
            <div v-else class="stamp expired-stamp">已过期</div>
          </div>
        </div>
      </article>
    </div>

    <el-empty v-else description="你的卡包空空如也" :image-size="140">
      <el-button type="primary" plain round @click="$router.push('/app/coupon/available')">去寻找优惠券</el-button>
    </el-empty>

    <div class="pagination-wrapper" v-if="!loading && !loadError && myTotal > 0">
      <el-pagination
          background
          v-model:current-page="myQuery.current"
          v-model:page-size="myQuery.size"
          :page-sizes="[10, 20, 50]"
          :total="myTotal"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleSizeChange"
          @current-change="handlePageChange"
      />
    </div>
  </div>
</template>

<script setup>
import { getMyCoupons } from '@/api/coupon'
import { useTableQuery } from '@/composables/useTableQuery'
import { getCouponCardClass, getCouponDisplayStatus } from '@/utils/couponStatus'
import { CircleCheck, Clock, Shop } from '@element-plus/icons-vue'
import AsyncState from '@/components/common/AsyncState.vue'

const {
  query: myQuery,
  records: myCoupons,
  total: myTotal,
  loading,
  loadError,
  loadData: loadMyCoupons,
  handleSizeChange,
  handlePageChange
} = useTableQuery(getMyCoupons, {
  filters: { status: '' },
  errorMessage: '卡包加载失败，请稍后重试'
})

const formatTime = (time) => {
  if (!time) return '-'
  return String(time).replace('T', ' ').slice(0, 10)
}

const formatCouponScope = (coupon) => {
  return coupon.merchantName || (coupon.merchantId ? `商家#${coupon.merchantId}` : '平台通用')
}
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

/* ---- 票券造型（与领券页同语言） ---- */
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

/* 面额区 */
.ticket-stub {
  flex: 0 0 var(--stub-w);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  background: var(--action-primary-bg);
  color: var(--action-primary-text);
  padding: 12px 8px;
}
.stub-value {
  display: flex;
  align-items: baseline;
  font-family: var(--font-display);
  font-variant-numeric: tabular-nums;
  font-size: 34px;
  font-weight: 700;
  line-height: 1;
  letter-spacing: 0;
}
.stub-value small {
  font-size: 15px;
  font-weight: 600;
  margin: 0 2px;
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
}
.meta-item .el-icon {
  font-size: 13px;
  color: var(--text-secondary);
}
.ticket-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.tag {
  font-size: 12px;
  line-height: 1;
  padding: 4px 8px;
  border-radius: var(--radius-full);
}
.threshold-tag {
  color: var(--text-brand);
  background: var(--brand-50);
  border: 1px solid var(--brand-100);
}

/* 状态区 */
.ticket-action {
  flex-shrink: 0;
  display: flex;
  align-items: center;
}
.status-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 13px;
  font-weight: 600;
  line-height: 1;
  padding: 8px 14px;
  border-radius: var(--radius-full);
  color: var(--text-brand);
  background: var(--brand-100);
}
.status-pill .el-icon {
  font-size: 14px;
}

/* 印章：失效态用旋转圆章表达 */
.stamp {
  width: 62px;
  height: 62px;
  border-radius: var(--radius-full);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  font-weight: 700;
  transform: rotate(-18deg);
  border: 4px double currentColor;
  opacity: 0.85;
}
.used-stamp,
.disabled-stamp {
  color: var(--text-secondary);
}
.expired-stamp {
  color: var(--text-danger);
}
.pending-stamp {
  color: var(--text-brand);
}

/* 已使用 / 已过期 / 未开始 / 不可用：整券降饱和 */
.ticket.USED,
.ticket.EXPIRED,
.ticket.NOT_STARTED,
.ticket.DISABLED {
  filter: grayscale(1);
  opacity: 0.6;
}
.ticket.USED:hover,
.ticket.EXPIRED:hover,
.ticket.NOT_STARTED:hover,
.ticket.DISABLED:hover {
  transform: none;
  box-shadow: var(--shadow-1);
}

.pagination-wrapper {
  display: flex;
  justify-content: flex-end;
  margin-top: 24px;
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

  .pagination-wrapper {
    justify-content: flex-start;
    overflow-x: auto;
  }
}
</style>
