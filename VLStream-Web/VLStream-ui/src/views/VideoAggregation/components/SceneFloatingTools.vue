<template>
  <Teleport v-if="active" :to="toolbarTarget || 'body'" :disabled="!toolbarTarget">
    <span v-if="isInline" class="scene-tools-divider" aria-hidden="true" />
    <div
      ref="dockRef"
      class="scene-tools-dock"
      :class="['tone-' + tone, { 'is-open': modelValue, 'is-inline': isInline }]"
      @pointerdown.stop
      @mousedown.stop
      @wheel.stop
    >
      <button
        ref="triggerRef"
        type="button"
        class="scene-tools-trigger"
        :class="{ 'is-open': modelValue }"
        :aria-expanded="modelValue"
        :aria-controls="panelId"
        :aria-label="$tp(modelValue ? '收起工具栏' : '展开工具栏')"
        :title="$tp(modelValue ? '收起工具栏' : '展开工具栏')"
        @click="toggle"
      >
        <el-icon v-if="modelValue" :size="isInline ? 16 : 18" aria-hidden="true"><Close /></el-icon>
        <svg
          v-else
          width="18"
          height="18"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          stroke-width="1.9"
          stroke-linecap="round"
          stroke-linejoin="round"
          aria-hidden="true"
        >
          <line x1="4" y1="6" x2="20" y2="6" />
          <circle cx="9" cy="6" r="2" fill="currentColor" />
          <line x1="4" y1="12" x2="20" y2="12" />
          <circle cx="15" cy="12" r="2" fill="currentColor" />
          <line x1="4" y1="18" x2="20" y2="18" />
          <circle cx="10" cy="18" r="2" fill="currentColor" />
        </svg>
        <span
          v-if="hasIndicator && !modelValue"
          class="trigger-indicator"
          :class="'is-' + indicatorTone"
          aria-hidden="true"
        />
      </button>

      <Transition name="scene-tools-pop">
        <section
          v-if="modelValue"
          ref="panelRef"
          :id="panelId"
          class="scene-tools-panel"
          :style="panelShiftStyle"
          role="region"
          :aria-label="title"
        >
          <header class="scene-tools-head">
            <span class="scene-tools-title">{{ title }}</span>
            <div class="scene-tools-head-actions">
              <slot name="header-actions" />
              <button
                type="button"
                class="scene-tools-close"
                :aria-label="$tp('收起工具栏')"
                :title="$tp('收起工具栏')"
                @click="close(true)"
              >
                <el-icon :size="14" aria-hidden="true"><Close /></el-icon>
              </button>
            </div>
          </header>
          <div class="scene-tools-body">
            <slot />
          </div>
        </section>
      </Transition>
    </div>
  </Teleport>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, useId, watch } from 'vue'
import { Close } from '@element-plus/icons-vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  title: { type: String, required: true },
  tone: { type: String, default: 'light' },
  active: { type: Boolean, default: true },
  hasIndicator: { type: Boolean, default: false },
  indicatorTone: { type: String, default: 'accent' },
  toolbarSlotId: { type: String, default: 'square-scene-tools-slot' },
})

const emit = defineEmits(['update:modelValue'])

const panelId = 'scene-tools-' + useId()
const dockRef = ref(null)
const triggerRef = ref(null)
const panelRef = ref(null)
const toolbarTarget = ref(null)
const panelShiftX = ref(0)

const isInline = computed(() => Boolean(toolbarTarget.value))
const panelShiftStyle = computed(() =>
  panelShiftX.value ? { '--panel-shift-x': `${panelShiftX.value}px` } : undefined
)

let listening = false

function syncToolbarTarget() {
  toolbarTarget.value =
    typeof document !== 'undefined' && typeof document.getElementById === 'function'
      ? document.getElementById(props.toolbarSlotId)
      : null
}

async function updatePanelBounds() {
  if (!props.modelValue || !isInline.value || typeof window === 'undefined') {
    panelShiftX.value = 0
    return
  }
  panelShiftX.value = 0
  await nextTick()
  const rect = panelRef.value?.getBoundingClientRect?.()
  if (!rect) return
  const width = panelRef.value?.offsetWidth || rect.width
  const leftEdge = width ? rect.right - width : rect.left
  if (leftEdge < 12) panelShiftX.value = Math.round(12 - leftEdge)
  else if (rect.right > window.innerWidth - 12) panelShiftX.value = Math.round(window.innerWidth - 12 - rect.right)
}

function toggle() {
  emit('update:modelValue', !props.modelValue)
}

function close(restoreFocus = false) {
  if (!props.modelValue) return
  emit('update:modelValue', false)
  if (restoreFocus) triggerRef.value?.focus({ preventScroll: true })
}

function hasVisibleModalOverlay() {
  if (typeof document === 'undefined') return false
  const overlays = document.querySelectorAll('.el-overlay-dialog, .el-message-box__wrapper')
  for (const el of overlays) {
    const overlay = el.closest('.el-overlay') || el
    if (getComputedStyle(overlay).display !== 'none' && getComputedStyle(el).display !== 'none') {
      return true
    }
  }
  return false
}

