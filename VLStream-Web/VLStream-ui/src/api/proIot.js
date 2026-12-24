import request, { getLocalSessionToken, getPlatformAccessToken } from '@/utils/request'
import { syncLlmAuthorization } from '@/utils/llmAuthorization'

const p = v => encodeURIComponent(v)

function buildWvpForwardHeaders() {
  const platformToken = String(getPlatformAccessToken() || '').trim()
  const localToken = String(getLocalSessionToken() || '').trim()
  const headers = {}
  if (platformToken) headers['X-Wvp-Platform-Token'] = platformToken.replace(/^Bearer\s+/i, '')
  if (localToken) headers['X-VLStream-Token'] = localToken.replace(/^Bearer\s+/i, '')
  return headers
}

export const listWvpCameraCandidates = (options = {}) => {
  const opts = typeof options === 'string' ? { protocol: options } : (options || {})
  const protocol = opts.protocol || 'ALL'
  const productId = opts.productId || undefined
  return request({
    url: '/vls/iot/devices/wvp-candidates',
    method: 'get',
    params: { protocol, ...(productId ? { productId } : {}) },
    headers: buildWvpForwardHeaders()
  })
}

export const syncWvpCameras = (options = {}) => {
  const opts = typeof options === 'string' ? { protocol: options } : (options || {})
  const protocol = opts.protocol || 'ALL'
  const productId = opts.productId || undefined
  const deviceIds = Array.isArray(opts.deviceIds) ? opts.deviceIds : undefined
  const reassignExisting = Boolean(opts.reassignExisting)
  return request({
    url: '/vls/iot/devices/sync-wvp',
    method: 'post',
    params: { protocol, ...(productId ? { productId } : {}) },
    data: {
      protocol,
      ...(productId ? { productId } : {}),
      ...(deviceIds ? { deviceIds } : {}),
      ...(deviceIds ? { reassignExisting } : {})
    },
    headers: buildWvpForwardHeaders()
  })
}
export const startIotRestream = (productId, taskId) => request({
  url: `/vls/iot/products/${p(productId)}/restreams/${p(taskId)}/start`, method: 'post'
})

export const stopIotRestream = (productId, taskId) => request({
  url: `/vls/iot/products/${p(productId)}/restreams/${p(taskId)}/stop`, method: 'post'
})

export const syncIotRestream = (productId, taskId) => request({
  url: `/vls/iot/products/${p(productId)}/restreams/${p(taskId)}/sync`, method: 'post'
})

export const listIotProducts = (params = {}) => request({
  url: '/vls/iot/products',
  method: 'get',
  params
})

export const listIotTemplates = () => request({
  url: '/vls/iot/products/templates',
  method: 'get'
})

export const listPlazaParsers = params => request({ url: '/vls/iot/plaza/parsers', method: 'get', params })
export const getPlazaParserDetail = uid => request({ url: `/vls/iot/plaza/parsers/${p(uid)}`, method: 'get' })

export const pageIotTemplates = params => request({
  url: '/vls/iot/products/templates/page',
  method: 'get',
  params
})

export const getIotProduct = (id) => request({
  url: `/vls/iot/products/${p(id)}`,
  method: 'get'
})

export const createIotProduct = (data) => request({
  url: '/vls/iot/products',
  method: 'post',
  data
})

export const updateIotProduct = (id, data) => request({
  url: `/vls/iot/products/${p(id)}`,
  method: 'put',
  data
})

export const deleteIotProduct = (id) => request({
  url: `/vls/iot/products/${p(id)}`,
  method: 'delete'
})

export const cloneIotTemplate = (templateId, name) => request({
  url: `/vls/iot/products/from-template/${p(templateId)}`,
  method: 'post',
  data: { name }
})

export const saveIotProductAsTemplate = (id, versionSource) => request({
  url: `/vls/iot/products/${p(id)}/save-as-template`,
  method: 'post',
  params: versionSource ? { versionSource } : undefined
})

export const listIotTraits = () => request({
  url: '/vls/iot/traits',
  method: 'get'
})

export const getIotProductTsl = (id) => request({
  url: `/vls/iot/products/${p(id)}/tsl`,
  method: 'get'
})

export const listIotProductSubModels = (productId) => request({
  url: `/vls/iot/products/${p(productId)}/sub-models`,
  method: 'get'
})

