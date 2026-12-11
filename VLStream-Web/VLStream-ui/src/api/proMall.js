import request from '@/utils/request'

export const getCloudStorageGatePolicy = () => request({
  url: '/vls/mall/cloud-storage/gate-policy', method: 'get'
})

export const updateCloudStorageGatePolicy = (data) => request({
  url: '/vls/mall/cloud-storage/gate-policy', method: 'put', data
})

export const runCloudStorageArchive = () => request({
  url: '/vls/mall/cloud-storage/archive/run', method: 'post'
})

export const getCloudStorageArchiveLogs = () => request({
  url: '/vls/mall/cloud-storage/archive/logs', method: 'get'
})

export const getWorkspaceApprovalSummary = () => request({
  url: '/vls/workspace/approvals/summary',
  method: 'get',
  silentError: true
})

export const getWorkspacePendingApprovals = (params = {}) => request({
  url: '/vls/workspace/approvals/pending',
  method: 'get',
  params,
  silentError: true
})

export const approveWorkspaceRequest = (id, data = {}) => request({
  url: `/vls/workspace/approvals/${encodeURIComponent(id)}/approve`,
  method: 'post',
  data
})

export const rejectWorkspaceRequest = (id, data = {}) => request({
  url: `/vls/workspace/approvals/${encodeURIComponent(id)}/reject`,
  method: 'post',
  data
})

export const getMallBillingStatus = () => request({
  url: '/vls/mall/billing/status',
  method: 'get'
})

export const getMallCatalog = (category) => request({
  url: '/vls/mall/catalog',
  method: 'get',
  params: category ? { category } : undefined
})

export const getMallOrders = (category) => request({
  url: '/vls/mall/orders',
  method: 'get',
  params: category ? { category } : undefined
})

export const createMallOrder = (data) => request({
  url: '/vls/mall/orders',
  method: 'post',
  data
})

export const getCloudStorageSummary = () => request({
  url: '/vls/mall/cloud-storage/summary',
  method: 'get'
})

export const getCloudStorageDevices = (params = {}) => request({
  url: '/vls/mall/cloud-storage/devices',
  method: 'get',
  params
})

export const bindCloudStorageDevice = (id, data) => request({
  url: `/vls/mall/cloud-storage/entitlements/${encodeURIComponent(id)}/bind`,
  method: 'post',
  data
})

export const updateCloudStorageStatus = (id, status) => request({
  url: `/vls/mall/cloud-storage/entitlements/${encodeURIComponent(id)}/status`,
  method: 'put',
  data: { status }
})

export const renewCloudStorageEntitlement = (id, payload = 30) => {
  const data = typeof payload === 'object' && payload !== null
    ? payload
    : { extraDays: payload }
  return request({
    url: `/vls/mall/cloud-storage/entitlements/${encodeURIComponent(id)}/renew`,
    method: 'post',
    data
  })
}

export const getTrafficSummary = () => request({
  url: '/vls/mall/traffic/summary',
  method: 'get'
})

export const getTrafficCards = (params = {}) => request({
  url: '/vls/mall/traffic/cards',
  method: 'get',
  params
})

export const createTrafficCard = (data) => request({
  url: '/vls/mall/traffic/cards',
  method: 'post',
  data
})

export const importTrafficCardsCsv = (csvContent) => request({
  url: '/vls/mall/traffic/cards/import',
  method: 'post',
  data: { csvContent }
})

export const syncTrafficCard = (id) => request({
  url: `/vls/mall/traffic/cards/${encodeURIComponent(id)}/sync`,
  method: 'post'
})

export const updateTrafficCardStatus = (id, status) => request({
  url: `/vls/mall/traffic/cards/${encodeURIComponent(id)}/status`,
  method: 'put',
  data: { status }
})

export const renewTrafficCard = (id, extraDays = 30) => request({
  url: `/vls/mall/traffic/cards/${encodeURIComponent(id)}/renew`,
  method: 'post',
  data: { extraDays }
})

export const getSmartServices = (keyword) => request({
  url: '/vls/mall/smart-services/list',
  method: 'get',
  params: keyword ? { keyword } : undefined
})

export const getSmartServiceBindings = (code) => request({
  url: `/vls/mall/smart-services/${encodeURIComponent(code)}/bindings`,
  method: 'get'
})

export const bindSmartServiceDevices = (code, devices) => request({
  url: `/vls/mall/smart-services/${encodeURIComponent(code)}/bind-devices`,
  method: 'post',
  data: { devices }
})

export const unbindSmartServiceDevice = (bindingId) => request({
  url: `/vls/mall/smart-services/bindings/${encodeURIComponent(bindingId)}`,
  method: 'delete'
})

export const getSimCarrierConfig = () => request({
  url: '/vls/mall/traffic/carrier-config',
  method: 'get'
})

export const saveSimCarrierConfig = (data) => request({
  url: '/vls/mall/traffic/carrier-config',
  method: 'put',
  data
})

export const testSimCarrierConfig = (data = {}) => request({
  url: '/vls/mall/traffic/carrier-config/test',
  method: 'post',
  data
})
