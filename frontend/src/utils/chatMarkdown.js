const ASSISTANT_TOOL_LABELS = {
  add_to_cart: '加入购物车',
  create_order: '提交订单',
  get_activities: '查询优惠活动',
  get_addresses: '查询收货地址',
  get_admin_order_risks: '查询异常订单',
  get_admin_platform_overview: '查询平台概况',
  get_cart: '查询购物车',
  get_coupons: '查询可用优惠券',
  get_dish_detail: '查询菜品详情',
  get_merchant: '查询商家详情',
  get_merchant_business_insights: '查询经营分析',
  get_merchant_catalog_health: '查询菜品目录健康度',
  get_merchant_marketing_health: '查询营销健康度',
  get_merchant_order_detail: '查询商家订单详情',
  get_merchant_order_workload: '查询订单工作量',
  get_merchant_review_insights: '查询评价分析',
  get_merchant_reviews: '查询商家评价',
  get_merchant_sales_trends: '查询销售趋势',
  get_merchant_settlement_summary: '查询结算摘要',
  get_merchant_shop_status: '查询门店状态',
  get_order_detail: '查询订单详情',
  get_refund_eligibility: '查询退款资格',
  get_after_sale_options: '查询剩余售后商品和费用',
  get_user_orders: '查询历史订单',
  preview_order: '生成订单预览',
  preview_refund: '生成退款申请预览',
  preview_after_sale: '生成售后方案预览',
  remove_cart: '移出购物车',
  search_dishes: '搜索菜品',
  search_merchant_orders: '搜索商家订单',
  search_merchants: '搜索商家',
  draft_merchant_review_reply: '生成评价回复草稿',
  submit_refund_request: '提交退款申请',
  submit_after_sale_request: '生成售后申请确认方案',
  update_cart: '调整购物车',
}

const ASSISTANT_TOOL_NAMES = Object.keys(ASSISTANT_TOOL_LABELS)
const INTERNAL_TOOL_NAME_SOURCE = ASSISTANT_TOOL_NAMES
  .sort((left, right) => right.length - left.length)
  .join('|')
const INLINE_INTERNAL_TOOL_PATTERN = new RegExp(
  `\`(${INTERNAL_TOOL_NAME_SOURCE})(?:\\([^\`\\n]*\\))?\``,
  'g'
)
const BARE_INTERNAL_TOOL_PATTERN = new RegExp(
  `(^|[^A-Za-z0-9_])(${INTERNAL_TOOL_NAME_SOURCE})(?=$|[^A-Za-z0-9_])`,
  'g'
)

function hideIncompleteInlineToolName(text) {
  return text.replace(/`([a-z][a-z0-9_]*)$/, (match, partialName) => {
    const fullName = ASSISTANT_TOOL_NAMES.find(toolName => toolName.startsWith(partialName))
    if (!fullName) return match
    return partialName === fullName ? ASSISTANT_TOOL_LABELS[fullName] : ''
  })
}

export function sanitizeAssistantDisplayText(text) {
  if (!text) return ''
  return hideIncompleteInlineToolName(text)
    .replace(
      INLINE_INTERNAL_TOOL_PATTERN,
      (_, toolName) => ASSISTANT_TOOL_LABELS[toolName]
    )
    .replace(
      BARE_INTERNAL_TOOL_PATTERN,
      (_, prefix, toolName) => `${prefix}${ASSISTANT_TOOL_LABELS[toolName]}`
    )
}

export function normalizeAssistantMarkdown(text) {
  if (!text) return ''

  let insideCodeFence = false
  return text.split('\n').map(line => {
    if (/^\s*```/.test(line)) {
      insideCodeFence = !insideCodeFence
      return line
    }
    if (insideCodeFence || line.trimStart().startsWith('|')) return line

    return line
      .replace(/([^\n])([ \t]+)(\d+\.[ \t]+)/g, '$1\n$3')
      .replace(/([^\n])([ \t]+)([-*][ \t]+)/g, '$1\n$3')
  }).join('\n')
}
