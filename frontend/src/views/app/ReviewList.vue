<template>
    <div class="aux-polish review-list-page portal-container">
        <div class="page-title">
            <h1>我的评价</h1>
            <p class="page-subtitle">记录您体验过的每一道美味，您的声音能帮助更多人。</p>
        </div>

        <AsyncState
            v-if="loading || loadError"
            :loading="loading"
            :error="loadError"
            title="评价加载失败"
            loading-text="评价加载中"
            :rows="4"
            @retry="loadData"
        />

        <div v-else-if="reviewList.length === 0 && total === 0" class="empty-card">
            <el-empty description="您还没留下过脚印呢，快去点评一下美味吧~" :image-size="140">
                <el-button type="primary" @click="$router.push('/app/orders')">查看历史订单</el-button>
            </el-empty>
        </div>

        <div v-else class="review-list">
            <article class="review-card" v-for="item in reviewList" :key="item.id">

                <header class="review-head">
                    <div class="shop-info">
                        <span class="shop-avatar"><el-icon><Shop /></el-icon></span>
                        <span class="shop-name">{{ item.shopName }}</span>
                    </div>
                    <div class="review-meta">
                        <el-rate :model-value="item.rating" disabled show-score class="review-rate" />
                        <span class="review-time">{{ item.createTime }}</span>
                    </div>
                </header>

                <p class="review-content">{{ item.content || '此用户没有填写评价内容' }}</p>

                <div class="interaction-blocks">

                    <!-- 商家回复区域 -->
                    <div class="reply-quote merchant-reply" v-if="item.merchantReply">
                        <div class="quote-head">
                            <el-icon><Service /></el-icon>
                            <span class="quote-title">商家回应</span>
                            <span class="quote-time">{{ item.merchantReplyTime }}</span>
                        </div>
                        <p class="quote-text">{{ item.merchantReply }}</p>
                    </div>

                    <!-- 追评区域 -->
                    <div class="reply-quote my-follow-up" v-if="item.followUpContent">
                        <div class="quote-head">
                            <el-icon><ChatLineRound /></el-icon>
                            <span class="quote-title">我的追评</span>
                            <span class="quote-time">{{ item.followUpTime }}</span>
                        </div>
                        <p class="quote-text">{{ item.followUpContent }}</p>
                    </div>

                    <!-- 添加追评区 -->
                    <div class="add-follow-up" v-if="!item.followUpContent">
                        <el-collapse class="follow-collapse">
                            <el-collapse-item name="1">
                                <template #title>
                                    <div class="add-follow-title">
                                        <el-icon><EditPen /></el-icon> 补充几句体验？
                                    </div>
                                </template>
                                <div class="follow-up-form">
                                    <el-input
                                        v-model="followUpMap[item.id]"
                                        placeholder="过了几天，菜品口味/商家服务有新体验吗？"
                                        type="textarea"
                                        :rows="3"
                                        resize="none"
                                        class="follow-input"
                                    />
                                    <div class="form-actions">
                                        <el-button
                                            type="primary"
                                            @click="submitFollowUp(item.id)"
                                            :loading="submittingReviewId === item.id"
                                            :disabled="!followUpMap[item.id]?.trim() || submittingReviewId !== null"
                                        >
                                            提交追评
                                        </el-button>
                                    </div>
                                </div>
                            </el-collapse-item>
                        </el-collapse>
                    </div>

                </div>
            </article>
        </div>

        <div class="pagination-wrap" v-if="!loading && !loadError && total > query.size">
            <el-pagination
                background
                v-model:current-page="query.current"
                v-model:page-size="query.size"
                :page-sizes="[10, 20, 50]"
                :total="total"
                layout="total, sizes, prev, pager, next, jumper"
                @size-change="handleSizeChange"
                @current-change="handlePageChange"
            />
        </div>
    </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getMyReviews, followUpReview } from '@/api/review'
import { Shop, Service, ChatLineRound, EditPen } from '@element-plus/icons-vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { useTableQuery } from '@/composables/useTableQuery'

const followUpMap = reactive({})
const submittingReviewId = ref(null)

const {
    query,
    records: reviewList,
    total,
    loading,
    loadError,
    loadData,
    handleSizeChange,
    handlePageChange
} = useTableQuery(getMyReviews, { errorMessage: '评价加载失败，请稍后重试' })

const submitFollowUp = async (reviewId) => {
    if (submittingReviewId.value !== null) return
    const content = followUpMap[reviewId]
    if (!content || !content.trim()) {
        ElMessage.warning('请输入追评内容')
        return
    }
    submittingReviewId.value = reviewId
    try {
        const res = await followUpReview(reviewId, content.trim())
        if (res.code !== 200) throw new Error(res.message || '追评提交失败')
        ElMessage.success('追评已成功提交')
        followUpMap[reviewId] = ''
        await loadData(false)
    } catch (e) {
        ElMessage.error(e.message || '追评提交发生异常')
    } finally {
        submittingReviewId.value = null
    }
}
</script>

<style scoped>
.review-list-page {
    padding-top: 32px;
    padding-bottom: 56px;
}

.page-title {
    margin-bottom: 20px;
}

