import * as THREE from 'three'
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js'
import { DRACOLoader } from 'three/addons/loaders/DRACOLoader.js'

export const MAX_GLB_BYTES = 80 * 1024 * 1024
const memory = new Map()
const externalResource = () => new Error('离线导入不支持外部资源，请将贴图和缓冲区嵌入 GLB 或 glTF 文件')

function inspect(buffer, fileName) {
  if (!(buffer instanceof ArrayBuffer)) throw new Error('模型数据必须是 ArrayBuffer')
  if (buffer.byteLength > MAX_GLB_BYTES) throw new Error('模型文件不能超过 80 MB')
  if (fileName && !/\.(gltf|glb)$/i.test(fileName)) throw new Error('请选择 .glb 或 .gltf 模型')
  const view = new DataView(buffer), binary = buffer.byteLength >= 4 && view.getUint32(0, true) === 0x46546c67
  let bytes = new Uint8Array(buffer)
  if (binary) {
    if (view.byteLength < 20 || view.getUint32(4, true) !== 2 || view.getUint32(8, true) !== view.byteLength ||
        view.getUint32(16, true) !== 0x4e4f534a || view.getUint32(12, true) > view.byteLength - 20) throw new Error('GLB 文件头或 JSON 块不完整')
    bytes = new Uint8Array(buffer, 20, view.getUint32(12, true))
  } else if (/\.glb$/i.test(fileName)) throw new Error('无效的 GLB 文件头：缺少 glTF 魔数')
  let json
  try { json = JSON.parse(new TextDecoder().decode(bytes)) } catch { throw new Error('模型无效：缺少 GLB 魔数或有效的 glTF JSON') }
  if (json?.asset?.version !== '2.0') throw new Error('仅支持 glTF 2.0 模型')
  for (const resource of [...(json.buffers || []), ...(json.images || [])]) {
    if (resource.uri !== undefined && !/^data:/i.test(resource.uri)) throw externalResource()
  }
  return json
}

export async function parseGlbBuffer(arrayBuffer, { fileName, decoderPath = import.meta.env?.VITE_BIM_DRACO_PATH } = {}) {
  const json = inspect(arrayBuffer, fileName)
  const manager = new THREE.LoadingManager().setURLModifier(url => {
    if (/^(data|blob):/i.test(url)) return url
    throw externalResource()
  })
  const loader = new GLTFLoader(manager)
  let draco
  try {
    if ([...(json.extensionsUsed || []), ...(json.extensionsRequired || [])].includes('KHR_draco_mesh_compression')) {
      if (!decoderPath || !globalThis.location) throw new Error('此模型使用 Draco 压缩，请先配置本地解码器目录 VITE_BIM_DRACO_PATH')
      const base = new URL(decoderPath, location.href)
      if (base.origin !== location.origin || !/^https?:$/.test(base.protocol)) throw new Error('Draco 解码器必须来自本站本地目录')
      draco = new DRACOLoader().setDecoderPath(base.href.replace(/\/?$/, '/'))
      loader.setDRACOLoader(draco)
    }
    return await new Promise((resolve, reject) => loader.parse(arrayBuffer, '', resolve, reject))
  } finally { draco?.dispose() }
}

export function normalizeImportedModel(object, options = {}) {
  const group = new THREE.Group(), resources = new Set(), images = new Set()
  let meshCount = 0, released = false
  function dispose() {
    if (released) return
    released = true; group.removeFromParent()
    for (const item of resources) item.dispose()
    for (const image of images) image.close?.()
    resources.clear(); images.clear(); group.clear()
  }
  for (const scene of new Set([object, ...(options.scenes || [])])) scene.traverse(node => {
    if (node.geometry) resources.add(node.geometry)
    if (node.skeleton) resources.add(node.skeleton)
    if (node.isInstancedMesh || node.isLight && node.dispose) resources.add(node)
    for (const mat of [].concat(node.material || [])) {
      resources.add(mat)
      for (const value of Object.values(mat)) if (value?.isTexture) {
        resources.add(value); if (value.image) images.add(value.image)
      }
      if (mat.isMeshStandardMaterial && mat.envMapIntensity === 1) mat.envMapIntensity = 1.15
    }
  })
  group.add(object)
  object.traverse(node => {
    if (!node.isMesh) return
    meshCount++; node.castShadow = node.receiveShadow = true
    node.userData.pickable = node.userData.customGlb = true
  })
  const bounds = new THREE.Box3().setFromObject(group), size = bounds.getSize(new THREE.Vector3())
  const scale = 1 / Math.max(size.x / 280, size.y / 140, size.z / 180)
  if (!meshCount || !Number.isFinite(scale) || scale <= 0) { dispose(); throw new Error('模型没有可显示的有效网格') }
  group.scale.setScalar(scale)
  bounds.setFromObject(group)
  const center = bounds.getCenter(new THREE.Vector3())
  group.position.set(-center.x, -bounds.min.y, -center.z)
  bounds.setFromObject(group)
  return { group, bounds, meshCount, dispose }
}

async function transaction(mode, operation) {
  const db = await new Promise((resolve, reject) => {
    const open = indexedDB.open('vls_bim_custom_glb_v1', 1)
    open.onupgradeneeded = () => open.result.createObjectStore('models', { keyPath: 'templateId' })
    open.onsuccess = () => resolve(open.result)
    open.onerror = () => reject(open.error)
  })
  try {
    return await new Promise((resolve, reject) => {
      const tx = db.transaction('models', mode), request = operation(tx.objectStore('models'))
      tx.oncomplete = () => resolve(request.result)
      tx.onabort = () => reject(tx.error || new Error('模型存储事务中止'))
    })
  } finally { db.close() }
}

export async function saveCustomGlb(templateId, fileName, buffer) {
  inspect(buffer, fileName)
  const record = { templateId, fileName, buffer, updatedAt: Date.now() }
  if (!globalThis.indexedDB) memory.set(templateId, structuredClone(record))
  else await transaction('readwrite', store => store.put(record))
}
export async function loadStoredGlb(templateId) {
  return (!globalThis.indexedDB ? structuredClone(memory.get(templateId)) : await transaction('readonly', store => store.get(templateId))) ?? null
}
export async function deleteStoredGlb(templateId) {
  if (!globalThis.indexedDB) memory.delete(templateId)
  else await transaction('readwrite', store => store.delete(templateId))
}
