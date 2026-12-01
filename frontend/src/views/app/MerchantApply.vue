<template>
  <div class="aux-polish merchant-apply-page portal-container">
    <header class="page-heading">
      <div class="heading-main">
        <router-link to="/app/home" class="back-link">
          <el-icon><ArrowLeft /></el-icon>
          返回点餐首页
        </router-link>
        <h1>{{ headingTitle }}</h1>
        <p>{{ headingDescription }}</p>
      </div>
      <div class="heading-meta" aria-label="审核时效">
        <span class="meta-label">预计审核</span>
        <strong>1—3</strong>
        <span class="meta-label">个工作日</span>
      </div>
    </header>

    <ol class="progress-rail" aria-label="商家入驻流程">
      <li
        class="progress-step"
        :class="{
          'is-current': applicationState === 'new' || applicationState === 'none' || applicationState === 'rejected',
          'is-done': applicationState === 'pending' || applicationState === 'approved' || applicationState === 'disabled'
        }"
      >
        <span class="step-number">01</span>
        <span class="step-copy">
          <strong>提交资料</strong>
          <small>完善店铺与资质</small>
        </span>
      </li>
      <li class="progress-connector" aria-hidden="true"><span></span></li>
      <li
        class="progress-step"
        :class="{
          'is-current': applicationState === 'pending',
          'is-done': applicationState === 'approved' || applicationState === 'disabled'
        }"
      >
        <span class="step-number">02</span>
        <span class="step-copy">
          <strong>平台审核</strong>
          <small>工作日内完成核验</small>
        </span>
      </li>
      <li class="progress-connector" aria-hidden="true"><span></span></li>
      <li
        class="progress-step"
        :class="{ 'is-current': applicationState === 'approved' || applicationState === 'disabled' }"
      >
        <span class="step-number">03</span>
        <span class="step-copy">
          <strong>开通经营</strong>
          <small>审核通过即可接单</small>
        </span>
      </li>
    </ol>

    <div v-if="isLoadingApplications" class="application-state state-loading" aria-live="polite">
      <el-skeleton :rows="7" animated />
    </div>

    <section v-else-if="applicationLoadError" class="application-state state-error" aria-live="polite">
      <span class="state-icon is-rejected"><el-icon><WarningFilled /></el-icon></span>
      <div>
        <h2>申请状态暂时无法获取</h2>
        <p>{{ applicationLoadError }}</p>
      </div>
      <button type="button" class="outline-action" @click="loadApplications">
        <el-icon><RefreshRight /></el-icon>重新加载
      </button>
    </section>

    <section
      v-else-if="applicationState === 'pending'"
      class="application-state state-pending"
      aria-labelledby="pending-title"
    >
      <div class="state-header">
        <span class="state-icon is-pending"><el-icon><Clock /></el-icon></span>
        <div>
          <h2 id="pending-title">申请已提交，等待平台审核</h2>
          <p>资料已安全送达审核团队，通常会在 1—3 个工作日内完成核验。</p>
        </div>
        <span class="status-pill is-pending"><el-icon><Clock /></el-icon>审核中</span>
      </div>

      <div class="state-content-grid">
        <ol class="review-timeline" aria-label="审核进度">
          <li class="timeline-item is-done">
            <span class="timeline-dot"><el-icon><CircleCheckFilled /></el-icon></span>
            <div><strong>申请资料已提交</strong><small>{{ formatDate(latestApplication?.createTime) }}</small></div>
          </li>
          <li class="timeline-item is-current">
            <span class="timeline-dot"><el-icon><Clock /></el-icon></span>
            <div><strong>平台资质审核</strong><small>审核完成后会通过站内消息通知你</small></div>
          </li>
          <li class="timeline-item">
            <span class="timeline-dot"><el-icon><Shop /></el-icon></span>
            <div><strong>开通商家工作台</strong><small>审核通过后即可管理店铺</small></div>
          </li>
        </ol>

        <div class="submission-summary">
          <span class="summary-kicker">SUBMISSION SUMMARY</span>
          <div class="summary-row"><span>申请店铺</span><strong>{{ latestApplication?.shopName || '—' }}</strong></div>
          <div class="summary-row"><span>联系电话</span><strong>{{ latestApplication?.phone || '—' }}</strong></div>
          <div class="summary-row"><span>申请编号</span><strong class="summary-id">#{{ latestApplication?.id || '—' }}</strong></div>
          <button type="button" class="outline-action" @click="loadApplications">
            <el-icon><RefreshRight /></el-icon>刷新审核状态
          </button>
        </div>
      </div>
    </section>

    <section
      v-else-if="applicationState === 'approved'"
      class="application-state state-approved"
      aria-labelledby="approved-title"
    >
      <div class="state-header">
        <span class="state-icon is-approved"><el-icon><CircleCheckFilled /></el-icon></span>
        <div>
          <h2 id="approved-title">审核通过，开始管理你的店铺</h2>
          <p>你的店铺已完成平台审核，可以进入工作台管理订单、菜品和经营数据。</p>
        </div>
        <span class="status-pill is-approved"><el-icon><CircleCheckFilled /></el-icon>已通过</span>
      </div>

      <div class="merchant-grid">
        <article v-for="merchant in approvedApplications" :key="merchant.id" class="merchant-card">
          <div class="merchant-card-top">
            <div class="merchant-avatar">
              <el-image v-if="merchant.shopLogo" :src="merchant.shopLogo" :alt="merchant.shopName" fit="cover" />
              <el-icon v-else><Shop /></el-icon>
            </div>
            <div class="merchant-card-name">
              <h3>{{ merchant.shopName }}</h3>
              <span class="approval-chip"><el-icon><CircleCheckFilled /></el-icon>平台认证商家</span>
            </div>
          </div>
          <div class="merchant-card-details">
            <span><el-icon><Location /></el-icon>{{ merchant.address || '地址待完善' }}</span>
            <span><el-icon><Phone /></el-icon>{{ merchant.phone || '电话待完善' }}</span>
          </div>
          <router-link to="/merchant/home" class="manage-action">
            管理我的店铺<el-icon><ArrowRight /></el-icon>
          </router-link>
        </article>
      </div>

      <div class="approved-actions">
        <p>需要经营其他门店？可以继续提交一份独立的店铺资料。</p>
        <router-link :to="{ path: '/app/merchant-apply', query: { new: '1' } }" class="new-application-action">
          申请新的店铺<el-icon><ArrowRight /></el-icon>
        </router-link>
      </div>
    </section>

    <section v-else-if="applicationState === 'disabled'" class="application-state state-disabled" aria-labelledby="disabled-title">
      <div class="state-header">
        <span class="state-icon is-disabled"><el-icon><InfoFilled /></el-icon></span>
        <div>
          <h2 id="disabled-title">店铺暂时停用</h2>
          <p>店铺已通过审核，但当前无法进入经营状态。如有疑问，请联系平台客服。</p>
        </div>
        <span class="status-pill is-disabled"><el-icon><InfoFilled /></el-icon>已停用</span>
      </div>
    </section>

    <div v-if="!isLoadingApplications && !applicationLoadError && (applicationState === 'new' || applicationState === 'none' || applicationState === 'rejected')" class="application-layout">
      <div v-if="applicationState === 'rejected'" class="rejected-banner" role="status">
        <span class="state-icon is-rejected"><el-icon><WarningFilled /></el-icon></span>
        <div>
          <strong>上一次申请未通过审核</strong>
          <p>
            请根据平台要求补充或修正资料，确认无误后可以重新提交申请。
            <span v-if="latestApplication?.rejectReason" class="reject-reason">
              平台说明：{{ latestApplication.rejectReason }}
            </span>
          </p>
        </div>
      </div>
      <section class="form-panel" aria-labelledby="form-title">
        <div class="panel-heading">
          <div>
            <h2 id="form-title">
              {{ applicationState === 'rejected' ? '修正资料并重新申请' : applicationState === 'new' ? '申请新的合作店铺' : '填写入驻资料' }}
            </h2>
            <p>带 <b>*</b> 的字段为必填项，请确保信息与证照保持一致。</p>
          </div>
          <span class="form-status"><el-icon><CircleCheckFilled /></el-icon>安全提交</span>
        </div>

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          size="large"
          class="apply-form"
          @submit.prevent="handleSubmit"
        >
          <div class="form-section">
            <div class="section-heading">
              <span class="section-index">01</span>
              <div>
                <h3>店铺资料</h3>
                <p>先让顾客了解你的店铺与服务范围</p>
              </div>
            </div>

            <div class="form-grid">
              <el-form-item label="店铺名称" prop="shopName" required>
                <el-input
                  v-model="form.shopName"
                  placeholder="例如：小饿家常菜"
                  maxlength="80"
                  show-word-limit
                  autocomplete="organization"
                >
                  <template #prefix><el-icon><Shop /></el-icon></template>
                </el-input>
              </el-form-item>

              <el-form-item label="联系电话" prop="phone" required>
                <el-input
                  v-model="form.phone"
                  type="tel"
                  inputmode="tel"
                  placeholder="请输入 11 位手机号"
                  maxlength="11"
                  autocomplete="tel"
                >
                  <template #prefix><el-icon><Phone /></el-icon></template>
                </el-input>
              </el-form-item>
            </div>

            <el-form-item label="店铺地址" prop="address" required>
              <el-input
                v-model="form.address"
                placeholder="请输入省、市、区及详细街道门牌号"
                maxlength="255"
                autocomplete="street-address"
              >
                <template #prefix><el-icon><Location /></el-icon></template>
              </el-input>
            </el-form-item>

            <el-form-item label="地图位置">
              <MerchantLocationField v-model="location" :address="form.address" :disabled="isSubmitting" />
            </el-form-item>

            <el-form-item label="店铺 Logo" prop="shopLogo">
              <el-input
                v-model="form.shopLogo"
                type="url"
                placeholder="选填，填写可公开访问的图片地址"
                maxlength="255"
              >
                <template #prefix><el-icon><Picture /></el-icon></template>
              </el-input>
              <p class="field-help">建议使用清晰的正方形图片，支持 JPG、PNG 等常见格式。</p>
            </el-form-item>
          </div>

          <div class="form-section">
            <div class="section-heading">
              <span class="section-index">02</span>
              <div>
                <h3>经营资质</h3>
                <p>平台会依据资质信息完成合规审核</p>
              </div>
            </div>

            <el-form-item label="营业执照" prop="businessLicense" required>
              <el-input
                v-model="form.businessLicense"
                placeholder="填写统一社会信用代码或证照文件地址"
                maxlength="255"
                autocomplete="off"
              >
                <template #prefix><el-icon><Document /></el-icon></template>
              </el-input>
              <p class="field-help">请填写真实有效的营业执照信息，便于平台快速核验。</p>
            </el-form-item>

            <el-form-item label="店铺介绍" prop="description">
              <el-input
                v-model="form.description"
                type="textarea"
                :rows="5"
                placeholder="介绍主营品类、招牌菜或服务特色（选填）"
                maxlength="500"
                show-word-limit
              />
            </el-form-item>
          </div>

          <div class="submit-action">
            <el-button
              native-type="submit"
              type="primary"
              class="submit-btn"
              :loading="isSubmitting"
            >
              {{ applicationState === 'rejected' ? '重新提交申请' : applicationState === 'new' ? '提交新店申请' : '提交入驻申请' }}
              <el-icon v-if="!isSubmitting"><ArrowRight /></el-icon>
            </el-button>
            <p class="submit-tip">提交即表示你确认所填信息真实有效，并同意平台进行资质核验。</p>
          </div>
        </el-form>
      </section>

      <aside class="guide-panel" aria-labelledby="guide-title">
        <div class="guide-heading">
          <span class="guide-icon"><el-icon><Promotion /></el-icon></span>
          <div>
            <h2 id="guide-title">入驻须知</h2>
          </div>
        </div>

        <div class="guide-list">
          <div class="guide-item">
            <span class="guide-number">01</span>
            <div>
              <strong>资料真实完整</strong>
              <p>店铺名称、地址与营业执照信息需保持一致。</p>
            </div>
          </div>
          <div class="guide-item">
            <span class="guide-number">02</span>
            <div>
              <strong>保持电话畅通</strong>
              <p>审核期间平台可能通过预留手机与您确认信息。</p>
            </div>
          </div>
          <div class="guide-item">
            <span class="guide-number">03</span>
            <div>
              <strong>耐心等待审核</strong>
              <p>通常 1—3 个工作日完成，结果会通过站内消息通知。</p>
            </div>
          </div>
        </div>

        <div class="guide-note">
          <el-icon><Clock /></el-icon>
          <p>申请提交后可在消息中心查看审核进度。如需帮助，请联系平台客服。</p>
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { applyMerchant, getAllMyMerchants } from '@/api/merchant'
import MerchantLocationField from '@/components/business/MerchantLocationField.vue'
import { locationPayload, merchantLocation } from '@/utils/merchantLocation'
import { ElMessage } from 'element-plus'
import {
  ArrowLeft,
  ArrowRight,
  CircleCheckFilled,
  Clock,
  Document,
  InfoFilled,
  Location,
  Phone,
  Picture,
  Promotion,
  RefreshRight,
  Shop,
  WarningFilled
} from '@element-plus/icons-vue'

