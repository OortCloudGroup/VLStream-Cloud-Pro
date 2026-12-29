import fs from 'node:fs'
import path from 'node:path'

const root = path.resolve(process.cwd(), 'src')
const targetExts = new Set(['.vue'])
const findings = []

function walk(dir) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name)
    if (entry.isDirectory()) {
      if (['node_modules', 'dist', 'VForm'].includes(entry.name)) continue
      walk(full)
    } else if (targetExts.has(path.extname(entry.name))) {
      scanFile(full)
    }
  }
}

const FOCUS_FILES = [
  'src/components/VideoLayoutControls.vue',
  'src/views/VideoAggregation/components/VideoSquarePlaybackControls.vue',
  'src/views/VideoAggregation/components/VideoSquareInlinePlayback.vue',
  'src/views/VideoAggregation/components/VideoSquareDevicePlayer.vue',
  'src/components/GatewayDeviceManager.vue',
  'src/components/DeviceEditDialog.vue',
  'src/views/Workspace.vue',
  'src/views/AlgorithmTraining/AlgorithmTraining.vue',
  'src/views/AlgorithmTraining/AlgorithmModel.vue',
  'src/views/AlgorithmTraining/ModelFineTuneWorkspace.vue',
  'src/views/AlgorithmWarehouse/AlgorithmTrainingPlatform.vue',
  'src/views/DecisionAI/cloudAi/SceneWorkspace.vue',
  'src/views/DecisionAI/cloudAi/CameraScheduleTimeline.vue'
]

function scanFile(file) {
  const rel = path.relative(process.cwd(), file).replace(/\\/g, '/')
  if (!FOCUS_FILES.includes(rel)) return
  const content = fs.readFileSync(file, 'utf8')
  const lines = content.split(/\r?\n/)

  lines.forEach((line, i) => {
    const ln = i + 1
    if (/功能开发中|敬请期待|该功能正在开发/.test(line)) {
      findings.push({ type: 'PLACEHOLDER', file: rel, line: ln, text: line.trim().slice(0, 120) })
    }
    if (/<(?:el-button|button)\b[^>]*\bdisabled\b(?!=|:)/.test(line) && !/disabled="|\:disabled=/.test(line)) {
      findings.push({ type: 'STATIC_DISABLED', file: rel, line: ln, text: line.trim().slice(0, 120) })
    }
    if (/<el-button\b(?![^>]*@(?:click|mousedown|mouseup|pointerdown|pointerup))(?![^>]*native-type)(?![^>]*tag="a")[^>]*>[^<]+<\/el-button>/.test(line)) {
      const ctx = lines.slice(Math.max(0, i - 4), i + 1).join(' ')
      if (!/el-dropdown|el-popover|el-upload|slot/.test(ctx)) {
        findings.push({ type: 'DEAD_EL_BUTTON', file: rel, line: ln, text: line.trim().slice(0, 120) })
      }
    }
  })
}

walk(root)

if (findings.length) {
  console.error(`Audit found ${findings.length} potential issues:`)
  for (const f of findings) {
    console.error(`[${f.type}] ${f.file}:${f.line} -> ${f.text}`)
  }
  process.exit(1)
}
console.log(`Button audit passed: ${FOCUS_FILES.length} key files scanned, 0 dead buttons, 0 placeholder texts.`)
