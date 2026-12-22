export const CANONICAL_MODEL_ICONS = [
  { key: 'icon:camera', label: '摄像机', iconName: 'video-camera', bg: '#eff6ff', color: '#2563eb' },
  { key: 'icon:ptz', label: '球机 / 云台', iconName: 'aim', bg: '#eef2ff', color: '#4f46e5' },
  { key: 'icon:sensor', label: '传感器', iconName: 'odometer', bg: '#ecfdf5', color: '#059669' },
  { key: 'icon:gateway', label: '边缘网关', iconName: 'connection', bg: '#f0f9ff', color: '#0284c7' },
  { key: 'icon:switch', label: '智能开关', iconName: 'switch-button', bg: '#fffbeb', color: '#d97706' },
  { key: 'icon:cpu', label: '算力 / 控制', iconName: 'cpu', bg: '#f5f3ff', color: '#7c3aed' },
  { key: 'icon:monitor', label: '大屏 / 录像机', iconName: 'monitor', bg: '#f8fafc', color: '#334155' },
  { key: 'icon:grid', label: '通用设备', iconName: 'grid', bg: '#f1f5f9', color: '#475569' }
]

const ICON_BY_KEY = new Map(CANONICAL_MODEL_ICONS.map(item => [item.key, item]))

const LEGACY_KEY_ALIASES = {
  'video-camera': 'icon:camera',
  camera: 'icon:camera',
  ipc: 'icon:camera',
  aim: 'icon:ptz',
  ptz: 'icon:ptz',
  odometer: 'icon:sensor',
  sensor: 'icon:sensor',
  connection: 'icon:gateway',
  gateway: 'icon:gateway',
  'switch-button': 'icon:switch',
  switch: 'icon:switch',
  cpu: 'icon:cpu',
  monitor: 'icon:monitor',
  grid: 'icon:grid'
}

export function normalizeModelIconKey(raw) {
  const val = String(raw || '').trim()
  if (!val) return 'icon:grid'
  if (ICON_BY_KEY.has(val)) return val
  const lower = val.toLowerCase()
  if (LEGACY_KEY_ALIASES[lower]) return LEGACY_KEY_ALIASES[lower]
  return ''
}

export function isImageMediaUrl(raw) {
  const val = String(raw || '').trim()
  if (!val) return false
  if (/^(https?:\/\/|\/vls\/iot\/products\/media\/view|data:image\/)/i.test(val)) return true
  if (/^iot-media:(oss|local):/i.test(val)) return true
  return false
}

export function resolveModelMediaUrl(raw, baseApi = '') {
  const val = String(raw || '').trim()
  if (!val) return ''
  if (/^https?:\/\//i.test(val) || /^data:image\//i.test(val)) return val
  if (val.startsWith('/vls/iot/products/media/view')) {
    const prefix = String(baseApi || '').replace(/\/+$/, '')
    return `${prefix}${val}`
  }
  return val
}

export function resolveModelIconMeta(raw, fallbackCategory = '') {
  const key = normalizeModelIconKey(raw)
  if (key && ICON_BY_KEY.has(key)) {
    return ICON_BY_KEY.get(key)
  }
  const hint = String(fallbackCategory || '').toLowerCase()
  if (hint.includes('camera') || hint.includes('video') || hint.includes('摄像')) return ICON_BY_KEY.get('icon:camera')
  if (hint.includes('gateway') || hint.includes('网关')) return ICON_BY_KEY.get('icon:gateway')
  if (hint.includes('sensor') || hint.includes('传感') || hint.includes('温湿')) return ICON_BY_KEY.get('icon:sensor')
  if (hint.includes('switch') || hint.includes('开关') || hint.includes('灯')) return ICON_BY_KEY.get('icon:switch')
  return ICON_BY_KEY.get('icon:cpu')
}
