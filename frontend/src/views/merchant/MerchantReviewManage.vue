<template>
  <div class="aux-polish console-page merchant-review-page">
    <ConsolePageHeader
      title="店铺评价管理"
      description="查看顾客反馈与就餐体验，及时完成商家回复与口碑维护"
      :icon="ChatLineRound"
    >
      <template #actions>
        <el-select
          v-model="selectedMerchantId"
          placeholder="请选择店铺"
          class="shop-selector"
          @change="loadReviews"
        >
          <template #prefix><el-icon><Shop /></el-icon></template>
          <el-option
            v-for="shop in shops"
            :key="shop.id"
            :label="shop.shopName"
            :value="shop.id"
          />
        </el-select>
      </template>
    </ConsolePageHeader>

    <AsyncState
      v-if="loading || loadError"
      :loading="loading"
      :error="loadError"
      title="店铺评价加载失败"
      loading-text="店铺评价加载中"
      :rows="5"
      @retry="loadShops"
    />

    <template v-else>
      <!-- 1. 顶部口碑概览与统计看板 -->
      <div v-if="selectedMerchantId && reviewList.length > 0" class="review-stats-card">
        <div class="stats-overview">
          <div class="rating-highlight-box">
            <span class="rating-num">{{ stats.averageRating }}</span>
            <div class="rating-stars-wrap">
              <el-rate :model-value="Number(stats.averageRating)" disabled text-color="var(--rating-color)" size="small" />
              <span class="rating-hint">综合评分 (满分 5.0)</span>
            </div>
          </div>

          <div class="stats-kpi-group">
            <div class="kpi-mini-item">
              <span class="kpi-label">累计评价</span>
              <span class="kpi-val">{{ stats.totalCount }}</span>
            </div>
            <div class="kpi-mini-item">
              <span class="kpi-label">待回复</span>
              <span class="kpi-val" :class="{ 'has-pending': stats.pendingReplyCount > 0 }">
                {{ stats.pendingReplyCount }}
              </span>
            </div>
            <div class="kpi-mini-item">
              <span class="kpi-label">好评率</span>
              <span class="kpi-val">{{ stats.positiveRate }}%</span>
            </div>
          </div>
        </div>

        <!-- 筛选过滤器标签组 -->
        <div class="filter-tabs-row">
          <button
            v-for="tab in filterTabs"
            :key="tab.key"
            type="button"
            class="filter-pill-btn"
            :class="{ active: currentFilter === tab.key }"
            @click="currentFilter = tab.key"
          >
            {{ tab.label }}
            <span class="pill-count">({{ tab.count }})</span>
            <span v-if="tab.key === 'pending' && stats.pendingReplyCount > 0" class="red-dot"></span>
          </button>
        </div>
      </div>

      <!-- 2. 评价列表区域 -->
      <div class="review-feed-wrap">
        <el-empty
          v-if="!selectedMerchantId"
          description="请先在右上角选择要管理的店铺"
          :image-size="120"
        />

        <el-empty
          v-else-if="reviewList.length === 0"
          description="该店铺暂无顾客评价"
          :image-size="120"
        />

        <el-empty
          v-else-if="filteredReviewList.length === 0"
          description="当前筛选条件下没有找到相关评价"
          :image-size="120"
        />

        <div v-else class="review-card-list">
          <div
            v-for="item in filteredReviewList"
            :key="item.id"
            class="compact-review-card"
            :class="{ 'is-critical': item.rating <= 2 }"
          >
            <!-- 卡片头部：用户 + 评分 + 时间 + 状态 -->
            <div class="card-header-row">
              <div class="user-profile">
                <el-avatar :size="36" :src="checkAvatarUrl(item.avatar)" class="user-avatar">
                  {{ (item.nickname || '匿').charAt(0).toUpperCase() }}
                </el-avatar>
                <div class="user-text-info">
                  <div class="user-name-line">
                    <span class="nickname">{{ item.nickname || '匿名顾客' }}</span>
                    <el-rate
                      :model-value="item.rating"
                      disabled
                      size="small"
                      text-color="var(--rating-color)"
                      class="mini-rate"
                    />
                    <span class="rate-score">{{ Number(item.rating || 0).toFixed(1) }}</span>
                  </div>
                  <span class="review-time">{{ item.createTime || '-' }}</span>
                </div>
              </div>

              <!-- 右侧回复状态胶囊 -->
              <div class="header-badge-group">
                <span v-if="item.merchantReply" class="status-badge is-replied">
                  <el-icon><Check /></el-icon> 已回复
                </span>
                <span v-else class="status-badge is-pending">
                  待回复
                </span>
              </div>
            </div>

            <!-- 评价主体文字 -->
            <div class="review-body-text">
              <p class="content-p">{{ item.content || '（此顾客未留下文字评价）' }}</p>
            </div>

            <!-- 追评展示（如有） -->
            <div v-if="item.followUpContent" class="follow-up-container">
              <div class="follow-up-head">
                <span class="follow-up-tag">追加评价</span>
                <span class="follow-up-time">{{ item.followUpTime }}</span>
              </div>
              <p class="follow-up-text">{{ item.followUpContent }}</p>
            </div>

            <!-- 商家回复区域 -->
            <div v-if="item.merchantReply" class="merchant-reply-box">
              <div class="reply-head">
                <div class="reply-title">
                  <span class="shop-tag">掌柜回复</span>
                  <span class="reply-timestamp">{{ item.merchantReplyTime }}</span>
                </div>
                <el-button
                  link
                  type="primary"
                  size="small"
                  class="edit-reply-btn"
                  @click="openReply(item)"
                >
                  <el-icon><EditPen /></el-icon> 修改回复
                </el-button>
              </div>
              <p class="reply-message">{{ item.merchantReply }}</p>
            </div>

            <!-- 未回复时的轻量折叠/展开区域 -->
            <div v-else class="quick-reply-wrapper">
              <div v-if="activeReplyId !== item.id" class="reply-collapsed-bar">
                <el-button
                  type="primary"
                  plain
                  size="small"
                  round
                  class="expand-reply-btn"
                  @click="openInlineReply(item.id)"
                >
                  <el-icon><ChatDotSquare /></el-icon> 回复该顾客
                </el-button>
              </div>

              <!-- 展开后的输入区 -->
              <div v-else class="inline-reply-input-box">
                <el-input
                  v-model="replyMap[item.id]"
                  placeholder="请输入对顾客的诚恳回复，感谢好评或解决差评困扰..."
                  type="textarea"
                  :rows="2"
                  resize="none"
                  :disabled="replyingReviewId === item.id"
                  class="reply-textarea"
                />
                <div class="inline-reply-actions">
                  <el-button size="small" round @click="activeReplyId = null">取消</el-button>
                  <el-button
                    type="primary"
                    size="small"
                    round
                    class="submit-reply-btn"
                    :loading="replyingReviewId === item.id"
                    :disabled="replyingReviewId !== null"
                    @click="submitReply(item.id)"
                  >
                    <el-icon><Position /></el-icon> 提交回复
                  </el-button>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </template>

    <!-- 修改回复弹窗（基于 AppDialog） -->
    <AppDialog class="aux-polish-dialog"
      v-model="showReplyDialog"
      title="修改评价回复"
      subtitle="编辑针对该顾客评价的商家回复内容"
      :icon="ChatLineRound"
      width="500px"
      confirm-text="保存修改"
      :confirm-loading="editingReply" :close-disabled="editingReply"
      :confirm-disabled="editingReply"
      @confirm="submitEditReply"
      @cancel="showReplyDialog = false"
    >
      <el-input
        v-model="editReplyContent"
        type="textarea"
        :rows="4"
        placeholder="请输入对顾客的回复内容..."
        resize="none"
        :disabled="editingReply"
      />
    </AppDialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref, computed } from 'vue'
