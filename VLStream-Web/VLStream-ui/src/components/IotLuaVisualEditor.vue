<template>
  <div class="lua-ve" :class="{ 'is-embedded': embedded, 'is-code-mode': embedded && viewMode === 'code' }">
    <!-- Top Compact Action Toolbar (standalone) -->
    <div v-if="!embedded" class="lua-ve-toolbar">
      <div class="lua-ve-toolbar-left">
        <div class="lua-seg-toggle" role="tablist">
          <button
            type="button"
            class="lua-seg-btn"
            :class="{ 'is-active': state.direction === 'DECODE' }"
            @click="switchDirection('DECODE')"
          >
            {{ $tp('上行解码 (decode)') }}
          </button>
          <button
            type="button"
            class="lua-seg-btn"
            :class="{ 'is-active': state.direction === 'ENCODE' }"
            @click="switchDirection('ENCODE')"
          >
            {{ $tp('下行编码 (encode)') }}
          </button>
        </div>

        <el-input
          v-model="state.codecName"
          class="lua-name-input"
          maxlength="128"
          :placeholder="$tp('请输入 Lua 解释器名称')"
        />

        <el-dropdown trigger="click" @command="onSelectPreset">
          <el-button class="pro-btn-soft lua-preset-btn">
            <span>{{ $tp('套用模板') }}</span>
            <el-icon class="el-icon--right"><ArrowDown /></el-icon>
          </el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item
                v-for="preset in LUA_PRESETS"
                :key="preset.key"
                :command="preset.key"
              >
                <span class="lua-preset-opt">
                  <span class="lua-preset-badge" :class="preset.direction === 'ENCODE' ? 'is-enc' : 'is-dec'">
                    {{ preset.direction === 'ENCODE' ? $tp('编码') : $tp('解码') }}
                  </span>
                  <span>{{ $tp(preset.label) }}</span>
                </span>
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </div>

      <div class="lua-ve-toolbar-right">
        <el-button class="pro-btn-soft" @click="syncFromBlocks(true)">
          {{ $tp('同步生成代码') }}
        </el-button>
        <el-button
          class="pro-btn-primary"
          :loading="saving"
          :disabled="savingDisabled || !productId"
          @click="handleSaveCodec"
        >
          {{ state.codecId ? $tp('更新解释器') : $tp('保存为解释器') }}
        </el-button>
      </div>
    </div>

    <!-- Embedded Modal Header Bar -->
    <div v-else class="lua-ve-embedded-bar" :class="{ 'is-visual': viewMode === 'visual' }">
      <div class="lua-ve-toolbar-left">
        <div class="lua-seg-toggle" role="tablist">
          <button
            type="button"
            class="lua-seg-btn"
            :class="{ 'is-active': viewMode === 'code' }"
            @click="switchEmbeddedView('code')"
          >
            {{ $tp('代码编辑') }}
          </button>
          <button
            type="button"
            class="lua-seg-btn"
            :class="{ 'is-active': viewMode === 'visual' }"
            @click="switchEmbeddedView('visual')"
          >
            {{ $tp('Lua 可视化') }}
          </button>
        </div>

        <div v-if="viewMode === 'visual'" class="lua-seg-toggle lua-seg-sub" role="tablist">
          <button
            type="button"
            class="lua-seg-btn"
            :class="{ 'is-active': state.direction === 'DECODE' }"
            @click="switchDirection('DECODE')"
          >
            {{ $tp('上行解码 (decode)') }}
          </button>
          <button
            type="button"
            class="lua-seg-btn"
            :class="{ 'is-active': state.direction === 'ENCODE' }"
            @click="switchDirection('ENCODE')"
          >
            {{ $tp('下行编码 (encode)') }}
          </button>
        </div>
      </div>

      <div class="lua-ve-toolbar-right">
        <el-dropdown trigger="click" @command="onSelectPreset">
          <button type="button" class="lua-bar-btn">
            <span>{{ $tp('套用模板') }}</span>
            <span class="lua-bar-caret">▾</span>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item
                v-for="preset in LUA_PRESETS"
                :key="preset.key"
                :command="preset.key"
              >
                <span class="lua-preset-opt">
                  <span class="lua-preset-badge" :class="preset.direction === 'ENCODE' ? 'is-enc' : 'is-dec'">
                    {{ preset.direction === 'ENCODE' ? $tp('编码') : $tp('解码') }}
                  </span>
                  <span>{{ $tp(preset.label) }}</span>
                </span>
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>

        <template v-if="viewMode === 'code'">
          <button type="button" class="lua-bar-btn" @click="handleFormatCode">
            {{ $tp('格式化') }}
          </button>
          <el-dropdown trigger="click" @command="insertSnippet">
            <button type="button" class="lua-bar-btn">
              <span>{{ $tp('插入函数') }}</span>
              <span class="lua-bar-caret">▾</span>
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item v-for="sn in LUA_SNIPPETS" :key="sn.key" :command="sn.code">
                  <span class="lua-snippet-label"><strong>{{ sn.label }}</strong> · <code>{{ sn.hint }}</code></span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
          <button
            type="button"
            class="lua-bar-btn"
            :class="{ 'is-active-tool': showCodeDryRun }"
            @click="showCodeDryRun = !showCodeDryRun"
          >
            {{ $tp('在线试跑') }}
          </button>
        </template>
        <button
          v-else
          type="button"
          class="lua-bar-btn"
          @click="syncFromBlocks(true)"
        >
          {{ $tp('同步生成代码') }}
        </button>
      </div>
    </div>

    <!-- 50/50 Split Workspace -->
    <div class="lua-ve-split" :class="{ 'is-code-only': embedded && viewMode === 'code' }">
      <!-- Left: Visual Block Builder -->
      <div v-show="!embedded || viewMode === 'visual'" class="lua-panel lua-builder-panel">
        <div class="lua-panel-head">
          <div class="lua-panel-title">{{ $tp('可视化积木编排') }}</div>
          <span v-if="state.codecId" class="lua-editing-badge">{{ $tp('编辑中') }}</span>
        </div>

        <!-- Source / Target Format Header -->
        <div v-if="state.direction === 'DECODE'" class="lua-source-bar">
          <div class="lua-mini-pills">
            <button
              v-for="fmt in DECODE_FORMATS"
              :key="fmt.value"
              type="button"
              class="lua-mini-pill"
              :class="{ 'is-active': state.sourceFormat === fmt.value }"
              @click="onSourceFormatChange(fmt.value)"
            >
              {{ $tp(fmt.label) }}
            </button>
          </div>
          <div v-if="state.sourceFormat === 'HEX'" class="lua-frame-opts">
            <el-checkbox v-model="state.checkHeader" @change="onBlockMutated">{{ $tp('帧头校验') }}</el-checkbox>
            <el-input
              v-if="state.checkHeader"
              v-model="state.headerHex"
              size="small"
              class="lua-header-input"
              placeholder="55 00"
              @input="onBlockMutated"
            />
            <el-checkbox v-model="state.checkCrc16" @change="onBlockMutated">CRC16</el-checkbox>
          </div>
          <div v-else-if="state.sourceFormat === 'ASCII'" class="lua-frame-opts">
            <span class="lua-opt-label">{{ $tp('分隔符') }}</span>
            <el-input v-model="state.delimiter" size="small" style="width: 54px" @input="onBlockMutated" />
            <span class="lua-opt-label">{{ $tp('帧头') }}</span>
            <el-input v-model="state.headerText" size="small" style="width: 72px" placeholder="#AA" @input="onBlockMutated" />
          </div>
        </div>

        <div v-else class="lua-source-bar">
          <div class="lua-mini-pills">
            <button
              v-for="fmt in ENCODE_FORMATS"
              :key="fmt.value"
              type="button"
              class="lua-mini-pill"
              :class="{ 'is-active': state.targetFormat === fmt.value }"
              @click="onTargetFormatChange(fmt.value)"
            >
              {{ $tp(fmt.label) }}
            </button>
          </div>
          <div v-if="state.targetFormat === 'HEX'" class="lua-frame-opts">
            <span class="lua-opt-label">{{ $tp('帧头') }}</span>
            <el-input v-model="state.headerHex" size="small" class="lua-header-input" placeholder="55 00" @input="onBlockMutated" />
            <el-checkbox v-model="state.appendCrc16" @change="onBlockMutated">{{ $tp('追加 CRC16') }}</el-checkbox>
          </div>
        </div>

        <!-- Decode Block Cards -->
        <div v-if="state.direction === 'DECODE'" class="lua-blocks-list">
          <div v-if="!state.blocks.length" class="lua-blocks-empty">
            {{ $tp('暂无积木，点击下方按钮或物模型属性标签添加字段解析规则') }}
          </div>
          <div
            v-for="(blk, idx) in state.blocks"
            :key="blk.uid"
            class="lua-block-card"
            :class="blk.kind === 'condition' ? 'is-cond' : 'is-extract'"
          >
            <template v-if="blk.kind === 'extract'">
              <div class="lua-block-row">
                <span class="lua-blk-tag is-blue">{{ $tp('字段') }}</span>
                <el-select
                  v-model="blk.identifier"
                  filterable
                  allow-create
                  default-first-option
                  size="small"
                  class="lua-field-select"
                  :placeholder="$tp('选择或输入属性')"
                  @change="val => onBlockFieldSelected(blk, val)"
                >
                  <el-option
                    v-for="p in tslProperties"
                    :key="p.identifier"
                    :label="`${p.identifier} · ${p.name}`"
                    :value="p.identifier"
                  />
                </el-select>

                <!-- HEX type + offset -->
                <template v-if="state.sourceFormat === 'HEX'">
                  <el-select v-model="blk.dataType" size="small" class="lua-type-select" @change="onBlockMutated">
                    <el-option v-for="t in HEX_TYPES" :key="t.value" :label="t.label" :value="t.value" />
                  </el-select>
                  <div class="lua-inline-kv">
                    <span>{{ $tp('字节') }}</span>
                    <el-input-number v-model="blk.offset" :min="1" :max="512" controls-position="right" size="small" class="lua-num-sm" @change="onBlockMutated" />
                  </div>
                  <div v-if="blk.dataType === 'bit'" class="lua-inline-kv">
                    <span>{{ $tp('位') }}</span>
                    <el-input-number v-model="blk.bitIndex" :min="0" :max="7" controls-position="right" size="small" class="lua-num-xs" @change="onBlockMutated" />
                  </div>
                </template>

                <!-- ASCII column index + type -->
                <template v-else-if="state.sourceFormat === 'ASCII'">
                  <div class="lua-inline-kv">
                    <span>{{ $tp('第') }}</span>
                    <el-input-number v-model="blk.index" :min="1" :max="64" controls-position="right" size="small" class="lua-num-xs" @change="onBlockMutated" />
                    <span>{{ $tp('段') }}</span>
                  </div>
                  <el-select v-model="blk.valueType" size="small" class="lua-type-select-sm" @change="onBlockMutated">
                    <el-option :label="$tp('数值')" value="number" />
                    <el-option :label="$tp('文本')" value="string" />
                    <el-option :label="$tp('布尔')" value="bool" />
                  </el-select>
                </template>

                <!-- JSON path + type -->
                <template v-else>
                  <el-input v-model="blk.jsonPath" size="small" class="lua-path-input" placeholder="payload.temp" @input="onBlockMutated" />
                  <el-select v-model="blk.valueType" size="small" class="lua-type-select-sm" @change="onBlockMutated">
                    <el-option :label="$tp('数值')" value="number" />
                    <el-option :label="$tp('文本')" value="string" />
                    <el-option :label="$tp('布尔')" value="bool" />
                  </el-select>
                </template>

                <div class="lua-blk-ops">
                  <button type="button" class="lua-op-btn" :disabled="idx === 0" :title="$tp('上移')" @click="moveBlock(state.blocks, idx, -1)">↑</button>
                  <button type="button" class="lua-op-btn" :disabled="idx === state.blocks.length - 1" :title="$tp('下移')" @click="moveBlock(state.blocks, idx, 1)">↓</button>
                  <button type="button" class="lua-op-btn is-danger" :title="$tp('删除')" @click="removeBlock(state.blocks, idx)">×</button>
                </div>
              </div>

              <div v-if="blk.dataType !== 'bit' && blk.valueType !== 'string' && blk.valueType !== 'bool'" class="lua-block-subrow">
                <span class="lua-sub-label">×</span>
                <el-input-number v-model="blk.scale" :step="0.1" :precision="4" controls-position="right" size="small" class="lua-num-scale" @change="onBlockMutated" />
                <span class="lua-sub-label">+</span>
                <el-input-number v-model="blk.offsetVal" :step="1" controls-position="right" size="small" class="lua-num-sm" @change="onBlockMutated" />
                <span class="lua-sub-label">{{ $tp('保留小数') }}</span>
                <el-input-number v-model="blk.decimals" :min="0" :max="6" controls-position="right" size="small" class="lua-num-xs" @change="onBlockMutated" />
              </div>
            </template>

            <template v-else>
              <div class="lua-block-row lua-cond-row">
                <span class="lua-blk-tag is-amber">{{ $tp('条件分支 if') }}</span>
                <el-input v-model="blk.sourceField" size="small" class="lua-cond-field" placeholder="status_raw" @input="onBlockMutated" />
                <el-select v-model="blk.op" size="small" class="lua-cond-op" @change="onBlockMutated">
                  <el-option v-for="op in ['==', '~=', '>', '>=', '<', '<=']" :key="op" :label="op" :value="op" />
                </el-select>
                <el-input v-model="blk.compareValue" size="small" class="lua-cond-val" placeholder="1" @input="onBlockMutated" />
                <span class="lua-sub-label">→</span>
                <el-input v-model="blk.targetField" size="small" class="lua-cond-field" placeholder="alarm_flag" @input="onBlockMutated" />
                <span class="lua-sub-label">=</span>
                <el-input v-model="blk.thenValue" size="small" class="lua-cond-val" placeholder="true" @input="onBlockMutated" />
                <span class="lua-sub-label">/</span>
                <el-input v-model="blk.elseValue" size="small" class="lua-cond-val" placeholder="false" @input="onBlockMutated" />
                <div class="lua-blk-ops">
                  <button type="button" class="lua-op-btn" :disabled="idx === 0" :title="$tp('上移')" @click="moveBlock(state.blocks, idx, -1)">↑</button>
                  <button type="button" class="lua-op-btn" :disabled="idx === state.blocks.length - 1" :title="$tp('下移')" @click="moveBlock(state.blocks, idx, 1)">↓</button>
                  <button type="button" class="lua-op-btn is-danger" :title="$tp('删除')" @click="removeBlock(state.blocks, idx)">×</button>
                </div>
              </div>
            </template>
          </div>
        </div>

        <!-- Encode Block Cards -->
        <div v-else class="lua-blocks-list">
          <div v-if="!state.encodeBlocks.length" class="lua-blocks-empty">
            {{ $tp('暂无编码字段，点击下方按钮添加控制参数编码积木') }}
          </div>
          <div v-for="(blk, idx) in state.encodeBlocks" :key="blk.uid" class="lua-block-card is-extract">
            <div class="lua-block-row">
              <span class="lua-blk-tag is-purple">{{ $tp('参数') }}</span>
              <el-select
                v-model="blk.identifier"
                filterable
                allow-create
                default-first-option
                size="small"
                class="lua-field-select"
                :placeholder="$tp('参数标识')"
                @change="onBlockMutated"
              >
                <el-option
                  v-for="p in tslProperties"
                  :key="p.identifier"
                  :label="`${p.identifier} · ${p.name}`"
                  :value="p.identifier"
                />
              </el-select>
              <el-select v-if="state.targetFormat === 'HEX'" v-model="blk.dataType" size="small" class="lua-type-select" @change="onBlockMutated">
                <el-option v-for="t in ENCODE_TYPES" :key="t.value" :label="t.label" :value="t.value" />
              </el-select>
              <div class="lua-inline-kv">
                <span>{{ $tp('默认') }}</span>
                <el-input v-model="blk.defaultValue" size="small" style="width: 64px" @input="onBlockMutated" />
              </div>
              <div v-if="state.targetFormat === 'HEX'" class="lua-inline-kv">
                <span>×</span>
                <el-input-number v-model="blk.scale" :step="1" controls-position="right" size="small" class="lua-num-xs" @change="onBlockMutated" />
              </div>
              <div class="lua-blk-ops">
                <button type="button" class="lua-op-btn" :disabled="idx === 0" :title="$tp('上移')" @click="moveBlock(state.encodeBlocks, idx, -1)">↑</button>
                <button type="button" class="lua-op-btn" :disabled="idx === state.encodeBlocks.length - 1" :title="$tp('下移')" @click="moveBlock(state.encodeBlocks, idx, 1)">↓</button>
                <button type="button" class="lua-op-btn is-danger" :title="$tp('删除')" @click="removeBlock(state.encodeBlocks, idx)">×</button>
              </div>
            </div>
          </div>
        </div>

        <!-- Add Block Buttons -->
        <div class="lua-add-bar">
          <template v-if="state.direction === 'DECODE'">
            <button type="button" class="lua-add-dashed" @click="addExtractBlock()">
              + {{ $tp('添加字段提取积木') }}
            </button>
            <button type="button" class="lua-add-dashed" @click="addConditionBlock()">
              + {{ $tp('添加条件分支积木') }}
            </button>
          </template>
          <button v-else type="button" class="lua-add-dashed" @click="addEncodeBlock()">
            + {{ $tp('添加编码字段积木') }}
          </button>
        </div>

        <!-- P1-40: Target Service selector in ENCODE mode -->
        <div v-if="state.direction === 'ENCODE' && tslServices.length" class="lua-tsl-chips" style="flex-direction: column; align-items: stretch; gap: 6px">
          <div style="display: flex; align-items: center; gap: 8px; flex-wrap: wrap">
            <span class="lua-tsl-chips-label">{{ $tp('目标服务 / 指令') }}：</span>
            <el-select
              v-model="selectedEncodeServiceId"
              size="small"
              clearable
              style="width: 240px"
              :placeholder="$tp('选择服务自动带入参数与示例 JSON')"
              @change="onSelectEncodeService"
            >
              <el-option :label="$tp('属性下发 (property.set)')" value="__PROPERTY_SET__" />
              <el-option
                v-for="svc in tslServices"
                :key="svc.identifier"
                :label="`${svc.name || svc.identifier} (${svc.identifier})`"
                :value="svc.identifier"
              />
            </el-select>
          </div>
          <div v-if="selectedEncodeServiceParams.length" style="display: flex; flex-wrap: wrap; gap: 6px; align-items: center">
            <span class="lua-tsl-chips-label">{{ $tp('服务入参') }}：</span>
            <button
              v-for="param in selectedEncodeServiceParams"
              :key="param.identifier"
              type="button"
              class="lua-tsl-chip"
              @click="quickInsertServiceParam(param)"
            >
              + {{ param.name || param.identifier }}
            </button>
          </div>
        </div>

        <!-- P1-33: Collapsible structured mappingJson preservation -->
        <div v-if="!embedded" style="border-top: 1px dashed #e2e8f0; padding-top: 8px; margin-top: 4px">
          <el-button link type="primary" size="small" @click="showMappingEditor = !showMappingEditor">
            {{ showMappingEditor ? $tp('收起字段映射 JSON') : $tp('展开字段映射 JSON (可选，保存时保留)') }}
          </el-button>
          <el-input
            v-if="showMappingEditor"
            v-model="mappingJsonText"
            type="textarea"
            :rows="3"
            placeholder="{}"
            style="margin-top: 6px; font-family: monospace"
          />
        </div>

        <!-- TSL Property Quick-Insert Chips -->
        <div v-if="tslProperties.length" class="lua-tsl-chips">
          <span class="lua-tsl-chips-label">{{ $tp('快速引入物模型属性') }}：</span>
          <button
            v-for="p in tslProperties.slice(0, 12)"
            :key="p.identifier"
            type="button"
            class="lua-tsl-chip"
            :title="p.identifier"
            @click="quickInsertProperty(p)"
          >
            {{ p.name || p.identifier }}
          </button>
        </div>
      </div>

      <!-- Right: Live CodeMirror 6 Lua Editor -->
      <div class="lua-panel lua-code-panel">
        <div v-if="!embedded || viewMode === 'visual'" class="lua-code-head">
          <div class="lua-code-head-left">
            <span class="lua-code-title">{{ $tp('Lua 脚本代码') }}</span>
            <code class="lua-sig-badge">
              {{ state.direction === 'ENCODE' ? 'encode(command)' : 'decode(hex, text, bytes)' }}
            </code>
            <span class="lua-sync-pill" :class="manualCodeDirty ? 'is-manual' : 'is-synced'">
              {{ manualCodeDirty ? $tp('手动编辑中') : $tp('积木自动同步') }}
            </span>
          </div>
          <div class="lua-code-head-right">
            <button type="button" class="lua-code-tool-btn" @click="handleFormatCode">
              {{ $tp('格式化') }}
            </button>
            <el-dropdown trigger="click" @command="insertSnippet">
              <button type="button" class="lua-code-tool-btn">
                {{ $tp('插入函数') }} ▾
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item v-for="sn in LUA_SNIPPETS" :key="sn.key" :command="sn.code">
                    <span class="lua-snippet-label"><strong>{{ sn.label }}</strong> · <code>{{ sn.hint }}</code></span>
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
        </div>
        <div ref="editorMountRef" class="lua-cm-host" />
      </div>
    </div>

    <!-- Bottom Integrated Live Dry-Run Bar -->
    <div v-if="!embedded || viewMode === 'visual' || showCodeDryRun" class="lua-dryrun-bar">
      <div class="lua-dryrun-left">
        <div class="lua-dryrun-head">
          <span class="lua-panel-title">{{ $tp('在线试跑调试台') }}</span>
          <div class="lua-mini-pills">
            <template v-if="state.direction === 'DECODE'">
              <button
                v-for="fmt in ['HEX', 'ASCII', 'JSON']"
                :key="fmt"
                type="button"
                class="lua-mini-pill"
                :class="{ 'is-active': dryRun.payloadFormat === fmt }"
                @click="dryRun.payloadFormat = fmt"
              >
                {{ fmt }}
              </button>
            </template>
            <span v-else class="lua-mini-pill is-active">JSON</span>
          </div>
          <el-button link type="primary" size="small" @click="fillSampleInput">
            {{ $tp('填入示例') }}
          </el-button>
        </div>
        <div class="lua-dryrun-input-row">
          <el-input
            v-model="dryRun.payload"
            :type="dryRun.payloadFormat === 'JSON' ? 'textarea' : 'text'"
            :rows="dryRun.payloadFormat === 'JSON' ? 2 : 1"
            class="lua-dryrun-input"
            :placeholder="$tp(state.direction === 'ENCODE' ? '请输入控制指令 JSON' : '请输入测试报文')"
          />
          <el-button
            class="pro-btn-primary"
            :loading="dryRun.running"
            :disabled="!productId"
            @click="runDryRun"
          >
            {{ $tp('执行试跑') }}
          </el-button>
        </div>
      </div>

      <div class="lua-dryrun-right">
        <div v-if="!dryRun.result" class="lua-dryrun-placeholder">
          {{ $tp('点击「执行试跑」调用后端安全 Lua 沙箱实时验证当前脚本') }}
        </div>
        <template v-else>
          <div class="lua-result-head">
            <span class="lua-result-pill" :class="dryRun.result.success ? 'is-ok' : 'is-err'">
              {{ dryRun.result.success
                ? (state.direction === 'ENCODE' ? $tp('编码成功') : $tp('解析成功'))
                : $tp('执行失败') }} · {{ dryRun.result.elapsedMs ?? 0 }}ms
            </span>
            <span
              v-for="field in matchedTslFields"
              :key="field"
              class="lua-match-chip"
            >
              ✓ {{ field }}
            </span>
          </div>
          <pre v-if="dryRun.result.success" class="lua-result-pre">{{ formattedDryRunOutput }}</pre>
          <div v-else class="lua-result-err">{{ dryRun.result.error }}</div>
        </template>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowDown } from '@element-plus/icons-vue'
