<template>
    <div class="console-page merchant-polish marketing-manage-page" v-loading="shopsLoading">
        <ConsolePageHeader title="营销管理" description="为店铺配置优惠券和满减活动，保存后立即生效" :icon="Present">
            <template #actions>
            <div class="shop-switcher" v-if="shops.length">
                <el-select
                    v-model="selectedMerchantId"
                    class="shop-select"
                    placeholder="选择店铺"
                    aria-label="选择营销店铺"
                    :disabled="shops.length <= 1"
                    @change="handleShopChange"
                >
                    <el-option
                        v-for="shop in shops"
                        :key="shop.id"
                        :label="getShopName(shop)"
                        :value="shop.id"
                    />
                </el-select>
            </div>
            </template>
        </ConsolePageHeader>

        <AsyncState v-if="shopsError" :error="shopsError" title="营销店铺加载失败" @retry="loadShops" />
        <el-empty
            v-else-if="!shopsLoading && shops.length === 0"
            class="approval-empty"
            description="暂无已审核通过的店铺"
        >
            <p class="empty-help">营销工具会在店铺审核通过后开放，可先前往店铺管理查看审核进度。</p>
        </el-empty>

        <template v-else-if="selectedMerchantId">
            <div v-if="!couponError && !activityError" class="summary-grid" :aria-busy="couponLoading || activityLoading">
                <div class="summary-item">
                    <span class="summary-label">优惠券数量</span>
                    <strong class="summary-value">{{ couponCount }}</strong>
                </div>
                <div class="summary-item">
                    <span class="summary-label">满减活动数量</span>
                    <strong class="summary-value">{{ activityCount }}</strong>
                </div>
                <div class="summary-item">
                    <span class="summary-label">生效中配置</span>
                    <strong class="summary-value">{{ runningCount }}</strong>
                </div>
            </div>

            <div class="content-panel">
                <el-tabs v-model="activeTab" class="marketing-tabs">
                    <el-tab-pane label="优惠券" name="coupons">
                        <div class="table-toolbar">
                            <div>
                                <h3 class="section-title">优惠券</h3>
                                <p class="section-desc">配置店铺可领取的折扣券、满减券与代金券。</p>
                            </div>
                            <div class="toolbar-actions">
                                <el-button :icon="Refresh" @click="loadCoupons" :loading="couponLoading">
                                    刷新
                                </el-button>
                                <el-button type="primary" :icon="Plus" @click="openCouponCreate">
                                    新增优惠券
                                </el-button>
                            </div>
                        </div>

                        <p class="table-scroll-hint">表格可左右滑动查看完整信息与操作</p>
                        <AsyncState v-if="couponError" :error="couponError" title="优惠券列表暂不可用" @retry="loadCoupons" />
                        <el-table v-else
                            :data="couponList"
                            v-loading="couponLoading"
                            class="data-table"
                            :header-cell-style="tableHeaderStyle"
                            :row-style="tableRowStyle"
                            empty-text="暂无优惠券"
                        >
                            <el-table-column label="名称" min-width="220">
                                <template #default="{ row }">
                                    <div class="name-cell">
                                        <strong>{{ row.name || '-' }}</strong>
                                        <span>{{ getCouponTypeName(row.type) }}</span>
                                    </div>
                                </template>
                            </el-table-column>

                            <el-table-column label="面值" width="150" align="center">
                                <template #default="{ row }">
                                    <span class="amount-text">{{ formatCouponValue(row) }}</span>
                                </template>
                            </el-table-column>

                            <el-table-column label="使用门槛" width="150" align="center">
                                <template #default="{ row }">
                                    {{ formatMinAmount(row.minAmount) }}
                                </template>
                            </el-table-column>

                            <el-table-column label="库存" width="160" align="center">
                                <template #default="{ row }">
                                    <div class="stock-cell">
                                        <span>总量 {{ formatStock(row.totalCount, true) }}</span>
                                        <span>剩余 {{ row.totalCount === 0 ? '不限量' : formatStock(row.remainCount) }}</span>
                                    </div>
                                </template>
                            </el-table-column>

                            <el-table-column label="有效期" min-width="210">
                                <template #default="{ row }">
                                    <div class="time-cell">
                                        <span>{{ formatTime(row.startTime) }}</span>
                                        <span>{{ formatTime(row.endTime) }}</span>
                                    </div>
                                </template>
                            </el-table-column>

                            <el-table-column label="状态" width="120" align="center">
                                <template #default="{ row }">
                                    <el-tag :type="getRuntimeStatusMeta(row).type" effect="light">
                                        {{ getRuntimeStatusMeta(row).label }}
                                    </el-tag>
                                </template>
                            </el-table-column>

                            <el-table-column label="操作" width="170" align="center" fixed="right">
                                <template #default="{ row }">
                                    <div class="row-actions">
                                        <el-button link type="primary" @click="openCouponEdit(row)">编辑</el-button>
                                        <el-button
                                            link
                                            type="danger"
                                            :loading="couponDeletingId === row.id"
                                            :disabled="couponDeletingId !== null"
                                            @click="handleCouponDelete(row)"
                                        >删除</el-button>
                                    </div>
                                </template>
                            </el-table-column>
                        </el-table>
                    </el-tab-pane>

                    <el-tab-pane label="满减活动" name="activities">
                        <div class="table-toolbar">
                            <div>
                                <h3 class="section-title">满减活动</h3>
                                <p class="section-desc">配置订单金额达到门槛后的阶梯减免规则。</p>
                            </div>
                            <div class="toolbar-actions">
                                <el-button :icon="Refresh" @click="loadActivities" :loading="activityLoading">
                                    刷新
                                </el-button>
                                <el-button type="primary" :icon="Plus" @click="openActivityCreate">
                                    新增满减活动
                                </el-button>
                            </div>
                        </div>

                        <AsyncState v-if="activityError" :error="activityError" title="满减活动暂不可用" @retry="loadActivities" />
                        <el-table v-else
                            :data="activityList"
                            v-loading="activityLoading"
                            class="data-table"
                            :header-cell-style="tableHeaderStyle"
                            :row-style="tableRowStyle"
                            empty-text="暂无满减活动"
                        >
                            <el-table-column label="名称" min-width="210">
                                <template #default="{ row }">
                                    <strong>{{ row.name || '-' }}</strong>
                                </template>
                            </el-table-column>

                            <el-table-column label="描述" min-width="220" show-overflow-tooltip>
                                <template #default="{ row }">
                                    {{ row.description || '未填写' }}
                                </template>
                            </el-table-column>

                            <el-table-column label="规则" min-width="260">
                                <template #default="{ row }">
                                    <div class="rule-chip-list">
                                        <el-tag
                                            v-for="(rule, index) in parseRules(row.rules)"
                                            :key="index"
                                            type="danger"
                                            effect="plain"
                                        >
                                            {{ formatRule(rule) }}
                                        </el-tag>
                                        <span v-if="parseRules(row.rules).length === 0" class="muted-text">未配置</span>
                                    </div>
                                </template>
                            </el-table-column>

                            <el-table-column label="有效期" min-width="210">
                                <template #default="{ row }">
                                    <div class="time-cell">
                                        <span>{{ formatTime(row.startTime) }}</span>
                                        <span>{{ formatTime(row.endTime) }}</span>
                                    </div>
                                </template>
                            </el-table-column>

                            <el-table-column label="状态" width="120" align="center">
                                <template #default="{ row }">
                                    <el-tag :type="getRuntimeStatusMeta(row).type" effect="light">
                                        {{ getRuntimeStatusMeta(row).label }}
                                    </el-tag>
                                </template>
                            </el-table-column>

                            <el-table-column label="操作" width="170" align="center" fixed="right">
                                <template #default="{ row }">
                                    <div class="row-actions">
                                        <el-button link type="primary" @click="openActivityEdit(row)">编辑</el-button>
                                        <el-button
                                            link
                                            type="danger"
                                            :loading="activityDeletingId === row.id"
                                            :disabled="activityDeletingId !== null"
                                            @click="handleActivityDelete(row)"
                                        >删除</el-button>
                                    </div>
                                </template>
                            </el-table-column>
                        </el-table>
                    </el-tab-pane>
                </el-tabs>
            </div>
        </template>

        <!-- 优惠券弹窗（基于 AppDialog 重构） -->
        <AppDialog class="merchant-polish-dialog"
            v-model="couponDialogVisible"
            :title="couponEditing ? '编辑优惠券' : '新增优惠券'"
            :subtitle="couponEditing ? '调整卡券面值、使用门槛与发放库存' : '配置商户专属满减券、折扣券或代金券'"
            :icon="Ticket"
            width="660px"
            confirm-text="保存"
            :confirm-loading="couponSaving"
            @confirm="saveCoupon"
            @cancel="couponDialogVisible = false"
            @closed="resetCouponForm"
        >
            <el-form :model="couponForm" label-width="110px" label-position="left" class="marketing-form">
                <el-form-item label="优惠券名称" required>
                    <el-input v-model="couponForm.name" placeholder="例如：新客满 30 减 5" maxlength="40" show-word-limit />
                </el-form-item>

                <el-form-item label="优惠券类型" required>
                    <el-select v-model="couponForm.type" class="full-width" placeholder="请选择类型">
                        <el-option label="满减券" value="REDUCE" />
                        <el-option label="折扣券" value="DISCOUNT" />
                        <el-option label="代金券" value="CASH" />
                    </el-select>
                </el-form-item>

                <div class="form-row">
                    <el-form-item label="面值" required class="form-item-half">
                        <el-input-number
                            v-model="couponForm.value"
                            :min="0"
                            :precision="2"
                            controls-position="right"
                            class="full-width"
                        />
                        <div v-if="couponForm.type === 'DISCOUNT'" class="field-hint">
                            <span>按顾客实付比例填写，85 表示 8.5 折</span>
                            <strong v-if="discountPreview">{{ discountPreview }}</strong>
                        </div>
                    </el-form-item>
                    <el-form-item label="使用门槛" required class="form-item-half">
                        <el-input-number
                            v-model="couponForm.minAmount"
                            :min="0"
                            :precision="2"
                            controls-position="right"
                            class="full-width"
                        />
                    </el-form-item>
                </div>

                <div class="form-row">
                    <el-form-item label="发行总量" required class="form-item-half">
                        <el-input-number
                            v-model="couponForm.totalCount"
                            :min="0"
                            :step="10"
                            controls-position="right"
                            class="full-width"
                        />
                    </el-form-item>
                    <el-form-item label="单人限领" required class="form-item-half">
                        <el-input-number
                            v-model="couponForm.eachLimit"
                            :min="1"
                            controls-position="right"
                            class="full-width"
                        />
                    </el-form-item>
                </div>

                <el-form-item label="有效时间" required>
                    <el-date-picker
                        v-model="couponTimeRange"
                        type="datetimerange"
                        value-format="YYYY-MM-DD HH:mm:ss"
                        start-placeholder="开始时间"
                        end-placeholder="结束时间"
                        range-separator="至"
                        class="full-width"
                    />
                </el-form-item>
            </el-form>
        </AppDialog>

        <!-- 满减活动弹窗（基于 AppDialog 重构） -->
        <AppDialog class="merchant-polish-dialog"
            v-model="activityDialogVisible"
            :title="activityEditing ? '编辑满减活动' : '新增满减活动'"
            :subtitle="activityEditing ? '调整阶梯满减规则与活动周期' : '配置商户多级满减活动与排期'"
            :icon="Present"
            width="720px"
            confirm-text="保存"
            :confirm-loading="activitySaving"
            @confirm="saveActivity"
            @cancel="activityDialogVisible = false"
            @closed="resetActivityForm"
        >
            <el-form :model="activityForm" label-width="110px" label-position="left" class="marketing-form">
                <el-form-item label="活动名称" required>
                    <el-input v-model="activityForm.name" placeholder="例如：午市满减" maxlength="40" show-word-limit />
                </el-form-item>

                <el-form-item label="活动描述">
                    <el-input
                        v-model="activityForm.description"
                        type="textarea"
                        :rows="3"
                        resize="none"
                        maxlength="120"
                        show-word-limit
                        placeholder="填写用户端展示文案或内部备注"
                    />
                </el-form-item>

                <el-form-item label="阶梯规则" required>
                    <div class="rules-editor">
                        <div v-for="(rule, index) in rulesList" :key="index" class="rule-row">
                            <span class="rule-index">阶梯 {{ index + 1 }}</span>
                            <span class="rule-label">满</span>
                            <el-input-number
                                v-model="rule.threshold"
                                :min="0"
                                :precision="2"
                                controls-position="right"
                                class="rule-number"
                            />
                            <span class="rule-label">减</span>
                            <el-input-number
                                v-model="rule.reduce"
                                :min="0"
                                :precision="2"
                                controls-position="right"
                                class="rule-number"
                            />
                            <el-button
                                :icon="Delete"
                                aria-label="删除阶梯规则"
                                type="danger"
                                plain
                                circle
                                :disabled="rulesList.length === 1"
                                @click="removeRule(index)"
                            />
                        </div>

                        <el-button :icon="Plus" plain @click="addRule">添加阶梯规则</el-button>
                    </div>
                </el-form-item>

                <el-form-item label="有效时间" required>
                    <el-date-picker
                        v-model="activityTimeRange"
                        type="datetimerange"
                        value-format="YYYY-MM-DD HH:mm:ss"
                        start-placeholder="开始时间"
                        end-placeholder="结束时间"
                        range-separator="至"
                        class="full-width"
                    />
                </el-form-item>
            </el-form>
        </AppDialog>
    </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppDialog from '@/components/common/AppDialog.vue'
