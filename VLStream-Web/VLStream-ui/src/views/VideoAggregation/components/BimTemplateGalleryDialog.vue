<template>
  <el-dialog
    :model-value="modelValue"
    :title="$tp('BIM 建筑模板库 · 18 大行业 152 套模板')"
    width="min(1120px, 95vw)"
    top="4vh"
    class="pro-dialog bim-gallery-dialog"
    append-to-body
    destroy-on-close
    @update:model-value="val => emit('update:modelValue', val)"
  >
    <div class="gallery-toolbar">
      <el-input
        v-model="keyword"
        class="pro-search-pill"
        clearable
        style="width: 280px"
        :placeholder="$tp('搜索行业 / 建筑或空间模板名称')"
      >
        <template #prefix>
          <el-icon><Search /></el-icon>
        </template>
      </el-input>

      <div class="gallery-theme-pills">
        <span class="gallery-count-hint">
          {{ $tp('共命中') }} <strong>{{ filteredTemplates.length }}</strong> / {{ allCount }} {{ $tp('套') }}
        </span>
        <div class="preview-switch" role="group" :aria-label="$tp('预览主题')">
          <button v-for="(label, theme) in previewThemes" :key="theme" type="button"
            :aria-pressed="previewTheme === theme" @click="previewTheme = theme">{{ $tp(label) }}</button>
        </div>
      </div>
    </div>

    <!-- Industry Tabs -->
    <div class="industry-rail">
      <button
        type="button"
        class="ind-chip"
        :class="{ 'is-active': selectedIndustry === 'ALL' }"
        @click="selectedIndustry = 'ALL'"
      >
        <span>{{ $tp('全部行业') }}</span>
        <span class="ind-count">{{ allCount }}</span>
      </button>
      <button
        type="button"
        class="ind-chip"
        :class="{ 'is-active': selectedIndustry === 'FAVORITES' }"
        @click="selectedIndustry = 'FAVORITES'"
      >
        <span>★ {{ $tp('常用收藏') }}</span>
        <span class="ind-count">{{ favoriteIds.length }}</span>
      </button>
      <button
        v-for="ind in industries"
        :key="ind.id"
        type="button"
        class="ind-chip"
        :class="{ 'is-active': selectedIndustry === ind.id }"
        @click="selectedIndustry = ind.id"
      >
        <i class="ind-dot" :style="{ background: ind.accent }" />
        <span>{{ $tp(ind.name) }}</span>
        <span class="ind-count">{{ ind.count }}</span>
      </button>
    </div>

    <!-- Template Grid -->
    <div v-if="!filteredTemplates.length" class="gallery-empty">
      {{ $tp('当前筛选条件下暂无匹配模板') }}
    </div>
    <div v-else ref="gridRef" class="gallery-grid">
      <div
        v-for="tpl in filteredTemplates"
        :key="tpl.id"
        :ref="el => setCard(tpl.id, el)"
        :data-id="tpl.id"
        class="tpl-card"
        :class="{ 'is-current': tpl.id === activeTemplateId }"
        @click="selectTemplate(tpl)"
      >
        <div class="tpl-preview" :class="previewTheme">
          <img v-if="thumbMap[thumbKey(tpl.id)]" :key="thumbKey(tpl.id)" class="tpl-thumb-img"
            :src="thumbMap[thumbKey(tpl.id)]" :alt="$tp(tpl.name)" />
          <div v-else class="tpl-landmark" :class="{ shimmer: !failed.has(thumbKey(tpl.id)) }">
            <OfficeBuilding aria-hidden="true" />
          </div>
          <div class="tpl-caption"><strong>{{ $tp(tpl.heroLabel) }}</strong><small>{{ tpl.floors.length }} {{ $tp('剖切层') }}</small></div>
          <span class="tpl-ind-badge" :style="{ background: tpl.accent }">{{ $tp(tpl.industryName) }}</span>
          <button
            type="button"
            class="tpl-fav-btn"
            :class="{ 'is-fav': isFav(tpl.id) }"
            :title="$tp('收藏模板')"
            :aria-pressed="isFav(tpl.id)"
            @click.stop="toggleFav(tpl.id)"
          >
            {{ isFav(tpl.id) ? '★' : '☆' }}
          </button>
        </div>

        <div class="tpl-meta">
          <div class="tpl-name-row">
            <button type="button" class="tpl-select" :title="$tp(tpl.name)" @click.stop="selectTemplate(tpl)">{{ $tp(tpl.name) }}</button>
            <span v-if="tpl.id === activeTemplateId" class="pro-status-pill is-green">{{ $tp('当前使用') }}</span>
          </div>
          <div class="tpl-sub">
            <span>{{ $tp(tpl.mode === 'cutaway' ? '室内剖切' : '室外全景') }}</span>
            <code>{{ tpl.id }}</code>
          </div>
        </div>
      </div>
    </div>
  </el-dialog>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { OfficeBuilding, Search } from '@element-plus/icons-vue'
