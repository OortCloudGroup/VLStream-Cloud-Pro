<template>
  <section v-if="tiles.length" class="dsb-section" :class="{ 'is-strip': variant === 'strip' }" :aria-label="$tp('实时运行状态')">
    <div v-if="showTitle && variant !== 'strip'" class="dsb-heading">{{ $tp('实时运行状态') }}</div>
    <div class="dsb-grid" :style="gridStyle">
      <div
        v-for="tile in tiles"
        :key="tile.key"
        class="dsb-tile"
        :class="tile.tone"
      >
        <div class="dsb-label">{{ tile.label }}</div>
        <div class="dsb-value-row" :class="{ 'is-tabular': tile.tabular, 'is-empty': tile.isEmpty }">
          <span v-if="tile.showDot" class="dsb-dot" :class="tile.tone" aria-hidden="true" />
          <span class="dsb-value" :title="tile.value">{{ tile.value }}</span>
        </div>
        <div class="dsb-subtext" :title="tile.subtext">{{ tile.subtext }}</div>
      </div>
    </div>
  </section>
</template>

<script setup>
import { computed } from 'vue'

defineOptions({ name: 'DeviceStatusBlock' })

const props = defineProps({
  tiles: { type: Array, default: () => [] },
  showTitle: { type: Boolean, default: true },
  variant: { type: String, default: 'cards' }
})

const gridStyle = computed(() => {
  const count = Math.min(Math.max(props.tiles.length, 1), 5)
  return { '--dsb-cols': String(count) }
})
</script>

<style scoped>
.dsb-section {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}

.dsb-heading {
  font-size: 13px;
  font-weight: 600;
  color: #334155;
  line-height: 1.4;
}

.dsb-grid {
  display: grid;
  grid-template-columns: repeat(var(--dsb-cols, 5), minmax(0, 1fr));
  gap: 10px;
  min-width: 0;
}

.dsb-tile {
  background: #ffffff;
  border: 1px solid #e6edf7;
  border-radius: 10px;
  padding: 12px 14px;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 5px;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.03);
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

.dsb-tile:hover {
  border-color: #cbd9ef;
  box-shadow: 0 2px 6px rgba(15, 23, 42, 0.05);
}

.dsb-tile.is-online {
  background: #f4fbf7;
  border-color: #ccebd9;
}

.dsb-label {
  font-size: 12px;
  font-weight: 500;
  color: #64748b;
  line-height: 1.3;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.dsb-value-row {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  color: #0f172a;
  font-size: 15px;
  font-weight: 700;
  line-height: 1.35;
}

.dsb-value-row.is-tabular {
  font-variant-numeric: tabular-nums;
}

.dsb-value-row.is-empty {
  color: #64748b;
  font-weight: 600;
}

.dsb-tile.is-online .dsb-value-row {
  color: #166534;
}

.dsb-tile.is-unknown .dsb-value-row {
  color: #b45309;
}

.dsb-tile.is-offline .dsb-value-row {
  color: #475569;
}

.dsb-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
  background: #94a3b8;
}

.dsb-dot.is-online {
  background: #22a06b;
  box-shadow: 0 0 0 3px rgba(34, 160, 107, 0.16);
}

.dsb-dot.is-unknown {
  background: #f59e0b;
  box-shadow: 0 0 0 3px rgba(245, 158, 11, 0.14);
}

.dsb-value {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dsb-subtext {
  font-size: 11.5px;
  color: #64748b;
  line-height: 1.35;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.dsb-section.is-strip {
  gap: 0;
}

.dsb-section.is-strip .dsb-grid {
  gap: 0;
  background: #fafbfd;
  border-top: 1px solid #eef2f7;
  border-bottom: 1px solid #e6ecf5;
}

.dsb-section.is-strip .dsb-tile {
  background: transparent;
  border: 0;
  border-radius: 0;
  box-shadow: none;
  padding: 12px 18px;
  gap: 3px;
}

.dsb-section.is-strip .dsb-tile:hover {
  background: #f5f8fc;
  border-color: transparent;
  box-shadow: none;
}

.dsb-section.is-strip .dsb-tile:not(:first-child) {
  border-left: 1px solid #eaeff6;
}

.dsb-section.is-strip .dsb-tile.is-online {
  background: transparent;
}

.dsb-section.is-strip .dsb-label {
  font-size: 11.5px;
  font-weight: 500;
  color: #64748b;
}

.dsb-section.is-strip .dsb-value-row {
  font-size: 15px;
  font-weight: 600;
  line-height: 1.3;
  letter-spacing: -0.01em;
}

.dsb-section.is-strip .dsb-subtext {
  font-size: 11.5px;
  color: #8a94a6;
}

@media (max-width: 1180px) {
  .dsb-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 960px) {
  .dsb-section.is-strip .dsb-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }

  .dsb-section.is-strip .dsb-tile:nth-child(3n + 1) {
    border-left: 0;
  }

  .dsb-section.is-strip .dsb-tile:nth-child(n + 4) {
    border-top: 1px solid #eaeff6;
  }
}

@media (max-width: 720px) {
  .dsb-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .dsb-section.is-strip .dsb-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .dsb-section.is-strip .dsb-tile:nth-child(3n + 1) {
    border-left: 1px solid #eaeff6;
  }

  .dsb-section.is-strip .dsb-tile:nth-child(2n + 1) {
    border-left: 0;
  }

  .dsb-section.is-strip .dsb-tile:nth-child(n + 3) {
    border-top: 1px solid #eaeff6;
  }
}
</style>