export const attachIotProductSubModel = (productId, data) => request({
  url: `/vls/iot/products/${p(productId)}/sub-models`,
  method: 'post',
  data
})

export const createAndAttachIotProductSubModel = (productId, data) => request({
  url: `/vls/iot/products/${p(productId)}/sub-models/create`,
  method: 'post',
  data
})

export const cloneSubModelTemplateAndAttach = (productId, templateId, data = {}) => request({
  url: `/vls/iot/products/${p(productId)}/sub-models/from-template/${p(templateId)}`,
  method: 'post',
  data
})

export const detachIotProductSubModel = (productId, subProductId) => request({
  url: `/vls/iot/products/${p(productId)}/sub-models/${p(subProductId)}`,
  method: 'delete'
})

export const saveIotProductTsl = (id, data) => request({
  url: `/vls/iot/products/${p(id)}/tsl`,
  method: 'put',
  data
})

export const publishIotProductTsl = (id, data) => request({
  url: `/vls/iot/products/${p(id)}/tsl/publish`,
  method: 'post',
  ...(data !== undefined ? { data } : {})
})

export const getIotIntegrationDoc = (id, protocolType) => request({
  url: `/vls/iot/products/${p(id)}/doc`,
  method: 'get',
  params: protocolType ? { protocolType } : undefined
})

export const getIotVideoIntegration = (id) => request({
  url: `/vls/iot/products/${p(id)}/video-integration`,
  method: 'get'
})

export const createIotRestream = (productId, data) => request({
  url: `/vls/iot/products/${p(productId)}/restreams`,
  method: 'post',
  data
})

export const updateIotRestream = (productId, taskId, data) => request({
  url: `/vls/iot/products/${p(productId)}/restreams/${p(taskId)}`,
  method: 'put',
  data
})

export const rotateIotDeviceCredentials = (deviceId) => request({
  url: `/vls/iot/devices/${p(deviceId)}/rotate-credentials`,
  method: 'post'
})

export const deleteIotRestream = (productId, taskId) => request({
  url: `/vls/iot/products/${p(productId)}/restreams/${p(taskId)}`,
  method: 'delete'
})

export const listIotDevices = (params = {}) => request({
  url: '/vls/iot/devices',
  method: 'get',
  params
})

export const listIotDeviceTree = (params = {}) => request({
  url: '/vls/iot/devices/tree',
  method: 'get',
  params
})

export const getIotDeviceGraph = (params = {}) => request({
  url: '/vls/iot/devices/graph',
  method: 'get',
  params,
  silentError: true
})

export const ensureIotCameraDevice = (data) => request({
  url: '/vls/iot/devices/ensure-camera',
  method: 'post',
  data
})

export const attachIotSubDevice = (parentDeviceId, subDeviceId) => request({
  url: `/vls/iot/devices/${p(parentDeviceId)}/sub-devices/${p(subDeviceId)}/attach`,
  method: 'post'
})

export const detachIotSubDevice = (subDeviceId) => request({
  url: `/vls/iot/devices/${p(subDeviceId)}/detach`,
  method: 'post'
})

export const getIotDevice = (deviceId) => request({
  url: `/vls/iot/devices/${p(deviceId)}`,
  method: 'get'
})

export const registerIotDevice = (data) => request({
  url: '/vls/iot/devices',
  method: 'post',
  data
})

export const deleteIotDevice = (deviceId) => request({
  url: `/vls/iot/devices/${p(deviceId)}`,
  method: 'delete'
})

export const getIotSubDevices = (deviceId) => request({
  url: `/vls/iot/devices/${p(deviceId)}/sub-devices`,
  method: 'get'
})

export const getIotDeviceShadow = (deviceId, silentError = false) => request({
  silentError,
  url: `/vls/iot/devices/${p(deviceId)}/shadow`,
  method: 'get'
})

export const setIotDeviceDesired = (deviceId, properties, messageId) => request({
  url: `/vls/iot/devices/${p(deviceId)}/shadow/desired`,
  method: 'put',
  data: { properties, messageId }
})

export const invokeIotDeviceService = (deviceId, identifier, params, messageId) => request({
  url: `/vls/iot/devices/${p(deviceId)}/services/${p(identifier)}`,
  method: 'post',
  data: { params, messageId }
})

