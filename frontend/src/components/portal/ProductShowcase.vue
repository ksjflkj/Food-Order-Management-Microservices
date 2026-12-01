<template>
  <section id="product" class="product-showcase" aria-labelledby="product-showcase-title">
    <div class="portal-container">
      <header class="section-head">
        <h2 id="product-showcase-title">一套系统，连接点餐、经营与平台运营</h2>
        <p>切换角色，查看小饿点餐在真实业务场景中的产品界面与核心能力。</p>
      </header>

      <div
        class="role-tabs"
        :style="{ '--active-role-offset': `${activeIndex * 100}%` }"
        role="tablist"
        aria-label="选择产品角色"
        aria-orientation="horizontal"
      >
        <button
          v-for="(role, index) in roles"
          :id="`product-tab-${role.id}`"
          :key="role.id"
          :ref="(element) => setTabRef(element, index)"
          type="button"
          class="role-tab"
          :class="{ 'is-active': activeIndex === index }"
          role="tab"
          :aria-selected="activeIndex === index"
          :aria-controls="`product-panel-${role.id}`"
          :tabindex="activeIndex === index ? 0 : -1"
          @click="selectRole(index)"
          @keydown="handleTabKeydown($event, index)"
        >
          {{ role.label }}
        </button>
      </div>

      <div class="showcase-stage">
        <article
          v-for="(role, index) in roles"
          v-show="activeIndex === index"
          :id="`product-panel-${role.id}`"
          :key="role.id"
          class="showcase-panel"
          role="tabpanel"
          :aria-labelledby="`product-tab-${role.id}`"
        >
          <div class="showcase-copy">
            <p class="role-kicker">{{ role.audience }}</p>
            <h3>{{ role.title }}</h3>
            <p class="role-description">{{ role.description }}</p>

            <ul class="capability-list">
              <li v-for="capability in role.capabilities" :key="capability">
                <el-icon aria-hidden="true"><Check /></el-icon>
                <span>{{ capability }}</span>
              </li>
            </ul>

            <router-link :to="role.path" class="showcase-cta">
              <span>{{ role.cta }}</span>
              <el-icon aria-hidden="true"><ArrowRight /></el-icon>
            </router-link>
          </div>

          <figure class="product-preview">
            <figcaption class="preview-caption">
              <el-icon aria-hidden="true"><Monitor /></el-icon>
              <span>界面预览</span>
              <span class="preview-role">{{ role.label }}</span>
            </figcaption>
            <div class="preview-frame">
              <img
                class="preview-image"
                :class="{ 'is-visible': !isDark }"
                :src="role.lightImage"
                :alt="isDark ? '' : role.alt"
                :aria-hidden="isDark ? 'true' : undefined"
                width="1280"
                height="800"
                loading="lazy"
                decoding="async"
              />
              <img
                class="preview-image"
                :class="{ 'is-visible': isDark }"
                :src="role.darkImage"
                :alt="isDark ? role.alt : ''"
                :aria-hidden="isDark ? undefined : 'true'"
                width="1280"
                height="800"
                loading="lazy"
                decoding="async"
              />
            </div>
          </figure>
        </article>
      </div>
    </div>
  </section>
</template>

<script setup>
import { nextTick, ref } from 'vue'
import { ArrowRight, Check, Monitor } from '@element-plus/icons-vue'
import { isDark } from '@/utils/theme'
import productUserLight from '@/assets/portal/product-user.png'
import productUserDark from '@/assets/portal/product-user-dark.png'
import productMerchantLight from '@/assets/portal/product-merchant-light.png'
import productMerchantDark from '@/assets/portal/product-merchant.png'
import productAdminLight from '@/assets/portal/product-admin.png'
import productAdminDark from '@/assets/portal/product-admin-dark.png'