import { ElMessage } from 'element-plus'
import AppDialog from '@/components/common/AppDialog.vue'
import { getMyMerchants } from '@/api/dish'
import { getMerchantReviewList, merchantReplyReview } from '@/api/review'
import { ChatLineRound, Shop, EditPen, Position, Check, ChatDotSquare } from '@element-plus/icons-vue'
import AsyncState from '@/components/common/AsyncState.vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'

const loading = ref(true)
const loadError = ref('')
const shops = ref([])
const selectedMerchantId = ref(null)
const reviewList = ref([])
const replyMap = reactive({})
const activeReplyId = ref(null)

const currentFilter = ref('all')
const showReplyDialog = ref(false)
const editReplyReviewId = ref(null)
const editReplyContent = ref('')
const replyingReviewId = ref(null)
const editingReply = ref(false)

const loadShops = async () => {
  loading.value = true
  loadError.value = ''
  try {
    const res = await getMyMerchants()
    if (res.code !== 200) throw new Error(res.message || '店铺加载失败')
    shops.value = res.data || []
    if (shops.value.length > 0) {
      selectedMerchantId.value = shops.value[0].id
      await loadReviews(false)
    }
  } catch (error) {
    loadError.value = error.message || '店铺评价加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

const loadReviews = async (showLoading = true) => {
  if (!selectedMerchantId.value) return
  if (showLoading) loading.value = true
  loadError.value = ''
  try {
    const res = await getMerchantReviewList(selectedMerchantId.value)
    if (res.code !== 200) throw new Error(res.message || '加载评价失败')
    reviewList.value = res.data || []
  } catch (error) {
    loadError.value = error.message || '店铺评价加载失败，请稍后重试'
  } finally {
    if (showLoading) loading.value = false
  }
}

const stats = computed(() => {
  const list = reviewList.value || []
  const totalCount = list.length
  if (totalCount === 0) {
    return {
      averageRating: '5.0',
      totalCount: 0,
      pendingReplyCount: 0,
      favorableCount: 0,
      criticalCount: 0,
      followUpCount: 0,
      positiveRate: '100'
    }
  }

  let totalScore = 0
  let pendingCount = 0
  let favorableCount = 0
  let criticalCount = 0
  let followUpCount = 0

  for (const item of list) {
    const r = Number(item.rating || 5)
    totalScore += r
    if (!item.merchantReply) pendingCount++
    if (r >= 4) favorableCount++
    if (r <= 3) criticalCount++
    if (item.followUpContent) followUpCount++
  }

  const averageRating = (totalScore / totalCount).toFixed(1)
  const positiveRate = Math.round((favorableCount / totalCount) * 100)

  return {
    averageRating,
    totalCount,
    pendingReplyCount: pendingCount,
    favorableCount,
    criticalCount,
    followUpCount,
    positiveRate: String(positiveRate)
  }
})

const filterTabs = computed(() => [
  { key: 'all', label: '全部评价', count: stats.value.totalCount },
  { key: 'pending', label: '待回复', count: stats.value.pendingReplyCount },
  { key: 'positive', label: '好评 (4-5★)', count: stats.value.favorableCount },
  { key: 'critical', label: '中差评 (1-3★)', count: stats.value.criticalCount },
  { key: 'follow_up', label: '含追评', count: stats.value.followUpCount },
])

const filteredReviewList = computed(() => {
  const list = reviewList.value || []
  if (currentFilter.value === 'pending') {
    return list.filter(item => !item.merchantReply)
  }
  if (currentFilter.value === 'positive') {
    return list.filter(item => Number(item.rating || 0) >= 4)
  }
  if (currentFilter.value === 'critical') {
    return list.filter(item => Number(item.rating || 0) <= 3)
  }
  if (currentFilter.value === 'follow_up') {
    return list.filter(item => Boolean(item.followUpContent))
  }
  return list
})

const openInlineReply = (id) => {
  activeReplyId.value = id
  if (!replyMap[id]) replyMap[id] = ''
}

const submitReply = async (reviewId) => {
  if (replyingReviewId.value !== null) return
  const reply = replyMap[reviewId]
  if (!reply || !reply.trim()) {
    ElMessage.warning('请输入回复内容')
    return
  }
  replyingReviewId.value = reviewId
  try {
    const res = await merchantReplyReview(reviewId, reply.trim())
    if (res.code !== 200) throw new Error(res.message || '回复失败')
    ElMessage.success('回复提交成功')
    activeReplyId.value = null
    replyMap[reviewId] = ''
    await loadReviews(false)
  } catch (e) {
    ElMessage.error(e.message || '回复失败')
  } finally {
    replyingReviewId.value = null
  }
}

const openReply = (item) => {
  editReplyReviewId.value = item.id
  editReplyContent.value = item.merchantReply || ''
  showReplyDialog.value = true
}

const submitEditReply = async () => {
  if (editingReply.value) return
  if (!editReplyContent.value.trim()) {
    ElMessage.warning('请输入回复内容')
    return
  }
  editingReply.value = true
  try {
    const res = await merchantReplyReview(editReplyReviewId.value, editReplyContent.value.trim())
    if (res.code !== 200) throw new Error(res.message || '修改失败')
    ElMessage.success('回复修改成功')
    showReplyDialog.value = false
    await loadReviews(false)
  } catch (e) {
    ElMessage.error(e.message || '修改失败')
  } finally {
    editingReply.value = false
  }
}

const checkAvatarUrl = (url) => {
  if (!url) return ''
  return url
}

onMounted(() => {
  loadShops()
})
</script>

<style scoped lang="scss">
.merchant-review-page {
  padding-bottom: 48px;
}

.shop-selector {
  width: 220px;
}

/* 1. 顶部口碑概览卡片 */
.review-stats-card {
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg, 14px);
  padding: 18px 22px;
  margin-bottom: 18px;
  box-shadow: var(--shadow-1);
}

.stats-overview {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--border-subtle);
}