import { EditorState } from '@codemirror/state'
import { EditorView, highlightActiveLine, highlightActiveLineGutter, keymap, lineNumbers } from '@codemirror/view'
import { StreamLanguage, bracketMatching, defaultHighlightStyle, syntaxHighlighting } from '@codemirror/language'
import { defaultKeymap, history, historyKeymap, indentWithTab } from '@codemirror/commands'
import { autocompletion, completionKeymap } from '@codemirror/autocomplete'
import { oneDark } from '@codemirror/theme-one-dark'
import { dryRunIotCodec, saveIotCodec } from '@/api/proIot'
import {
  ENCODE_TYPES,
  HEX_TYPES,
  LUA_PRESETS,
  applyLuaPreset,
  buildSampleInputForState,
  createConditionBlock,
  createDefaultLuaBuilderState,
  createEncodeBlock,
  createExtractBlock,
  formatLuaCode,
  generateLuaFromBlocks
} from '@/utils/iotLuaBuilder.mjs'

const props = defineProps({
  productId: { type: String, default: '' },
  tslProperties: { type: Array, default: () => [] },
  tslServices: { type: Array, default: () => [] },
  savingDisabled: { type: Boolean, default: false },
  embedded: { type: Boolean, default: false },
  viewMode: { type: String, default: 'visual' },
  modelValue: { type: String, default: '' },
  direction: { type: String, default: 'UPLINK' },
  mappingJson: { type: String, default: '{}' },
  isStarterScript: { type: Boolean, default: false },
  sampleHint: { type: Object, default: null }
})

