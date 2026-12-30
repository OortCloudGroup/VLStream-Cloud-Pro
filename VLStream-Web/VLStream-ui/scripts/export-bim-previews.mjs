// From VLStream-ui run "node scripts/export-bim-previews.mjs", then open the
// printed loopback URL and press Start. The three full frames stay in codex,
// the gallery strips are Pro assets. The website has its own validated import.
import { createHash, randomUUID } from 'node:crypto'
import { createServer } from 'node:http'
import { mkdir, readFile, writeFile } from 'node:fs/promises'
import { extname, join, resolve } from 'node:path'
import { build } from 'vite'
import { BIM_TEMPLATES } from '../src/utils/bimTemplateCatalog.mjs'
import { getInspection } from '../src/utils/bim3d/inspections/catalog.mjs'
import { proEnglish } from '../src/i18n/proEnglish.js'

const args = process.argv.slice(2).filter(arg => !arg.startsWith('--ids='))
const ids = process.argv.slice(2).find(arg => arg.startsWith('--ids='))?.slice(6).split(',')
const templates = ids ? BIM_TEMPLATES.filter(t => ids.includes(t.id)) : BIM_TEMPLATES
if (ids && ids.length !== templates.length) throw Error('Specify distinct BIM template IDs separated by commas')
const variants = ['day', 'night', 'detail', 'gallery']
const modes = args.length ? variants.filter(mode => args.includes(mode)) : variants
if (args.length && args.length !== modes.length) throw Error('Expected distinct day, night, detail or gallery passes')
const output = resolve('../../codex/bim-previews')
const gallery = resolve('public/bim-assets/gallery')
const destination = key => key.startsWith('gallery/') ? join(gallery, key.slice(8)) : join(output, key)
const frames = new Set(templates.flatMap(t => variants.slice(0, 3).map(v => v + '/' + t.id + '.webp')))
const targets = new Set()
for (const mode of modes) {
  await mkdir(mode === 'gallery' ? gallery : join(output, mode), { recursive: true })
  for (const template of templates) targets.add(mode + '/' + template.id + '.webp')
}
const bundle = await build({
  configFile: false, publicDir: false, base: '/bus/vls-ui/', logLevel: 'error',
  build: { write: false, minify: false, lib: { entry: 'scripts/bim-preview-client.js', formats: ['es'] } },
})
const code = [bundle].flat()[0].output.find(file => file.isEntry).code
const token = randomUUID()
const base = '/bus/vls-ui/bim-assets/'
const types = { '.webp': 'image/webp', '.jpg': 'image/jpeg', '.hdr': 'application/octet-stream' }
const completed = new Set()
// Only publish an index for a complete set. The site validates the key and
// content digest before copying, and gives a changed set a new browser URL.
async function indexPreviews() {
  const index = {}
  for (const { id } of BIM_TEMPLATES) {
    const { work } = getInspection(id)
    if (!work || !proEnglish[work]) throw Error('Missing activity label: ' + id)
    const version = createHash('sha256')
    for (const mode of ['day', 'night', 'detail']) {
      let file
      try { file = await readFile(join(output, mode, id + '.webp')) }
      catch (error) {
        if (error.code !== 'ENOENT') throw error
        console.log('Partial export. Complete all three passes to generate the website index.')
        return
      }
      version.update(file)
    }
    index[id] = { work, workEn: proEnglish[work], revision: version.digest('hex').slice(0, 16) }
  }
  await writeFile(join(output, 'previews.json'), JSON.stringify(index, null, 2) + '\n')
}
const server = createServer(async (req, res) => {
  const send = (status, body, type = 'text/plain') => {
    res.writeHead(status, { 'Content-Type': type + (type.startsWith('text/') ? '; charset=utf-8' : '') })
    res.end(body)
  }
  try {
    if ('http://' + req.headers.host !== origin) return send(403, '')
    const url = req.url
    if (req.method === 'GET') {
      if (url === '/') return send(200, `<!doctype html><meta charset="utf-8"><title>BIM 模板静态图</title>
        <main data-token="${token}" data-modes="${modes.join(',')}" data-ids="${templates.map(t => t.id).join(',')}"><h2>导出 BIM 模板图</h2>
        <button>开始导出</button> <output>等待开始</output><p><img width="600"></p></main>
        <script type="module" src="/export.js"></script>`, 'text/html')
      if (url === '/export.js') return send(200, code, 'text/javascript')
      const frame = url.slice('/frames/'.length)
      if (url.startsWith('/frames/') && frames.has(frame)) return send(200, await readFile(join(output, frame)), 'image/webp')
      const name = url.slice(base.length)
      if (url.startsWith(base) && /^[\w/-]+\.(webp|jpg|hdr)$/.test(name)) {
        return send(200, await readFile(join('public/bim-assets', name)), types[extname(name)])
      }
    }
    const key = url.slice(1)
    if (req.method !== 'POST' || req.headers.origin !== origin || req.headers['x-export-token'] !== token ||
      !targets.has(key) || req.headers['content-type'] !== 'image/webp') return send(403, '')
    const chunks = []
    let length = 0
    for await (const chunk of req) {
      length += chunk.length
      if (length > 2000000) return send(413, '')
      chunks.push(chunk)
    }
    const data = Buffer.concat(chunks)
    if (data.length < 2048 || data.toString('ascii', 0, 4) !== 'RIFF' || data.toString('ascii', 8, 12) !== 'WEBP') return send(422, '')
    await writeFile(destination(key), data)
    completed.add(key)
    if (completed.size === targets.size) {
      await indexPreviews()
      console.log('Exported', completed.size, 'WebP files', modes.includes('gallery') ? 'including Pro gallery strips' : 'to ' + output)
      server.close()
    }
    send(200, 'OK')
  } catch (error) {
    console.error(req.url, error.message)
    send(error.code === 'ENOENT' ? 404 : 500, 'Export failed')
  }
})
let origin
server.listen(0, '127.0.0.1', () => {
  origin = 'http://127.0.0.1:' + server.address().port
  console.log('Open', origin, 'to export', targets.size, 'images.')
})