export const getIotDeviceCommands = (deviceId) => request({
  url: `/vls/iot/devices/${p(deviceId)}/commands`,
  method: 'get'
})

export const getIotDeviceTelemetry = (deviceId, params = {}) => request({
  url: `/vls/iot/devices/${p(deviceId)}/telemetry`,
  method: 'get',
  params
})

export const getIotDeviceDetailView = (deviceId) => request({
  url: `/vls/iot/devices/${p(deviceId)}/detail-view`,
  method: 'get',
  silentError: true
})

export const getIotDeviceRuntimeProfile = (deviceId) => request({
  url: `/vls/iot/devices/${p(deviceId)}/runtime-profile`,
  method: 'get',
  silentError: true
})

export const bindIotDeviceModel = (deviceId, data) => request({
  url: `/vls/iot/devices/${p(deviceId)}/bind-model`,
  method: 'put',
  data
})

export const listIotTriggers = (productId, options = {}) => request({
  url: `/vls/iot/products/${p(productId)}/triggers`,
  method: 'get',
  ...options
})

export const listIotReferencedTriggers = (productId) => request({
  url: `/vls/iot/products/${p(productId)}/referenced-triggers`,
  method: 'get'
})

export const saveIotTrigger = (productId, data) => request({
  url: `/vls/iot/products/${p(productId)}/triggers`,
  method: 'post',
  data
})

export const deleteIotTrigger = (productId, triggerId) => request({
  url: `/vls/iot/products/${p(productId)}/triggers/${p(triggerId)}`,
  method: 'delete'
})

export const listIotAlarmLogs = (productId, options = {}) => request({
  url: `/vls/iot/products/${p(productId)}/alarm-logs`,
  method: 'get',
  ...options
})

export const listIotSchedules = (productId, options = {}) => request({
  url: `/vls/iot/products/${p(productId)}/schedules`,
  method: 'get',
  ...options
})

export const saveIotSchedule = (productId, data) => request({
  url: `/vls/iot/products/${p(productId)}/schedules`,
  method: 'post',
  data
})

export const deleteIotSchedule = (productId, taskId) => request({
  url: `/vls/iot/products/${p(productId)}/schedules/${p(taskId)}`,
  method: 'delete'
})

export const runIotScheduleNow = (productId, taskId, force = false) => request({
  url: `/vls/iot/products/${p(productId)}/schedules/${p(taskId)}/run-now`,
  method: 'post',
  params: force ? { force: true } : undefined
})

export const listIotScheduleLogs = (productId) => request({
  url: `/vls/iot/products/${p(productId)}/schedule-logs`,
  method: 'get'
})

export const listIotScheduleLogsPage = (productId, params = {}) => request({
  url: `/vls/iot/products/${p(productId)}/schedule-logs/page`,
  method: 'get',
  params
})

export const listIotRouteLogs = (productId, params = {}) => request({
  url: `/vls/iot/products/${p(productId)}/route-logs`,
  method: 'get',
  params
})

export const retryIotRouteLog = (productId, logId) => request({
  url: `/vls/iot/products/${p(productId)}/route-logs/${p(logId)}/retry`,
  method: 'post'
})

export const listIotRoutes = (productId, options = {}) => request({
  url: `/vls/iot/products/${p(productId)}/routes`,
  method: 'get',
  ...options
})

export const saveIotRoute = (productId, data) => request({
  url: `/vls/iot/products/${p(productId)}/routes`,
  method: 'post',
  data
})

export const deleteIotRoute = (productId, routeId) => request({
  url: `/vls/iot/products/${p(productId)}/routes/${p(routeId)}`,
  method: 'delete'
})

export const testIotRouteConnection = (productId, data) => request({
  url: `/vls/iot/products/${p(productId)}/routes/test-connection`,
  method: 'post',
  data
})

export const listIotCodecs = (productId) => request({
  url: `/vls/iot/products/${p(productId)}/codecs`,
  method: 'get'
})

export const saveIotCodec = (productId, data) => request({
  url: `/vls/iot/products/${p(productId)}/codecs`,
  method: 'post',
  data
})