function onPointerDown(event) {
  if (!props.modelValue) return
  const target = event.target
  if (dockRef.value?.contains(target)) return
  if (target?.closest?.('.el-overlay, .el-popper, .el-dialog, .el-message-box')) return
  emit('update:modelValue', false)
}

function onKeyDown(event) {
  if (!props.modelValue || event.key !== 'Escape' || event.isComposing) return
  if (hasVisibleModalOverlay()) return
  event.preventDefault()
  close(true)
}

function onResize() {
  void updatePanelBounds()
}

function attachListeners() {
  if (listening || typeof window === 'undefined') return
  window.addEventListener('pointerdown', onPointerDown)
  window.addEventListener('keydown', onKeyDown)
  window.addEventListener('resize', onResize, { passive: true })
  listening = true
}

function detachListeners() {
  if (!listening || typeof window === 'undefined') return
  window.removeEventListener('pointerdown', onPointerDown)
  window.removeEventListener('keydown', onKeyDown)
  window.removeEventListener('resize', onResize)
  listening = false
}

onMounted(() => {
  syncToolbarTarget()
  if (!toolbarTarget.value) nextTick(syncToolbarTarget)
})

watch(() => props.toolbarSlotId, () => {
  syncToolbarTarget()
  void updatePanelBounds()
})

watch(() => props.modelValue, open => {
  if (open) {
    attachListeners()
    void updatePanelBounds()
  } else {
    detachListeners()
    panelShiftX.value = 0
  }
}, { immediate: true })

watch(() => props.active, isActive => {
  if (isActive) {
    syncToolbarTarget()
    if (!toolbarTarget.value) nextTick(syncToolbarTarget)
    return
  }
  detachListeners()
  if (props.modelValue) emit('update:modelValue', false)
})

onBeforeUnmount(detachListeners)
</script>

<style scoped>
.scene-tools-divider {
  flex: 0 0 auto;
  width: 1px;
  height: 21.5px;
  background: rgba(0, 0, 0, 0.2);
}

:global(.map-area.dark-mode) .scene-tools-divider {
  background: rgba(255, 255, 255, 0.22);
}

.scene-tools-dock {
  position: absolute;
  top: var(--toolbar-inset, 82px);
  right: 20px;
  z-index: 12;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  pointer-events: none;
}

.scene-tools-dock.is-inline {
  position: relative;
  top: auto;
  right: auto;
  z-index: auto;
  display: inline-flex;
  flex-direction: row;
  align-items: center;
  pointer-events: auto;
}

.scene-tools-trigger,
.scene-tools-panel {
  pointer-events: auto;
}

.scene-tools-trigger {
  position: relative;
  width: 40px;
  height: 40px;
  padding: 0;
  border-radius: 12px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  -webkit-backdrop-filter: blur(14px) saturate(150%);
  backdrop-filter: blur(14px) saturate(150%);
  transition:
    background .18s ease,
    border-color .18s ease,
    color .18s ease,
    transform .18s ease,
    box-shadow .18s ease;
}

.tone-light .scene-tools-trigger {
  background: rgba(255, 255, 255, 0.92);
  border: 1px solid rgba(203, 213, 225, 0.9);
  color: #1e293b;
  box-shadow: 0 6px 18px rgba(15, 23, 42, 0.14);
}

.tone-dark .scene-tools-trigger {
  background: rgba(15, 23, 42, 0.86);
  border: 1px solid rgba(148, 163, 184, 0.34);
  color: #e2e8f0;
  box-shadow: 0 8px 22px rgba(0, 0, 0, 0.42);
}

