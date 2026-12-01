<template>
  <div class="aux-polish address-list-page">
    <div class="list-toolbar">
      <p class="toolbar-hint">常用配送地址会在下单时快捷选用</p>
      <button type="button" class="btn-add" @click="goAdd">
        <el-icon><Plus /></el-icon>
        <span>新增地址</span>
      </button>
    </div>

    <AsyncState
      v-if="loading || loadError"
      :loading="loading"
      :error="loadError"
      title="地址加载失败"
      loading-text="地址加载中"
      @retry="loadData"
    />

    <div v-else-if="addressList.length === 0" class="empty-state">
      <el-empty description="还没有收货地址，先添加一个吧" :image-size="140">
        <button type="button" class="btn-add" @click="goAdd">
          <el-icon><Plus /></el-icon>
          <span>新增地址</span>
        </button>
      </el-empty>
    </div>

    <div v-else class="address-grid">
      <div
        v-for="item in addressList"
        :key="item.id"
        class="address-card"
        :class="{ 'is-default': item.isDefault === 1 }"
      >
        <!-- 头部信息 -->
        <div class="card-head">
          <div class="contact-info">
            <span class="contact-name">{{ item.contactName }}</span>
            <span class="contact-phone">{{ item.contactPhone }}</span>
          </div>
          <span v-if="item.isDefault === 1" class="default-pill">默认地址</span>
        </div>

        <!-- 详细地址 -->
        <div class="card-addr">
          <el-icon class="addr-icon"><Location /></el-icon>
          <span class="addr-text">
            {{ item.province || '' }}{{ item.city || '' }}{{ item.district || '' }} {{ item.detailAddress }}
          </span>
        </div>

        <!-- 底部精简操作区 -->
        <div class="card-actions">
          <button type="button" class="action-btn edit" title="编辑此地址" @click="goEdit(item.id)">
            <el-icon><EditPen /></el-icon>
            <span>编辑</span>
          </button>
          <span class="action-divider" aria-hidden="true"></span>
          <button
            type="button"
            class="action-btn delete"
            :disabled="deletingId !== null"
            :aria-busy="deletingId === item.id"
            title="删除此地址"
            @click="handleDelete(item.id)"
          >
            <el-icon><Delete /></el-icon>
            <span>{{ deletingId === item.id ? '删除中...' : '删除' }}</span>
          </button>
        </div>
      </div>
    </div>

    <div class="pagination-wrapper" v-if="!loading && !loadError && total > query.size">
      <el-pagination
        v-model:current-page="query.current"
        v-model:page-size="query.size"
        :total="total"
        layout="prev, pager, next"
        background
        @current-change="handlePageChange"
      />
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { deleteAddress, getAddressList } from '@/api/address'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, EditPen, Location, Plus } from '@element-plus/icons-vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { useTableQuery } from '@/composables/useTableQuery'

const router = useRouter()
const deletingId = ref(null)

const {
  query,
  records: addressList,
  total,
  loading,
  loadError,
  loadData,
  handlePageChange
} = useTableQuery(getAddressList, { errorMessage: '地址加载失败' })

const goAdd = () => router.push('/app/address/add')
const goEdit = (id) => router.push(`/app/address/edit/${id}`)

const handleDelete = async (id) => {
  if (deletingId.value !== null) return
  try {
    await ElMessageBox.confirm('确定要永久删除该地址吗？', '删除地址', {
      confirmButtonText: '确定删除',
      cancelButtonText: '取消',
      type: 'warning',
      customClass: 'aux-polish-dialog',
      confirmButtonClass: 'el-button--danger'
    })
    deletingId.value = id
    const res = await deleteAddress(id)
    ElMessage.success(res.message || '删除成功')
    await loadData()
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(error.message || '删除失败')
    }
  } finally {
    deletingId.value = null
  }
}
</script>

<style scoped lang="scss">
.address-list-page {
  min-width: 0;
}

/* ---------- 顶部工具行 ---------- */
.list-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;
}

.toolbar-hint {
  margin: 0;
  font-size: 13.5px;
  color: var(--text-secondary);
}

.btn-add {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 38px;
  padding: 0 18px;
  border: none;
  border-radius: var(--radius-full, 999px);
  background: var(--action-primary-bg);
  color: var(--action-primary-text);
  font-size: 13.5px;
  font-weight: 600;
  font-family: inherit;
  cursor: pointer;
  box-shadow: 0 2px 8px rgba(255, 106, 0, 0.2);
  transition: all var(--duration-fast, 0.15s) ease;

  &:hover {
    opacity: 0.92;
    transform: translateY(-1px);
    box-shadow: 0 4px 14px rgba(255, 106, 0, 0.3);
  }

  &:active {
    transform: translateY(0);
  }

  &:focus-visible {
    outline: none;
    box-shadow: var(--focus-ring);
  }
}

