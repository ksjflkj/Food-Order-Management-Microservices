<template>
  <div class="aux-polish address-form-page">
    <div class="form-card">
      <div class="card-head">
        <button type="button" class="back-btn" @click="goBack" aria-label="返回列表">
          <el-icon><ArrowLeft /></el-icon>
        </button>
        <div class="head-text">
          <h2 class="head-title">{{ isEdit ? '编辑收货地址' : '新增收货地址' }}</h2>
          <p class="head-desc">请留下真实的联系方式和详细地址，保证准确送达</p>
        </div>
      </div>

      <AsyncState v-if="addressLoading || loadError" :loading="addressLoading" :error="loadError" title="地址信息加载失败" @retry="loadForEdit(route.params.id)" />
      <el-form v-else
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        class="address-form"
      >
        <div class="group-label">收货人信息</div>
        <div class="row-2">
          <el-form-item label="姓名" prop="contactName">
            <el-input v-model="form.contactName" placeholder="例如：张三" class="premium-input" />
          </el-form-item>
          <el-form-item label="手机号码" prop="contactPhone">
            <el-input v-model="form.contactPhone" placeholder="请输入 11 位手机号码" class="premium-input" />
          </el-form-item>
        </div>

        <div class="group-label">配送地址</div>
        <div class="row-3">
          <el-form-item label="省份" prop="province">
            <el-input v-model="form.province" placeholder="例如：广东省" class="premium-input" />
          </el-form-item>
          <el-form-item label="城市" prop="city">
            <el-input v-model="form.city" placeholder="例如：深圳市" class="premium-input" />
          </el-form-item>
          <el-form-item label="区/县" prop="district">
            <el-input v-model="form.district" placeholder="例如：南山区" class="premium-input" />
          </el-form-item>
        </div>

        <el-form-item label="配送区域编号" prop="serviceAreaCode">
          <el-input v-model.trim="form.serviceAreaCode" maxlength="32" placeholder="门店提供的配送区域编号，可稍后补录" />
        </el-form-item>

        <el-form-item label="详细地址" prop="detailAddress">
          <el-input
            v-model="form.detailAddress"
            type="textarea"
            :rows="3"
            placeholder="请输入街道、小区、楼栋及门牌号等"
            class="premium-input"
          />
        </el-form-item>

        <div class="default-row">
          <div class="default-text">
            <span class="default-title">设为默认地址</span>
            <span class="default-hint">下单时将优先使用此地址作为收货地址</span>
          </div>
          <el-switch
            v-model="form.isDefault"
            :active-value="1"
            :inactive-value="0"
            style="--el-switch-on-color: var(--brand-500);"
          />
        </div>

        <div class="form-actions">
          <button type="button" class="btn btn-ghost" @click="goBack">取消</button>
          <button type="button" class="btn btn-primary" @click="handleSave" :disabled="saving">
            <template v-if="saving">
              <el-icon class="is-loading btn-loading-icon"><Loading /></el-icon>
              <span>保存中...</span>
            </template>
            <template v-else>
              <span>保存地址</span>
            </template>
          </button>
        </div>
      </el-form>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getAddressList, saveAddress } from '@/api/address'
import { ElMessage } from 'element-plus'
import { extractRecords } from '@/utils/microserviceAdapter'
import AsyncState from '@/components/common/AsyncState.vue'

const route = useRoute()
const router = useRouter()
const formRef = ref(null)
const saving = ref(false)

const isEdit = computed(() => !!route.params.id)
const addressLoading = ref(!!route.params.id)
const loadError = ref('')

const form = reactive({
  id: null,
  contactName: '',
  contactPhone: '',
  province: '',
  city: '',
  district: '',
  serviceAreaCode: '',
  detailAddress: '',
  isDefault: 0
})

// Validation rules using async-validator format
const rules = {
  serviceAreaCode: [{ pattern: /^(?:[A-Z0-9][A-Z0-9_-]{0,31})?$/, message: '请填写有效的配送区域编号', trigger: 'blur' }],
  contactName: [{ required: true, message: '请完整输入联系人姓名', trigger: 'blur' }],
  contactPhone: [
    { required: true, message: '请填写联系方式', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '暂不支持非正常位数的号码格式', trigger: 'blur' }
  ],
  detailAddress: [{ required: true, message: '楼栋/门牌号等详细地址必填', trigger: 'blur' }]
}

const goBack = () => router.push('/app/address')

const loadForEdit = async (id) => {
  addressLoading.value = true
  loadError.value = ''
  try {
    const res = await getAddressList({ current: 1, size: 100 })
    if (res.code !== 200) throw new Error(res.message || '地址加载失败')
    const target = extractRecords(res.data).find(a => a.id == id)
    if (!target) throw new Error('未找到该地址，请返回地址列表重新选择')
    Object.assign(form, target)
  } catch (e) {
    loadError.value = e.message || '无法加载该地址，请重新加载'
  } finally { addressLoading.value = false }
}

const handleSave = async () => {
  if (addressLoading.value || loadError.value || saving.value) return
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (valid) {
      saving.value = true
      try {
        const res = await saveAddress({ ...form })
        ElMessage.success(res.message || '收货信息已归档')
        router.push('/app/address')
      } catch (error) {
        ElMessage.error(error.message || '提交异常请重试')
      } finally {
        saving.value = false
      }
    }
  })
}

