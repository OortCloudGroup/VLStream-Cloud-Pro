import { getInspection } from '../src/utils/bim3d/inspections/catalog.mjs'
import { createThumbnailRenderer } from '../src/utils/bim3d/thumbnailRenderer.js'

const { modes, token, ids } = document.querySelector('main').dataset
const templates = ids.split(',')
const button = document.querySelector('button'), status = document.querySelector('output')
const preview = document.querySelector('img')

async function closeUp(id) {
  const image = new Image()
  image.src = import.meta.env.BASE_URL + 'bim-assets/' + getInspection(id).image
  await image.decode()
  const canvas = document.createElement('canvas')
  canvas.width = Math.min(image.naturalWidth, 1280)
  canvas.height = Math.round(image.naturalHeight * canvas.width / image.naturalWidth)
  const context = canvas.getContext('2d')
  context.imageSmoothingQuality = 'high'
  context.drawImage(image, 0, 0, canvas.width, canvas.height)
  return canvas.toDataURL('image/webp', 0.82)
}

// One small, three-frame strip per card, in a fixed order. Browsing the
// gallery never has to run 152 extra scenes or download the full-size images.
async function galleryStrip(id) {
  const canvas = document.createElement('canvas')
  canvas.width = 480
  canvas.height = 288 * 3
  const ctx = canvas.getContext('2d')
  ctx.imageSmoothingQuality = 'high'
  for (const [row, theme] of ['day', 'night', 'detail'].entries()) {
    const frame = new Image()
    frame.src = '/frames/' + theme + '/' + id + '.webp'
    await frame.decode()
    const w = frame.naturalHeight * 5 / 3
    ctx.drawImage(frame, (frame.naturalWidth - w) / 2, 0, w, frame.naturalHeight, 0, row * 288, 480, 288)
  }
  return canvas.toDataURL('image/webp', 0.8)
}

button.onclick = async () => {
  button.disabled = true
  const renderer = createThumbnailRenderer({ scale: 2.5, scheduleNext: queueMicrotask })
  let count = 0, key = ''
  try {
    const themes = modes.split(',')
    for (const theme of themes) for (const id of templates) {
      key = theme + '/' + id + '.webp'
      const image = theme === 'gallery' ? await galleryStrip(id)
        : theme === 'detail' ? await closeUp(id) : await renderer.renderTemplateThumbnail(id, { theme })
      if (!image?.startsWith('data:image/webp')) throw Error('Expected WebP output')
      preview.src = image
      const body = await (await fetch(image)).blob()
      const result = await fetch('/' + key, { method: 'POST', headers: { 'x-export-token': token }, body })
      if (!result.ok) throw Error('HTTP ' + result.status)
      status.textContent = ++count + ' / ' + themes.length * templates.length + ' · ' + key
    }
    status.textContent = '已导出 ' + count + ' 张'
  } catch (error) {
    status.textContent = key + ' · ' + error.message
    button.disabled = false
  } finally {
    renderer.dispose()
  }
}
