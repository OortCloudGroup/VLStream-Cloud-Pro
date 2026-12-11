import { getIotDeviceGraph } from '@/api/proIot'
import { getLocalSessionToken, getPlatformAccessToken } from '@/utils/request'
import {
  buildSubDeviceIndex,
  createSubDeviceIndexCache,
  findSubDevicesForRow
} from './subDeviceLookup.mjs'

const cache = createSubDeviceIndexCache({
  fetcher: async () => {
    const res = await getIotDeviceGraph()
    return res?.data || { nodes: [] }
  },
  getScopeKey: () => `${getPlatformAccessToken() || ''}|${getLocalSessionToken() || ''}`,
  ttlMs: 15000
})

export function fetchTenantSubDeviceIndex(options) {
  return cache.fetch(options)
}

export function invalidateSubDeviceIndex() {
  cache.invalidate()
}

export { buildSubDeviceIndex, findSubDevicesForRow }