onMounted(() => {
  const editId = route.params.id
  if (editId) {
    form.id = editId
    loadForEdit(editId)
  }
})
</script>

<style scoped lang="scss">
.address-form-page {
  min-width: 0;
}

.form-card {
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  padding: 28px 32px 32px;
}

/* ---------- 卡片头：返回 + 标题 ---------- */
.card-head {
  display: flex;
  align-items: flex-start;
  gap: 14px;
  margin-bottom: 28px;
}

.back-btn {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  margin-top: 2px;
  border: 1px solid var(--gray-200);
  border-radius: var(--radius-full);
  background: var(--surface);
  color: var(--gray-700);
  font-size: 16px;
  cursor: pointer;
  transition: color var(--duration-fast) ease,
    border-color var(--duration-fast) ease,
    background-color var(--duration-fast) ease;

  &:hover {
    color: var(--text-brand);
    border-color: var(--brand-100);
    background: var(--brand-50);
  }

  &:focus-visible {
    outline: none;
    box-shadow: var(--focus-ring);
  }
}

.head-title {
  margin: 0 0 4px;
  font-size: 18px;
  font-weight: 700;
  color: var(--gray-900);
}

.head-desc {
  margin: 0;
  font-size: 13px;
  color: var(--text-secondary);
}

/* ---------- 分组标签 ---------- */
.group-label {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
  font-size: 14px;
  font-weight: 700;
  color: var(--gray-900);

  &::before {
    content: '';
    width: 3px;
    height: 14px;
    border-radius: var(--radius-full);
    background: var(--brand-500);
  }

  &:not(:first-child) {
    margin-top: 28px;
  }
}

/* ---------- 表单栅格 ---------- */
.row-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 20px;
}

.row-3 {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 0 20px;
}

.address-form :deep(.el-form-item) {
  margin-bottom: 20px;
}

.address-form :deep(.el-form-item__label) {
  font-size: 13px;
  font-weight: 600;
  color: var(--gray-700);
  padding-bottom: 6px;
  line-height: 1.4;
}

/* ---------- 输入框 ---------- */
.premium-input :deep(.el-input__wrapper),
.premium-input :deep(.el-textarea__inner) {
  border-radius: var(--radius-md);
  padding: 8px 14px;
  background-color: var(--surface-soft);
  box-shadow: 0 0 0 1px var(--gray-200) inset;
  transition: box-shadow var(--duration-fast) ease,
    background-color var(--duration-fast) ease;
}

.premium-input :deep(.el-input__wrapper:hover),
.premium-input :deep(.el-textarea__inner:hover) {
  background-color: var(--surface);
}

.premium-input :deep(.el-input__wrapper.is-focus),
.premium-input :deep(.el-textarea__inner:focus) {
  background-color: var(--surface);
  box-shadow: 0 0 0 1px var(--brand-500) inset, 0 0 0 3px var(--brand-100);
}

.premium-input :deep(.el-input__inner),
.premium-input :deep(.el-textarea__inner) {
  font-size: 14px;
  color: var(--gray-900);
}

.premium-input :deep(.el-input__inner::placeholder),
.premium-input :deep(.el-textarea__inner::placeholder) {
  color: var(--text-secondary);
}

/* ---------- 默认开关行 ---------- */
.default-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 18px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  background: var(--bg-page);
}

.default-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.default-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--gray-900);
}

.default-hint {
  font-size: 12px;
  color: var(--text-secondary);
}

/* ---------- 操作按钮 ---------- */
.form-actions {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 28px;
  padding-top: 20px;
  border-top: 1px solid var(--gray-100);
}

.btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 44px;
  padding: 0 26px;
  border: none;
  border-radius: var(--radius-md);
  font-size: 14px;
  font-weight: 600;
  font-family: inherit;
  cursor: pointer;
  transition: transform var(--duration-fast) var(--ease-out),
    box-shadow var(--duration-fast) var(--ease-out),
    background-color var(--duration-fast) ease;

  &:focus-visible {
    outline: none;
    box-shadow: var(--focus-ring);
  }
}

.btn-ghost {
  background: var(--surface);
  color: var(--gray-700);
  box-shadow: 0 0 0 1px var(--gray-200) inset;

  &:hover {
    background: var(--gray-50);
  }
}

.btn-primary {
  min-width: 132px;
  background: var(--action-primary-bg);
  color: var(--action-primary-text);

  &:hover:not(:disabled) {
    background: var(--action-primary-bg);
    transform: translateY(-1px);
  }

  &:active:not(:disabled) {
    transform: translateY(0);
  }

  &:disabled {
    opacity: 0.7;
    cursor: not-allowed;
  }
}

.btn-loading-icon {
  font-size: 15px;
}

@media (prefers-reduced-motion: reduce) {
  .btn {
    transition: none;
  }
}

@media (max-width: 640px) {
  .form-card {
    padding: 20px 18px 24px;
  }
  .row-2,
  .row-3 {
    grid-template-columns: 1fr;
    gap: 0;
  }
  .form-actions {
    flex-direction: column-reverse;

    .btn {
      width: 100%;
    }
  }

  .premium-input :deep(.el-input__inner),
  .premium-input :deep(.el-textarea__inner) {
    font-size: 16px;
  }
}
</style>