const route = useRoute()
const router = useRouter()
const formRef = ref(null)
const location = ref(null)
const isSubmitting = ref(false)
const isLoadingApplications = ref(true)
const applicationLoadError = ref('')
const applications = ref([])
const newApplicationMode = ref(route.query.new === '1')

const form = reactive({
  shopName: '',
  shopLogo: '',
  address: '',
  phone: '',
  description: '',
  businessLicense: ''
})

const validatePhone = (_rule, value, callback) => {
  if (!value) {
    callback(new Error('请输入联系电话'))
    return
  }
  if (!/^1[3-9]\d{9}$/.test(value)) {
    callback(new Error('请输入有效的 11 位手机号'))
    return
  }
  callback()
}

const validateLogo = (_rule, value, callback) => {
  if (!value) {
    callback()
    return
  }
  try {
    const url = new URL(value)
    if (!['http:', 'https:'].includes(url.protocol)) throw new Error('invalid')
    callback()
  } catch {
    callback(new Error('请输入以 http:// 或 https:// 开头的图片地址'))
  }
}

const rules = reactive({
  shopName: [{ required: true, message: '请输入店铺名称', trigger: 'blur' }],
  phone: [{ validator: validatePhone, trigger: 'blur' }],
  address: [{ required: true, message: '请输入店铺详细地址', trigger: 'blur' }],
  shopLogo: [{ validator: validateLogo, trigger: 'blur' }],
  businessLicense: [{ required: true, message: '请输入营业执照信息', trigger: 'blur' }]
})

