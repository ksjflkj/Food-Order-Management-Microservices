<template>
  <div class="console-page merchant-polish dish-manage-page">
    <ConsolePageHeader title="菜品管理" description="管理店铺菜品、库存、价格和分类信息" :icon="KnifeFork" />

    <AsyncState v-if="shopsLoading || shopsError" :loading="shopsLoading" :error="shopsError" title="店铺列表加载失败" @retry="loadShops" />
    <el-card v-else class="main-card" shadow="never">
      <div class="toolbar">
        <div class="filter-group">
          <el-select
            v-model="query.merchantId"
            placeholder="选择店铺"
            aria-label="选择菜品所属店铺"
            class="filter-item shop-select"
            @change="handleSearch"
          >
            <template #prefix>
              <el-icon><Shop /></el-icon>
            </template>
            <el-option v-for="shop in shops" :key="shop.id" :label="shop.shopName" :value="shop.id" />
          </el-select>

          <el-input
            v-model="query.name"
            placeholder="搜索菜品名称..."
            aria-label="搜索菜品名称"
            clearable
            class="filter-item search-input"
            @keyup.enter="handleSearch"
          >
            <template #prefix>
              <el-icon><Search /></el-icon>
            </template>
          </el-input>

          <el-select
            v-model="query.status"
            placeholder="状态筛选"
            aria-label="筛选菜品上下架状态"
            clearable
            class="filter-item status-select"
            @change="handleSearch"
          >
            <el-option label="已上架" :value="1" />
            <el-option label="已下架" :value="0" />
          </el-select>

          <el-button class="search-btn" @click="handleSearch">
            查询
          </el-button>
        </div>

        <div class="action-group">
          <el-button class="cat-btn" plain @click="openCategoryManage">
            <el-icon><Folder /></el-icon>分类管理
          </el-button>
          <el-button type="primary" class="add-btn" @click="openAdd">
            <el-icon><Plus /></el-icon>新增菜品
          </el-button>
        </div>
      </div>

      <p class="table-scroll-hint">表格可左右滑动查看完整信息与操作</p>
      <AsyncState v-if="loadError" :error="loadError" title="菜品列表暂不可用" @retry="loadData" />
      <el-table v-else
        :data="tableData"
        v-loading="loading"
        class="data-table"
        header-cell-class-name="dish-table-header"
        :row-style="{ height: '76px' }"
      >
        <!-- 菜品信息列 -->
        <el-table-column label="菜品信息" min-width="260">
          <template #default="{ row }">
            <div class="dish-info-cell">
              <el-image
                v-if="row.image"
                :src="row.image"
                :alt="row.name"
                :preview-src-list="[row.image]"
                preview-teleported
                class="dish-image"
                fit="cover"
                loading="lazy"
              >
                <template #error>
                  <div class="image-slot">
                    <el-icon class="placeholder-icon"><KnifeFork /></el-icon>
                  </div>
                </template>
              </el-image>
              <div v-else class="dish-image placeholder-img">
                <el-icon class="placeholder-icon"><KnifeFork /></el-icon>
              </div>
              <div class="dish-details">
                <span class="dish-name">{{ row.name }}</span>
                <div class="dish-tag-row">
                  <el-tag size="small" type="info" class="cat-tag" effect="plain" round>
                    {{ getCategoryName(row.categoryId) }}
                  </el-tag>
                  <el-tag v-if="hasSkuRows(row)" size="small" type="warning" class="cat-tag" effect="plain" round>
                    {{ row.skus.length }} 个规格价
                  </el-tag>
                </div>
              </div>
            </div>
          </template>
        </el-table-column>

        <!-- 价格列 -->
        <el-table-column label="价格" width="140" align="right">
          <template #default="{ row }">
            <div class="price-cell">
              <span class="current-price"><span class="price-symbol">¥</span>{{ displayPrice(row) }}</span>
              <span v-if="row.originalPrice" class="original-price">¥{{ row.originalPrice }}</span>
            </div>
          </template>
        </el-table-column>

        <!-- 描述列 -->
        <el-table-column prop="description" label="描述" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="desc-text">{{ row.description || '-' }}</span>
          </template>
        </el-table-column>

        <!-- 数据列 -->
        <el-table-column label="数据" width="140" align="center">
          <template #default="{ row }">
            <div class="stats-cell">
              <div class="stat-item" :title="'当前库存: ' + row.stock">
                <el-icon class="stat-icon"><Box /></el-icon>
                <span :class="['stat-val', displayStock(row) <= 10 ? 'low-stock' : '']">{{ displayStock(row) }}</span>
              </div>
              <div class="stat-item" :title="'累计销量: ' + row.sales">
                <el-icon class="stat-icon"><TrendCharts /></el-icon>
                <span class="stat-val sales-color">{{ row.sales }}</span>
              </div>
            </div>
          </template>
        </el-table-column>

        <!-- 状态列 -->
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'" effect="light" class="status-tag">
              <span class="status-dot" :class="row.status === 1 ? 'dot-success' : 'dot-danger'"></span>
              {{ row.status === 1 ? '上架' : '下架' }}
            </el-tag>
          </template>
        </el-table-column>

        <!-- 操作列 -->
        <el-table-column label="操作" width="160" align="center" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button link type="primary" class="action-link" @click="openEdit(row)">
                编辑
              </el-button>
              <el-divider direction="vertical" class="action-divider" />
              <el-button
                v-if="row.status === 1"
                link
                type="warning"
                class="action-link"
                :loading="statusChangingId === row.id"
                :disabled="statusChangingId !== null"
                @click="handleStatus(row.id, 0)"
              >
                下架
              </el-button>
              <el-button
                v-if="row.status === 0"
                link
                type="success"
                class="action-link"
                :loading="statusChangingId === row.id"
                :disabled="statusChangingId !== null"
                @click="handleStatus(row.id, 1)"
              >
                上架
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <div class="empty-state">
            <el-icon class="empty-icon"><KnifeFork /></el-icon>
            <p class="empty-text">暂无菜品数据</p>
          </div>
        </template>
      </el-table>

      <div class="pagination-container">
        <el-pagination
          v-model:current-page="query.current"
          v-model:page-size="query.size"
          :page-sizes="[10, 20, 50]"
          background
          layout="total, sizes, prev, pager, next, jumper"
          :total="total"
          @size-change="loadData"
          @current-change="handlePageChange"
        />
      </div>
    </el-card>

    <!-- 菜品新增 / 编辑表单弹窗 -->
    <DishFormDialog
      v-model="showForm"
      :shops="shops"
      :categories="categories"
      :merchant-id="query.merchantId"
      :dish-data="editingDish"
      @saved="loadData"
    />

    <!-- 分类管理弹窗 -->
    <DishCategoryDialog
      v-model="showCategoryDialog"
      :merchant-id="query.merchantId"
      :categories="categories"
      @refresh="loadCategories"
    />
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  Box,
  Folder,
  KnifeFork,
  Plus,
  Search,
  Shop,
  TrendCharts
} from '@element-plus/icons-vue'
import { getDishCategoryList, getDishPage, getMyMerchants, updateDishStatus } from '@/api/dish'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import DishCategoryDialog from './dish/DishCategoryDialog.vue'
import DishFormDialog from './dish/DishFormDialog.vue'
import { useTableQuery } from '@/composables/useTableQuery'