const roles = [
  {
    id: 'user',
    label: '用户端',
    audience: '面向点餐用户',
    title: '从发现附近好店，到订单实时追踪',
    description:
      '围绕一次完整的点餐旅程，整合商家浏览、菜品选择、优惠资产和订单状态，让游客也能先体验再登录。',
    capabilities: ['附近商家与菜品搜索', '购物车、优惠与在线支付', '订单进度、钱包与积分资产'],
    cta: '进入用户端',
    path: '/app/home',
    lightImage: productUserLight,
    darkImage: productUserDark,
    alt: '用户端首页界面预览，展示商家搜索、常用服务入口和附近人气商家'
  },
  {
    id: 'merchant',
    label: '商家端',
    audience: '面向入驻商家',
    title: '让订单处理与日常经营集中在一个工作台',
    description:
      '从接单履约到商品运营与资金结算，关键任务集中呈现，帮助商家快速识别待办并掌握经营变化。',
    capabilities: ['待处理订单实时聚合', '菜品、店铺与营销管理', '营收、评价与结算数据'],
    cta: '进入商家工作台',
    path: '/merchant/home',
    lightImage: productMerchantLight,
    darkImage: productMerchantDark,
    alt: '商家工作台界面预览，展示待处理订单、今日收入和经营累计数据'
  },
  {
    id: 'admin',
    label: '管理端',
    audience: '面向平台运营人员',
    title: '从一张驾驶舱掌握平台经营与风险',
    description:
      '统一查看平台经营指标，并将用户、商家、订单、营销和结算治理汇集到清晰可追踪的运营流程中。',
    capabilities: ['用户与入驻商家治理', '订单监管、评价与活动审核', '平台经营数据与结算管理'],
    cta: '进入管理后台',
    path: '/admin/home',
    lightImage: productAdminLight,
    darkImage: productAdminDark,
    alt: '管理端运营驾驶舱界面预览，展示平台成交额、订单、用户和商家指标'
  }
]

const activeIndex = ref(0)
const tabRefs = ref([])

function setTabRef(element, index) {
  if (element) tabRefs.value[index] = element
}

function selectRole(index, moveFocus = false) {
  activeIndex.value = index

  if (moveFocus) {
    nextTick(() => tabRefs.value[index]?.focus())
  }
}

function handleTabKeydown(event, index) {
  let nextIndex

  if (event.key === 'ArrowRight') {
    nextIndex = (index + 1) % roles.length
  } else if (event.key === 'ArrowLeft') {
    nextIndex = (index - 1 + roles.length) % roles.length
  } else if (event.key === 'Home') {
    nextIndex = 0
  } else if (event.key === 'End') {
    nextIndex = roles.length - 1
  } else {
    return
  }

  event.preventDefault()
  selectRole(nextIndex, true)
}
</script>

<style scoped lang="scss">
.product-showcase {
  scroll-margin-top: var(--portal-nav-height);
  padding: 96px 0;
  background: var(--portal-section-secondary);
  overflow: clip;
}


.section-head {
  max-width: 720px;
  margin: 0 auto;
  text-align: center;

  h2 {
    margin-top: 16px;
    color: var(--text-primary);
    font-size: 36px;
    font-weight: 800;
    line-height: 1.3;
    letter-spacing: 0;
  }

  p {
    margin-top: 12px;
    color: var(--text-secondary);
    font-size: 15px;
    line-height: 1.8;
  }
}

.role-tabs {
  position: relative;
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  width: min(100%, 480px);
  margin: 36px auto 0;
  padding: 4px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  background: var(--surface-soft);

  &::before {
    position: absolute;
    top: 4px;
    bottom: 4px;
    left: 4px;
    width: calc((100% - 8px) / 3);
    border: 1px solid color-mix(in srgb, var(--brand-500) 26%, var(--border-default));
    border-radius: var(--radius-sm);
    background: var(--surface-raised);
    box-shadow: var(--shadow-1);
    content: '';
    pointer-events: none;
    transform: translateX(var(--active-role-offset));
    transition: transform 360ms var(--ease-out),
      background-color var(--duration-base) var(--ease-out),
      border-color var(--duration-base) var(--ease-out);
  }
}

.role-tab {
  position: relative;
  z-index: 1;
  min-width: 0;
  min-height: 44px;
  padding: 8px 16px;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-secondary);
  font-size: 15px;
  font-weight: 600;
  line-height: 1.4;
  cursor: pointer;
  touch-action: manipulation;
  transition: color var(--duration-fast) var(--ease-out),
    background-color var(--duration-fast) var(--ease-out),
    border-color var(--duration-fast) var(--ease-out),
    box-shadow var(--duration-fast) var(--ease-out);

  &:hover {
    color: var(--text-primary);
    background: var(--surface-hover);
  }

  &.is-active {
    color: var(--text-primary);
    background: transparent;
    border-color: transparent;
    box-shadow: none;
    animation: role-tab-activate 260ms var(--ease-out);
  }

  &:focus-visible {
    box-shadow: var(--focus-ring);
  }
}

.showcase-stage {
  margin-top: 48px;
}

.showcase-panel {
  display: grid;
  grid-template-columns: minmax(300px, 0.78fr) minmax(0, 1.42fr);
  gap: 56px;
  align-items: center;
  min-width: 0;
  animation: showcase-panel-fade var(--duration-base) var(--ease-out) both;
}

.showcase-panel .showcase-copy {
  animation: showcase-copy-in 340ms var(--ease-out) 500ms both;
}

.showcase-panel .product-preview {
  animation: showcase-preview-in 340ms var(--ease-out) 600ms both;
}

