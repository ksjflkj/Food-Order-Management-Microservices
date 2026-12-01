<template>
  <section id="journey" class="order-journey" aria-labelledby="journey-title">
    <div class="portal-container">
      <header class="journey-heading reveal">
        <div class="heading-copy">
          <h2 id="journey-title">一笔订单，连接完整业务链路</h2>
          <p>从发现商家到评价完成，查看用户端、商家端与微服务如何协同推进订单。</p>
        </div>
      </header>

      <div class="journey-shell reveal">
        <div class="steps-track">
          <div class="steps-list" role="tablist" aria-label="订单旅程步骤">
            <button
              v-for="(step, index) in steps"
              :id="`journey-tab-${index}`"
              :key="step.title"
              :ref="(element) => setStepButton(element, index)"
              class="step-button"
              :class="{ 'is-active': index === activeIndex }"
              type="button"
              role="tab"
              :tabindex="index === activeIndex ? 0 : -1"
              :aria-selected="index === activeIndex"
              :aria-current="index === activeIndex ? 'step' : undefined"
              :aria-controls="`journey-panel-${index}`"
              :aria-label="`第 ${index + 1} 步，共 ${steps.length} 步：${step.title}`"
              @click="selectStep(index)"
              @keydown="handleStepKeydown($event, index)"
            >
              <span class="step-number" aria-hidden="true">{{ step.number }}</span>
              <span class="step-title">{{ step.title }}</span>
              <span class="step-state">
                {{ index === activeIndex ? '当前查看' : '选择查看' }}
              </span>
            </button>
          </div>
        </div>

        <article
          v-for="(step, index) in steps"
          v-show="index === activeIndex"
          :id="`journey-panel-${index}`"
          :key="step.title"
          class="journey-stage"
          :class="{ 'is-active': index === activeIndex }"
          role="tabpanel"
          tabindex="0"
          :aria-labelledby="`journey-tab-${index}`"
        >
            <div class="stage-copy">
              <div class="stage-title-row">
                <span class="stage-icon" aria-hidden="true">
                  <el-icon :size="24"><component :is="step.icon" /></el-icon>
                </span>
                <div>
                  <span class="stage-index">STEP {{ step.number }}</span>
                  <h3>{{ step.title }}</h3>
                </div>
              </div>

              <p class="stage-description">{{ step.description }}</p>

              <dl class="stage-facts">
                <div class="fact-row">
                  <dt>参与角色</dt>
                  <dd class="actor-list">
                    <span v-for="actor in step.actors" :key="actor">{{ actor }}</span>
                  </dd>
                </div>

                <div class="fact-row">
                  <dt>服务链路</dt>
                  <dd>
                    <ol class="service-chain" :aria-label="`${step.title}的服务链路`">
                      <li v-for="service in step.services" :key="service">{{ service }}</li>
                    </ol>
                  </dd>
                </div>
              </dl>
            </div>

            <div class="stage-preview" aria-live="polite" aria-atomic="true">
              <div class="preview-head">
                <span>业务状态示意</span>
                <span class="preview-code">{{ step.preview.code }}</span>
              </div>

              <div class="preview-state">
                <span class="preview-icon" aria-hidden="true">
                  <el-icon :size="28"><component :is="step.icon" /></el-icon>
                </span>
                <div>
                  <span class="preview-label">当前节点</span>
                  <strong>{{ step.preview.title }}</strong>
                  <p>{{ step.preview.note }}</p>
                </div>
              </div>

              <ul class="signal-list" aria-label="当前节点状态">
                <li v-for="signal in step.preview.signals" :key="signal.label">
                  <span
                    class="signal-check"
                    :class="`is-${signal.tone || 'success'}`"
                    aria-hidden="true"
                  >
                    <el-icon :size="16">
                      <component :is="signalIcons[signal.tone || 'success']" />
                    </el-icon>
                  </span>
                  <span class="signal-label">{{ signal.label }}</span>
                  <strong>{{ signal.value }}</strong>
                </li>
              </ul>
            </div>
        </article>
      </div>
    </div>
  </section>
