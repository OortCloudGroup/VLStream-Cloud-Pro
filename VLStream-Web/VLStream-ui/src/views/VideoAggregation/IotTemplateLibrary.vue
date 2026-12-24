<template>
  <el-dialog
    v-model="visible"
    :title="dialogTitle"
    width="min(1240px, 94vw)"
    class="pro-dialog"
    align-center
    append-to-body
    destroy-on-close
    :close-on-click-modal="false"
    :close-on-press-escape="!busy"
    :show-close="!busy"
    @close="onClose"
  >
    <IotTemplateLibraryPanel
      ref="panel"
      :node-scope="nodeScope"
      :parent-product-id="parentProductId"
      @created="onCreated"
      @attached="onAttached"
      @busy-change="busy = $event"
    />
  </el-dialog>
</template>

<script setup>
import { computed, nextTick, ref } from 'vue'
import IotTemplateLibraryPanel from './IotTemplateLibraryPanel.vue'
import { translatePhrase as tp } from '@/i18n'

const props = defineProps({
  nodeScope: {
    type: String,
    default: 'MAIN'
  },
  parentProductId: {
    type: String,
    default: ''
  }
})

const emit = defineEmits(['created', 'attached'])
const visible = ref(false)
const busy = ref(false)
const panel = ref(null)

const dialogTitle = computed(() =>
  String(props.nodeScope || '').toUpperCase() === 'SUB_DEVICE'
    ? tp('开发广场子设备库')
    : tp('开发广场的物模型库')
)

function onClose() {
  panel.value?.cancelPending()
}

function onCreated(id, row) {
  visible.value = false
  emit('created', id, row)
}

function onAttached(data, row) {
  visible.value = false
  emit('attached', data, row)
}

defineExpose({
  async open() {
    visible.value = true
    await nextTick()
    panel.value?.resetAndLoad()
  }
})
</script>