/* ---------- 空态 ---------- */
.empty-state {
  background: var(--surface, #ffffff);
  border: 1px solid var(--border-default, #e5e6eb);
  border-radius: var(--radius-lg, 14px);
  padding: 48px 0;
}

/* ---------- 地址卡片网格 ---------- */
.address-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 16px;
}

.address-card {
  position: relative;
  background: var(--surface, #ffffff);
  border: 1px solid var(--border-default, #e5e6eb);
  border-radius: var(--radius-lg, 14px);
  padding: 18px 20px 14px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  min-height: 136px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.02);
  transition: all 0.2s cubic-bezier(0.4, 0, 0.2, 1);

  &:hover {
    border-color: var(--border-strong, #c9cdd4);
    transform: translateY(-2px);
    box-shadow: 0 6px 20px rgba(0, 0, 0, 0.05);
  }

  &.is-default {
    border-color: color-mix(in srgb, var(--brand-500) 40%, var(--border-default));
    /* 原来写死 #ffffff → #fffbf8，深色模式下会在深底上糊出一张白卡片 */
    background: linear-gradient(180deg, var(--surface) 0%, var(--brand-50) 100%);
    box-shadow: 0 2px 8px rgba(255, 106, 0, 0.04);

    &:hover {
      border-color: var(--brand-500, #ff6a00);
      box-shadow: 0 6px 20px rgba(255, 106, 0, 0.08);
    }
  }
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.contact-info {
  display: flex;
  align-items: baseline;
  gap: 10px;
  min-width: 0;
}

.contact-name {
  font-size: 16px;
  font-weight: 700;
  color: var(--gray-900, #1d2129);
  line-height: 1.3;
}

.contact-phone {
  font-family: var(--font-mono, monospace);
  font-size: 13.5px;
  color: var(--text-secondary);
  letter-spacing: 0.02em;
}

.default-pill {
  padding: 2px 9px;
  border-radius: var(--radius-full, 999px);
  background: var(--brand-50, #fff8f2);
  color: var(--text-brand);
  font-size: 11.5px;
  font-weight: 600;
  line-height: 18px;
  border: 1px solid color-mix(in srgb, var(--brand-500) 22%, transparent);
  flex-shrink: 0;
}

.card-addr {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  flex: 1;
  margin-bottom: 14px;
}

.addr-icon {
  flex-shrink: 0;
  margin-top: 3px;
  font-size: 14px;
  color: var(--text-secondary);
}

.addr-text {
  font-size: 13.5px;
  line-height: 1.55;
  color: var(--text-secondary);
  word-break: break-word;
}

/* ---------- 底部操作区 ---------- */
.card-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
  padding-top: 10px;
  border-top: 1px solid var(--border-subtle, #f2f3f5);
}

.action-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 8px;
  border: none;
  border-radius: var(--radius-sm, 6px);
  background: transparent;
  font-size: 12.5px;
  font-weight: 500;
  font-family: inherit;
  color: var(--text-secondary);
  cursor: pointer;
  transition: all var(--duration-fast, 0.15s) ease;

  .el-icon {
    font-size: 13px;
  }

  &.edit:hover {
    color: var(--text-brand);
    background: var(--brand-50, #fff8f2);
  }

  &.delete:hover:not(:disabled) {
    color: var(--text-danger);
    background: rgba(245, 63, 63, 0.06);
  }

  &:disabled {
    opacity: 0.45;
    cursor: not-allowed;
  }

  &:focus-visible {
    outline: none;
    box-shadow: var(--focus-ring);
  }
}

.action-divider {
  width: 1px;
  height: 12px;
  background: var(--border-default, #e5e6eb);
}

/* ---------- 分页 ---------- */
.pagination-wrapper {
  margin-top: 28px;
  display: flex;
  justify-content: center;
}

@media (prefers-reduced-motion: reduce) {
  .address-card,
  .btn-add {
    transition: none;
  }
}

@media (max-width: 640px) {
  .list-toolbar {
    flex-direction: column;
    align-items: flex-start;
    gap: 12px;
  }

  .btn-add {
    justify-content: center;
    width: 100%;
  }

  .address-grid {
    grid-template-columns: 1fr;
  }
}
</style>
