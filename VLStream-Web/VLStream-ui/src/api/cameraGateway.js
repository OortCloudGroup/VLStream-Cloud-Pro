import request from '@/utils/request'

export const getGatewayStatus = () => request({
  url: '/vlsCameraGateway/status',
  method: 'get'
})

export const restartGatewayAdapter = (name) => request({
  url: `/vlsCameraGateway/adapters/${encodeURIComponent(name)}/restart`,
  method: 'post'
})

export const getGatewayCatalog = ({ signal, silentError = true } = {}) => request({
  url: '/vlsCameraGateway/catalog',
  method: 'get',
  signal,
  silentError
})

export const listGatewayDevices = (params = {}) => request({
  url: '/vlsCameraGateway/devices',
  method: 'get',
  params
})

export const getGatewayDevice = (id) => request({
  url: `/vlsCameraGateway/devices/${id}`,
  method: 'get'
})

export const createGatewayDevice = (data) => request({
  url: '/vlsCameraGateway/devices',
  method: 'post',
  data
})

export const updateGatewayDevice = (id, data) => request({
  url: `/vlsCameraGateway/devices/${id}`,
  method: 'put',
  data
})

export const updateGatewayLocation = (id, data) => request({
  url: `/vlsCameraGateway/devices/${id}/location`,
  method: 'put',
  data
})

export const deleteGatewayDevice = (id) => request({
  url: `/vlsCameraGateway/devices/${id}`,
  method: 'delete'
})

export const openGatewayLive = (id, config = {}) => request({
  url: `/vlsCameraGateway/devices/${id}/live`,
  method: 'post',
  ...config
})

export const stopGatewayLive = (id) => request({
  url: `/vlsCameraGateway/devices/${id}/stop`,
  method: 'post',
  silentError: true
})

export const controlGatewayPtz = (id, payload) => request({
  url: `/vlsCameraGateway/devices/${id}/ptz`,
  method: 'post',
  data: payload
})

export const captureGatewaySnapshot = (id, channel) => request({
  url: `/vlsCameraGateway/devices/${id}/snapshot`,
  method: 'post',
  data: channel ? { channel } : {},
  responseType: 'blob'
})
