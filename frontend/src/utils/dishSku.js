const sortByOrder = (list = []) => {
  return [...list].sort((a, b) => {
    const orderA = Number(a?.sortOrder ?? 0)
    const orderB = Number(b?.sortOrder ?? 0)
    if (orderA !== orderB) return orderA - orderB
    return Number(a?.id ?? 0) - Number(b?.id ?? 0)
  })
}

export function hasDishSkus(dish = {}) {
  return Array.isArray(dish.skus) && dish.skus.length > 0
}

export function createDefaultSpecSelection(groups = []) {
  return sortByOrder(groups).reduce((selection, group) => {
    const firstOption = sortByOrder(group.options || [])[0]
    if (group?.name && firstOption?.name) {
      selection[group.name] = firstOption.name
    }
    return selection
  }, {})
}

export function buildSkuKey(groups = [], selection = {}) {
  return sortByOrder(groups)
    .map(group => {
      const value = selection[group.name]
      return value ? `${group.name}=${value}` : ''
    })
    .filter(Boolean)
    .join(';')
}

export function findMatchedSku(dish = {}, selection = {}) {
  const skuKey = buildSkuKey(dish.specGroups || [], selection)
  if (!skuKey) return null
  // 库存已统一到菜品级（dish.stock），SKU 不再有独立库存，匹配只看 skuKey 与上架状态。
  return (dish.skus || []).find(sku => {
    return sku.skuKey === skuKey && Number(sku.status) === 1
  }) || null
}

export function formatSkuSelectionText(selection = {}) {
  return Object.entries(selection)
    .filter(([, value]) => value)
    .map(([key, value]) => `${key}:${value}`)
    .join('，')
}

export function generateSkuRows(groups = [], existingRows = [], defaults = {}) {
  const validGroups = sortByOrder(groups)
    .map(group => ({
      ...group,
      options: sortByOrder(group.options || []).filter(option => option?.name)
    }))
    .filter(group => group?.name && group.options.length > 0)

  if (validGroups.length === 0) return []

  const existingByKey = new Map((existingRows || []).map(row => [row.skuKey, row]))
  const combinations = validGroups.reduce((rows, group) => {
    return rows.flatMap(row => group.options.map(option => ({
      selection: { ...row.selection, [group.name]: option.name },
      names: [...row.names, option.name]
    })))
  }, [{ selection: {}, names: [] }])

  return combinations.map(item => {
    const skuKey = buildSkuKey(validGroups, item.selection)
    const existing = existingByKey.get(skuKey)
    return {
      id: existing?.id || null,
      skuKey,
      skuName: existing?.skuName || item.names.join(' / '),
      price: existing?.price ?? defaults.price ?? 0,
      packagingFee: existing?.packagingFee ?? null,
      originalPrice: existing?.originalPrice ?? defaults.originalPrice ?? null,
      status: existing?.status ?? 1
    }
  })
}

export function normalizeSkuSavePayload(form = {}) {
  return {
    ...form,
    packagingFee: form.packagingFee == null ? undefined : Number(form.packagingFee).toFixed(2),
    specGroups: (form.specGroups || []).map((group, groupIndex) => ({
      id: group.id || null,
      name: (group.name || '').trim(),
      sortOrder: Number(group.sortOrder ?? groupIndex),
      options: (group.options || []).map((option, optionIndex) => ({
        id: option.id || null,
        name: (option.name || '').trim(),
        sortOrder: Number(option.sortOrder ?? optionIndex)
      })).filter(option => option.name)
    })).filter(group => group.name && group.options.length > 0),
    skus: (form.skus || []).map(sku => ({
      id: sku.id || null,
      skuKey: (sku.skuKey || '').trim(),
      skuName: (sku.skuName || '').trim(),
      price: Number(sku.price || 0).toFixed(2),
      packagingFee: sku.packagingFee == null || sku.packagingFee === '' ? null : Number(sku.packagingFee).toFixed(2),
      originalPrice: sku.originalPrice == null || sku.originalPrice === '' ? null : Number(sku.originalPrice).toFixed(2),
      status: Number(sku.status ?? 1)
    })).filter(sku => sku.skuKey && sku.skuName)
  }
}