const emit = defineEmits([
  'saved',
  'dirty-change',
  'update:modelValue',
  'update:viewMode',
  'update:direction',
  'update:mappingJson',
  'preset-applied'
])

const showCodeDryRun = ref(false)

function normalizeInternalDirection(dir) {
  const upper = String(dir || '').toUpperCase()
  return (upper === 'DOWN' || upper === 'DOWNLINK' || upper === 'ENCODE') ? 'ENCODE' : 'DECODE'
}

function switchEmbeddedView(nextView) {
  if (nextView === props.viewMode) return
  emit('update:viewMode', nextView)
  nextTick(() => cmView?.requestMeasure())
}

const DECODE_FORMATS = [
  { value: 'HEX', label: 'HEX 字节流' },
  { value: 'ASCII', label: 'ASCII 文本' },
  { value: 'JSON', label: 'JSON 报文' }
]
const ENCODE_FORMATS = [
  { value: 'HEX', label: 'HEX 字节流' },
  { value: 'JSON', label: 'JSON 报文' }
]

const LUA_SNIPPETS = [
  { key: 'int16be', label: '读取有符号 INT16 大端', hint: 'bit.int16be(bytes, 3)', code: 'bit.int16be(bytes, 3)' },
  { key: 'uint16be', label: '读取无符号 UINT16 大端', hint: 'bit.uint16be(bytes, 5)', code: 'bit.uint16be(bytes, 5)' },
  { key: 'float32be', label: '读取 FLOAT32 大端', hint: 'bit.float32be(bytes, 1)', code: 'bit.float32be(bytes, 1)' },
  { key: 'crc16', label: '计算 Modbus CRC16', hint: 'bit.crc16(bytes, 1, #bytes - 2)', code: 'bit.crc16(bytes, 1, #bytes - 2)' },
  { key: 'getbit', label: '提取状态位', hint: 'bit.getbit(bytes[7], 0)', code: 'bit.getbit(bytes[7], 0)' },
  { key: 'split', label: '按分隔符拆分文本', hint: "string.split(text, ',')", code: "string.split(string.trim(text), ',')" },
  { key: 'jsondec', label: '解析 JSON 文本', hint: 'json.decode(text)', code: 'json.decode(text)' },
  { key: 'if', label: '条件分支', hint: 'if ... then ... end', code: 'if value == 1 then\n  alarm = true\nend' }
]

