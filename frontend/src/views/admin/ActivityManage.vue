<template>
  <div class="console-page admin-polish activity-manage-page">
    <ConsolePageHeader title="满减活动管理" description="配置平台级满减策略、阶梯规则与活动有效期" :icon="Promotion" />

    <el-card class="main-card" shadow="never">
      <!-- 搜索与工具栏 -->
      <div class="toolbar">
        <div class="filter-group">
          <el-input v-model="query.name" aria-label="搜索满减活动名称" placeholder="输入活动名称进行检索..." clearable class="filter-item search-input" @keyup.enter="handleSearch">
            <template #prefix>
              <el-icon><Search /></el-icon>
            </template>
          </el-input>

          <el-select v-model="query.runtimeStatus" aria-label="筛选满减活动状态" placeholder="全部状态" clearable class="filter-item status-select" @change="handleSearch">
            <el-option label="未开始" value="NOT_STARTED" />
            <el-option label="活动进行中" value="RUNNING" />
            <el-option label="已结束" value="ENDED" />
            <el-option label="已归档/禁用" value="DISABLED" />
          </el-select>
          
          <el-button class="search-btn" @click="handleSearch">
            检索活动
          </el-button>
        </div>

        <div class="action-group">
          <el-button @click="handleSearch" plain class="refresh-btn">
            刷新
          </el-button>
          <el-button type="primary" class="add-btn" @click="handleCreate">
            <el-icon><Plus /></el-icon>
            新建活动
          </el-button>
        </div>
      </div>

      <!-- 数据表格 -->
      <p class="table-scroll-hint">表格可左右滑动查看完整信息与操作</p>
      <AsyncState v-if="loading || loadError" :loading="loading" :error="loadError" title="满减活动加载失败" @retry="loadData" />
      <el-table v-else :data="activityList" class="data-table"
                header-cell-class-name="table-header-cell"
                :row-style="{ height: '68px' }">
        
        <el-table-column label="活动名称及说明" min-width="240">
          <template #default="{ row }">
            <div class="activity-cell">
              <div class="activity-icon"><el-icon><Present /></el-icon></div>
              <div class="activity-info">
                <div class="activity-name">{{ row.name }}</div>
                <div class="activity-desc" :title="row.description">{{ row.description || '无补充文字说明' }}</div>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="应用范围" width="120" align="center">
          <template #default="{ row }">
            <el-tag :type="row.merchantId ? 'warning' : 'danger'" effect="light" size="small" class="scope-tag" round>
              {{ row.merchantId ? '特定商户' : '全平台通用' }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column prop="rules" label="阶梯满减规则" min-width="200">
          <template #default="{ row }">
            <div class="rules-cell">
              <div class="rule-chips">
                <span class="rule-chip" v-for="(rule, index) in parseRules(row.rules)" :key="index">
                  满 <span class="num">{{ rule.threshold }}</span> 减 <span class="num red">{{ rule.reduce }}</span>
                </span>
                <span v-if="!row.rules || row.rules === '[]'" class="no-rule">未配置规则</span>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="活动生效周期" width="160" align="center">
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
              <el-button link type="primary" class="action-btn" @click="handleEdit(row)">编辑</el-button>
              <el-divider direction="vertical" class="action-divider" />
              <el-button
                link
                type="danger"
                class="action-btn"
                :loading="deletingId === row.id"
                :disabled="deletingId !== null"
                @click="handleDelete(row.id)"
              >撤销活动</el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty description="暂无满减活动" :image-size="72" />
        </template>
      </el-table>

      <div class="pagination-container" v-if="!loading && !loadError && (total > 0 || activityList.length > 0)">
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

    <!-- 创建/编辑弹窗（基于 AppDialog 重构） -->
    <AppDialog
      class="admin-polish-dialog"
      v-model="dialogVisible"
      :title="isEdit ? '变动活动配置' : '发布新满减活动'"
      :subtitle="isEdit ? '调整活动满减阶梯、投放时间与归属商户' : '配置平台或商户满减阶梯与排期'"
      :icon="Present"
      width="680px"
      confirm-text="保存配置并发布"
      :confirm-loading="saving"
      :close-disabled="saving"
      @confirm="handleSubmit"
      @cancel="dialogVisible = false"
    >
      <el-form :model="form" label-width="110px" class="activity-form" label-position="left">
        <div class="form-section-title">活动基础信息</div>
        <el-form-item label="活动名称" required>
          <el-input v-model="form.name" placeholder="例如：夏日狂欢全场满减" />
        </el-form-item>
        
        <el-form-item label="活动描述">
          <el-input v-model="form.description" type="textarea" :rows="3" placeholder="填写活动对客展示文案或内部备注说明..." resize="none" />
        </el-form-item>
        
        <el-form-item label="应用归属方">
          <el-select v-model="form.merchantId" placeholder="选择归属商户 (留空代表平台通用规则)" class="full-width" clearable>
            <el-option label="平台级通用活动" :value="null" />
            <!-- 可以后续添加商户列表 -->
          </el-select>
        </el-form-item>

        <el-divider border-style="dashed" />
        
        <div class="form-section-title">
            阶梯满减规则
            <span class="title-sub">(支持配置多级满减)</span>
        </div>
        <div class="rules-container">
          <div v-for="(rule, index) in rulesList" :key="index" class="rule-card">
            <div class="rule-index">阶梯 {{ index + 1 }}</div>
            <div class="rule-inputs">
              <span class="rule-label">消费满</span>
              <el-input-number v-model="rule.threshold" :min="0" :precision="2" controls-position="right" class="rule-num-input" />
              <span class="rule-label">元，立减</span>
              <el-input-number v-model="rule.reduce" :min="0" :precision="2" controls-position="right" class="rule-num-input" />
              <span class="rule-label">元</span>
            </div>
            <el-button
              type="danger"
              plain
              circle
              :icon="Delete"
              class="rule-del-btn"
              :disabled="rulesList.length <= 1"
              :aria-label="`删除第 ${index + 1} 条阶梯规则`"
              @click="removeRule(index)"
            />
          </div>
          
          <el-button dashed plain class="add-rule-btn" @click="addRule">
            <el-icon><Plus /></el-icon>
            追加满减阶梯
          </el-button>
        </div>

        <el-divider border-style="dashed" />
        <div class="form-section-title">活动生失效时间</div>

        <el-form-item label="运营排期" required>
          <div class="date-picker-group">
            <el-date-picker
              v-model="form.startTime"
              type="datetime"
              format="YYYY-MM-DD HH:mm:ss"
              value-format="YYYY-MM-DD HH:mm:ss"
              placeholder="开档时间"
              class="full-width"
            />
            <span class="date-separator">至</span>
            <el-date-picker
              v-model="form.endTime"
              type="datetime"
              format="YYYY-MM-DD HH:mm:ss"
              value-format="YYYY-MM-DD HH:mm:ss"
              placeholder="撤档时间"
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
import { Delete, Plus, Present, Promotion, Search } from '@element-plus/icons-vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { getActivityList, createActivity, updateActivity, deleteActivity } from '@/api/marketing'
import { useTableQuery } from '@/composables/useTableQuery'

const saving = ref(false)
const deletingId = ref(null)

const {
  query,
  records: activityList,
  total,
  loading,
  loadError,
  loadData,
  handleSearch,
  handleSizeChange,
  handlePageChange
} = useTableQuery(getActivityList, {
  filters: { name: '', runtimeStatus: '' },
  errorMessage: '活动列表加载失败',
  onError: (message) => ElMessage.error(message)
})

const dialogVisible = ref(false)
const isEdit = ref(false)
const editId = ref(null)

const form = ref({
  name: '',
  description: '',
  rules: '',
  merchantId: null,
  startTime: '',
  endTime: ''
})

const rulesList = ref([{ threshold: 50, reduce: 5 }])

const formatTime = (time) => {
  if (!time) return '-'
  return String(time).replace('T', ' ').slice(0, 16)
}

const normalizeDateStr = (val) => {
  if (!val) return ''
  return String(val).replace('T', ' ').slice(0, 19)
}

const parseRules = (rules) => {
  if (!rules) return []
  try {
    const arr = JSON.parse(rules)
    return Array.isArray(arr) ? arr : []
  } catch {
    return []
  }
}

const runtimeStatusMap = {
  NOT_STARTED: { label: '未开始', type: 'warning', dotClass: 'dot-warning' },
  RUNNING: { label: '活动进行中', type: 'success', dotClass: 'dot-success' },
  ENDED: { label: '已结束', type: 'info', dotClass: 'dot-info' },
  DISABLED: { label: '已归档/禁用', type: 'info', dotClass: 'dot-info' }
}

const getRuntimeStatusMeta = (row) => {
  return runtimeStatusMap[row.runtimeStatus] || runtimeStatusMap.DISABLED
}

const addRule = () => {
  rulesList.value.push({ threshold: 0, reduce: 0 })
}

const removeRule = (index) => {
  rulesList.value.splice(index, 1)
}

const handleCreate = () => {
  isEdit.value = false
  editId.value = null
  form.value = {
    name: '',
    description: '',
    rules: '',
    merchantId: null,
    startTime: '',
    endTime: ''
  }
  rulesList.value = [{ threshold: 50, reduce: 5 }]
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
  try {
    rulesList.value = JSON.parse(row.rules)
  } catch {
    rulesList.value = [{ threshold: 50, reduce: 5 }]
  }
  if (!rulesList.value || rulesList.value.length === 0) {
      rulesList.value = [{ threshold: 0, reduce: 0 }]
  }
  dialogVisible.value = true
}

const handleSubmit = async () => {
  if (!form.value.name || !form.value.startTime || !form.value.endTime) {
      ElMessage.warning('名称与生失效时间不能为空')
      return
  }
  
  if (rulesList.value.length === 0) {
      ElMessage.warning('请至少配置一项满减规则')
      return
  }

  saving.value = true
  try {
    const data = {
      ...form.value,
      startTime: normalizeDateStr(form.value.startTime),
      endTime: normalizeDateStr(form.value.endTime),
      rules: JSON.stringify(rulesList.value)
    }
    if (isEdit.value) {
      await updateActivity(editId.value, data)
      ElMessage.success('活动信息已更新')
    } else {
      await createActivity(data)
      ElMessage.success('满减活动创设成功')
    }
    dialogVisible.value = false
    loadData()
  } catch (e) {
    ElMessage.error(e.message || '操作异常中断')
  } finally {
    saving.value = false
  }
}

const handleDelete = async (id) => {
  if (deletingId.value !== null) return
  try {
    await ElMessageBox.confirm('这会导致正在享受优惠的用户活动中断，确认要撤销吗？', '销毁确认', { 
        type: 'error',
        customClass: 'admin-polish-dialog',
        confirmButtonText: '极其确定',
        cancelButtonText: '取消操作',
        confirmButtonClass: 'el-button--danger'
    })
    deletingId.value = id
    await deleteActivity(id)
    ElMessage.success('活动已从平台撤销')
    await loadData()
  } catch (e) {
    if (e !== 'cancel') {
      ElMessage.error(e.message || '撤销操作失败')
    }
  } finally {
    deletingId.value = null
  }
}
</script>

<style scoped>
.activity-manage-page {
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

.search-input { width: 280px; }
.status-select { width: 180px; }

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

/* Table styles */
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

.activity-cell {
    display: flex;
    align-items: center;
    gap: 12px;
}

.activity-icon {
    width: 44px;
    height: 44px;
    border-radius: 10px;
    display: flex;
    align-items: center;
    justify-content: center;
    font-size: 22px;
    flex-shrink: 0;
    background: var(--status-warning-soft);
    color: var(--text-brand);
}

.activity-info {
    display: flex;
    flex-direction: column;
    gap: 4px;
}

.activity-name {
    font-weight: 600;
    color: var(--text-primary);
    font-size: 15px;
}

.activity-desc {
    font-size: 13px;
    color: var(--text-secondary);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    max-width: 200px;
}

.scope-tag {
    font-weight: 600;
    border: none;
}

.rules-cell {
    display: flex;
    flex-direction: column;
}

.rule-chips {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
}

.rule-chip {
    background: var(--status-danger-soft);
    border: 1px solid var(--status-danger-border);
    color: var(--text-danger);
    font-size: 12px;
    padding: 3px 8px;
    border-radius: 4px;
    white-space: nowrap;
}

.rule-chip .num {
    font-weight: 700;
    font-size: 13px;
    font-family: monospace;
}
.rule-chip .red { color: var(--text-danger); }

.no-rule {
    color: var(--text-secondary);
    font-size: 12px;
    font-style: italic;
}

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

.row-actions {
    display: flex;
    align-items: center;
    justify-content: center;
}

.action-btn { font-weight: 600; }
.action-divider { margin: 0 4px; }

.pagination-container {
    margin-top: 24px;
    display: flex;
    justify-content: flex-end;
    align-items: center;
}

/* Dialog & Rule Form Styling */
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
.form-section-title.title-sub {
    font-size: 12px; color: var(--text-secondary); font-weight: normal; margin-left: 6px;
}
.form-section-title::before {
    content: '';
    display: block;
    width: 4px;
    height: 14px;
    background: var(--brand-500);
    border-radius: 2px;
}

.rules-container {
    background: var(--surface, #ffffff);
    border: 1px solid var(--border-default, #e5e6eb);
    border-radius: var(--radius-lg, 12px);
    padding: 16px;
    margin-bottom: 24px;
    display: flex;
    flex-direction: column;
    gap: 12px;
}

.rule-card {
    display: flex;
    align-items: center;
    background: var(--surface, #ffffff);
    border: 1px solid var(--border-default, #e5e6eb);
    border-radius: var(--radius-md, 10px);
    padding: 10px 14px;
    gap: 12px;
    transition: all var(--duration-fast, 0.15s) ease;
}
.rule-card:hover {
    border-color: var(--border-strong, #c9cdd4);
    box-shadow: 0 2px 8px rgba(0, 0, 0, 0.04);
}

.rule-index {
    font-size: 12px;
    font-weight: 600;
    color: var(--text-brand);
    background: var(--brand-50, #fff8f2);
    border: 1px solid color-mix(in srgb, var(--brand-500) 20%, transparent);
    padding: 2px 8px;
    border-radius: var(--radius-full, 999px);
    flex-shrink: 0;
}

.rule-inputs {
    flex: 1;
    display: flex;
    align-items: center;
    gap: 8px;
    flex-wrap: wrap;
}

.rule-label {
    font-size: 13px;
    color: var(--gray-700, #4e5969);
    white-space: nowrap;
}
.rule-num-input {
    width: 120px;
}

.rule-del-btn {
    width: 32px;
    height: 32px;
    min-height: 32px;
    font-size: 14px;
    flex-shrink: 0;
    margin-left: auto;
    display: inline-flex;
    align-items: center;
    justify-content: center;
}

.add-rule-btn {
    align-self: flex-start;
    border-style: dashed;
    margin-top: 4px;
    border-radius: var(--radius-md, 8px);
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

.full-width { width: 100%; }
.activity-form :deep(.el-form-item__label) {
    font-weight: 600;
    color: var(--gray-700);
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
    .status-select {
        width: 100%;
    }

    .toolbar,
    .filter-group,
    .action-group {
        align-items: stretch;
        flex-direction: column;
    }

    .rule-card,
    .rule-inputs,
    .date-picker-group {
        align-items: stretch;
        flex-direction: column;
    }

    .rule-num-input,
    .date-picker-group :deep(.el-date-editor) {
        width: 100%;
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