const latestApplication = computed(() => applications.value[0] || null)
const approvedApplications = computed(() => applications.value.filter(item => Number(item.status) === 1))

const applicationState = computed(() => {
  if (newApplicationMode.value) return 'new'
  const status = Number(latestApplication.value?.status)
  if (status === 0) return 'pending'
  if (status === 3) return 'rejected'
  if (approvedApplications.value.length) return 'approved'
  if (status === 2) return 'disabled'
  return 'none'
})

const headingTitle = computed(() => ({
  pending: '申请审核中',
  approved: '商家入驻已完成',
  disabled: '店铺状态管理',
  rejected: '重新提交商家申请',
  new: '申请新的合作店铺'
}[applicationState.value] || '申请成为合作商家'))

const headingDescription = computed(() => ({
  pending: '你的资料已提交，审核完成后即可进入商家工作台。',
  approved: '平台已完成资质核验，现在可以开始管理自己的店铺。',
  disabled: '店铺当前处于停用状态，如需恢复经营请联系平台客服。',
  rejected: '上一次申请未通过审核，请修正资料后重新提交。',
  new: '为新的经营门店提交独立资料，审核通过后可在商家工作台统一管理。'
}[applicationState.value] || '提交真实、完整的店铺资料，审核通过后即可使用商家工作台。'))