const LUA_KEYWORDS = new Set([
  'local', 'function', 'return', 'if', 'then', 'elseif', 'else', 'end',
  'for', 'in', 'while', 'do', 'break', 'and', 'or', 'not', 'true', 'false', 'nil'
])
const LUA_BUILTINS = new Set([
  'bit', 'string', 'math', 'table', 'json', 'tonumber', 'tostring', 'type',
  'pairs', 'ipairs', 'error', 'assert', 'hex', 'text', 'bytes', 'command', 'params'
])

const luaLanguage = StreamLanguage.define({
  startState() {
    return { inBlockComment: false }
  },
  token(stream, stateObj) {
    if (stateObj.inBlockComment) {
      if (stream.skipTo(']]')) {
        stream.match(']]')
        stateObj.inBlockComment = false
      } else {
        stream.skipToEnd()
      }
      return 'comment'
    }
    if (stream.eatSpace()) return null
    if (stream.match('--[[')) {
      stateObj.inBlockComment = true
      return 'comment'
    }
    if (stream.match('--')) {
      stream.skipToEnd()
      return 'comment'
    }
    if (stream.match(/^"(?:[^"\\]|\\.)*"/) || stream.match(/^'(?:[^'\\]|\\.)*'/)) {
      return 'string'
    }
    if (stream.match(/^0[xX][0-9a-fA-F]+/) || stream.match(/^\d+(?:\.\d+)?/)) {
      return 'number'
    }
    if (stream.match(/^[A-Za-z_]\w*/)) {
      const word = stream.current()
      if (LUA_KEYWORDS.has(word)) return 'keyword'
      if (LUA_BUILTINS.has(word)) return 'variableName.special'
      return 'variableName'
    }
    if (stream.match(/^(?:==|~=|<=|>=|<<|>>|\/\/|\.\.|[+\-*\/%#<>=&|~])/)) {
      return 'operator'
    }
    stream.next()
    return null
  }
})

const state = reactive(createDefaultLuaBuilderState(props.tslProperties))
if (props.embedded) {
  state.direction = normalizeInternalDirection(props.direction)
}
const hasInitialModelScript = props.embedded && Boolean(String(props.modelValue || '').trim())
const luaCode = ref(hasInitialModelScript ? props.modelValue : generateLuaFromBlocks(state))
const manualCodeDirty = ref(hasInitialModelScript ? !props.isStarterScript : false)
const saving = ref(false)
const showMappingEditor = ref(false)
const mappingJsonText = ref(props.embedded ? (props.mappingJson || '{}') : '{}')
const selectedEncodeServiceId = ref('')
const lastSavedSnapshot = ref('')
const editorMountRef = ref(null)

function currentSnapshot() {
  return JSON.stringify({
    name: String(state.codecName || '').trim(),
    direction: state.direction,
    code: luaCode.value,
    mapping: String(mappingJsonText.value || '{}').trim()
  })
}

function markClean() {
  lastSavedSnapshot.value = currentSnapshot()
  emit('dirty-change', false)
}

function isDirty() {
  return Boolean(lastSavedSnapshot.value) && currentSnapshot() !== lastSavedSnapshot.value
}

const selectedEncodeServiceParams = computed(() => {
  if (!selectedEncodeServiceId.value || selectedEncodeServiceId.value === '__PROPERTY_SET__') return []
  const svc = (props.tslServices || []).find(s => s?.identifier === selectedEncodeServiceId.value)
  return Array.isArray(svc?.inputParams) ? svc.inputParams : []
})

function onSelectEncodeService(serviceId) {
  if (!serviceId) return
  if (serviceId === '__PROPERTY_SET__') {
    const propsSample = {}
    for (const p of (props.tslProperties || []).filter(item => item?.accessMode === 'rw').slice(0, 4)) {
      propsSample[p.identifier] = String(p.dataType || '').toUpperCase() === 'BOOL' ? true : (String(p.dataType || '').toUpperCase() === 'STRING' ? 'sample' : 1)
    }
    dryRun.payloadFormat = 'JSON'
    dryRun.payload = JSON.stringify({ action: 'property.set', ...propsSample }, null, 2)
    return
  }
  const svc = (props.tslServices || []).find(s => s?.identifier === serviceId)
  if (!svc) return
  const params = {}
  for (const p of (svc.inputParams || [])) {
    const dt = String(p.dataType || '').toUpperCase()
    params[p.identifier] = (dt === 'BOOL' || dt === 'BOOLEAN') ? true : (['STRING', 'DATE', 'BYTES'].includes(dt) ? 'sample' : 1)
  }
  dryRun.payloadFormat = 'JSON'
  dryRun.payload = JSON.stringify({ action: 'service.invoke', serviceIdentifier: svc.identifier, params }, null, 2)
}

function quickInsertServiceParam(param) {
  state.encodeBlocks.push(createEncodeBlock({ identifier: param.identifier, name: param.name || param.identifier, dataType: param.dataType || 'INT' }, state.encodeBlocks))
  onBlockMutated()
}
let cmView = null
let applyingExternalCode = false
let externalSample = null

const initialSample = buildSampleInputForState(state)
const dryRun = reactive({
  payloadFormat: initialSample.format,
  payload: initialSample.payload,
  running: false,
  result: null
})

const matchedTslFields = computed(() => {
  if (!dryRun.result?.success || state.direction === 'ENCODE') return []
  const tslSet = new Set((props.tslProperties || []).map(p => p.identifier))
  return Object.keys(dryRun.result.parsedProperties || {}).filter(k => tslSet.has(k))
})

const formattedDryRunOutput = computed(() => {
  if (!dryRun.result?.success) return ''
  if (state.direction === 'ENCODE') {
    const raw = dryRun.result.encodedHex || ''
    const spaced = raw.replace(/(.{2})/g, '$1 ').trim()
    const out = {
      encodedHex: spaced,
      byteLength: dryRun.result.parsedProperties?.byteLength ?? (raw.length / 2)
    }
    if (dryRun.result.encodedText != null) out.encodedText = dryRun.result.encodedText
    return JSON.stringify(out, null, 2)
  }
  return JSON.stringify(dryRun.result.parsedProperties || {}, null, 2)
})

function luaCompletions(context) {
  const word = context.matchBefore(/[\w.]+/)
  if (!word || (word.from === word.to && !context.explicit)) return null
  const staticItems = [
    'bit.uint8', 'bit.int8', 'bit.uint16be', 'bit.uint16le', 'bit.int16be', 'bit.int16le',
    'bit.uint32be', 'bit.uint32le', 'bit.int32be', 'bit.int32le', 'bit.float32be', 'bit.float32le',
    'bit.float32badc', 'bit.float32cdab', 'bit.band', 'bit.bor', 'bit.bxor', 'bit.bnot',
    'bit.lshift', 'bit.rshift', 'bit.getbit', 'bit.crc16', 'bit.crc8', 'bit.tohex', 'bit.fromhex',
    'bit.packUint8', 'bit.packInt16be', 'bit.packUint16be', 'bit.packFloat32be',
    'string.sub', 'string.split', 'string.trim', 'string.find', 'string.format', 'string.upper', 'string.lower',
    'math.round', 'math.floor', 'math.ceil', 'math.abs', 'math.min', 'math.max',
    'table.insert', 'table.append', 'table.concat',
    'json.decode', 'json.encode', 'tonumber', 'tostring', 'pairs', 'ipairs', 'assert', 'error'
  ].map(label => ({ label, type: 'function' }))
  const propItems = (props.tslProperties || []).map(p => ({
    label: p.identifier,
    detail: p.name || '',
    type: 'property'
  }))
  return {
    from: word.from,
    options: [...propItems, ...staticItems]
  }
}

function setEditorCode(nextCode) {
  luaCode.value = nextCode
  if (cmView) {
    const cur = cmView.state.doc.toString()
    if (cur !== nextCode) {
      applyingExternalCode = true
      try {
        cmView.dispatch({
          changes: { from: 0, to: cmView.state.doc.length, insert: nextCode }
        })
      } finally {
        applyingExternalCode = false
      }
    }
  }
  if (props.embedded && nextCode !== props.modelValue) {
    emit('update:modelValue', nextCode)
  }
}

function mountCodeMirror() {
  if (!editorMountRef.value || cmView) return
  const cmState = EditorState.create({
    doc: luaCode.value,
    extensions: [
      lineNumbers(),
      highlightActiveLineGutter(),
      highlightActiveLine(),
      history(),
      bracketMatching(),
      luaLanguage,
      syntaxHighlighting(defaultHighlightStyle, { fallback: true }),
      oneDark,
      autocompletion({ override: [luaCompletions] }),
      keymap.of([...defaultKeymap, ...historyKeymap, ...completionKeymap, indentWithTab]),
      EditorView.updateListener.of(update => {
        if (update.docChanged && !applyingExternalCode) {
          luaCode.value = update.state.doc.toString()
          manualCodeDirty.value = true
          if (props.embedded && luaCode.value !== props.modelValue) {
            emit('update:modelValue', luaCode.value)
          }
        }
      }),
      EditorView.theme({
        '&': { height: '100%', fontSize: '13px', backgroundColor: '#0f172a' },
        '.cm-scroller': { fontFamily: "Consolas, 'JetBrains Mono', Monaco, monospace", lineHeight: '1.6', overflow: 'auto' },
        '.cm-gutters': { backgroundColor: '#0f172a', borderRight: '1px solid #1e293b', color: '#64748b' },
        '.cm-activeLine': { backgroundColor: 'rgba(59, 130, 246, 0.08)' },
        '.cm-activeLineGutter': { backgroundColor: 'rgba(59, 130, 246, 0.12)', color: '#93c5fd' }
      })
    ]
  })
  cmView = new EditorView({ state: cmState, parent: editorMountRef.value })
}

function onBlockMutated() {
  if (!manualCodeDirty.value) {
    setEditorCode(generateLuaFromBlocks(state))
  }
}

async function confirmOverwriteIfManual() {
  if (!manualCodeDirty.value) return true
  try {
    await ElMessageBox.confirm(
      '当前 Lua 代码已被手动修改，重新生成将覆盖手写内容，确定继续吗？',
      '覆盖确认',
      { type: 'warning', confirmButtonText: '覆盖生成', cancelButtonText: '取消' }
    )
    return true
  } catch {
    return false
  }
}

async function syncFromBlocks(explicit = false) {
  if (explicit && !(await confirmOverwriteIfManual())) return
  externalSample = null
  manualCodeDirty.value = false
  setEditorCode(generateLuaFromBlocks(state))
  if (explicit) ElMessage.success('已按可视化积木重新生成 Lua 代码')
}

async function switchDirection(dir) {
  if (state.direction === dir) return
  if (!(await confirmOverwriteIfManual())) return
  state.direction = dir
  externalSample = null
  manualCodeDirty.value = false
  setEditorCode(generateLuaFromBlocks(state))
  if (props.embedded) {
    emit('update:direction', dir === 'ENCODE' ? 'DOWNLINK' : 'UPLINK')
  }
  fillSampleInput()
  dryRun.result = null
}

async function onSelectPreset(presetKey) {
  if (!(await confirmOverwriteIfManual())) return
  applyLuaPreset(state, presetKey)
  externalSample = null
  manualCodeDirty.value = false
  setEditorCode(generateLuaFromBlocks(state))
  if (props.embedded) {
    const extDir = state.direction === 'ENCODE' ? 'DOWNLINK' : 'UPLINK'
    emit('update:direction', extDir)
    emit('preset-applied', { name: state.codecName, direction: extDir })
  }
  fillSampleInput()
  dryRun.result = null
}

function onSourceFormatChange(fmt) {
  if (state.sourceFormat === fmt) return
  state.sourceFormat = fmt
  externalSample = null
  state.blocks = [createExtractBlock(props.tslProperties?.[0] || null, fmt, [])]
  if (!manualCodeDirty.value) {
    setEditorCode(generateLuaFromBlocks(state))
  }
  fillSampleInput()
  dryRun.result = null
}

function onTargetFormatChange(fmt) {
  if (state.targetFormat === fmt) return
  state.targetFormat = fmt
  externalSample = null
  if (!manualCodeDirty.value) {
    setEditorCode(generateLuaFromBlocks(state))
  }
  fillSampleInput()
  dryRun.result = null
}

function onBlockFieldSelected(blk, val) {
  const matched = (props.tslProperties || []).find(p => p.identifier === val)
  if (matched) {
    blk.label = matched.name || matched.identifier
  }
  onBlockMutated()
}

function addExtractBlock(prop = null) {
  state.blocks.push(createExtractBlock(prop, state.sourceFormat, state.blocks))
  onBlockMutated()
}

function addConditionBlock() {
  state.blocks.push(createConditionBlock(state.blocks))
  onBlockMutated()
}

function addEncodeBlock(prop = null) {
  state.encodeBlocks.push(createEncodeBlock(prop, state.encodeBlocks))
  onBlockMutated()
}

function quickInsertProperty(prop) {
  if (state.direction === 'ENCODE') {
    addEncodeBlock(prop)
  } else {
    addExtractBlock(prop)
  }
}

function moveBlock(list, idx, delta) {
  const target = idx + delta
  if (target < 0 || target >= list.length) return
  const [item] = list.splice(idx, 1)
  list.splice(target, 0, item)
  onBlockMutated()
}

function removeBlock(list, idx) {
  list.splice(idx, 1)
  onBlockMutated()
}

function handleFormatCode() {
  setEditorCode(formatLuaCode(luaCode.value))
}

function insertSnippet(snippet) {
  if (!cmView) {
    setEditorCode(`${luaCode.value}\n${snippet}`)
    manualCodeDirty.value = true
    return
  }
  const sel = cmView.state.selection.main
  cmView.dispatch({
    changes: { from: sel.from, to: sel.to, insert: snippet },
    selection: { anchor: sel.from + snippet.length }
  })
  cmView.focus()
}

function fillSampleInput() {
  if (externalSample?.payload) {
    dryRun.payloadFormat = externalSample.format
    dryRun.payload = externalSample.payload
    return
  }
  const sample = buildSampleInputForState(state)
  dryRun.payloadFormat = sample.format
  dryRun.payload = sample.payload
}

async function runDryRun() {
  if (!props.productId) return
  if (!luaCode.value.trim()) {
    ElMessage.warning('请先编写或生成 Lua 脚本')
    return
  }
  if (!dryRun.payload.trim()) {
    ElMessage.warning('请输入试跑报文')
    return
  }
  dryRun.running = true
  try {
    const res = await dryRunIotCodec(props.productId, {
      codecType: 'SANDBOX_SCRIPT',
      direction: state.direction,
      scriptContent: luaCode.value,
      mappingJson: String(mappingJsonText.value || '{}').trim() || '{}',
      payloadFormat: state.direction === 'ENCODE' ? 'JSON' : dryRun.payloadFormat,
      payload: dryRun.payload
    })
    dryRun.result = res?.data || null
  } catch (err) {
    dryRun.result = { success: false, error: err?.response?.data?.msg || err?.message || String(err), elapsedMs: 0 }
  } finally {
    dryRun.running = false
  }
}

async function handleSaveCodec() {
  if (!props.productId) return
  if (!String(state.codecName || '').trim()) {
    ElMessage.warning('请填写解释器名称')
    return
  }
  if (!luaCode.value.trim()) {
    ElMessage.warning('Lua 脚本不能为空')
    return
  }
  const rawMapping = String(mappingJsonText.value || '{}').trim() || '{}'
  try {
    const parsed = JSON.parse(rawMapping)
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      ElMessage.warning('字段映射 JSON 必须是对象格式')
      return
    }
  } catch {
    ElMessage.warning('字段映射 JSON 格式不合法')
    return
  }
  saving.value = true
  try {
    await saveIotCodec(props.productId, {
      id: state.codecId || undefined,
      name: state.codecName.trim(),
      codecType: 'SANDBOX_SCRIPT',
      direction: state.direction === 'ENCODE' ? 'DOWNLINK' : 'UPLINK',
      scriptContent: luaCode.value,
      mappingJson: rawMapping,
      enabled: 1
    })
    ElMessage.success(state.codecId ? 'Lua 解释器已更新并设为生效' : 'Lua 解释器已保存并设为生效')
    markClean()
    emit('saved')
  } finally {
    saving.value = false
  }
}

function loadCodec(codec) {
  if (!codec) return
  state.codecId = codec.id || ''
  state.codecName = codec.name || 'Lua 解析规则'
  const dir = String(codec.direction || '').toUpperCase()
  state.direction = (dir === 'DOWNLINK' || dir === 'ENCODE') ? 'ENCODE' : 'DECODE'
  mappingJsonText.value = codec.mappingJson ? String(codec.mappingJson) : '{}'
  manualCodeDirty.value = true
  setEditorCode(codec.scriptContent || '')
  if (codec.samplePayload) {
    externalSample = {
      format: codec.sampleFormat || dryRun.payloadFormat || 'HEX',
      payload: codec.samplePayload
    }
  } else {
    externalSample = null
  }
  fillSampleInput()
  dryRun.result = null
  markClean()
}

defineExpose({ loadCodec, isDirty, markClean })

watch(() => props.modelValue, next => {
  if (props.embedded && typeof next === 'string' && next !== luaCode.value) {
    setEditorCode(next)
  }
})

watch(() => props.direction, next => {
  if (!props.embedded) return
  const mapped = normalizeInternalDirection(next)
  if (mapped !== state.direction) {
    state.direction = mapped
    fillSampleInput()
  }
})

watch(() => props.mappingJson, next => {
  if (!props.embedded) return
  const normalized = next || '{}'
  if (normalized !== mappingJsonText.value) {
    mappingJsonText.value = normalized
  }
})

watch(() => props.viewMode, () => {
  nextTick(() => cmView?.requestMeasure())
})

watch(() => [state.codecName, state.direction, luaCode.value, mappingJsonText.value], () => {
  emit('dirty-change', isDirty())
})

watch(() => props.productId, () => {
  state.codecId = ''
  if (!props.embedded) {
    mappingJsonText.value = '{}'
  }
  selectedEncodeServiceId.value = ''
  dryRun.result = null
  markClean()
})

onMounted(() => {
  if (props.embedded) {
    if (props.sampleHint?.payload) {
      externalSample = {
        format: props.sampleHint.format || 'HEX',
        payload: props.sampleHint.payload
      }
      fillSampleInput()
    }
    if (!String(props.modelValue || '').trim()) {
      emit('update:modelValue', luaCode.value)
    }
  }
  mountCodeMirror()
  markClean()
})

onBeforeUnmount(() => {
  if (cmView) {
    cmView.destroy()
    cmView = null
  }
})
</script>

<style scoped>
.lua-ve {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-width: 0;
}

.lua-ve-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}

