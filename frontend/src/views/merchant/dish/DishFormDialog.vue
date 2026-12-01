<template>
  <AppDialog
    class="merchant-polish-dialog"
    v-model="visible"
    :title="form.id ? '编辑菜品' : '新增菜品'"
    :subtitle="form.id ? '更新商品价格、多规格组合与在售状态' : '录入新菜品、配置规格组与 SKU 价格'"
    :icon="KnifeFork"
    width="920px"
    show-fullscreen
    :confirm-loading="saving"
    confirm-text="保存菜品"
    @confirm="handleSave"
    @cancel="closeForm"
  >
    <el-form
      ref="dishFormRef"
      :model="form"
      :rules="rules"
      label-width="90px"
      label-position="left"
      class="dish-form"
    >
      <el-form-item label="归属店铺" prop="merchantId">
        <el-select v-model="form.merchantId" placeholder="请选择店铺" class="full-width" disabled>
          <el-option v-for="shop in shops" :key="shop.id" :label="shop.shopName" :value="shop.id" />
        </el-select>
      </el-form-item>

      <div class="form-row">
        <el-form-item label="菜品名称" prop="name" class="flex-1">
          <el-input v-model="form.name" placeholder="请输入菜品名称" />
        </el-form-item>
        <el-form-item label="所属分类" prop="categoryId" class="flex-1">
          <el-select v-model="form.categoryId" placeholder="请选择菜品分类" class="full-width" clearable>
            <el-option v-for="cat in categories" :key="cat.id" :label="cat.name" :value="cat.id" />
          </el-select>
        </el-form-item>
      </div>

      <el-form-item label="菜品图片" prop="image">
        <div class="dish-upload-row">
          <el-input v-model="form.image" placeholder="请输入图片 URL 链接" style="flex:1" />
          <el-upload
            :show-file-list="false"
            accept="image/*"
            :before-upload="handleDishImageUpload"
          >
            <el-button type="primary" plain :loading="uploading">
              <el-icon><UploadFilled /></el-icon>&nbsp;上传图片
            </el-button>
          </el-upload>
        </div>

        <!-- 实时预览 -->
        <div class="dish-preview-area">
          <div v-if="form.image" class="dish-preview-wrapper">
            <img
              :src="resolveImageUrl(form.image)"
              class="dish-preview-img"
              alt="预览"
              width="100"
              height="100"
              @load="previewOk = true; previewFail = false"
              @error="previewFail = true; previewOk = false"
            />
            <div v-if="previewOk" class="dish-preview-badge ok"><el-icon><CircleCheck /></el-icon>可正常显示</div>
            <div v-if="previewFail" class="dish-preview-badge fail"><el-icon><WarningFilled /></el-icon>无法显示</div>
          </div>
          <div v-else class="dish-preview-placeholder">
            <el-icon class="preview-placeholder-icon"><KnifeFork /></el-icon>
            <span>输入地址或上传后自动预览</span>
          </div>
        </div>
      </el-form-item>

      <div class="form-row">
        <el-form-item label="当前售价" prop="price" class="flex-1">
          <el-input-number v-model="form.price" :min="0" :precision="2" controls-position="right" class="full-width" />
        </el-form-item>
        <el-form-item label="原始价格" prop="originalPrice" class="flex-1">
          <el-input-number v-model="form.originalPrice" :min="0" :precision="2" controls-position="right" class="full-width" />
        </el-form-item>
      </div>

      <el-form-item label="当前库存" prop="stock">
        <el-input-number v-model="form.stock" :min="0" :step="1" controls-position="right" style="width: 50%" />
      </el-form-item>

      <el-form-item label="每件包装费" prop="packagingFee">
        <div class="full-width">
          <el-input-number v-model="form.packagingFee" :min="0" :max="99999999.99" :precision="2" controls-position="right" style="width: 50%" />
          <div class="form-section-desc">按购买件数计算；SKU 可单独设置，填 0 表示免收</div>
        </div>
      </el-form-item>

      <el-divider border-style="dashed" />

      <div class="form-section-header">
        <div>
          <div class="form-section-title">规格组</div>
          <div class="form-section-desc">适合大份/小份、辣度、加料等组合；不需要规格时可留空</div>
        </div>
        <el-button type="primary" plain class="section-action-btn" @click="addSpecGroup">
          <el-icon><Plus /></el-icon>
          添加规格组
        </el-button>
      </div>

      <div v-if="form.specGroups.length === 0" class="spec-empty">
        <el-icon><Document /></el-icon>
        <span>当前为单规格菜品，用户下单时直接按基础价格和库存加入购物车</span>
      </div>

      <div v-for="(group, groupIndex) in form.specGroups" :key="groupIndex" class="spec-editor-card">
        <div class="spec-editor-head">
          <el-input v-model="group.name" placeholder="规格组名称，例如：规格、辣度" class="spec-name-input" />
          <el-input-number v-model="group.sortOrder" :min="0" controls-position="right" class="sort-input" />
          <el-button
            type="danger"
            plain
            class="icon-action-btn"
            :aria-label="`删除规格组 ${group.name || groupIndex + 1}`"
            @click="removeSpecGroup(groupIndex)"
          >
            <el-icon><Delete /></el-icon>
          </el-button>
        </div>
        <div class="option-list">
          <div v-for="(option, optionIndex) in group.options" :key="optionIndex" class="option-item">
            <el-input v-model="option.name" placeholder="选项名称，例如：大份" />
            <el-input-number v-model="option.sortOrder" :min="0" controls-position="right" class="option-sort" />
            <el-button
              type="danger"
              plain
              class="icon-action-btn"
              :aria-label="`删除规格选项 ${option.name || optionIndex + 1}`"
              @click="removeSpecOption(groupIndex, optionIndex)"
            >
              <el-icon><Delete /></el-icon>
            </el-button>
          </div>
          <el-button plain class="add-option-btn" @click="addSpecOption(groupIndex)">
            <el-icon><Plus /></el-icon>
            添加选项
          </el-button>
        </div>
      </div>

      <div class="form-section-header sku-section-header">
        <div>
          <div class="form-section-title">SKU 价格库存</div>
          <div class="form-section-desc">SKU 唯一键需与规格组合一致；可一键按规格组生成后再调整价格库存</div>
        </div>
        <div class="sku-actions">
          <el-button plain class="section-action-btn" @click="addSkuRow">
            <el-icon><Plus /></el-icon>
            手动添加
          </el-button>
          <el-button type="primary" plain class="section-action-btn" @click="handleGenerateSkus">
            <el-icon><Refresh /></el-icon>
            一键生成 SKU
          </el-button>
        </div>
      </div>

      <el-table v-if="form.skus.length > 0" :data="form.skus" size="small" border class="sku-table" max-height="280">
        <el-table-column label="SKU 唯一键" min-width="210">
          <template #default="{ row }">
            <el-input v-model="row.skuKey" placeholder="规格=大份;辣度=微辣" />
          </template>
        </el-table-column>
        <el-table-column label="展示名称" min-width="160">
          <template #default="{ row }">
            <el-input v-model="row.skuName" placeholder="大份 / 微辣" />
          </template>
        </el-table-column>
        <el-table-column label="售价" width="130">
          <template #default="{ row }">
            <el-input-number v-model="row.price" :min="0" :precision="2" controls-position="right" class="table-number" />
          </template>
        </el-table-column>
        <el-table-column label="原价" width="130">
          <template #default="{ row }">
            <el-input-number v-model="row.originalPrice" :min="0" :precision="2" controls-position="right" class="table-number" />
          </template>
        </el-table-column>
        <el-table-column label="上架" width="90" align="center">
          <template #default="{ row }">
            <el-switch v-model="row.status" :active-value="1" :inactive-value="0" />
          </template>
        </el-table-column>
        <el-table-column label="每件包装费" width="175">
          <template #default="{ row }">
            <el-checkbox :model-value="row.packagingFee == null" @change="row.packagingFee = $event ? null : Number(form.packagingFee || 0)">继承菜品</el-checkbox>
            <el-input-number v-if="row.packagingFee != null" v-model="row.packagingFee" :min="0" :max="99999999.99" :precision="2" controls-position="right" class="table-number" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="80" align="center">
          <template #default="{ $index }">
            <el-button link type="danger" @click="removeSkuRow($index)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div v-else class="spec-empty">
        <el-icon><Goods /></el-icon>
        <span>暂无 SKU，保存后将按基础价格和库存售卖</span>
      </div>

      <el-divider border-style="dashed" />

      <el-form-item label="菜品描述" prop="description">
        <el-input v-model="form.description" type="textarea" :rows="3" placeholder="添加一些诱人的菜品描述..." resize="none" />
      </el-form-item>
    </el-form>
  </AppDialog>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import AppDialog from '@/components/common/AppDialog.vue'
