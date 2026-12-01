<template>
  <div class="console-page admin-polish point-exchange-page">
    <ConsolePageHeader title="积分兑换管理" description="配置积分兑换项，管理库存、限兑次数与上架状态" :icon="Wallet" />

    <el-card class="main-card" shadow="never">
      <div class="toolbar">
        <div class="filter-group">
          <el-select v-model="query.type" aria-label="筛选积分兑换类型" placeholder="全部兑换类型" clearable class="filter-item type-select" @change="handleSearch">
            <el-option label="优惠券兑换" value="COUPON" />
            <el-option label="商品兑换" value="PRODUCT" />
          </el-select>

          <el-select v-model="query.status" aria-label="筛选积分兑换上架状态" placeholder="全部上架状态" clearable class="filter-item status-select" @change="handleSearch">
            <el-option label="已上架" value="ACTIVE" />
            <el-option label="已下架" value="INACTIVE" />
          </el-select>

          <el-button class="search-btn" @click="handleSearch">
            <el-icon><List /></el-icon>
            筛选兑换项
          </el-button>
        </div>

        <div class="action-group">
          <el-button @click="loadData" plain class="refresh-btn">刷新</el-button>
          <el-button type="primary" class="add-btn" @click="handleCreate">
            <el-icon><Plus /></el-icon>
            新增兑换项
          </el-button>
        </div>
      </div>

      <p class="table-scroll-hint">表格可左右滑动查看完整信息与操作</p>
      <AsyncState v-if="loading || loadError" :loading="loading" :error="loadError" title="积分兑换项加载失败" @retry="loadData" />
      <el-table v-else
        :data="itemList"
        v-loading="loading"
        class="data-table"
        header-cell-class-name="table-header-cell"
        :row-style="{ height: '72px' }"
      >
        <el-table-column label="兑换项信息" min-width="280">
          <template #default="{ row }">
            <div class="item-cell">
              <div class="item-icon" :class="row.type === 'COUPON' ? 'icon-coupon' : 'icon-product'">
                <el-icon size="22">
                  <Ticket v-if="row.type === 'COUPON'" />
                  <Goods v-else />
                </el-icon>
              </div>
              <div class="item-main">
                <div class="item-name">{{ row.name }}</div>
                <div class="item-meta">
                  <el-tag :type="getTypeTag(row.type)" size="small" effect="plain" round>
                    {{ getTypeName(row.type) }}
                  </el-tag>
                  <span v-if="row.type === 'COUPON'" class="muted-text">{{ formatCouponRule(row) }}</span>
                  <span v-else class="muted-text">{{ row.productName || '未填写商品名称' }}</span>
                </div>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="兑换积分" width="130" align="center">
          <template #default="{ row }">
            <div class="points-cell">
              <el-icon><Wallet /></el-icon>
              <span>{{ row.pointsCost }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="库存与限兑" width="170" align="center">
          <template #default="{ row }">
            <div class="stock-cell">
              <div class="stock-item">
                <span class="stock-label">剩余库存</span>
                <span class="stock-val" :class="{ 'low-stock': row.stock <= 10 }">{{ row.stock }} 件</span>
              </div>
              <div class="stock-item">
                <span class="stock-label">单人限兑</span>
                <span class="stock-val">{{ row.eachLimit || 1 }} 次</span>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="兑换有效期" width="170" align="center">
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

        <el-table-column label="管理操作" width="210" align="center" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button link type="primary" class="action-btn" @click="handleEdit(row)">编辑</el-button>
              <el-divider direction="vertical" class="action-divider" />
              <el-button
                link
                :type="row.status === 'ACTIVE' ? 'warning' : 'success'"
                class="action-btn"
                :loading="statusChangingId === row.id"
                :disabled="statusChangingId !== null || deletingId !== null"
                @click="handleToggleStatus(row)"
              >
                {{ row.status === 'ACTIVE' ? '下架' : '上架' }}
              </el-button>
              <el-divider direction="vertical" class="action-divider" />
              <el-button
                link
                type="danger"
                class="action-btn"
                :loading="deletingId === row.id"
                :disabled="deletingId !== null || statusChangingId !== null"
                @click="handleDelete(row)"
              >删除</el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <div class="empty-state">
            <el-icon class="empty-icon"><Wallet /></el-icon>
            <p class="empty-text">后台暂未配置任何积分兑换项</p>
          </div>
        </template>
      </el-table>

      <div class="pagination-container" v-if="!loading && !loadError && (total > 0 || itemList.length > 0)">
        <el-pagination
          v-model:current-page="query.current"
          v-model:page-size="query.size"
          :page-sizes="[10, 20, 50]"
          background
          layout="total, sizes, prev, pager, next, jumper"
          :total="total"
          @size-change="handleSizeChange"
          @current-change="handlePageChange"
        />
      </div>
    </el-card>

    <!-- 积分兑换配置弹窗（基于 AppDialog 重构） -->
    <AppDialog
      class="admin-polish-dialog"
      v-model="dialogVisible"
      :title="isEdit ? '编辑积分兑换项' : '新增积分兑换项'"
      :subtitle="isEdit ? '修改卡券或实物商品的积分消耗与库存' : '配置新卡券/实物商品的积分兑换规则与有效时间'"
      :icon="Wallet"
      width="680px"
      confirm-text="保存兑换配置"
      :confirm-loading="saving"
      :close-disabled="saving"
      @confirm="handleSubmit"
      @cancel="dialogVisible = false"
    >
      <el-form :model="form" label-width="112px" class="exchange-form" label-position="left">
        <div class="form-section-title">基础兑换信息</div>
        <el-form-item label="兑换名称" required>
          <el-input v-model="form.name" placeholder="例如：100积分兑换5元优惠券" maxlength="40" show-word-limit />
        </el-form-item>

        <div class="form-row">
          <el-form-item label="兑换类型" class="flex-1" required>
            <el-select v-model="form.type" class="full-width" placeholder="选择兑换类型" @change="handleTypeChange">
              <el-option label="优惠券" value="COUPON" />
              <el-option label="商品" value="PRODUCT" />
            </el-select>
          </el-form-item>

          <el-form-item label="所需积分" class="flex-1" required>
            <el-input-number v-model="form.pointsCost" :min="1" :step="10" controls-position="right" class="full-width" />
          </el-form-item>
        </div>

        <template v-if="form.type === 'COUPON'">
          <div class="form-row">
            <el-form-item label="优惠券类型" class="flex-1" required>
              <el-select v-model="form.couponType" class="full-width" placeholder="选择优惠券类型">
                <el-option label="折扣券" value="DISCOUNT" />
                <el-option label="满减券" value="REDUCE" />
                <el-option label="代金券" value="CASH" />
              </el-select>
            </el-form-item>

            <el-form-item label="核心面值" class="flex-1" required>
              <el-input-number v-model="form.couponValue" :min="0" :precision="2" controls-position="right" class="full-width" />
              <div class="mini-hint">{{ getCouponValueHint(form.couponType) }}</div>
            </el-form-item>
          </div>

          <el-form-item label="使用门槛" required>
            <el-input-number v-model="form.couponMinAmount" :min="0" :precision="2" controls-position="right" class="wide-number" />
            <span class="item-trailing-hint">元，填 0 表示无门槛</span>
          </el-form-item>
        </template>

        <template v-else>
          <el-form-item label="商品名称" required>
            <el-input v-model="form.productName" placeholder="例如：平台定制保温杯" maxlength="40" show-word-limit />
          </el-form-item>

          <el-form-item label="商品图片">
            <el-input v-model="form.productImage" placeholder="填写商品图片 URL，可先留空" />
          </el-form-item>

          <el-form-item label="商品说明">
            <el-input
              v-model="form.productDescription"
              type="textarea"
              :rows="3"
              maxlength="120"
              show-word-limit
              resize="none"
              placeholder="简要说明商品规格、兑换后发货方式等"
            />
          </el-form-item>
        </template>

        <el-divider border-style="dashed" />
        <div class="form-section-title">库存与兑换规则</div>

        <div class="form-row">
          <el-form-item label="兑换库存" class="flex-1" required>
            <el-input-number v-model="form.stock" :min="0" :step="10" controls-position="right" class="full-width" />
            <div class="mini-hint">库存为 0 时用户端不会展示</div>
          </el-form-item>

          <el-form-item label="单人限兑" class="flex-1" required>
            <el-input-number v-model="form.eachLimit" :min="1" :step="1" controls-position="right" class="full-width" />
            <div class="mini-hint">每位用户最多兑换次数</div>
          </el-form-item>
        </div>

        <el-divider border-style="dashed" />
        <div class="form-section-title">兑换开放时间</div>

        <el-form-item label="有效时间段" required>
          <div class="date-picker-group">
            <el-date-picker
              v-model="form.startTime"
              type="datetime"
              value-format="YYYY-MM-DDTHH:mm:ss"
              placeholder="开始展示时间"
              class="full-width"
            />
            <span class="date-separator">至</span>
            <el-date-picker
              v-model="form.endTime"
              type="datetime"
              value-format="YYYY-MM-DDTHH:mm:ss"
              placeholder="停止兑换时间"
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
import { Goods, List, Plus, Ticket, Wallet } from '@element-plus/icons-vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import {
  createPointExchangeItem,
  deletePointExchangeItem,
  getPointExchangeItems,
  updatePointExchangeItem,
  updatePointExchangeItemStatus
} from '@/api/marketing'
import { useTableQuery } from '@/composables/useTableQuery'