function resetApplicationForm() {
  location.value = null
  Object.assign(form, {
    shopName: '',
    shopLogo: '',
    address: '',
    phone: '',
    description: '',
    businessLicense: ''
  })
  formRef.value?.clearValidate()
}

function hydrateForm(record) {
  if (!record) return
  form.shopName = record.shopName || ''
  form.shopLogo = record.shopLogo || ''
  form.address = record.address || ''
  form.phone = record.phone || ''
  form.description = record.description || ''
  form.businessLicense = record.businessLicense || ''
  location.value = merchantLocation(record)
}

function formatDate(value) {
  if (!value) return '刚刚提交'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '刚刚提交'
  return date.toLocaleString('zh-CN', { year: 'numeric', month: '2-digit', day: '2-digit' })
}

async function loadApplications() {
  isLoadingApplications.value = true
  applicationLoadError.value = ''
  try {
    const res = await getAllMyMerchants()
    if (res.code !== 200) throw new Error(res.message || '申请状态加载失败')
    applications.value = Array.isArray(res.data)
      ? [...res.data].sort((a, b) => new Date(b.createTime || 0) - new Date(a.createTime || 0))
      : []
    if (!newApplicationMode.value && Number(latestApplication.value?.status) === 3) {
      hydrateForm(latestApplication.value)
    }
  } catch (error) {
    applicationLoadError.value = error.message || '申请状态加载失败，请重试'
  } finally {
    isLoadingApplications.value = false
  }
}

const handleSubmit = async () => {
  if (!formRef.value || isSubmitting.value) return

  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  isSubmitting.value = true
  try {
    const res = await applyMerchant({ ...form, ...locationPayload(location.value) })
    if (newApplicationMode.value) {
      newApplicationMode.value = false
      const nextQuery = { ...route.query }
      delete nextQuery.new
      await router.replace({ path: route.path, query: nextQuery })
    }
    await loadApplications()
    ElMessage.success(res.message || '申请提交成功，请等待平台审核')
  } catch (error) {
    ElMessage.error(error.message || '申请提交失败，请稍后重试')
  } finally {
    isSubmitting.value = false
  }
}

watch(
  () => route.query.new,
  value => {
    const shouldStartNewApplication = value === '1'
    if (shouldStartNewApplication && !newApplicationMode.value) resetApplicationForm()
    if (
      !shouldStartNewApplication
      && newApplicationMode.value
      && Number(latestApplication.value?.status) === 3
    ) {
      hydrateForm(latestApplication.value)
    }
    newApplicationMode.value = shouldStartNewApplication
  }
)

onMounted(loadApplications)
</script>

