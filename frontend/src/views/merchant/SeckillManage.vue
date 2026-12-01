<template>
  <div class="console-page merchant-polish merchant-seckill-page">
    <ConsolePageHeader title="秒杀管理" description="创建活动并跟踪审核、预热和上线状态" :icon="Timer">
      <template #actions>
        <div class="header-actions">
          <el-button :icon="Refresh" :loading="loading" @click="loadActivities">刷新</el-button>
          <el-button type="primary" :icon="Plus" :disabled="!query.merchantId" @click="openCreate">新建秒杀</el-button>
        </div>
      </template>
    </ConsolePageHeader>

    <AsyncState v-if="shopsLoading || shopsError" :loading="shopsLoading" :error="shopsError" title="秒杀店铺加载失败" @retry="loadInitial" />
    <el-empty v-else-if="!shops.length && !loading" description="暂无可管理店铺">
      <p class="empty-help">店铺审核通过后，可在这里配置秒杀活动。</p>
    </el-empty>

    <template v-else>
      <div class="summary-grid">
        <div class="summary-card">
          <span>草稿</span>
          <strong>{{ summary.draft }}</strong>
        </div>
        <div class="summary-card">
          <span>待审核</span>
          <strong>{{ summary.pending }}</strong>
        </div>
        <div class="summary-card">
          <span>运行中</span>
          <strong>{{ summary.running }}</strong>
        </div>
        <div class="summary-card danger">
          <span>异常</span>
          <strong>{{ summary.exception }}</strong>
        </div>
      </div>

      <div class="filter-panel">
        <el-form :inline="true" :model="query" class="filter-form">
          <el-form-item label="店铺">
            <el-select v-model="query.merchantId" placeholder="选择店铺" class="filter-control" @change="handleMerchantChange">
              <el-option v-for="shop in shops" :key="shop.id" :label="getShopName(shop)" :value="shop.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="状态">
            <el-select v-model="query.status" placeholder="全部状态" clearable class="filter-control" @change="handleSearch">
              <el-option v-for="item in statusOptions" :key="item.value" :label="item.label" :value="item.value" />
            </el-select>
          </el-form-item>
          <el-form-item label="菜品">
            <el-input v-model="query.dishName" placeholder="菜品名称" clearable class="filter-control" @keyup.enter="handleSearch" />
          </el-form-item>
          <el-form-item label="开始时间">
            <el-date-picker v-model="query.startFrom" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" placeholder="开始不早于" class="time-control" />
          </el-form-item>
          <el-form-item label="结束时间">
            <el-date-picker v-model="query.startTo" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" placeholder="开始不晚于" class="time-control" />
          </el-form-item>
          <el-form-item>
            <el-button @click="handleSearch">查询</el-button>
            <el-button @click="resetSearch">重置</el-button>
          </el-form-item>
        </el-form>
      </div>

      <div class="table-panel">
        <p class="table-scroll-hint">表格可左右滑动查看完整信息与操作</p>
        <AsyncState v-if="loadError" :error="loadError" title="秒杀活动暂不可用" @retry="loadActivities" />
        <el-table v-else :data="records" v-loading="loading" border empty-text="暂无秒杀活动">
          <el-table-column label="菜品" min-width="210">
            <template #default="{ row }">
              <div class="dish-cell">
                <strong>{{ row.dishName || '-' }}</strong>
                <span>{{ row.title || '未命名秒杀' }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="价格" width="150" align="center">
            <template #default="{ row }">
              <div class="price-cell">
                <span>原价 ￥{{ formatMoney(row.originalPrice) }}</span>
                <strong>秒杀 ￥{{ formatMoney(row.seckillPrice) }}</strong>
                <em>{{ discountText(row) }}</em>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="库存" width="140" align="center">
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
                <span>开始时间：{{ formatDateTime(row.startTime) }}</span>
                <span>结束时间：{{ formatDateTime(row.endTime) }}</span>
                <strong v-if="row.status === 'RUNNING'">剩余 {{ remainingText(row) }}</strong>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="130" align="center">
            <template #default="{ row }">
              <SeckillStatusTag :status="row.status" />
            </template>
          </el-table-column>
          <el-table-column label="审核/运维" min-width="280">
            <template #default="{ row }">
              <div class="audit-cell">
                <span v-if="row.reviewReason">审核原因：{{ row.reviewReason }}</span>
                <span>预热状态：{{ row.warmupStatus || '-' }}</span>
                <span v-if="row.warmupError" class="danger-text">预热失败：{{ row.warmupError }}</span>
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
          <el-table-column label="操作" width="260" fixed="right" align="center">
            <template #default="{ row }">
              <div class="row-actions">
                <el-button link type="primary" @click="openDetail(row)">详情</el-button>
                <el-button link type="primary" :disabled="!canMerchantEdit(row.status)" @click="openEdit(row)">编辑</el-button>
                <el-button
                  link
                  type="success"
                  :loading="isRowActionLoading(row.id, 'submit')"
                  :disabled="!canMerchantSubmit(row.status) || rowActionId !== null"
                  @click="handleSubmitReview(row)"
                >提交</el-button>
                <el-button
                  link
                  type="warning"
                  :loading="isRowActionLoading(row.id, 'withdraw')"
                  :disabled="!canMerchantWithdraw(row.status) || rowActionId !== null"
                  @click="handleWithdraw(row)"
                >撤回</el-button>
                <el-button
                  link
                  type="danger"
                  :loading="isRowActionLoading(row.id, 'cancel')"
                  :disabled="!canMerchantCancel(row.status) || rowActionId !== null"
                  @click="handleCancel(row)"
                >取消</el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>

        <div class="pagination-wrap" v-if="total > query.size">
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
    </template>

    <!-- 秒杀活动编辑/新增弹窗（基于 AppDialog 重构） -->
    <AppDialog class="merchant-polish-dialog"
      v-model="formVisible"
      :title="form.id ? '编辑秒杀活动' : '新建秒杀活动'"
      :subtitle="form.id ? '调整活动价格、库存与排期' : '录入秒杀菜品、设定抢购价格与库存'"
      :icon="Timer"
      width="660px"
      confirm-text="保存"
      :confirm-loading="saving"
      :confirm-disabled="!formEditable"
      @confirm="saveActivity"
      @cancel="formVisible = false"
    >
      <el-alert
        v-if="formReviewReason"
        title="审核原因"
        :description="formReviewReason"
        type="warning"
        show-icon
        :closable="false"
        class="review-alert"
      />
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px" class="seckill-form">
        <el-form-item label="店铺" prop="merchantId">
          <el-select v-model="form.merchantId" class="full-width" :disabled="!canMerchantEdit(formStatus)" @change="handleFormMerchantChange">
            <el-option v-for="shop in shops" :key="shop.id" :label="getShopName(shop)" :value="shop.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="标题" prop="title">
          <el-input v-model="form.title" maxlength="60" show-word-limit :disabled="!canMerchantEdit(formStatus)" placeholder="例如：周末龙虾限时秒杀" />
        </el-form-item>
        <el-form-item label="菜品" prop="dishId">
          <el-select v-model="form.dishId" class="full-width" filterable :disabled="!canMerchantEdit(formStatus)" placeholder="选择已上架菜品">
            <el-option v-for="dish in dishes" :key="dish.id" :label="getDishName(dish)" :value="dish.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="秒杀价" prop="seckillPrice">
          <el-input-number v-model="form.seckillPrice" :min="0" :precision="2" :step="1" :disabled="!canMerchantEdit(formStatus)" class="full-width" />
        </el-form-item>
        <el-form-item label="库存" prop="totalStock">
          <el-input-number v-model="form.totalStock" :min="1" :precision="0" :step="1" :disabled="!canMerchantEdit(formStatus)" class="full-width" />
        </el-form-item>
        <el-form-item label="开始时间" prop="startTime">
          <el-date-picker v-model="form.startTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" class="full-width" :disabled="!canMerchantEdit(formStatus)" />
        </el-form-item>
        <el-form-item label="结束时间" prop="endTime">
          <el-date-picker v-model="form.endTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" class="full-width" :disabled="!canMerchantEdit(formStatus)" />
        </el-form-item>
      </el-form>
    </AppDialog>

    <!-- 审计时间线抽屉（基于 AppDrawer 重构） -->
    <AppDrawer class="merchant-polish-dialog"
      v-model="detailVisible"
      title="秒杀活动详情"
      subtitle="活动配置、库存状态与流转审计轨迹"
      :icon="Timer"
      size="500px"
    >
      <div v-if="detail" class="seckill-drawer-content">
        <!-- 1. 顶部活动摘要 Hero 卡片 -->
        <div class="drawer-hero-card">
          <div class="hero-top-row">
            <div class="hero-title-group">
              <h3 class="hero-dish-name">{{ detail.dishName || detail.title || '秒杀活动' }}</h3>
              <span v-if="detail.title && detail.title !== detail.dishName" class="hero-sub-title">
                {{ detail.title }}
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

          <!-- 驳回/审核原因提醒 -->
          <div v-if="detail.reviewReason" class="hero-alert is-warning">
            <span class="alert-icon">⚠️</span>
            <div class="alert-text"><strong>审核说明：</strong>{{ detail.reviewReason }}</div>
          </div>

          <!-- 预热失败提醒 -->
          <div v-if="detail.warmupError" class="hero-alert is-danger">
            <span class="alert-icon">❌</span>
            <div class="alert-text"><strong>预热异常：</strong>{{ detail.warmupError }}</div>
          </div>
        </div>

        <!-- 2. 核心指标卡片（价格、库存、时间） -->
        <div class="drawer-metrics-grid">
          <div class="metric-box price-box">
            <span class="box-label">秒杀特惠</span>
            <div class="price-row">
              <span class="seckill-price"><small>¥</small>{{ formatMoney(detail.seckillPrice) }}</span>
              <span v-if="detail.originalPrice" class="original-price">¥{{ formatMoney(detail.originalPrice) }}</span>
            </div>
            <span v-if="detail.originalPrice && detail.seckillPrice" class="discount-pill">
              {{ discountText(detail) }}
            </span>
          </div>

          <div class="metric-box stock-box">
            <span class="box-label">库存分配</span>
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
      </div>
      <el-empty v-else description="暂无活动详情" :image-size="64" />
    </AppDrawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppDialog from '@/components/common/AppDialog.vue'
import AppDrawer from '@/components/common/AppDrawer.vue'
import { Plus, Refresh, Timer } from '@element-plus/icons-vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { useTableQuery } from '@/composables/useTableQuery'
import { getMyMerchants } from '@/api/merchant'
import { getDishPage } from '@/api/dish'
import {
  cancelMerchantSeckill,
  createMerchantSeckill,
  getMerchantSeckillActivities,
  getMerchantSeckillDetail,
  submitMerchantSeckill,
  updateMerchantSeckill,
  withdrawMerchantSeckill
} from '@/api/seckill'
import SeckillStatusTag from '@/components/seckill/SeckillStatusTag.vue'
import {
  canMerchantCancel,
  canMerchantEdit,
  canMerchantSubmit,
  canMerchantWithdraw,
  formatOperatorRole,
  formatSeckillAuditAction,
  formatStatusTransition,
  formatWarmupStatus,
  getCountdown,
  getSeckillAuditType
} from '@/utils/seckillStatus'

const {
  query,
  records,
  total,
  loading,
  loadError,
  loadData: loadActivities,
  handleSearch,
  handlePageChange
} = useTableQuery(getMerchantSeckillActivities, {
  filters: { merchantId: null, status: '', dishName: '', startFrom: '', startTo: '' },
  // 首屏要先拉店铺列表拿到 merchantId，再由下面的 onMounted 统一发起
  immediate: false,
  // 没选中店铺时后端会直接拒绝，别发这个请求
  canLoad: (q) => Boolean(q.merchantId),
  errorMessage: '秒杀活动加载失败',
  // 原来这里只有 finally 没有 catch，请求失败会变成 unhandled rejection 且界面无任何反馈
  onError: (message) => ElMessage.error(message)
})

const shops = ref([])
const shopsLoading = ref(true)
const shopsError = ref('')
const dishes = ref([])
const saving = ref(false)
const rowActionId = ref(null)
const rowActionType = ref('')
const formVisible = ref(false)
const detailVisible = ref(false)
const formRef = ref(null)
const detail = ref(null)
const audits = ref([])
const formStatus = ref('DRAFT')
const formReviewReason = ref('')

const form = reactive({ id: null, merchantId: null, dishId: null, title: '', seckillPrice: null,
  totalStock: 1, startTime: '', endTime: '', version: null })

const statusOptions = [
  { label: '草稿', value: 'DRAFT' },
  { label: '待审核', value: 'PENDING_REVIEW' },
  { label: '已驳回', value: 'REJECTED' },
  { label: '审核通过', value: 'APPROVED' },
  { label: '即将开始', value: 'READY' },
  { label: '进行中', value: 'RUNNING' },
  { label: '已结束', value: 'ENDED' },
  { label: '已取消', value: 'CANCELLED' },
  { label: '紧急终止', value: 'TERMINATED' }
]

const validateSeckillPrice = (_rule, value, callback) => {
  const dish = dishes.value.find(item => item.id === form.dishId)
  if (!dish || Number(value) <= 0 || Number(value) >= Number(dish.price)) {
    callback(new Error('秒杀价必须大于0且低于菜品原价'))
  } else callback()
}

const validateEndTime = (_rule, value, callback) => {
  if (!form.startTime || !value || new Date(value) <= new Date(form.startTime)) {
    callback(new Error('结束时间必须晚于开始时间'))
  } else callback()
}

const rules = {
  merchantId: [{ required: true, message: '请选择店铺', trigger: 'change' }],
  dishId: [{ required: true, message: '请选择菜品', trigger: 'change' }],
  title: [{ required: true, message: '请输入标题', trigger: 'blur' }],
  seckillPrice: [{ required: true, validator: validateSeckillPrice, trigger: 'blur' }],
  totalStock: [{ required: true, message: '请输入库存', trigger: 'blur' }],
  startTime: [{ required: true, message: '请选择开始时间', trigger: 'change' }],
  endTime: [{ required: true, validator: validateEndTime, trigger: 'change' }]
}

const formEditable = computed(() => canMerchantEdit(formStatus.value))

const summary = computed(() => ({
  draft: records.value.filter(item => item.status === 'DRAFT').length,
  pending: records.value.filter(item => item.status === 'PENDING_REVIEW').length,
  running: records.value.filter(item => item.status === 'RUNNING').length,
  exception: records.value.filter(item => item.status === 'REJECTED' || item.warmupStatus === 'FAILED').length
}))

const loadShops = async () => {
  const res = await getMyMerchants()
  if (res.code !== 200) throw new Error(res.message || '秒杀店铺加载失败')
  const list = Array.isArray(res.data) ? res.data : (res.data?.records || [])
  shops.value = list
  if (!query.merchantId && shops.value.length) {
    query.merchantId = shops.value[0].id
  }
}

const loadDishes = async () => {
  if (!query.merchantId) {
    dishes.value = []
    return
  }
  const res = await getDishPage({ merchantId: query.merchantId, status: 1, current: 1, size: 100 })
  const list = Array.isArray(res.data?.records) ? res.data.records : (Array.isArray(res.data) ? res.data : [])
  dishes.value = list.filter(item => Number(item.status) === 1)
}

const handleMerchantChange = async () => {
  query.current = 1
  await loadDishes()
  await loadActivities()
}

// 重置只清筛选条件，merchantId 是当前选中的店铺，不能一起清掉
const resetSearch = () => {
  query.status = ''
  query.dishName = ''
  query.startFrom = ''
  query.startTo = ''
  handleSearch()
}

const resetForm = () => {
  Object.assign(form, {
    id: null,
    merchantId: query.merchantId,
    dishId: null,
    title: '',
    seckillPrice: null,
    totalStock: 1,
    startTime: '',
    endTime: '',
    version: null
  })
  formStatus.value = 'DRAFT'
  formReviewReason.value = ''
}

const openCreate = () => {
  resetForm()
  formVisible.value = true
}

const openEdit = row => {
  Object.assign(form, {
    id: row.id,
    merchantId: row.merchantId || query.merchantId,
    dishId: row.dishId,
    title: row.title || '',
    seckillPrice: row.seckillPrice,
    totalStock: row.totalStock || 1,
    startTime: normalizeDateTime(row.startTime),
    endTime: normalizeDateTime(row.endTime),
    version: row.version
  })
  formStatus.value = row.status || 'DRAFT'
  formReviewReason.value = row.reviewReason || ''
  formVisible.value = true
}

const handleFormMerchantChange = async value => {
  query.merchantId = value
  await loadDishes()
  form.dishId = null
}

const saveActivity = async () => {
  await formRef.value?.validate()
  saving.value = true
  try {
    const payload = {
      merchantId: form.merchantId,
      dishId: form.dishId,
      title: form.title,
      seckillPrice: form.seckillPrice,
      totalStock: form.totalStock,
      startTime: form.startTime,
      endTime: form.endTime
    }
    if (form.id) {
      await updateMerchantSeckill(form.id, { ...payload, version: form.version })
    } else {
      await createMerchantSeckill(payload)
    }
    ElMessage.success('保存成功')
    formVisible.value = false
    await loadActivities()
  } catch (error) {
    showActionError(error)
  } finally {
    saving.value = false
  }
}

const isRowActionLoading = (id, type) => rowActionId.value === id && rowActionType.value === type

const confirmAndRun = async (row, type, message, action) => {
  if (rowActionId.value !== null) return
  try {
    await ElMessageBox.confirm(message, '操作确认', { type: 'warning' })
    rowActionId.value = row.id
    rowActionType.value = type
    await action(row.id, row.version)
    ElMessage.success('操作成功')
    await loadActivities()
  } catch (error) {
    if (error === 'cancel' || error === 'close') return
    showActionError(error)
  } finally {
    rowActionId.value = null
    rowActionType.value = ''
  }
}

const handleSubmitReview = row => confirmAndRun(row, 'submit', '确认提交该秒杀活动给平台审核？', submitMerchantSeckill)
const handleWithdraw = row => confirmAndRun(row, 'withdraw', '确认撤回该秒杀活动？', withdrawMerchantSeckill)
const handleCancel = row => confirmAndRun(row, 'cancel', '确认取消该秒杀活动？', cancelMerchantSeckill)

const openDetail = async row => {
  detailVisible.value = true
  const res = await getMerchantSeckillDetail(row.id)
  detail.value = res.data || row
  audits.value = detail.value.audits || detail.value.auditList || []
}

const showActionError = error => {
  if (error.status === 409) {
    ElMessage.warning('活动状态已变化，请刷新后重试')
  } else {
    ElMessage.error(error.message || '操作失败')
  }
}

const getShopName = shop => shop.shopName || shop.name || `店铺 ${shop.id}`
const getDishName = dish => `${dish.name || dish.dishName || '菜品'}（￥${formatMoney(dish.price)}）`
const formatMoney = value => Number(value || 0).toFixed(2)

const discountText = act => {
  if (!act || !act.originalPrice || !act.seckillPrice) return '-'
  const discount = (Number(act.seckillPrice) / Number(act.originalPrice)) * 10
  return `${discount.toFixed(1)} 折`
}

const calcStockPercent = act => {
  if (!act?.totalStock) return 0
  const avail = Number(act.availableStock ?? act.totalStock)
  const total = Number(act.totalStock)
  if (total <= 0) return 0
  return Math.min(100, Math.max(0, Math.round((avail / total) * 100)))
}

const formatDateTime = value => {
  if (!value) return '-'
  return String(value).replace('T', ' ').slice(0, 19)
}

const normalizeDateTime = value => {
  if (!value) return ''
  return String(value).replace(' ', 'T').slice(0, 19)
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
      text: `库存预占失败，请确认菜品可售库存并刷新${reservationError ? `；原因：${reservationError}` : ''}`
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
      text: `订单生成失败：${failedCount} 笔，请联系平台处理`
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

const remainingText = row => getCountdown(row.endTime, Date.now()).text

const loadInitial = async () => {
  shopsLoading.value = true
  shopsError.value = ''
  try {
    await loadShops()
    await loadDishes()
    await loadActivities()
  } catch (error) {
    shopsError.value = error.message || '秒杀店铺加载失败，请重新加载'
  } finally {
    shopsLoading.value = false
  }
}
onMounted(loadInitial)
</script>

<style scoped>
.merchant-seckill-page {
  min-height: 100%;
}

.empty-help {
  margin: 0;
  color: var(--text-secondary);
  font-size: 14px;
}

.header-actions,
.row-actions,
.dialog-footer {
  display: flex;
  align-items: center;
  gap: 10px;
}

.summary-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}

.summary-card,
.filter-panel,
.table-panel {
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  background: var(--surface-raised);
}

.summary-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 16px 18px;
}

