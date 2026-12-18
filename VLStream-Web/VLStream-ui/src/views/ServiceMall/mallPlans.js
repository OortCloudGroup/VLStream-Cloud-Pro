// Presentation helpers shared by the service mall plan cards.

export function parseSpec(sku) {
  const raw = sku?.spec ?? sku?.specJson
  if (raw && typeof raw === 'object') return raw
  try {
    const parsed = JSON.parse(String(raw || '{}'))
    return parsed && typeof parsed === 'object' ? parsed : {}
  } catch {
    return {}
  }
}

// "7天循环云存储（1080P全天录像）" -> "7天循环云存储"
export function planTitle(name) {
  return String(name || '').split(/[（(]/)[0].trim() || String(name || '')
}

export function priceYuan(priceCents) {
  const yuan = Number(priceCents || 0) / 100
  return Number.isInteger(yuan) ? String(yuan) : yuan.toFixed(2)
}

export function cycleSuffix(billingCycle) {
  return {
    MONTHLY: '/月',
    QUARTERLY: '/季',
    YEARLY: '/年'
  }[String(billingCycle || 'MONTHLY').toUpperCase()] || '/月'
}

export function activePlans(catalog) {
  return (Array.isArray(catalog) ? catalog : [])
    .filter(sku => !sku?.status || String(sku.status).toUpperCase() === 'ACTIVE')
}

// Recommend the middle plan of three or more; a single or pair of plans gets no badge.
export function featuredPlanIndex(plans) {
  return plans.length >= 3 ? Math.floor(plans.length / 2) : -1
}