<style scoped lang="scss">
.merchant-apply-page {
  max-width: 1120px;
  padding-top: 32px;
  padding-bottom: 72px;
}

.page-heading {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 32px;
  margin-bottom: 28px;
}

.heading-main {
  min-width: 0;
}

.back-link {
  display: flex;
  align-items: center;
  gap: 6px;
  min-height: 44px;
  margin-bottom: 14px;
  color: var(--text-secondary);
  font-size: 13px;
  transition: color var(--duration-fast) var(--ease-out);

  &:hover {
    color: var(--text-brand);
  }
}



.page-heading h1 {
  margin: 8px 0 0;
  color: var(--gray-900);
  font-size: clamp(26px, 3vw, 34px);
  font-weight: 800;
  line-height: 1.2;
}

.page-heading p {
  max-width: 620px;
  margin: 10px 0 0;
  color: var(--text-secondary);
  font-size: 15px;
  line-height: 1.6;
}

.heading-meta {
  flex: 0 0 auto;
  display: flex;
  align-items: baseline;
  gap: 8px;
  padding: 12px 16px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  background: var(--surface-soft);
  color: var(--text-secondary);
  white-space: nowrap;
}

.heading-meta strong {
  color: var(--text-brand);
  font-family: var(--font-mono);
  font-size: 24px;
  line-height: 1;
}

.meta-label {
  font-size: 12px;
}

.progress-rail {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 72px minmax(0, 1fr) 72px minmax(0, 1fr);
  align-items: center;
  gap: 12px;
  margin: 0 0 24px;
  padding: 18px 22px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  background: var(--surface);
  list-style: none;
}

.progress-step {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
  color: var(--text-secondary);
}

.progress-step.is-current {
  color: var(--gray-900);
}

.step-number {
  display: grid;
  place-items: center;
  width: 36px;
  height: 36px;
  flex: 0 0 auto;
  border: 1px solid var(--border-default);
  border-radius: 50%;
  color: var(--text-secondary);
  font-family: var(--font-mono);
  font-size: 12px;
  font-weight: 700;
}

.is-current .step-number {
  border-color: var(--action-primary-bg);
  background: var(--action-primary-bg);
  color: var(--action-primary-text);
  box-shadow: var(--shadow-brand);
}

.step-copy {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 3px;
}

.step-copy strong {
  color: inherit;
  font-size: 14px;
}

.step-copy small {
  overflow: hidden;
  color: var(--text-secondary);
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.progress-connector {
  height: 1px;
  background: var(--border-default);
}

.progress-step.is-done {
  color: var(--gray-700);
}

.progress-step.is-done .step-number {
  border-color: var(--status-success-border, var(--border-default));
  background: var(--status-success-soft);
  color: var(--text-success);
}

.application-state {
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  background: var(--surface);
}

.state-loading {
  min-height: 310px;
  padding: 34px;
}

.state-error {
  display: flex;
  align-items: center;
  gap: 16px;
  min-height: 150px;
  padding: 28px 32px;
}

.state-error > div {
  flex: 1;
  min-width: 0;
}

.state-error h2 {
  margin: 0;
  color: var(--gray-900);
  font-size: 18px;
}

.state-error p {
  margin: 6px 0 0;
  color: var(--text-secondary);
  font-size: 13px;
}

.state-pending,
.state-approved,
.state-disabled {
  padding: 30px 32px 32px;
}

.state-header {
  display: flex;
  align-items: flex-start;
  gap: 14px;
}

.state-header > div {
  flex: 1;
  min-width: 0;
}

.state-header h2 {
  margin: 7px 0 0;
  color: var(--gray-900);
  font-size: 21px;
  font-weight: 750;
  line-height: 1.35;
}

.state-header p {
  margin: 8px 0 0;
  color: var(--text-secondary);
  font-size: 13px;
  line-height: 1.6;
}

.state-icon {
  display: grid;
  place-items: center;
  width: 48px;
  height: 48px;
  flex: 0 0 auto;
  border-radius: 14px;
  font-size: 22px;
}

.state-icon.is-pending {
  background: var(--status-warning-soft);
  color: var(--text-brand);
}

.state-icon.is-approved {
  background: var(--status-success-soft);
  color: var(--text-success);
}

.state-icon.is-disabled,
.state-icon.is-rejected {
  background: var(--status-info-soft);
  color: var(--info);
}

.state-icon.is-rejected {
  background: var(--status-danger-soft);
  color: var(--text-danger);
}

.status-pill,
.approval-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  flex: 0 0 auto;
  border-radius: var(--radius-full);
  font-size: 12px;
  font-weight: 650;
}

.status-pill {
  padding: 7px 10px;
}

.status-pill.is-pending {
  background: var(--status-warning-soft);
  color: var(--text-brand);
}

