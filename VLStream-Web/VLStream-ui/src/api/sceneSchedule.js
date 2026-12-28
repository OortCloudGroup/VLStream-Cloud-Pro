import request from '@/utils/request'

export const listScheduleRules = (params = {}) => request({
  url: '/vlsSceneSchedule/rules',
  method: 'get',
  params
})

export const createScheduleRule = (data) => request({
  url: '/vlsSceneSchedule/rules',
  method: 'post',
  data
})

export const updateScheduleRule = (id, data) => request({
  url: `/vlsSceneSchedule/rules/${id}`,
  method: 'put',
  data
})

export const toggleScheduleRule = (id, enabled) => request({
  url: `/vlsSceneSchedule/rules/${id}/enabled`,
  method: 'put',
  params: { enabled }
})

export const deleteScheduleRule = (id) => request({
  url: `/vlsSceneSchedule/rules/${id}`,
  method: 'delete'
})

export const checkScheduleConflicts = (rules) => request({
  url: '/vlsSceneSchedule/rules/check-conflict',
  method: 'post',
  data: rules || []
})

export const listScheduleCameras = () => request({
  url: '/vlsSceneSchedule/cameras',
  method: 'get'
})

export const applyCameraScheduleNow = (cameraKey) => request({
  url: `/vlsSceneSchedule/cameras/${encodeURIComponent(cameraKey)}/apply-now`,
  method: 'post'
})

export const applyScheduleTemplate = (data) => request({
  url: '/vlsSceneSchedule/templates/apply',
  method: 'post',
  data
})

export const getActiveScheduleMap = (config = {}) => request({
  url: '/vlsSceneSchedule/active-map',
  method: 'get',
  silentError: true,
  ...config
})