import { Delete, Plus, Present, Refresh, Ticket } from '@element-plus/icons-vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { getMyMerchants } from '@/api/merchant'
import {
    createMerchantActivity,
    createMerchantCoupon,
    deleteMerchantActivity,
    deleteMerchantCoupon,
    getMerchantActivityList,
    getMerchantCouponList,
    updateMerchantActivity,
    updateMerchantCoupon
} from '@/api/merchantMarketing'

const tableHeaderStyle = {
    background: 'var(--surface-soft)',
    color: 'var(--text-secondary)',
    fontWeight: '600',
    height: '52px'
}
const tableRowStyle = { height: '64px' }

const shops = ref([])
const shopsError = ref('')
const couponError = ref('')
const activityError = ref('')
const shopsLoading = ref(false)
const selectedMerchantId = ref(null)
const activeTab = ref('coupons')

const couponList = ref([])
const couponTotal = ref(0)
const couponLoading = ref(false)
const couponSaving = ref(false)
const couponDeletingId = ref(null)
const couponDialogVisible = ref(false)
const couponEditing = ref(false)
const couponEditId = ref(null)
const couponTimeRange = ref([])

const activityList = ref([])
const activityTotal = ref(0)
const activityLoading = ref(false)
const activitySaving = ref(false)
const activityDeletingId = ref(null)
const activityDialogVisible = ref(false)
const activityEditing = ref(false)
const activityEditId = ref(null)
const activityTimeRange = ref([])
const rulesList = ref([{ threshold: 50, reduce: 5 }])

