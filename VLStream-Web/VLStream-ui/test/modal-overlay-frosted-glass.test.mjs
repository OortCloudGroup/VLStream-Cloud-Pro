import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

test('global modal overlays use frosted-glass backdrop with low-performance and @supports fallbacks', () => {
  const polish = readFileSync(new URL('../src/assets/style/polish.scss', import.meta.url), 'utf8')
  const common = readFileSync(new URL('../src/assets/style/common.scss', import.meta.url), 'utf8')

  // Design tokens in polish.scss
  assert.match(polish, /--vls-modal-overlay-bg:\s*rgba\(15,\s*23,\s*42,\s*0\.24\)/)
  assert.match(polish, /--vls-modal-overlay-bg-fallback:\s*rgba\(15,\s*23,\s*42,\s*0\.36\)/)
  assert.match(polish, /--vls-modal-backdrop-filter:\s*blur\([^)]+\)/)
  assert.match(polish, /--el-overlay-color-lighter:\s*var\(--vls-modal-overlay-bg\)\s*!important/)

  // Frosted glass on .el-overlay (dialog, drawer, message box)
  assert.match(
    polish,
    /\.el-overlay\s*\{[\s\S]*?background-color:\s*var\(--vls-modal-overlay-bg\);[\s\S]*?-webkit-backdrop-filter:\s*var\(--vls-modal-backdrop-filter\);[\s\S]*?backdrop-filter:\s*var\(--vls-modal-backdrop-filter\);[\s\S]*?\}/,
  )

  // Frosted glass on .el-image-viewer__mask with opacity: 1 to avoid attenuating the blur
  assert.match(
    polish,
    /\.el-image-viewer__mask\s*\{[\s\S]*?opacity:\s*1;[\s\S]*?background-color:\s*var\(--vls-image-viewer-mask-bg\);[\s\S]*?-webkit-backdrop-filter:\s*var\(--vls-modal-backdrop-filter\);[\s\S]*?backdrop-filter:\s*var\(--vls-modal-backdrop-filter\);[\s\S]*?\}/,
  )

  // Low-performance fallback disables blur and raises overlay opacity
  assert.match(
    polish,
    /html\.vls-low-performance\s+\.el-overlay,\s*html\.vls-low-performance\s+\.el-image-viewer__mask\s*\{[\s\S]*?-webkit-backdrop-filter:\s*none;[\s\S]*?backdrop-filter:\s*none;[\s\S]*?\}/,
  )
  assert.match(
    polish,
    /html\.vls-low-performance\s+\.el-overlay\s*\{[\s\S]*?background-color:\s*var\(--vls-modal-overlay-bg-fallback\);[\s\S]*?\}/,
  )
  assert.match(
    polish,
    /html\.vls-low-performance\s+\.el-image-viewer__mask\s*\{[\s\S]*?background-color:\s*var\(--vls-image-viewer-mask-bg-fallback\);[\s\S]*?\}/,
  )

  // @supports not fallback for browsers without backdrop-filter
  assert.match(
    polish,
    /@supports\s+not\s+\(\(backdrop-filter:\s*blur\(1px\)\)\s+or\s+\(-webkit-backdrop-filter:\s*blur\(1px\)\)\)\s*\{[\s\S]*?\.el-overlay\s*\{[\s\S]*?background-color:\s*var\(--vls-modal-overlay-bg-fallback\);[\s\S]*?\}[\s\S]*?\.el-image-viewer__mask\s*\{[\s\S]*?background-color:\s*var\(--vls-image-viewer-mask-bg-fallback\);[\s\S]*?\}[\s\S]*?\}/,
  )

  // .el-loading-mask keeps backdrop-filter: none
  assert.match(
    polish,
    /\.el-loading-mask\s*\{[\s\S]*?backdrop-filter:\s*none;[\s\S]*?-webkit-backdrop-filter:\s*none;[\s\S]*?\}/,
  )

  // Floating non-modal video overlays must not be targeted globally
  assert.doesNotMatch(polish, /\.video-dialog-overlay|\.layout-dialog-overlay|\.extended-layout-overlay/)

  // common.scss aligned with soft cool-grey token instead of stale 0.35
  assert.match(common, /--el-overlay-color-lighter:\s*rgba\(15,\s*23,\s*42,\s*0\.24\)\s*!important/)
  assert.doesNotMatch(common, /rgba\(15,\s*23,\s*42,\s*0\.35\)/)
})