.page-title h1 {
    margin: 0;
    font-size: 24px;
    font-weight: 800;
    color: var(--gray-900);
}

.page-subtitle {
    margin: 6px 0 0;
    font-size: 13.5px;
    color: var(--text-secondary);
}

.empty-card {
    padding: 64px 0;
    background: var(--surface-raised);
    border: 1px solid var(--border-default);
    border-radius: var(--radius-lg);
}

.review-list {
    display: flex;
    flex-direction: column;
    gap: 14px;
}

.review-card {
    background: var(--surface-raised);
    border: 1px solid var(--border-default);
    border-radius: var(--radius-lg);
    padding: 20px 24px;
    transition: box-shadow var(--duration-fast);
}

.review-card:hover {
    box-shadow: var(--shadow-2);
}

/* 头部：店铺 + 评分 */
.review-head {
    display: flex;
    justify-content: space-between;
    align-items: center;
    gap: 16px;
    flex-wrap: wrap;
    padding-bottom: 14px;
    margin-bottom: 14px;
    border-bottom: 1px dashed var(--gray-100);
}

.shop-info {
    display: flex;
    align-items: center;
    gap: 10px;
}

.shop-avatar {
    width: 34px;
    height: 34px;
    display: flex;
    align-items: center;
    justify-content: center;
    border-radius: var(--radius-md);
    background: var(--brand-100);
    color: var(--text-brand);
    font-size: 17px;
}

.shop-name {
    font-size: 15px;
    font-weight: 700;
    color: var(--gray-900);
}

.review-meta {
    display: flex;
    align-items: center;
    gap: 12px;
}

.review-rate {
    --el-rate-fill-color: var(--brand-300);
}

.review-rate :deep(.el-rate__text) {
    color: var(--text-brand);
    font-weight: 700;
    font-family: var(--font-display);
    font-variant-numeric: tabular-nums;
}

.review-time {
    font-size: 12px;
    color: var(--text-secondary);
    font-variant-numeric: tabular-nums;
}

/* 评价内容 */
.review-content {
    margin: 0 0 14px;
    color: var(--gray-700);
    font-size: 14.5px;
    line-height: 1.8;
}

/* 回复 / 追评引用块 */
.interaction-blocks {
    display: flex;
    flex-direction: column;
    gap: 10px;
}

.reply-quote {
    border-radius: var(--radius-md);
    padding: 12px 16px;
    font-size: 13.5px;
}

.reply-quote.merchant-reply {
    background: var(--brand-50);
    border-left: 1px solid var(--border-default);
}

.reply-quote.my-follow-up {
    background: color-mix(in srgb, var(--info) 12%, transparent);
    border-left: 1px solid var(--border-default);
}

.quote-head {
    display: flex;
    align-items: center;
    gap: 6px;
    margin-bottom: 6px;
}

.merchant-reply .quote-head {
    color: var(--text-brand);
}

.my-follow-up .quote-head {
    color: var(--info);
}

.quote-title {
    font-weight: 700;
    font-size: 13px;
}

.quote-time {
    margin-left: auto;
    font-size: 12px;
    color: var(--text-secondary);
    font-variant-numeric: tabular-nums;
}

.quote-text {
    margin: 0;
    color: var(--gray-700);
    line-height: 1.7;
}

/* 追评表单 */
.follow-collapse {
    border-top: none;
    border-bottom: none;
    --el-collapse-header-bg-color: transparent;
    --el-collapse-content-bg-color: transparent;
}

.follow-collapse :deep(.el-collapse-item__header) {
    border-bottom: none;
    height: auto;
    line-height: inherit;
}

.follow-collapse :deep(.el-collapse-item__wrap) {
    border-bottom: none;
}

.add-follow-title {
    display: flex;
    align-items: center;
    gap: 8px;
    width: 100%;
    padding: 8px 14px;
    border-radius: var(--radius-md);
    background: var(--gray-50);
    color: var(--text-secondary);
    font-size: 13.5px;
    font-weight: 600;
    transition: color var(--duration-fast), background var(--duration-fast);
}

.add-follow-title:hover {
    color: var(--text-brand);
    background: var(--brand-50);
}

.follow-up-form {
    padding-top: 12px;
}

.follow-input :deep(.el-textarea__inner) {
    border-radius: var(--radius-md);
    padding: 10px 14px;
    font-size: 13.5px;
}

.form-actions {
    display: flex;
    justify-content: flex-end;
    margin-top: 12px;
}

.pagination-wrap {
    display: flex;
    justify-content: center;
    margin-top: 24px;
}

@media (max-width: 640px) {
    .review-list-page {
        padding-top: var(--space-6);
    }

    .review-card {
        padding: var(--space-4);
    }

    .review-head,
    .review-meta {
        align-items: flex-start;
        flex-direction: column;
    }

    .review-meta {
        gap: var(--space-2);
    }

    .quote-head {
        align-items: flex-start;
        flex-wrap: wrap;
    }

    .quote-time {
        width: 100%;
        margin-left: 0;
    }

    .pagination-wrap {
        justify-content: flex-start;
        overflow-x: auto;
        padding-bottom: var(--space-2);
    }
}
</style>