.showcase-copy,
.product-preview {
  min-width: 0;
}

.role-kicker {
  color: var(--text-secondary);
  font-family: var(--font-mono);
  font-size: 12px;
  font-weight: 600;
  line-height: 1.5;
}

.showcase-copy h3 {
  margin-top: 12px;
  color: var(--text-primary);
  font-size: 30px;
  font-weight: 750;
  line-height: 1.4;
  letter-spacing: 0;
}

.role-description {
  margin-top: 16px;
  color: var(--text-secondary);
  font-size: 15px;
  line-height: 1.8;
}

.capability-list {
  display: grid;
  gap: 2px;
  margin: 24px 0 0;
  padding: 16px 0;
  border-top: 1px solid var(--border-subtle);
  border-bottom: 1px solid var(--border-subtle);
  list-style: none;

  li {
    display: grid;
    grid-template-columns: 24px minmax(0, 1fr);
    gap: 10px;
    align-items: center;
    min-height: 40px;
    color: var(--text-primary);
    font-size: 14px;
    line-height: 1.6;
  }

  .el-icon {
    color: var(--text-brand);
    font-size: 17px;
  }
}

.showcase-cta {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  min-height: 44px;
  margin-top: 28px;
  padding: 10px 20px;
  border-radius: var(--radius-md);
  background: var(--brand-500);
  color: var(--ink-950);
  box-shadow: var(--shadow-brand);
  font-size: 15px;
  font-weight: 700;
  line-height: 1.5;
  touch-action: manipulation;
  transition: background-color var(--duration-fast) var(--ease-out),
    box-shadow var(--duration-fast) var(--ease-out),
    transform var(--duration-fast) var(--ease-out);

  &:hover {
    background: var(--brand-600);
    box-shadow: var(--shadow-2);
    transform: translateY(-2px);
  }

  .el-icon {
    font-size: 16px;
  }
}

.product-preview {
  margin: 0;
}

.preview-caption {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 24px;
  margin-bottom: 12px;
  color: var(--text-secondary);
  font-family: var(--font-mono);
  font-size: 12px;
  font-weight: 600;
  line-height: 1.5;
}

.preview-role {
  margin-left: auto;
  color: var(--text-secondary);
  font-family: var(--font-family);
  font-weight: 500;
}

.preview-frame {
  position: relative;
  aspect-ratio: 8 / 5;
  overflow: hidden;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  background: var(--surface-strong);
  box-shadow: var(--shadow-3);

  .preview-image {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    object-fit: cover;
    opacity: 0;
    transition: opacity var(--duration-base) var(--ease-out);

    &.is-visible {
      opacity: 1;
    }
  }
}

@keyframes showcase-panel-fade {
  from {
    opacity: 0;
  }

  to {
    opacity: 1;
  }
}

@keyframes role-tab-activate {
  0% {
    transform: scale(0.96);
  }

  60% {
    transform: scale(1.025);
  }

  100% {
    transform: scale(1);
  }
}

@keyframes showcase-copy-in {
  from {
    opacity: 0;
    transform: translateX(-12px);
  }

  to {
    opacity: 1;
    transform: translateX(0);
  }
}

@keyframes showcase-preview-in {
  from {
    opacity: 0;
    transform: translateX(12px) scale(0.99);
  }

  to {
    opacity: 1;
    transform: translateX(0) scale(1);
  }
}

@media (max-width: 1024px) {
  .showcase-panel {
    grid-template-columns: minmax(0, 1fr);
    gap: 36px;
  }

  .showcase-copy {
    max-width: 760px;
  }
}

@media (max-width: 640px) {
  .product-showcase {
    padding: 72px 0;
  }

  .section-head h2 {
    font-size: 28px;
  }

  .section-head p {
    font-size: 14px;
  }

  .role-tabs {
    margin-top: 28px;
  }

  .role-tab {
    padding-inline: 8px;
    font-size: 14px;
  }

  .showcase-stage {
    margin-top: 36px;
  }

  .showcase-panel {
    gap: 28px;
  }

  .showcase-copy h3 {
    font-size: 25px;
  }

  .role-description {
    font-size: 14px;
  }

  .showcase-cta {
    width: 100%;
  }

  .preview-caption {
    flex-wrap: wrap;
  }
}

@media (prefers-reduced-motion: reduce) {
  .role-tabs::before,
  .role-tab,
  .showcase-panel,
  .showcase-panel .showcase-copy,
  .showcase-panel .product-preview,
  .preview-image,
  .showcase-cta {
    animation: none;
    transition: none;
  }

  .showcase-cta:hover {
    transform: none;
  }
}
</style>
