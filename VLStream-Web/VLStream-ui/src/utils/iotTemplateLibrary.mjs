export const TEMPLATE_PAGE_SIZE = 12

export function templatePageParams(
  { keyword, category, protocolType, mappedOnly, source, nodeScope: filterScope } = {},
  pageNum = 1,
  nodeScope = ''
) {
  const scope = String(nodeScope || filterScope || '').trim()
  return {
    source: source === 'TENANT' ? 'TENANT' : 'PLAZA',
    keyword: keyword?.trim() || undefined,
    category: category || undefined,
    protocolType: protocolType || undefined,
    ...(mappedOnly ? { mappedOnly: true } : {}),
    ...(scope ? { nodeScope: scope } : {}),
    pageNum,
    pageSize: TEMPLATE_PAGE_SIZE
  }
}

export function plazaCodecFields(parser) {
  return {
    name: parser.name,
    codecType: parser.codecType,
    direction: parser.direction || 'BOTH',
    scriptContent: parser.scriptContent,
    mappingJson: parser.mappingJson || '',
    sourceParserUid: parser.uid,
    sourceParserVersion: parser.version
  }
}

export function templateCapabilities(row) {
  const labels = []
  if (row.hasModbus) labels.push('寄存器映射')
  if (row.hasSnmp) labels.push('OID 映射')
  if (row.codecCount > 0) labels.push('解析规则')
  return labels
}
