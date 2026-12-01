<template>
  <AppDialog
    class="merchant-polish-dialog"
    v-model="visible"
    title="菜品分类管理"
    subtitle="维护当前店铺菜品所属的业务分类与排序权重"
    :icon="Folder"
    width="640px"
    :show-footer="false"
  >
    <div class="category-toolbar">
      <el-input v-model="categoryForm.name" placeholder="输入分类名称" class="cat-input" />
      <el-input-number
        v-model="categoryForm.sortOrder"
        :min="0"
        controls-position="right"
        placeholder="排序号"
        class="cat-sort"
      />
      <el-button
        type="primary"
        class="cat-save-btn"
        :loading="categorySaving"
        :disabled="categorySaving"
        @click="handleSaveCategory"
      >
        {{ categoryForm.id ? '更新分类' : '添加分类' }}
      </el-button>
      <el-button v-if="categoryForm.id" @click="resetCategoryForm" plain>取消编辑</el-button>
    </div>

    <el-table
      :data="categories"
      border
      class="category-table"
      header-cell-class-name="dish-table-header"
    >
      <el-table-column prop="name" label="分类名称" />
      <el-table-column prop="sortOrder" label="排序权重" width="100" align="center">
        <template #default="{ row }">
          <el-tag type="info" size="small" effect="plain">{{ row.sortOrder }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="160" align="center">
        <template #default="{ row }">
          <el-button link type="primary" @click="editCategory(row)">编辑</el-button>
          <el-divider direction="vertical" />
          <el-button
            link
            type="danger"
            :loading="categoryDeletingId === row.id"
            :disabled="categoryDeletingId !== null"
            @click="handleDeleteCategory(row.id)"
          >
            删除
          </el-button>
        </template>
      </el-table-column>

      <template #empty>
        <div class="empty-state-mini">
          <el-icon class="empty-icon-mini"><Folder /></el-icon>
          <span>暂无分类</span>
        </div>
      </template>
    </el-table>
  </AppDialog>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppDialog from '@/components/common/AppDialog.vue'
import { Folder } from '@element-plus/icons-vue'
import { deleteDishCategory, saveDishCategory } from '@/api/dish'

const props = defineProps({
  modelValue: {
    type: Boolean,
    default: false
  },
  merchantId: {
    type: [Number, String],
    default: null
  },
  categories: {
    type: Array,
    default: () => []
  }
})

const emit = defineEmits(['update:modelValue', 'refresh'])

const visible = computed({
  get: () => props.modelValue,
  set: (val) => emit('update:modelValue', val)
})

const categorySaving = ref(false)
const categoryDeletingId = ref(null)

const categoryForm = reactive({
  id: null,
  merchantId: null,
  name: '',
  sortOrder: 0
})

const resetCategoryForm = () => {
  categoryForm.id = null
  categoryForm.merchantId = props.merchantId
  categoryForm.name = ''
  categoryForm.sortOrder = 0
}

const editCategory = (cat) => {
  categoryForm.id = cat.id
  categoryForm.merchantId = cat.merchantId
  categoryForm.name = cat.name
  categoryForm.sortOrder = cat.sortOrder
}

const handleSaveCategory = async () => {
  if (categorySaving.value) return
  if (!categoryForm.name) {
    ElMessage.warning('请输入分类名称')
    return
  }
  categorySaving.value = true
  try {
    categoryForm.merchantId = props.merchantId
    const res = await saveDishCategory(categoryForm)
    if (res.code === 200) {
      ElMessage.success(categoryForm.id ? '更新分类成功' : '添加分类成功')
      resetCategoryForm()
      emit('refresh')
    } else {
      ElMessage.error(res.message || '保存失败')
    }
  } catch (error) {
    ElMessage.error('保存失败')
  } finally {
    categorySaving.value = false
  }
}

const handleDeleteCategory = async (id) => {
  if (categoryDeletingId.value !== null) return
  try {
    await ElMessageBox.confirm('这会导致该分类下的菜品没有分类，确认删除?', '删除警告', {
      type: 'warning',
      confirmButtonText: '确定删除',
      cancelButtonText: '取消',
      confirmButtonClass: 'el-button--danger'
    })
    categoryDeletingId.value = id
    const res = await deleteDishCategory(id)
    if (res.code !== 200) throw new Error(res.message || '删除失败')
    ElMessage.success('删除成功')
    emit('refresh')
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') ElMessage.error(error.message || '删除失败')
  } finally {
    categoryDeletingId.value = null
  }
}

defineExpose({
  resetCategoryForm
})
</script>

<style scoped lang="scss">
.category-toolbar {
  display: flex;
  gap: 12px;
  margin-bottom: 20px;
  align-items: center;
}

.cat-input {
  flex: 1;
}

.cat-sort {
  width: 130px;
}

.category-table {
  border-radius: 8px;
  overflow: hidden;
}

.empty-state-mini {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  color: var(--text-secondary);
  padding: 24px 0;
}

.empty-icon-mini {
  font-size: 28px;
}

@media (max-width: 900px) {
  .category-toolbar {
    align-items: stretch;
    flex-direction: column;
  }

  .cat-sort {
    width: 100%;
  }
}
</style>
