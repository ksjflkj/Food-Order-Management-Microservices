<template>
  <div class="console-page admin-polish review-manage-page">
    <ConsolePageHeader title="评价监管" description="监控平台评价与商家回复，处理违规内容和申诉" :icon="ChatLineSquare" />

    <el-card class="main-card" shadow="never">
      <!-- 搜索与工具栏 -->
      <div class="toolbar">
        <div class="filter-group">
          <el-input v-model="query.shopName" placeholder="按商家名称查找..." aria-label="搜索评价所属商家" clearable class="filter-item border-input" @keyup.enter="handleSearch">
            <template #prefix>
              <el-icon><Shop /></el-icon>
            </template>
          </el-input>
          
          <el-input v-model="query.orderNo" placeholder="按关联订单号追溯..." aria-label="搜索评价关联订单号" clearable class="filter-item border-input" @keyup.enter="handleSearch">
            <template #prefix>
              <el-icon><Document /></el-icon>
            </template>
          </el-input>
          
          <el-button class="search-btn" @click="handleSearch">
            联合检索
          </el-button>
        </div>

        <div class="action-group">
          <el-button @click="handleSearch" plain class="refresh-btn">
            拉取最新评价
          </el-button>
        </div>
      </div>

      <!-- 数据表格 -->
      <p class="table-scroll-hint">表格可左右滑动查看完整信息与操作</p>
      <AsyncState v-if="loading || loadError" :loading="loading" :error="loadError" title="评价列表加载失败" @retry="loadData" />
      <el-table v-else :data="reviewList" class="data-table"
                header-cell-class-name="table-header-cell"
                :row-style="{ height: '80px' }">
        
        <el-table-column label="舆情发生客体" min-width="180">
          <template #default="{ row }">
            <div class="target-cell">
              <div class="target-card user-target">
                <span class="type-badge user">客</span>
                <span class="name-text">{{ row.nickname || '匿名用户' }}</span>
              </div>
              <div class="target-card shop-target">
                <span class="type-badge shop">商</span>
                <span class="name-text">{{ row.shopName || '未知商家' }}</span>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="满意度评分" width="160" align="center">
          <template #default="{ row }">
            <div class="rating-cell">
              <el-rate :model-value="row.rating" disabled text-color="var(--rating-color)" class="custom-rate" />
              <div class="score-text">{{ row.rating ? row.rating.toFixed(1) : '0.0' }} 分</div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="核心言论舆情" min-width="320">
          <template #default="{ row }">
            <div class="comment-timeline">
              <!-- 初次评价 -->
              <div class="comment-node">
                <div class="node-tag initial">初评</div>
                <div class="node-content" :class="{'empty-text': !row.content}">
                    "{{ row.content || '该用户未留下任何文字' }}"
                </div>
              </div>
              
              <!-- 追评 -->
              <div class="comment-node" v-if="row.followUpContent">
                <div class="node-tag followup">追评</div>
                <div class="node-content text-orange">
                    "{{ row.followUpContent }}"
                </div>
              </div>

              <!-- 商家回复 -->
              <div class="comment-node" v-if="row.merchantReply">
                <div class="node-tag reply">店家回复</div>
                <div class="node-content text-blue">
                    "{{ row.merchantReply }}"
                </div>
              </div>
              <details class="review-full-text">
                <summary>查看完整评价与回复</summary>
                <p>初评：{{ row.content || '未填写文字评价' }}</p>
                <p v-if="row.followUpContent">追评：{{ row.followUpContent }}</p>
                <p v-if="row.merchantReply">商家回复：{{ row.merchantReply }}</p>
              </details>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="干预状态" width="120" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'" effect="light" class="status-tag" round>
              <span class="status-dot" :class="row.status === 1 ? 'dot-success' : 'dot-danger'"></span>
              {{ row.status === 1 ? '常规展示' : '已屏蔽' }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column prop="createTime" label="时间节点" width="160" align="center">
          <template #default="{ row }">
            <span class="time-text">{{ row.createTime }}</span>
          </template>
        </el-table-column>

        <el-table-column label="监管执行" width="140" align="center" fixed="right">
          <template #default="{ row }">
            <div class="action-cell">
              <el-button 
                  v-if="row.status === 1" 
                  size="small" 
                  type="danger" 
                  plain 
                  class="action-btn block-btn"
                  :loading="statusChangingId === row.id"
                  :disabled="statusChangingId !== null"
                  @click="handleBlock(row, 0)">
                屏蔽评价
              </el-button>
              
              <el-button 
                  v-else 
                  size="small" 
                  type="success" 
                  plain 
                  class="action-btn restore-btn"
                  :loading="statusChangingId === row.id"
                  :disabled="statusChangingId !== null"
                  @click="handleBlock(row, 1)">
                解除屏蔽
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty description="暂无匹配的评价记录" :image-size="72" />
        </template>
      </el-table>

      <div class="pagination-container" v-if="!loading && !loadError && (total > 0 || reviewList.length > 0)">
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
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ChatLineSquare, Document, Shop } from '@element-plus/icons-vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { adminListReviews, adminBlockReview } from '@/api/review'
import { useTableQuery } from '@/composables/useTableQuery'

const statusChangingId = ref(null)