.status-pill.is-approved {
  background: var(--status-success-soft);
  color: var(--text-success);
}

.status-pill.is-disabled {
  background: var(--status-info-soft);
  color: var(--info);
}

.state-content-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 300px;
  gap: 32px;
  margin-top: 32px;
  padding-top: 28px;
  border-top: 1px solid var(--border-subtle);
}

.review-timeline {
  display: flex;
  flex-direction: column;
  gap: 22px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.timeline-item {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  color: var(--text-secondary);
}

.timeline-item.is-done,
.timeline-item.is-current {
  color: var(--gray-900);
}

.timeline-dot {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  flex: 0 0 auto;
  border: 1px solid var(--border-default);
  border-radius: 50%;
  color: var(--text-secondary);
  font-size: 14px;
}

.timeline-item.is-done .timeline-dot {
  border-color: var(--success);
  background: var(--status-success-soft);
  color: var(--text-success);
}

.timeline-item.is-current .timeline-dot {
  border-color: var(--warning);
  background: var(--status-warning-soft);
  color: var(--text-brand);
}

.timeline-item div {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 4px;
}

.timeline-item strong {
  color: inherit;
  font-size: 14px;
}

.timeline-item small {
  color: var(--text-secondary);
  font-size: 12px;
  line-height: 1.5;
}

.submission-summary {
  align-self: start;
  padding: 20px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-soft);
}

.summary-kicker {
  color: var(--text-secondary);
  font-family: var(--font-mono);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.05em;
}

.summary-row {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  padding: 13px 0;
  border-bottom: 1px solid var(--border-subtle);
  color: var(--text-secondary);
  font-size: 12px;
}

.summary-row strong {
  max-width: 180px;
  overflow: hidden;
  color: var(--gray-900);
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.summary-row .summary-id {
  color: var(--text-brand);
  font-family: var(--font-mono);
}

.outline-action,
.manage-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 44px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--gray-700);
  cursor: pointer;
  font-size: 13px;
  font-weight: 650;
  transition: border-color var(--duration-fast) var(--ease-out),
    color var(--duration-fast) var(--ease-out), background-color var(--duration-fast) var(--ease-out);
}

.outline-action {
  width: 100%;
  margin-top: 16px;
}

.outline-action:hover,
.manage-action:hover {
  border-color: var(--brand-500);
  background: var(--brand-50);
  color: var(--text-brand);
}

.merchant-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(320px, 496px));
  justify-content: center;
  gap: 16px;
  margin-top: 30px;
  padding-top: 28px;
  border-top: 1px solid var(--border-subtle);
}

.approved-actions {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 16px;
  margin-top: 24px;
}

.approved-actions p {
  margin: 0;
  color: var(--text-secondary);
  font-size: 13px;
}

.new-application-action {
  display: inline-flex;
  min-height: 44px;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 0 18px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--gray-700);
  font-size: 13px;
  font-weight: 650;
  transition: border-color var(--duration-fast) var(--ease-out),
    color var(--duration-fast) var(--ease-out), background-color var(--duration-fast) var(--ease-out);
}

.new-application-action:hover {
  border-color: var(--brand-500);
  background: var(--brand-50);
  color: var(--text-brand);
}

.merchant-card {
  display: flex;
  min-width: 0;
  flex-direction: column;
  padding: 20px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-soft);
}

.merchant-card-top {
  display: flex;
  align-items: center;
  gap: 12px;
}

.merchant-avatar {
  display: grid;
  place-items: center;
  width: 56px;
  height: 56px;
  flex: 0 0 auto;
  overflow: hidden;
  border: 1px solid var(--border-default);
  border-radius: 14px;
  background: var(--brand-gradient-soft);
  color: var(--text-brand);
  font-size: 22px;
}

.merchant-avatar .el-image {
  width: 100%;
  height: 100%;
}

.merchant-card-name {
  min-width: 0;
}