.rating-highlight-box {
  display: flex;
  align-items: center;
  gap: 14px;
}

.rating-num {
  font-family: var(--font-display, inherit);
  font-size: 32px;
  font-weight: 800;
  color: var(--text-primary);
  line-height: 1;
}

.rating-stars-wrap {
  display: flex;
  flex-direction: column;
  gap: 3px;

  .rating-hint {
    font-size: 11.5px;
    color: var(--text-secondary);
  }
}

.stats-kpi-group {
  display: flex;
  align-items: center;
  gap: 32px;
}

.kpi-mini-item {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;

  .kpi-label {
    font-size: 12px;
    color: var(--text-secondary);
  }

  .kpi-val {
    font-family: var(--font-display, inherit);
    font-size: 18px;
    font-weight: 800;
    color: var(--gray-900);

    &.has-pending {
      color: var(--text-brand);
    }
  }
}

/* 筛选标签条 */
.filter-tabs-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 14px;
  flex-wrap: wrap;
}

.filter-pill-btn {
  position: relative;
  border: 1px solid var(--border-default);
  background: var(--surface-soft);
  color: var(--gray-700);
  border-radius: var(--radius-full, 999px);
  padding: 5px 14px;
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  transition: all var(--duration-fast, 0.15s) ease;

  .pill-count {
    font-size: 11px;
    color: var(--text-secondary);
  }

  &:hover {
    border-color: var(--border-strong);
    color: var(--gray-900);
  }

  &.active {
    background: var(--brand-50);
    border-color: var(--brand-500);
    color: var(--text-brand);
    font-weight: 600;

    .pill-count {
      color: var(--text-brand);
    }
  }
}

