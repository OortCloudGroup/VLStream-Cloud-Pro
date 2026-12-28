import request from '@/utils/request'

export const getNextModelVersion = (algorithmId) => request({
  url: '/vlsFineTune/next-version',
  method: 'get',
  params: algorithmId ? { algorithmId } : {}
})

export const listFineTuneSessions = () => request({
  url: '/vlsFineTune/sessions',
  method: 'get'
})

export const createFineTuneSession = (data) => request({
  url: '/vlsFineTune/sessions',
  method: 'post',
  data
})

export const getFineTuneSession = (id) => request({
  url: `/vlsFineTune/sessions/${id}`,
  method: 'get'
})

export const removeFineTuneSample = (sessionId, imageId) => request({
  url: `/vlsFineTune/sessions/${sessionId}/samples/${imageId}`,
  method: 'delete'
})

export const startFineTuneSession = (id, data = {}) => request({
  url: `/vlsFineTune/sessions/${id}/start`,
  method: 'post',
  data
})

export const getModelDispatchSummary = (modelId) => request({
  url: `/vlsModelDispatch/model/${modelId}/summary`,
  method: 'get'
})

export const getLocalAutoLabelCapabilities = () => request({
  url: '/vlsData/smart-annotation/local-capabilities',
  method: 'get',
  silentError: true
})

export const quickFreezeSmartAnnotation = (id, params = {}) => request({
  url: `/vlsData/smart-annotation/${id}/quick-freeze`,
  method: 'post',
  params
})