import {
  CircleCheck,
  Delete,
  Document,
  Goods,
  KnifeFork,
  Plus,
  Refresh,
  UploadFilled,
  WarningFilled
} from '@element-plus/icons-vue'
import { saveDish } from '@/api/dish'
import { authFetch } from '@/utils/authSession'
import { generateSkuRows, normalizeSkuSavePayload } from '@/utils/dishSku'

const props = defineProps({
  modelValue: {
    type: Boolean,
    default: false
  },
  shops: {
    type: Array,
    default: () => []
  },
  categories: {
    type: Array,
    default: () => []
  },
  merchantId: {
    type: [Number, String],
    default: null
  },
  dishData: {
    type: Object,
    default: null
  }
})

const emit = defineEmits(['update:modelValue', 'saved'])

const visible = computed({
  get: () => props.modelValue,
  set: (val) => emit('update:modelValue', val)
})

const dishFormRef = ref(null)
const saving = ref(false)
const uploading = ref(false)
const previewOk = ref(false)
const previewFail = ref(false)

const rules = reactive({
  merchantId: [{ required: true, message: '请选择店铺', trigger: 'change' }],
  name: [{ required: true, message: '请输入菜品名称', trigger: 'blur' }],
  price: [{ required: true, message: '请输入售价', trigger: 'blur' }],
  packagingFee: [{ required: true, message: '请输入包装费，无费用请填 0', trigger: 'change' }],
  stock: [{ required: true, message: '请输入库存数量', trigger: 'blur' }]
})