</template>

<script setup>
import { nextTick, ref } from 'vue'
import {
  Bell,
  CircleCheck,
  Clock,
  Dish,
  DocumentChecked,
  InfoFilled,
  Shop,
  Star
} from '@element-plus/icons-vue'

const steps = [
  {
    number: '01',
    title: '发现商家',
    icon: Shop,
    description: '用户通过位置、搜索与营业状态筛选合适商家，平台同步返回店铺信息与可售菜品摘要。',
    actors: ['用户端', '商家端'],
    services: ['gateway', 'merchant', 'product'],
    preview: {
      code: 'DISCOVERY READY',
      title: '可选商家已呈现',
      note: '浏览结果与商家营业状态保持同步。',
      signals: [
        { label: '位置与筛选', value: '已应用' },
        { label: '商家营业状态', value: '已同步' },
        { label: '菜品摘要', value: '可浏览' }
      ]
    }
  },
  {
    number: '02',
    title: '选择菜品',
    icon: Dish,
    description: '用户进入商家详情，确认菜品规格与数量；购物车持续汇总选择结果并校验可售状态。',
    actors: ['用户端', '商家端'],
    services: ['gateway', 'product', 'order'],
    preview: {
      code: 'CART SYNCED',
      title: '菜品规格已确认',
      note: '价格、规格和购物车状态已完成同步。',
      signals: [
        { label: '规格选择', value: '已确认' },
        { label: '可售状态', value: '校验通过' },
        { label: '购物车', value: '已同步' }
      ]
    }
  },
  {
    number: '03',
    title: '提交订单',
    icon: DocumentChecked,
    description: '平台校验订单信息、营销规则与支付状态，将确认后的订单送入统一处理链路。',
    actors: ['用户端', '平台服务'],
    services: ['gateway', 'marketing', 'order', 'payment'],
    preview: {
      code: 'ORDER CREATED',
      title: '订单已进入处理链路',
      note: '优惠、订单与支付状态按顺序完成处理。',
      signals: [
        { label: '优惠规则', value: '已计算' },
        { label: '订单信息', value: '已创建' },
        { label: '支付状态', value: '待确认', tone: 'pending' }
      ]
    }
  },
  {
    number: '04',
    title: '商家接单',
    icon: CircleCheck,
    description: '商家工作台接收新订单并完成接单操作，订单状态同步回用户端并进入备餐阶段。',
    actors: ['商家端', '用户端'],
    services: ['gateway', 'order', 'merchant'],
    preview: {
      code: 'MERCHANT ACCEPTED',
      title: '商家已响应订单',
      note: '接单结果已写入订单并同步至业务两端。',
      signals: [
        { label: '接单状态', value: '已确认' },
        { label: '用户订单', value: '已更新' },
        { label: '后厨任务', value: '准备中', tone: 'pending' }
      ]
    }
  },
  {
    number: '05',
    title: '实时通知',
    icon: Bell,
    description: '订单状态通过 SSE 长连接实时推送；跨实例场景由 Redis 广播，前端同步呈现最新进展。',
    actors: ['用户端', '商家端'],
    services: ['order', 'notification', 'Redis'],
    preview: {
      code: 'EVENT DELIVERED',
      title: '订单状态已实时送达',
      note: '状态事件从业务服务传递到当前客户端。',
      signals: [
        { label: 'SSE 连接', value: '已建立' },
        { label: '状态事件', value: '已发布' },
        { label: '前端消息', value: '已呈现' }
      ]
    }
  },
  {
    number: '06',
    title: '评价完成',
    icon: Star,
    description: '订单完成后，用户提交评价，商家可跟进回复，平台将评价与积分结果纳入业务闭环。',
    actors: ['用户端', '商家端'],
    services: ['gateway', 'review', 'marketing'],
    preview: {
      code: 'JOURNEY CLOSED',
      title: '订单闭环已完成',
      note: '评价、回复与积分记录均进入后续流程。',
      signals: [
        { label: '评价内容', value: '已提交' },
        { label: '商家反馈', value: '可回复', tone: 'neutral' },
        { label: '积分记录', value: '已更新' }
      ]
    }
  }
]