.scene-tools-trigger:hover,
.scene-tools-trigger.is-open {
  border-color: var(--bim-accent, var(--sw-accent, #2278ff));
  color: var(--bim-accent, var(--sw-accent, #2278ff));
}

.tone-light .scene-tools-trigger.is-open {
  background: color-mix(in srgb, var(--bim-accent, var(--sw-accent, #2278ff)) 12%, rgba(255, 255, 255, 0.96));
}

.tone-dark .scene-tools-trigger.is-open {
  background: color-mix(in srgb, var(--bim-accent, var(--sw-accent, #2278ff)) 20%, rgba(15, 23, 42, 0.94));
}

.scene-tools-dock.is-inline .scene-tools-trigger {
  width: 24px;
  height: 24px;
  border: 0;
  border-radius: 4px;
  background: transparent;
  color: #718096;
  box-shadow: none;
  -webkit-backdrop-filter: none;
  backdrop-filter: none;
}

:global(.map-area.dark-mode) .scene-tools-dock.is-inline .scene-tools-trigger {
  color: #cbd5e1;
}

.scene-tools-dock.is-inline .scene-tools-trigger:hover {
  color: #2278ff;
  background: rgba(34, 120, 255, 0.08);
}

.scene-tools-dock.is-inline .scene-tools-trigger.is-open {
  color: #2278ff;
  background: rgba(34, 120, 255, 0.14);
}

.scene-tools-trigger:focus-visible,
.scene-tools-close:focus-visible {
  outline: 2px solid var(--bim-accent, var(--sw-accent, #2278ff));
  outline-offset: 2px;
}

.trigger-indicator {
  position: absolute;
  top: 6px;
  right: 6px;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  box-shadow: 0 0 0 2px currentColor;
}

.scene-tools-dock.is-inline .trigger-indicator {
  top: 1px;
  right: 1px;
  width: 6px;
  height: 6px;
  box-shadow: 0 0 0 1.5px #f2f7ff;
}

.trigger-indicator.is-accent {
  background: #2278ff;
  color: rgba(255, 255, 255, 0.92);
}

.trigger-indicator.is-warn {
  background: #f59e0b;
  color: rgba(255, 255, 255, 0.92);
}

.tone-dark:not(.is-inline) .trigger-indicator.is-accent,
.tone-dark:not(.is-inline) .trigger-indicator.is-warn {
  color: rgba(15, 23, 42, 0.92);
}

.scene-tools-panel {
  margin-top: 10px;
  width: min(392px, calc(100vw - 40px));
  max-height: min(640px, calc(100dvh - var(--toolbar-inset, 82px) - 148px));
  min-height: 160px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border-radius: 16px;
  box-sizing: border-box;
  -webkit-backdrop-filter: blur(24px) saturate(150%);
  backdrop-filter: blur(24px) saturate(150%);
}

.scene-tools-dock.is-inline .scene-tools-panel {
  position: absolute;
  top: calc(100% + 14px);
  right: calc(-16px - var(--panel-shift-x, 0px));
  margin-top: 0;
  z-index: 65;
}

.tone-light .scene-tools-panel {
  --sw-surface: rgba(255, 255, 255, .94);
  --sw-surface-2: rgba(243, 247, 255, .86);
  --sw-raised: #ffffff;
  --sw-border: #d9e2ee;
  --sw-text: #13223a;
  --sw-muted: #55667e;
  --sw-accent: #2f6bff;
  --sw-accent-soft: rgba(47, 107, 255, .1);
  background: linear-gradient(155deg, rgba(255, 255, 255, 0.96) 0%, rgba(242, 247, 255, 0.92) 100%);
  border: 1px solid rgba(255, 255, 255, 0.82);
  color: #13223a;
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.96),
    0 0 0 1px rgba(34, 68, 128, 0.12),
    0 20px 54px -12px rgba(18, 36, 72, 0.24),
    0 4px 14px rgba(18, 36, 72, 0.08);
}

.tone-dark .scene-tools-panel {
  --sw-surface: rgba(14, 23, 41, .94);
  --sw-surface-2: rgba(22, 35, 60, .78);
  --sw-raised: rgba(18, 29, 50, .94);
  --sw-border: rgba(120, 160, 230, .18);
  --sw-text: #e6eefc;
  --sw-muted: #9badc8;
  --sw-accent: #4d8dff;
  --sw-accent-soft: rgba(77, 141, 255, .16);
  background: linear-gradient(155deg, rgba(16, 25, 44, 0.95) 0%, rgba(10, 17, 32, 0.93) 100%);
  border: 1px solid rgba(125, 168, 242, 0.24);
  color: #e6eefc;
  box-shadow:
    inset 0 1px 0 rgba(190, 218, 255, 0.12),
    0 0 0 1px rgba(104, 152, 238, 0.16),
    0 24px 62px -10px rgba(0, 0, 0, 0.62),
    0 6px 18px rgba(0, 0, 0, 0.34);
}

.scene-tools-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex: none;
  padding: 10px 12px 10px 14px;
}

.tone-light .scene-tools-head {
  border-bottom: 1px solid rgba(148, 163, 184, 0.22);
}

.tone-dark .scene-tools-head {
  border-bottom: 1px solid rgba(148, 163, 184, 0.18);
}

.scene-tools-title {
  font-size: 13.5px;
  font-weight: 650;
  line-height: 1.3;
}

.scene-tools-head-actions {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.scene-tools-close {
  width: 26px;
  height: 26px;
  padding: 0;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: inherit;
  opacity: 0.72;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transition: background .16s ease, color .16s ease, opacity .16s ease;
}

.scene-tools-close:hover {
  opacity: 1;
  color: var(--bim-accent, var(--sw-accent, #2278ff));
  background: color-mix(in srgb, var(--bim-accent, var(--sw-accent, #2278ff)) 12%, transparent);
}

.scene-tools-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
  scrollbar-width: thin;
  padding: 12px 14px 14px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.scene-tools-pop-enter-active,
.scene-tools-pop-leave-active {
  transform-origin: top right;
  transition: opacity .16s ease, transform .18s cubic-bezier(.22, 1, .36, 1);
}

.scene-tools-pop-enter-from,
.scene-tools-pop-leave-to {
  opacity: 0;
  transform: translateY(-6px) scale(.96);
}

@media (prefers-reduced-motion: reduce) {
  .scene-tools-trigger,
  .scene-tools-close,
  .scene-tools-pop-enter-active,
  .scene-tools-pop-leave-active {
    transition: none !important;
  }
}
</style>