const couponForm = reactive({
    name: '',
    type: 'REDUCE',
    value: 10,
    minAmount: 0,
    totalCount: 100,
    eachLimit: 1
})

const activityForm = reactive({
    name: '',
    description: ''
})

const couponCount = computed(() => couponTotal.value || couponList.value.length)
// 折扣券面值是实付百分比，商家按「几折」填成 8.5 时实际是 0.85 折。实时换算成折数让误填在保存前就能看出来；
// 最低折扣由后端配置校验并返回提示，这里不硬编码下限。
const discountPreview = computed(() => {
    const value = Number(couponForm.value)
    if (couponForm.type !== 'DISCOUNT' || !Number.isFinite(value) || value <= 0 || value > 100) return ''
    if (value === 100) return '当前不打折，顾客按原价支付'
    return `当前 ${Number((value / 10).toFixed(3))} 折，顾客支付原价的 ${Number(value.toFixed(2))}%`
})
const activityCount = computed(() => activityTotal.value || activityList.value.length)
const runningCount = computed(() => {
    const couponRunning = couponList.value.filter(item => getRuntimeStatusMeta(item).label === '生效中').length
    const activityRunning = activityList.value.filter(item => getRuntimeStatusMeta(item).label === '生效中').length
    return couponRunning + activityRunning
})