const activeIndex = ref(0)
const stepButtons = ref([])
const signalIcons = {
  success: CircleCheck,
  pending: Clock,
  neutral: InfoFilled
}

const setStepButton = (element, index) => {
  if (element) stepButtons.value[index] = element
}

const selectStep = (index) => {
  activeIndex.value = index
}

const focusStep = (index) => {
  activeIndex.value = index
  nextTick(() => stepButtons.value[index]?.focus())
}

const handleStepKeydown = (event, index) => {
  let targetIndex

  if (event.key === 'ArrowRight') targetIndex = (index + 1) % steps.length
  if (event.key === 'ArrowLeft') targetIndex = (index - 1 + steps.length) % steps.length
  if (event.key === 'Home') targetIndex = 0
  if (event.key === 'End') targetIndex = steps.length - 1

  if (targetIndex === undefined) return

  event.preventDefault()
  focusStep(targetIndex)
}
</script>

<style scoped lang="scss">
.order-journey {
  padding: 96px 0;
  overflow: hidden;
  background: var(--portal-section-primary);
}


.journey-heading {
  display: grid;
  grid-template-columns: minmax(180px, 0.35fr) minmax(0, 1fr);
  gap: 48px;
  align-items: end;
  margin-bottom: 48px;
}

.heading-copy {
  h2 {
    color: var(--text-primary);
    font-size: clamp(26px, 3vw, 36px);
    font-weight: 800;
    line-height: 1.25;
  }

  p {
    max-width: 680px;
    margin-top: 12px;
    color: var(--text-secondary);
    font-size: 15px;
    line-height: 1.7;
  }
}

.journey-shell {
  min-width: 0;
}

.steps-track {
  max-width: 100%;
  padding: 4px 0;
  overflow-x: auto;
  overflow-y: hidden;
  overscroll-behavior-inline: contain;
  scrollbar-width: thin;
  scrollbar-color: var(--border-strong) transparent;
}

.steps-list {
  position: relative;
  display: flex;
  min-width: 864px;

  &::before {
    position: absolute;
    top: 23px;
    right: 72px;
    left: 72px;
    height: 2px;
    background: var(--border-default);
    content: '';
  }
}

.step-button {
  position: relative;
  z-index: 1;
  display: flex;
  flex: 1 0 144px;
  min-width: 0;
  min-height: 96px;
  padding: 0 8px 12px;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-secondary);
  cursor: pointer;
  touch-action: manipulation;
  align-items: center;
  flex-direction: column;
  transition: color var(--duration-fast) var(--ease-out),
    background-color var(--duration-fast) var(--ease-out),
    transform var(--duration-fast) var(--ease-out);

  &:hover {
    background: transparent;
    color: var(--text-primary);

    .step-number {
      border-color: var(--brand-300, var(--brand-500));
      background: var(--brand-50);
      color: var(--text-brand);
      box-shadow: 0 0 0 6px color-mix(in srgb, var(--brand-500) 12%, transparent);
    }
  }

  &:active {
    background: transparent;
    transform: scale(0.98);
  }

  &.is-active {
    color: var(--text-secondary);
    animation: journey-button-activate 280ms var(--ease-out);

    .step-number {
      border-color: var(--brand-500);
      background: var(--brand-gradient);
      color: var(--text-inverse);
      box-shadow: var(--shadow-brand);
      animation: journey-step-activate var(--duration-base) var(--ease-out);
    }

    .step-title {
      color: var(--text-primary);
    }
  }
}

