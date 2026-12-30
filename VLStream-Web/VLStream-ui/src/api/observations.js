import request from '@/utils/request'

const base = '/vls/iot/observations'
const path = device => `${base}/${encodeURIComponent(device)}`
export const latestResults = (device, signal) => request({
  url: `${path(device)}/latest`, method: 'get', silentError: true, signal
})
export const resultHistory = (device, params, signal) => request({
  url: `${path(device)}/history`, method: 'get', params, silentError: true, signal
})
export const saveAudioSettings = (device, data) => request({
  url: `${path(device)}/settings`, method: 'put', data
})

export async function dataOnlyIds(ids, signal) {
  const unique = [...new Set(ids.filter(id => id != null && id !== '').map(String))]
  const policy = new Set()
  for (let i = 0; i < unique.length; i += 1000) {
    const res = await request({
      url: `${base}/media-policy`, method: 'post', data: unique.slice(i, i + 1000), signal, silentError: true
    })
    if (!Array.isArray(res?.data)) throw new Error('无法确认设备媒体权限')
    res.data.forEach(id => policy.add(id))
  }
  return policy
}
