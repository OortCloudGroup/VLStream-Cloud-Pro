export function resolveSubModelLabel(link) {
  if (!link || typeof link !== 'object') return ''
  const alias = String(link.displayAlias || '').trim()
  if (alias) return alias
  const name = String(link.subProduct?.name || '').trim()
  if (name) return name
  return String(link.subProductId || '').trim()
}

export function computeVisibleSubModelChips(subModels, activeSubProductId = '', maxVisible = 6) {
  const list = Array.isArray(subModels) ? subModels.filter(item => item && item.subProductId) : []
  const limit = Math.max(1, Number(maxVisible) || 6)
  if (list.length <= limit) {
    return { visibleChips: list, overflowCount: 0, hasMore: false }
  }
  const activeId = String(activeSubProductId || '').trim()
  const activeIndex = activeId ? list.findIndex(item => item.subProductId === activeId) : -1
  let visibleChips
  if (activeIndex >= limit) {
    visibleChips = [...list.slice(0, limit - 1), list[activeIndex]]
  } else {
    visibleChips = list.slice(0, limit)
  }
  const overflowCount = Math.max(0, list.length - visibleChips.length)
  return { visibleChips, overflowCount, hasMore: overflowCount > 0 }
}

export function filterAttachableSubModels(allProducts, currentProductId, attachedSubModels = [], keyword = '') {
  const currentId = String(currentProductId || '').trim()
  const attachedIds = new Set(
    (Array.isArray(attachedSubModels) ? attachedSubModels : [])
      .map(item => String(item?.subProductId || '').trim())
      .filter(Boolean)
  )
  const kw = String(keyword || '').trim().toLowerCase()
  const candidates = []
  const seen = new Set()

  for (const row of Array.isArray(allProducts) ? allProducts : []) {
    const product = row?.product && typeof row.product === 'object' ? row.product : row
    const id = String(product?.id || '').trim()
    if (!id || id === currentId || attachedIds.has(id) || seen.has(id)) continue
    seen.add(id)
    if (kw) {
      const haystack = `${product.name || ''} ${product.productKey || ''} ${product.vendor || ''}`.toLowerCase()
      if (!haystack.includes(kw)) continue
    }
    candidates.push(product)
  }

  candidates.sort((a, b) => {
    const aSub = a.nodeType === 'SUB_DEVICE' ? 0 : 1
    const bSub = b.nodeType === 'SUB_DEVICE' ? 0 : 1
    return aSub - bSub
  })
  return candidates
}

export function resolveActiveBizTarget(mainProductId, activeSubProductId = '') {
  const subId = String(activeSubProductId || '').trim()
  if (subId) return subId
  return String(mainProductId || '').trim()
}

export function normalizeEditorTab(rawTab) {
  const key = String(rawTab || '').trim()
  if (key === 'info') {
    return { tab: 'tsl', expandDetails: true }
  }
  if (key === 'tsl' || key === 'shadow' || key === 'control' || key === 'biz') {
    return { tab: key, expandDetails: false }
  }
  return { tab: 'tsl', expandDetails: false }
}

function stableTraitList(traitCodes) {
  if (!Array.isArray(traitCodes)) return []
  return [...new Set(traitCodes.map(c => String(c || '').trim()).filter(Boolean))].sort()
}

export function buildWorkingModelSnapshot(tsl, traitCodes) {
  return JSON.stringify({
    tsl: tsl || { properties: [], events: [], services: [] },
    traitCodes: stableTraitList(traitCodes)
  })
}

export function isWorkingModelDirty(baselineSnapshot, tsl, traitCodes) {
  if (!baselineSnapshot) return false
  return buildWorkingModelSnapshot(tsl, traitCodes) !== baselineSnapshot
}

export function buildMainDetailSnapshot(product, coverImages) {
  const p = product || {}
  return JSON.stringify({
    name: p.name ?? '',
    vendor: p.vendor ?? '',
    nodeType: p.nodeType ?? '',
    protocolType: p.protocolType ?? '',
    category: p.category ?? '',
    serialParams: p.serialParams ?? '',
    iconUrl: p.iconUrl ?? '',
    description: p.description ?? '',
    detailHtml: p.detailHtml ?? '',
    coverImages: Array.isArray(coverImages) ? coverImages : []
  })
}

export function isMainDetailDirty(baselineSnapshot, product, coverImages) {
  if (!baselineSnapshot) return false
  return buildMainDetailSnapshot(product, coverImages) !== baselineSnapshot
}

export function buildCollapsedDetailSummary(product, coverImages, helpers = {}) {
  const p = product || {}
  const tp = typeof helpers.tp === 'function' ? helpers.tp : s => s
  const fmtNode = typeof helpers.formatNodeType === 'function' ? helpers.formatNodeType : s => s
  const fmtProto = typeof helpers.formatProtocol === 'function' ? helpers.formatProtocol : s => s
  const items = []
  if (p.nodeType) items.push(tp(fmtNode(p.nodeType)))
  if (p.protocolType) items.push(tp(fmtProto(p.protocolType)))
  const hasIcon = Boolean(String(p.iconUrl || '').trim())
  const hasDesc = Boolean(String(p.description || '').trim())
  const hasCovers = Array.isArray(coverImages) && coverImages.length > 0
  if (hasIcon && hasDesc) {
    items.push(tp('图标/简介已配置'))
  } else if (hasIcon || hasDesc || hasCovers) {
    items.push(tp('详情已部分配置'))
  } else {
    items.push(tp('待完善详情'))
  }
  return items.filter(Boolean)
}