.step-number {
  display: grid;
  width: 46px;
  height: 46px;
  border: 2px solid var(--border-default);
  border-radius: var(--radius-full);
  background: var(--surface);
  color: var(--text-secondary);
  font-family: var(--font-mono);
  font-size: 12px;
  font-weight: 700;
  place-items: center;
  transition: border-color var(--duration-base) var(--ease-out),
    background-color var(--duration-base) var(--ease-out),
    color var(--duration-base) var(--ease-out),
    box-shadow var(--duration-base) var(--ease-out);
}

.step-title {
  margin-top: 9px;
  color: var(--text-secondary);
  font-size: 14px;
  font-weight: 700;
  line-height: 1.35;
}

.step-state {
  margin-top: 2px;
  font-size: 12px;
  line-height: 1.35;
}

.journey-stage {
  display: grid;
  grid-template-columns: minmax(0, 0.95fr) minmax(0, 1.05fr);
  min-height: 410px;
  margin-top: 24px;
  overflow: hidden;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--surface);
  box-shadow: var(--shadow-1);

  &.is-active {
    animation: journey-stage-fade var(--duration-base) var(--ease-out) both;

    .stage-copy {
      animation: journey-copy-in 340ms var(--ease-out) 500ms both;
    }

    .stage-preview {
      animation: journey-preview-in 340ms var(--ease-out) 600ms both;
    }
  }
}

.stage-copy,
.stage-preview {
  min-width: 0;
  padding: 44px;
}

