<template>
  <div class="console-page admin-polish admin-seckill-page">
    <ConsolePageHeader title="秒杀审核与治理" description="审核商家秒杀方案并跟踪高风险活动" :icon="Timer">
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="loadActivities">刷新</el-button>
      </template>
    </ConsolePageHeader>

    <el-tabs v-model="activeTab" class="review-tabs">
      <el-tab-pane label="待审核" name="pending" />
      <el-tab-pane label="全部活动" name="all" />
    </el-tabs>

    <div class="filter-panel">
      <el-form :inline="true" :model="query" class="filter-form">
        <el-form-item label="商家">
          <el-input v-model="query.merchantId" clearable placeholder="商家ID" class="filter-control" @keyup.enter="handleSearch" />
        </el-form-item>
        <el-form-item label="菜品">
          <el-input v-model="query.dishName" clearable placeholder="菜品名称" class="filter-control" @keyup.enter="handleSearch" />
        </el-form-item>
        <el-form-item label="开始时间">
          <el-date-picker v-model="query.startFrom" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" placeholder="开始不早于" class="time-control" />
        </el-form-item>
        <el-form-item label="结束时间">
          <el-date-picker v-model="query.startTo" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" placeholder="开始不晚于" class="time-control" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleSearch">查询</el-button>
          <el-button @click="resetSearch">重置</el-button>
        </el-form-item>
      </el-form>
    </div>

    <div class="table-panel">
      <p class="table-scroll-hint">表格可左右滑动查看完整信息与操作</p>
      <AsyncState v-if="loading || loadError" :loading="loading" :error="loadError" title="秒杀活动加载失败" @retry="loadActivities" />
      <el-table v-else :data="records" border empty-text="暂无秒杀活动" header-cell-class-name="table-header-cell">
        <el-table-column label="商家 / 菜品" min-width="220">
          <template #default="{ row }">
            <div class="main-cell">
              <strong>{{ row.merchantName || `商家 ${row.merchantId || '-'}` }}</strong>
              <span>菜品：{{ row.dishName || '-' }}</span>
              <span>{{ row.title || '未命名秒杀' }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="价格与折扣" width="170" align="center">
          <template #default="{ row }">
            <div class="price-cell">
              <span>原价：￥{{ formatMoney(row.originalPrice) }}</span>
              <strong>秒杀价：￥{{ formatMoney(row.seckillPrice) }}</strong>
              <em>折扣：{{ discountText(row) }}</em>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="库存" width="150" align="center">
          <template #default="{ row }">
            <div class="stock-cell">
              <strong>{{ row.availableStock ?? 0 }}/{{ row.totalStock ?? 0 }}</strong>
              <span>成功 {{ row.successCount ?? 0 }} · 失败 {{ row.failCount ?? 0 }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="时间" min-width="220">
          <template #default="{ row }">
            <div class="time-cell">
              <span>开始：{{ formatDateTime(row.startTime) }}</span>
              <span>结束：{{ formatDateTime(row.endTime) }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="130" align="center">
          <template #default="{ row }">
            <SeckillStatusTag :status="row.status" />
          </template>
        </el-table-column>
        <el-table-column label="风险提示" min-width="210">
          <template #default="{ row }">
            <div class="risk-cell">
              <el-tag v-for="item in normalizeRiskWarnings(row.riskWarnings)" :key="item" type="warning" size="small">
                {{ item }}
              </el-tag>
              <span
                v-if="!normalizeRiskWarnings(row.riskWarnings).length && row.warmupStatus !== 'FAILED' && !getOperationalWarnings(row).length"
              >
                暂无风险
              </span>
              <span v-if="row.warmupStatus === 'FAILED'" class="danger-text">预热失败告警：{{ row.warmupError || '-' }}</span>
              <span
                v-for="warning in getOperationalWarnings(row)"
                :key="warning.key"
                :title="warning.text"
                :class="['operational-warning', `is-${warning.type}`]"
              >
                {{ warning.text }}
              </span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="230" fixed="right" align="center">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button link type="primary" @click="openDetail(row)">详情</el-button>
              <el-button link type="success" v-if="canAdminReview(row.status)" @click="openAction(row, 'approve')">通过</el-button>
              <el-button link type="danger" v-if="canAdminReview(row.status)" @click="openAction(row, 'reject')">驳回</el-button>
              <el-button link type="warning" v-if="canAdminTerminate(row.status)" @click="openAction(row, 'terminate')">终止</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrap" v-if="!loading && !loadError && total > query.size">
        <el-pagination
          v-model:current-page="query.current"
          background
          layout="prev, pager, next, total"
          :page-size="query.size"
          :total="total"
          @current-change="handlePageChange"
        />
      </div>
    </div>

    <!-- 详情抽屉（基于 AppDrawer 重构） -->
    <AppDrawer
      class="admin-polish-dialog"
      v-model="detailVisible"
      title="秒杀活动详情"
      subtitle="活动规格、库存余量与审计时间线"
      :icon="Timer"
      size="520px"
    >
      <AsyncState v-if="detailLoading || detailError" :loading="detailLoading" :error="detailError" title="秒杀详情加载失败" @retry="loadDetail" />
      <template v-else-if="detail">
        <div class="seckill-drawer-content">
          <!-- 1. 顶部活动摘要 Hero 卡片 -->
          <div class="drawer-hero-card">
            <div class="hero-top-row">
              <div class="hero-title-group">
                <h3 class="hero-dish-name">{{ detail.dishName || detail.title || '秒杀活动' }}</h3>
                <span class="hero-merchant-name">
                  <el-icon><Shop /></el-icon> {{ detail.merchantName || (detail.merchantId ? `商户 #${detail.merchantId}` : '未知商户') }}
                </span>
              </div>
              <div class="hero-tags">
                <SeckillStatusTag :status="detail.status" />
                <el-tag
                  v-if="detail.warmupStatus"
                  :type="formatWarmupStatus(detail.warmupStatus).type"
                  size="small"
                  effect="plain"
                  round
                >
                  {{ formatWarmupStatus(detail.warmupStatus).label }}
                </el-tag>
              </div>
            </div>

            <!-- 风险提示与预热告警 -->
            <div v-if="hasRiskWarnings" class="hero-alert is-warning">
              <el-icon class="alert-icon"><WarningFilled /></el-icon>
              <div class="alert-text">
                <strong>风控提示：</strong>
                <span v-for="item in normalizeRiskWarnings(detail.riskWarnings)" :key="item" class="risk-chip">
                  {{ item }}
                </span>
              </div>
            </div>

            <div v-if="warmupFailed" class="hero-alert is-danger">
              <el-icon class="alert-icon"><CircleCloseFilled /></el-icon>
              <div class="alert-text">
                <strong>预热异常：</strong>{{ detail.warmupError || '预热失败' }}（重试 {{ detail.warmupRetryCount ?? 0 }} 次）
              </div>
            </div>
          </div>

          <!-- 2. 核心指标卡片（价格、库存、时间） -->
          <div class="drawer-metrics-grid">
            <div class="metric-box price-box">
              <span class="box-label">秒杀价格体系</span>
              <div class="price-row">
                <span class="seckill-price"><small>¥</small>{{ formatMoney(detail.seckillPrice) }}</span>
                <span v-if="detail.originalPrice" class="original-price">¥{{ formatMoney(detail.originalPrice) }}</span>
              </div>
              <span v-if="detail.originalPrice && detail.seckillPrice" class="discount-pill">
                {{ discountText(detail) }}
              </span>
            </div>

            <div class="metric-box stock-box">
              <span class="box-label">库存与配额</span>
              <div class="stock-row">
                <span class="stock-avail">{{ detail.availableStock ?? detail.totalStock ?? 0 }}</span>
                <span class="stock-slash">/</span>
                <span class="stock-total">{{ detail.totalStock ?? 0 }} 份</span>
              </div>
              <el-progress
                :percentage="calcStockPercent(detail)"
                :stroke-width="5"
                :show-text="false"
                :color="Number(detail.availableStock ?? detail.totalStock) > 0 ? 'var(--brand-500)' : 'var(--gray-400)'"
                class="stock-progress"
              />
            </div>

            <div class="metric-box time-box full">
              <span class="box-label">活动排期</span>
              <div class="time-schedule">
                <div class="time-item"><span class="schedule-dot start"></span><strong>开始：</strong>{{ formatDateTime(detail.startTime) }}</div>
                <div class="time-item"><span class="schedule-dot end"></span><strong>结束：</strong>{{ formatDateTime(detail.endTime) }}</div>
              </div>
            </div>
          </div>

          <!-- 运维告警 -->
          <div
            v-if="getOperationalWarnings(detail).length"
            class="operational-alert-list"
            role="group"
            aria-label="运维告警"
          >
            <el-alert
              v-for="warning in getOperationalWarnings(detail)"
              :key="warning.key"
              :title="warning.text"
              :type="warning.type"
              show-icon
              :closable="false"
            />
          </div>

          <!-- 3. 流转审计时间线（精致中文流线） -->
          <div class="drawer-timeline-section">
            <div class="timeline-header">
              <span class="timeline-title">流转与审计轨迹</span>
              <span class="timeline-count">共 {{ audits.length }} 条记录</span>
            </div>

            <div v-if="audits.length" class="audit-flow-list">
              <div
                v-for="(item, idx) in audits"
                :key="item.id || item.createTime || idx"
                class="audit-flow-item"
                :class="`is-${getSeckillAuditType(item.action)}`"
              >
                <div class="flow-track">
                  <span class="flow-dot"></span>
                  <span v-if="idx < audits.length - 1" class="flow-line"></span>
                </div>
                <div class="flow-card">
                  <div class="flow-card-head">
                    <span class="flow-action">{{ formatSeckillAuditAction(item.action) }}</span>
                    <span class="flow-time">{{ formatDateTime(item.createTime) }}</span>
                  </div>
                  <div class="flow-card-meta">
                    <span class="flow-transition">{{ formatStatusTransition(item.fromStatus, item.toStatus) }}</span>
                    <span class="flow-role">{{ formatOperatorRole(item.operatorRole) }}</span>
                  </div>
                  <div v-if="item.reason" class="flow-reason">
                    说明：{{ item.reason }}
                  </div>
                </div>
              </div>
            </div>
            <el-empty v-else description="暂无审计记录" :image-size="64" />
          </div>

          <!-- 抽屉底部快捷审核操作 -->
          <div v-if="canAdminReview(detail.status) || canAdminTerminate(detail.status)" class="drawer-actions-footer">
            <template v-if="canAdminReview(detail.status)">
              <el-button type="success" round @click="openAction(detail, 'approve')">通过审核</el-button>
              <el-button type="danger" plain round @click="openAction(detail, 'reject')">驳回申请</el-button>
            </template>
            <template v-else-if="canAdminTerminate(detail.status)">
              <el-button type="danger" round @click="openAction(detail, 'terminate')">紧急终止活动</el-button>
            </template>
          </div>
        </div>
      </template>
      <el-empty v-else description="请选择活动" :image-size="64" />
    </AppDrawer>

    <!-- 审核/终止操作弹窗（基于 AppDialog 重构） -->
    <AppDialog
      class="admin-polish-dialog"
      v-model="actionVisible"
      :title="actionTitle"
      :subtitle="actionType === 'approve' ? '审核通过该秒杀活动的上线申请' : '请填写审核驳回或终止活动的原因说明'"
      :icon="Timer"
      width="480px"
      confirm-text="确认提交"
      :confirm-loading="actionLoading"
      :confirm-disabled="detailLoading || !!detailError || !detail?.id"
      :close-disabled="actionLoading"
      @confirm="submitAction"
      @cancel="actionVisible = false"
    >
      <AsyncState v-if="detailLoading || detailError" :loading="detailLoading" :error="detailError" title="审核详情加载失败" @retry="loadDetail" />
      <el-form v-else ref="actionFormRef" :model="actionForm" :rules="actionRules" label-width="84px">
        <el-form-item label="原因" prop="reason">
          <el-input
            v-model="actionForm.reason"
            type="textarea"
            :rows="4"
            maxlength="200"
            show-word-limit
            :placeholder="actionType === 'approve' ? '可选审核备注' : '请填写原因'"
          />
        </el-form-item>
      </el-form>
    </AppDialog>
  </div>
</template>

<script setup>
import { computed, onUnmounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import AppDialog from '@/components/common/AppDialog.vue'
import AppDrawer from '@/components/common/AppDrawer.vue'
import { CircleCloseFilled, Refresh, Shop, Timer, WarningFilled } from '@element-plus/icons-vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { useTableQuery } from '@/composables/useTableQuery'
import {
  approveSeckill,
  getAdminSeckillActivities,
  getAdminSeckillDetail,
  rejectSeckill,
  terminateSeckill
} from '@/api/seckill'
import SeckillStatusTag from '@/components/seckill/SeckillStatusTag.vue'
import {
  canAdminReview,
  canAdminTerminate,
  formatOperatorRole,
  formatSeckillAuditAction,
  formatStatusTransition,
  formatWarmupStatus,
  getSeckillAuditType
} from '@/utils/seckillStatus'

const activeTab = ref('pending')

const {
  query,
  records,
  total,
  loading,
  loadError,
  loadData: loadActivities,
  handleSearch,
  handlePageChange
} = useTableQuery(getAdminSeckillActivities, {
  filters: { status: 'PENDING_REVIEW', merchantId: null, dishName: '', startFrom: '', startTo: '' },
  errorMessage: '秒杀活动加载失败',
  onError: (message) => ElMessage.error(message)
})

const detailVisible = ref(false)
const actionVisible = ref(false)
const actionLoading = ref(false)
const actionType = ref('approve')
const actionFormRef = ref(null)
const detail = ref(null)
const detailId = ref(null)
const detailLoading = ref(false)
const detailError = ref('')
let detailRequestId = 0
const audits = ref([])
const actionForm = reactive({ reason: '' })

const requireReason = (_rule, value, callback) => {
  if (!value || !value.trim()) callback(new Error('请填写原因'))
  else callback()
}

const actionRules = computed(() => {
  if (actionType.value === 'approve') return {}
  return { reason: [{ validator: requireReason, trigger: 'blur' }] }
})

const actionTitle = computed(() => {
  if (actionType.value === 'approve') return '审核通过'
  if (actionType.value === 'reject') return '驳回秒杀活动'
  return '终止秒杀活动'
})

const warmupFailed = computed(() => detail.value && detail.value.warmupStatus === 'FAILED')

watch(activeTab, value => {
  query.status = value === 'pending' ? 'PENDING_REVIEW' : ''
  query.current = 1
  loadActivities()
})

const resetSearch = () => {
  query.merchantId = null
  query.dishName = ''
  query.startFrom = ''
  query.startTo = ''
  handleSearch()
}

const openDetail = row => {
  detailId.value = row.id
  detailVisible.value = true
  return loadDetail()
}

const openAction = (row, type) => {
  detailId.value = row.id
  actionType.value = type
  actionForm.reason = ''
  actionVisible.value = true
  return loadDetail()
}

const loadDetail = async () => {
  const requestId = ++detailRequestId
  detailLoading.value = true
  detailError.value = ''
  detail.value = null
  audits.value = []
  try {
    const res = await getAdminSeckillDetail(detailId.value)
    if (requestId !== detailRequestId) return
    if (res.code !== 200 || !res.data?.id) throw new Error(res.message || '未找到秒杀活动，请刷新列表')
    detail.value = res.data
    audits.value = res.data.audits || res.data.auditList || []
  } catch (error) {
    if (requestId === detailRequestId) detailError.value = error.message || '秒杀详情暂不可用，请重新加载'
  } finally {
    if (requestId === detailRequestId) detailLoading.value = false
  }
}
onUnmounted(() => { detailRequestId++ })

const submitAction = async () => {
  if (actionLoading.value || detailLoading.value || detailError.value || !detail.value?.id) return
  try { await actionFormRef.value?.validate() } catch { return }
  actionLoading.value = true
  try {
    if (actionType.value === 'approve') {
      await approveSeckill(detail.value.id, { version: detail.value.version, reason: actionForm.reason })
    } else if (actionType.value === 'reject') {
      await rejectSeckill(detail.value.id, { version: detail.value.version, reason: actionForm.reason })
    } else {
      await terminateSeckill(detail.value.id, { version: detail.value.version, reason: actionForm.reason })
    }
    ElMessage.success('操作成功')
    actionVisible.value = false
    detailVisible.value = false
    await loadActivities()
  } catch (error) {
    showActionError(error)
  } finally {
    actionLoading.value = false
  }
}

const showActionError = error => {
  if (error.status === 409) {
    ElMessage.warning('活动状态已变化，请刷新后重试')
  } else {
    ElMessage.error(error.message || '操作失败')
  }
}

const normalizeRiskWarnings = warnings => {
  if (Array.isArray(warnings)) return warnings.filter(Boolean)
  if (!warnings) return []
  return String(warnings).split(/[,，;；\n]/).map(item => item.trim()).filter(Boolean)
}

const sanitizeOperationalError = value => {
  if (!value) return ''
  return String(value)
    .replace(/[\u0000-\u001f\u007f-\u009f]+/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 500)
}

const getOperationalWarnings = activity => {
  if (!activity) return []

  const warnings = []
  const retryCount = Number(activity.stockReservationRetryCount || 0)
  const pendingCount = Number(activity.pendingMaterializationCount || 0)
  const failedCount = Number(activity.failedMaterializationCount || 0)
  const reservationError = sanitizeOperationalError(activity.stockReservationError)
  const latestError = sanitizeOperationalError(activity.latestMaterializationError)

  if (activity.stockReservationStatus === 'FAILED') {
    warnings.push({
      key: 'stock-reservation-failed',
      type: 'error',
      text: `库存预占失败，请检查商品库存服务并处理${reservationError ? `；原因：${reservationError}` : ''}`
    })
  }
  if (retryCount > 0) {
    warnings.push({
      key: 'stock-reservation-retry',
      type: 'warning',
      text: `库存预占已重试 ${retryCount} 次，请关注处理结果`
    })
  }
  if (pendingCount > 0) {
    warnings.push({
      key: 'materialization-pending',
      type: 'warning',
      text: `订单生成处理中：${pendingCount} 笔，请稍后刷新确认`
    })
  }
  if (failedCount > 0) {
    warnings.push({
      key: 'materialization-failed',
      type: 'error',
      text: `订单生成失败：${failedCount} 笔，请检查订单服务并处理重试`
    })
  }
  if (latestError) {
    warnings.push({
      key: 'materialization-error',
      type: 'error',
      text: `最近订单生成错误：${latestError}`
    })
  }

  return warnings
}

const formatMoney = value => Number(value || 0).toFixed(2)
const formatDateTime = value => (value ? String(value).replace('T', ' ').slice(0, 19) : '-')

const discountText = row => {
  const original = Number(row.originalPrice || 0)
  const seckill = Number(row.seckillPrice || 0)
  if (!original || !seckill) return '-'
  return `${(seckill / original * 10).toFixed(1)} 折`
}

const calcStockPercent = act => {
  if (!act?.totalStock) return 0
  const avail = Number(act.availableStock ?? act.totalStock)
  const total = Number(act.totalStock)
  if (total <= 0) return 0
  return Math.min(100, Math.max(0, Math.round((avail / total) * 100)))
}

</script>

<style scoped>
.admin-seckill-page {
  min-height: 100%;
}

.review-tabs,
.filter-panel,
.table-panel {
  min-width: 0;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--surface-raised);
}

.review-tabs {
  padding: 0 16px;
  margin-bottom: 16px;
}

.filter-panel,
.table-panel {
  padding: 16px;
  margin-bottom: 16px;
}

.filter-form {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

:deep(.table-header-cell) {
  background: var(--surface-soft) !important;
  color: var(--text-secondary);
  font-weight: 600;
}

.filter-control {
  width: 180px;
}

.time-control {
  width: 190px;
}

.main-cell,
.price-cell,
.stock-cell,
.time-cell,
.risk-cell,
.timeline-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.seckill-audit-timeline :deep(.el-timeline-item__tail) {
  border-left-color: var(--success);
}

.audit-step.is-success :deep(.el-timeline-item__node) {
  background-color: var(--success);
}

.audit-step.is-danger :deep(.el-timeline-item__node) {
  background-color: var(--danger);
}

.audit-step.is-warning :deep(.el-timeline-item__node) {
  background-color: var(--warning);
}

.audit-step.is-danger .timeline-item strong {
  color: var(--text-danger);
}

.audit-step.is-warning .timeline-item strong {
  color: var(--text-brand);
}

.main-cell strong,
.stock-cell strong {
  color: var(--gray-900);
}

.main-cell span,
.stock-cell span,
.time-cell span,
.risk-cell span,
.timeline-item span,
.timeline-item p {
  color: var(--gray-700);
  font-size: 12px;
}

.price-cell strong,
.danger-text {
  color: var(--text-danger);
}

.operational-warning {
  display: -webkit-box;
  line-height: 1.5;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 3;
  overflow: hidden;
  overflow-wrap: anywhere;
}

.operational-warning.is-warning {
  color: var(--text-brand);
}

.operational-warning.is-error {
  color: var(--text-danger);
}

.price-cell em {
  color: var(--text-brand);
  font-style: normal;
  font-size: 12px;
}

.row-actions,
.dialog-footer,
.risk-list {
  display: flex;
  align-items: center;
  gap: 10px;
}

.row-actions,
.risk-list {
  flex-wrap: wrap;
  justify-content: center;
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

/* 抽屉重构样式 */
.seckill-drawer-content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.drawer-hero-card {
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg, 12px);
  padding: 16px 18px;
  box-shadow: var(--shadow-1);
}

.hero-top-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.hero-title-group {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.hero-dish-name {
  margin: 0;
  font-size: 16px;
  font-weight: 800;
  color: var(--gray-900);
  line-height: 1.3;
}

.hero-merchant-name {
  font-size: 12.5px;
  color: var(--text-secondary);
}

.hero-tags {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.hero-alert {
  margin-top: 12px;
  padding: 8px 12px;
  border-radius: var(--radius-sm, 6px);
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12.5px;

  &.is-warning {
    background: var(--status-warning-soft);
    color: var(--text-brand);
    border: 1px solid color-mix(in srgb, var(--warning) 25%, transparent);
  }

  &.is-danger {
    background: var(--status-danger-soft);
    color: var(--text-danger);
    border: 1px solid color-mix(in srgb, var(--danger) 25%, transparent);
  }

  .alert-text {
    flex: 1;
    overflow-wrap: anywhere;
    display: flex;
    align-items: center;
    gap: 6px;
    flex-wrap: wrap;
    strong { font-weight: 700; }
  }
}

.risk-chip {
  background: color-mix(in srgb, var(--warning) 20%, transparent);
  color: var(--text-brand);
  font-size: 11.5px;
  font-weight: 600;
  padding: 1px 6px;
  border-radius: var(--radius-full, 999px);
}

.drawer-metrics-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}

.metric-box {
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md, 10px);
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 4px;

  &.full {
    grid-column: 1 / -1;
  }

  .box-label {
    font-size: 11.5px;
    color: var(--text-secondary);
  }
}

.price-row {
  display: flex;
  align-items: baseline;
  gap: 8px;

  .seckill-price {
    font-family: var(--font-display, inherit);
    font-size: 20px;
    font-weight: 800;
    color: var(--text-brand);

    small { font-size: 13px; margin-right: 1px; }
  }

  .original-price {
    font-size: 12.5px;
    color: var(--text-secondary);
    text-decoration: line-through;
  }
}

.discount-pill {
  font-size: 11px;
  font-weight: 700;
  color: var(--text-brand);
  background: var(--brand-50);
  padding: 1px 6px;
  border-radius: var(--radius-full, 999px);
  align-self: flex-start;
}

.stock-row {
  display: flex;
  align-items: baseline;
  gap: 4px;

  .stock-avail {
    font-family: var(--font-display, inherit);
    font-size: 18px;
    font-weight: 800;
    color: var(--gray-900);
  }

  .stock-slash {
    color: var(--text-secondary);
    font-size: 12px;
  }

  .stock-total {
    font-size: 12px;
    color: var(--text-secondary);
  }
}

.stock-progress {
  margin-top: 4px;
}

.time-schedule {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-top: 2px;

  .time-item {
    font-size: 12.5px;
    color: var(--gray-700);
    display: flex;
    align-items: center;
    gap: 6px;

    strong { color: var(--text-secondary); font-weight: 500; }
  }

  .schedule-dot {
    width: 6px;
    height: 6px;
    border-radius: 50%;
    &.start { background: var(--brand-500); }
    &.end { background: var(--gray-400); }
  }
}

/* 审计时间线 */
.drawer-timeline-section {
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg, 12px);
  padding: 16px 18px;
  box-shadow: var(--shadow-1);
}

.timeline-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
  padding-bottom: 10px;
  border-bottom: 1px solid var(--border-subtle);

  .timeline-title {
    font-size: 14px;
    font-weight: 700;
    color: var(--gray-900);
  }

  .timeline-count {
    font-size: 11.5px;
    color: var(--text-secondary);
  }
}

.audit-flow-list {
  display: flex;
  flex-direction: column;
  gap: 0;
}

.audit-flow-item {
  display: flex;
  gap: 12px;
  position: relative;
  padding-bottom: 14px;

  &:last-child {
    padding-bottom: 0;
    .flow-line { display: none; }
  }
}

.flow-track {
  display: flex;
  flex-direction: column;
  align-items: center;
  width: 14px;
  flex-shrink: 0;

  .flow-dot {
    width: 10px;
    height: 10px;
    border-radius: 50%;
    margin-top: 4px;
    background: var(--gray-400);
    box-shadow: 0 0 0 2px var(--surface);
  }

  .flow-line {
    flex: 1;
    width: 2px;
    background: var(--border-default);
    margin: 4px 0 -4px;
  }
}

.audit-flow-item.is-success .flow-dot {
  background: var(--success);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--success) 25%, transparent);
}

