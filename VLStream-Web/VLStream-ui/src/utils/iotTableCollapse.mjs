export const DEFAULT_COLLAPSE_LIMITS = Object.freeze({
  properties: 10,
  events: 6,
  shadowProperties: 10,
  services: 8
})

export function computeCollapsibleSlice(items, options = {}) {
  const list = Array.isArray(items) ? items : []
  const rawLimit = Number(options.limit)
  const limit = Number.isFinite(rawLimit) && rawLimit > 0 ? Math.floor(rawLimit) : 10
  const total = list.length
  const canCollapse = total > limit
  const forceExpand = Boolean(options.forceExpand)
  const isExpanded = !canCollapse || Boolean(options.expanded) || forceExpand
  const visibleItems = isExpanded ? list : list.slice(0, limit)
  const hiddenCount = Math.max(0, total - visibleItems.length)
  return {
    visibleItems,
    total,
    hiddenCount,
    canCollapse,
    isExpanded,
    forceExpand,
    limit
  }
}