.stage-copy {
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.stage-title-row {
  display: flex;
  gap: 16px;
  align-items: center;

  h3 {
    margin-top: 2px;
    color: var(--text-primary);
    font-size: 26px;
    font-weight: 800;
    line-height: 1.25;
  }
}

.stage-icon {
  display: grid;
  width: 52px;
  height: 52px;
  flex: 0 0 52px;
  border: 1px solid var(--brand-100);
  border-radius: var(--radius-md);
  background: var(--brand-50);
  color: var(--text-brand);
  place-items: center;
}

.stage-index,
.preview-code {
  color: var(--text-secondary);
  font-family: var(--font-mono);
  font-size: 12px;
  font-weight: 700;
}

.stage-description {
  max-width: 520px;
  margin-top: 24px;
  color: var(--text-secondary);
  font-size: 15px;
  line-height: 1.8;
}

.stage-facts {
  display: grid;
  gap: 18px;
  margin: 32px 0 0;
}

.fact-row {
  display: grid;
  grid-template-columns: 76px minmax(0, 1fr);
  gap: 16px;
  align-items: start;

  dt {
    padding-top: 5px;
    color: var(--text-secondary);
    font-size: 12px;
    font-weight: 600;
  }

  dd {
    min-width: 0;
    margin: 0;
  }
}

.actor-list,
.service-chain {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.actor-list span,
.service-chain li {
  min-height: 30px;
  padding: 5px 10px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-full);
  background: var(--surface-soft);
  color: var(--text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.service-chain {
  margin: 0;
  padding: 0;
  list-style: none;

  li {
    position: relative;
    font-family: var(--font-mono);

    &:not(:last-child) {
      margin-right: 14px;

      &::after {
        position: absolute;
        top: 50%;
        right: -17px;
        color: var(--text-secondary);
        content: '\2192';
        transform: translateY(-50%);
      }
    }
  }
}

.stage-preview {
  display: flex;
  border-left: 1px solid var(--border-default);
  background: var(--surface-soft);
  flex-direction: column;
  justify-content: center;
}

.preview-head {
  display: flex;
  gap: 16px;
  align-items: center;
  justify-content: space-between;
  color: var(--text-secondary);
  font-size: 12px;
  font-weight: 600;
}

.preview-state {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  gap: 16px;
  align-items: center;
  margin-top: 24px;
  padding-bottom: 24px;
  border-bottom: 1px solid var(--border-default);

  strong {
    display: block;
    margin-top: 2px;
    color: var(--text-primary);
    font-size: 19px;
    line-height: 1.4;
  }

  p {
    margin-top: 6px;
    color: var(--text-secondary);
    font-size: 13px;
    line-height: 1.65;
  }
}

.preview-icon {
  display: grid;
  width: 64px;
  height: 64px;
  border: 1px solid var(--decorative-icon-border);
  border-radius: var(--radius-md);
  background: var(--decorative-icon-bg);
  color: var(--decorative-icon-color);
  box-shadow: var(--decorative-icon-shadow);
  place-items: center;
}

.preview-label {
  color: var(--text-secondary);
  font-size: 12px;
}

.signal-list {
  display: grid;
  gap: 0;
  margin: 12px 0 0;
  padding: 0;
  list-style: none;

  li {
    display: grid;
    grid-template-columns: 24px minmax(0, 1fr) auto;
    gap: 10px;
    min-height: 48px;
    align-items: center;
    border-bottom: 1px solid var(--border-subtle);
    color: var(--text-secondary);

    &:last-child {
      border-bottom: 0;
    }

    strong {
      color: var(--text-primary);
      font-size: 12px;
      font-weight: 700;
    }
  }
}

.signal-check {
  display: grid;
  width: 24px;
  height: 24px;
  border-radius: var(--radius-full);
  background: var(--status-success-soft);
  color: var(--text-primary);
  place-items: center;

  &.is-pending {
    background: var(--status-warning-soft);
  }

  &.is-neutral {
    background: var(--status-info-soft);
  }
}

.signal-label {
  min-width: 0;
  font-size: 13px;
}

@keyframes journey-step-activate {
  from {
    transform: scale(0.9);
  }

  65% {
    transform: scale(1.04);
  }

  to {
    transform: scale(1);
  }
}

@keyframes journey-button-activate {
  0% {
    transform: translateY(0);
  }

  55% {
    transform: translateY(-3px);
  }

  100% {
    transform: translateY(0);
  }
}

@keyframes journey-stage-fade {
  from {
    opacity: 0;
  }

  to {
    opacity: 1;
  }
}

@keyframes journey-copy-in {
  from {
    opacity: 0;
    transform: translateX(-12px);
  }

  to {
    opacity: 1;
    transform: translateX(0);
  }
}

@keyframes journey-preview-in {
  from {
    opacity: 0;
    transform: translateX(12px);
  }

  to {
    opacity: 1;
    transform: translateX(0);
  }
}

@media (max-width: 800px) {
  .order-journey {
    padding: 80px 0;
  }

  .journey-heading {
    grid-template-columns: 1fr;
    gap: 16px;
    margin-bottom: 40px;
  }

  .journey-stage {
    grid-template-columns: 1fr;
    min-height: 690px;
  }

  .stage-copy,
  .stage-preview {
    padding: 32px;
  }

  .stage-preview {
    border-top: 1px solid var(--border-default);
    border-left: 0;
  }
}

@media (max-width: 560px) {
  .order-journey {
    padding: 64px 0;
  }

  .journey-heading {
    margin-bottom: 32px;
  }

  .steps-list {
    min-width: 768px;

    &::before {
      right: 64px;
      left: 64px;
    }
  }

  .step-button {
    flex-basis: 128px;
    min-height: 92px;
  }

  .journey-stage {
    margin-top: 16px;
    min-height: 780px;
  }

  .stage-copy,
  .stage-preview {
    padding: 24px;
  }

  .stage-title-row h3 {
    font-size: 22px;
  }

  .stage-description {
    font-size: 14px;
  }

  .stage-facts {
    margin-top: 24px;
  }

  .fact-row {
    grid-template-columns: 1fr;
    gap: 8px;

    dt {
      padding-top: 0;
    }
  }

  .preview-state {
    align-items: start;
  }

  .preview-icon {
    width: 52px;
    height: 52px;
  }

  .preview-state strong {
    font-size: 17px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .step-button,
  .step-number {
    transition: none;
  }

  .step-button:active {
    transform: none;
  }

  .step-button.is-active .step-number,
  .step-button.is-active,
  .journey-stage.is-active,
  .journey-stage.is-active .stage-copy,
  .journey-stage.is-active .stage-preview {
    animation: none;
  }
}
</style>