const pageQuery = computed(() => ({
    merchantId: selectedMerchantId.value,
    current: 1,
    size: 50
}))

const loadShops = async () => {
    shopsLoading.value = true
    shopsError.value = ''
    try {
        const res = await getMyMerchants()
        if (res.code !== 200) throw new Error(res.message || '营销店铺加载失败')
        shops.value = Array.isArray(res.data) ? res.data : []
        if (shops.value.length > 0) {
            selectedMerchantId.value = shops.value[0].id
            await loadMarketingData()
        } else {
            selectedMerchantId.value = null
            couponList.value = []
            activityList.value = []
            couponTotal.value = 0
            activityTotal.value = 0
        }
    } catch (error) {
        shopsError.value = error.message || '营销店铺加载失败，请重新加载'
        ElMessage.error(error.message || '加载店铺失败')
    } finally {
        shopsLoading.value = false
    }
}

const loadMarketingData = async () => {
    if (!selectedMerchantId.value) return
    await Promise.all([loadCoupons(), loadActivities()])
}

const loadCoupons = async () => {
    if (!selectedMerchantId.value) return
    couponLoading.value = true
    couponError.value = ''
    try {
        const res = await getMerchantCouponList(pageQuery.value)
        if (res.code !== 200) throw new Error(res.message || '优惠券加载失败')
        couponList.value = getRecords(res.data)
        couponTotal.value = getTotal(res.data, couponList.value.length)
    } catch (error) {
        couponError.value = error.message || '优惠券加载失败，请重新加载'
        ElMessage.error(error.message || '加载优惠券失败')
    } finally {
        couponLoading.value = false
    }
}

