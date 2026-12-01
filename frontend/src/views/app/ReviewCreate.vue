<template>
    <div class="aux-polish review-create-page portal-container">
        <div class="page-title">
            <h1>晒单评价</h1>
            <p class="page-subtitle">告诉大家这单点的怎么样，客观的评价能帮助更多食客。</p>
        </div>

        <div class="review-form-card">
            <div class="order-summary">
                <span class="summary-icon"><el-icon><Tickets /></el-icon></span>
                <div class="summary-text">
                    <span class="summary-label">评价订单</span>
                    <span class="summary-no">#{{ form.orderId }}</span>
                </div>
                <span class="summary-tip"><el-icon><Comment /></el-icon>评价成功后将展示在店铺主页</span>
            </div>

            <el-form ref="reviewFormRef" :model="form" :rules="rules" label-position="top" class="review-form">
                <el-form-item label="综合评分" prop="rating" class="rating-item">
                    <el-rate
                        v-model="form.rating"
                        size="large"
                        show-score
                        class="review-rate"
                    />
                </el-form-item>

                <el-form-item label="评价内容" prop="content">
                    <el-input
                        v-model="form.content"
                        type="textarea"
                        :rows="6"
                        placeholder="请从菜品口味、包装、配送速度等方面说说您的感受吧..."
                        class="review-textarea"
                        resize="none"
                    />
                </el-form-item>

                <div class="form-actions">
                    <el-button size="large" :disabled="submitting" @click="router.back()">暂不评价</el-button>
                    <el-button
                        size="large"
                        type="primary"
                        class="submit-btn"
                        :loading="submitting"
                        :disabled="submitting"
                        @click="handleSubmit"
                    >
                        <el-icon class="btn-icon"><Check /></el-icon>
                        提交评价
                    </el-button>
                </div>
            </el-form>
        </div>
    </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { saveReview } from '@/api/review'
import { ElMessage } from 'element-plus'
import { Check, Comment, Tickets } from '@element-plus/icons-vue'

const route = useRoute()
const router = useRouter()
const reviewFormRef = ref(null)
const submitting = ref(false)

const rules = reactive({
    rating: [{ required: true, message: '请给出一个基础评分哦', trigger: 'change' }],
    content: [{ required: true, message: '不想随便评价？至少写几个字吧', trigger: 'blur' }]
})

const form = reactive({
    orderId: Number(route.params.id),
    rating: 5,
    content: ''
})

const handleSubmit = async () => {
    if (!reviewFormRef.value || submitting.value) return
    const valid = await reviewFormRef.value.validate().catch(() => false)
    if (!valid) return

    submitting.value = true
    try {
        const res = await saveReview(form)
        ElMessage.success(res.message || '感谢您的评价！')
        router.push('/app/reviews')
    } catch (error) {
        ElMessage.error(error.message || '评价上传失败，请稍后再试')
    } finally {
        submitting.value = false
    }
}
</script>

<style scoped>
.review-create-page {
    padding-top: 32px;
    padding-bottom: 56px;
}

.page-title {
    max-width: 720px;
    margin: 0 auto 20px;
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

.review-form-card {
    max-width: 720px;
    margin: 0 auto;
    padding: 28px 32px 32px;
    background: var(--surface-raised);
    border: 1px solid var(--border-default);
    border-radius: var(--radius-lg);
}

/* 订单摘要 */
.order-summary {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 14px 16px;
    margin-bottom: 28px;
    background: var(--brand-50);
    border: 1px solid var(--brand-100);
    border-radius: var(--radius-md);
}

.summary-icon {
    width: 38px;
    height: 38px;
    display: flex;
    align-items: center;
    justify-content: center;
    flex-shrink: 0;
    border-radius: var(--radius-md);
    background: var(--brand-100);
    color: var(--text-brand);
    font-size: 19px;
}

.summary-text {
    display: flex;
    flex-direction: column;
    gap: 2px;
}

.summary-label {
    font-size: 12px;
    color: var(--text-secondary);
}

.summary-no {
    font-family: var(--font-display);
    font-variant-numeric: tabular-nums;
    font-size: 16px;
    font-weight: 700;
    color: var(--gray-900);
}

.summary-tip {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    margin-left: auto;
    font-size: 12px;
    color: var(--text-secondary);
}

/* 表单 */
.review-form :deep(.el-form-item__label) {
    font-weight: 700;
    color: var(--gray-900);
    font-size: 14px;
    padding-bottom: 8px;
}

.review-form :deep(.el-form-item) {
    margin-bottom: 24px;
}

.review-rate {
    --el-rate-fill-color: var(--brand-300);
}

.rating-item :deep(.el-rate__icon) {
    font-size: 30px;
}

.review-rate :deep(.el-rate__text) {
    color: var(--text-brand);
    font-weight: 700;
    font-family: var(--font-display);
    font-variant-numeric: tabular-nums;
}

.review-textarea :deep(.el-textarea__inner) {
    border-radius: var(--radius-md);
    padding: 14px 16px;
    font-size: 14px;
    line-height: 1.7;
    background: var(--surface-soft);
}

.review-textarea :deep(.el-textarea__inner:focus) {
    background: var(--surface-raised);
}

.form-actions {
    display: flex;
    justify-content: flex-end;
    gap: 12px;
    margin-top: 32px;
    padding-top: 24px;
    border-top: 1px dashed var(--gray-100);
}

.submit-btn {
    min-width: 140px;
    border: none;
    font-weight: 700;
    background: var(--brand-500);
    box-shadow: var(--shadow-brand);
}

.submit-btn:hover {
    filter: brightness(1.05);
}

.btn-icon {
    margin-right: 6px;
}

@media (max-width: 640px) {
    .review-create-page {
        padding-top: var(--space-6);
    }

    .review-form-card {
        padding: 20px;
    }

    .summary-tip {
        display: none;
    }

    .form-actions {
        align-items: stretch;
        flex-direction: column-reverse;
    }

    .form-actions .el-button,
    .submit-btn {
        width: 100%;
        min-height: 44px;
        margin-left: 0;
    }
}
</style>