const saving = ref(false)
const statusChangingId = ref(null)
const deletingId = ref(null)

const {
  query,
  records: itemList,
  total,
  loading,
  loadError,
  loadData,
  handleSearch,
  handleSizeChange,
  handlePageChange
} = useTableQuery(getPointExchangeItems, {
  filters: { type: '', status: '' },
  errorMessage: '积分兑换项加载失败',
  // 本接口把空字符串当成"筛选空值"，所以只带上真正选中的条件
  params: ({ current, size, type, status }) => {
    const p = { current, size }
    if (type) p.type = type
    if (status) p.status = status
    return p
  },
  onError: (message) => ElMessage.error(message)
})

const dialogVisible = ref(false)
const isEdit = ref(false)
const editId = ref(null)

const createDefaultForm = () => ({
  name: '',
  type: 'COUPON',
  couponType: 'REDUCE',
  couponValue: 5,
  couponMinAmount: 0,
  productName: '',
  productImage: '',
  productDescription: '',
  pointsCost: 100,
  stock: 100,
  eachLimit: 1,
  startTime: '',
  endTime: ''
})

const form = ref(createDefaultForm())

const handleTypeChange = () => {
  if (form.value.type === 'COUPON') {
    form.value.couponType = form.value.couponType || 'REDUCE'
    form.value.couponValue = form.value.couponValue || 5
    form.value.couponMinAmount = form.value.couponMinAmount ?? 0
    form.value.productName = ''
    form.value.productImage = ''
    form.value.productDescription = ''
    return
  }
}