const {
    query,
    records: reviewList,
    total,
    loading,
    loadError,
    loadData,
    handleSearch,
    handleSizeChange,
    handlePageChange
} = useTableQuery(adminListReviews, {
    filters: { shopName: '', orderNo: '' },
    errorMessage: '舆情数据池加载失败',
    onError: (message) => ElMessage.error(message)
})

const handleBlock = async (row, status) => {
    if (statusChangingId.value !== null) return
    const isBlocking = status === 0
    const actionText = isBlocking ? '强行屏蔽' : '取消屏蔽 (释放)'
    const warningMsg = isBlocking 
        ? '确认要对此包含违规或恶意言论的评价执行【强行屏蔽】吗？屏蔽后所有用户端（含商户）均无法查阅该记录！'
        : '解除屏蔽后该评价将重新在商铺页和用户端正常流转，确定没有违规风险并释放吗？'

    try {
        await ElMessageBox.confirm(warningMsg, '风控指令确认', { 
            type: isBlocking ? 'error' : 'warning',
            customClass: 'admin-polish-dialog',
            confirmButtonText: '确定' + actionText,
            cancelButtonText: '暂缓操作',
            confirmButtonClass: isBlocking ? 'el-button--danger' : 'el-button--success'
        })
        statusChangingId.value = row.id
        const res = await adminBlockReview(row.id, status)
        if (res.code === 200) {
            ElMessage.success(res.message || `已成功${actionText}`)
            await loadData()
        } else {
            ElMessage.error(res.message || `执行${actionText}出现异常`)
        }
    } catch (e) {
        if (e !== 'cancel') ElMessage.error('系统中断操作')
    } finally {
        statusChangingId.value = null
    }
}
</script>

<style scoped>
.review-manage-page {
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

.border-input { width: 220px; }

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

.search-btn, .refresh-btn {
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

.target-cell {
    display: flex;
    flex-direction: column;
    gap: 8px;
}

.target-card {
    display: flex;
    align-items: center;
    gap: 8px;
    background: var(--surface-soft);
    padding: 4px 10px;
    border-radius: 6px;
    border: 1px solid var(--gray-100);
}

.type-badge {
    font-size: 11px;
    font-weight: bold;
    width: 20px;
    height: 20px;
    display: flex;
    align-items: center;
    justify-content: center;
    border-radius: 4px;
    color: white;
}

.type-badge.user, .type-badge.shop { background: var(--surface-strong); color: var(--text-primary); }

.name-text {
    font-size: 13px;
    font-weight: 600;
    color: var(--text-secondary);
    max-width: 110px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
}

.rating-cell {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 4px;
}

.custom-rate :deep(.el-rate__icon) {
    margin-right: 2px;
    font-size: 16px;
}

.score-text {
    font-size: 13px;
    font-weight: 700;
    color: var(--text-primary);
    background: var(--status-warning-soft);
    padding: 2px 10px;
    border-radius: 12px;
    border: 1px solid color-mix(in srgb, var(--warning) 32%, transparent);
}

/* 连续对话体样式 */
.comment-timeline {
    display: flex;
    flex-direction: column;
    gap: 6px;
    padding: 6px 0;
}

.comment-node {
    display: flex;
    align-items: flex-start;
    gap: 8px;
}

.node-tag {
    flex-shrink: 0;
    font-size: 11px;
    font-weight: 600;
    padding: 2px 6px;
    border-radius: 4px;
    margin-top: 2px;
}

.node-tag.initial { background: var(--gray-100); color: var(--gray-700); border: 1px solid var(--gray-300); }
.node-tag.followup { background: var(--status-warning-soft); color: var(--text-primary); border: 1px solid var(--border-default); }
.node-tag.reply { background: var(--status-info-soft); color: var(--text-primary); border: 1px solid var(--border-default); }

.node-content {
    font-size: 13px;
    line-height: 1.5;
    color: var(--gray-700);
    word-break: break-all;
    display: -webkit-box;
    -webkit-line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
}

.empty-text { color: var(--text-secondary); font-style: italic; }
.text-orange { color: var(--text-primary); }
.text-blue { color: var(--text-secondary); }
.review-full-text summary { min-height: 44px; display: flex; align-items: center; color: var(--text-brand); cursor: pointer; }
.review-full-text p { margin: 8px 0; color: var(--text-primary); overflow-wrap: anywhere; }

.status-tag {
    border: none;
    font-weight: 600;
    padding: 0 12px;
    border-radius: 20px;
    display: inline-flex;
    align-items: center;
    gap: 6px;
}

.status-dot { width: 6px; height: 6px; border-radius: 50%; }
.dot-success { background-color: var(--success); }
.dot-danger { background-color: var(--danger); }

.time-text {
    color: var(--text-secondary);
    font-size: 13px;
}

.action-cell {
    display: flex;
    justify-content: center;
}

.action-btn {
    border-radius: 6px;
    font-weight: 600;
    padding: 6px 14px;
}

.block-btn {
    background: color-mix(in srgb, var(--danger) 12%, transparent);
}

.block-btn:hover { background: color-mix(in srgb, var(--danger) 12%, transparent); }

.restore-btn {
    background: color-mix(in srgb, var(--success) 12%, transparent);
}

.pagination-container {
    margin-top: 24px;
    display: flex;
    justify-content: flex-end;
    align-items: center;
}

@media (max-width: 720px) {
    .toolbar,
    .filter-group,
    .action-group,
    .border-input {
        width: 100%;
    }

    .toolbar,
    .filter-group,
    .action-group {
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
}
</style>