import {
  BIM_INDUSTRIES,
  BIM_TEMPLATES,
  searchBimTemplates
} from '@/utils/bimTemplateCatalog.mjs'
import { createThumbnailRenderer } from '@/utils/bim3d/thumbnailRenderer.js'

defineOptions({ name: 'BimTemplateGalleryDialog' })

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  activeTemplateId: { type: String, default: 'smart-park-01' },
  theme: { type: String, default: 'day' }
})

const emit = defineEmits(['update:modelValue', 'select'])
const { cancelPendingThumbnails, cancelThumbnail, getCachedThumbnail, renderTemplateThumbnail, dispose } = createThumbnailRenderer()

const FAV_KEY = 'vls_pro_bim_fav_templates_v1'
const industries = BIM_INDUSTRIES
const allCount = BIM_TEMPLATES.length
const selectedIndustry = ref('ALL')
const keyword = ref('')
const favoriteIds = ref(loadFavorites())
const previewThemes = { night: '暗夜', day: '白昼' }
const previewTheme = ref('day'), gridRef = ref(null)
watch(() => props.modelValue, open => {
  if (open) previewTheme.value = props.theme === 'night' ? 'night' : 'day'
}, { immediate: true })
const cards = new Map(), requests = new Map(), failed = reactive(new Set()), thumbMap = reactive({})
const thumbKey = (id, theme = previewTheme.value) => `${id}:${theme}`
let observer, generation = 0

function setCard(id, element) {
  if (element) cards.set(id, element)
  else cards.delete(id)
}

function disconnect() {
  generation++
  observer?.disconnect(); observer = null
  requests.clear(); failed.clear(); cancelPendingThumbnails()
}

function loadFavorites() {
  try {
    const raw = localStorage.getItem(FAV_KEY)
    const arr = raw ? JSON.parse(raw) : []
    return Array.isArray(arr) ? arr : []
  } catch {
    return []
  }
}

function isFav(id) {
  return favoriteIds.value.includes(id)
}

function toggleFav(id) {
  const next = isFav(id)
    ? favoriteIds.value.filter(x => x !== id)
    : [...favoriteIds.value, id]
  favoriteIds.value = next
  try {
    localStorage.setItem(FAV_KEY, JSON.stringify(next))
  } catch {
    // ignore storage errors
  }
}

const filteredTemplates = computed(() => {
  if (selectedIndustry.value === 'FAVORITES') {
    const set = new Set(favoriteIds.value)
    return searchBimTemplates({ industryId: 'ALL', keyword: keyword.value }).filter(t => set.has(t.id))
  }
  return searchBimTemplates({
    industryId: selectedIndustry.value,
    keyword: keyword.value
  })
})


watch([() => props.modelValue, gridRef, filteredTemplates, previewTheme], async () => {
  disconnect()
  const version = generation, theme = previewTheme.value
  if (!props.modelValue) {
    dispose({ clearCache: false })
    return
  }
  await nextTick()
  const grid = gridRef.value
  if (version !== generation || !grid) return
  if (typeof IntersectionObserver === 'undefined') {
    for (const id of cards.keys()) failed.add(thumbKey(id, theme))
    return
  }
  observer = new IntersectionObserver(entries => {
    if (version !== generation || !props.modelValue || theme !== previewTheme.value) return
    const viewport = grid.getBoundingClientRect()
    for (const entry of entries) {
      const id = entry.target.dataset.id, key = thumbKey(id, theme)
      if (!entry.isIntersecting) {
        if (requests.delete(key)) cancelThumbnail(id, theme)
        continue
      }
      const cached = getCachedThumbnail(id, theme)
      if (cached) { thumbMap[key] = cached; continue }
      if (requests.has(key) || failed.has(key)) continue
      const rect = entry.boundingClientRect
      const priority = Number(rect.bottom > viewport.top && rect.top < viewport.bottom)
      const task = renderTemplateThumbnail(id, { theme, priority })
      requests.set(key, task)
      task.then(src => {
        if (version !== generation || requests.get(key) !== task) return
        requests.delete(key)
        if (src) thumbMap[key] = src
        else failed.add(key)
      })
    }
  }, { root: grid, rootMargin: '180px 0px', threshold: 0.01 })
  for (const element of cards.values()) observer.observe(element)
}, { immediate: true, flush: 'post' })

onBeforeUnmount(() => { disconnect(); dispose() })

function selectTemplate(tpl) {
  emit('select', tpl, previewTheme.value)
  emit('update:modelValue', false)
}
</script>

<style scoped>
.gallery-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}