.red-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--danger);
  margin-left: 2px;
}

/* 2. 评价卡片列表 */
.review-card-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.compact-review-card {
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg, 12px);
  padding: 16px 20px;
  box-shadow: var(--shadow-1);
  transition: all var(--duration-fast, 0.15s) ease;

  &:hover {
    border-color: var(--border-strong);
    box-shadow: 0 4px 12px rgba(0, 0, 0, 0.04);
  }

  &.is-critical {
    border-color: var(--text-danger);
  }
}

.card-header-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-bottom: 12px;
}

.user-profile {
  display: flex;
  align-items: center;
  gap: 10px;
}

.user-avatar {
  background: var(--brand-50);
  color: var(--text-brand);
  font-weight: 700;
  font-size: 14px;
  flex-shrink: 0;
}

.user-text-info {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.user-name-line {
  display: flex;
  align-items: center;
  gap: 8px;

  .nickname {
    font-size: 13.5px;
    font-weight: 700;
    color: var(--gray-900);
  }

  .rate-score {
    font-size: 12px;
    font-weight: 700;
    color: var(--text-primary);
  }
}

.review-time {
  font-size: 11.5px;
  color: var(--text-secondary);
}

.status-badge {
  font-size: 11.5px;
  font-weight: 600;
  padding: 2px 9px;
  border-radius: var(--radius-full, 999px);
  display: inline-flex;
  align-items: center;
  gap: 4px;

  &.is-replied {
    background: var(--status-success-soft);
    color: var(--text-success);
  }

  &.is-pending {
    background: var(--status-warning-soft);
    color: var(--text-brand);
  }
}

/* 评价内容 */
.review-body-text {
  .content-p {
    margin: 0;
    font-size: 14px;
    color: var(--text-primary);
    line-height: 1.6;
    overflow-wrap: anywhere;
  }
}

/* 追评区 */
.follow-up-container {
  margin-top: 10px;
  background: var(--status-warning-soft);
  border-radius: var(--radius-md, 8px);
  padding: 10px 14px;
}

.follow-up-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 4px;
}