export const deleteIotCodec = (productId, codecId) => request({
  url: `/vls/iot/products/${p(productId)}/codecs/${p(codecId)}`,
  method: 'delete'
})

export const dryRunIotCodec = (productId, data) => request({
  url: `/vls/iot/products/${p(productId)}/codecs/dry-run`,
  method: 'post',
  data
})

export const compileIotCodecToLua = (productId, data) => request({
  url: `/vls/iot/products/${p(productId)}/codecs/compile-lua`,
  method: 'post',
  data
})

export const getTelemetryStoreStatus = () => request({
  url: '/vls/iot/system/telemetry-store',
  method: 'get',
  silentError: true
})

export const listIotGateways = (productId) => request({
  url: '/vls/iot/gateways',
  method: 'get',
  params: { productId }
})

export const saveIotGateway = (data) => request({
  url: '/vls/iot/gateways',
  method: 'post',
  data
})

export const deleteIotGateway = (id) => request({
  url: `/vls/iot/gateways/${p(id)}`,
  method: 'delete'
})

export const startIotGateway = (id) => request({
  url: `/vls/iot/gateways/${p(id)}/start`,
  method: 'post'
})

export const stopIotGateway = (id) => request({
  url: `/vls/iot/gateways/${p(id)}/stop`,
  method: 'post'
})

export const pollIotGatewayNow = (id) => request({
  url: `/vls/iot/gateways/${p(id)}/poll-now`,
  method: 'post'
})

export const writeIotGateway = (id, data) => request({
  url: `/vls/iot/gateways/${p(id)}/write`,
  method: 'post',
  data
})

export const simulateIotGateway = (id, data) => request({
  url: `/vls/iot/gateways/${p(id)}/simulate`,
  method: 'post',
  data
})

export const listSceneLinkages = () => request({
  url: '/vls/iot/scene-linkages',
  method: 'get'
})

export const saveSceneLinkage = (data) => request({
  url: '/vls/iot/scene-linkages',
  method: 'post',
  data
})

export const deleteSceneLinkage = (id) => request({
  url: `/vls/iot/scene-linkages/${p(id)}`,
  method: 'delete'
})

export const testSceneLinkage = (id, data = {}) => request({
  url: `/vls/iot/scene-linkages/${p(id)}/test`,
  method: 'post',
  data
})

export const listSceneLinkageLogs = () => request({
  url: '/vls/iot/scene-linkages/logs',
  method: 'get'
})

export const listNotificationChannels = () => request({
  url: '/vls/iot/notification-channels',
  method: 'get'
})

export const saveNotificationChannel = (data) => request({
  url: '/vls/iot/notification-channels',
  method: 'post',
  data
})

export const deleteNotificationChannel = (id) => request({
  url: `/vls/iot/notification-channels/${p(id)}`,
  method: 'delete'
})

export const testNotificationChannel = (id) => request({
  url: `/vls/iot/notification-channels/${p(id)}/test`,
  method: 'post'
})

export const listOpenApps = () => request({
  url: '/vls/iot/open-apps',
  method: 'get'
})

export const createOpenApp = (data) => request({
  url: '/vls/iot/open-apps',
  method: 'post',
  data
})

export const updateOpenApp = (id, data) => request({
  url: `/vls/iot/open-apps/${p(id)}`,
  method: 'put',
  data
})

export const toggleOpenAppSubscription = (id, productId, subscribed = true) => request({
  url: `/vls/iot/open-apps/${p(id)}/subscriptions`,
  method: 'post',
  data: { productId, subscribed }
})

export const rotateOpenAppSecret = (id) => request({
  url: `/vls/iot/open-apps/${p(id)}/rotate-secret`,
  method: 'post'
})

export const deleteOpenApp = (id) => request({
  url: `/vls/iot/open-apps/${p(id)}`,
  method: 'delete'
})

export const testOpenAppLive = (id, data) => request({
  url: `/vls/iot/open-apps/${p(id)}/live-test`,
  method: 'post',
  data
})

export const listOpenAppAuditLogs = (params = {}) => request({
  url: '/vls/iot/open-apps/audit-logs',
  method: 'get',
  params
})

export const simulateIotFeed = (productId, data) => request({
  url: `/vls/iot/products/${p(productId)}/feed-test`,
  method: 'post',
  data
})