.audit-flow-item.is-warning .flow-dot {
  background: var(--warning);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--warning) 25%, transparent);
}

.audit-flow-item.is-danger .flow-dot {
  background: var(--danger);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--danger) 25%, transparent);
}

.flow-card {
  flex: 1;
  background: var(--surface-soft);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md, 8px);
  padding: 8px 12px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.flow-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;

  .flow-action {
    font-size: 13px;
    font-weight: 700;
    color: var(--gray-900);
  }

  .flow-time {
    font-size: 11.5px;
    color: var(--text-secondary);
  }
}

.flow-card-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;

  .flow-transition {
    font-size: 12px;
    color: var(--gray-700);
    font-weight: 500;
  }

  .flow-role {
    font-size: 11px;
    color: var(--text-secondary);
    background: var(--surface-strong);
    padding: 1px 6px;
    border-radius: var(--radius-sm, 4px);
  }
}

.flow-reason {
  margin-top: 2px;
  padding-top: 4px;
  border-top: 1px dashed var(--border-default);
  font-size: 11.5px;
  color: var(--text-primary);
  line-height: 1.4;
}
.audit-flow-item.is-danger .flow-reason { color: var(--text-danger); }

.drawer-actions-footer {
  margin-top: 4px;
  padding-top: 12px;
  border-top: 1px solid var(--border-subtle);
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
}

@media (max-width: 768px) {
  .admin-seckill-page {
    min-width: 0;
  }

  .dialog-footer {
    align-items: stretch;
    flex-direction: column;
  }

  .filter-control,
  .time-control,
  .filter-form :deep(.el-form-item),
  .filter-form :deep(.el-form-item__content) {
    width: 100%;
  }
}
</style>