.follow-up-tag {
  font-size: 11px;
  font-weight: 700;
  color: var(--text-brand);
}

.follow-up-time {
  font-size: 11px;
  color: var(--text-secondary);
}

.follow-up-text {
  margin: 0;
  font-size: 13px;
  color: var(--gray-700);
  line-height: 1.5;
}

/* 商家回复区 */
.merchant-reply-box {
  margin-top: 12px;
  background: var(--surface-soft);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md, 8px);
  padding: 10px 14px;
}

.reply-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 4px;
}

.reply-title {
  display: flex;
  align-items: center;
  gap: 8px;
}

.shop-tag {
  font-size: 11.5px;
  font-weight: 700;
  color: var(--text-brand);
}

.reply-timestamp {
  font-size: 11px;
  color: var(--text-secondary);
}

.edit-reply-btn {
  padding: 0;
  font-size: 11.5px;
}

.reply-message {
  margin: 0;
  font-size: 13px;
  color: var(--gray-700);
  line-height: 1.5;
  overflow-wrap: anywhere;
}

/* 未回复时的内嵌操作栏与平滑输入栏 */
.quick-reply-wrapper {
  margin-top: 12px;
}

.reply-collapsed-bar {
  display: flex;
  justify-content: flex-end;
}

.expand-reply-btn {
  font-weight: 600;
  font-size: 12.5px;
  height: 28px;
  padding: 0 12px;
}

.inline-reply-input-box {
  background: var(--surface-soft);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md, 8px);
  padding: 10px 12px;
}

.inline-reply-actions {
  margin-top: 8px;
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.submit-reply-btn {
  background: var(--brand-gradient);
  border: none;
  font-weight: 600;
  box-shadow: var(--shadow-brand);
}

@media (max-width: 760px) {
  .stats-overview {
    flex-direction: column;
    align-items: flex-start;
    gap: 12px;
  }
  .stats-kpi-group {
    width: 100%;
    justify-content: space-between;
    gap: 12px;
  }
}
</style>