const statusChangingId = ref(null)

const shops = ref([])
const shopsLoading = ref(true)
const shopsError = ref('')
const categories = ref([])

const showForm = ref(false)
const editingDish = ref(null)
const showCategoryDialog = ref(false)

const {
  query,
  records: tableData,
  total,
  loading,
  loadError,
  loadData,
  handlePageChange
} = useTableQuery(getDishPage, {
  filters: { merchantId: null, name: '', status: null },
  // 首屏由 onMounted -> loadShops 选中首个店铺后再触发，避免无 merchantId 的空请求
  immediate: false,
  // 没选店铺就不查：后端要求 merchantId
  canLoad: (q) => Boolean(q.merchantId),
  errorMessage: '查询请求失败',
  onError: (message) => ElMessage.error(message)
})

const getCategoryName = (id) => {
  if (!id) return '未分类'
  const cat = categories.value.find((c) => c.id === id)
  return cat ? cat.name : '未知分类'
}

const hasSkuRows = (row) => Array.isArray(row.skus) && row.skus.length > 0

const displayPrice = (row) => {
  if (!hasSkuRows(row)) return row.price
  const prices = row.skus.map((sku) => Number(sku.price || 0)).filter((price) => price > 0)
  if (prices.length === 0) return row.price
  const min = Math.min(...prices).toFixed(2)
  const max = Math.max(...prices).toFixed(2)
  return min === max ? min : `${min} - ${max}`
}

const displayStock = (row) => Number(row.stock || 0)