const loadActivities = async () => {
    if (!selectedMerchantId.value) return
    activityLoading.value = true
    activityError.value = ''
    try {
        const res = await getMerchantActivityList(pageQuery.value)
        if (res.code !== 200) throw new Error(res.message || '满减活动加载失败')
        activityList.value = getRecords(res.data)
        activityTotal.value = getTotal(res.data, activityList.value.length)
    } catch (error) {
        activityError.value = error.message || '满减活动加载失败，请重新加载'
        ElMessage.error(error.message || '加载满减活动失败')
    } finally {
        activityLoading.value = false
    }
}

const getRecords = data => {
    if (Array.isArray(data)) return data
    if (Array.isArray(data?.records)) return data.records
    return []
}

const getTotal = (data, fallback) => {
    if (typeof data?.total === 'number') return data.total
    return fallback
}

const handleShopChange = async () => {
    couponDialogVisible.value = false
    activityDialogVisible.value = false
    await loadMarketingData()
}

const openCouponCreate = () => {
    if (!selectedMerchantId.value) {
        ElMessage.warning('请先选择已审核通过的店铺')
        return
    }
    resetCouponForm()
    couponDialogVisible.value = true
}

const openCouponEdit = row => {
    couponEditing.value = true
    couponEditId.value = row.id
    Object.assign(couponForm, {
        name: row.name || '',
        type: row.type || 'REDUCE',
        value: normalizeNumber(row.value, 10),
        minAmount: normalizeNumber(row.minAmount, 0),
        totalCount: normalizeNumber(row.totalCount, 0),
        eachLimit: normalizeNumber(row.eachLimit, 1)
    })
    couponTimeRange.value = buildRangeValue(row)
    couponDialogVisible.value = true
}

const saveCoupon = async () => {
    if (!selectedMerchantId.value) {
        ElMessage.warning('请先选择已审核通过的店铺')
        return
    }
    if (!couponForm.name.trim()) {
        ElMessage.warning('请填写优惠券名称')
        return
    }
    if (!hasTimeRange(couponTimeRange.value)) {
        ElMessage.warning('请选择优惠券有效时间')
        return
    }
    if (Number(couponForm.value) <= 0) {
        ElMessage.warning('优惠券面值必须大于 0')
        return
    }
    if (couponForm.type === 'DISCOUNT' && Number(couponForm.value) > 100) {
        ElMessage.warning('折扣券面值不能超过 100')
        return
    }

    const payload = {
        ...couponForm,
        merchantId: selectedMerchantId.value,
        ...buildTimePayload(couponTimeRange.value)
    }

    couponSaving.value = true
    try {
        if (couponEditing.value) {
            await updateMerchantCoupon(couponEditId.value, payload)
            ElMessage.success('优惠券已更新')
        } else {
            await createMerchantCoupon(payload)
            ElMessage.success('优惠券已创建')
        }
        couponDialogVisible.value = false
        await loadCoupons()
    } catch (error) {
        ElMessage.error(error.message || '保存优惠券失败')
    } finally {
        couponSaving.value = false
    }
}