.lua-ve-toolbar-left,
.lua-ve-toolbar-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.lua-seg-toggle {
  display: inline-flex;
  align-items: center;
  padding: 2px;
  background: #f1f5f9;
  border-radius: 999px;
  border: 1px solid #e2e8f0;
}

.lua-seg-btn {
  border: none;
  background: transparent;
  color: #475569;
  font-size: 12px;
  font-weight: 500;
  padding: 5px 12px;
  border-radius: 999px;
  cursor: pointer;
  white-space: nowrap;
  transition: all 0.15s ease;
}

.lua-seg-btn.is-active {
  background: #2468f2;
  color: #ffffff;
  box-shadow: 0 2px 6px rgba(36, 104, 242, 0.22);
}

.lua-name-input {
  width: 210px;
}

.lua-preset-opt {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.lua-preset-badge {
  font-size: 11px;
  padding: 1px 6px;
  border-radius: 4px;
  font-weight: 600;
}

.lua-preset-badge.is-dec {
  background: #e8f1ff;
  color: #2468f2;
}

.lua-preset-badge.is-enc {
  background: #f3e8ff;
  color: #7e22ce;
}

.lua-ve-split {
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(0, 0.95fr);
  gap: 12px;
  align-items: stretch;
  min-width: 0;
}

@media (max-width: 1120px) {
  .lua-ve-split {
    grid-template-columns: 1fr;
  }
}

.lua-panel {
  border: 1px solid #e6ecf5;
  border-radius: 10px;
  background: #ffffff;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.lua-builder-panel {
  padding: 12px 14px;
  gap: 10px;
}

.lua-panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.lua-panel-title {
  font-size: 13px;
  font-weight: 600;
  color: #1e293b;
}

.lua-editing-badge {
  font-size: 11px;
  padding: 2px 7px;
  border-radius: 999px;
  background: #fef3c7;
  color: #92400e;
}

.lua-source-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  padding: 6px 8px;
  background: #f8fafc;
  border: 1px solid #eef2f7;
  border-radius: 8px;
}