const normalizeForm = (data) => {
  const normalized = {
    name: data.name,
    type: data.type,
    couponType: data.type === 'COUPON' ? data.couponType : null,
    couponValue: data.type === 'COUPON' ? data.couponValue : null,
    couponMinAmount: data.type === 'COUPON' ? data.couponMinAmount : null,
    productName: data.type === 'PRODUCT' ? data.productName : '',
    productImage: data.type === 'PRODUCT' ? data.productImage : '',
    productDescription: data.type === 'PRODUCT' ? data.productDescription : '',
    pointsCost: data.pointsCost,
    stock: data.stock,
    eachLimit: data.eachLimit,
    startTime: data.startTime,
    endTime: data.endTime
  }
  return normalized
}

const validateForm = () => {
  if (!form.value.name || !form.value.startTime || !form.value.endTime) {
    ElMessage.warning('请填写兑换名称和有效时间段')
    return false
  }
  if (form.value.type === 'COUPON') {
    if (!form.value.couponType || !form.value.couponValue || form.value.couponValue <= 0) {
      ElMessage.warning('请填写优惠券类型和核心面值')
      return false
    }
    if (form.value.couponMinAmount == null || form.value.couponMinAmount < 0) {
      ElMessage.warning('使用门槛不能小于 0')
      return false
    }
  }
  if (form.value.type === 'PRODUCT' && !form.value.productName) {
    ElMessage.warning('商品兑换项需要填写商品名称')
    return false
  }
  if (!form.value.pointsCost || form.value.pointsCost <= 0) {
    ElMessage.warning('所需积分必须大于 0')
    return false
  }
  if (form.value.stock == null || form.value.stock < 0) {
    ElMessage.warning('库存不能小于 0')
    return false
  }
  return true
}