.gallery-count-hint {
  font-size: 12.5px;
  color: #64748b;
}

.gallery-theme-pills, .preview-switch { display: inline-flex; align-items: center; gap: 10px; }
.preview-switch { padding: 3px; gap: 2px; background: #eef2f7; border-radius: 999px; }
.preview-switch button { border: 0; border-radius: inherit; background: transparent; color: #475569; font: inherit; font-size: 12px; padding: 5px 12px; cursor: pointer; }
.preview-switch button[aria-pressed='true'] { color: #fff; background: #203954; }

.industry-rail {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}

.ind-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 11px;
  border-radius: 999px;
  border: 1px solid #dbe3ef;
  background: #f8fafc;
  color: #334155;
  font-size: 12px;
  cursor: pointer;
  transition: all 0.16s ease;
}

.ind-chip:hover {
  border-color: #2563eb;
  color: #2563eb;
}

.ind-chip.is-active {
  background: #2563eb;
  border-color: #2563eb;
  color: #fff;
}

.ind-chip.is-active .ind-count {
  background: rgba(255, 255, 255, 0.22);
  color: #fff;
}

.ind-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}

.ind-count {
  font-size: 11px;
  padding: 0 6px;
  border-radius: 999px;
  background: #e2e8f0;
  color: #475569;
}

.gallery-empty {
  padding: 48px 0;
  text-align: center;
  color: #94a3b8;
  font-size: 13px;
}

.gallery-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  max-height: min(58vh, max(230px, 90vh - 350px));
  overflow: auto;
  padding: 2px;
}

@media (max-width: 960px) {
  .gallery-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

.tpl-card {
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  background: #fff;
  overflow: hidden;
  cursor: pointer;
  transition: transform 0.16s ease, border-color 0.16s ease, box-shadow 0.16s ease;
}

.tpl-card:hover {
  transform: translateY(-2px);
  border-color: #60a5fa;
  box-shadow: 0 10px 22px rgba(37, 99, 235, 0.1);
}

.tpl-card.is-current {
  border-color: #2563eb;
  box-shadow: 0 0 0 2px rgba(37, 99, 235, 0.18);
}

.tpl-preview {
  position: relative;
  aspect-ratio: 5 / 3;
  overflow: hidden;
  background: linear-gradient(155deg, #0b162c 0%, #172d56 100%);
}
.tpl-preview.day { background: linear-gradient(155deg, #68a7dc, #dbeafe); }
.tpl-thumb-img { display: block; width: 100%; height: 100%; object-fit: cover; animation: thumb-in .22s ease-out; }
.tpl-landmark { height: 100%; display: grid; place-items: center; color: #a5defa; }
.day .tpl-landmark { color: #284e70; }
.tpl-landmark svg { width: 28px; height: 28px; }
.shimmer::after { content: ''; position: absolute; inset: 0; background: linear-gradient(110deg, transparent 25%, #ffffff14, transparent 75%); animation: sweep 1.8s ease-in-out infinite; }
.tpl-caption { position: absolute; inset: auto 0 0; display: flex; align-items: end; justify-content: space-between; gap: 6px; padding: 14px 9px 6px; color: #fff; background: linear-gradient(transparent, #0a162cda); pointer-events: none; }
.tpl-caption strong { overflow: hidden; white-space: nowrap; text-overflow: ellipsis; font-size: 12px; }
.tpl-caption small { flex: none; font-size: 10px; }
@keyframes thumb-in { from { opacity: 0; } to { opacity: 1; } }
@keyframes sweep { from { transform: translateX(-100%); } to { transform: translateX(100%); } }
@media (prefers-reduced-motion: reduce) { .shimmer::after, .tpl-thumb-img { animation: none; } }
@media (max-width: 540px) { .gallery-grid { grid-template-columns: minmax(0, 1fr); } }

.tpl-ind-badge {
  position: absolute;
  top: 8px;
  left: 8px;
  font-size: 10px;
  font-weight: 600;
  color: #fff;
  padding: 2px 7px;
  border-radius: 999px;
}

.tpl-fav-btn {
  position: absolute;
  top: 6px;
  right: 8px;
  border: 0;
  background: rgba(15, 23, 42, 0.55);
  color: #cbd5e1;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  font-size: 13px;
  cursor: pointer;
}

.tpl-fav-btn.is-fav {
  color: #facc15;
}

.tpl-meta {
  padding: 10px 11px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.tpl-name-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.tpl-select {
  background: none; border: 0; padding: 0; font: inherit; font-weight: 600; cursor: pointer; text-align: start;
  font-size: 13px;
  color: #0f172a;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tpl-sub {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 11px;
  color: #64748b;
}

.tpl-sub code {
  font-size: 10px;
  color: #94a3b8;
}
</style>