.lua-mini-pills {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
}

.lua-mini-pill {
  border: 1px solid transparent;
  background: transparent;
  color: #64748b;
  font-size: 12px;
  font-weight: 500;
  padding: 3px 9px;
  border-radius: 6px;
  cursor: pointer;
  white-space: nowrap;
}

.lua-mini-pill.is-active {
  background: #2468f2;
  color: #ffffff;
}

.lua-frame-opts {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.lua-opt-label {
  font-size: 12px;
  color: #64748b;
}

.lua-header-input {
  width: 72px;
}

.lua-blocks-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 420px;
  overflow-y: auto;
  padding-right: 2px;
}

.lua-blocks-empty {
  border: 1px dashed #cbd5e1;
  border-radius: 8px;
  padding: 18px 12px;
  text-align: center;
  font-size: 12px;
  color: #94a3b8;
  background: #f8fafc;
}

.lua-block-card {
  border: 1px solid #e6ecf5;
  border-radius: 8px;
  padding: 8px 10px;
  background: #fafcff;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.lua-block-card.is-cond {
  background: #fffdf5;
  border-color: #fde68a;
}

.lua-block-row,
.lua-block-subrow {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.lua-blk-tag {
  font-size: 11px;
  font-weight: 600;
  padding: 2px 6px;
  border-radius: 5px;
  white-space: nowrap;
}

.lua-blk-tag.is-blue {
  background: #e8f1ff;
  color: #2468f2;
}

.lua-blk-tag.is-amber {
  background: #fef3c7;
  color: #b45309;
}

.lua-blk-tag.is-purple {
  background: #f3e8ff;
  color: #7e22ce;
}

.lua-field-select {
  width: 146px;
}

.lua-type-select {
  width: 138px;
}

.lua-type-select-sm {
  width: 78px;
}

.lua-path-input {
  width: 145px;
}

.lua-inline-kv {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: #64748b;
}

.lua-num-xs {
  width: 68px;
}

.lua-num-sm {
  width: 76px;
}

.lua-num-scale {
  width: 88px;
}

.lua-sub-label {
  font-size: 12px;
  color: #64748b;
}

.lua-cond-field {
  width: 96px;
}

.lua-cond-op {
  width: 64px;
}

.lua-cond-val {
  width: 58px;
}

.lua-blk-ops {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 2px;
}

.lua-op-btn {
  width: 22px;
  height: 22px;
  border: none;
  background: transparent;
  color: #64748b;
  border-radius: 4px;
  cursor: pointer;
  font-size: 12px;
  line-height: 1;
}

.lua-op-btn:hover:not(:disabled) {
  background: #e8f1ff;
  color: #2468f2;
}

.lua-op-btn.is-danger:hover:not(:disabled) {
  background: #fee2e2;
  color: #ef4444;
}

.lua-op-btn:disabled {
  opacity: 0.35;
  cursor: not-allowed;
}

.lua-add-bar {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 8px;
}

.lua-add-dashed {
  height: 32px;
  border: 1px dashed #93c5fd;
  background: #f5f9ff;
  color: #2468f2;
  border-radius: 7px;
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  transition: all 0.15s ease;
}

.lua-add-dashed:hover {
  border-color: #2468f2;
  background: #e8f1ff;
}

.lua-tsl-chips {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  padding-top: 2px;
}

.lua-tsl-chips-label {
  font-size: 12px;
  color: #94a3b8;
}

.lua-tsl-chip {
  border: 1px solid #e2e8f0;
  background: #f8fafc;
  color: #475569;
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 999px;
  cursor: pointer;
}

.lua-tsl-chip:hover {
  border-color: #2468f2;
  color: #2468f2;
  background: #eef4ff;
}

.lua-code-panel {
  background: #0f172a;
  border-color: #1e293b;
  min-height: 420px;
}

.lua-code-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  padding: 8px 12px;
  background: #1e293b;
  border-bottom: 1px solid #334155;
}