async function withOortCloudRetry(callApi) {
  try {
    return await callApi()
  } catch (err) {
    const msg = String(err?.message || '')
    if (!msg.includes('OortCloud')) {
      throw err
    }
    try {
      const tenantMode = getPlatformAccessToken() ? 'multi' : 'single'
      const synced = await syncLlmAuthorization(tenantMode, { automatic: true })
      if (synced?.authorized) {
        return await callApi()
      }
    } catch {
      // Fall through and let caller guide the user to authorize OortCloud.
    }
    throw err
  }
}

export const generateIotModelDescription = (data) => request({
  url: '/vls/iot/products/ai/generate-description',
  method: 'post',
  data,
  timeout: 90000
})

export const generateIotModelDescriptionWithOortCloud = (data) =>
  withOortCloudRetry(() => generateIotModelDescription(data))

export const generateIotTsl = (data) => request({
  url: '/vls/iot/products/ai/generate-tsl',
  method: 'post',
  data,
  timeout: 90000
})

export const generateIotTslWithOortCloud = (data) =>
  withOortCloudRetry(() => generateIotTsl(data))

export const recommendIotProductIcon = (data) => request({
  url: '/vls/iot/products/ai/recommend-icon',
  method: 'post',
  data,
  timeout: 45000
})

export const recommendIotProductIconWithOortCloud = (data) =>
  withOortCloudRetry(() => recommendIotProductIcon(data))

export const uploadIotProductMedia = (type, file) => {
  const form = new FormData()
  form.append('type', type)
  form.append('file', file)
  return request({
    url: '/vls/iot/products/media/upload',
    method: 'post',
    data: form,
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 60000
  })
}

export const listIotProductFiles = (productId, deviceId) => request({
  url: `/vls/iot/products/${p(productId)}/files`,
  method: 'get',
  params: deviceId ? { deviceId } : undefined
})

export const listIotProductFilesPage = (productId, params = {}, options = {}) => request({
  url: `/vls/iot/products/${p(productId)}/files/page`,
  method: 'get',
  params,
  ...options
})

export const uploadIotProductFile = (productId, formData) => request({
  url: `/vls/iot/products/${p(productId)}/files/upload`,
  method: 'post',
  data: formData,
  headers: { 'Content-Type': 'multipart/form-data' },
  timeout: 120000
})

export const deleteIotProductFile = (productId, fileId) => request({
  url: `/vls/iot/products/${p(productId)}/files/${p(fileId)}`,
  method: 'delete'
})

export const issueIotSignedUploadToken = (productId, data = {}) => request({
  url: `/vls/iot/products/${p(productId)}/files/signed-upload-token`,
  method: 'post',
  data
})

export const simulateIotMqttAttachment = (productId, data) => request({
  url: `/vls/iot/products/${p(productId)}/files/simulate-mqtt-attachment`,
  method: 'post',
  data
})

export const listNorthboundApps = (params = {}) => request({
  url: '/vls/iot/northbound-apps',
  method: 'get',
  params
})

export const createNorthboundApp = (data) => request({
  url: '/vls/iot/northbound-apps',
  method: 'post',
  data
})

export const updateNorthboundApp = (id, data) => request({
  url: `/vls/iot/northbound-apps/${p(id)}`,
  method: 'put',
  data
})

export const toggleNorthboundAppSubscription = (id, productId, subscribed = true) => request({
  url: `/vls/iot/northbound-apps/${p(id)}/subscriptions`,
  method: 'post',
  data: { productId, subscribed }
})

export const rotateNorthboundAppSecret = (id) => request({
  url: `/vls/iot/northbound-apps/${p(id)}/rotate-secret`,
  method: 'post'
})

export const deleteNorthboundApp = (id) => request({
  url: `/vls/iot/northbound-apps/${p(id)}`,
  method: 'delete'
})

export const getBimLayout = (templateId) => request({
  url: `/vls/iot/bim-layouts/${p(templateId)}`,
  method: 'get',
  silentError: true
})

export const saveBimLayout = (templateId, data) => request({
  url: `/vls/iot/bim-layouts/${p(templateId)}`,
  method: 'put',
  data
})

export const resetBimLayout = (templateId) => request({
  url: `/vls/iot/bim-layouts/${p(templateId)}`,
  method: 'delete'
})