const handleCouponDelete = async row => {
    if (couponDeletingId.value !== null) return
    try {
        await ElMessageBox.confirm(`确定删除「${row.name || '该优惠券'}」吗？删除后用户将无法继续领取。`, '删除优惠券', {
            type: 'warning',
            confirmButtonText: '删除',
            cancelButtonText: '取消',
            confirmButtonClass: 'el-button--danger'
        })
        couponDeletingId.value = row.id
        await deleteMerchantCoupon(row.id)
        ElMessage.success('优惠券已删除')
        await loadCoupons()
    } catch (error) {
        if (error !== 'cancel' && error !== 'close') {
            ElMessage.error(error.message || '删除优惠券失败')
        }
    } finally {
        couponDeletingId.value = null
    }
}

const openActivityCreate = () => {
    if (!selectedMerchantId.value) {
        ElMessage.warning('请先选择已审核通过的店铺')
        return
    }
    resetActivityForm()
    activityDialogVisible.value = true
}

const openActivityEdit = row => {
    activityEditing.value = true
    activityEditId.value = row.id
    Object.assign(activityForm, {
        name: row.name || '',
        description: row.description || ''
    })
    rulesList.value = parseRules(row.rules)
    if (rulesList.value.length === 0) {
        rulesList.value = [{ threshold: 50, reduce: 5 }]
    }
    activityTimeRange.value = buildRangeValue(row)
    activityDialogVisible.value = true
}

const saveActivity = async () => {
    if (!selectedMerchantId.value) {
        ElMessage.warning('请先选择已审核通过的店铺')
        return
    }
    if (!activityForm.name.trim()) {
        ElMessage.warning('请填写满减活动名称')
        return
    }
    if (!hasTimeRange(activityTimeRange.value)) {
        ElMessage.warning('请选择满减活动有效时间')
        return
    }
    if (rulesList.value.length === 0) {
        ElMessage.warning('请至少配置一项满减规则')
        return
    }
    rulesList.value = normalizeRulesPayload()
    if (rulesList.value.some(isInvalidRule)) {
        ElMessage.warning('满减规则的门槛和减免金额都必须大于 0')
        return
    }

    const payload = {
        ...activityForm,
        merchantId: selectedMerchantId.value,
        rules: JSON.stringify(rulesList.value),
        ...buildTimePayload(activityTimeRange.value)
    }

    activitySaving.value = true
    try {
        if (activityEditing.value) {
            await updateMerchantActivity(activityEditId.value, payload)
            ElMessage.success('满减活动已更新')
        } else {
            await createMerchantActivity(payload)
            ElMessage.success('满减活动已创建')
        }
        activityDialogVisible.value = false
        await loadActivities()
    } catch (error) {
        ElMessage.error(error.message || '保存满减活动失败')
    } finally {
        activitySaving.value = false
    }
}

const handleActivityDelete = async row => {
    if (activityDeletingId.value !== null) return
    try {
        await ElMessageBox.confirm(`确定删除「${row.name || '该满减活动'}」吗？删除后活动将停止对新订单生效。`, '删除满减活动', {
            type: 'warning',
            confirmButtonText: '删除',
            cancelButtonText: '取消',
            confirmButtonClass: 'el-button--danger'
        })
        activityDeletingId.value = row.id
        await deleteMerchantActivity(row.id)
        ElMessage.success('满减活动已删除')
        await loadActivities()
    } catch (error) {
        if (error !== 'cancel' && error !== 'close') {
            ElMessage.error(error.message || '删除满减活动失败')
        }
    } finally {
        activityDeletingId.value = null
    }
}

const resetCouponForm = () => {
    couponEditing.value = false
    couponEditId.value = null
    Object.assign(couponForm, {
        name: '',
        type: 'REDUCE',
        value: 10,
        minAmount: 0,
        totalCount: 100,
        eachLimit: 1
    })
    couponTimeRange.value = []
}

