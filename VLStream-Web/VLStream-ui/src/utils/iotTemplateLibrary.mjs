export const TEMPLATE_PAGE_SIZE = 12

export function templatePageParams({ keyword, category, protocolType, mappedOnly }, pageNum = 1) {
  return {
    keyword: keyword?.trim() || undefined,
    category: category || undefined,
    protocolType: protocolType || undefined,
    ...(mappedOnly ? { mappedOnly: true } : {}),
    pageNum,
    pageSize: TEMPLATE_PAGE_SIZE
  }
}

export function templateCapabilities(row) {
  const labels = []
  if (row.hasModbus) labels.push('寄存器映射')
  if (row.hasSnmp) labels.push('OID 映射')
  if (row.codecCount > 0) labels.push('解析规则')
  return labels
}