const form = reactive({
  id: null,
  merchantId: null,
  categoryId: null,
  name: '',
  image: '',
  price: 0,
  packagingFee: 0,
  originalPrice: null,
  stock: 0,
  description: '',
  specGroups: [],
  skus: []
})

const cloneSpecGroups = (groups = []) => {
  return (groups || []).map((group, groupIndex) => ({
    id: group.id || null,
    name: group.name || '',
    sortOrder: group.sortOrder ?? groupIndex,
    options: (group.options || []).map((option, optionIndex) => ({
      id: option.id || null,
      name: option.name || '',
      sortOrder: option.sortOrder ?? optionIndex
    }))
  }))
}

const cloneSkus = (skus = []) => {
  return (skus || []).map((sku) => ({
    id: sku.id || sku.skuId || null,
    skuKey: sku.skuKey || '',
    skuName: sku.skuName || '',
    price: Number(sku.price || 0),
    packagingFee: sku.packagingFee == null ? null : Number(sku.packagingFee),
    originalPrice: sku.originalPrice == null ? null : Number(sku.originalPrice),
    status: sku.status ?? 1
  }))
}

const resetForm = () => {
  form.id = null
  form.merchantId = props.merchantId
  form.categoryId = null
  form.name = ''
  form.image = ''
  form.price = 0
  form.packagingFee = 0
  form.originalPrice = null
  form.stock = 0
  form.description = ''
  form.specGroups = []
  form.skus = []
  previewOk.value = false
  previewFail.value = false
}