const resetActivityForm = () => {
    activityEditing.value = false
    activityEditId.value = null
    Object.assign(activityForm, {
        name: '',
        description: ''
    })
    rulesList.value = [{ threshold: 50, reduce: 5 }]
    activityTimeRange.value = []
}

const addRule = () => {
    rulesList.value.push({ threshold: 0, reduce: 0 })
}

const removeRule = index => {
    if (rulesList.value.length === 1) return
    rulesList.value.splice(index, 1)
}

const normalizeRulesPayload = () => rulesList.value.map(rule => ({
    threshold: Number(rule.threshold),
    reduce: Number(rule.reduce)
}))

const isInvalidRule = rule => !Number.isFinite(rule.threshold)
    || !Number.isFinite(rule.reduce)
    || rule.threshold <= 0
    || rule.reduce <= 0

const runtimeStatusMap = {
    NOT_STARTED: { label: '未开始', type: 'warning' },
    RUNNING: { label: '生效中', type: 'success' },
    ACTIVE: { label: '生效中', type: 'success' },
    ENABLED: { label: '生效中', type: 'success' },
    ENDED: { label: '已结束', type: 'info' },
    EXPIRED: { label: '已结束', type: 'info' },
    DISABLED: { label: '已停用', type: 'danger' },
    INACTIVE: { label: '已停用', type: 'danger' }
}

const getRuntimeStatusMeta = row => {
    const status = row.runtimeStatus || row.status
    return runtimeStatusMap[status] || { label: status || '未知', type: 'info' }
}

const getCouponTypeName = type => {
    const names = {
        DISCOUNT: '折扣券',
        REDUCE: '满减券',
        CASH: '代金券'
    }
    return names[type] || '优惠券'
}

const formatCouponValue = row => {
    const value = normalizeNumber(row.value, 0)
    if (row.type === 'DISCOUNT') return `${parseFloat((value / 10).toFixed(1))} 折`
    return `减 ${formatMoney(value)} 元`
}

const formatMinAmount = value => {
    const amount = normalizeNumber(value, 0)
    return amount > 0 ? `满 ${formatMoney(amount)} 元` : '无门槛'
}

const formatStock = (value, zeroUnlimited = false) => {
    if (value === null || value === undefined) return '-'
    const stock = Number(value)
    return zeroUnlimited && stock === 0 ? '不限量' : `${stock} 张`
}

const parseRules = rules => {
    if (!rules) return []
    if (Array.isArray(rules)) return rules
    try {
        const parsed = JSON.parse(rules)
        return Array.isArray(parsed) ? parsed : []
    } catch {
        return []
    }
}

const formatRule = rule => `满 ${formatMoney(rule.threshold)} 减 ${formatMoney(rule.reduce)}`

const buildTimePayload = range => ({
    startTime: range?.[0] || '',
    endTime: range?.[1] || ''
})

const buildRangeValue = row => {
    if (!row.startTime || !row.endTime) return []
    return [normalizeDateTime(row.startTime), normalizeDateTime(row.endTime)]
}

const hasTimeRange = range => Array.isArray(range) && Boolean(range[0]) && Boolean(range[1])

const normalizeDateTime = value => {
    if (!value) return ''
    if (typeof value === 'string') {
        return value.replace('T', ' ').slice(0, 19)
    }
    return formatTime(value)
}

const formatTime = value => {
    if (!value) return '-'
    return String(value).replace('T', ' ').slice(0, 16)
}

const formatMoney = value => {
    const amount = normalizeNumber(value, 0)
    return Number.isInteger(amount) ? String(amount) : amount.toFixed(2)
}

const normalizeNumber = (value, fallback) => {
    const number = Number(value)
    return Number.isFinite(number) ? number : fallback
}

const getShopName = shop => shop.shopName || shop.name || `店铺 ${shop.id}`

onMounted(loadShops)
</script>

<style scoped>
.marketing-manage-page {
    min-height: 100%;
}

.shop-switcher {
    display: flex;
    align-items: center;
    gap: 10px;
    flex-shrink: 0;
}