const handleCreate = () => {
  isEdit.value = false
  editId.value = null
  form.value = createDefaultForm()
  dialogVisible.value = true
}

const handleEdit = (row) => {
  isEdit.value = true
  editId.value = row.id
  form.value = {
    ...createDefaultForm(),
    ...row
  }
  dialogVisible.value = true
}

const handleSubmit = async () => {
  if (!validateForm()) return
  saving.value = true
  try {
    const data = normalizeForm(form.value)
    if (isEdit.value) {
      await updatePointExchangeItem(editId.value, data)
      ElMessage.success('积分兑换项已更新')
    } else {
      await createPointExchangeItem(data)
      ElMessage.success('积分兑换项已创建')
    }
    dialogVisible.value = false
    loadData()
  } catch (e) {
    ElMessage.error(e.message || '兑换配置保存失败')
  } finally {
    saving.value = false
  }
}

const handleToggleStatus = async (row) => {
  if (statusChangingId.value !== null || deletingId.value !== null) return
  const nextStatus = row.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE'
  statusChangingId.value = row.id
  try {
    await updatePointExchangeItemStatus(row.id, nextStatus)
    ElMessage.success(nextStatus === 'ACTIVE' ? '兑换项已上架' : '兑换项已下架')
    loadData()
  } catch (e) {
    ElMessage.error(e.message || '状态更新失败')
  } finally {
    statusChangingId.value = null
  }
}

const handleDelete = async (row) => {
  if (deletingId.value !== null || statusChangingId.value !== null) return
  try {
    await ElMessageBox.confirm(`确定删除「${row.name}」吗？删除后用户端将不再展示该兑换项。`, '删除确认', {
      type: 'warning',
      customClass: 'admin-polish-dialog',
      confirmButtonText: '确定删除',
      cancelButtonText: '取消',
      confirmButtonClass: 'el-button--danger'
    })
    deletingId.value = row.id
    await deletePointExchangeItem(row.id)
    ElMessage.success('兑换项已删除')
    await loadData()
  } catch (e) {
    if (e !== 'cancel') {
      ElMessage.error(e.message || '删除失败')
    }
  } finally {
    deletingId.value = null
  }
}

const getTypeName = (type) => {
  if (type === 'COUPON') return '优惠券'
  if (type === 'PRODUCT') return '商品'
  return type || '-'
}

const getTypeTag = (type) => {
  if (type === 'COUPON') return 'danger'
  if (type === 'PRODUCT') return 'warning'
  return 'info'
}

const runtimeStatusMap = {
  NOT_STARTED: { label: '未开始', type: 'warning', dotClass: 'dot-warning' },
  RUNNING: { label: '兑换中', type: 'success', dotClass: 'dot-success' },
  ENDED: { label: '已结束', type: 'info', dotClass: 'dot-info' },
  DISABLED: { label: '已下架', type: 'info', dotClass: 'dot-info' },
  SOLD_OUT: { label: '已兑完', type: 'danger', dotClass: 'dot-danger' }
}

const getRuntimeStatusMeta = (row) => {
  return runtimeStatusMap[row.runtimeStatus] || runtimeStatusMap.DISABLED
}

const getCouponTypeName = (type) => {
  if (type === 'DISCOUNT') return '折扣券'
  if (type === 'REDUCE') return '满减券'
  if (type === 'CASH') return '代金券'
  return '优惠券'
}

const formatMoney = (value) => {
  const amount = Number(value || 0)
  return amount % 1 === 0 ? amount.toFixed(0) : amount.toFixed(2)
}