.lua-code-head-left,
.lua-code-head-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.lua-code-title {
  font-size: 12px;
  font-weight: 600;
  color: #f8fafc;
}

.lua-sig-badge {
  font-size: 11px;
  color: #93c5fd;
  background: rgba(37, 99, 235, 0.2);
  padding: 2px 6px;
  border-radius: 4px;
  font-family: Consolas, monospace;
}

.lua-sync-pill {
  font-size: 11px;
  padding: 2px 7px;
  border-radius: 999px;
}

.lua-sync-pill.is-synced {
  background: rgba(16, 185, 129, 0.18);
  color: #6ee7b7;
}

.lua-sync-pill.is-manual {
  background: rgba(245, 158, 11, 0.2);
  color: #fcd34d;
}

.lua-code-tool-btn {
  border: 1px solid #475569;
  background: #0f172a;
  color: #e2e8f0;
  font-size: 11px;
  padding: 3px 9px;
  border-radius: 5px;
  cursor: pointer;
}

.lua-code-tool-btn:hover {
  border-color: #60a5fa;
  color: #ffffff;
}

.lua-snippet-label code {
  color: #64748b;
  font-size: 11px;
}

.lua-cm-host {
  flex: 1;
  width: 100%;
  min-width: 0;
  min-height: 360px;
  max-height: 500px;
  overflow: hidden;
}