const loadShops = async () => {
  shopsLoading.value = true
  shopsError.value = ''
  try {
    const res = await getMyMerchants()
    if (res.code !== 200) throw new Error(res.message || '店铺列表加载失败')
    if (res.code === 200) {
      shops.value = res.data || []
      if (shops.value.length > 0) {
        query.merchantId = shops.value[0].id
        handleSearch()
      }
    }
  } catch (error) {
    ElMessage.error('加载店铺失败')
    shopsError.value = error.message || '店铺列表加载失败，请重新加载'
  } finally {
    shopsLoading.value = false
  }
}

const loadCategories = async () => {
  if (!query.merchantId) return
  try {
    const res = await getDishCategoryList({ merchantId: query.merchantId })
    if (res.code === 200) {
      categories.value = res.data || []
    }
  } catch (error) {
    ElMessage.error('加载分类失败')
  }
}

const openAdd = () => {
  if (!query.merchantId) {
    ElMessage.warning('请先选择店铺')
    return
  }
  editingDish.value = null
  showForm.value = true
}

const openEdit = (item) => {
  editingDish.value = item
  showForm.value = true
}

const handleStatus = async (id, status) => {
  if (statusChangingId.value !== null) return
  statusChangingId.value = id
  try {
    const res = await updateDishStatus({ id, status })
    if (res.code === 200) {
      ElMessage.success(status === 1 ? '上架成功' : '下架成功')
      loadData()
    } else {
      ElMessage.error(res.message || '状态更新失败')
    }
  } catch (error) {
    ElMessage.error(error.message || '状态更新失败')
  } finally {
    statusChangingId.value = null
  }
}

// 本页的搜索除了查菜品还要重新拉该店铺的分类，所以不用 composable 的 handleSearch
const handleSearch = () => {
  query.current = 1
  loadCategories()
  loadData()
}

const openCategoryManage = () => {
  if (!query.merchantId) {
    ElMessage.warning('请先选择店铺')
    return
  }
  showCategoryDialog.value = true
}

onMounted(() => {
  loadShops()
})
</script>

<style scoped lang="scss">
.dish-manage-page {
  padding-bottom: 24px;
}

.main-card {
  border-radius: var(--radius-lg, 12px);
  border: 1px solid var(--border-default);
  background: var(--surface-raised);
}

.toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  margin-bottom: 20px;
}

.filter-group {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.action-group {
  display: flex;
  align-items: center;
  gap: 10px;
}

.shop-select {
  width: 180px;
}

.search-input {
  width: 220px;
}

.status-select {
  width: 130px;
}

.dish-info-cell {
  display: flex;
  align-items: center;
  gap: 12px;
}

.dish-image {
  width: 56px;
  height: 56px;
  border-radius: 8px;
  object-fit: cover;
  flex-shrink: 0;
  border: 1px solid var(--border-default);
}

.placeholder-img {
  background: var(--surface-soft);
  display: flex;
  align-items: center;
  justify-content: center;
}

.placeholder-icon {
  font-size: 24px;
  color: var(--text-secondary);
}

.dish-details {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.dish-name {
  font-weight: 600;
  color: var(--gray-900);
  font-size: 14px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.dish-tag-row {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.price-cell {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
}

.current-price {
  font-weight: 700;
  color: var(--text-brand);
  font-size: 15px;
}

.price-symbol {
  font-size: 12px;
  margin-right: 1px;
}

.original-price {
  font-size: 12px;
  color: var(--text-secondary);
  text-decoration: line-through;
}

.desc-text {
  font-size: 13px;
  color: var(--text-secondary);
}

.stats-cell {
  display: flex;
  justify-content: center;
  gap: 14px;
}

.stat-item {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
  color: var(--text-secondary);
}

.stat-icon {
  font-size: 14px;
  color: var(--text-secondary);
}

.stat-val {
  font-weight: 600;
}

.low-stock {
  color: var(--text-danger);
}

.sales-color {
  color: var(--text-brand);
}

.status-tag {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
}

.status-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  display: inline-block;
}

.dot-success {
  background: var(--success);
}

.dot-danger {
  background: var(--danger);
}

.row-actions {
  display: flex;
  align-items: center;
  justify-content: center;
}

.action-link {
  font-size: 13px;
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  padding: 40px 0;
  color: var(--text-secondary);
}

.empty-icon {
  font-size: 40px;
}

.pagination-container {
  display: flex;
  justify-content: flex-end;
  margin-top: 20px;
}

@media (max-width: 900px) {
  .toolbar,
  .filter-group,
  .action-group {
    align-items: stretch;
    flex-direction: column;
  }

  .filter-item,
  .shop-select,
  .search-input,
  .status-select,
  .filter-group .el-button,
  .action-group .el-button {
    width: 100%;
  }

  .pagination-container {
    justify-content: flex-start;
    overflow-x: auto;
  }
}
</style>