watch(
  () => props.modelValue,
  (val) => {
    if (val) {
      if (props.dishData) {
        const item = props.dishData
        form.id = item.id
        form.merchantId = item.merchantId || props.merchantId
        form.categoryId = item.categoryId
        form.name = item.name
        form.image = item.image
        form.price = Number(item.price)
        form.packagingFee = Number(item.packagingFee ?? 0)
        form.originalPrice = item.originalPrice == null ? null : Number(item.originalPrice)
        form.stock = item.stock
        form.description = item.description
        form.specGroups = cloneSpecGroups(item.specGroups || [])
        form.skus = cloneSkus(item.skus || [])
        previewOk.value = !!item.image
        previewFail.value = false
      } else {
        resetForm()
      }
    }
  }
)

const resolveImageUrl = (url) => {
  if (!url) return ''
  return url
}

const handleDishImageUpload = async (file) => {
  uploading.value = true
  try {
    const fd = new FormData()
    fd.append('file', file)
    const res = await authFetch('/api/upload/image', {
      method: 'POST',
      body: fd
    })
    const data = await res.json()
    if (data.code === 200) {
      form.image = data.data
      previewOk.value = true
      previewFail.value = false
      ElMessage.success('图片上传成功')
    } else {
      ElMessage.error(data.message || '上传失败')
    }
  } catch {
    ElMessage.error('上传失败，请检查网络')
  } finally {
    uploading.value = false
  }
  return false
}

const addSpecGroup = () => {
  form.specGroups.push({
    id: null,
    name: '',
    sortOrder: form.specGroups.length,
    options: [{ id: null, name: '', sortOrder: 0 }]
  })
}

const removeSpecGroup = (groupIndex) => {
  form.specGroups.splice(groupIndex, 1)
}

const addSpecOption = (groupIndex) => {
  const group = form.specGroups[groupIndex]
  if (!group) return
  group.options.push({
    id: null,
    name: '',
    sortOrder: group.options.length
  })
}

const removeSpecOption = (groupIndex, optionIndex) => {
  const group = form.specGroups[groupIndex]
  if (!group) return
  group.options.splice(optionIndex, 1)
}

const addSkuRow = () => {
  form.skus.push({
    id: null,
    skuKey: '',
    skuName: '',
    price: Number(form.price || 0),
    packagingFee: null,
    originalPrice: form.originalPrice == null ? null : Number(form.originalPrice),
    stock: Number(form.stock || 0),
    status: 1
  })
}

const removeSkuRow = (index) => {
  form.skus.splice(index, 1)
}

const handleGenerateSkus = () => {
  const rows = generateSkuRows(form.specGroups, form.skus, {
    price: Number(form.price || 0),
    originalPrice: form.originalPrice == null ? null : Number(form.originalPrice)
  })
  if (rows.length === 0) {
    ElMessage.warning('请先填写规格组和规格选项')
    return
  }
  form.skus = rows
  ElMessage.success(`已生成 ${rows.length} 个 SKU`)
}

const validateSkuForm = () => {
  const hasSpecs = form.specGroups.some(
    (group) => group.name && group.options?.some((option) => option.name)
  )
  const hasSkus = form.skus.some((sku) => sku.skuKey || sku.skuName)
  if (hasSpecs && !hasSkus) {
    ElMessage.warning('已填写规格组，请生成或填写对应 SKU')
    return false
  }
  if (hasSkus) {
    const invalid = form.skus.some(
      (sku) => !sku.skuKey || !sku.skuName || Number(sku.price || 0) <= 0
    )
    if (invalid) {
      ElMessage.warning('请完整填写 SKU 唯一键、展示名称和售价')
      return false
    }
  }
  return true
}