.summary-card span {
  color: var(--text-secondary);
  font-size: 13px;
}

.summary-card strong {
  color: var(--text-primary);
  font-size: 24px;
  line-height: 1;
}

.summary-card.danger strong,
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

.filter-control {
  width: 180px;
}

.time-control {
  width: 190px;
}

.dish-cell,
.price-cell,
.stock-cell,
.time-cell,
.audit-cell,
.timeline-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.seckill-audit-timeline :deep(.el-timeline-item__tail) {
  border-left-color: var(--text-success);
}

.audit-step.is-success :deep(.el-timeline-item__node) {
  background-color: var(--text-success);
}

.audit-step.is-danger :deep(.el-timeline-item__node) {
  background-color: var(--text-danger);
}

.audit-step.is-warning :deep(.el-timeline-item__node) {
  background-color: var(--text-brand);
}

.audit-step.is-danger .timeline-item strong {
  color: var(--text-danger);
}

.audit-step.is-warning .timeline-item strong {
  color: var(--text-brand);
}

.dish-cell strong,
.stock-cell strong {
  color: var(--text-primary);
}

.dish-cell span,
.stock-cell span,
.time-cell span,
.audit-cell span,
.timeline-item span,
.timeline-item p {
  color: var(--text-secondary);
  font-size: 12px;
}

.price-cell strong {
  color: var(--text-brand);
}

.price-cell em {
  color: var(--text-brand);
  font-style: normal;
  font-size: 12px;
}

.row-actions {
  justify-content: center;
  flex-wrap: wrap;
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.review-alert {
  margin-bottom: 16px;
}

.operational-alert-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 16px;
}

.full-width {
  width: 100%;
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

.hero-sub-title {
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
    strong { font-weight: 700; }
  }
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
  color: var(--text-danger);
  line-height: 1.4;
}

@media (max-width: 768px) {
  .header-actions,
  .dialog-footer {
    align-items: stretch;
    flex-direction: column;
  }

  .summary-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .filter-control,
  .time-control,
  .header-actions .el-button {
    width: 100%;
  }
}
</style>
