<template>
  <div class="aux-polish coupon-page">
    <AsyncState
      v-if="loading || loadError"
      :loading="loading"
      :error="loadError"
      title="优惠券加载失败"
      loading-text="优惠券加载中"
      @retry="loadAvailableCoupons"
    />

    <div v-else-if="availableCoupons.length" class="ticket-grid">
      <article
        v-for="coupon in availableCoupons"
        :key="coupon.id"
        class="ticket"
        :class="{ 'is-soldout': isCouponSoldOut(coupon) }"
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
                {{ formatTime(coupon.endTime) }} 到期
              </span>
            </div>
            <div class="ticket-tags">
              <span class="tag threshold-tag">满{{ coupon.minAmount }}元可用</span>
              <span class="tag stock-tag" v-if="Number(coupon.totalCount || 0) === 0">不限量</span>
              <span class="tag stock-tag is-hot" v-else-if="coupon.remainCount > 0">限量剩余 {{ coupon.remainCount }} 张</span>
              <span class="tag stock-tag is-empty" v-else>已被抢光</span>
            </div>
          </div>

          <div class="ticket-action">
            <el-button
              v-if="!coupon.received"
              type="primary"
              round
              class="receive-btn"
              :loading="receivingId === coupon.id"
              :disabled="isCouponSoldOut(coupon) || receivingId !== null"
              @click="handleReceive(coupon.id)"
            >
              {{ isCouponSoldOut(coupon) ? '已抢光' : '立即领取' }}
            </el-button>
            <el-button v-else round disabled class="received-btn">已领取</el-button>
          </div>
        </div>
      </article>
    </div>

    <el-empty v-else description="一大波优惠券正在赶来的路上..." :image-size="140" />

    <div class="pagination-wrapper" v-if="!loading && !loadError && availableTotal > 0">
      <el-pagination
          background
          v-model:current-page="availableQuery.current"
          v-model:page-size="availableQuery.size"
          :page-sizes="[10, 20, 50]"
          :total="availableTotal"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleSizeChange"
          @current-change="handlePageChange"
      />
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getAvailableCoupons, receiveCoupon } from '@/api/coupon'
import { useTableQuery } from '@/composables/useTableQuery'
import { Clock, Shop } from '@element-plus/icons-vue'
import AsyncState from '@/components/common/AsyncState.vue'

const {
  query: availableQuery,
  records: availableCoupons,
  total: availableTotal,
  loading,
  loadError,
  loadData: loadAvailableCoupons,
  handleSizeChange,
  handlePageChange
} = useTableQuery(getAvailableCoupons, {
  errorMessage: '优惠券加载失败，请稍后重试',
  // 领券后的静默刷新失败时，卡片列表还在，就别把错误面板顶上来盖住它
  onError: (message, error, { usedErrorPanel }) => {
    if (!usedErrorPanel) ElMessage.error(message)
  }
})

const receivingId = ref(null)

const handleReceive = async (id) => {
  if (receivingId.value !== null) return
  receivingId.value = id
  try {
    await receiveCoupon(id)
    ElMessage.success('领取成功')
    await loadAvailableCoupons(false)
  } catch (e) {
    ElMessage.error(e.message || '领取失败')
  } finally {
    receivingId.value = null
  }
}

const formatTime = (time) => {
  if (!time) return '-'
  return String(time).replace('T', ' ').slice(0, 10)
}

const formatCouponScope = (coupon) => {
  return coupon.merchantName || (coupon.merchantId ? `商家#${coupon.merchantId}` : '平台通用')
}

const isCouponSoldOut = (coupon) => {
  return Number(coupon.totalCount || 0) > 0 && Number(coupon.remainCount || 0) <= 0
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

/* ---- 票券造型 ---- */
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

/* 打孔缺口：用页面底色在票面上下沿各挖半圆 */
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
.stock-tag {
  color: var(--text-secondary);
  background: var(--gray-100);
}
.stock-tag.is-hot {
  color: var(--text-danger);
  background: color-mix(in srgb, var(--danger) 12%, transparent);
}
.stock-tag.is-empty {
  color: var(--text-secondary);
  background: var(--gray-100);
}

/* 操作区 */
.ticket-action {
  flex-shrink: 0;
}
.receive-btn {
  font-weight: 600;
  transition: box-shadow var(--duration-fast);
}
.receive-btn:not(.is-disabled):hover {
  box-shadow: var(--shadow-brand);
}
.received-btn {
  font-weight: 600;
}

/* 售罄：整券降饱和 */
.ticket.is-soldout {
  filter: grayscale(1);
  opacity: 0.6;
}
.ticket.is-soldout:hover {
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

  .ticket-action {
    width: 100%;
  }

  .ticket-action .el-button {
    width: 100%;
    min-height: 44px;
  }

  .pagination-wrapper {
    justify-content: flex-start;
    overflow-x: auto;
  }
}
</style>