.lua-cm-host :deep(.cm-editor) {
  width: 100%;
  max-width: 100%;
  background-color: #0f172a;
}

.lua-cm-host :deep(.cm-gutters) {
  background-color: #0f172a;
  border-right-color: #1e293b;
}

.lua-cm-host :deep(.cm-scroller) {
  overflow: auto;
}

.lua-dryrun-bar {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 12px;
  padding: 12px 14px;
  border: 1px solid #e6ecf5;
  border-radius: 10px;
  background: #f8fafd;
}

@media (max-width: 1100px) {
  .lua-dryrun-bar {
    grid-template-columns: 1fr;
  }
}

.lua-dryrun-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
  flex-wrap: wrap;
}

.lua-dryrun-input-row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.lua-dryrun-input {
  flex: 1;
  font-family: Consolas, monospace;
}

.lua-dryrun-right {
  border-left: 1px solid #e2e8f0;
  padding-left: 12px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

@media (max-width: 1100px) {
  .lua-dryrun-right {
    border-left: none;
    border-top: 1px solid #e2e8f0;
    padding-left: 0;
    padding-top: 10px;
  }
}

.lua-dryrun-placeholder {
  font-size: 12px;
  color: #94a3b8;
  display: flex;
  align-items: center;
  height: 100%;
}

.lua-result-head {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.lua-result-pill {
  font-size: 11px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 999px;
}

.lua-result-pill.is-ok {
  background: #dcfce7;
  color: #15803d;
}

.lua-result-pill.is-err {
  background: #fee2e2;
  color: #b91c1c;
}

.lua-match-chip {
  font-size: 11px;
  padding: 1px 6px;
  border-radius: 4px;
  background: #e8f1ff;
  color: #2468f2;
}

.lua-result-pre {
  margin: 0;
  padding: 8px 10px;
  border-radius: 6px;
  background: #ffffff;
  border: 1px solid #e2e8f0;
  font-family: Consolas, monospace;
  font-size: 12px;
  color: #0f172a;
  max-height: 110px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
}

.lua-result-err {
  padding: 8px 10px;
  border-radius: 6px;
  background: #fef2f2;
  border: 1px solid #fecaca;
  color: #b91c1c;
  font-size: 12px;
}

.lua-ve.is-embedded.is-code-mode {
  gap: 0;
  border: 1px solid #dbe3ef;
  border-radius: 8px;
  overflow: hidden;
  background: #ffffff;
}

.lua-ve-embedded-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  padding: 8px 12px;
  background: #f8fafc;
  border-bottom: 1px solid #e2e8f0;
}

.lua-ve-embedded-bar.is-visual {
  border: 1px solid #e6ecf5;
  border-radius: 8px;
}

.lua-seg-sub .lua-seg-btn {
  padding: 4px 10px;
}

.lua-bar-btn {
  height: 28px;
  padding: 0 11px;
  border: 1px solid #dbe3ef;
  border-radius: 6px;
  background: #ffffff;
  color: #334155;
  font-size: 12px;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  cursor: pointer;
  white-space: nowrap;
  transition: all 0.15s ease;
}

.lua-bar-btn:hover {
  border-color: #93c5fd;
  color: #2468f2;
  background: #f0f6ff;
}

.lua-bar-btn.is-active-tool {
  border-color: #2468f2;
  background: #e8f1ff;
  color: #2468f2;
}

.lua-bar-caret {
  font-size: 10px;
  color: #64748b;
}

.lua-ve-split.is-code-only {
  grid-template-columns: 1fr;
}

.lua-ve-split.is-code-only .lua-code-panel {
  border: none;
  border-radius: 0;
  min-height: clamp(320px, 44vh, 420px);
}

.lua-ve-split.is-code-only .lua-cm-host {
  min-height: clamp(320px, 44vh, 420px);
  height: clamp(320px, 44vh, 420px);
  max-height: 420px;
}

.lua-ve.is-embedded:not(.is-code-mode) .lua-ve-split {
  grid-template-columns: minmax(0, 1.08fr) minmax(0, 0.92fr);
}

@media (max-width: 1120px) {
  .lua-ve.is-embedded:not(.is-code-mode) .lua-ve-split {
    grid-template-columns: 1fr;
  }
}

.lua-ve.is-embedded:not(.is-code-mode) .lua-blocks-list {
  max-height: clamp(230px, 34vh, 360px);
}

.lua-ve.is-embedded:not(.is-code-mode) .lua-code-panel {
  min-height: clamp(280px, 40vh, 420px);
}

.lua-ve.is-embedded:not(.is-code-mode) .lua-cm-host {
  min-height: clamp(240px, 34vh, 380px);
  max-height: 420px;
}

.lua-ve.is-embedded.is-code-mode .lua-dryrun-bar {
  border: none;
  border-top: 1px solid #e2e8f0;
  border-radius: 0;
}
</style>
