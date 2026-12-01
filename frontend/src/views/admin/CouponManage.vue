<template>
  <div class="console-page admin-polish coupon-manage-page">
    <ConsolePageHeader title="优惠券管理" description="创建并维护平台折扣券、满减券与代金券" :icon="Tickets" />

    <el-card class="main-card" shadow="never">
      <!-- 搜索与工具栏 -->
      <div class="toolbar">
        <div class="filter-group">
          <el-input v-model="query.name" aria-label="搜索优惠券名称" placeholder="检索优惠券名称..." clearable class="filter-item search-input" @keyup.enter="handleSearch">
            <template #prefix>
              <el-icon><Search /></el-icon>
            </template>
          </el-input>
          
          <el-select v-model="query.type" aria-label="筛选优惠券类型" placeholder="全部卡券类型" clearable class="filter-item type-select" @change="handleSearch">
            <el-option label="折扣券（打折）" value="DISCOUNT" />
            <el-option label="满减券（直减）" value="REDUCE" />
            <el-option label="代金券（无门槛）" value="CASH" />
          </el-select>

          <el-select v-model="query.runtimeStatus" aria-label="筛选优惠券状态" placeholder="全部状态" clearable class="filter-item status-select" @change="handleSearch">
            <el-option label="未开始" value="NOT_STARTED" />
            <el-option label="生效中" value="RUNNING" />
            <el-option label="已结束" value="ENDED" />
            <el-option label="已失效" value="DISABLED" />
          </el-select>

          <el-button class="search-btn" @click="handleSearch">
            检索卡券
          </el-button>
        </div>

        <div class="action-group">
          <el-button @click="handleSearch" plain class="refresh-btn">
            刷新
          </el-button>
          <el-button type="primary" class="add-btn" @click="handleCreate">
            <el-icon><Plus /></el-icon>
            新增优惠券
          </el-button>
        </div>
      </div>

      <!-- 数据表格 -->
      <p class="table-scroll-hint">表格可左右滑动查看完整信息与操作</p>
      <AsyncState v-if="loading || loadError" :loading="loading" :error="loadError" title="优惠券列表加载失败" @retry="loadData" />
      <el-table v-else :data="couponList" class="data-table"
                header-cell-class-name="table-header-cell"
                :row-style="{ height: '68px' }">
        
        <el-table-column label="优惠券基本信息" min-width="260">
          <template #default="{ row }">
            <div class="coupon-cell">
              <div class="coupon-icon" :class="'icon-' + row.type.toLowerCase()">
                <el-icon><component :is="getCouponIcon(row.type)" /></el-icon>
              </div>
              <div class="coupon-main">
                <div class="coupon-name">{{ row.name }}</div>
                <div class="coupon-type-tag">
                  <el-tag :type="getCouponTagType(row.type)" size="small" effect="plain" round>
                    {{ getCouponTypeName(row.type) }}
                  </el-tag>
                  <span class="coupon-value-text" v-if="row.type === 'DISCOUNT'">{{ formatDiscount(row.value) }} 折优惠</span>
                  <span class="coupon-value-text" v-else>抵扣 ¥{{ row.value }}</span>
                </div>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="使用门槛" width="140" align="center">
          <template #default="{ row }">
            <div class="threshold-cell">
              <span class="amount-val" v-if="row.minAmount > 0">满 ¥{{ row.minAmount }} 可用</span>
              <span class="no-threshold" v-else>无金额门槛</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="库存并发放状态" width="180" align="center">
          <template #default="{ row }">
            <div class="stock-cell">
              <div class="stock-item">
                <span class="stock-label">发放限制:</span>
                <span class="stock-val">{{ row.totalCount === 0 ? '不限量' : row.totalCount + ' 张' }}</span>
              </div>
              <div class="stock-item">
                <span class="stock-label">剩余库存:</span>
                <span class="stock-val remain-val" :class="{'low-stock': row.remainCount <= 10 && row.totalCount > 0}">
                  {{ row.totalCount === 0 ? '充足' : row.remainCount + ' 张' }}
                </span>
              </div>
              <div class="stock-item limit-item">
                <span class="limit-val">每人限领 {{ row.eachLimit }} 张</span>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="活动效期" width="160" align="center">
          <template #default="{ row }">
            <div class="time-cell">
              <div class="time-row"><span class="time-dot start"></span>{{ formatTime(row.startTime) }}</div>
              <div class="time-row"><span class="time-dot end"></span>{{ formatTime(row.endTime) }}</div>
            </div>
          </template>
        </el-table-column>

        <el-table-column prop="runtimeStatus" label="当前状态" width="120" align="center">
          <template #default="{ row }">
            <el-tag :type="getRuntimeStatusMeta(row).type" effect="light" class="status-tag" round>
              <span class="status-dot" :class="getRuntimeStatusMeta(row).dotClass"></span>
              {{ getRuntimeStatusMeta(row).label }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="管理操作" width="160" align="center" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button link type="primary" class="action-btn" @click="handleEdit(row)">编辑配置</el-button>
              <el-divider direction="vertical" class="action-divider" />
              <el-button
                link
                type="danger"
                class="action-btn"
                :loading="deletingId === row.id"
                :disabled="deletingId !== null"
                @click="handleDelete(row.id)"
              >作废</el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty description="暂无优惠券" :image-size="72" />
        </template>
      </el-table>

      <div class="pagination-container" v-if="!loading && !loadError && (total > 0 || couponList.length > 0)">
        <el-pagination 
            v-model:current-page="query.current"
            v-model:page-size="query.size"
            :page-sizes="[10, 20, 50]"
            background 
            layout="total, sizes, prev, pager, next, jumper" 
            :total="total" 
            @size-change="handleSizeChange"
            @current-change="handlePageChange" />
      </div>
    </el-card>

    <!-- 创建/编辑弹窗 -->
    <AppDialog
      class="admin-polish-dialog"
      v-model="dialogVisible"
      :title="isEdit ? '编辑优惠券配置' : '增发新优惠券'"
      :subtitle="isEdit ? '修改卡券规则、面值与投放有效期' : '配置卡券门槛、限领数量与投放计划'"
      :icon="Tickets"
      width="640px"
      :confirm-loading="saving"
      :close-disabled="saving"
      :confirm-text="isEdit ? '保存修改' : '确认投产部署'"
      cancel-text="放弃更改"
      @confirm="handleSubmit"
    >
      <el-form :model="form" label-width="110px" class="coupon-form" label-position="left">
        <div class="form-section-title">基础规则设定</div>
        <el-form-item label="卡券名称" required>
          <el-input v-model="form.name" placeholder="例如：春季特惠满100减20" />
        </el-form-item>

        <div class="form-row">
          <el-form-item label="卡券类型" class="flex-1" required>
            <el-select v-model="form.type" placeholder="选择类型" class="full-width">
              <el-option label="折扣券 (打折)" value="DISCOUNT" />
              <el-option label="满减券 (直减)" value="REDUCE" />
              <el-option label="代金券 (无门槛)" value="CASH" />
            </el-select>
          </el-form-item>
        </div>

        <el-form-item label="核心面值" required class="value-item">
          <el-input-number v-model="form.value" :min="0" :precision="2" controls-position="right" class="value-input" />
          <div class="value-hint">
            <span v-if="form.type === 'DISCOUNT'" class="hint-discount">折扣计算：如填 80 代表 <strong>8 折</strong>，75 代表 <strong>7.5 折</strong></span>
            <span v-else class="hint-money">直接减免：代表用户实付时直接扣减此 <strong>元</strong> 额度</span>
          </div>
        </el-form-item>

        <el-form-item label="使用门槛" required>
          <el-input-number v-model="form.minAmount" :min="0" :precision="2" controls-position="right" />
          <span class="item-trailing-hint">元 (提示：填 0 则无门槛)</span>
        </el-form-item>

        <el-divider border-style="dashed" />
        <div class="form-section-title">发放与领取规则</div>

        <div class="form-row">
          <el-form-item label="发行总数量" class="flex-1" required>
            <el-input-number v-model="form.totalCount" :min="0" :step="100" controls-position="right" class="full-width" />
            <div class="mini-hint">0 表示无限量发行</div>
          </el-form-item>
          
          <el-form-item label="单人限领" class="flex-1" required>
            <el-input-number v-model="form.eachLimit" :min="1" controls-position="right" class="full-width" />
            <div class="mini-hint">每位用户最多领取张数</div>
          </el-form-item>
        </div>

        <el-divider border-style="dashed" />
        <div class="form-section-title">活动效期区间</div>

        <el-form-item label="有效时间段" required>
          <div class="date-picker-group">
            <el-date-picker
              v-model="form.startTime"
              type="datetime"
              format="YYYY-MM-DD HH:mm:ss"
              value-format="YYYY-MM-DD HH:mm:ss"
              placeholder="领用生效时间"
              class="full-width"
            />
            <span class="date-separator">至</span>
            <el-date-picker
              v-model="form.endTime"
              type="datetime"
              format="YYYY-MM-DD HH:mm:ss"
              value-format="YYYY-MM-DD HH:mm:ss"
              placeholder="自动失效时间"
              class="full-width"
            />
          </div>
        </el-form-item>
      </el-form>
    </AppDialog>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppDialog from '@/components/common/AppDialog.vue'
import { Coin, Discount, Plus, Search, Tickets } from '@element-plus/icons-vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { getCouponList, createCoupon, updateCoupon, deleteCoupon } from '@/api/marketing'
import { useTableQuery } from '@/composables/useTableQuery'

const saving = ref(false)
const deletingId = ref(null)

const {
  query,
  records: couponList,
  total,
  loading,
  loadError,
  loadData,
  handleSearch,
  handleSizeChange,
  handlePageChange
} = useTableQuery(getCouponList, {
  filters: { name: '', type: '', runtimeStatus: '' },
  errorMessage: '优惠券列表加载失败',
  onError: (message) => ElMessage.error(message)
})

const dialogVisible = ref(false)
const isEdit = ref(false)
const editId = ref(null)

const form = ref({
  name: '',
  type: 'REDUCE',
  value: 10,
  minAmount: 0,
  totalCount: 100,
  eachLimit: 1,
  startTime: '',
  endTime: ''
})

// 格式化时间为友好输出，去除秒
const formatTime = (time) => {
  if (!time) return '-'
  return String(time).replace('T', ' ').slice(0, 16)
}

const formatDiscount = (val) => {
    return parseFloat((val / 10).toFixed(1))
}

const getCouponIcon = (type) => {
    if (type === 'DISCOUNT') return Discount
    return Coin
}

const getCouponTypeName = (type) => {
    if (type === 'DISCOUNT') return '折扣券'
    if (type === 'REDUCE') return '满减券'
    return '代金券'
}

const getCouponTagType = (type) => {
    if (type === 'DISCOUNT') return 'warning'
    if (type === 'REDUCE') return 'danger'
    return 'primary'
}

const runtimeStatusMap = {
  NOT_STARTED: { label: '未开始', type: 'warning', dotClass: 'dot-warning' },
  RUNNING: { label: '生效中', type: 'success', dotClass: 'dot-success' },
  ENDED: { label: '已结束', type: 'info', dotClass: 'dot-info' },
  DISABLED: { label: '已失效', type: 'danger', dotClass: 'dot-danger' }
}

const getRuntimeStatusMeta = (row) => {
  return runtimeStatusMap[row.runtimeStatus] || runtimeStatusMap.DISABLED
}

const normalizeDateStr = (val) => {
  if (!val) return ''
  return String(val).replace('T', ' ').slice(0, 19)
}

const handleCreate = () => {
  isEdit.value = false
  editId.value = null
  form.value = {
    name: '',
    type: 'REDUCE',
    value: 10,
    minAmount: 0,
    totalCount: 100,
    eachLimit: 1,
    startTime: '',
    endTime: ''
  }
  dialogVisible.value = true
}

const handleEdit = (row) => {
  isEdit.value = true
  editId.value = row.id
  form.value = {
    ...row,
    startTime: normalizeDateStr(row.startTime),
    endTime: normalizeDateStr(row.endTime)
  }
  dialogVisible.value = true
}

const handleSubmit = async () => {
  if (!form.value.name || !form.value.startTime || !form.value.endTime) {
      ElMessage.warning('请填写完整的核心信息（名称、效期）')
      return
  }
  saving.value = true
  try {
    const payload = {
      ...form.value,
      startTime: normalizeDateStr(form.value.startTime),
      endTime: normalizeDateStr(form.value.endTime)
    }
    if (isEdit.value) {
      await updateCoupon(editId.value, payload)
      ElMessage.success('优惠券配置已更新')
    } else {
      await createCoupon(payload)
      ElMessage.success('新优惠券已成功投产发放')
    }
    dialogVisible.value = false
    loadData()
  } catch (e) {
    ElMessage.error(e.message || '配置同步失败')
  } finally {
    saving.value = false
  }
}

const handleDelete = async (id) => {
  if (deletingId.value !== null) return
  try {
    await ElMessageBox.confirm('确定作废该优惠券吗？作废后不可恢复且用户将无法继续领取！', '作废严重警告', { 
        type: 'warning',
        customClass: 'admin-polish-dialog',
        confirmButtonText: '确定作废',
        cancelButtonText: '放弃操作',
        confirmButtonClass: 'el-button--danger'
    })
    deletingId.value = id
    await deleteCoupon(id)
    ElMessage.success('卡券已成功作废分离')
    await loadData()
  } catch (e) {
    if (e !== 'cancel') {
      ElMessage.error(e.message || '作废接口阻断失败')
    }
  } finally {
    deletingId.value = null
  }
}
</script>

<style scoped>
.coupon-manage-page {
    min-height: 100%;
}

.main-card {
    min-width: 0;
    border: 1px solid var(--border-default);
    border-radius: var(--radius-md);
    background: var(--surface-raised);
}

.toolbar {
    display: flex;
    justify-content: space-between;
    flex-wrap: wrap;
    gap: 16px;
    margin-bottom: 20px;
}

.filter-group, .action-group {
    display: flex;
    gap: 12px;
    align-items: center;
    flex-wrap: wrap;
}

.search-input { width: 240px; }
.type-select { width: 180px; }
.status-select { width: 160px; }

:deep(.el-input__wrapper) {
    border-radius: 8px;
    box-shadow: 0 0 0 1px var(--border-default) inset;
}

:deep(.el-input__wrapper:hover) {
    box-shadow: 0 0 0 1px var(--gray-300) inset;
}

:deep(.el-input__wrapper.is-focus) {
    box-shadow: var(--focus-ring) !important;
}

.search-btn, .add-btn, .refresh-btn {
    border-radius: 8px;
    font-weight: 500;
    padding: 8px 18px;
    height: 34px;
}

/* Data Table styling */
.data-table {
    border-radius: 8px;
    overflow: hidden;
    border: 1px solid var(--border-default);
}

:deep(.table-header-cell) {
    height: 54px;
    border-bottom: 1px solid var(--border-default) !important;
    background: var(--surface-soft) !important;
    color: var(--text-secondary);
    font-weight: 600;
}

.coupon-cell {
    display: flex;
    align-items: center;
    gap: 12px;
}

.coupon-icon {
    width: 44px;
    height: 44px;
    border-radius: 10px;
    display: flex;
    align-items: center;
    justify-content: center;
    font-size: 22px;
    flex-shrink: 0;
}

.icon-discount { background: var(--status-warning-soft); color: var(--text-brand); }
.icon-reduce { background: var(--status-danger-soft); color: var(--text-danger); }
.icon-cash { background: var(--status-info-soft); color: var(--info); }

.coupon-main {
    display: flex;
    flex-direction: column;
    gap: 6px;
}

.coupon-name {
    font-weight: 600;
    color: var(--text-primary);
    font-size: 15px;
}

.coupon-type-tag {
    display: flex;
    align-items: center;
    gap: 8px;
}

.coupon-value-text {
    font-size: 13px;
    color: var(--text-danger);
    font-weight: 700;
}

.threshold-cell {
    font-weight: 500;
    color: var(--text-secondary);
}

.no-threshold {
    color: var(--text-success);
    background: var(--status-success-soft);
    padding: 2px 8px;
    border-radius: 12px;
    font-size: 12px;
}

.stock-cell {
    display: flex;
    flex-direction: column;
    gap: 4px;
    text-align: left;
    display: inline-flex;
}

.stock-item {
    font-size: 12px;
    display: flex;
    justify-content: space-between;
    gap: 12px;
}

.stock-label { color: var(--text-secondary); }
.stock-val { color: var(--text-secondary); font-weight: 500; }
.remain-val { color: var(--text-success); font-weight: 600; }
.low-stock { color: var(--text-danger); }

.limit-item {
    margin-top: 2px;
    padding-top: 2px;
    border-top: 1px dashed var(--gray-200);
}
.limit-val { color: var(--text-secondary); font-weight: 500; }

.time-cell {
    display: flex;
    flex-direction: column;
    gap: 6px;
    text-align: left;
    display: inline-flex;
}

.time-row {
    font-size: 13px;
    color: var(--text-secondary);
    font-family: var(--font-mono);
    display: flex;
    align-items: center;
    gap: 6px;
}

.time-dot {
    width: 6px; height: 6px; border-radius: 50%;
}
.time-dot.start { background-color: var(--success); }
.time-dot.end { background-color: var(--danger); }

.status-tag {
    border: none;
    font-weight: 600;
    padding: 0 12px;
    border-radius: 20px;
    display: inline-flex;
    align-items: center;
    gap: 6px;
}

.status-dot {
    width: 6px; height: 6px; border-radius: 50%;
}

.dot-success { background-color: var(--success); }
.dot-warning { background-color: var(--warning); }
.dot-info { background-color: var(--gray-400); }
.dot-danger { background-color: var(--danger); }

.row-actions {
    display: flex;
    align-items: center;
    justify-content: center;
    gap: 8px;
}

.action-btn { font-weight: 600; }
.action-divider { margin: 0 4px; }

.pagination-container {
    margin-top: 24px;
    display: flex;
    justify-content: flex-end;
    align-items: center;
}

/* Dialog Form Styling */
:deep(.custom-dialog) {
    border-radius: 12px;
    overflow: hidden;
}

:deep(.custom-dialog .el-dialog__header) {
    margin-right: 0;
    padding: 20px 24px;
    border-bottom: 1px solid var(--bg-page);
    background: var(--bg-page);
    font-weight: 700;
}

:deep(.custom-dialog .el-dialog__body) {
    padding: 24px;
}

:deep(.custom-dialog .el-dialog__footer) {
    padding: 16px 24px;
    border-top: 1px solid var(--gray-100);
}

.form-section-title {
    font-size: 14px;
    font-weight: 700;
    color: var(--text-primary);
    margin-bottom: 16px;
    display: flex;
    align-items: center;
    gap: 8px;
}
.form-section-title::before {
    content: '';
    display: block;
    width: 4px;
    height: 14px;
    background: var(--brand-500);
    border-radius: 2px;
}

.form-row {
    display: flex;
    gap: 16px;
}

.flex-1 { flex: 1; }
.full-width { width: 100%; }

.coupon-form :deep(.el-form-item__label) {
    font-weight: 600;
    color: var(--gray-700);
}

.value-item :deep(.el-form-item__content) {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    gap: 8px;
}

.value-input {
    width: 100%;
}

.value-hint {
    font-size: 13px;
    background: color-mix(in srgb, var(--warning) 14%, transparent);
    padding: 6px 12px;
    border-radius: 6px;
    border: 1px solid color-mix(in srgb, var(--warning) 32%, transparent);
    width: 100%;
    box-sizing: border-box;
}

.hint-discount { color: var(--text-brand); }
.hint-money { color: var(--text-danger); }

.item-trailing-hint {
    margin-left: 12px;
    font-size: 13px;
    color: var(--text-secondary);
}

.mini-hint {
    font-size: 12px;
    color: var(--text-secondary);
    margin-top: 4px;
    line-height: 1.2;
}

.date-picker-group {
    display: flex;
    align-items: center;
    gap: 12px;
    width: 100%;
}

.date-separator {
    color: var(--text-secondary);
    font-weight: 500;
}

.dialog-footer {
    display: flex;
    justify-content: flex-end;
    gap: 12px;
}

.cancel-btn, .save-btn {
    border-radius: 8px;
    padding: 8px 20px;
    font-weight: 500;
}

@media (max-width: 720px) {
    .toolbar,
    .filter-group,
    .action-group,
    .search-input,
    .type-select,
    .status-select {
        width: 100%;
    }

    .toolbar,
    .filter-group,
    .action-group,
    .form-row,
    .date-picker-group {
        align-items: stretch;
        flex-direction: column;
    }

    .pagination-container {
        justify-content: flex-start;
        overflow-x: auto;
    }

    :deep(.main-card .el-card__body) {
        padding: var(--space-4);
    }

    :deep(.custom-dialog) {
        width: calc(100vw - 32px) !important;
    }
}
</style>