const closeForm = () => {
  visible.value = false
  resetForm()
}

const handleSave = async () => {
  if (!dishFormRef.value) return
  try {
    const valid = await dishFormRef.value.validate()
    if (!valid) return
    if (!validateSkuForm()) return
    saving.value = true
    const payload = normalizeSkuSavePayload({
      ...form,
      originalPrice: form.originalPrice === null ? null : Number(form.originalPrice)
    })
    const res = await saveDish(payload)
    if (res.code === 200) {
      ElMessage.success(res.message || '保存成功')
      closeForm()
      emit('saved')
    } else {
      ElMessage.error(res.message || '保存失败')
    }
  } catch (error) {
    if (error !== false) {
      ElMessage.error(error?.message || '保存失败')
    }
  } finally {
    saving.value = false
  }
}
</script>

<style scoped lang="scss">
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

.dish-upload-row {
  display: flex;
  gap: 10px;
  align-items: center;
  width: 100%;
}

.dish-preview-area {
  margin-top: 10px;
}

.dish-preview-wrapper {
  position: relative;
  display: inline-block;
}

.dish-preview-img {
  width: 100px;
  height: 100px;
  object-fit: cover;
  border-radius: 8px;
  border: 1px solid var(--border-default);
  display: block;
}

.dish-preview-badge {
  position: absolute;
  bottom: -10px;
  left: 50%;
  transform: translateX(-50%);
  white-space: nowrap;
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 999px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.dish-preview-badge.ok {
  background: var(--status-success-soft);
  color: var(--text-success);
  border: 1px solid color-mix(in srgb, var(--success) 24%, var(--border-default));
}

.dish-preview-badge.fail {
  background: var(--status-danger-soft);
  color: var(--text-danger);
  border: 1px solid var(--status-danger-border);
}

.dish-preview-placeholder {
  width: 100px;
  height: 100px;
  border-radius: 8px;
  border: 1px dashed var(--border-default);
  background: var(--surface-soft);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  color: var(--text-secondary);
  font-size: 12px;
}

.preview-placeholder-icon {
  font-size: 28px;
}

.form-section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

.form-section-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--gray-900);
}

.form-section-desc {
  font-size: 12px;
  color: var(--text-secondary);
  margin-top: 2px;
}

.section-action-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.spec-empty {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 16px;
  background: var(--surface-soft);
  border: 1px dashed var(--border-default);
  border-radius: 8px;
  color: var(--text-secondary);
  font-size: 13px;
  margin-bottom: 14px;
}

.spec-editor-card {
  padding: 14px;
  border: 1px solid var(--border-default);
  border-radius: 8px;
  margin-bottom: 12px;
  background: var(--surface-raised);
}

.spec-editor-head {
  display: flex;
  gap: 10px;
  margin-bottom: 12px;
}

.spec-name-input {
  flex: 1;
}

.sort-input,
.option-sort {
  width: 120px;
}

.icon-action-btn {
  width: 44px;
  min-width: 44px;
  min-height: 44px;
  padding: 0;
}

.option-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-left: 18px;
  border-left: 2px solid var(--border-default);
}

.option-item {
  display: flex;
  gap: 10px;
  align-items: center;
}

.option-item .el-input {
  flex: 1;
}

.add-option-btn {
  align-self: flex-start;
}

.sku-actions {
  display: flex;
  gap: 8px;
}

.sku-table {
  margin-bottom: 14px;
  border-radius: 8px;
  overflow: hidden;
}

.table-number {
  width: 100%;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

.cancel-btn,
.save-btn {
  border-radius: 6px;
  padding: 8px 20px;
}

@media (max-width: 900px) {
  .form-row,
  .dish-upload-row {
    align-items: stretch;
    flex-direction: column;
  }

  .sort-input,
  .option-sort {
    width: 100%;
  }
}
</style>