.shop-select {
    width: 220px;
}

.approval-empty,
.content-panel,
.summary-item {
    border: 1px solid var(--border-default);
    border-radius: var(--radius-md);
    background: var(--surface-raised);
}

.approval-empty {
    padding: 64px 24px;
}

.empty-help {
    margin: 8px 0 0;
    color: var(--text-secondary);
    font-size: 14px;
}

.summary-grid {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 12px;
    margin-bottom: 16px;
}

.summary-item {
    display: flex;
    flex-direction: column;
    gap: 8px;
    padding: 16px 18px;
}

.summary-label {
    color: var(--text-secondary);
    font-size: 13px;
}

.summary-value {
    color: var(--text-primary);
    font-size: 24px;
    line-height: 1;
}

.content-panel {
    padding: 16px;
}

.marketing-tabs :deep(.el-tabs__header) {
    margin-bottom: 16px;
}

.table-toolbar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 16px;
    margin-bottom: 14px;
}

.section-title {
    margin: 0 0 6px;
    color: var(--text-primary);
    font-size: 17px;
    font-weight: 700;
}

.section-desc {
    margin: 0;
    color: var(--text-secondary);
    font-size: 13px;
}

.toolbar-actions {
    display: flex;
    align-items: center;
    gap: 10px;
    flex-shrink: 0;
}

.data-table {
    width: 100%;
    border: 1px solid var(--border-default);
    border-radius: 8px;
    overflow: hidden;
}

.name-cell,
.stock-cell,
.time-cell {
    display: flex;
    flex-direction: column;
    gap: 4px;
}

.name-cell span,
.stock-cell span,
.time-cell span,
.muted-text {
    color: var(--text-secondary);
    font-size: 12px;
}

.amount-text {
    color: var(--text-brand);
    font-weight: 700;
}

.row-actions {
    display: flex;
    justify-content: center;
    gap: 10px;
}

.rule-chip-list {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
}

.marketing-form {
    padding-right: 6px;
}

.form-row {
    display: flex;
    gap: 16px;
}

.form-item-half {
    flex: 1;
}

.full-width {
    width: 100%;
}

.field-hint {
    display: flex;
    flex-direction: column;
    gap: 2px;
    width: 100%;
    margin-top: 6px;
    color: var(--text-secondary);
    font-size: 12px;
    line-height: 1.5;
}

.field-hint strong {
    color: var(--text-brand);
    font-weight: 600;
}

.rules-editor {
    width: 100%;
    display: flex;
    flex-direction: column;
    gap: 12px;
}

.rule-row {
    display: flex;
    align-items: center;
    gap: 10px;
    min-height: 44px;
    padding: 10px;
    border: 1px solid var(--border-default);
    border-radius: var(--radius-sm);
    background: var(--surface-soft);
}

.rule-index {
    min-width: 58px;
    color: var(--text-secondary);
    font-size: 13px;
    font-weight: 600;
}

.rule-label {
    color: var(--text-secondary);
    font-size: 13px;
    white-space: nowrap;
}

.rule-number {
    width: 130px;
}

.dialog-footer {
    display: flex;
    justify-content: flex-end;
    gap: 10px;
}

:deep(.custom-dialog .el-dialog__header) {
    margin-right: 0;
    padding: 18px 24px;
    border-bottom: 1px solid var(--border-subtle);
}

:deep(.custom-dialog .el-dialog__body) {
    padding: 22px 24px;
}

:deep(.custom-dialog .el-dialog__footer) {
    padding: 14px 24px 20px;
    border-top: 1px solid var(--border-subtle);
}

@media (max-width: 768px) {
    .table-toolbar,
    .form-row {
        align-items: stretch;
        flex-direction: column;
    }

    .shop-switcher,
    .toolbar-actions {
        width: 100%;
    }

    .shop-select,
    .toolbar-actions .el-button {
        width: 100%;
    }

    .summary-grid {
        grid-template-columns: 1fr;
    }

    .rule-row {
        align-items: flex-start;
        flex-wrap: wrap;
    }
}
</style>

<style scoped>
@media (max-width: 768px) {
  .summary-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; }
  .summary-item { padding: 12px; }
  .summary-label { font-size: 12px; }
}
</style>
