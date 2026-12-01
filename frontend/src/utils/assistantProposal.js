import { afterSaleDraft } from './afterSale.js'

export function proposalStage(value) {
  return ['CART', 'ORDER', 'AFTER_SALE'].includes(value) ? value : 'NONE'
}

function id(value) {
  const number = Number(value)
  if (!Number.isSafeInteger(number) || number <= 0) throw new Error('所选记录编号不合法，请回业务页面核实')
  return number
}

export function buildProposalSelection(stage, form, data, selectionId) {
  if (!/^[A-Za-z0-9_-]{16,64}$/.test(selectionId)) throw new Error('提案意图编号不合法')
  let args
  if (stage === 'CART') {
    const dish = data.dishes.find(item => String(item.id) === String(form.dishId))
    if (!dish || !Array.isArray(dish.skus)) throw new Error('请先查询菜品详情，再明确选择菜品和数量')
    const quantity = Number(form.quantity)
    if (!Number.isInteger(quantity) || quantity < 1 || quantity > 99) throw new Error('请选择 1 到 99 份')
    args = { dishId: id(dish.id), quantity }
    if (dish.skus.length) {
      const sku = dish.skus.find(item => String(item.id) === String(form.skuId) && Number(item.status ?? 1) === 1)
      if (!sku) throw new Error('请明确选择规格')
      args.skuId = id(sku.id)
      args.selectedSpecs = String(sku.skuKey || '').split(';').filter(Boolean).map(pair => pair.replace('=', ':')).join('，') || sku.skuName
    }
  } else if (stage === 'ORDER') {
    if (!data.cart.length || !form.cartAccepted) throw new Error('请核对并选择使用当前购物车商品')
    const address = data.addresses.find(item => String(item.id) === String(form.addressId))
    if (!address) throw new Error('请明确选择收货地址')
    args = { addressId: id(address.id), fulfillmentMode: 'DELIVERY' }
    if (form.remark?.trim()) args.remark = form.remark.trim().slice(0, 200)
  } else if (stage === 'AFTER_SALE') {
    if (!data.overview?.enabled || !data.overview.canApply) throw new Error('当前订单未开放独立售后申请')
    const draft = afterSaleDraft(data.overview, {
      quantities: form.quantities,
      packagingRefund: form.packagingSelected ? Number(data.overview.packagingRemaining) : 0,
      deliveryRefund: form.deliverySelected ? Number(data.overview.deliveryRemaining) : 0,
      reasonCode: form.reasonCode,
      reasonDetails: form.reasonDetails || '', evidenceFileIds: [],
    }, selectionId)
    args = { orderId: id(data.orderId), expectedVersion: draft.expectedVersion,
      expectedFulfillmentVersion: draft.expectedFulfillmentVersion,
      items: draft.items.map(item => ({ orderItemId: id(item.orderItemId), quantity: item.quantity })),
      packagingRefund: draft.packagingRefund, deliveryRefund: draft.deliveryRefund, reasonCode: draft.reasonCode }
    if (draft.reasonDetails) args.reasonDetails = draft.reasonDetails
  } else throw new Error('当前提案阶段未开放')
  return { selectionId, stage, arguments: args }
}

export function freezeProposalSelection(selection) {
  const copy = JSON.parse(JSON.stringify(selection))
  const freeze = value => {
    if (value && typeof value === 'object') { Object.values(value).forEach(freeze); Object.freeze(value) }
    return value
  }
  return freeze(copy)
}
