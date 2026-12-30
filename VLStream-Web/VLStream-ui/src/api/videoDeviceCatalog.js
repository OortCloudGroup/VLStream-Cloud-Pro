import { dataOnlyIds } from './observations'
import { withoutRestrictedCameras } from '@/utils/observationView.mjs'
import request from '@/utils/wvpRequest'
import { getGatewayCatalog } from '@/api/cameraGateway'
import { loadVideoDeviceCatalog, normalizeVideoDevice, sortVideoDevices, videoDeviceStats } from '@/utils/videoSquareCatalog'

export const getVideoDeviceCatalog = async ({ signal, timeout, silentError } = {}) => {
  const [baseRes, gwRes] = await Promise.allSettled([
    loadVideoDeviceCatalog(params => request({
      url: '/video/device/list',
      method: 'get',
      params,
      signal,
      timeout,
      silentError,
    })),
    getGatewayCatalog({ signal, silentError: true })
  ])
  const base = baseRes.status === 'fulfilled' ? baseRes.value : { devices: [], protocols: [], stats: null }
  if (baseRes.status === 'rejected' && gwRes.status === 'rejected') {
    throw baseRes.reason
  }
  const gwRows = gwRes.status === 'fulfilled'
    ? (gwRes.value?.data?.rows || gwRes.value?.data?.devices || [])
    : []
  const gwDevices = Array.isArray(gwRows)
    ? gwRows.map(d => normalizeVideoDevice({ ...d, catalogSource: 'VIDEO_SQUARE' }))
    : []
  // Check both catalogs before de-duplication so a second listing cannot restore a restricted row.
  const ids = [...base.devices, ...gwDevices].flatMap(d => [d.deviceId, ...(d.sources || [])
    .filter(s => String(s.protocol).toUpperCase() === 'VLSTREAM').flatMap(s => [s.deviceId, 'row#' + s.rowId])])
  const restricted = await dataOnlyIds(ids, signal)
  base.devices = withoutRestrictedCameras(base.devices, restricted)
  if (restricted.size) base.stats = videoDeviceStats(base.devices)
  if (!gwDevices.length) return base
  const seen = new Set(base.devices.map(d => String(d.id)))
  const merged = [...base.devices]
  for (const d of withoutRestrictedCameras(gwDevices, restricted)) {
    if (!seen.has(String(d.id))) {
      seen.add(String(d.id))
      merged.push(d)
    }
  }
  const protocols = [...new Set([...(base.protocols || []), 'ISUP', 'DAHUA'])]
  if (restricted.size) return { devices: sortVideoDevices(merged), protocols, stats: videoDeviceStats(merged) }
  const gwStats = gwRes.status === 'fulfilled' ? gwRes.value?.data?.stats : null
  const mergedStats = base.stats && gwStats
    ? {
        total: Number(base.stats.total || 0) + Number(gwStats.total || 0),
        online: Number(base.stats.online || 0) + Number(gwStats.online || 0),
        offline: Number(base.stats.offline || 0) + Number(gwStats.offline || 0),
        unknown: Number(base.stats.unknown || 0) + Number(gwStats.unknown || 0)
      }
    : (base.stats || gwStats || null)
  return { devices: sortVideoDevices(merged), protocols, stats: mergedStats }
}