const formatCouponRule = (row) => {
  if (row.couponType === 'DISCOUNT') {
    return `${getCouponTypeName(row.couponType)} · ${formatMoney(Number(row.couponValue || 0) / 10)} 折`
  }
  if (row.couponType === 'CASH') {
    return `${getCouponTypeName(row.couponType)} · 立减 ¥${formatMoney(row.couponValue)}`
  }
  const threshold = Number(row.couponMinAmount || 0)
  const prefix = threshold > 0 ? `满 ¥${formatMoney(threshold)} ` : '无门槛 '
  return `${getCouponTypeName(row.couponType)} · ${prefix}减 ¥${formatMoney(row.couponValue)}`
}

const getCouponValueHint = (type) => {
  if (type === 'DISCOUNT') return '例如 80 表示 8 折，75 表示 7.5 折'
  return '单位为元，用于用户下单时抵扣'
}

const formatTime = (time) => {
  if (!time) return '-'
  return String(time).replace('T', ' ').slice(0, 16)
}
</script>

<style scoped>
.point-exchange-page {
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

.filter-group,
.action-group {
  display: flex;
  gap: 12px;
  align-items: center;
  flex-wrap: wrap;
}

.type-select,
.status-select {
  width: 180px;
}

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

.search-btn,
.add-btn,
.refresh-btn {
  border-radius: 8px;
  font-weight: 500;
  padding: 8px 18px;
  height: 34px;
}

.search-btn .el-icon,
.add-btn .el-icon {
  margin-right: 6px;
}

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

.item-cell {
  display: flex;
  align-items: center;
  gap: 12px;
}

.item-icon {
  width: 44px;
  height: 44px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.icon-coupon {
  background: var(--status-danger-soft);
  color: var(--text-danger);
}

.icon-product {
  background: var(--status-warning-soft);
  color: var(--text-brand);
}

.item-main {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.item-name {
  font-weight: 600;
  color: var(--gray-900);
  font-size: 15px;
}

.item-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.muted-text {
  color: var(--text-secondary);
  font-size: 13px;
}

.points-cell {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  color: var(--text-brand);
  font-size: 18px;
  font-weight: 800;
}

.stock-cell {
  display: inline-flex;
  flex-direction: column;
  gap: 4px;
  text-align: left;
}

.stock-item {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  font-size: 12px;
}

.stock-label {
  color: var(--text-secondary);
}

.stock-val {
  color: var(--gray-700);
  font-weight: 600;
}

.low-stock {
  color: var(--text-danger);
}

.time-cell {
  display: inline-flex;
  flex-direction: column;
  gap: 6px;
  text-align: left;
}

.time-row {
  font-size: 13px;
  color: var(--gray-700);
  font-family: monospace;
  display: flex;
  align-items: center;
  gap: 6px;
}

.time-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
}

.time-dot.start {
  background-color: var(--success);
}

.time-dot.end {
  background-color: var(--danger);
}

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
  width: 6px;
  height: 6px;
  border-radius: 50%;
}

.dot-success {
  background-color: var(--success);
}

.dot-warning {
  background-color: var(--warning);
}

.dot-info {
  background-color: var(--gray-400);
}

.dot-danger {
  background-color: var(--danger);
}

.row-actions {
  display: flex;
  align-items: center;
  justify-content: center;
}

.action-btn {
  font-weight: 600;
}

.action-divider {
  margin: 0 4px;
}

.empty-state {
  padding: 50px 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  color: var(--text-secondary);
}

.empty-icon {
  font-size: 48px;
  margin-bottom: 12px;
  opacity: 0.5;
}

.empty-text {
  font-size: 15px;
}

.pagination-container {
  margin-top: 24px;
  display: flex;
  justify-content: flex-end;
  align-items: center;
}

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

.flex-1 {
  flex: 1;
}

.full-width {
  width: 100%;
}

.wide-number {
  width: 220px;
}

.exchange-form :deep(.el-form-item__label) {
  font-weight: 600;
  color: var(--gray-700);
}

.item-trailing-hint {
  margin-left: 12px;
  color: var(--text-secondary);
  font-size: 13px;
}

.mini-hint {
  color: var(--text-secondary);
  font-size: 12px;
  line-height: 1.2;
  margin-top: 4px;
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

.cancel-btn,
.save-btn {
  border-radius: 8px;
  padding: 8px 20px;
  font-weight: 500;
}

@media (max-width: 720px) {
  .toolbar,
  .filter-group,
  .action-group,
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
