<template>
  <span
    v-if="subDevices.length > 0"
    v-hasPermi="['vls:iot:device:view', 'vls:iot:device:list', 'vls:iot:device:edit', 'vls:iot:product:edit']"
    class="subdev-action-wrap"
    @click.stop
    @pointerdown.stop
  >
    <div v-if="variant === 'table-group'" class="new_table_svg_group" @click="open">
      <span>{{ buttonLabel }}</span>
    </div>
    <el-button v-else link type="primary" @click="open">
      {{ buttonLabel }}
    </el-button>

    <el-dialog
      v-if="mounted"
      v-model="visible"
      class="locale-dialog locale-dialog--wide"
      :title="$tp('设备详情')"
      append-to-body
      destroy-on-close
    >
      <el-tabs v-model="activeTab" class="detail-device-tabs">
        <el-tab-pane :label="$tp('主设备')" name="main" />
        <el-tab-pane :label="subTabLabel" name="sub" />
      </el-tabs>

      <div v-show="activeTab === 'main'">
        <el-descriptions :column="2" border>
          <el-descriptions-item :label="$tp('设备名称')">
            {{ displayName }}
          </el-descriptions-item>
          <el-descriptions-item :label="$tp('设备 ID')">
            {{ parentIotDeviceId || String(deviceId || '-') }}
          </el-descriptions-item>
          <el-descriptions-item :label="$tp('接入协议')">
            {{ protocol || '-' }}
          </el-descriptions-item>
          <el-descriptions-item :label="$tp('记录 ID')">
            {{ rowId !== '' && rowId != null ? String(rowId) : '-' }}
          </el-descriptions-item>
          <el-descriptions-item v-if="streamUrl" :label="$tp('视频流路径')" :span="2">
            {{ streamUrl }}
          </el-descriptions-item>
        </el-descriptions>
      </div>

      <SubDeviceDetailPanel
        v-if="activeTab === 'sub'"
        :parent-device-id="parentIotDeviceId"
        :sub-devices="subDevices"
        @updated="handleUpdated"
        @navigate="visible = false"
      />
    </el-dialog>
  </span>
</template>

<script setup>
import { computed, defineAsyncComponent, ref, watch } from 'vue'
import { fetchTenantSubDeviceIndex, findSubDevicesForRow } from '@/utils/subDeviceIndexStore'
import { translatePhrase as tp } from '@/i18n'

defineOptions({ name: 'SubDeviceActionButton' })

const SubDeviceDetailPanel = defineAsyncComponent(() => import('./SubDeviceDetailPanel.vue'))

const props = defineProps({
  deviceId: { type: [String, Number], required: true },
  deviceName: { type: String, default: '' },
  protocol: { type: String, default: 'VLSTREAM' },
  rowId: { type: [String, Number], default: '' },
  streamUrl: { type: String, default: '' },
  variant: { type: String, default: 'link' }
})

const emit = defineEmits(['changed'])

const visible = ref(false)
const mounted = ref(false)
const activeTab = ref('sub')
const parentIotDeviceId = ref('')
const subDevices = ref([])
let querySeq = 0

const displayName = computed(() => props.deviceName || String(props.deviceId || '-'))
const buttonLabel = computed(() => `${tp('子设备')} (${subDevices.value.length})`)
const subTabLabel = computed(() => `${tp('子设备')} (${subDevices.value.length})`)

async function refreshSubDevices({ force = false } = {}) {
  const seq = ++querySeq
  try {
    const index = await fetchTenantSubDeviceIndex({ force })
    if (seq !== querySeq) return
    const matched = findSubDevicesForRow(index, {
      deviceId: props.deviceId,
      protocol: props.protocol,
      rowId: props.rowId
    })
    parentIotDeviceId.value = matched.parentIotDeviceId
    subDevices.value = matched.subDevices
    if (matched.subDevices.length === 0) {
      visible.value = false
    }
  } catch {
    if (seq !== querySeq) return
    parentIotDeviceId.value = ''
    subDevices.value = []
  }
}

watch(
  () => [props.deviceId, props.protocol, props.rowId],
  () => {
    void refreshSubDevices()
  },
  { immediate: true }
)

function open() {
  mounted.value = true
  activeTab.value = 'sub'
  visible.value = true
}

async function handleUpdated() {
  await refreshSubDevices({ force: true })
  emit('changed')
}
</script>

<style scoped>
.subdev-action-wrap {
  display: inline-flex;
  align-items: center;
}

.detail-device-tabs {
  margin: -8px 0 14px;
}

.detail-device-tabs :deep(.el-tabs__header) {
  margin: 0;
}

.detail-device-tabs :deep(.el-tabs__content) {
  display: none;
}
</style>