.merchant-card-name h3 {
  overflow: hidden;
  margin: 0;
  color: var(--gray-900);
  font-size: 16px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.approval-chip {
  margin-top: 7px;
  color: var(--text-success);
  font-size: 11px;
}

.merchant-card-details {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 8px;
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px solid var(--border-subtle);
  color: var(--text-secondary);
  font-size: 12px;
}

.merchant-card-details span {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.merchant-card-details .el-icon {
  flex: 0 0 auto;
  color: var(--text-secondary);
}

.manage-action {
  width: 100%;
  margin-top: 20px;
  border-color: var(--brand-500);
  color: var(--text-brand);
}

.rejected-banner {
  grid-column: 1 / -1;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 20px;
  border: 1px solid var(--status-danger-border);
  border-radius: var(--radius-md);
  background: var(--status-danger-soft);
}

.rejected-banner .state-icon {
  width: 36px;
  height: 36px;
  font-size: 17px;
}

.rejected-banner strong {
  color: var(--gray-900);
  font-size: 14px;
}

.rejected-banner p {
  margin: 4px 0 0;
  color: var(--text-secondary);
  font-size: 12px;
}

.reject-reason {
  display: block;
  margin-top: 5px;
  color: var(--text-danger);
  font-weight: 600;
  line-height: 1.55;
}

.application-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 320px;
  align-items: start;
  gap: 24px;
}

.form-panel,
.guide-panel {
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  background: var(--surface);
}

.form-panel {
  padding: 30px 32px 32px;
}

.panel-heading,
.guide-heading {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.panel-heading h2,
.guide-heading h2 {
  margin: 8px 0 0;
  color: var(--gray-900);
  font-size: 20px;
  font-weight: 750;
}

.panel-heading p {
  margin: 8px 0 0;
  color: var(--text-secondary);
  font-size: 13px;
  line-height: 1.55;
}

.panel-heading p b {
  color: var(--text-danger);
}

.form-status {
  display: inline-flex;
  align-items: center;
  flex: 0 0 auto;
  gap: 5px;
  padding: 6px 9px;
  border: 1px solid var(--status-success-border, var(--border-default));
  border-radius: var(--radius-full);
  background: var(--status-success-soft);
  color: var(--text-success);
  font-size: 12px;
  font-weight: 600;
}

.apply-form {
  margin-top: 28px;
}

.form-section + .form-section {
  margin-top: 30px;
  padding-top: 28px;
  border-top: 1px solid var(--border-subtle);
}

.section-heading {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 20px;
}

.section-index {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  flex: 0 0 auto;
  border-radius: 8px;
  background: var(--brand-50);
  color: var(--text-brand);
  font-family: var(--font-mono);
  font-size: 11px;
  font-weight: 700;
}

.section-heading h3 {
  margin: 0;
  color: var(--gray-900);
  font-size: 15px;
  font-weight: 700;
}

.section-heading p {
  margin: 4px 0 0;
  color: var(--text-secondary);
  font-size: 12px;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 20px;
}

.apply-form :deep(.el-form-item) {
  margin-bottom: 20px;
}

.apply-form :deep(.el-form-item__label) {
  height: auto;
  padding-bottom: 7px;
  color: var(--gray-700);
  font-size: 13px;
  font-weight: 650;
  line-height: 1.4;
}

.apply-form :deep(.el-form-item.is-required:not(.is-no-asterisk) .el-form-item__label::before) {
  color: var(--text-danger);
}

.apply-form :deep(.el-input__wrapper),
.apply-form :deep(.el-textarea__inner) {
  min-height: 44px;
  border-radius: var(--radius-md);
  background: var(--surface-soft);
  box-shadow: 0 0 0 1px var(--border-default) inset;
  transition: background-color var(--duration-fast) var(--ease-out),
    box-shadow var(--duration-fast) var(--ease-out);
}

.apply-form :deep(.el-input__wrapper:hover),
.apply-form :deep(.el-textarea__inner:hover) {
  background: var(--surface-strong);
}

.apply-form :deep(.el-input__wrapper.is-focus),
.apply-form :deep(.el-textarea__inner:focus) {
  background: var(--surface);
  box-shadow: 0 0 0 1px var(--brand-500) inset, 0 0 0 3px var(--brand-50);
}

.apply-form :deep(.el-input__prefix) {
  color: var(--text-secondary);
}

.apply-form :deep(.el-input__inner),
.apply-form :deep(.el-textarea__inner) {
  color: var(--gray-900);
}

.apply-form :deep(.el-textarea__inner) {
  min-height: 120px;
  padding: 12px 14px;
  font-family: inherit;
  line-height: 1.6;
}

.field-help {
  margin: 6px 0 0;
  color: var(--text-secondary);
  font-size: 12px;
  line-height: 1.5;
}

.submit-action {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  margin-top: 8px;
  padding-top: 24px;
  border-top: 1px solid var(--border-subtle);
}

.submit-btn {
  width: min(100%, 340px);
  min-height: 46px;
  border: 0;
  border-radius: var(--radius-md);
  background: var(--brand-500);
  font-size: 15px;
  font-weight: 700;
  transition: transform var(--duration-fast) var(--ease-out),
    background-color var(--duration-fast) var(--ease-out);
}

.submit-btn .el-icon {
  margin-left: 6px;
}

.submit-btn:hover {
  background: var(--brand-600);
  transform: translateY(-1px);
}

.submit-btn:active {
  transform: translateY(0);
}

.submit-tip {
  margin: 0;
  color: var(--text-secondary);
  font-size: 12px;
  line-height: 1.5;
  text-align: center;
}

.guide-panel {
  position: sticky;
  top: calc(var(--portal-nav-height) + 24px);
  padding: 26px 24px 22px;
}

.guide-heading {
  justify-content: flex-start;
  align-items: center;
}

.guide-icon {
  display: grid;
  place-items: center;
  width: 42px;
  height: 42px;
  flex: 0 0 auto;
  border: 1px solid var(--decorative-icon-border);
  border-radius: 12px;
  background: var(--decorative-icon-bg);
  color: var(--decorative-icon-color);
  box-shadow: var(--decorative-icon-shadow);
  font-size: 20px;
}

.guide-heading h2 {
  margin-top: 5px;
}

.guide-list {
  margin-top: 28px;
}

.guide-item {
  display: grid;
  grid-template-columns: 28px minmax(0, 1fr);
  gap: 12px;
  padding: 0 0 20px;
}

.guide-item + .guide-item {
  padding-top: 20px;
  border-top: 1px solid var(--border-subtle);
}

.guide-number {
  color: var(--text-brand);
  font-family: var(--font-mono);
  font-size: 11px;
  font-weight: 700;
}

.guide-item strong {
  color: var(--gray-900);
  font-size: 13px;
}

.guide-item p {
  margin: 6px 0 0;
  color: var(--text-secondary);
  font-size: 12px;
  line-height: 1.6;
}

.guide-note {
  display: flex;
  align-items: flex-start;
  gap: 9px;
  margin-top: 4px;
  padding: 14px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-soft);
  color: var(--text-brand);
}

.guide-note .el-icon {
  margin-top: 2px;
  flex: 0 0 auto;
}

.guide-note p {
  margin: 0;
  color: var(--text-secondary);
  font-size: 12px;
  line-height: 1.6;
}

@media (prefers-reduced-motion: reduce) {
  .back-link,
  .apply-form :deep(.el-input__wrapper),
  .apply-form :deep(.el-textarea__inner),
  .submit-btn {
    transition: none;
  }

  .submit-btn:hover {
    transform: none;
  }
}

@media (max-width: 920px) {
  .application-layout {
    grid-template-columns: minmax(0, 1fr);
  }

  .state-content-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .guide-panel {
    position: static;
  }

  .guide-list {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 16px;
  }

  .guide-item,
  .guide-item + .guide-item {
    padding: 0;
    border: 0;
  }

  .guide-note {
    margin-top: 24px;
  }
}

@media (max-width: 640px) {
  .merchant-apply-page {
    padding-top: 20px;
    padding-bottom: 48px;
  }

  .page-heading {
    align-items: flex-start;
    flex-direction: column;
    gap: 16px;
    margin-bottom: 20px;
  }

  .page-heading p {
    font-size: 14px;
  }

  .heading-meta {
    align-self: stretch;
    justify-content: center;
  }

  .progress-rail {
    grid-template-columns: 1fr;
    gap: 0;
    padding: 8px 16px;
  }

  .progress-step {
    min-height: 56px;
  }

  .progress-connector {
    width: 1px;
    height: 14px;
    margin-left: 18px;
  }

  .state-pending,
  .state-approved,
  .state-disabled {
    padding: 22px 16px 24px;
  }

  .state-header {
    flex-wrap: wrap;
  }

  .state-header .status-pill {
    margin-left: 62px;
  }

  .state-header h2 {
    font-size: 18px;
  }

  .state-content-grid {
    gap: 24px;
    margin-top: 24px;
    padding-top: 22px;
  }

  .merchant-grid {
    grid-template-columns: 1fr;
    margin-top: 24px;
    padding-top: 22px;
  }

  .approved-actions {
    align-items: stretch;
    flex-direction: column;
    text-align: center;
  }

  .state-error {
    flex-wrap: wrap;
    padding: 22px 16px;
  }

  .state-error .outline-action {
    width: 100%;
    margin-left: 64px;
  }

  .rejected-banner {
    align-items: flex-start;
    padding: 14px 16px;
  }

  .form-panel {
    padding: 22px 16px 24px;
  }

  .panel-heading {
    flex-direction: column;
    gap: 12px;
  }

  .apply-form {
    margin-top: 22px;
  }

  .form-grid {
    grid-template-columns: 1fr;
  }

  .guide-panel {
    padding: 22px 18px 18px;
  }

  .guide-list {
    display: block;
  }

  .guide-item,
  .guide-item + .guide-item {
    padding: 16px 0;
    border-top: 1px solid var(--border-subtle);
  }

  .guide-item:first-child {
    padding-top: 0;
    border-top: 0;
  }

  .apply-form :deep(.el-input__inner),
  .apply-form :deep(.el-textarea__inner) {
    font-size: 16px;
  }
}
</style>
