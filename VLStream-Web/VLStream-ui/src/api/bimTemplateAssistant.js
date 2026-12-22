import request from '@/utils/request'
import { streamSceneUpdates } from './videoSquareScenes'

const base = '/vls/iot/bim-templates/assistant'
const path = templateId => `${base}/${encodeURIComponent(templateId)}`

export function getBimTemplateAssistantModels(options) {
  return request({ ...options, url: `${base}/models`, method: 'get', silentError: true })
}

export function getBimTemplateAssistantScene(templateId, options) {
  return request({ ...options, url: path(templateId), method: 'get', silentError: true })
}

export function generateBimTemplateAdjustment(templateId, data, options, onPreview) {
  return streamSceneUpdates(path(templateId), data, options, onPreview)
}

export function undoBimTemplateAdjustment(templateId, data, options) {
  return request({ ...options, url: `${path(templateId)}/undo`, method: 'post', data, silentError: true })
}

export function resetBimTemplateAdjustment(templateId, data, options) {
  return request({ ...options, url: `${path(templateId)}/reset`, method: 'post', data, silentError: true })
}
