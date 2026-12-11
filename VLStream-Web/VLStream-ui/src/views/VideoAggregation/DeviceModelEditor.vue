<template>
  <div v-loading="loading" class="pro-page">
    <div class="pro-surface">
      <!-- Top Breadcrumb + Version + Publish Bar -->
      <div class="dme-topbar">
        <div class="pro-section-title">
          <el-button link class="crumb-link" @click="router.push('/device-models')">
            {{ $tp('设备模型') }}
          </el-button>
          <span class="crumb-sep">/</span>
          <span>{{ $tp('编辑模型') }}</span>
          <span v-if="product.name" class="crumb-model-name">· {{ product.name }}</span>
          <span class="pro-status-pill" :class="product.publishedVersion > 0 ? 'is-green' : 'is-gray'">
            {{ product.publishedVersion > 0 ? `v${product.publishedVersion} ${$tp('已发布')}` : $tp('草稿') }}
          </span>
        </div>
        <div class="pro-toolbar-right">
          <el-button class="pro-btn-soft" @click="saveAllDraft">{{ $tp('保存草稿') }}</el-button>
          <el-button class="pro-btn-primary" @click="handlePublish">{{ $tp('发布版本') }}</el-button>
        </div>
      </div>

      <!-- 5 MasterGo Top Underline Tabs -->
      <div class="pro-underline-tabs">
        <button
          v-for="tab in editorTabs"
          :key="tab.key"
          type="button"
          class="pro-underline-tab"
          :class="{ 'is-active': activeTab === tab.key }"
          @click="activeTab = tab.key"
        >
          {{ $tp(tab.label) }}
        </button>
      </div>

      <!-- TAB 1: 详情 -->
      <div v-show="activeTab === 'info'" class="tab-panel">
        <el-form label-width="110px" class="info-form">
          <el-form-item :label="$tp('介绍图')">
            <div class="field-block">
              <div class="pro-upload-grid">
                <div
                  v-for="(img, idx) in coverImages"
                  :key="`cover-${idx}`"
                  class="pro-upload-tile"
                >
                  <img :src="img" alt="cover" />
                  <button
                    type="button"
                    class="pro-upload-remove"
                    :title="$tp('删除')"
                    @click.stop="removeCoverImage(idx)"
                  >
                    ×
                  </button>
                </div>
                <div
                  v-for="slotIdx in emptyCoverSlots"
                  :key="`slot-${slotIdx}`"
                  class="pro-upload-tile"
                  @click="triggerCoverUpload"
                >
                  <el-icon :size="22" color="#94a3b8"><Plus /></el-icon>
                </div>
              </div>
              <input
                ref="coverInputRef"
                type="file"
                accept="image/jpeg,image/png"
                style="display: none"
                @change="onCoverFileSelected"
              />
              <div class="hint-caption">
                {{ $tp('支持 JPG / JPEG / PNG 格式，建议尺寸 800x600，大小不超过 5MB') }}
              </div>
            </div>
          </el-form-item>

          <el-form-item :label="$tp('物模型名称')" required>
            <el-input
              v-model="product.name"
              :placeholder="$tp('请输入模型名称')"
              style="max-width: 460px"
            />
          </el-form-item>

          <el-form-item :label="$tp('模型规格')">
            <div class="meta-row">
              <el-input
                v-model="product.vendor"
                :placeholder="$tp('厂商')"
                style="width: 180px"
              />
              <el-select v-model="product.nodeType" :placeholder="$tp('节点类型')" style="width: 150px">
                <el-option :label="$tp('联网主设备')" value="DIRECT" />
                <el-option :label="$tp('网关主设备')" value="GATEWAY" />
                <el-option :label="$tp('子设备')" value="SUB_DEVICE" />
              </el-select>
              <el-select v-model="product.protocolType" :placeholder="$tp('接入协议')" style="width: 170px">
                <el-option
                  v-for="opt in PROTOCOL_OPTIONS"
                  :key="opt.value"
                  :label="$tp(opt.label)"
                  :value="opt.value"
                />
              </el-select>
            </div>
          </el-form-item>

          <el-form-item :label="$tp('设备图标')">
            <div class="field-block">
              <div class="icon-upload-row">
                <div class="pro-upload-tile" @click="triggerIconUpload">
                  <img v-if="isImageUrl(product.iconUrl)" :src="product.iconUrl" alt="icon" />
                  <el-icon v-else-if="product.iconUrl" :size="28" color="#2468f2">
                    <component :is="resolveIconComp(product.iconUrl)" />
                  </el-icon>
                  <el-icon v-else :size="22" color="#94a3b8"><Plus /></el-icon>
                  <button
                    v-if="product.iconUrl"
                    type="button"
                    class="pro-upload-remove"
                    :title="$tp('删除')"
                    @click.stop="product.iconUrl = ''"
                  >
                    ×
                  </button>
                </div>
                <el-button class="pro-btn-soft" @click="iconLibraryDialog.visible = true">
                  <el-icon><Grid /></el-icon>
                  <span>{{ $tp('从图标库选择') }}</span>
                </el-button>
                <button
                  type="button"
                  class="pro-ai-btn"
                  :title="$tp('AI 智能推荐图标')"
                  @click="handleAiPickIcon"
                >
                  <oort-svg-icon width="14" height="14" name="ai" />
                  <span>AI</span>
                </button>
                <input
                  ref="iconInputRef"
                  type="file"
                  accept="image/jpeg,image/png"
                  style="display: none"
                  @change="onIconFileSelected"
                />
              </div>
              <div class="hint-caption">{{ $tp('建议上传48*48尺寸大小的png、jpg图片') }}</div>
            </div>
          </el-form-item>

          <el-form-item :label="$tp('简介')">
            <div class="pro-ai-field-wrap" style="max-width: 760px">
              <div class="pro-ai-field-main">
                <el-input
                  v-model="product.description"
                  type="textarea"
                  :rows="4"
                  maxlength="500"
                  show-word-limit
                  :placeholder="$tp('请输入简介')"
                />
              </div>
              <button
                type="button"
                class="pro-ai-btn"
                :disabled="aiGeneratingSummary"
                :title="$tp('点击使用 OortCloud AI 一键生成描述')"
                @click="handleGenerateDetailSummary"
              >
                <el-icon v-if="aiGeneratingSummary" class="is-loading"><Loading /></el-icon>
                <oort-svg-icon v-else width="14" height="14" name="ai" />
                <span>{{ aiGeneratingSummary ? $tp('生成中') : 'AI' }}</span>
              </button>
            </div>
            <div class="pro-phrase-bar">
              <CommonExpressions :content="(product.description || '').slice(0, 200)" @selectContent="onSelectDetailPhrase" />
            </div>
          </el-form-item>

          <el-form-item :label="$tp('详细介绍')">
            <div class="pro-rich-editor" style="width: 100%; max-width: 960px">
              <div class="pro-rich-toolbar">
                <button type="button" class="pro-rich-tool-btn" :title="$tp('撤销')" @click="undoDetailHtml">↶</button>
                <button type="button" class="pro-rich-tool-btn" :title="$tp('重做')" @click="redoDetailHtml">↷</button>
                <span class="rich-sep" />
                <button type="button" class="pro-rich-tool-btn" @click="appendDetailSnippet('**加粗重点**')">B</button>
                <button type="button" class="pro-rich-tool-btn" @click="appendDetailSnippet('*斜体说明*')"><i>I</i></button>
                <button type="button" class="pro-rich-tool-btn" @click="appendDetailSnippet('<u>下划线</u>')"><u>U</u></button>
                <button type="button" class="pro-rich-tool-btn" @click="appendDetailSnippet('~~标注~~')"><s>S</s></button>
                <span class="rich-sep" />
                <button type="button" class="pro-rich-tool-btn" @click="appendDetailSnippet('\n## 接入说明\n')">H2</button>
                <button type="button" class="pro-rich-tool-btn" @click="appendDetailSnippet('\n- 支持 VLStream MQTT 协议上报与远程控制\n')">• List</button>
                <button type="button" class="pro-rich-tool-btn" @click="appendDetailSnippet('[对接文档](https://vls.oortcloudsmart.com)')">🔗</button>
                <button type="button" class="pro-rich-tool-btn" @click="appendDetailSnippet('\n`温度 / 湿度 / 设备状态`\n')">&lt;/&gt;</button>
                <button type="button" class="pro-rich-tool-btn" @click="clearDetailHtml">{{ $tp('清空') }}</button>
              </div>
              <el-input
                v-model="product.detailHtml"
                type="textarea"
                :rows="7"
                :placeholder="$tp('请输入详细介绍或接入说明')"
              />
            </div>
          </el-form-item>
        </el-form>

        <div class="info-footer">
          <el-button class="pro-btn-cancel" @click="router.push('/device-models')">{{ $tp('取消') }}</el-button>
          <el-button class="pro-btn-confirm" @click="saveProductInfo">{{ $tp('确定') }}</el-button>
        </div>
      </div>

      <!-- TAB 2: 创建主表 (Schema 驱动物模型 TSL + 视图卡片) -->
      <div v-show="activeTab === 'tsl'" class="tab-panel">
        <div class="trait-bar">
          <span class="trait-label">{{ $tp('预置能力') }}：</span>
          <el-checkbox-group v-model="selectedTraits" @change="onTraitsChanged">
            <el-checkbox v-for="t in allTraits" :key="t.traitCode" :value="t.traitCode">
              {{ t.name }}
            </el-checkbox>
          </el-checkbox-group>
        </div>

        <div class="pro-section-title" style="margin-bottom: 12px">{{ $tp('主表') }}</div>

        <div class="pro-toolbar">
          <div class="pro-toolbar-left">
            <el-button class="pro-btn-primary" @click="openPropDialog()">
              <el-icon><Plus /></el-icon>
              <span>{{ $tp('新增属性') }}</span>
            </el-button>
            <el-popover
              v-model:visible="aiTslPopoverVisible"
              placement="bottom-start"
              :width="400"
              trigger="click"
              popper-class="ai-tsl-popover"
            >
              <template #reference>
                <button
                  type="button"
                  class="pro-btn-ai-magic"
                  :disabled="aiGeneratingTsl"
                >
                  <el-icon v-if="aiGeneratingTsl" class="is-loading"><Loading /></el-icon>
                  <oort-svg-icon v-else width="14" height="14" name="ai" />
                  <span>{{ aiGeneratingTsl ? $tp('生成中') : $tp('AI 一键生成字段') }}</span>
                </button>
              </template>
              <div class="ai-tsl-pop-body">
                <div class="ai-tsl-pop-head">
                  <oort-svg-icon width="16" height="16" name="ai" />
                  <span>{{ $tp('AI 一键生成物模型') }}</span>
                </div>
                <p class="ai-tsl-pop-desc">
                  {{ $tp('根据设备名称、协议、预置能力与介绍自动生成全套主表属性、告警事件与控制指令，写入后可随时微调或删除不需要的字段。') }}
                </p>
                <div class="ai-tsl-pop-field">
                  <label>{{ $tp('补充说明（选填）') }}</label>
                  <el-input
                    v-model="aiTslForm.userHint"
                    type="textarea"
                    :rows="3"
                    maxlength="300"
                    show-word-limit
                    :placeholder="$tp('例如：这是配电柜红外测温传感器，需要A/B/C三相温度、报警阈值下发与本地蜂鸣器开关')"
                  />
                </div>
                <div class="ai-tsl-pop-field">
                  <label>{{ $tp('写入模式') }}</label>
                  <el-radio-group v-model="aiTslForm.mode" size="small">
                    <el-radio-button value="MERGE">{{ $tp('增量补全（推荐）') }}</el-radio-button>
                    <el-radio-button value="REPLACE">{{ $tp('覆盖重建') }}</el-radio-button>
                  </el-radio-group>
                </div>
                <div class="ai-tsl-pop-actions">
                  <el-button size="small" class="pro-btn-cancel" @click="aiTslPopoverVisible = false">{{ $tp('取消') }}</el-button>
                  <el-button size="small" class="pro-btn-confirm" :loading="aiGeneratingTsl" @click="submitManualAiTsl">
                    {{ $tp('立即生成并写入草稿') }}
                  </el-button>
                </div>
              </div>
            </el-popover>
            <div class="pro-pill-group">
              <button type="button" class="pro-pill-item" @click="openEventDialog()">
                {{ $tp('新增事件') }}
              </button>
              <span class="pro-pill-divider" />
              <button
                type="button"
                class="pro-pill-item"
                :disabled="!selectedPropRows.length"
                @click="duplicateSelectedProps"
              >
                {{ $tp('复制') }}
              </button>
              <span class="pro-pill-divider" />
              <button type="button" class="pro-pill-item" @click="saveAllDraft">
                {{ $tp('保存草稿') }}
              </button>
              <span class="pro-pill-divider" />
              <button
                type="button"
                class="pro-pill-item"
                :disabled="!selectedPropRows.length"
                @click="deleteSelectedProps"
              >
                {{ $tp('删除') }}
              </button>
            </div>
          </div>
          <div class="pro-toolbar-right">
            <el-input
              v-model="propKeyword"
              class="pro-search-pill"
              clearable
              :placeholder="$tp('搜索属性名称 / 标识符')"
            >
              <template #prefix><el-icon><Search /></el-icon></template>
            </el-input>
            <el-button class="pro-icon-btn" :title="$tp('刷新')" @click="loadAll">
              <el-icon><RefreshRight /></el-icon>
            </el-button>
          </div>
        </div>

        <div v-if="aiGeneratingTsl" class="ai-tsl-banner is-loading-state">
          <div class="ai-tsl-banner-main">
            <el-icon class="is-loading"><Loading /></el-icon>
            <span>{{ $tp('OortCloud AI 正在生成全套物模型字段（属性 / 事件 / 控制指令）…') }}</span>
          </div>
        </div>
        <div v-else-if="aiTslError" class="ai-tsl-banner is-error-state">
          <div class="ai-tsl-banner-main">
            <span class="ai-banner-dot is-warn" />
            <span>{{ $tp('生成失败') }}：{{ aiTslError }}</span>
          </div>
          <div class="ai-tsl-banner-actions">
            <el-button link type="primary" size="small" @click="runAiGenerateTsl({ mode: 'MERGE', userHint: aiTslForm.userHint, auto: false })">
              {{ $tp('重试生成') }}
            </el-button>
            <button type="button" class="ai-banner-close" aria-label="close" @click="aiTslError = ''">×</button>
          </div>
        </div>
        <div v-else-if="aiTslFeedback" class="ai-tsl-banner is-success-state">
          <div class="ai-tsl-banner-main">
            <span class="ai-banner-dot is-ok" />
            <div class="ai-tsl-banner-copy">
              <div class="ai-tsl-banner-title">
                <strong>{{ $tp('AI 已自动生成物模型字段') }}</strong>
                <span class="ai-count-chip">+{{ aiTslFeedback.addedProperties }} {{ $tp('属性') }}</span>
                <span class="ai-count-chip">+{{ aiTslFeedback.addedEvents }} {{ $tp('事件') }}</span>
                <span class="ai-count-chip">+{{ aiTslFeedback.addedServices }} {{ $tp('控制指令') }}</span>
                <span v-if="aiTslFeedback.summary" class="ai-summary-inline">· {{ aiTslFeedback.summary }}</span>
              </div>
              <div class="ai-tsl-banner-sub">{{ $tp('提示：直接勾选多余字段点顶部「删除」或行尾删除即可微调。') }}</div>
            </div>
          </div>
          <div class="ai-tsl-banner-actions">
            <el-button v-if="aiTslUndoSnapshot" link type="warning" size="small" @click="undoAiGenerateTsl">
              {{ $tp('撤销本次 AI 生成') }}
            </el-button>
            <button type="button" class="ai-banner-close" aria-label="close" @click="aiTslFeedback = null">×</button>
          </div>
        </div>

        <el-table
          :data="filteredProperties"
          class="pro-table"
          @selection-change="onPropSelectionChange"
        >
          <el-table-column type="selection" width="46" />
          <el-table-column type="index" :label="$tp('序号')" width="68" />
          <el-table-column prop="identifier" :label="$tp('标识符')" min-width="150" />
          <el-table-column prop="name" :label="$tp('属性名称')" min-width="160" />
          <el-table-column prop="dataType" :label="$tp('数据类型')" width="130">
            <template #default="{ row }">
              <span class="pro-status-pill is-blue" :title="row.dataType">{{ $tp(formatDataType(row.dataType)) }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="accessMode" :label="$tp('读写权限')" width="110">
            <template #default="{ row }">
              <span class="pro-status-pill" :class="row.accessMode === 'rw' ? 'is-green' : 'is-gray'">
                {{ $tp(formatAccessMode(row.accessMode)) }}
              </span>
            </template>
          </el-table-column>
          <el-table-column :label="$tp('取值范围 / 单位')" min-width="160">
            <template #default="{ row }">
              {{ row.specs?.min ?? '-' }} ~ {{ row.specs?.max ?? '-' }} {{ row.specs?.unit || '' }}
            </template>
          </el-table-column>
          <el-table-column :label="$tp('操作')" width="140" align="right">
            <template #default="{ row, $index }">
              <div class="pro-row-actions">
                <el-button link type="primary" @click="openPropDialog(row, findPropIndex(row))">
                  <el-icon><EditPen /></el-icon>
                </el-button>
                <el-button link type="danger" @click="tsl.properties.splice(findPropIndex(row, $index), 1)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>

        <div class="pro-toolbar" style="margin-top: 22px">
          <div class="pro-section-title">{{ $tp('事件定义') }}</div>
          <el-button class="pro-btn-soft" size="small" @click="openEventDialog">
            <el-icon><Plus /></el-icon>
            <span>{{ $tp('新增事件') }}</span>
          </el-button>
        </div>

        <el-table :data="tsl.events" class="pro-table">
          <el-table-column type="index" :label="$tp('序号')" width="68" />
          <el-table-column prop="identifier" :label="$tp('标识符')" min-width="180" />
          <el-table-column prop="name" :label="$tp('事件名称')" min-width="200" />
          <el-table-column prop="level" :label="$tp('事件级别')" width="140">
            <template #default="{ row }">
              <span class="pro-status-pill" :class="row.level === 'error' ? 'is-red' : (row.level === 'alert' ? 'is-amber' : 'is-blue')">
                {{ row.level }}
              </span>
            </template>
          </el-table-column>
          <el-table-column :label="$tp('操作')" width="100" align="right">
            <template #default="{ $index }">
              <el-button link type="danger" @click="tsl.events.splice($index, 1)">
                <el-icon><Delete /></el-icon>
              </el-button>
            </template>
          </el-table-column>
        </el-table>

        <!-- MasterGo 界面 Section (Schema-Driven Views) -->
        <div class="pro-section-title" style="margin-top: 26px; margin-bottom: 12px">{{ $tp('界面') }}</div>
        <div class="views-subtitle">{{ $tp('默认界面') }}</div>
        <div class="pro-view-cards">
          <div v-for="card in defaultSchemaViews" :key="card.key" class="pro-view-card is-default">
            <div class="view-card-top">
              <div>
                <div class="view-card-title">{{ $tp(card.title) }}</div>
                <div class="view-card-sub">{{ $tp(card.sub) }}</div>
              </div>
              <el-dropdown trigger="click" @command="cmd => handleViewCardAction(cmd, card)">
                <el-button link style="color: #ffffff; padding: 0" @click.stop>•••</el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item command="preview">{{ $tp('预览设备详情') }}</el-dropdown-item>
                    <el-dropdown-item command="json">{{ $tp('查看模型配置') }}</el-dropdown-item>
                    <el-dropdown-item command="export">{{ $tp('导出界面 (JSON)') }}</el-dropdown-item>
                    <el-dropdown-item command="toggleDefault">{{ $tp('取消默认界面') }}</el-dropdown-item>
                    <el-dropdown-item command="meta">{{ $tp('界面属性') }}</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
            <div class="view-card-foot">
              <span :title="product.createBy || 'system'">{{ product.createBy || 'system' }}</span>
              <span>{{ formatShortDate(product.updateTime || product.createTime) }}</span>
            </div>
          </div>
        </div>

        <div class="views-subtitle" style="margin-top: 16px">{{ $tp('全部界面') }}</div>
        <div class="pro-view-cards">
          <div
            v-for="card in secondarySchemaViews"
            :key="card.key"
            class="pro-view-card is-secondary"
            @click="handleSecondaryViewClick(card)"
          >
            <div class="view-card-top">
              <div>
                <div class="view-card-title">{{ $tp(card.title) }}</div>
                <div class="view-card-sub muted">{{ $tp(card.sub) }}</div>
              </div>
              <el-dropdown trigger="click" @command="cmd => handleViewCardAction(cmd, card)">
                <el-button link style="color: #64748b; padding: 0" @click.stop>•••</el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item command="preview">{{ $tp('预览设备详情') }}</el-dropdown-item>
                    <el-dropdown-item command="export">{{ $tp('导出界面 (JSON)') }}</el-dropdown-item>
                    <el-dropdown-item command="toggleDefault">{{ $tp('设为默认界面') }}</el-dropdown-item>
                    <el-dropdown-item command="meta">{{ $tp('界面属性') }}</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
            <div class="view-card-foot muted">
              <span :title="product.productKey">{{ product.productKey }}</span>
              <span>{{ $tp('版本') }} v{{ product.publishedVersion || 1 }}</span>
            </div>
          </div>
        </div>
      </div>

      <!-- TAB 3: 创建状态表 (数字影子) -->
      <div v-show="activeTab === 'shadow'" class="tab-panel">
        <div class="notice-banner">
          {{ $tp('状态表根据主表属性自动生成，自动记录设备最新上报值与平台下发期望值，无需手动建表。') }}
        </div>
        <div class="shadow-grid">
          <div>
            <div class="pro-section-title" style="margin-bottom: 12px">{{ $tp('状态字段映射') }}</div>
            <el-table :data="tsl.properties" class="pro-table">
              <el-table-column prop="identifier" :label="$tp('属性标识')" min-width="140" />
              <el-table-column prop="name" :label="$tp('名称')" min-width="140" />
              <el-table-column :label="$tp('状态同步方式')" min-width="170">
                <template #default="{ row }">
                  <span class="pro-status-pill" :class="row.accessMode === 'rw' ? 'is-green' : 'is-blue'">
                    {{ row.accessMode === 'rw' ? $tp('上报 + 远程可改') : $tp('仅设备上报') }}
                  </span>
                </template>
              </el-table-column>
            </el-table>
          </div>
          <div>
            <div class="pro-toolbar">
              <div class="pro-section-title">{{ $tp('状态数据结构预览') }}</div>
              <el-button class="pro-btn-soft" size="small" @click="copyText(shadowSchemaPreview)">
                {{ $tp('复制 JSON') }}
              </el-button>
            </div>
            <pre class="pro-dark-terminal" style="min-height: 280px">{{ shadowSchemaPreview }}</pre>
          </div>
        </div>
      </div>

      <!-- TAB 4: 控制面板 -->
      <div v-show="activeTab === 'control'" class="tab-panel">
        <div class="pro-toolbar">
          <div class="pro-section-title">{{ $tp('控制指令定义') }}</div>
          <el-button class="pro-btn-primary" @click="openServiceDialog">
            <el-icon><Plus /></el-icon>
            <span>{{ $tp('新增指令') }}</span>
          </el-button>
        </div>

        <el-table :data="tsl.services" class="pro-table">
          <el-table-column prop="identifier" :label="$tp('指令标识')" min-width="180" />
          <el-table-column prop="name" :label="$tp('指令名称')" min-width="200" />
          <el-table-column prop="callType" :label="$tp('调用方式')" width="130">
            <template #default="{ row }">
              <span class="pro-status-pill is-blue">{{ $tp(formatCallType(row.callType)) }}</span>
            </template>
          </el-table-column>
          <el-table-column :label="$tp('输入参数')" min-width="180">
            <template #default="{ row }">
              {{ row.inputParams?.length ? row.inputParams.map(p => p.name || p.identifier).join(', ') : $tp('无参数') }}
            </template>
          </el-table-column>
          <el-table-column :label="$tp('操作')" width="100" align="right">
            <template #default="{ $index }">
              <el-button link type="danger" @click="tsl.services.splice($index, 1)">
                <el-icon><Delete /></el-icon>
              </el-button>
            </template>
          </el-table-column>
        </el-table>

        <div class="pro-section-title" style="margin: 22px 0 12px">{{ $tp('自动生成控制卡片预览') }}</div>
        <div class="preview-cards">
          <div v-for="svc in tsl.services" :key="svc.identifier" class="preview-card">
            <div class="pc-head">
              <strong>{{ svc.name }}</strong>
              <span class="pro-status-pill is-blue">{{ $tp('远程控制') }}</span>
            </div>
            <div class="pc-sub">{{ svc.identifier }}</div>
            <el-button class="pro-btn-soft" size="small" style="align-self: flex-end">{{ $tp('下发指令') }}</el-button>
          </div>
          <div
            v-for="rwProp in writableProperties"
            :key="`rw-${rwProp.identifier}`"
            class="preview-card"
          >
            <div class="pc-head">
              <strong>{{ rwProp.name }}</strong>
              <span class="pro-status-pill is-green">{{ $tp('参数设置') }}</span>
            </div>
            <div class="pc-sub">{{ rwProp.identifier }} ({{ $tp(formatDataType(rwProp.dataType)) }})</div>
            <el-button class="pro-btn-soft" size="small" style="align-self: flex-end">{{ $tp('期望值设置') }}</el-button>
          </div>
        </div>
      </div>

      <!-- TAB 5: 业务 (主设备/子设备 + 记录/文件/音视频 + From/To/Feed/doc) -->
      <div v-show="activeTab === 'biz'" class="tab-panel">
        <!-- Top Scope & Sub-Device Selector Bar -->
        <div class="biz-scope-bar">
          <div class="biz-scope-row">
            <div class="biz-scope-main">
              <button
                type="button"
                class="biz-scope-pill"
                :class="{ 'is-active': activeBizDeviceId === '' }"
                @click="selectBizDevice('')"
              >
                <span>{{ $tp('模型通用规则') }}</span>
                <span class="biz-count-badge">{{ mainProductDevices.length }} {{ $tp('台') }}</span>
              </button>
              <span class="biz-scope-divider" aria-hidden="true" />
              <el-select
                v-model="selectedMainDeviceId"
                size="small"
                filterable
                clearable
                class="biz-main-select"
                :placeholder="mainProductDevices.length ? `${$tp('按主设备实例调试 / 查看子设备')} (${mainProductDevices.length})` : $tp('暂无已登记主设备')"
              >
                <el-option
                  v-for="dev in mainProductDevices"
                  :key="dev.deviceId"
                  :label="`${dev.deviceName || dev.deviceId} (${dev.deviceId})`"
                  :value="dev.deviceId"
                >
                  <div class="biz-opt-row">
                    <span
                      class="biz-status-dot"
                      :class="dev.onlineStatus === 'ONLINE' ? 'is-online' : 'is-offline'"
                    />
                    <span class="biz-opt-name">{{ dev.deviceName || dev.deviceId }}</span>
                    <span class="biz-opt-id">({{ dev.deviceId }})</span>
                    <span v-if="subCountByParent[dev.deviceId]" class="biz-opt-sub">
                      {{ subCountByParent[dev.deviceId] }} {{ $tp('子设备') }}
                    </span>
                  </div>
                </el-option>
              </el-select>
            </div>
            <div class="biz-scope-subs">
              <span class="biz-subs-label">{{ $tp('挂载子设备') }}</span>
              <button
                v-for="sub in visibleAttachedSubDevices"
                :key="`sub-${sub.deviceId}`"
                type="button"
                class="pro-device-chip is-sub-chip"
                :class="{ 'is-active': activeBizDeviceId === sub.deviceId }"
                @click="selectBizDevice(sub.deviceId)"
              >
                <span class="sub-chip-prefix">{{ $tp('子设备') }}:</span>
                <span>{{ sub.deviceName }} ({{ sub.deviceId }})</span>
              </button>
              <button
                v-if="hiddenSubDeviceCount > 0"
                type="button"
                class="pro-device-chip is-sub-overflow"
                @click="handleOpenAddSubDevice"
              >
                +{{ hiddenSubDeviceCount }}
              </button>
              <span v-if="visibleAttachedSubDevices.length === 0" class="biz-empty-sub">
                {{ $tp('暂无挂载子设备') }}
              </span>
              <button
                type="button"
                class="pro-device-chip is-add-sub"
                @click="handleOpenAddSubDevice"
              >
                <el-icon><Plus /></el-icon>
                <span>{{ $tp('添加子设备') }}</span>
              </button>
            </div>
          </div>
          <div class="biz-scope-caption">
            <span
              class="biz-caption-dot"
              :class="isActiveBizSubDevice ? 'is-sub' : (activeBizDeviceId ? 'is-device' : 'is-blueprint')"
            />
            <span v-if="activeBizDeviceId === ''">
              {{ $tp('当前为模型通用蓝图：解析规则、触发器与存储配置对本模型下全部') }}
              <strong>{{ mainProductDevices.length }}</strong>
              {{ $tp('台主设备统一生效；选右侧真机可单独调试或管理其子设备。') }}
            </span>
            <span v-else-if="isActiveBizSubDevice">
              {{ $tp('当前聚焦子设备') }}：<strong>{{ activeBizDeviceLabel }}</strong>
              （{{ $tp('所属主设备') }}：{{ activeSubParentLabel }}）
            </span>
            <span v-else>
              {{ $tp('当前聚焦真机') }}：<strong>{{ activeBizDeviceLabel }}</strong>
              （{{ $tp('Feed 模拟上报与「添加子设备」将直接作用于此台设备，模型规则仍对同款通用') }}）
            </span>
          </div>
        </div>

        <!-- Business Channel Underline Tabs -->
        <div class="pro-underline-tabs">
          <button
            v-for="ch in bizChannelOptions"
            :key="ch.key"
            type="button"
            class="pro-underline-tab"
            :class="{ 'is-active': bizChannel === ch.key }"
            @click="switchBizChannel(ch.key)"
          >
            {{ $tp(ch.label) }}
          </button>
        </div>

        <!-- Stage Pill Selector -->
        <div class="pro-stage-pills">
          <button
            v-for="stg in currentStageOptions"
            :key="stg.key"
            type="button"
            class="pro-stage-pill"
            :class="{ 'is-active': activeStageModel === stg.key }"
            @click="selectStage(stg.key)"
          >
            {{ stg.label }}
          </button>
        </div>

        <div class="biz-split">
          <!-- Decoupled Left Protocol Tree -->
          <div class="pro-proto-tree">
            <div v-for="grp in activeProtocolGroups" :key="grp.groupName" class="proto-group">
              <div class="pro-proto-group-title">
                <el-icon color="#2468f2"><FolderOpened /></el-icon>
                <span>{{ $tp(grp.groupName) }}</span>
              </div>
              <div
                v-for="item in grp.items"
                :key="item.key"
                class="pro-proto-item"
                :class="{ 'is-active': selectedProtocol === item.key }"
                @click="onSelectProtocolItem(item.key)"
              >
                <el-icon><Document /></el-icon>
                <span>{{ $tp(item.label) }}</span>
              </div>
            </div>
          </div>

          <!-- Right Panel Content -->
          <div class="biz-content">
            <!-- RECORD CHANNEL -->
            <template v-if="bizChannel === 'record'">
              <!-- record -> From -->
              <template v-if="recordStage === 'from'">
                <div class="pro-underline-tabs" style="margin-bottom: 14px">
                  <button
                    type="button"
                    class="pro-underline-tab"
                    :class="{ 'is-active': recordFromSubTab === 'codec' }"
                    @click="recordFromSubTab = 'codec'"
                  >
                    {{ $tp('解释器') }}
                  </button>
                  <button
                    type="button"
                    class="pro-underline-tab"
                    :class="{ 'is-active': recordFromSubTab === 'tags' }"
                    @click="recordFromSubTab = 'tags'"
                  >
                    {{ $tp('协议标签') }}
                  </button>
                  <button
                    type="button"
                    class="pro-underline-tab"
                    :class="{ 'is-active': recordFromSubTab === 'gateway' }"
                    @click="recordFromSubTab = 'gateway'"
                  >
                    {{ $tp('网关接入') }}
                  </button>
                </div>

                <!-- 解释器 List -->
                <div v-if="recordFromSubTab === 'codec'">
                  <div class="codec-add-tile" @click="openCodecDialog()">
                    <el-icon :size="18" color="#64748b"><Plus /></el-icon>
                    <span>{{ $tp('新建解释器') }}</span>
                    <span class="hint-caption" style="margin-left: 8px">
                      ({{ $tp('支持字段映射与安全脚本解析（不支持原生二进制插件）') }})
                    </span>
                  </div>

                  <div
                    v-for="codec in codecs"
                    :key="codec.id"
                    class="pro-codec-row"
                    :class="{ 'is-active': Number(codec.enabled) !== 0 }"
                  >
                    <div class="codec-main">
                      <strong>{{ codec.name }}</strong>
                      <span class="pro-status-pill is-blue">{{ $tp(formatCodecType(codec.codecType)) }}</span>
                      <span class="pro-sub-text">{{ $tp(formatCodecDirection(codec.direction)) }} · {{ codec.scriptContent }}</span>
                    </div>
                    <div class="codec-actions">
                      <el-button link type="primary" size="small" @click="loadCodecIntoDryRun(codec)">
                        {{ $tp('试跑') }}
                      </el-button>
                      <el-button
                        link
                        type="primary"
                        size="small"
                        :class="{ 'codec-active-badge': Number(codec.enabled) !== 0 }"
                        @click="toggleCodecEnabled(codec)"
                      >
                        <el-icon v-if="Number(codec.enabled) !== 0"><CircleCheckFilled /></el-icon>
                        <span>{{ Number(codec.enabled) !== 0 ? $tp('当前生效') : $tp('设为生效') }}</span>
                      </el-button>
                      <el-button link type="primary" :title="$tp('编辑')" @click="openCodecDialog(codec)">
                        <el-icon><EditPen /></el-icon>
                      </el-button>
                      <el-button link type="primary" :title="$tp('下载脚本')" @click="downloadCodecScript(codec)">
                        <el-icon><Download /></el-icon>
                      </el-button>
                      <el-button link type="danger" :title="$tp('删除')" @click="removeCodec(codec.id)">
                        <el-icon><Delete /></el-icon>
                      </el-button>
                    </div>
                  </div>
                </div>

                <!-- 协议标签 Builder (MasterGo Full Tag Token Editor) -->
                <div v-else-if="recordFromSubTab === 'tags'">
                  <div class="pro-toolbar">
                    <div class="pro-section-title">{{ $tp('编辑协议标签') }}</div>
                    <el-button class="pro-btn-soft" size="small" @click="tagSpecDialogVisible = true">
                      ? {{ $tp('协议标签规则') }}
                    </el-button>
                  </div>
                  <div class="tag-preview-box">
                    <span class="tag-preview-label">{{ $tp('当前协议') }}：</span>
                    <code>{{ compiledProtoTagString || '[H:#AA] [S:,] [D?] [TE:0D0A]' }}</code>
                  </div>

                  <div class="proto-token-editor">
                    <div v-if="!protoTags.length" class="hint-caption">
                      {{ $tp('点击下方协议标签按钮添加字段，或从“引入已有协议”下拉选择标准模板') }}
                    </div>
                    <div v-for="(tok, idx) in protoTags" :key="tok.uid" class="proto-token-chip" :class="tok.toneClass">
                      <span class="tok-bracket">[{{ tok.prefix }}</span>
                      <input
                        v-if="tok.editable"
                        v-model="tok.value"
                        class="tok-inline-input"
                        :placeholder="tok.placeholder || ''"
                      />
                      <span v-if="tok.suffix" class="tok-bracket">{{ tok.suffix }}</span>
                      <span class="tok-bracket">]</span>
                      <button type="button" class="tok-op-btn" :disabled="idx === 0" @click="moveProtoTag(idx, -1)">
                        <el-icon><ArrowLeft /></el-icon>
                      </button>
                      <button type="button" class="tok-op-btn" :disabled="idx === protoTags.length - 1" @click="moveProtoTag(idx, 1)">
                        <el-icon><ArrowRight /></el-icon>
                      </button>
                      <button type="button" class="tok-op-btn is-danger" @click="removeProtoTagAt(idx)">
                        <el-icon><Delete /></el-icon>
                      </button>
                    </div>
                  </div>

                  <div class="proto-action-bar">
                    <el-select
                      v-model="presetProtoKey"
                      clearable
                      :placeholder="$tp('引入已有协议')"
                      style="width: 220px"
                      @change="applyPresetProtocol"
                    >
                      <el-option :label="$tp('ASCII 十进制报文 ([H:#AA])')" value="ASCII_DEC" />
                      <el-option :label="$tp('16 进制整形字符串 ([H:+NVn:])')" value="HEX_STR" />
                      <el-option :label="$tp('16 进制整形 + CRC16 ([HE:5500])')" value="HEX_CRC16" />
                    </el-select>
                    <div class="pro-pill-group">
                      <button type="button" class="pro-pill-item" @click="saveProtoTagsAsCodec">
                        {{ $tp('保存为规则') }}
                      </button>
                      <span class="pro-pill-divider" />
                      <button type="button" class="pro-pill-item" @click="clearProtoTags">
                        {{ $tp('清空标签') }}
                      </button>
                    </div>
                  </div>

                  <div class="pro-section-title" style="margin: 14px 0 10px">{{ $tp('添加协议标签') }}</div>
                  <div class="tag-palette">
                    <div class="tag-row">
                      <span class="tag-row-title">{{ $tp('数据头标签') }}</span>
                      <button type="button" class="pro-tag-chip is-head" @click="addProtoToken('head', 'H:', '', '#AA', true)">[H:数据]</button>
                      <button type="button" class="pro-tag-chip is-head" @click="addProtoToken('head', 'HE:', '', '5500', true)">[HE:数据]</button>
                    </div>
                    <div class="tag-row">
                      <span class="tag-row-title">{{ $tp('分隔符标签') }}</span>
                      <button type="button" class="pro-tag-chip" @click="addProtoToken('sep', 'S:', '', ',', true)">[S:数据]</button>
                      <button type="button" class="pro-tag-chip" @click="addProtoToken('sep', 'SE:', '', '2C', true)">[SE:数据]</button>
                      <button type="button" class="pro-tag-chip" @click="addProtoToken('sep', 'SN[', ']', '4', true)">[SN[长度]]</button>
                      <button type="button" class="pro-tag-chip" @click="addProtoToken('sep', 'S?', '', '', false)">[S?]</button>
                    </div>
                    <div class="tag-row">
                      <span class="tag-row-title">{{ $tp('数据标签') }}</span>
                      <button type="button" class="pro-tag-chip" @click="addProtoToken('data', 'D?', '', '', false)">[D?]</button>
                      <button type="button" class="pro-tag-chip" @click="addProtoToken('data', 'STR?', '', '', false)">[STR?]</button>
                      <button type="button" class="pro-tag-chip" @click="addProtoToken('data', 'D[', ']', '4', true)">[D[长度]]</button>
                      <button type="button" class="pro-tag-chip" @click="addProtoToken('data', 'DE[', '', '2]|ABCD', true)">[DE[长度]|数据]</button>
                      <button type="button" class="pro-tag-chip" @click="addProtoToken('data', 'DEC[', '', '2]|ABCD', true)">[DEC[长度]|数据]</button>
                      <button type="button" class="pro-tag-chip" @click="addProtoToken('data', 'DSF[', '', '4]|ABCD', true)">[DSF[长度]|数据]</button>
                      <button type="button" class="pro-tag-chip" @click="addProtoToken('data', 'GPS', '', '', false)">[GPS]</button>
                      <el-button class="pro-btn-primary" size="small" @click="openBatchTagDialog">{{ $tp('批量添加') }}</el-button>
                    </div>
                    <div class="tag-row">
                      <span class="tag-row-title">{{ $tp('结束符标签') }}</span>
                      <button type="button" class="pro-tag-chip is-tail" @click="addProtoToken('tail', 'T:', '', ';', true)">[T:数据]</button>
                      <button type="button" class="pro-tag-chip is-tail" @click="addProtoToken('tail', 'TE:', '', '0D0A', true)">[TE:数据]</button>
                      <button type="button" class="pro-tag-chip is-tail" @click="addProtoToken('tail', 'CRC16', '', '', false)">[CRC16]</button>
                      <button type="button" class="pro-tag-chip is-tail" @click="addProtoToken('tail', 'CRC8', '', '', false)">[CRC8]</button>
                      <button type="button" class="pro-tag-chip is-tail" @click="addProtoToken('tail', 'TE:0D0A', '', '', false)">[回车换行]</button>
                    </div>
                  </div>
                </div>

                <!-- 网关接入 Panel (TCP / Modbus / CoAP) -->
                <div v-else class="gateway-panel">
                  <div class="pro-toolbar">
                    <div class="pro-toolbar-left">
                      <el-button class="pro-btn-primary" @click="openGatewayDialog()">
                        <el-icon><Plus /></el-icon>
                        <span>{{ $tp('新增接入网关') }}</span>
                      </el-button>
                      <div class="pro-pill-group">
                        <button
                          v-for="opt in gatewayFilterOptions"
                          :key="opt.key"
                          type="button"
                          class="pro-pill-item"
                          :class="{ 'is-active-filter': gatewayProtocolFilter === opt.key }"
                          @click="gatewayProtocolFilter = opt.key"
                        >
                          {{ $tp(opt.label) }}
                        </button>
                      </div>
                    </div>
                    <div class="pro-toolbar-right">
                      <el-button class="pro-icon-btn" :title="$tp('刷新')" @click="refreshGateways">
                        <el-icon><RefreshRight /></el-icon>
                      </el-button>
                    </div>
                  </div>

                  <el-table :data="filteredGateways" class="pro-table">
                    <el-table-column :label="$tp('网关通道名称')" min-width="180">
                      <template #default="{ row }">
                        <div class="pro-two-line">
                          <span class="pro-primary-text">{{ row.name }}</span>
                          <span class="pro-sub-text">{{ $tp('绑定设备') }}: {{ row.deviceId || $tp('报文动态识别') }}</span>
                        </div>
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('接入协议')" width="145">
                      <template #default="{ row }">
                        <span class="pro-status-pill is-blue">{{ $tp(formatGatewayProtocol(row.protocolType)) }}</span>
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('监听 / 目标端点')" min-width="170">
                      <template #default="{ row }">
                        <div class="pro-two-line">
                          <span class="pro-primary-text">
                            {{ row.host || '0.0.0.0' }}:{{ row.activePort || row.port || 0 }}
                          </span>
                          <span class="pro-sub-text">
                            {{ row.protocolType?.startsWith('MODBUS')
                              ? `Unit ${row.slaveId || 1} · ${row.pollIntervalSeconds || 30}s`
                              : `${$tp('已接收')} ${row.receivedCount || 0} ${$tp('帧')}` }}
                          </span>
                        </div>
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('运行状态')" width="110">
                      <template #default="{ row }">
                        <el-tooltip :disabled="!row.lastError" :content="row.lastError || ''" placement="top">
                          <span
                            class="pro-status-pill"
                            :class="row.status === 'RUNNING' ? 'is-green' : (row.status === 'ERROR' ? 'is-red' : 'is-gray')"
                          >
                            {{ $tp(formatGatewayStatus(row.status)) }}
                          </span>
                        </el-tooltip>
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('操作')" width="250" fixed="right">
                      <template #default="{ row }">
                        <el-button
                          v-if="row.status !== 'RUNNING'"
                          link
                          type="success"
                          :loading="gatewayBusyId === row.id"
                          @click="handleStartGateway(row)"
                        >
                          {{ $tp('启动') }}
                        </el-button>
                        <el-button
                          v-else
                          link
                          type="warning"
                          :loading="gatewayBusyId === row.id"
                          @click="handleStopGateway(row)"
                        >
                          {{ $tp('停止') }}
                        </el-button>
                        <el-button
                          v-if="row.protocolType === 'MODBUS_TCP' || row.protocolType === 'MODBUS_RTU'"
                          link
                          type="primary"
                          :loading="gatewayBusyId === row.id"
                          @click="handlePollGatewayNow(row)"
                        >
                          {{ $tp('轮询') }}
                        </el-button>
                        <el-button link type="primary" @click="openSimulateGatewayDialog(row)">
                          {{ $tp('模拟上报') }}
                        </el-button>
                        <el-button link type="primary" @click="openGatewayDialog(row)">
                          {{ $tp('编辑') }}
                        </el-button>
                        <el-button link type="danger" @click="handleDeleteGateway(row.id)">
                          {{ $tp('删除') }}
                        </el-button>
                      </template>
                    </el-table-column>
                  </el-table>
                </div>

                <!-- Online Codec Dry-Run Card (Visible on 解释器 & 协议标签) -->
                <div v-if="recordFromSubTab === 'codec' || recordFromSubTab === 'tags'" class="dryrun-panel">
                  <div class="dryrun-header">
                    <div class="pro-section-title">{{ $tp('在线报文试跑') }}</div>
                    <div class="pro-toolbar-right">
                      <el-select v-model="dryRun.codecId" size="small" style="width: 210px" @change="onDryRunCodecChange">
                        <el-option :label="$tp('当前协议标签规则 ([H/DE/CRC16])')" value="__TAG_BUILDER__" />
                        <el-option
                          v-for="c in codecs"
                          :key="c.id"
                          :label="`${c.name} (${formatCodecType(c.codecType)})`"
                          :value="c.id"
                        />
                      </el-select>
                      <div class="pro-pill-group">
                        <button
                          v-for="fmt in ['HEX', 'ASCII', 'JSON']"
                          :key="fmt"
                          type="button"
                          class="pro-pill-item"
                          :class="{ 'is-active-filter': dryRun.payloadFormat === fmt }"
                          @click="dryRun.payloadFormat = fmt"
                        >
                          {{ fmt }}
                        </button>
                      </div>
                      <el-button class="pro-btn-soft" size="small" @click="fillDryRunSample">
                        {{ $tp('填入示例报文') }}
                      </el-button>
                    </div>
                  </div>

                  <div class="dryrun-grid">
                    <div class="dryrun-col">
                      <div class="dryrun-sub-label">
                        <span>{{ $tp('原始上报报文') }} ({{ dryRun.payloadFormat }})</span>
                        <el-button
                          type="primary"
                          link
                          size="small"
                          @click="dryRun.showMapping = !dryRun.showMapping"
                        >
                          {{ dryRun.showMapping ? $tp('收起字段映射') : $tp('配置字段别名映射') }}
                        </el-button>
                      </div>
                      <div class="pro-dark-terminal">
                        <el-input
                          v-model="dryRun.payload"
                          type="textarea"
                          :rows="4"
                          :placeholder="$tp('请输入十六进制报文（如 55 00 01 09 02 58 ...）或文本 / JSON')"
                        />
                      </div>
                      <div v-if="dryRun.showMapping" class="dryrun-mapping-wrap">
                        <div class="dryrun-sub-label">{{ $tp('字段映射与缩放 JSON (可选)') }}</div>
                        <el-input
                          v-model="dryRun.mappingJson"
                          type="textarea"
                          :rows="2"
                          placeholder='{"field0":{"identifier":"temperature","scale":0.1},"field1":{"identifier":"humidity","scale":0.1}}'
                        />
                      </div>
                      <div class="dryrun-run-bar">
                        <el-button class="pro-btn-primary" size="small" :loading="dryRun.running" @click="executeCodecDryRun">
                          {{ $tp('执行试跑解析') }}
                        </el-button>
                        <span v-if="dryRun.result" class="pro-status-pill" :class="dryRun.result.success ? 'is-green' : 'is-red'">
                          {{ dryRun.result.success ? `${$tp('解析成功')} · ${dryRun.result.elapsedMs ?? 0}ms` : $tp('校验失败') }}
                        </span>
                      </div>
                    </div>

                    <div class="dryrun-col">
                      <div class="dryrun-sub-label">
                        <span>{{ $tp('结构化解码输出') }}</span>
                        <span v-if="dryRun.result?.matchedTokens?.length" class="hint-caption">
                          {{ dryRun.result.matchedTokens.slice(0, 4).join(' · ') }}
                        </span>
                      </div>
                      <div v-if="dryRun.result?.parsedProperties && Object.keys(dryRun.result.parsedProperties).length" class="dryrun-kv-chips">
                        <span
                          v-for="(val, key) in dryRun.result.parsedProperties"
                          :key="key"
                          class="pro-status-pill is-blue"
                        >
                          {{ key }} = {{ val }}
                        </span>
                      </div>
                      <pre class="pro-dark-terminal dryrun-output-box">{{ dryRunOutputText }}</pre>
                    </div>
                  </div>
                </div>
              </template>

              <!-- record -> To -->
              <template v-else-if="recordStage === 'to'">
                <div class="pro-underline-tabs" style="margin-bottom: 14px">
                  <button
                    v-for="sub in recordToTabs"
                    :key="sub.key"
                    type="button"
                    class="pro-underline-tab"
                    :class="{ 'is-active': toSubTab === sub.key }"
                    @click="toSubTab = sub.key"
                  >
                    {{ $tp(sub.label) }}
                  </button>
                </div>

                <!-- Triggers -->
                <template v-if="toSubTab === 'triggers'">
                  <div class="pro-toolbar">
                    <div class="pro-toolbar-left">
                      <el-button class="pro-btn-primary" @click="openTriggerDialog(false)">
                        <el-icon><Plus /></el-icon>
                        <span>{{ $tp('添加触发器') }}</span>
                      </el-button>
                      <div class="pro-pill-group">
                        <button
                          type="button"
                          class="pro-pill-item"
                          :disabled="!selectedTriggerRows.length"
                          @click="batchToggleTriggers(1)"
                        >
                          {{ $tp('开启') }}
                        </button>
                        <span class="pro-pill-divider" />
                        <button
                          type="button"
                          class="pro-pill-item"
                          :disabled="!selectedTriggerRows.length"
                          @click="batchToggleTriggers(0)"
                        >
                          {{ $tp('关闭') }}
                        </button>
                        <span class="pro-pill-divider" />
                        <button
                          type="button"
                          class="pro-pill-item"
                          :disabled="!selectedTriggerRows.length"
                          @click="batchDeleteTriggers"
                        >
                          {{ $tp('删除') }}
                        </button>
                        <span class="pro-pill-divider" />
                        <button type="button" class="pro-pill-item" @click="openAlarmLogsDrawer">
                          {{ $tp('报警记录') }}
                        </button>
                        <span class="pro-pill-divider" />
                        <button type="button" class="pro-pill-item" @click="reloadTriggers">
                          {{ $tp('刷新') }}
                        </button>
                      </div>
                    </div>
                    <div class="pro-toolbar-right">
                      <el-input v-model="triggerKeyword" class="pro-search-pill" clearable :placeholder="$tp('搜索触发器')">
                        <template #prefix><el-icon><Search /></el-icon></template>
                      </el-input>
                    </div>
                  </div>
                  <el-table :data="filteredTriggers" class="pro-table" @selection-change="onTriggerSelectionChange">
                    <el-table-column type="selection" width="44" />
                    <el-table-column type="index" :label="$tp('序号')" width="56" />
                    <el-table-column prop="name" :label="$tp('触发器名称')" min-width="115" show-overflow-tooltip />
                    <el-table-column prop="identifier" :label="$tp('监控字段')" min-width="95" />
                    <el-table-column :label="$tp('触发条件')" min-width="120">
                      <template #default="{ row }">{{ formatTriggerCondition(row) }}</template>
                    </el-table-column>
                    <el-table-column :label="$tp('报警联系人')" min-width="105" show-overflow-tooltip>
                      <template #default="{ row }">{{ formatContactsPreview(row.notifyContactsJson) }}</template>
                    </el-table-column>
                    <el-table-column :label="$tp('报警方式')" min-width="115" show-overflow-tooltip>
                      <template #default="{ row }">{{ formatChannelsPreview(row.notifyChannelsJson) }}</template>
                    </el-table-column>
                    <el-table-column :label="$tp('是否启用')" width="84">
                      <template #default="{ row }">
                        <el-switch
                          :model-value="Number(row.enabled) !== 0"
                          size="small"
                          @change="val => toggleTriggerEnabled(row, val)"
                        />
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('操作')" width="96" align="right" fixed="right">
                      <template #default="{ row }">
                        <el-button link type="primary" @click="openTriggerDialog(Number(row.linkageEnabled) === 1, row)">
                          <el-icon><EditPen /></el-icon>
                        </el-button>
                        <el-button link type="danger" @click="removeTrigger(row.id)">
                          <el-icon><Delete /></el-icon>
                        </el-button>
                      </template>
                    </el-table-column>
                  </el-table>
                </template>

                <!-- Schedules -->
                <template v-else-if="toSubTab === 'schedules'">
                  <div class="pro-toolbar">
                    <div class="pro-toolbar-left">
                      <el-button class="pro-btn-primary" @click="openScheduleDialog()">
                        <el-icon><Plus /></el-icon>
                        <span>{{ $tp('添加定时任务') }}</span>
                      </el-button>
                      <div class="pro-pill-group">
                        <button
                          type="button"
                          class="pro-pill-item"
                          :disabled="!selectedScheduleRows.length"
                          @click="batchToggleSchedules(1)"
                        >
                          {{ $tp('开启') }}
                        </button>
                        <span class="pro-pill-divider" />
                        <button
                          type="button"
                          class="pro-pill-item"
                          :disabled="!selectedScheduleRows.length"
                          @click="batchToggleSchedules(0)"
                        >
                          {{ $tp('关闭') }}
                        </button>
                        <span class="pro-pill-divider" />
                        <button
                          type="button"
                          class="pro-pill-item"
                          :disabled="!selectedScheduleRows.length"
                          @click="batchDeleteSchedules"
                        >
                          {{ $tp('删除') }}
                        </button>
                        <span class="pro-pill-divider" />
                        <button type="button" class="pro-pill-item" @click="openScheduleLogsDrawer">
                          {{ $tp('执行日志') }}
                        </button>
                        <span class="pro-pill-divider" />
                        <button type="button" class="pro-pill-item" @click="reloadSchedules">
                          {{ $tp('刷新') }}
                        </button>
                      </div>
                    </div>
                    <div class="pro-toolbar-right">
                      <el-input v-model="scheduleKeyword" class="pro-search-pill" clearable :placeholder="$tp('搜索定时任务')">
                        <template #prefix><el-icon><Search /></el-icon></template>
                      </el-input>
                    </div>
                  </div>
                  <el-table :data="filteredSchedules" class="pro-table" @selection-change="onScheduleSelectionChange">
                    <el-table-column type="selection" width="44" />
                    <el-table-column type="index" :label="$tp('序号')" width="56" />
                    <el-table-column prop="name" :label="$tp('任务名称')" min-width="115" show-overflow-tooltip />
                    <el-table-column prop="serviceIdentifier" :label="$tp('下发指令')" min-width="95" />
                    <el-table-column :label="$tp('任务类型')" min-width="135">
                      <template #default="{ row }">
                        {{ $tp(formatExecMode(row.execMode)) }} · {{ $tp(formatCycleType(row.cycleType)) }}
                      </template>
                    </el-table-column>
                    <el-table-column prop="triggerTime" :label="$tp('触发时间 (Asia/Shanghai)')" min-width="125" />
                    <el-table-column :label="$tp('创建时间')" width="110">
                      <template #default="{ row }">{{ formatShortDate(row.createTime) }}</template>
                    </el-table-column>
                    <el-table-column :label="$tp('是否启用')" width="84">
                      <template #default="{ row }">
                        <el-switch
                          :model-value="Number(row.enabled) !== 0"
                          size="small"
                          @change="val => toggleScheduleEnabled(row, val)"
                        />
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('操作')" width="150" align="right" fixed="right">
                      <template #default="{ row }">
                        <div class="pro-row-actions">
                          <el-button link type="primary" size="small" @click="handleRunScheduleNow(row)">
                            {{ $tp('立即执行') }}
                          </el-button>
                          <el-button link type="primary" @click="openScheduleDialog(row)">
                            <el-icon><EditPen /></el-icon>
                          </el-button>
                          <el-button link type="danger" @click="removeSchedule(row.id)">
                            <el-icon><Delete /></el-icon>
                          </el-button>
                        </div>
                      </template>
                    </el-table-column>
                  </el-table>
                </template>

                <!-- API Webhook -->
                <template v-else-if="toSubTab === 'webhook'">
                  <div class="pro-toolbar">
                    <div class="pro-section-title">{{ $tp('API Webhook 转发') }}</div>
                    <el-button class="pro-btn-primary" @click="openWebhookDialog()">
                      <el-icon><Plus /></el-icon>
                      <span>{{ $tp('新增 Webhook') }}</span>
                    </el-button>
                  </div>
                  <div class="notice-banner" style="margin-bottom: 12px">
                    {{ $tp('仅支持推送至公网合法接口，系统自动拦截内网地址以保障安全。') }}
                  </div>
                  <el-table :data="webhookRoutes" class="pro-table">
                    <el-table-column prop="name" :label="$tp('规则名称')" min-width="150" />
                    <el-table-column :label="$tp('类型')" width="110">
                      <template #default>
                        <span class="pro-status-pill is-blue">{{ $tp('HTTP 推送') }}</span>
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('目标地址')" show-overflow-tooltip>
                      <template #default="{ row }">{{ extractRouteTarget(row.configJson) }}</template>
                    </el-table-column>
                    <el-table-column :label="$tp('操作')" width="120" align="right">
                      <template #default="{ row }">
                        <el-button link type="primary" @click="openWebhookDialog(row)">
                          <el-icon><EditPen /></el-icon>
                        </el-button>
                        <el-button link type="danger" @click="removeRoute(row.id)">
                          <el-icon><Delete /></el-icon>
                        </el-button>
                      </template>
                    </el-table-column>
                  </el-table>
                </template>

                <!-- File Route -->
                <template v-else-if="toSubTab === 'file'">
                  <div class="pro-toolbar">
                    <div class="pro-section-title">{{ $tp('受控对象存储路由') }}</div>
                    <el-button class="pro-btn-primary" @click="openOssRouteDialog()">{{ $tp('绑定 OSS 文件路由') }}</el-button>
                  </div>
                  <div class="notice-banner" style="margin-bottom: 12px">
                    {{ $tp('文件通道使用平台对象存储（按租户隔离保存），无需配置本地服务器路径。') }}
                  </div>
                  <el-table :data="ossRoutes" class="pro-table">
                    <el-table-column prop="name" :label="$tp('规则名称')" min-width="160" />
                    <el-table-column :label="$tp('目标地址')" show-overflow-tooltip>
                      <template #default="{ row }">{{ extractRouteTarget(row.configJson) }}</template>
                    </el-table-column>
                    <el-table-column :label="$tp('操作')" width="120" align="right">
                      <template #default="{ row }">
                        <el-button link type="primary" @click="openOssRouteDialog(row)">
                          <el-icon><EditPen /></el-icon>
                        </el-button>
                        <el-button link type="danger" @click="removeRoute(row.id)">
                          <el-icon><Delete /></el-icon>
                        </el-button>
                      </template>
                    </el-table-column>
                  </el-table>
                </template>

                <!-- M2M Linkage -->
                <template v-else-if="toSubTab === 'm2m'">
                  <div class="pro-toolbar">
                    <div class="pro-section-title">{{ $tp('M2M 跨设备联动规则') }}</div>
                    <el-button class="pro-btn-primary" @click="openTriggerDialog(true)">
                      <el-icon><Plus /></el-icon>
                      <span>{{ $tp('新增跨设备联动') }}</span>
                    </el-button>
                  </div>
                  <el-table :data="linkageTriggers" class="pro-table">
                    <el-table-column prop="name" :label="$tp('触发器名称')" min-width="150" />
                    <el-table-column prop="identifier" :label="$tp('监控字段')" width="120" />
                    <el-table-column :label="$tp('目标设备')" min-width="180">
                      <template #default="{ row }">
                        <div class="pro-two-line">
                          <span class="pro-primary-text">{{ resolveTenantDeviceName(row.linkageTargetDeviceId) }}</span>
                          <span class="pro-sub-text">{{ row.linkageTargetDeviceId }}</span>
                        </div>
                      </template>
                    </el-table-column>
                    <el-table-column prop="linkageServiceIdentifier" :label="$tp('联动指令')" width="145" />
                    <el-table-column :label="$tp('操作')" width="120" align="right">
                      <template #default="{ row }">
                        <el-button link type="primary" @click="openTriggerDialog(true, row)">
                          <el-icon><EditPen /></el-icon>
                        </el-button>
                        <el-button link type="danger" @click="removeTrigger(row.id)">
                          <el-icon><Delete /></el-icon>
                        </el-button>
                      </template>
                    </el-table-column>
                  </el-table>

                  <div class="m2m-ref-panel">
                    <div class="m2m-ref-head">
                      <div class="pro-section-title">{{ $tp('被其他模型联动引用（只读）') }}</div>
                      <span class="hint-caption">{{ $tp('实时展示其他设备模型向当前模型旗下设备下发 M2M 联动指令的引用关系') }}</span>
                    </div>
                    <el-table v-if="referencedTriggers.length" :data="referencedTriggers" class="pro-table" size="small">
                      <el-table-column :label="$tp('来源模型')" min-width="160">
                        <template #default="{ row }">
                          <el-button link type="primary" @click="router.push(`/device-models/${encodeURIComponent(row.sourceProductId)}/edit`)">
                            {{ row.sourceProductName || row.sourceProductId }}
                          </el-button>
                        </template>
                      </el-table-column>
                      <el-table-column prop="name" :label="$tp('联动规则名称')" min-width="140" />
                      <el-table-column :label="$tp('触发条件')" min-width="140">
                        <template #default="{ row }">
                          <code>{{ row.identifier }} {{ row.conditionOp }} {{ row.thresholdX }}</code>
                        </template>
                      </el-table-column>
                      <el-table-column :label="$tp('被控本模型设备')" min-width="160">
                        <template #default="{ row }">
                          <span>{{ row.linkageTargetDeviceName || row.linkageTargetDeviceId }}</span>
                        </template>
                      </el-table-column>
                      <el-table-column prop="linkageServiceIdentifier" :label="$tp('下发指令')" width="130" />
                      <el-table-column :label="$tp('状态')" width="84">
                        <template #default="{ row }">
                          <span class="pro-status-pill" :class="Number(row.enabled) !== 0 ? 'is-green' : 'is-gray'">
                            {{ Number(row.enabled) !== 0 ? $tp('启用中') : $tp('已停用') }}
                          </span>
                        </template>
                      </el-table-column>
                    </el-table>
                    <div v-else class="hint-caption" style="padding: 10px 0">
                      {{ $tp('暂无其他设备模型跨模型引用本模型下发指令') }}
                    </div>
                  </div>
                </template>

                <!-- MQ Forward -->
                <template v-else-if="toSubTab === 'mq'">
                  <div class="pro-toolbar">
                    <div class="pro-section-title">{{ $tp('MQ 消息队列转发') }}</div>
                    <el-button class="pro-btn-primary" @click="openMqDialog()">
                      <el-icon><Plus /></el-icon>
                      <span>{{ $tp('新增 MQ 转发') }}</span>
                    </el-button>
                  </div>
                  <div class="notice-banner" style="margin-bottom: 12px">
                    {{ $tp('支持将设备上报遥测、事件及规则引擎告警异步转发至外部 RabbitMQ / Kafka / MQTT Broker；主题支持 ${deviceId}、${productKey} 占位符。') }}
                  </div>
                  <el-table :data="mqRoutes" class="pro-table">
                    <el-table-column prop="name" :label="$tp('规则名称')" min-width="150" />
                    <el-table-column :label="$tp('队列类型')" width="120">
                      <template #default="{ row }">
                        <el-tag size="small" effect="plain">{{ $tp(formatMqType(parseRouteConfig(row.configJson).mqType)) }}</el-tag>
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('目标地址')" min-width="220" show-overflow-tooltip>
                      <template #default="{ row }">{{ extractRouteTarget(row.configJson) }}</template>
                    </el-table-column>
                    <el-table-column :label="$tp('状态')" width="96">
                      <template #default="{ row }">
                        <el-tag size="small" :type="Number(row.enabled) === 0 ? 'info' : 'success'">
                          {{ Number(row.enabled) === 0 ? $tp('已停用') : $tp('启用中') }}
                        </el-tag>
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('操作')" width="200" align="right">
                      <template #default="{ row }">
                        <el-button link type="primary" :loading="testingRouteId === row.id" @click="handleTestSavedRoute(row)">
                          {{ $tp('测试连接') }}
                        </el-button>
                        <el-button link type="primary" @click="openMqDialog(row)">
                          <el-icon><EditPen /></el-icon>
                        </el-button>
                        <el-button link type="danger" @click="removeRoute(row.id)">
                          <el-icon><Delete /></el-icon>
                        </el-button>
                      </template>
                    </el-table-column>
                  </el-table>
                </template>

                <!-- External Database Sync -->
                <template v-else-if="toSubTab === 'db'">
                  <div class="pro-toolbar">
                    <div class="pro-section-title">{{ $tp('外部数据库数据同步') }}</div>
                    <el-button class="pro-btn-primary" @click="openDbDialog()">
                      <el-icon><Plus /></el-icon>
                      <span>{{ $tp('新增数据库同步') }}</span>
                    </el-button>
                  </div>
                  <div class="notice-banner" style="margin-bottom: 12px">
                    {{ $tp('支持写入外部 MySQL / PostgreSQL / SQL Server / Oracle（已隔离平台自身主库并禁止直接填写 JDBC URL；平台不自动执行建表 DDL，请复制推荐 SQL 在目标库建表）。') }}
                  </div>
                  <el-table :data="externalDbRoutes" class="pro-table">
                    <el-table-column prop="name" :label="$tp('规则名称')" min-width="140" />
                    <el-table-column :label="$tp('数据库类型')" width="115">
                      <template #default="{ row }">
                        <el-tag size="small" effect="plain">{{ formatExternalDbType(parseRouteConfig(row.configJson).dbType) }}</el-tag>
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('写入模式')" width="135">
                      <template #default="{ row }">{{ $tp(formatDbWriteMode(parseRouteConfig(row.configJson).writeMode)) }}</template>
                    </el-table-column>
                    <el-table-column :label="$tp('目标库表')" min-width="200" show-overflow-tooltip>
                      <template #default="{ row }">{{ extractRouteTarget(row.configJson) }}</template>
                    </el-table-column>
                    <el-table-column :label="$tp('状态')" width="90">
                      <template #default="{ row }">
                        <el-tag size="small" :type="Number(row.enabled) === 0 ? 'info' : 'success'">
                          {{ Number(row.enabled) === 0 ? $tp('已停用') : $tp('启用中') }}
                        </el-tag>
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('操作')" width="250" align="right">
                      <template #default="{ row }">
                        <el-button link type="primary" :loading="testingRouteId === row.id" @click="handleTestSavedRoute(row)">
                          {{ $tp('测试连接') }}
                        </el-button>
                        <el-button link type="primary" @click="openDbDdlDialog(row)">
                          {{ $tp('建表 SQL') }}
                        </el-button>
                        <el-button link type="primary" @click="openDbDialog(row)">
                          <el-icon><EditPen /></el-icon>
                        </el-button>
                        <el-button link type="danger" @click="removeRoute(row.id)">
                          <el-icon><Delete /></el-icon>
                        </el-button>
                      </template>
                    </el-table-column>
                  </el-table>
                </template>

                <!-- Northbound AppKey Pool & Model Open API -->
                <template v-else-if="toSubTab === 'northbound'">
                  <div class="pro-toolbar">
                    <div class="pro-toolbar-left">
                      <div class="pro-section-title">{{ $tp('北向开放 (AppKey)') }}</div>
                    </div>
                    <div class="pro-toolbar-right">
                      <el-button class="pro-btn-soft" @click="router.push('/iot-open-platform')">
                        <el-icon><Key /></el-icon>
                        <span>{{ $tp('前往开放平台 HMAC 联调台') }}</span>
                      </el-button>
                      <el-button class="pro-btn-primary" @click="openNorthboundDialog()">
                        <el-icon><Plus /></el-icon>
                        <span>{{ $tp('创建北向凭证') }}</span>
                      </el-button>
                    </div>
                  </div>

                  <div class="notice-banner" style="margin-bottom: 12px">
                    {{ $tp('租户级 AppKey / AppSecret 北向凭证池可在多个设备模型间按需订阅共享；密钥落库采用 AES 密文存储并默认脱敏显示。') }}
                  </div>

                  <el-table :data="northboundApps" class="pro-table">
                    <el-table-column :label="$tp('应用名称')" min-width="150">
                      <template #default="{ row }">
                        <div class="pro-two-line">
                          <span class="pro-primary-text">{{ row.appName }}</span>
                          <span class="pro-sub-text">{{ row.description || '-' }}</span>
                        </div>
                      </template>
                    </el-table-column>
                    <el-table-column label="AppKey" min-width="175">
                      <template #default="{ row }">
                        <div class="nb-key-row">
                          <code>{{ row.appKey }}</code>
                          <el-button link type="primary" size="small" @click="copyText(row.appKey)">{{ $tp('复制') }}</el-button>
                        </div>
                      </template>
                    </el-table-column>
                    <el-table-column label="AppSecret" width="130">
                      <template #default="{ row }">
                        <code>{{ row.appSecretMasked || 'sk_••••••••' }}</code>
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('订阅当前模型')" width="118" align="center">
                      <template #default="{ row }">
                        <el-switch
                          :model-value="Boolean(row.subscribedToProduct)"
                          @change="val => handleToggleNorthboundSub(row, val)"
                        />
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('Webhook 回调')" min-width="180" show-overflow-tooltip>
                      <template #default="{ row }">{{ row.webhookUrl || '-' }}</template>
                    </el-table-column>
                    <el-table-column :label="$tp('操作')" width="205" align="right">
                      <template #default="{ row }">
                        <el-button link type="warning" size="small" @click="handleRotateNorthboundSecret(row)">
                          {{ $tp('轮换密钥') }}
                        </el-button>
                        <el-button link type="primary" size="small" @click="openNorthboundDialog(row)">
                          <el-icon><EditPen /></el-icon>
                        </el-button>
                        <el-button link type="danger" size="small" @click="handleDeleteNorthboundApp(row.id)">
                          <el-icon><Delete /></el-icon>
                        </el-button>
                      </template>
                    </el-table-column>
                  </el-table>

                  <div class="ddl-preview-box" style="margin-top: 14px">
                    <div class="ddl-preview-header">
                      <span class="hint-caption">{{ $tp('当前模型北向 HMAC-SHA256 Open API 对接示例') }}</span>
                      <el-button size="small" link type="primary" @click="copyText(northboundCurlPreview)">{{ $tp('复制 cURL') }}</el-button>
                    </div>
                    <pre class="ddl-code">{{ northboundCurlPreview }}</pre>
                  </div>
                </template>
              </template>

              <!-- record -> Feed -->
              <template v-else-if="recordStage === 'feed'">
                <div class="pro-toolbar">
                  <div class="pro-toolbar-left">
                    <span class="pro-section-title">{{ $tp('静态数据(JSON)') }}</span>
                    <el-select v-model="feedForm.deviceId" clearable :placeholder="$tp('仅校验格式（不写入设备数据）')" style="width: 240px">
                      <el-option v-for="d in bizSelectableDevices" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
                    </el-select>
                  </div>
                  <div class="pro-toolbar-right">
                    <el-popover v-model:visible="feedFreqPopoverVisible" placement="bottom" width="240" trigger="click">
                      <template #reference>
                        <el-button class="pro-btn-primary">
                          {{ feedIntervalSeconds > 0 ? `${$tp('自动上报')} · ${feedIntervalSeconds}s` : $tp('设置 Feed 频率') }}
                        </el-button>
                      </template>
                      <div class="feed-freq-box">
                        <div class="pro-section-title" style="margin-bottom: 8px">{{ $tp('定时模拟上报周期') }}</div>
                        <el-radio-group v-model="feedIntervalSeconds" style="display: flex; flex-direction: column; gap: 6px" @change="applyFeedInterval">
                          <el-radio :value="0">{{ $tp('仅手动触发') }}</el-radio>
                          <el-radio :value="3">{{ $tp('每 3 秒上报一次') }}</el-radio>
                          <el-radio :value="5">{{ $tp('每 5 秒上报一次') }}</el-radio>
                          <el-radio :value="10">{{ $tp('每 10 秒上报一次') }}</el-radio>
                          <el-radio :value="30">{{ $tp('每 30 秒上报一次') }}</el-radio>
                        </el-radio-group>
                      </div>
                    </el-popover>
                    <el-button class="pro-btn-soft" @click="runFeedSimulation">
                      {{ $tp('执行模拟上报') }}
                    </el-button>
                  </div>
                </div>
                <div class="shadow-grid">
                  <div>
                    <div class="hint-caption" style="margin-bottom: 6px">{{ $tp('模拟 JSON 数据') }}</div>
                    <div class="pro-dark-terminal" style="min-height: 280px">
                      <el-input v-model="feedForm.jsonText" type="textarea" :rows="13" />
                    </div>
                  </div>
                  <div>
                    <div class="hint-caption" style="margin-bottom: 6px">{{ $tp('仿真回执与触发结果') }}</div>
                    <pre class="pro-dark-terminal" style="min-height: 280px">{{ feedResult ? JSON.stringify(feedResult, null, 2) : $tp('点击“执行模拟上报”查看实时校验、影子对比与触发器结果') }}</pre>
                  </div>
                </div>
              </template>

              <!-- record -> doc -->
              <template v-else>
                <div class="pro-toolbar">
                  <div class="pro-section-title">{{ $tp('自动生成协议对接文档') }}</div>
                  <el-button class="pro-btn-soft" size="small" @click="loadDoc">{{ $tp('刷新文档') }}</el-button>
                </div>
                <table v-if="integrationDoc" class="pro-zebra-table" style="margin-bottom: 14px">
                  <thead>
                    <tr>
                      <th>{{ $tp('参数') }}</th>
                      <th>{{ $tp('说明 / 示例值') }}</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr><td>{{ $tp('上行 Topic (v3.0)') }}</td><td><code>{{ integrationDoc.upTopic }}</code></td></tr>
                    <tr><td>{{ $tp('下行 Topic (v3.0)') }}</td><td><code>{{ integrationDoc.downTopic }}</code></td></tr>
                    <tr><td>{{ $tp('向下兼容 Topic (v2.2)') }}</td><td><code>vlstream/v2.2/dev/{deviceId}/bus</code></td></tr>
                    <tr><td>{{ $tp('设备接入凭据') }}</td><td>{{ integrationDoc.productKey }}</td></tr>
                  </tbody>
                </table>
                <pre v-if="integrationDoc" class="pro-dark-terminal">{{ JSON.stringify(integrationDoc.samplePayload, null, 2) }}</pre>
                <el-empty v-else :description="$tp('正在生成文档...')" :image-size="48" />
              </template>
            </template>

            <!-- FILE CHANNEL -->
            <template v-else-if="bizChannel === 'file'">
              <template v-if="fileStage === 'from'">
                <div class="pro-kpi-grid cols-3" style="margin-bottom: 16px">
                  <div class="pro-kpi-card">
                    <div class="pro-kpi-badge tone-blue"><el-icon><Document /></el-icon></div>
                    <div>
                      <div class="pro-kpi-label">{{ $tp('已绑定 OSS 路由') }}</div>
                      <div class="pro-kpi-value-row">
                        <span class="pro-kpi-value">{{ ossRoutes.length }}</span>
                        <span class="pro-kpi-unit">{{ $tp('条') }}</span>
                      </div>
                    </div>
                  </div>
                  <div class="pro-kpi-card">
                    <div class="pro-kpi-badge tone-green"><el-icon><CircleCheckFilled /></el-icon></div>
                    <div>
                      <div class="pro-kpi-label">{{ $tp('存储引擎') }}</div>
                      <div class="pro-kpi-value-row">
                        <span class="pro-kpi-value" style="font-size: 16px">{{ $tp('平台对象存储') }}</span>
                      </div>
                    </div>
                  </div>
                </div>
                <div class="notice-banner" style="margin-bottom: 16px">
                  {{ $tp('文件通道使用平台对象存储（按租户隔离保存），无需配置本地服务器路径。') }}
                </div>
                <div class="pro-section-title" style="margin-bottom: 10px">{{ $tp('文件走势图') }}</div>
                <div class="file-trend-card">
                  <svg viewBox="0 0 640 160" class="file-trend-svg">
                    <defs>
                      <linearGradient id="vlsFileAreaGrad" x1="0" y1="0" x2="0" y2="1">
                        <stop offset="0%" stop-color="#2468f2" stop-opacity="0.28" />
                        <stop offset="100%" stop-color="#2468f2" stop-opacity="0.02" />
                      </linearGradient>
                    </defs>
                    <polygon :points="fileTrendChart.areaPoints" fill="url(#vlsFileAreaGrad)" />
                    <polyline :points="fileTrendChart.linePoints" fill="none" stroke="#2468f2" stroke-width="2.5" stroke-linejoin="round" />
                    <circle
                      v-for="pt in fileTrendChart.points"
                      :key="pt.label"
                      :cx="pt.x"
                      :cy="pt.y"
                      r="3.2"
                      fill="#ffffff"
                      stroke="#2468f2"
                      stroke-width="2"
                    />
                  </svg>
                  <div class="file-trend-labels">
                    <span v-for="pt in fileTrendChart.points" :key="pt.label">{{ pt.label }}</span>
                  </div>
                </div>
              </template>
              <template v-else-if="fileStage === 'to'">
                <div class="pro-smart-grid" style="grid-template-columns: repeat(3, minmax(0, 1fr))">
                  <div class="pro-smart-card">
                    <div>
                      <strong style="display: block; margin-bottom: 6px">{{ $tp('平台对象存储') }}</strong>
                      <div class="hint-caption">{{ $tp('使用平台默认受控对象存储与租户隔离前缀') }}</div>
                    </div>
                    <el-button class="pro-btn-primary" style="align-self: flex-start" @click="openOssRouteDialog()">
                      {{ $tp('绑定 OSS 文件路由') }}
                    </el-button>
                  </div>
                </div>
              </template>
              <template v-else>
                <div class="notice-banner">
                  {{ $tp('请通过标准文件上传接口或设备事件消息携带文件标识完成文件校验。') }}
                </div>
              </template>
            </template>

            <!-- AUDIO & VIDEO CHANNEL (Decoupled Media Plane) -->
            <template v-else>
              <template v-if="avStage === 'from'">
                <div class="pro-section-title" style="margin-bottom: 12px">{{ $tp('媒体接入') }}</div>
                <div class="notice-banner" style="margin-bottom: 14px">
                  {{ $tp('控制指令由平台统一下发，音视频实时流不占用消息通道。') }}
                </div>
                <table class="pro-zebra-table">
                  <thead>
                    <tr>
                      <th>{{ $tp('参数') }}</th>
                      <th>{{ $tp('配置值') }}</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr><td>{{ $tp('接入协议') }}</td><td>{{ $tp(formatProtocol(videoIntegration?.mediaProtocol || product.protocolType)) }}</td></tr>
                    <tr><td>{{ $tp('已开通视频能力') }}</td><td>{{ selectedTraits.filter(t => t === 'video_stream' || t === 'ptz_control').map(t => $tp(formatTraitLabel(t))).join('、') || '-' }}</td></tr>
                    <tr><td>{{ $tp('媒体服务器') }}</td><td>WVP + ZLMediaKit</td></tr>
                  </tbody>
                </table>
              </template>

              <template v-else-if="avStage === 'to'">
                <div class="pro-underline-tabs" style="margin-bottom: 14px">
                  <button
                    type="button"
                    class="pro-underline-tab"
                    :class="{ 'is-active': avToSubTab === 'cascade' }"
                    @click="avToSubTab = 'cascade'"
                  >
                    {{ $tp('对接上级平台') }}
                  </button>
                  <button
                    type="button"
                    class="pro-underline-tab"
                    :class="{ 'is-active': avToSubTab === 'nvr' }"
                    @click="avToSubTab = 'nvr'"
                  >
                    {{ $tp('录像存储') }}
                  </button>
                  <button
                    type="button"
                    class="pro-underline-tab"
                    :class="{ 'is-active': avToSubTab === 'restream' }"
                    @click="avToSubTab = 'restream'"
                  >
                    {{ $tp('推流') }}
                  </button>
                </div>

                <div v-if="avToSubTab === 'cascade'">
                  <div class="pro-toolbar">
                    <div class="pro-section-title">{{ $tp('对接上级平台 (国标级联)') }}</div>
                    <el-button class="pro-btn-primary" @click="router.push('/custom/device')">
                      {{ $tp('前往国标级联配置') }}
                    </el-button>
                  </div>
                  <p class="hint-caption" style="margin-bottom: 12px">
                    {{ $tp('上级平台级联复用 WVP 国标级联模块，不再混淆为下级设备接入参数') }}
                  </p>
                  <table v-if="videoIntegration?.gb28181" class="pro-zebra-table">
                    <thead>
                      <tr>
                        <th>{{ $tp('参数') }}</th>
                        <th>{{ $tp('当前服务参数') }}</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr v-for="(val, key) in videoIntegration.gb28181" :key="key">
                        <td>{{ key }}</td>
                        <td><code>{{ val }}</code></td>
                      </tr>
                    </tbody>
                  </table>
                </div>

                <div v-else-if="avToSubTab === 'nvr'">
                  <div class="notice-banner" style="margin-bottom: 14px">
                    {{ $tp('平台连续录像与保留策略已接入工作台服务商城云存储权益门禁。') }}
                  </div>
                  <el-button class="pro-btn-primary" @click="router.push('/service-mall/cloud-storage')">
                    {{ $tp('前往云存储服务') }}
                  </el-button>
                </div>

                <div v-else>
                  <div class="pro-toolbar">
                    <div class="pro-section-title">{{ $tp('RTMP / SRT 多路转推任务') }}</div>
                    <el-button class="pro-btn-primary" @click="restreamDialog.visible = true">
                      <el-icon><Plus /></el-icon>
                      <span>{{ $tp('新增转推目标') }}</span>
                    </el-button>
                  </div>
                  <el-table :data="videoIntegration?.restreams || []" class="pro-table">
                    <el-table-column prop="name" :label="$tp('任务名称')" min-width="150" />
                    <el-table-column prop="targetRtmpUrl" :label="$tp('目标推流地址')" show-overflow-tooltip />
                    <el-table-column prop="sourceStreamUrl" :label="$tp('源流地址')" min-width="150" show-overflow-tooltip />
                    <el-table-column :label="$tp('状态')" width="105">
                      <template #default="{ row }"><el-tooltip :disabled="row.status !== 'ERROR' || !row.lastError" :content="row.lastError || ''"><span class="pro-status-pill" :class="{ PUSHING: 'is-green', ERROR: 'is-red', READY: 'is-blue' }[row.status] || 'is-gray'">{{ $tp(formatDispatchStatus(row.status)) }}</span></el-tooltip></template>
                    </el-table-column>
                    <el-table-column :label="$tp('操作')" min-width="260">
                      <template #default="{ row }">
                        <el-button link type="primary" :disabled="restreamBusy.has(row.id)" @click="controlRestream(row, startIotRestream)">{{ $tp('开始推流') }}</el-button>
                        <el-button link type="primary" :disabled="restreamBusy.has(row.id)" @click="controlRestream(row, stopIotRestream)">{{ $tp('停止推流') }}</el-button>
                        <el-button link type="primary" :disabled="restreamBusy.has(row.id)" @click="controlRestream(row, syncIotRestream)">{{ $tp('刷新状态') }}</el-button>
                        <el-button link type="danger" :disabled="restreamBusy.has(row.id)" @click="controlRestream(row, deleteIotRestream)">{{ $tp('删除') }}</el-button>
                      </template>
                    </el-table-column>
                  </el-table>
                </div>
              </template>

              <template v-else>
                <div class="pro-underline-tabs" style="margin-bottom: 14px">
                  <button
                    type="button"
                    class="pro-underline-tab"
                    :class="{ 'is-active': avFeedSubTab === 'channel' }"
                    @click="avFeedSubTab = 'channel'"
                  >
                    {{ $tp('选择通道') }}
                  </button>
                  <button
                    type="button"
                    class="pro-underline-tab"
                    :class="{ 'is-active': avFeedSubTab === 'restream' }"
                    @click="avFeedSubTab = 'restream'"
                  >
                    {{ $tp('推流') }}
                  </button>
                </div>
                <div v-if="avFeedSubTab === 'channel'">
                  <div class="notice-banner" style="margin-bottom: 12px">
                    {{ $tp('选择已绑定通道后可直接前往 WVP / ZLMediaKit 实时预览画面与云台控制。') }}
                  </div>
                  <el-table :data="productDevices" class="pro-table">
                    <el-table-column prop="deviceName" :label="$tp('设备名称')" min-width="150" />
                    <el-table-column prop="deviceId" :label="$tp('设备通道 ID')" min-width="150" />
                    <el-table-column :label="$tp('在线状态')" width="100">
                      <template #default="{ row }">
                        <span class="pro-status-pill" :class="row.onlineStatus === 'ONLINE' ? 'is-green' : 'is-gray'">
                          {{ row.onlineStatus === 'ONLINE' ? $tp('在线') : $tp('离线') }}
                        </span>
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('操作')" width="120" align="right">
                      <template #default="{ row }">
                        <el-button link type="primary" @click="router.push(`/iot-devices/${encodeURIComponent(row.deviceId)}`)">
                          {{ $tp('打开播放器') }}
                        </el-button>
                      </template>
                    </el-table-column>
                  </el-table>
                </div>
                <div v-else>
                  <div class="pro-toolbar">
                    <div class="pro-section-title">{{ $tp('RTMP 实时推流任务') }}</div>
                    <el-button class="pro-btn-primary" @click="restreamDialog.visible = true">
                      <el-icon><Plus /></el-icon>
                      <span>{{ $tp('新增转推目标') }}</span>
                    </el-button>
                  </div>
                  <el-table :data="videoIntegration?.restreams || []" class="pro-table">
                    <el-table-column prop="name" :label="$tp('任务名称')" min-width="150" />
                    <el-table-column prop="targetRtmpUrl" :label="$tp('目标推流地址')" show-overflow-tooltip />
                    <el-table-column prop="sourceStreamUrl" :label="$tp('源流地址')" min-width="150" show-overflow-tooltip />
                    <el-table-column :label="$tp('状态')" width="105">
                      <template #default="{ row }"><el-tooltip :disabled="row.status !== 'ERROR' || !row.lastError" :content="row.lastError || ''"><span class="pro-status-pill" :class="{ PUSHING: 'is-green', ERROR: 'is-red', READY: 'is-blue' }[row.status] || 'is-gray'">{{ $tp(formatDispatchStatus(row.status)) }}</span></el-tooltip></template>
                    </el-table-column>
                    <el-table-column :label="$tp('操作')" min-width="260">
                      <template #default="{ row }">
                        <el-button link type="primary" :disabled="restreamBusy.has(row.id)" @click="controlRestream(row, startIotRestream)">{{ $tp('开始推流') }}</el-button>
                        <el-button link type="primary" :disabled="restreamBusy.has(row.id)" @click="controlRestream(row, stopIotRestream)">{{ $tp('停止推流') }}</el-button>
                        <el-button link type="primary" :disabled="restreamBusy.has(row.id)" @click="controlRestream(row, syncIotRestream)">{{ $tp('刷新状态') }}</el-button>
                        <el-button link type="danger" :disabled="restreamBusy.has(row.id)" @click="controlRestream(row, deleteIotRestream)">{{ $tp('删除') }}</el-button>
                      </template>
                    </el-table-column>
                  </el-table>
                </div>
              </template>
            </template>
          </div>
        </div>
      </div>
    </div>

    <!-- Icon Library Picker Dialog -->
    <el-dialog v-model="iconLibraryDialog.visible" :title="$tp('从图标库选择')" width="520px" class="pro-dialog" append-to-body>
      <div class="icon-picker-grid">
        <button
          v-for="preset in iconPresets"
          :key="preset.key"
          type="button"
          class="icon-preset-item"
          :class="{ 'is-selected': product.iconUrl === preset.key }"
          @click="selectPresetIcon(preset.key)"
        >
          <el-icon :size="24"><component :is="preset.comp" /></el-icon>
          <span>{{ $tp(preset.label) }}</span>
        </button>
      </div>
    </el-dialog>

    <!-- TSL Schema JSON Preview Dialog -->
    <el-dialog v-model="tslJsonDialog.visible" :title="$tp('物模型 TSL Schema')" width="680px" class="pro-dialog" append-to-body>
      <pre class="pro-dark-terminal" style="max-height: 440px">{{ JSON.stringify(tsl, null, 2) }}</pre>
      <template #footer>
        <el-button class="pro-btn-confirm" @click="tslJsonDialog.visible = false">{{ $tp('关闭') }}</el-button>
      </template>
    </el-dialog>

    <!-- TCP Tag Spec Reference Dialog (4 MasterGo Sections) -->
    <el-dialog v-model="tagSpecDialogVisible" :title="$tp('协议标签规则')" width="840px" class="pro-dialog" append-to-body>
      <div class="spec-doc-wrap">
        <div class="spec-sec-title">一、TCP 协议解析</div>
        <p class="spec-desc">设备发给平台的是一组经过特定编码的数据包，平台通过“协议标签”的有序组合解析数据报文并映射到物模型属性。</p>

        <div class="spec-sec-title">二、TCP 协议标签详解</div>
        <table class="pro-zebra-table" style="margin-bottom: 14px">
          <thead>
            <tr>
              <th>{{ $tp('类型') }}</th>
              <th>{{ $tp('协议标签') }}</th>
              <th>{{ $tp('标签含义') }}</th>
            </tr>
          </thead>
          <tbody>
            <tr><td>{{ $tp('数据头标签') }}</td><td><code>[H:数据]</code> / <code>[HE:HEX]</code></td><td>{{ $tp('字符型/16进制数据包起始包头标识') }}</td></tr>
            <tr><td>{{ $tp('分隔符标签') }}</td><td><code>[S:数据]</code> / <code>[SE:HEX]</code> / <code>[SN[长度]]</code></td><td>{{ $tp('两个数据字段之间的分隔符或固定跳过字节数') }}</td></tr>
            <tr><td>{{ $tp('数据标签') }}</td><td><code>[D?]</code> / <code>[STR?]</code> / <code>[D[长度]]</code></td><td>{{ $tp('十进制数值、变长字符串或定长字符提取') }}</td></tr>
            <tr><td>{{ $tp('进制与浮点') }}</td><td><code>[DE[长度]|ABCD]</code> / <code>[DEC[长度]|ABCD]</code> / <code>[DSF[长度]|ABCD]</code></td><td>{{ $tp('16进制整型/整型字符串/浮点型数据，ABCD表示字节顺序') }}</td></tr>
            <tr><td>{{ $tp('坐标标签') }}</td><td><code>[GPS]</code></td><td>{{ $tp('解析度分格式经纬度 (例: 2236.70368,N,11350.37840,E)') }}</td></tr>
            <tr><td>{{ $tp('结束符标签') }}</td><td><code>[T:数据]</code> / <code>[TE:0D0A]</code> / <code>[CRC16]</code> / <code>[CRC8]</code></td><td>{{ $tp('字符/HEX结尾符及低前高后校验位') }}</td></tr>
          </tbody>
        </table>

        <div class="spec-sec-title">三、TCP 协议解析举例</div>
        <div class="spec-example-box">
          <div><strong>例1：字符型十进制</strong> · 数据包：<code>[ASCII] #AA+0023.1+0023.2-0023.1</code></div>
          <div>协议标签：<code>[H:#AA] [D?] [D?] [D?] [TE:0D0A]</code> → 解析数值：<code>23.1</code></div>
          <div style="margin-top: 6px"><strong>例2：16进制整型字符串</strong> · 数据包：<code>[ASCII] +NVn:3,01A4,011D(cr)(lf)</code></div>
          <div>协议标签：<code>[H:+NVn:3] [S:,] [DEC[2]AB] [S:,] [DEC[2]AB] [TE:0D0A]</code> → 解析 <code>0x01A4 = 420</code></div>
          <div style="margin-top: 6px"><strong>例3：16进制整型+CRC16</strong> · 数据包：<code>[HEX] 55 00 01 19 02 BE 5D 35</code></div>
          <div>协议标签：<code>[HE:55 00] [DE[2]AB] [DE[2]AB] [CRC16]</code> → 解析 <code>0x0119 = 281</code>（末两字节为 CRC16）</div>
        </div>

        <div class="spec-sec-title" style="margin-top: 12px">四、协议标签使用规范</div>
        <div class="hint-caption">
          1. 必须包含数据头标签（[H:] 或 [HE:]）；2. [S:数据] 与 [SN[长度]] / [SE:数据] 不能同时出现在同一组；3. [D?] 不能紧邻定长数值/浮点标签无分隔混用。
        </div>
      </div>
    </el-dialog>

    <!-- Batch Add Protocol Tags Dialog -->
    <el-dialog v-model="batchTagDialog.visible" :title="$tp('批量添加协议标签')" width="620px" class="pro-dialog" append-to-body>
      <el-form label-width="100px">
        <el-form-item :label="$tp('分隔符标签')">
          <div class="tag-palette-inline">
            <button type="button" class="pro-tag-chip" @click="addBatchToken('sep', 'S:', '', ',', true)">[S:数据]</button>
            <button type="button" class="pro-tag-chip" @click="addBatchToken('sep', 'SE:', '', '2C', true)">[SE:数据]</button>
            <button type="button" class="pro-tag-chip" @click="addBatchToken('sep', 'SN[', ']', '4', true)">[SN[长度]]</button>
            <button type="button" class="pro-tag-chip" @click="addBatchToken('sep', 'S?', '', '', false)">[S?]</button>
          </div>
        </el-form-item>
        <el-form-item :label="$tp('数据标签')">
          <div class="tag-palette-inline">
            <button type="button" class="pro-tag-chip" @click="selectBatchTemplate('data', 'D?', '', '', false)">[D?]</button>
            <button type="button" class="pro-tag-chip" @click="selectBatchTemplate('data', 'STR?', '', '', false)">[STR?]</button>
            <button type="button" class="pro-tag-chip" @click="selectBatchTemplate('data', 'D[', ']', '4', true)">[D[长度]]</button>
            <button type="button" class="pro-tag-chip" @click="selectBatchTemplate('data', 'DE[', '', '2]|ABCD', true)">[DE[长度]|数据]</button>
            <button type="button" class="pro-tag-chip" @click="selectBatchTemplate('data', 'DEC[', '', '2]|ABCD', true)">[DEC[长度]|数据]</button>
            <button type="button" class="pro-tag-chip" @click="selectBatchTemplate('data', 'DSF[', '', '4]|ABCD', true)">[DSF[长度]|数据]</button>
            <button type="button" class="pro-tag-chip" @click="selectBatchTemplate('data', 'GPS', '', '', false)">[GPS]</button>
          </div>
        </el-form-item>
        <el-form-item :label="$tp('添加数量')" required>
          <div class="meta-row">
            <el-input-number v-model="batchTagDialog.count" :min="1" :max="20" />
            <el-button class="pro-btn-soft" @click="generateBatchTokens">{{ $tp('生成批量标签') }}</el-button>
          </div>
        </el-form-item>
        <div class="proto-token-editor" style="margin-top: 8px">
          <div v-if="!batchTagDialog.rows.length" class="hint-caption">{{ $tp('点击上方标签或输入数量后点击“生成批量标签”') }}</div>
          <div v-for="(tok, idx) in batchTagDialog.rows" :key="tok.uid" class="proto-token-chip" :class="tok.toneClass">
            <span class="tok-bracket">[{{ tok.prefix }}</span>
            <input v-if="tok.editable" v-model="tok.value" class="tok-inline-input" />
            <span v-if="tok.suffix" class="tok-bracket">{{ tok.suffix }}</span>
            <span class="tok-bracket">]</span>
            <button type="button" class="tok-op-btn is-danger" @click="batchTagDialog.rows.splice(idx, 1)">
              <el-icon><Delete /></el-icon>
            </button>
          </div>
        </div>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="batchTagDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="confirmBatchTags">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Schema View Attributes Dialog -->
    <el-dialog v-model="viewMetaDialog.visible" :title="$tp('界面属性')" width="480px" class="pro-dialog" append-to-body>
      <el-descriptions v-if="viewMetaDialog.card" :column="1" border>
        <el-descriptions-item :label="$tp('界面名称')">{{ $tp(viewMetaDialog.card.title) }}</el-descriptions-item>
        <el-descriptions-item :label="$tp('界面标识')">{{ viewMetaDialog.card.key }}</el-descriptions-item>
        <el-descriptions-item :label="$tp('功能说明')">{{ $tp(viewMetaDialog.card.sub) }}</el-descriptions-item>
        <el-descriptions-item :label="$tp('关联物模型字段数')">{{ (tsl.properties || []).length }}</el-descriptions-item>
        <el-descriptions-item :label="$tp('默认显示')">{{ defaultViewKeys.includes(viewMetaDialog.card.key) ? $tp('是') : $tp('否') }}</el-descriptions-item>
      </el-descriptions>
      <template #footer>
        <el-button class="pro-btn-confirm" @click="viewMetaDialog.visible = false">{{ $tp('关闭') }}</el-button>
      </template>
    </el-dialog>

    <!-- Property Dialog -->
    <el-dialog v-model="propDialog.visible" :title="$tp('属性定义')" width="480px" class="pro-dialog" append-to-body>
      <el-form label-width="100px">
        <el-form-item :label="$tp('标识符')" required><el-input v-model="propDialog.form.identifier" /></el-form-item>
        <el-form-item :label="$tp('属性名称')" required><el-input v-model="propDialog.form.name" /></el-form-item>
        <el-form-item :label="$tp('数据类型')">
          <el-select v-model="propDialog.form.dataType" style="width: 100%">
            <el-option label="DOUBLE" value="DOUBLE" />
            <el-option label="FLOAT" value="FLOAT" />
            <el-option label="INT" value="INT" />
            <el-option label="NUMERIC" value="NUMERIC" />
            <el-option label="BOOL" value="BOOL" />
            <el-option label="STRING" value="STRING" />
            <el-option label="ENUM" value="ENUM" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('读写权限')">
          <el-select v-model="propDialog.form.accessMode" style="width: 100%">
            <el-option :label="$tp('只读 (r)')" value="r" />
            <el-option :label="$tp('读写 (rw)')" value="rw" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('最小值')"><el-input-number v-model="propDialog.form.min" /></el-form-item>
        <el-form-item :label="$tp('最大值')"><el-input-number v-model="propDialog.form.max" /></el-form-item>
        <el-form-item :label="$tp('单位')"><el-input v-model="propDialog.form.unit" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="propDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="savePropDialog">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Event Dialog -->
    <el-dialog v-model="eventDialog.visible" :title="$tp('新增事件')" width="460px" class="pro-dialog" append-to-body>
      <el-form label-width="100px">
        <el-form-item :label="$tp('标识符')" required><el-input v-model="eventDialog.form.identifier" /></el-form-item>
        <el-form-item :label="$tp('事件名称')" required><el-input v-model="eventDialog.form.name" /></el-form-item>
        <el-form-item :label="$tp('事件级别')">
          <el-select v-model="eventDialog.form.level" style="width: 100%">
            <el-option label="info" value="info" />
            <el-option label="alert" value="alert" />
            <el-option label="error" value="error" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="eventDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="saveEventDialog">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Service Dialog -->
    <el-dialog v-model="serviceDialog.visible" :title="$tp('新增控制指令')" width="460px" class="pro-dialog" append-to-body>
      <el-form label-width="100px">
        <el-form-item :label="$tp('指令标识')" required><el-input v-model="serviceDialog.form.identifier" /></el-form-item>
        <el-form-item :label="$tp('指令名称')" required><el-input v-model="serviceDialog.form.name" /></el-form-item>
        <el-form-item :label="$tp('调用方式')">
          <el-select v-model="serviceDialog.form.callType" style="width: 100%">
            <el-option label="sync" value="sync" />
            <el-option label="async" value="async" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="serviceDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="saveServiceDialog">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Add/Edit Trigger Dialog (Grouped by §3 spec: 基本信息 / 触发条件 / 通知设置 / 联动及转发) -->
    <el-dialog
      v-model="triggerDialog.visible"
      :title="triggerDialog.form.id ? $tp('编辑触发器') : $tp('添加触发器')"
      width="680px"
      class="pro-dialog"
      append-to-body
    >
      <el-form label-width="115px">
        <div class="pro-section-title" style="margin-bottom: 12px">{{ $tp('基本信息') }}</div>
        <el-form-item :label="$tp('触发器名称')" required>
          <el-input v-model="triggerDialog.form.name" :placeholder="$tp('请输入触发器名称')" />
        </el-form-item>

        <div class="pro-section-title" style="margin: 16px 0 12px">{{ $tp('触发条件') }}</div>
        <el-form-item :label="$tp('监控字段')" required>
          <el-select v-model="triggerDialog.form.identifier" style="width: 100%">
            <el-option v-for="p in tsl.properties" :key="p.identifier" :label="`${p.name} (${p.identifier})`" :value="p.identifier" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('条件规则')">
          <div class="meta-row" style="width: 100%">
            <el-select v-model="triggerDialog.form.conditionOp" style="width: 210px">
              <el-option :label="$tp('数值高于 X')" value="GT" />
              <el-option :label="$tp('数值高于或等于 X')" value="GTE" />
              <el-option :label="$tp('数值低于 X')" value="LT" />
              <el-option :label="$tp('数值低于或等于 X')" value="LTE" />
              <el-option :label="$tp('超出区间 (高于 X 或低于 Y)')" value="OUT_OF_RANGE" />
              <el-option :label="$tp('等于 X')" value="EQ" />
            </el-select>
            <el-input-number v-model="triggerDialog.form.thresholdX" placeholder="X" />
            <template v-if="triggerDialog.form.conditionOp === 'OUT_OF_RANGE'">
              <span class="hint-caption">Y:</span>
              <el-input-number v-model="triggerDialog.form.thresholdY" placeholder="Y" />
            </template>
          </div>
        </el-form-item>
        <el-form-item :label="$tp('报警信息模板')">
          <div class="field-block" style="width: 100%">
            <el-select
              v-model="triggerDialog.templatePreset"
              clearable
              :placeholder="$tp('选择常用报警信息模板')"
              style="width: 260px"
              @change="applyAlarmTemplatePreset"
            >
              <el-option :label="$tp('系统默认报警信息')" value="设备 ${deviceId} 指标 ${identifier} 触发告警 (${value})" />
              <el-option :label="$tp('传感器异常')" value="传感器异常提醒：${deviceId} 当前 ${identifier}=${value}" />
              <el-option :label="$tp('设备超阈值告警')" value="越限告警：${deviceId} ${identifier} 实测值 ${value} 超出安全范围" />
            </el-select>
            <el-input v-model="triggerDialog.form.alarmTemplate" :placeholder="$tp('支持 ${deviceId}、${identifier}、${value} 占位符')" />
          </div>
        </el-form-item>
        <el-form-item :label="$tp('持续分钟')">
          <div class="meta-row">
            <el-input-number v-model="triggerDialog.form.durationMinutes" :min="0" />
            <span class="hint-caption">{{ $tp('防抖冷却 (秒)') }}：</span>
            <el-input-number v-model="triggerDialog.form.cooldownSeconds" :min="1" />
          </div>
        </el-form-item>

        <div class="pro-section-title" style="margin: 16px 0 12px">{{ $tp('通知设置') }}</div>
        <el-form-item :label="$tp('报警联系人')">
          <el-input v-model="triggerDialog.contactsText" :placeholder="$tp('多个联系人请用逗号分隔，例如：张三, 李四')" />
        </el-form-item>
        <el-form-item :label="$tp('报警方式')">
          <el-checkbox-group v-model="triggerDialog.channels">
            <el-checkbox value="WEB_INBOX">{{ $tp('站内信') }}</el-checkbox>
            <el-checkbox value="PHONE">{{ $tp('电话提醒') }}</el-checkbox>
            <el-checkbox value="SMS">{{ $tp('短信提醒') }}</el-checkbox>
            <el-checkbox value="APP_MSG">{{ $tp('应用号消息提醒') }}</el-checkbox>
            <el-checkbox value="TOP_BAR">{{ $tp('顶部通知栏消息提醒') }}</el-checkbox>
          </el-checkbox-group>
        </el-form-item>

        <div class="pro-section-title" style="margin: 16px 0 12px">{{ $tp('联动及转发') }}</div>
        <el-form-item :label="$tp('是否启用联动')">
          <el-radio-group v-model="triggerDialog.linkage">
            <el-radio :value="true">{{ $tp('是') }}</el-radio>
            <el-radio :value="false">{{ $tp('否') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <template v-if="triggerDialog.linkage">
          <el-form-item :label="$tp('目标设备ID')">
            <el-select
              v-model="triggerDialog.form.linkageTargetDeviceId"
              filterable
              allow-create
              default-first-option
              clearable
              style="width: 100%"
              :placeholder="$tp('选择或输入跨模型联动目标设备')"
              @change="onLinkageTargetChange"
            >
              <el-option
                v-for="dev in linkageDeviceOptions"
                :key="dev.deviceId"
                :label="`${dev.deviceName} (${dev.deviceId}) · ${$tp(formatNodeType(dev.nodeType))}`"
                :value="dev.deviceId"
              />
            </el-select>
          </el-form-item>
          <el-form-item :label="$tp('联动指令')">
            <el-select
              v-model="triggerDialog.form.linkageServiceIdentifier"
              filterable
              allow-create
              default-first-option
              clearable
              style="width: 100%"
              :placeholder="$tp('选择或输入目标设备服务指令')"
            >
              <el-option
                v-for="svc in targetDeviceServiceOptions"
                :key="svc.identifier"
                :label="`${svc.name} (${svc.identifier})`"
                :value="svc.identifier"
              />
            </el-select>
          </el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="triggerDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="submitTrigger">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Alarm Logs Drawer -->
    <el-drawer v-model="alarmDrawer.visible" :title="$tp('报警记录')" size="68%" class="pro-drawer">
      <div class="pro-toolbar">
        <div class="pro-toolbar-left" />
        <el-input v-model="alarmDrawer.keyword" class="pro-search-pill" clearable :placeholder="$tp('搜索设备ID / 报警内容')">
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
      </div>
      <el-table :data="filteredAlarmLogs" class="pro-table">
        <el-table-column type="index" :label="$tp('序号')" width="68" />
        <el-table-column prop="deviceId" :label="$tp('设备ID')" width="150" />
        <el-table-column prop="identifier" :label="$tp('监控字段')" width="120" />
        <el-table-column prop="triggerValue" :label="$tp('触发值')" width="100" />
        <el-table-column prop="alarmMessage" :label="$tp('报警内容')" show-overflow-tooltip />
        <el-table-column prop="createdAt" :label="$tp('报警时间')" width="170" />
      </el-table>
    </el-drawer>

    <!-- Schedule Dialog (MasterGo Full UX: execMode / cycleType / startTime / endTime / AI + CommonExpressions) -->
    <el-dialog
      v-model="scheduleDialog.visible"
      :title="scheduleDialog.form.id ? $tp('编辑定时任务') : $tp('添加定时任务')"
      width="660px"
      class="pro-dialog"
      append-to-body
      destroy-on-close
    >
      <el-form label-width="115px">
        <el-form-item :label="$tp('任务名称')" required>
          <el-input v-model="scheduleDialog.form.name" :placeholder="$tp('请输入任务名称')" />
        </el-form-item>
        <el-form-item :label="$tp('执行方式')">
          <div class="pro-stage-pills" style="margin-bottom: 0">
            <button
              type="button"
              class="pro-stage-pill"
              :class="{ 'is-active': scheduleDialog.form.execMode === 'IMMEDIATE' }"
              @click="scheduleDialog.form.execMode = 'IMMEDIATE'"
            >
              {{ $tp('即时') }}
            </button>
            <button
              type="button"
              class="pro-stage-pill"
              :class="{ 'is-active': scheduleDialog.form.execMode !== 'IMMEDIATE' }"
              @click="scheduleDialog.form.execMode = 'RECURRING'"
            >
              {{ $tp('循环') }}
            </button>
          </div>
        </el-form-item>

        <template v-if="scheduleDialog.form.execMode !== 'IMMEDIATE'">
          <el-form-item :label="$tp('循环设置')">
            <div class="pro-stage-pills" style="margin-bottom: 0">
              <button
                v-for="cy in cycleOptions"
                :key="cy.value"
                type="button"
                class="pro-stage-pill"
                :class="{ 'is-active': scheduleDialog.form.cycleType === cy.value }"
                @click="scheduleDialog.form.cycleType = cy.value"
              >
                {{ $tp(cy.label) }}
              </button>
            </div>
          </el-form-item>

          <el-form-item :label="$tp('调度窗口')">
            <div class="schedule-box-vertical">
              <div class="schedule-row">
                <span class="sched-lbl">* {{ $tp('开始时间') }}</span>
                <el-date-picker
                  v-model="scheduleDialog.form.startTime"
                  type="datetime"
                  value-format="YYYY-MM-DD HH:mm:ss"
                  :placeholder="$tp('选择日期时间')"
                  style="width: 220px"
                />
              </div>
              <div class="schedule-row">
                <span class="sched-lbl">{{ $tp('触发时间') }}</span>
                <el-time-picker
                  v-model="scheduleDialog.form.triggerTime"
                  value-format="HH:mm:ss"
                  :placeholder="$tp('触发时间')"
                  style="width: 150px"
                />
                <span class="hint-caption">{{ $tp('固定时区') }}：Asia/Shanghai</span>
              </div>
              <div v-if="scheduleDialog.form.cycleType === 'EVERY_N_DAYS'" class="schedule-row">
                <span class="sched-lbl">{{ $tp('每隔') }}</span>
                <el-input-number v-model="scheduleDialog.form.intervalDays" :min="1" :max="365" />
                <span class="hint-caption">{{ $tp('天') }}</span>
              </div>
              <div class="schedule-row">
                <span class="sched-lbl">* {{ $tp('结束时间') }}</span>
                <el-date-picker
                  v-model="scheduleDialog.form.endTime"
                  type="datetime"
                  value-format="YYYY-MM-DD HH:mm:ss"
                  :placeholder="$tp('选择日期时间')"
                  style="width: 220px"
                />
              </div>
              <div class="hint-caption">
                {{ $tp('说明：在开始时间点触发后，按循环周期与触发时间点自动调度下发，直到结束时间为止。') }}
              </div>
            </div>
          </el-form-item>
        </template>

        <el-form-item :label="$tp('下发指令')" required>
          <el-select v-model="scheduleDialog.form.serviceIdentifier" style="width: 100%">
            <el-option v-for="s in tsl.services" :key="s.identifier" :label="`${s.name} (${s.identifier})`" :value="s.identifier" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('下发参数 (JSON)')">
          <el-input v-model="scheduleDialog.form.commandPayloadJson" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item :label="$tp('任务描述')">
          <div class="pro-ai-field-wrap" style="width: 100%">
            <div class="pro-ai-field-main">
              <el-input
                v-model="scheduleDialog.form.description"
                type="textarea"
                :rows="3"
                maxlength="200"
                show-word-limit
                :placeholder="$tp('请输入描述')"
              />
            </div>
            <button
              type="button"
              class="pro-ai-btn"
              :disabled="scheduleDialog.aiGenerating"
              :title="$tp('点击使用 OortCloud AI 一键生成描述')"
              @click="handleGenerateScheduleDescription"
            >
              <el-icon v-if="scheduleDialog.aiGenerating" class="is-loading"><Loading /></el-icon>
              <oort-svg-icon v-else width="14" height="14" name="ai" />
              <span>{{ scheduleDialog.aiGenerating ? $tp('生成中') : 'AI' }}</span>
            </button>
          </div>
          <div class="pro-phrase-bar">
            <CommonExpressions :content="scheduleDialog.form.description" @selectContent="onSelectSchedulePhrase" />
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="scheduleDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="submitSchedule">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Schedule Execution Logs Drawer -->
    <el-drawer v-model="scheduleLogDrawer.visible" :title="$tp('定时任务执行日志')" size="64%" class="pro-drawer">
      <el-table v-loading="scheduleLogDrawer.loading" :data="scheduleLogDrawer.logs" class="pro-table">
        <el-table-column type="index" :label="$tp('序号')" width="68" />
        <el-table-column prop="taskId" :label="$tp('任务ID')" width="150" show-overflow-tooltip />
        <el-table-column prop="deviceId" :label="$tp('设备ID')" width="140" show-overflow-tooltip />
        <el-table-column prop="commandMessageId" :label="$tp('指令流水号')" width="160" show-overflow-tooltip />
        <el-table-column prop="status" :label="$tp('状态')" width="100">
          <template #default="{ row }">
            <span class="pro-status-pill" :class="row.status === 'DISPATCHED' || row.status === 'SUCCESS' ? 'is-green' : (row.status === 'FAILED' ? 'is-red' : 'is-amber')">
              {{ $tp(formatDispatchStatus(row.status)) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="errorMessage" :label="$tp('说明')" show-overflow-tooltip />
        <el-table-column prop="executedAt" :label="$tp('执行时间')" width="170" />
      </el-table>
    </el-drawer>

    <!-- Webhook Dialog -->
    <el-dialog v-model="webhookDialog.visible" :title="webhookDialog.id ? $tp('编辑 API Webhook 转发') : $tp('新增 API Webhook 转发')" width="480px" class="pro-dialog" append-to-body>
      <el-form label-width="100px">
        <el-form-item :label="$tp('规则名称')" required><el-input v-model="webhookDialog.name" /></el-form-item>
        <el-form-item label="URL" required><el-input v-model="webhookDialog.url" placeholder="https://example.com/hook" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="webhookDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="submitWebhook">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- OSS File Route Dialog -->
    <el-dialog v-model="ossRouteDialog.visible" :title="ossRouteDialog.id ? $tp('编辑 OSS 文件路由') : $tp('绑定 OSS 文件路由')" width="500px" class="pro-dialog" append-to-body>
      <el-form label-width="110px">
        <el-form-item :label="$tp('规则名称')" required><el-input v-model="ossRouteDialog.name" /></el-form-item>
        <el-form-item :label="$tp('存储配置标识')"><el-input v-model="ossRouteDialog.ossConfigKey" placeholder="default" /></el-form-item>
        <el-form-item :label="$tp('归档子目录')"><el-input v-model="ossRouteDialog.pathSuffix" placeholder="records" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="ossRouteDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="submitOssRoute">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Sandbox Codec Dialog (NO .so/.dll allowed!) -->
    <el-dialog v-model="codecDialog.visible" :title="codecDialog.form.id ? $tp('编辑解释器') : $tp('新建解释器')" width="620px" class="pro-dialog" append-to-body>
      <el-form label-width="100px">
        <el-form-item :label="$tp('解释器名称')" required><el-input v-model="codecDialog.form.name" /></el-form-item>
        <el-form-item :label="$tp('编解码类型')">
          <el-select v-model="codecDialog.form.codecType" style="width: 100%">
            <el-option :label="$tp('JSONPath 映射')" value="JSONPATH" />
            <el-option :label="$tp('受限沙箱脚本 (Lua/JS)')" value="SANDBOX_SCRIPT" />
            <el-option :label="$tp('协议标签规则')" value="TAG_RULE" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('编辑模式')">
          <el-radio-group v-model="codecDialog.mode">
            <el-radio value="online">{{ $tp('在线编辑') }}</el-radio>
            <el-radio value="upload">{{ $tp('上传脚本文件') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="codecDialog.mode === 'upload'" :label="$tp('选择文件')">
          <div class="codec-dropzone" @click="triggerCodecFileUpload">
            <el-icon :size="24" color="#2468f2"><UploadFilled /></el-icon>
            <span>{{ $tp('点击选择受限规则脚本，仅支持 .json / .js（永久禁止 .so / .dll）') }}</span>
          </div>
          <input
            ref="codecFileInputRef"
            type="file"
            accept=".json,.js,.txt"
            style="display: none"
            @change="onCodecFileSelected"
          />
        </el-form-item>
        <el-form-item :label="$tp('脚本 / 映射')">
          <div class="pro-dark-terminal" style="width: 100%">
            <el-input
              v-model="codecDialog.form.scriptContent"
              type="textarea"
              :rows="8"
              placeholder='{"temperature": "$.payload.temp", "humidity": "$.payload.hum"}'
            />
          </div>
        </el-form-item>
        <el-form-item :label="$tp('字段映射与缩放 JSON')">
          <el-input
            v-model="codecDialog.form.mappingJson"
            type="textarea"
            :rows="3"
            placeholder='{"field0":{"identifier":"temperature","scale":0.1},"field1":{"identifier":"humidity","scale":0.1}}'
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="codecDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="submitCodec">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Gateway Endpoint Dialog -->
    <el-dialog
      v-model="gatewayDialog.visible"
      :title="gatewayDialog.form.id ? $tp('编辑接入网关') : $tp('新增接入网关')"
      width="640px"
      class="pro-dialog"
      append-to-body
    >
      <el-form label-width="110px">
        <div class="pro-form-grid-2">
          <el-form-item :label="$tp('通道名称')" required>
            <el-input v-model="gatewayDialog.form.name" :placeholder="$tp('例如：车间 Modbus 电表')" />
          </el-form-item>
          <el-form-item :label="$tp('接入协议')" required>
            <el-select v-model="gatewayDialog.form.protocolType" style="width: 100%" @change="onGatewayProtoTypeChange">
              <el-option label="TCP 透传 / 协议标签" value="TCP" />
              <el-option label="TCP JSON" value="TCP_JSON" />
              <el-option label="Modbus TCP" value="MODBUS_TCP" />
              <el-option label="Modbus RTU (TCP)" value="MODBUS_RTU" />
              <el-option label="CoAP (UDP)" value="COAP" />
            </el-select>
          </el-form-item>
          <el-form-item :label="gatewayDialog.form.transportMode === 'CLIENT_POLL' ? $tp('目标主机 IP') : $tp('监听绑定 IP')">
            <el-input v-model="gatewayDialog.form.host" placeholder="127.0.0.1" />
          </el-form-item>
          <el-form-item :label="gatewayDialog.form.transportMode === 'CLIENT_POLL' ? $tp('目标端口') : $tp('监听端口 (0自动)')">
            <el-input-number v-model="gatewayDialog.form.port" :min="0" :max="65535" style="width: 100%" />
          </el-form-item>
          <el-form-item :label="$tp('默认绑定设备')">
            <el-select v-model="gatewayDialog.form.deviceId" clearable filterable style="width: 100%" :placeholder="$tp('可选：帧内无设备ID时使用')">
              <el-option v-for="d in productDevices" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
            </el-select>
          </el-form-item>
          <el-form-item :label="$tp('关联解析器')">
            <el-select v-model="gatewayDialog.form.codecId" clearable style="width: 100%" :placeholder="$tp('自动匹配启用解析器')">
              <el-option v-for="c in codecs" :key="c.id" :label="`${c.name} (${formatCodecType(c.codecType)})`" :value="c.id" />
            </el-select>
          </el-form-item>
          <template v-if="gatewayDialog.form.protocolType === 'MODBUS_TCP' || gatewayDialog.form.protocolType === 'MODBUS_RTU'">
            <el-form-item :label="$tp('从站地址 (Slave ID)')">
              <el-input-number v-model="gatewayDialog.form.slaveId" :min="1" :max="247" style="width: 100%" />
            </el-form-item>
            <el-form-item :label="$tp('轮询周期 (秒)')">
              <el-input-number v-model="gatewayDialog.form.pollIntervalSeconds" :min="5" :max="3600" style="width: 100%" />
            </el-form-item>
          </template>
          <el-form-item v-else :label="$tp('帧分隔符 / 结束符')">
            <el-input v-model="gatewayDialog.form.frameDelimiter" placeholder="\r\n 或留空按二进制分帧" />
          </el-form-item>
        </div>

        <el-form-item v-if="gatewayDialog.form.protocolType === 'MODBUS_TCP' || gatewayDialog.form.protocolType === 'MODBUS_RTU'" :label="$tp('寄存器点表 JSON')">
          <div style="width: 100%">
            <div style="margin-bottom: 6px">
              <el-button class="pro-btn-soft" size="small" @click="applyModbusRegisterPreset">
                {{ $tp('填入温湿度电表点表示例') }}
              </el-button>
            </div>
            <el-input
              v-model="gatewayDialog.form.registerMappingJson"
              type="textarea"
              :rows="4"
              placeholder='[{"identifier":"temperature","address":0,"functionCode":3,"dataType":"INT16","scale":0.1}]'
            />
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="gatewayDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="gatewayDialog.saving" @click="submitGateway">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Gateway Frame Simulate Dialog -->
    <el-dialog
      v-model="gatewaySimDialog.visible"
      :title="$tp('模拟网关帧上报')"
      width="580px"
      class="pro-dialog"
      append-to-body
    >
      <el-form label-width="96px">
        <el-form-item :label="$tp('目标设备')">
          <el-select v-model="gatewaySimDialog.deviceId" clearable filterable style="width: 100%" :placeholder="$tp('默认使用网关注册绑定设备')">
            <el-option v-for="d in productDevices" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('报文格式')">
          <div class="pro-toolbar" style="width: 100%; margin-bottom: 0">
            <el-radio-group v-model="gatewaySimDialog.payloadFormat">
              <el-radio value="HEX">HEX</el-radio>
              <el-radio value="ASCII">ASCII</el-radio>
              <el-radio value="JSON">JSON</el-radio>
              <el-radio value="MODBUS_HEX">Modbus PDU</el-radio>
            </el-radio-group>
            <el-button class="pro-btn-soft" size="small" @click="fillGatewaySimSample">
              {{ $tp('填入测试帧') }}
            </el-button>
          </div>
        </el-form-item>
        <el-form-item :label="$tp('上报报文')">
          <div class="pro-dark-terminal" style="width: 100%">
            <el-input v-model="gatewaySimDialog.payload" type="textarea" :rows="4" />
          </div>
        </el-form-item>
        <el-form-item v-if="gatewaySimDialog.result" :label="$tp('解析结果')">
          <pre class="pro-dark-terminal" style="width: 100%; max-height: 180px">{{ JSON.stringify(gatewaySimDialog.result, null, 2) }}</pre>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="gatewaySimDialog.visible = false">{{ $tp('关闭') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="gatewaySimDialog.running" @click="submitGatewaySimulate">{{ $tp('执行模拟上报') }}</el-button>
      </template>
    </el-dialog>

    <!-- Restream Dialog -->
    <el-dialog v-model="restreamDialog.visible" :title="$tp('新增多路转推目标')" width="480px" class="pro-dialog" append-to-body>
      <el-form label-width="100px">
        <el-form-item :label="$tp('任务名称')" required><el-input v-model="restreamDialog.name" /></el-form-item>
        <el-form-item :label="$tp('源流地址')"><el-input v-model.trim="restreamDialog.sourceStreamUrl" :placeholder="$tp('例如：rtsp://192.168.1.100:554/stream1')" /></el-form-item>
        <el-form-item :label="$tp('RTMP 地址')" required><el-input v-model="restreamDialog.url" placeholder="rtmp://live.example.com/app/stream" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="restreamDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="submitRestream">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- MQ Forward Dialog -->
    <el-dialog
      v-model="mqDialog.visible"
      :title="mqDialog.form.id ? $tp('编辑 MQ 转发规则') : $tp('新增 MQ 转发规则')"
      width="620px"
      class="pro-dialog"
      append-to-body
    >
      <el-form label-width="115px">
        <el-form-item :label="$tp('规则名称')" required>
          <el-input v-model="mqDialog.form.name" maxlength="64" :placeholder="$tp('例如：生产环境遥测告警队列')" />
        </el-form-item>
        <el-form-item :label="$tp('队列类型')" required>
          <el-radio-group v-model="mqDialog.form.mqType" @change="onMqTypeChange">
            <el-radio-button label="RABBITMQ">RabbitMQ</el-radio-button>
            <el-radio-button label="KAFKA">Kafka</el-radio-button>
            <el-radio-button label="MQTT">{{ $tp('MQTT 桥接') }}</el-radio-button>
          </el-radio-group>
        </el-form-item>

        <template v-if="mqDialog.form.mqType === 'RABBITMQ'">
          <div class="pro-form-grid-2">
            <el-form-item :label="$tp('主机地址')" required>
              <el-input v-model="mqDialog.form.host" placeholder="192.168.60.100" />
            </el-form-item>
            <el-form-item :label="$tp('端口')" required>
              <el-input-number v-model="mqDialog.form.port" :min="1" :max="65535" controls-position="right" style="width: 100%" />
            </el-form-item>
          </div>
          <div class="pro-form-grid-2">
            <el-form-item label="Virtual Host">
              <el-input v-model="mqDialog.form.virtualHost" placeholder="/" />
            </el-form-item>
            <el-form-item :label="$tp('启用 TLS')">
              <el-switch v-model="mqDialog.form.useTls" @change="onMqTlsChange" />
            </el-form-item>
          </div>
          <div class="pro-form-grid-2">
            <el-form-item :label="$tp('用户名')">
              <el-input v-model="mqDialog.form.username" placeholder="guest" />
            </el-form-item>
            <el-form-item :label="$tp('密码')">
              <el-input
                v-model="mqDialog.form.password"
                type="password"
                show-password
                autocomplete="new-password"
                :placeholder="mqDialog.form.hasPassword ? $tp('已加密保存，留空则保持原密码') : $tp('请输入密码')"
              />
            </el-form-item>
          </div>
          <div class="pro-form-grid-2">
            <el-form-item label="Exchange">
              <el-input v-model="mqDialog.form.exchange" placeholder="amq.topic" />
            </el-form-item>
            <el-form-item label="Routing Key">
              <el-input v-model="mqDialog.form.routingKey" placeholder="vls.${productKey}.${deviceId}" />
            </el-form-item>
          </div>
        </template>

        <template v-else-if="mqDialog.form.mqType === 'KAFKA'">
          <el-form-item label="Bootstrap" required>
            <el-input v-model="mqDialog.form.bootstrapServers" placeholder="192.168.60.100:9092,192.168.60.101:9092" />
          </el-form-item>
          <el-form-item label="Topic" required>
            <el-input v-model="mqDialog.form.topic" placeholder="vls-iot-telemetry" />
          </el-form-item>
          <el-form-item :label="$tp('安全协议')">
            <el-select v-model="mqDialog.form.securityProtocol" style="width: 100%">
              <el-option label="PLAINTEXT" value="PLAINTEXT" />
              <el-option label="SASL_PLAINTEXT" value="SASL_PLAINTEXT" />
              <el-option label="SASL_SSL" value="SASL_SSL" />
            </el-select>
          </el-form-item>
          <template v-if="mqDialog.form.securityProtocol !== 'PLAINTEXT'">
            <div class="pro-form-grid-2">
              <el-form-item :label="$tp('认证机制')">
                <el-select v-model="mqDialog.form.saslMechanism" style="width: 100%">
                  <el-option label="PLAIN" value="PLAIN" />
                  <el-option label="SCRAM-SHA-256" value="SCRAM-SHA-256" />
                  <el-option label="SCRAM-SHA-512" value="SCRAM-SHA-512" />
                </el-select>
              </el-form-item>
              <el-form-item :label="$tp('SASL 用户名')" required>
                <el-input v-model="mqDialog.form.saslUsername" />
              </el-form-item>
            </div>
            <el-form-item :label="$tp('SASL 密码')">
              <el-input
                v-model="mqDialog.form.saslPassword"
                type="password"
                show-password
                autocomplete="new-password"
                :placeholder="mqDialog.form.hasSaslPassword ? $tp('已加密保存，留空则保持原密码') : $tp('请输入 SASL 密码')"
              />
            </el-form-item>
          </template>
        </template>

        <template v-else>
          <div class="pro-form-grid-2">
            <el-form-item :label="$tp('主机地址')" required>
              <el-input v-model="mqDialog.form.host" placeholder="192.168.60.100" />
            </el-form-item>
            <el-form-item :label="$tp('端口')" required>
              <el-input-number v-model="mqDialog.form.port" :min="1" :max="65535" controls-position="right" style="width: 100%" />
            </el-form-item>
          </div>
          <div class="pro-form-grid-2">
            <el-form-item :label="$tp('目标 Topic')" required>
              <el-input v-model="mqDialog.form.topic" placeholder="bridge/vls/${deviceId}/up" />
            </el-form-item>
            <el-form-item label="QoS">
              <el-select v-model="mqDialog.form.qos" style="width: 100%">
                <el-option label="0 (At most once)" :value="0" />
                <el-option label="1 (At least once)" :value="1" />
              </el-select>
            </el-form-item>
          </div>
          <div class="pro-form-grid-2">
            <el-form-item label="Client ID">
              <el-input v-model="mqDialog.form.clientId" :placeholder="$tp('留空则自动生成')" />
            </el-form-item>
            <el-form-item :label="$tp('启用 TLS')">
              <el-switch v-model="mqDialog.form.useTls" @change="onMqTlsChange" />
            </el-form-item>
          </div>
          <div class="pro-form-grid-2">
            <el-form-item :label="$tp('用户名')">
              <el-input v-model="mqDialog.form.username" />
            </el-form-item>
            <el-form-item :label="$tp('密码')">
              <el-input
                v-model="mqDialog.form.password"
                type="password"
                show-password
                autocomplete="new-password"
                :placeholder="mqDialog.form.hasPassword ? $tp('已加密保存，留空则保持原密码') : $tp('请输入密码')"
              />
            </el-form-item>
          </div>
        </template>

        <el-form-item :label="$tp('启用状态')">
          <el-switch v-model="mqDialog.form.enabled" :active-value="1" :inactive-value="0" />
        </el-form-item>
      </el-form>

      <el-alert
        v-if="mqDialog.testResult"
        class="route-test-banner"
        :type="mqDialog.testResult.ok ? 'success' : 'error'"
        show-icon
        :closable="false"
        :title="mqDialog.testResult.ok
          ? `${mqDialog.testResult.message} (${mqDialog.testResult.latencyMs || 1} ms)`
          : mqDialog.testResult.message"
      />

      <template #footer>
        <el-button :loading="mqDialog.testing" @click="handleTestMqForm">{{ $tp('测试连接') }}</el-button>
        <el-button class="pro-btn-cancel" @click="mqDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="mqDialog.saving" @click="submitMq">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- External DB Sync Dialog -->
    <el-dialog
      v-model="dbDialog.visible"
      :title="dbDialog.form.id ? $tp('编辑外部数据库同步') : $tp('新增外部数据库同步')"
      width="740px"
      class="pro-dialog"
      append-to-body
    >
      <el-form label-width="115px">
        <el-form-item :label="$tp('规则名称')" required>
          <el-input v-model="dbDialog.form.name" maxlength="64" :placeholder="$tp('例如：业务分析库实时入库')" />
        </el-form-item>
        <el-form-item :label="$tp('数据库类型')" required>
          <el-radio-group v-model="dbDialog.form.dbType" @change="onDbTypeChange">
            <el-radio-button label="MYSQL">MySQL</el-radio-button>
            <el-radio-button label="POSTGRESQL">PostgreSQL</el-radio-button>
            <el-radio-button label="SQLSERVER">SQL Server</el-radio-button>
            <el-radio-button label="ORACLE">Oracle</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <div class="pro-form-grid-2">
          <el-form-item :label="$tp('主机地址')" required>
            <el-input v-model="dbDialog.form.host" placeholder="192.168.60.100" />
          </el-form-item>
          <el-form-item :label="$tp('端口')" required>
            <el-input-number v-model="dbDialog.form.port" :min="1" :max="65535" controls-position="right" style="width: 100%" />
          </el-form-item>
        </div>
        <div class="pro-form-grid-2">
          <el-form-item :label="dbDialog.form.dbType === 'ORACLE' ? $tp('服务名 / SID') : $tp('数据库名')" required>
            <el-input v-model="dbDialog.form.database" placeholder="ext_iot_db" />
          </el-form-item>
          <el-form-item :label="$tp('目标表名')" required>
            <el-input v-model="dbDialog.form.tableName" placeholder="iot_telemetry_log" />
          </el-form-item>
        </div>
        <div class="pro-form-grid-2">
          <el-form-item :label="$tp('用户名')" required>
            <el-input v-model="dbDialog.form.username" placeholder="iot_writer" />
          </el-form-item>
          <el-form-item :label="$tp('密码')">
            <el-input
              v-model="dbDialog.form.password"
              type="password"
              show-password
              autocomplete="new-password"
              :placeholder="dbDialog.form.hasPassword ? $tp('已加密保存，留空则保持原密码') : $tp('请输入数据库密码')"
            />
          </el-form-item>
        </div>
        <div class="pro-form-grid-2">
          <el-form-item :label="$tp('写入模式')" required>
            <el-radio-group v-model="dbDialog.form.writeMode">
              <el-radio label="STANDARD_JSON">{{ $tp('标准 JSON 宽表') }}</el-radio>
              <el-radio label="FIELD_MAPPING">{{ $tp('物模型字段映射') }}</el-radio>
            </el-radio-group>
          </el-form-item>
          <div class="pro-form-grid-2">
            <el-form-item :label="$tp('启用 SSL')">
              <el-switch v-model="dbDialog.form.useSsl" />
            </el-form-item>
            <el-form-item :label="$tp('启用状态')">
              <el-switch v-model="dbDialog.form.enabled" :active-value="1" :inactive-value="0" />
            </el-form-item>
          </div>
        </div>

        <el-form-item v-if="dbDialog.form.writeMode === 'FIELD_MAPPING'" :label="$tp('字段映射')" required>
          <div class="field-mapping-box">
            <div class="field-mapping-toolbar">
              <span class="hint-caption">{{ $tp('选择物模型属性或内置元数据字段映射到外部表列名') }}</span>
              <div>
                <el-button size="small" @click="importTslFieldsToDbMapping">{{ $tp('一键导入物模型字段') }}</el-button>
                <el-button size="small" type="primary" plain @click="addDbMappingRow">{{ $tp('添加映射行') }}</el-button>
              </div>
            </div>
            <div v-for="(item, idx) in dbDialog.form.fieldMappings" :key="idx" class="field-mapping-row">
              <el-select
                v-model="item.sourceField"
                filterable
                allow-create
                default-first-option
                :placeholder="$tp('源字段 / 物模型属性')"
                style="flex: 1"
              >
                <el-option v-for="opt in fieldMappingSourceOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
              </el-select>
              <span class="mapping-arrow">-></span>
              <el-input v-model="item.targetColumn" :placeholder="$tp('目标列名 (如 device_id)')" style="flex: 1" />
              <el-button link type="danger" @click="removeDbMappingRow(idx)">
                <el-icon><Delete /></el-icon>
              </el-button>
            </div>
            <div v-if="!dbDialog.form.fieldMappings.length" class="hint-caption">
              {{ $tp('暂无字段映射，请点击「一键导入物模型字段」或「添加映射行」。') }}
            </div>
          </div>
        </el-form-item>

        <el-form-item :label="$tp('推荐建表 SQL')">
          <div class="ddl-preview-box">
            <div class="ddl-preview-header">
              <span class="hint-caption">{{ $tp('安全策略：平台仅生成只读 DDL 供复制执行，不会自动向外部数据库执行建表脚本。') }}</span>
              <el-button size="small" link type="primary" @click="copySqlText(liveDbDdlPreview)">{{ $tp('复制建表 SQL') }}</el-button>
            </div>
            <pre class="ddl-code">{{ liveDbDdlPreview }}</pre>
          </div>
        </el-form-item>
      </el-form>

      <el-alert
        v-if="dbDialog.testResult"
        class="route-test-banner"
        :type="dbDialog.testResult.ok ? 'success' : 'error'"
        show-icon
        :closable="false"
        :title="dbDialog.testResult.ok
          ? `${dbDialog.testResult.message} (${dbDialog.testResult.latencyMs || 1} ms)`
          : dbDialog.testResult.message"
      />

      <template #footer>
        <el-button :loading="dbDialog.testing" @click="handleTestDbForm">{{ $tp('测试连接') }}</el-button>
        <el-button class="pro-btn-cancel" @click="dbDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="dbDialog.saving" @click="submitDb">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Recommended DDL Preview Dialog -->
    <el-dialog v-model="ddlPreviewDialog.visible" :title="ddlPreviewDialog.title || $tp('推荐建表 SQL')" width="680px" class="pro-dialog" append-to-body>
      <div class="notice-banner" style="margin-bottom: 12px">
        {{ $tp('请将下方 SQL 复制到目标数据库客户端执行；平台仅在运行时使用参数化 INSERT 写入数据。') }}
      </div>
      <pre class="ddl-code">{{ ddlPreviewDialog.sql }}</pre>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="ddlPreviewDialog.visible = false">{{ $tp('关闭') }}</el-button>
        <el-button class="pro-btn-primary" @click="copySqlText(ddlPreviewDialog.sql)">{{ $tp('复制建表 SQL') }}</el-button>
      </template>
    </el-dialog>

    <!-- Northbound App Create / Edit Dialog -->
    <el-dialog
      v-model="northboundDialog.visible"
      :title="northboundDialog.form.id ? $tp('编辑北向凭证') : $tp('创建北向凭证')"
      width="520px"
      class="pro-dialog"
      append-to-body
    >
      <el-form label-width="115px">
        <el-form-item :label="$tp('应用名称')" required>
          <el-input v-model="northboundDialog.form.appName" :placeholder="$tp('例如：智慧楼宇第三方系统')" />
        </el-form-item>
        <el-form-item :label="$tp('Webhook 回调')">
          <el-input v-model="northboundDialog.form.webhookUrl" :placeholder="$tp('可选：https://example.com/hook（拒绝内网/回环）')" />
        </el-form-item>
        <el-form-item :label="$tp('订阅当前模型')">
          <el-switch v-model="northboundDialog.subscribeCurrent" />
        </el-form-item>
        <el-form-item :label="$tp('备注说明')">
          <el-input v-model="northboundDialog.form.description" :placeholder="$tp('可选：外部集成用途说明')" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="northboundDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="northboundDialog.saving" @click="submitNorthboundApp">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Northbound One-Time Secret Reveal Modal -->
    <el-dialog
      v-model="nbSecretModal.visible"
      :title="$tp('请妥善保存北向应用密钥（仅显示一次）')"
      width="520px"
      class="pro-dialog"
      append-to-body
    >
      <el-alert
        type="warning"
        :closable="false"
        style="margin-bottom: 12px"
        :title="$tp('关闭此窗口后仅展示脱敏密文；若遗失可通过“轮换密钥”重新签发。')"
      />
      <div class="nb-secret-box">
        <div class="nb-secret-row">
          <span>AppKey</span>
          <code>{{ nbSecretModal.appKey }}</code>
          <el-button link type="primary" @click="copyText(nbSecretModal.appKey)">{{ $tp('复制') }}</el-button>
        </div>
        <div class="nb-secret-row">
          <span>AppSecret</span>
          <code>{{ nbSecretModal.plainAppSecret }}</code>
          <el-button link type="primary" @click="copyText(nbSecretModal.plainAppSecret)">{{ $tp('复制') }}</el-button>
        </div>
      </div>
      <template #footer>
        <el-button class="pro-btn-primary" @click="nbSecretModal.visible = false">{{ $tp('我已保存密钥') }}</el-button>
      </template>
    </el-dialog>

    <SubDeviceManagerDrawer
      v-model="subDeviceDrawer.visible"
      :parent-device="subDeviceDrawer.parentDevice"
      @changed="refreshBizDevices"
    />

    <el-dialog
      v-model="subParentDialog.visible"
      :title="subParentDialog.mode === 'pick' ? $tp('选择挂载主设备') : $tp('先登记一台主设备')"
      width="480px"
      class="pro-dialog"
      append-to-body
    >
      <template v-if="subParentDialog.mode === 'pick'">
        <p style="margin: 0 0 12px; color: #475569; font-size: 13px;">
          {{ $tp('当前模型下有多台主设备，请先选择要挂载子设备的主设备：') }}
        </p>
        <el-form label-width="96px">
          <el-form-item :label="$tp('所属主设备')" required>
            <el-select v-model="subParentDialog.selectedDeviceId" filterable style="width: 100%" :placeholder="$tp('请选择主设备')">
              <el-option
                v-for="dev in mainProductDevices"
                :key="dev.deviceId"
                :label="`${dev.deviceName} (${dev.deviceId})`"
                :value="dev.deviceId"
              />
            </el-select>
          </el-form-item>
        </el-form>
      </template>
      <template v-else>
        <p style="margin: 0 0 12px; color: #475569; font-size: 13px;">
          {{ $tp('当前模型下还没有已登记的主设备，请先登记一台主设备，再为其添加子设备：') }}
        </p>
        <el-form label-width="96px">
          <el-form-item :label="$tp('主设备名称')" required>
            <el-input v-model.trim="subParentDialog.form.deviceName" :placeholder="$tp('例如：1号大门网关 / 边缘AI摄像机')" />
          </el-form-item>
          <el-form-item :label="$tp('主设备编号')">
            <el-input v-model.trim="subParentDialog.form.deviceId" :placeholder="$tp('可选，留空自动生成')" />
          </el-form-item>
        </el-form>
      </template>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="subParentDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="subParentDialog.saving" @click="confirmSubParentDialog">
          {{ subParentDialog.mode === 'pick' ? $tp('确定') : $tp('下一步：管理子设备') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  ArrowLeft,
  ArrowRight,
  Camera,
  CircleCheckFilled,
  Connection,
  Cpu,
  Delete,
  Document,
  Download,
  EditPen,
  FolderOpened,
  Grid,
  Key,
  Loading,
  Monitor,
  Odometer,
  Plus,
  RefreshRight,
  Search,
  SwitchButton,
  UploadFilled,
  VideoCamera
} from '@element-plus/icons-vue'
import {
  createIotRestream,
  startIotRestream,
  stopIotRestream,
  syncIotRestream,
  deleteIotCodec,
  deleteIotGateway,
  deleteIotRestream,
  deleteIotRoute,
  deleteIotSchedule,
  deleteIotTrigger,
  deleteNorthboundApp,
  createNorthboundApp,
  dryRunIotCodec,
  generateIotModelDescriptionWithOortCloud,
  generateIotTslWithOortCloud,
  getIotIntegrationDoc,
  getIotProductTsl,
  getIotVideoIntegration,
  listIotAlarmLogs,
  listIotCodecs,
  listIotDevices,
  listIotGateways,
  listIotReferencedTriggers,
  listIotRoutes,
  listNorthboundApps,
  rotateNorthboundAppSecret,
  toggleNorthboundAppSubscription,
  updateNorthboundApp,
  listIotScheduleLogs,
  listIotSchedules,
  listIotTraits,
  listIotTriggers,
  pollIotGatewayNow,
  publishIotProductTsl,
  registerIotDevice,
  runIotScheduleNow,
  saveIotCodec,
  saveIotGateway,
  saveIotProductTsl,
  saveIotRoute,
  saveIotSchedule,
  saveIotTrigger,
  simulateIotFeed,
  simulateIotGateway,
  startIotGateway,
  stopIotGateway,
  testIotRouteConnection,
  updateIotProduct
} from '@/api/proIot'
import {
  PROTOCOL_OPTIONS,
  extractRouteTarget,
  formatCallType,
  formatCodecDirection,
  formatCodecType,
  formatCondition,
  formatCycleType,
  formatDataType,
  formatDbWriteMode,
  formatExecMode,
  formatAccessMode,
  formatDispatchStatus,
  formatExternalDbType,
  formatGatewayProtocol,
  formatGatewayStatus,
  formatMqType,
  formatNodeType,
  formatNotifyChannel,
  formatProtocol,
  formatTraitLabel,
  normalizeProtocolValue
} from '@/utils/proLabels'
import CommonExpressions from '@/components/commonExpressions.vue'
import SubDeviceManagerDrawer from '@/components/SubDeviceManagerDrawer.vue'
import { translatePhrase as tp } from '@/i18n'

defineOptions({ name: 'DeviceModelEditor' })

const route = useRoute()
const router = useRouter()
const productId = computed(() => String(route.params.id || ''))

const editorTabs = [
  { key: 'info', label: '详情' },
  { key: 'tsl', label: '创建主表' },
  { key: 'shadow', label: '创建状态表' },
  { key: 'control', label: '控制面板' },
  { key: 'biz', label: '业务' }
]

const bizChannelOptions = [
  { key: 'record', label: '记录' },
  { key: 'file', label: '文件' },
  { key: 'av', label: '音视频' }
]

const recordToTabs = [
  { key: 'db', label: '数据库' },
  { key: 'mq', label: 'MQ' },
  { key: 'webhook', label: 'API' },
  { key: 'file', label: '文件' },
  { key: 'triggers', label: '触发器' },
  { key: 'schedules', label: '定时任务' },
  { key: 'm2m', label: 'M2M' },
  { key: 'northbound', label: '北向开放 (AppKey)' }
]

const cycleOptions = [
  { label: '每天', value: 'DAILY' },
  { label: '隔天', value: 'EVERY_N_DAYS' },
  { label: '每周', value: 'WEEKLY' },
  { label: '每月', value: 'MONTHLY' }
]

const iconPresets = [
  { key: 'icon:camera', label: '视觉摄像机', comp: VideoCamera },
  { key: 'icon:ptz', label: '云台球机', comp: Camera },
  { key: 'icon:sensor', label: '环境传感器', comp: Odometer },
  { key: 'icon:gateway', label: '边缘网关', comp: Connection },
  { key: 'icon:switch', label: '智能开关', comp: SwitchButton },
  { key: 'icon:cpu', label: '边缘算力盒', comp: Cpu },
  { key: 'icon:monitor', label: '终端大屏', comp: Monitor },
  { key: 'icon:grid', label: '通用物模型', comp: Grid }
]

const loading = ref(false)
const activeTab = ref('info')
const activeBizDeviceId = ref('')
const bizChannel = ref('record')
const recordStage = ref('from')
const fileStage = ref('from')
const avStage = ref('from')
const recordFromSubTab = ref('codec')
const toSubTab = ref('triggers')
const avToSubTab = ref('cascade')
const avFeedSubTab = ref('channel')
const selectedProtocol = ref('mqtt')
const feedFreqPopoverVisible = ref(false)
const feedIntervalSeconds = ref(0)
let feedTimerId = null

const product = ref({})
const coverImages = ref([])
const detailUndoStack = ref([])
const detailRedoStack = ref([])
const defaultViewKeys = ref(['detail', 'telemetry', 'shadow'])
const coverInputRef = ref(null)
const iconInputRef = ref(null)
const codecFileInputRef = ref(null)

const tsl = ref({ properties: [], events: [], services: [] })
const allTraits = ref([])
const selectedTraits = ref([])
const propKeyword = ref('')
const selectedPropRows = ref([])

const productDevices = ref([])
const allTenantDevices = ref([])
const productDeviceIdSet = computed(() => new Set(productDevices.value.map(d => d.deviceId).filter(Boolean)))
const mainProductDevices = computed(() =>
  productDevices.value.filter(d => !d.parentGatewayDeviceId || !productDeviceIdSet.value.has(d.parentGatewayDeviceId))
)
const attachedSubDevices = computed(() =>
  allTenantDevices.value.filter(d => d.deviceId && d.parentGatewayDeviceId && productDeviceIdSet.value.has(d.parentGatewayDeviceId))
)
const bizSelectableDevices = computed(() => {
  const seen = new Set()
  const merged = []
  for (const item of [...mainProductDevices.value, ...attachedSubDevices.value]) {
    if (!item?.deviceId || seen.has(item.deviceId)) continue
    seen.add(item.deviceId)
    merged.push(item)
  }
  return merged
})
const subCountByParent = computed(() => {
  const counts = {}
  for (const sub of attachedSubDevices.value) {
    const pid = String(sub.parentGatewayDeviceId || '').trim()
    if (pid) counts[pid] = (counts[pid] || 0) + 1
  }
  return counts
})
const activeParentMainId = computed(() => {
  const currentId = String(activeBizDeviceId.value || '').trim()
  if (!currentId) return ''
  if (mainProductDevices.value.some(d => d.deviceId === currentId)) return currentId
  const sub = attachedSubDevices.value.find(d => d.deviceId === currentId)
  return sub?.parentGatewayDeviceId || ''
})
const selectedMainDeviceId = computed({
  get: () => activeParentMainId.value,
  set: val => selectBizDevice(val || '')
})
const activeBizDeviceObj = computed(() => {
  const currentId = String(activeBizDeviceId.value || '').trim()
  if (!currentId) return null
  return bizSelectableDevices.value.find(d => d.deviceId === currentId) || null
})
const isActiveBizSubDevice = computed(() => {
  const currentId = String(activeBizDeviceId.value || '').trim()
  return Boolean(currentId && attachedSubDevices.value.some(d => d.deviceId === currentId))
})
const activeBizDeviceLabel = computed(() => {
  const dev = activeBizDeviceObj.value
  if (!dev) return activeBizDeviceId.value
  return `${dev.deviceName || dev.deviceId} (${dev.deviceId})`
})
const activeSubParentLabel = computed(() => {
  const pid = activeParentMainId.value
  if (!pid) return '-'
  const parent = mainProductDevices.value.find(d => d.deviceId === pid)
  return parent ? `${parent.deviceName || parent.deviceId} (${parent.deviceId})` : pid
})
const scopedAttachedSubDevices = computed(() => {
  const pid = activeParentMainId.value
  if (!pid) return attachedSubDevices.value
  return attachedSubDevices.value.filter(s => s.parentGatewayDeviceId === pid)
})
const visibleAttachedSubDevices = computed(() => (
  activeParentMainId.value ? scopedAttachedSubDevices.value : scopedAttachedSubDevices.value.slice(0, 4)
))
const hiddenSubDeviceCount = computed(() => (
  activeParentMainId.value ? 0 : Math.max(0, scopedAttachedSubDevices.value.length - 4)
))
const subDeviceDrawer = reactive({ visible: false, parentDevice: {} })
const subParentDialog = reactive({
  visible: false,
  mode: 'pick',
  selectedDeviceId: '',
  saving: false,
  form: { deviceName: '', deviceId: '' }
})
const referencedTriggers = ref([])
const northboundApps = ref([])
const targetModelServicesCache = reactive({})
const northboundDialog = reactive({
  visible: false,
  saving: false,
  subscribeCurrent: true,
  form: { id: '', appName: '', webhookUrl: '', description: '' }
})
const nbSecretModal = reactive({ visible: false, appKey: '', plainAppSecret: '' })

const linkageDeviceOptions = computed(() => {
  const list = [...allTenantDevices.value]
  list.sort((a, b) => (a.productId === productId.value ? 1 : 0) - (b.productId === productId.value ? 1 : 0))
  return list
})

const targetDeviceServiceOptions = computed(() => {
  const devId = String(triggerDialog.form.linkageTargetDeviceId || '').trim()
  if (!devId) return tsl.value?.services || []
  const dev = allTenantDevices.value.find(d => d.deviceId === devId)
  if (!dev?.productId) return tsl.value?.services || []
  return targetModelServicesCache[dev.productId] || []
})

const northboundCurlPreview = computed(() => {
  const activeKey = northboundApps.value[0]?.appKey || '<YOUR_APP_KEY>'
  const devId = productDevices.value[0]?.deviceId || '<DEVICE_ID>'
  return [
    `# 查询当前模型设备列表 (${product.value?.name || productId.value})`,
    `curl -sS "http://127.0.0.1:8080/open/v1/iot/devices?productId=${productId.value}" \\`,
    `  -H "X-Vls-App-Key: ${activeKey}" \\`,
    `  -H "X-Vls-Timestamp: $(date +%s%3N)" \\`,
    `  -H "X-Vls-Nonce: $(uuidgen)" \\`,
    `  -H "X-Vls-Signature: <HMAC_SHA256_SIGNATURE>"`,
    ``,
    `# 读取设备影子与下发控制指令`,
    `curl -sS "http://127.0.0.1:8080/open/v1/iot/devices/${devId}/shadow"`,
    `curl -sS -X POST "http://127.0.0.1:8080/open/v1/iot/devices/${devId}/commands" \\`,
    `  -H "Content-Type: application/json" -d '{"serviceIdentifier":"toggle_relay","params":{"state":true}}'`
  ].join('\n')
})
const codecs = ref([])
const gateways = ref([])
const gatewayProtocolFilter = ref('ALL')
const gatewayBusyId = ref('')
const dryRun = reactive({
  codecId: '__TAG_BUILDER__',
  payloadFormat: 'HEX',
  payload: '',
  mappingJson: '{"field0":{"identifier":"temperature","scale":0.1},"field1":{"identifier":"humidity","scale":0.1}}',
  showMapping: false,
  running: false,
  result: null
})
const gatewayFilterOptions = [
  { key: 'ALL', label: '全部协议' },
  { key: 'TCP', label: 'TCP' },
  { key: 'MODBUS', label: 'Modbus' },
  { key: 'COAP', label: 'CoAP' }
]
const filteredGateways = computed(() => {
  const f = gatewayProtocolFilter.value
  if (f === 'ALL') return gateways.value
  if (f === 'TCP') return gateways.value.filter(g => g.protocolType === 'TCP' || g.protocolType === 'TCP_JSON')
  if (f === 'MODBUS') return gateways.value.filter(g => String(g.protocolType || '').startsWith('MODBUS'))
  return gateways.value.filter(g => g.protocolType === f)
})
const dryRunOutputText = computed(() => {
  if (!dryRun.result) return tp('输入报文并点击“执行试跑解析”，即可验证标签切分、Modbus CRC16 与脚本沙箱解析结果')
  return JSON.stringify(dryRun.result, null, 2)
})
const triggers = ref([])
const triggerKeyword = ref('')
const selectedTriggerRows = ref([])
const schedules = ref([])
const scheduleKeyword = ref('')
const selectedScheduleRows = ref([])
const routes = ref([])
const integrationDoc = ref(null)
const videoIntegration = ref(null)
const feedResult = ref(null)
const protoTags = ref([])
const presetProtoKey = ref('')
let protoTagSeq = 1

const iconLibraryDialog = reactive({ visible: false })
const tslJsonDialog = reactive({ visible: false })
const tagSpecDialogVisible = ref(false)
const viewMetaDialog = reactive({ visible: false, card: null })
const batchTagDialog = reactive({
  visible: false,
  count: 3,
  selectedTemplate: { kind: 'data', prefix: 'D[', suffix: ']', value: '4', editable: true },
  rows: []
})

const feedForm = reactive({ deviceId: '', jsonText: '{}' })
const propDialog = reactive({ visible: false, editIndex: -1, form: { identifier: '', name: '', dataType: 'DOUBLE', accessMode: 'r', min: 0, max: 100, unit: '' } })
const eventDialog = reactive({ visible: false, form: { identifier: '', name: '', level: 'info' } })
const serviceDialog = reactive({ visible: false, form: { identifier: '', name: '', callType: 'sync' } })
const triggerDialog = reactive({
  visible: false,
  linkage: false,
  templatePreset: '',
  contactsText: '',
  channels: ['WEB_INBOX'],
  form: {
    id: '',
    name: '',
    identifier: '',
    conditionOp: 'GT',
    thresholdX: 30,
    thresholdY: 10,
    alarmTemplate: '设备 ${deviceId} 指标 ${identifier} 触发告警 (${value})',
    durationMinutes: 0,
    cooldownSeconds: 60,
    enabled: 1,
    linkageTargetDeviceId: '',
    linkageServiceIdentifier: ''
  }
})
const alarmDrawer = reactive({ visible: false, keyword: '', logs: [] })
const scheduleDialog = reactive({
  visible: false,
  aiGenerating: false,
  form: {
    id: '',
    name: '',
    execMode: 'RECURRING',
    serviceIdentifier: '',
    commandPayloadJson: '{}',
    cycleType: 'DAILY',
    intervalDays: 1,
    triggerTime: '08:00:00',
    startTime: '',
    endTime: '',
    description: '',
    enabled: 1
  }
})
const scheduleLogDrawer = reactive({ visible: false, loading: false, logs: [] })
const webhookDialog = reactive({ visible: false, id: '', name: '', url: '' })
const ossRouteDialog = reactive({ visible: false, id: '', name: '默认 OSS 文件归档', ossConfigKey: 'default', pathSuffix: 'records' })
const codecDialog = reactive({ visible: false, mode: 'online', form: { id: '', name: '', codecType: 'JSONPATH', direction: 'BOTH', enabled: 1, scriptContent: '', mappingJson: '' } })
const gatewayDialog = reactive({
  visible: false,
  saving: false,
  form: {
    id: '',
    name: '',
    protocolType: 'TCP',
    transportMode: 'SERVER',
    host: '127.0.0.1',
    port: 0,
    deviceId: '',
    codecId: '',
    slaveId: 1,
    pollIntervalSeconds: 30,
    frameDelimiter: '\\r\\n',
    registerMappingJson: '[{"identifier":"temperature","address":0,"functionCode":3,"dataType":"INT16","scale":0.1},{"identifier":"humidity","address":1,"functionCode":3,"dataType":"UINT16","scale":0.1}]'
  }
})
const gatewaySimDialog = reactive({
  visible: false,
  running: false,
  gateway: null,
  deviceId: '',
  payloadFormat: 'HEX',
  payload: '',
  result: null
})
const restreamDialog = reactive({ visible: false, name: '', url: '', sourceStreamUrl: '' })
const restreamBusy = reactive(new Set())
async function controlRestream(row, action) {
  if (restreamBusy.has(row.id)) return
  restreamBusy.add(row.id)
  try {
    await action(productId.value, row.id)
    const { data } = await getIotVideoIntegration(productId.value)
    videoIntegration.value = data
  } finally { restreamBusy.delete(row.id) }
}
const testingRouteId = ref('')
const ddlPreviewDialog = reactive({ visible: false, title: '', sql: '' })
const mqDialog = reactive({
  visible: false,
  saving: false,
  testing: false,
  testResult: null,
  form: {
    id: '',
    name: '',
    enabled: 1,
    mqType: 'RABBITMQ',
    host: '',
    port: 5672,
    useTls: false,
    virtualHost: '/',
    username: '',
    password: '',
    hasPassword: false,
    exchange: '',
    routingKey: 'vls.${productKey}.${deviceId}',
    bootstrapServers: '',
    topic: 'vls-iot-telemetry',
    securityProtocol: 'PLAINTEXT',
    saslMechanism: 'PLAIN',
    saslUsername: '',
    saslPassword: '',
    hasSaslPassword: false,
    qos: 1,
    clientId: ''
  }
})
const dbDialog = reactive({
  visible: false,
  saving: false,
  testing: false,
  testResult: null,
  form: {
    id: '',
    name: '',
    enabled: 1,
    dbType: 'MYSQL',
    host: '',
    port: 3306,
    database: '',
    tableName: 'iot_telemetry_log',
    username: '',
    password: '',
    hasPassword: false,
    useSsl: false,
    writeMode: 'STANDARD_JSON',
    fieldMappings: []
  }
})

const emptyCoverSlots = computed(() => Math.max(0, 5 - coverImages.value.length))

const filteredProperties = computed(() => {
  const kw = propKeyword.value.trim().toLowerCase()
  const list = tsl.value.properties || []
  if (!kw) return list
  return list.filter(p =>
    String(p.identifier || '').toLowerCase().includes(kw) ||
    String(p.name || '').toLowerCase().includes(kw)
  )
})

const writableProperties = computed(() => (tsl.value.properties || []).filter(p => p.accessMode === 'rw'))

const filteredTriggers = computed(() => {
  const kw = triggerKeyword.value.trim().toLowerCase()
  if (!kw) return triggers.value
  return triggers.value.filter(t =>
    String(t.name || '').toLowerCase().includes(kw) ||
    String(t.identifier || '').toLowerCase().includes(kw)
  )
})

const filteredSchedules = computed(() => {
  const kw = scheduleKeyword.value.trim().toLowerCase()
  if (!kw) return schedules.value
  return schedules.value.filter(s =>
    String(s.name || '').toLowerCase().includes(kw) ||
    String(s.serviceIdentifier || '').toLowerCase().includes(kw)
  )
})

const filteredAlarmLogs = computed(() => {
  const kw = alarmDrawer.keyword.trim().toLowerCase()
  if (!kw) return alarmDrawer.logs
  return alarmDrawer.logs.filter(l =>
    String(l.deviceId || '').toLowerCase().includes(kw) ||
    String(l.alarmMessage || '').toLowerCase().includes(kw)
  )
})

const webhookRoutes = computed(() => routes.value.filter(r => r.routeType === 'API_WEBHOOK'))
const ossRoutes = computed(() => routes.value.filter(r => r.routeType === 'OSS_FILE'))
const mqRoutes = computed(() => routes.value.filter(r => r.routeType === 'MQ'))
const externalDbRoutes = computed(() => routes.value.filter(r => r.routeType === 'EXTERNAL_DB'))
const fieldMappingSourceOptions = computed(() => [
  { value: '$deviceId', label: `${tp('设备 ID')} ($deviceId)` },
  { value: '$productKey', label: `${tp('模型 Key')} ($productKey)` },
  { value: '$tenantId', label: `${tp('租户 ID')} ($tenantId)` },
  { value: '$reportedAt', label: `${tp('上报时间')} ($reportedAt)` },
  { value: '$payloadJson', label: `${tp('完整 JSON 载荷')} ($payloadJson)` },
  { value: '$alarmsJson', label: `${tp('触发告警 JSON')} ($alarmsJson)` },
  ...(tsl.value?.properties || []).map(p => ({
    value: p.identifier,
    label: `${p.name || p.identifier} (${p.identifier})`
  }))
])
const liveDbDdlPreview = computed(() => buildExternalDbDdl(dbDialog.form, tsl.value?.properties || []))
const linkageTriggers = computed(() => triggers.value.filter(t => Number(t.linkageEnabled) === 1))

const currentStageOptions = computed(() => {
  if (bizChannel.value === 'record') {
    return [
      { key: 'from', label: 'From' },
      { key: 'to', label: 'To' },
      { key: 'feed', label: 'Feed' },
      { key: 'doc', label: 'doc' }
    ]
  }
  return [
    { key: 'from', label: 'From' },
    { key: 'to', label: 'To' },
    { key: 'feed', label: 'Feed' }
  ]
})

const activeStageModel = computed(() => {
  if (bizChannel.value === 'record') return recordStage.value
  if (bizChannel.value === 'file') return fileStage.value
  return avStage.value
})

const activeProtocolGroups = computed(() => {
  if (bizChannel.value === 'file') {
    return [
      {
        groupName: '受控对象存储',
        items: [
          { key: 'oss_signed', label: 'HTTPS 签名上传' },
          { key: 'mqtt_image', label: 'MQTT 事件图片回传' }
        ]
      }
    ]
  }
  if (bizChannel.value === 'av') {
    return [
      {
        groupName: '媒体接入协议',
        items: [
          { key: 'av_vlstream', label: 'VLStream 协议' },
          { key: 'av_gb28181', label: 'GB/T 28181 国标' },
          { key: 'av_rtsp', label: 'RTSP 拉流' },
          { key: 'av_onvif', label: 'ONVIF 协议' },
          { key: 'av_rtmp', label: 'RTMP 推流' }
        ]
      }
    ]
  }
  return [
    {
      groupName: '标准协议',
      items: [
        { key: 'mqtt', label: 'MQTT 协议' },
        { key: 'mb_rtu', label: 'Modbus RTU' },
        { key: 'mb_tcp', label: 'Modbus TCP' },
        { key: 'coap', label: 'CoAP 协议' }
      ]
    },
    {
      groupName: '自定义协议',
      items: [
        { key: 'tcp', label: 'TCP 协议' },
        { key: 'http', label: 'HTTP 协议' },
        { key: 'udp', label: 'UDP 协议' },
        { key: 'tcp_json', label: 'TCP JSON 协议' }
      ]
    }
  ]
})

const allSchemaViews = computed(() => {
  const list = [
    { key: 'detail', title: '设备详情总览', sub: '实时属性与基本信息', tab: 'tsl' },
    { key: 'telemetry', title: '实时遥测曲线', sub: '时序采样趋势图', tab: 'tsl' },
    { key: 'shadow', title: '影子状态监控', sub: '上报与期望值对比', tab: 'shadow' },
    { key: 'control', title: '控制面板视图', sub: '服务指令与可写属性', tab: 'control' },
    { key: 'alarms', title: '告警触发视图', sub: '阈值触发器与记录', tab: 'biz', subTab: 'triggers' }
  ]
  if (selectedTraits.value.includes('video_stream') || selectedTraits.value.includes('ptz_control')) {
    list.push({ key: 'av', title: '音视频与云台视图', sub: '实时视频与云台控制', tab: 'biz', channel: 'av' })
  }
  return list
})

const defaultSchemaViews = computed(() => allSchemaViews.value.filter(v => defaultViewKeys.value.includes(v.key)))
const secondarySchemaViews = computed(() => allSchemaViews.value.filter(v => !defaultViewKeys.value.includes(v.key)))

const compiledProtoTagString = computed(() =>
  protoTags.value
    .map(t => (t.editable ? `[${t.prefix}${t.value || ''}${t.suffix || ''}]` : `[${t.prefix}]`))
    .join(' ')
)

const fileTrendChart = computed(() => {
  const routeBase = Math.max(1, ossRoutes.value.length)
  const devBase = Math.max(1, productDevices.value.length)
  const raw = []
  const now = new Date()
  for (let i = 13; i >= 0; i--) {
    const dt = new Date(now.getTime() - i * 86400000)
    const label = `${dt.getMonth() + 1}-${dt.getDate()}`
    const wave = ((i * 37 + devBase * 19 + routeBase * 23) % 120) + 120 + routeBase * 18
    raw.push({ label, val: wave })
  }
  const maxVal = Math.max(...raw.map(r => r.val), 10)
  const pts = raw.map((item, idx) => {
    const x = Math.round((idx / 13) * 600 + 20)
    const y = Math.round(140 - (item.val / maxVal) * 110)
    return { x, y, label: item.label, val: item.val }
  })
  const linePoints = pts.map(p => `${p.x},${p.y}`).join(' ')
  const areaPoints = `20,148 ${linePoints} 620,148`
  return { points: pts, linePoints, areaPoints }
})

const shadowSchemaPreview = computed(() => {
  const reported = {}
  const desired = {}
  for (const p of tsl.value.properties || []) {
    reported[p.identifier] = p.dataType === 'BOOL' ? false : 0
    if (p.accessMode === 'rw') desired[p.identifier] = reported[p.identifier]
  }
  return JSON.stringify({ reported, desired, delta: {} }, null, 2)
})

function isImageUrl(val) {
  return typeof val === 'string' && (val.startsWith('http://') || val.startsWith('https://') || val.startsWith('data:image/') || val.startsWith('/'))
}

function resolveIconComp(key) {
  const found = iconPresets.find(i => i.key === key)
  return found ? found.comp : Cpu
}

function formatShortDate(val) {
  return val ? String(val).slice(0, 10) : '-'
}

function selectBizDevice(deviceId) {
  activeBizDeviceId.value = deviceId
  feedForm.deviceId = deviceId
}

function openSubDeviceDrawerFor(dev) {
  if (!dev?.deviceId) return
  subDeviceDrawer.parentDevice = {
    deviceId: dev.deviceId,
    deviceName: dev.deviceName || dev.deviceId,
    ensured: true
  }
  subDeviceDrawer.visible = true
}

function handleOpenAddSubDevice() {
  const currentId = String(activeBizDeviceId.value || '').trim()
  if (currentId) {
    const activeMain = mainProductDevices.value.find(d => d.deviceId === currentId)
    if (activeMain) {
      openSubDeviceDrawerFor(activeMain)
      return
    }
    const activeSub = attachedSubDevices.value.find(d => d.deviceId === currentId)
    if (activeSub) {
      const parentMain = mainProductDevices.value.find(d => d.deviceId === activeSub.parentGatewayDeviceId)
      openSubDeviceDrawerFor(parentMain || activeSub)
      return
    }
  }
  if (mainProductDevices.value.length === 1) {
    openSubDeviceDrawerFor(mainProductDevices.value[0])
    return
  }
  if (mainProductDevices.value.length > 1) {
    subParentDialog.mode = 'pick'
    subParentDialog.selectedDeviceId = mainProductDevices.value[0].deviceId
    subParentDialog.visible = true
    return
  }
  subParentDialog.mode = 'create_parent'
  subParentDialog.form.deviceName = ''
  subParentDialog.form.deviceId = ''
  subParentDialog.visible = true
}

async function confirmSubParentDialog() {
  if (subParentDialog.mode === 'pick') {
    const target = mainProductDevices.value.find(d => d.deviceId === subParentDialog.selectedDeviceId)
    if (!target) {
      ElMessage.warning(tp('请选择所属主设备'))
      return
    }
    subParentDialog.visible = false
    openSubDeviceDrawerFor(target)
    return
  }
  const deviceName = String(subParentDialog.form.deviceName || '').trim()
  if (!deviceName) {
    ElMessage.warning(tp('请输入主设备名称'))
    return
  }
  subParentDialog.saving = true
  try {
    const res = await registerIotDevice({
      productId: productId.value,
      nodeType: product.value.nodeType === 'GATEWAY' ? 'GATEWAY' : 'DIRECT',
      deviceName,
      deviceId: String(subParentDialog.form.deviceId || '').trim() || undefined
    })
    ElMessage.success(tp('已创建主设备'))
    await refreshBizDevices()
    subParentDialog.visible = false
    const created = res?.data || mainProductDevices.value.find(d => d.deviceName === deviceName) || mainProductDevices.value[0]
    if (created) openSubDeviceDrawerFor(created)
  } finally {
    subParentDialog.saving = false
  }
}

async function refreshBizDevices() {
  const [devRes, allDevRes] = await Promise.allSettled([
    listIotDevices({ productId: productId.value }),
    listIotDevices()
  ])
  if (devRes.status === 'fulfilled') productDevices.value = devRes.value?.data || []
  if (allDevRes.status === 'fulfilled') allTenantDevices.value = allDevRes.value?.data || []
  if (activeBizDeviceId.value && !bizSelectableDevices.value.some(d => d.deviceId === activeBizDeviceId.value)) {
    activeBizDeviceId.value = ''
    feedForm.deviceId = ''
  }
}

function switchBizChannel(ch) {
  bizChannel.value = ch
  selectedProtocol.value = ch === 'file' ? 'oss_signed' : (ch === 'av' ? 'av_vlstream' : 'mqtt')
}

function selectStage(stage) {
  if (bizChannel.value === 'record') recordStage.value = stage
  else if (bizChannel.value === 'file') fileStage.value = stage
  else avStage.value = stage
}

function triggerCoverUpload() {
  coverInputRef.value?.click()
}

function onCoverFileSelected(event) {
  const file = event.target?.files?.[0]
  if (event.target) event.target.value = ''
  if (!file) return
  if (!['image/jpeg', 'image/png'].includes(file.type)) {
    ElMessage.warning(tp('仅支持 JPG / JPEG / PNG 格式图片'))
    return
  }
  if (file.size > 5 * 1024 * 1024) {
    ElMessage.warning(tp('图片大小不能超过 5MB'))
    return
  }
  const reader = new FileReader()
  reader.onload = () => {
    if (typeof reader.result === 'string' && coverImages.value.length < 5) {
      coverImages.value.push(reader.result)
    }
  }
  reader.readAsDataURL(file)
}

function removeCoverImage(idx) {
  coverImages.value.splice(idx, 1)
}

function triggerIconUpload() {
  iconInputRef.value?.click()
}

function onIconFileSelected(event) {
  const file = event.target?.files?.[0]
  if (event.target) event.target.value = ''
  if (!file) return
  if (!['image/jpeg', 'image/png'].includes(file.type)) {
    ElMessage.warning(tp('仅支持 JPG / JPEG / PNG 格式图片'))
    return
  }
  if (file.size > 2 * 1024 * 1024) {
    ElMessage.warning(tp('图标大小不能超过 2MB'))
    return
  }
  const reader = new FileReader()
  reader.onload = () => {
    if (typeof reader.result === 'string') {
      product.value.iconUrl = reader.result
    }
  }
  reader.readAsDataURL(file)
}

function selectPresetIcon(key) {
  product.value.iconUrl = key
  iconLibraryDialog.visible = false
}

function handleAiPickIcon() {
  const haystack = `${product.value?.name || ''} ${product.value?.description || ''} ${product.value?.nodeType || ''} ${selectedTraits.value.join(' ')}`.toLowerCase()
  let picked = 'icon:grid'
  if (haystack.includes('传感器') || haystack.includes('温度') || haystack.includes('湿度') || haystack.includes('环境') || haystack.includes('sensor')) {
    picked = 'icon:sensor'
  } else if (haystack.includes('云台') || haystack.includes('球机') || haystack.includes('ptz') || selectedTraits.value.includes('ptz_control')) {
    picked = 'icon:ptz'
  } else if (haystack.includes('开关') || haystack.includes('插座') || haystack.includes('继电') || haystack.includes('switch')) {
    picked = 'icon:switch'
  } else if (haystack.includes('网关') || product.value?.nodeType === 'GATEWAY') {
    picked = 'icon:gateway'
  } else if (haystack.includes('算力') || haystack.includes('边缘') || haystack.includes('盒子') || haystack.includes('ai')) {
    picked = 'icon:cpu'
  } else if (haystack.includes('大屏') || haystack.includes('终端') || haystack.includes('显示')) {
    picked = 'icon:monitor'
  } else if (haystack.includes('摄像') || haystack.includes('视频') || selectedTraits.value.includes('video_stream')) {
    picked = 'icon:camera'
  }
  product.value.iconUrl = picked
  const preset = iconPresets.find(i => i.key === picked)
  ElMessage.success(`${tp('AI 已推荐并应用图标')}：${tp(preset?.label || '通用物模型')}`)
}

function appendDetailSnippet(snippet) {
  detailUndoStack.value.push(product.value.detailHtml || '')
  if (detailUndoStack.value.length > 20) detailUndoStack.value.shift()
  detailRedoStack.value = []
  product.value.detailHtml = `${product.value.detailHtml || ''}${snippet}`
}

function undoDetailHtml() {
  if (!detailUndoStack.value.length) return
  detailRedoStack.value.push(product.value.detailHtml || '')
  product.value.detailHtml = detailUndoStack.value.pop()
}

function redoDetailHtml() {
  if (!detailRedoStack.value.length) return
  detailUndoStack.value.push(product.value.detailHtml || '')
  product.value.detailHtml = detailRedoStack.value.pop()
}

function clearDetailHtml() {
  if (!product.value.detailHtml) return
  detailUndoStack.value.push(product.value.detailHtml)
  detailRedoStack.value = []
  product.value.detailHtml = ''
}

function findPropIndex(row, fallback = 0) {
  const idx = (tsl.value.properties || []).findIndex(p => p.identifier === row.identifier)
  return idx >= 0 ? idx : fallback
}

function onPropSelectionChange(rows) {
  selectedPropRows.value = Array.isArray(rows) ? rows : []
}

function duplicateSelectedProps() {
  if (!selectedPropRows.value.length) return
  const existingIds = new Set((tsl.value.properties || []).map(p => p.identifier))
  let count = 0
  for (const src of selectedPropRows.value) {
    let nextId = `${src.identifier}_copy`
    let n = 2
    while (existingIds.has(nextId)) {
      nextId = `${src.identifier}_copy_${n++}`
    }
    existingIds.add(nextId)
    tsl.value.properties.push({
      ...JSON.parse(JSON.stringify(src)),
      identifier: nextId,
      name: `${src.name || src.identifier} (${tp('副本')})`
    })
    count++
  }
  ElMessage.success(`${tp('已复制')} ${count} ${tp('个属性字段')}`)
}

function deleteSelectedProps() {
  if (!selectedPropRows.value.length) return
  const removeIds = new Set(selectedPropRows.value.map(r => r.identifier))
  tsl.value.properties = (tsl.value.properties || []).filter(p => !removeIds.has(p.identifier))
  selectedPropRows.value = []
}

function exportSchemaView(card) {
  const payload = {
    viewKey: card.key,
    viewTitle: card.title,
    productKey: product.value.productKey,
    productName: product.value.name,
    publishedVersion: product.value.publishedVersion || 1,
    tsl: tsl.value
  }
  const blob = new Blob([JSON.stringify(payload, null, 2)], { type: 'application/json;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `${product.value.productKey || 'model'}-${card.key}-schema.json`
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  URL.revokeObjectURL(url)
  ElMessage.success(tp('界面配置 JSON 已导出'))
}

function handleViewCardAction(cmd, card) {
  if (cmd === 'json') {
    tslJsonDialog.visible = true
    return
  }
  if (cmd === 'export') {
    exportSchemaView(card)
    return
  }
  if (cmd === 'meta') {
    viewMetaDialog.card = card
    viewMetaDialog.visible = true
    return
  }
  if (cmd === 'toggleDefault') {
    if (defaultViewKeys.value.includes(card.key)) {
      defaultViewKeys.value = defaultViewKeys.value.filter(k => k !== card.key)
      ElMessage.success(tp('已取消默认界面'))
    } else {
      defaultViewKeys.value = [...defaultViewKeys.value, card.key]
      ElMessage.success(tp('已设为默认界面'))
    }
    return
  }
  const firstDev = productDevices.value[0]
  if (!firstDev?.deviceId) {
    ElMessage.warning(tp('当前模型下暂无已注册设备，请先在设备台账注册设备'))
    return
  }
  router.push(`/iot-devices/${encodeURIComponent(firstDev.deviceId)}`)
}

function handleSecondaryViewClick(card) {
  if (card.tab) activeTab.value = card.tab
  if (card.channel) switchBizChannel(card.channel)
  if (card.subTab) {
    recordStage.value = 'to'
    toSubTab.value = card.subTab
  }
}

function buildProtoToken(kind, prefix, suffix = '', value = '', editable = false) {
  return {
    uid: protoTagSeq++,
    kind,
    prefix,
    suffix,
    value,
    editable,
    toneClass: kind === 'head' ? 'is-head' : (kind === 'tail' ? 'is-tail' : 'is-norm')
  }
}

function addProtoToken(kind, prefix, suffix = '', value = '', editable = false) {
  protoTags.value.push(buildProtoToken(kind, prefix, suffix, value, editable))
}

function moveProtoTag(idx, delta) {
  const next = idx + delta
  if (next < 0 || next >= protoTags.value.length) return
  const arr = [...protoTags.value]
  const [moved] = arr.splice(idx, 1)
  arr.splice(next, 0, moved)
  protoTags.value = arr
}

function removeProtoTagAt(idx) {
  protoTags.value.splice(idx, 1)
}

function clearProtoTags() {
  protoTags.value = []
  presetProtoKey.value = ''
}

function applyPresetProtocol(key) {
  if (key === 'ASCII_DEC') {
    protoTags.value = [
      buildProtoToken('head', 'H:', '', '#AA', true),
      buildProtoToken('sep', 'S:', '', ',', true),
      buildProtoToken('data', 'D?', '', '', false),
      buildProtoToken('tail', 'TE:', '', '0D0A', true)
    ]
  } else if (key === 'HEX_STR') {
    protoTags.value = [
      buildProtoToken('head', 'H:', '', '+NVn:3', true),
      buildProtoToken('sep', 'S:', '', ',', true),
      buildProtoToken('data', 'DEC[', '', '2]|AB', true),
      buildProtoToken('tail', 'TE:', '', '0D0A', true)
    ]
  } else if (key === 'HEX_CRC16') {
    protoTags.value = [
      buildProtoToken('head', 'HE:', '', '55 00', true),
      buildProtoToken('data', 'DE[', '', '2]|AB', true),
      buildProtoToken('data', 'DE[', '', '2]|AB', true),
      buildProtoToken('tail', 'CRC16', '', '', false)
    ]
  }
}

async function saveProtoTagsAsCodec() {
  const compiled = compiledProtoTagString.value.trim()
  if (!compiled) {
    ElMessage.warning(tp('请先添加协议标签序列'))
    return
  }
  await saveIotCodec(productId.value, {
    name: `${tp('协议标签解析规则')} (${selectedProtocol.value})`,
    codecType: 'TAG_RULE',
    direction: 'UP',
    enabled: 1,
    scriptContent: compiled,
    mappingJson: String(dryRun.mappingJson || '').trim() || '{}'
  })
  ElMessage.success(tp('协议标签规则已保存并同步到解释器'))
  const res = await listIotCodecs(productId.value)
  codecs.value = res?.data || []
}

function openBatchTagDialog() {
  batchTagDialog.rows = []
  batchTagDialog.visible = true
}

function selectBatchTemplate(kind, prefix, suffix = '', value = '', editable = false) {
  batchTagDialog.selectedTemplate = { kind, prefix, suffix, value, editable }
  addBatchToken(kind, prefix, suffix, value, editable)
}

function addBatchToken(kind, prefix, suffix = '', value = '', editable = false) {
  batchTagDialog.rows.push(buildProtoToken(kind, prefix, suffix, value, editable))
}

function generateBatchTokens() {
  const tpl = batchTagDialog.selectedTemplate
  const cnt = Math.max(1, Math.min(20, Number(batchTagDialog.count || 1)))
  for (let i = 0; i < cnt; i++) {
    batchTagDialog.rows.push(buildProtoToken(tpl.kind, tpl.prefix, tpl.suffix, tpl.value, tpl.editable))
  }
}

function confirmBatchTags() {
  if (!batchTagDialog.rows.length) {
    generateBatchTokens()
  }
  for (const row of batchTagDialog.rows) {
    protoTags.value.push({ ...row, uid: protoTagSeq++ })
  }
  batchTagDialog.visible = false
  ElMessage.success(`${tp('已批量添加')} ${batchTagDialog.rows.length} ${tp('个协议标签')}`)
}

async function copyText(txt) {
  try {
    await navigator.clipboard.writeText(txt)
    ElMessage.success(tp('已复制到剪贴板'))
  } catch {
    ElMessage.info(tp('请手动复制预览内容'))
  }
}

async function loadAll() {
  loading.value = true
  try {
    const [tslRes, traitsRes, devRes, allDevRes, codecRes, gwRes, trigRes, refTrigRes, schedRes, routeRes, nbRes, docRes, avRes] = await Promise.allSettled([
      getIotProductTsl(productId.value),
      listIotTraits(),
      listIotDevices({ productId: productId.value }),
      listIotDevices(),
      listIotCodecs(productId.value),
      listIotGateways(productId.value),
      listIotTriggers(productId.value),
      listIotReferencedTriggers(productId.value),
      listIotSchedules(productId.value),
      listIotRoutes(productId.value),
      listNorthboundApps({ productId: productId.value }),
      getIotIntegrationDoc(productId.value),
      getIotVideoIntegration(productId.value)
    ])
    if (tslRes.status === 'fulfilled' && tslRes.value?.data) {
      product.value = tslRes.value.data.product || {}
      product.value.protocolType = normalizeProtocolValue(product.value.protocolType)
      try {
        const parsed = JSON.parse(product.value.coverImagesJson || '[]')
        coverImages.value = Array.isArray(parsed) ? parsed.slice(0, 5) : []
      } catch {
        coverImages.value = []
      }
      tsl.value = tslRes.value.data.tsl || { properties: [], events: [], services: [] }
      selectedTraits.value = Array.isArray(tslRes.value.data.traitCodes) ? tslRes.value.data.traitCodes : []
      rebuildFeedSampleJson()
    }
    if (traitsRes.status === 'fulfilled') allTraits.value = traitsRes.value?.data || []
    if (devRes.status === 'fulfilled') productDevices.value = devRes.value?.data || []
    if (allDevRes.status === 'fulfilled') allTenantDevices.value = allDevRes.value?.data || []
    if (codecRes.status === 'fulfilled') codecs.value = codecRes.value?.data || []
    if (gwRes.status === 'fulfilled') gateways.value = gwRes.value?.data || []
    if (trigRes.status === 'fulfilled') triggers.value = trigRes.value?.data || []
    if (refTrigRes.status === 'fulfilled') referencedTriggers.value = Array.isArray(refTrigRes.value?.data) ? refTrigRes.value.data : []
    if (schedRes.status === 'fulfilled') schedules.value = schedRes.value?.data || []
    if (routeRes.status === 'fulfilled') routes.value = routeRes.value?.data || []
    if (nbRes.status === 'fulfilled') northboundApps.value = Array.isArray(nbRes.value?.data) ? nbRes.value.data : []
    if (docRes.status === 'fulfilled') integrationDoc.value = docRes.value?.data || null
    if (avRes.status === 'fulfilled') videoIntegration.value = avRes.value?.data || null
  } finally {
    loading.value = false
  }
}

async function saveProductInfo() {
  product.value.coverImagesJson = JSON.stringify(coverImages.value)
  await updateIotProduct(productId.value, product.value)
  ElMessage.success(tp('模型基本信息已保存'))
}

const aiGeneratingSummary = ref(false)
const aiGeneratingTsl = ref(false)
const aiTslPopoverVisible = ref(false)
const aiTslForm = reactive({
  userHint: '',
  mode: 'MERGE'
})
const aiTslFeedback = ref(null)
const aiTslError = ref('')
const aiTslUndoSnapshot = ref(null)
const autoAiTslTriggeredIds = new Set()

function rebuildFeedSampleJson() {
  const sample = {}
  for (const p of tsl.value?.properties || []) {
    if (p.dataType === 'BOOL') {
      sample[p.identifier] = true
    } else if (p.dataType === 'STRING') {
      sample[p.identifier] = 'ok'
    } else if (p.dataType === 'JSON') {
      sample[p.identifier] = {}
    } else if (p.dataType === 'ENUM') {
      const enumKeys = Object.keys(p.specs?.enumMap || {})
      sample[p.identifier] = enumKeys.length ? enumKeys[0] : 'default'
    } else {
      const min = p.specs?.min !== undefined && p.specs?.min !== null && p.specs?.min !== '' ? Number(p.specs.min) : null
      const max = p.specs?.max !== undefined && p.specs?.max !== null && p.specs?.max !== '' ? Number(p.specs.max) : null
      let val = 25
      if (min !== null && max !== null) {
        if (val < min || val > max) val = Math.round(((min + max) / 2) * 10) / 10
      } else if (min !== null && val < min) {
        val = min
      } else if (max !== null && val > max) {
        val = max
      }
      sample[p.identifier] = val
    }
  }
  feedForm.jsonText = JSON.stringify(sample, null, 2)
}

async function runAiGenerateTsl({ mode = 'MERGE', userHint = '', auto = false } = {}) {
  const modelName = String(product.value?.name || '').trim()
  if (!modelName) {
    if (!auto) ElMessage.warning(tp('请输入设备模型名称'))
    return
  }
  aiGeneratingTsl.value = true
  aiTslError.value = ''
  try {
    const previousSnapshot = {
      properties: JSON.parse(JSON.stringify(tsl.value?.properties || [])),
      events: JSON.parse(JSON.stringify(tsl.value?.events || [])),
      services: JSON.parse(JSON.stringify(tsl.value?.services || []))
    }
    const res = await generateIotTslWithOortCloud({
      productId: productId.value,
      name: modelName,
      vendor: product.value?.vendor,
      nodeType: product.value?.nodeType,
      protocolType: product.value?.protocolType,
      traitCodes: selectedTraits.value,
      description: product.value?.description,
      detailHtml: product.value?.detailHtml,
      userHint: String(userHint || '').trim() || undefined,
      existingTslJson: JSON.stringify(tsl.value || { properties: [], events: [], services: [] }),
      mode
    })
    const data = res?.data || {}
    if (data.tsl) {
      aiTslUndoSnapshot.value = previousSnapshot
      tsl.value = data.tsl
      rebuildFeedSampleJson()
      await saveIotProductTsl(productId.value, {
        tslJson: JSON.stringify(tsl.value),
        traitCodes: selectedTraits.value
      })
      const counts = {
        addedProperties: Number(data.addedProperties || 0),
        addedEvents: Number(data.addedEvents || 0),
        addedServices: Number(data.addedServices || 0),
        skippedDuplicates: Number(data.skippedDuplicates || 0)
      }
      aiTslFeedback.value = {
        mode,
        summary: data.summary || '',
        ...counts
      }
      if (!auto) {
        ElMessage.success(
          `${tp('AI 已自动生成物模型字段')} (+${counts.addedProperties} ${tp('属性')} / +${counts.addedEvents} ${tp('事件')} / +${counts.addedServices} ${tp('控制指令')})`
        )
      }
    }
  } catch (err) {
    const msg = String(err?.message || '')
    const friendly = msg.includes('OortCloud')
      ? tp('请先点击右上角 OortCloud 完成登录授权，或在「大模型管理」中授权 OortCloud')
      : (msg || tp('生成失败'))
    aiTslError.value = friendly
    if (!auto) ElMessage.warning(friendly)
  } finally {
    aiGeneratingTsl.value = false
  }
}

async function submitManualAiTsl() {
  aiTslPopoverVisible.value = false
  await runAiGenerateTsl({
    mode: aiTslForm.mode,
    userHint: aiTslForm.userHint,
    auto: false
  })
}

async function undoAiGenerateTsl() {
  if (!aiTslUndoSnapshot.value) return
  tsl.value = JSON.parse(JSON.stringify(aiTslUndoSnapshot.value))
  rebuildFeedSampleJson()
  await saveIotProductTsl(productId.value, {
    tslJson: JSON.stringify(tsl.value),
    traitCodes: selectedTraits.value
  })
  aiTslUndoSnapshot.value = null
  aiTslFeedback.value = null
  ElMessage.success(tp('已撤销本次 AI 生成并恢复原有主表'))
}

async function triggerAutoAiTslIfNeeded(forceFromCreate = false) {
  if (loading.value || aiGeneratingTsl.value) return
  const pid = String(product.value?.id || productId.value || '').trim()
  const modelName = String(product.value?.name || '').trim()
  if (!pid || !modelName || autoAiTslTriggeredIds.has(pid)) return
  const isEmptyTsl =
    !(tsl.value?.properties?.length) &&
    !(tsl.value?.events?.length) &&
    !(tsl.value?.services?.length)
  if (!forceFromCreate && !isEmptyTsl) return
  autoAiTslTriggeredIds.add(pid)
  await runAiGenerateTsl({ mode: 'MERGE', auto: true })
}

async function handleGenerateDetailSummary() {
  const modelName = String(product.value?.name || '').trim()
  if (!modelName) {
    ElMessage.warning(tp('请输入设备模型名称'))
    return
  }
  aiGeneratingSummary.value = true
  try {
    const res = await generateIotModelDescriptionWithOortCloud({
      name: modelName,
      nodeType: product.value.nodeType,
      protocolType: product.value.protocolType,
      traitCodes: selectedTraits.value,
      existingText: product.value.description,
      maxLength: 500,
      scene: 'DETAIL_SUMMARY'
    })
    if (res?.data?.text) {
      product.value.description = res.data.text
      ElMessage.success(tp('已通过 OortCloud 生成描述'))
    }
  } catch (err) {
    const msg = String(err?.message || '')
    ElMessage.warning(
      msg.includes('OortCloud')
        ? tp('请先点击右上角 OortCloud 完成登录授权，或在「大模型管理」中授权 OortCloud')
        : (msg || tp('生成描述失败'))
    )
  } finally {
    aiGeneratingSummary.value = false
  }
}

async function onTraitsChanged() {
  await saveAllDraft()
  await loadAll()
}

async function saveAllDraft() {
  product.value.coverImagesJson = JSON.stringify(coverImages.value)
  await updateIotProduct(productId.value, product.value)
  await saveIotProductTsl(productId.value, {
    tslJson: JSON.stringify(tsl.value),
    traitCodes: selectedTraits.value
  })
  ElMessage.success(tp('草稿已保存'))
}

async function handlePublish() {
  await saveAllDraft()
  await publishIotProductTsl(productId.value)
  ElMessage.success(tp('物模型版本已发布'))
  await loadAll()
}

function openPropDialog(row = null, idx = -1) {
  propDialog.editIndex = idx
  propDialog.form = row
    ? { identifier: row.identifier, name: row.name, dataType: row.dataType, accessMode: row.accessMode || 'r', min: row.specs?.min, max: row.specs?.max, unit: row.specs?.unit || '' }
    : { identifier: '', name: '', dataType: 'DOUBLE', accessMode: 'r', min: 0, max: 100, unit: '' }
  propDialog.visible = true
}

function savePropDialog() {
  const item = {
    identifier: propDialog.form.identifier.trim(),
    name: propDialog.form.name.trim(),
    dataType: propDialog.form.dataType,
    accessMode: propDialog.form.accessMode,
    specs: { min: propDialog.form.min, max: propDialog.form.max, unit: propDialog.form.unit }
  }
  if (propDialog.editIndex >= 0) tsl.value.properties.splice(propDialog.editIndex, 1, item)
  else tsl.value.properties.push(item)
  propDialog.visible = false
}

function openEventDialog() {
  eventDialog.form = { identifier: '', name: '', level: 'info' }
  eventDialog.visible = true
}

function saveEventDialog() {
  tsl.value.events.push({ ...eventDialog.form, outputParams: [] })
  eventDialog.visible = false
}

function openServiceDialog() {
  serviceDialog.form = { identifier: '', name: '', callType: 'sync' }
  serviceDialog.visible = true
}

function saveServiceDialog() {
  tsl.value.services.push({ ...serviceDialog.form, inputParams: [], outputParams: [] })
  serviceDialog.visible = false
}

function parseJsonArraySafe(raw, fallback = []) {
  if (!raw) return [...fallback]
  try {
    const parsed = typeof raw === 'string' ? JSON.parse(raw) : raw
    return Array.isArray(parsed) ? parsed : [...fallback]
  } catch {
    return [...fallback]
  }
}

function formatTriggerCondition(row) {
  if (row?.conditionOp === 'OUT_OF_RANGE') {
    return `${tp('高于')} ${row.thresholdX ?? '-'} ${tp('或低于')} ${row.thresholdY ?? '-'}`
  }
  return `${tp(formatCondition(row?.conditionOp))} ${row?.thresholdX ?? '-'}`
}

function formatContactsPreview(json) {
  const list = parseJsonArraySafe(json)
  return list.length ? list.join('、') : '-'
}

function formatChannelsPreview(json) {
  const list = parseJsonArraySafe(json)
  return list.length ? list.map(c => tp(formatNotifyChannel(c))).join('、') : '-'
}

function applyAlarmTemplatePreset(val) {
  if (val) {
    triggerDialog.form.alarmTemplate = val
  }
}

function resolveTenantDeviceName(devId) {
  const found = allTenantDevices.value.find(d => d.deviceId === devId)
  return found?.deviceName || devId || '-'
}

async function onLinkageTargetChange(targetDeviceId) {
  const dev = allTenantDevices.value.find(d => d.deviceId === targetDeviceId)
  const prodId = dev?.productId
  if (!prodId) return
  if (!targetModelServicesCache[prodId]) {
    try {
      const res = await getIotProductTsl(prodId)
      const svcs = res?.data?.tsl?.services
      targetModelServicesCache[prodId] = Array.isArray(svcs) ? svcs : []
    } catch {
      targetModelServicesCache[prodId] = []
    }
  }
  const available = targetModelServicesCache[prodId]
  if (available.length && !available.some(s => s.identifier === triggerDialog.form.linkageServiceIdentifier)) {
    triggerDialog.form.linkageServiceIdentifier = available[0].identifier
  }
}

function openNorthboundDialog(row = null) {
  northboundDialog.subscribeCurrent = row ? Boolean(row.subscribedToProduct) : true
  northboundDialog.form = row
    ? {
        id: row.id,
        appName: row.appName || '',
        webhookUrl: row.webhookUrl || '',
        description: row.description || ''
      }
    : { id: '', appName: '', webhookUrl: '', description: '' }
  northboundDialog.visible = true
}

async function submitNorthboundApp() {
  if (!String(northboundDialog.form.appName || '').trim()) {
    ElMessage.warning(tp('请输入应用名称'))
    return
  }
  northboundDialog.saving = true
  try {
    if (northboundDialog.form.id) {
      await updateNorthboundApp(northboundDialog.form.id, {
        appName: northboundDialog.form.appName.trim(),
        webhookUrl: northboundDialog.form.webhookUrl?.trim() || '',
        description: northboundDialog.form.description?.trim() || ''
      })
      await toggleNorthboundAppSubscription(northboundDialog.form.id, productId.value, northboundDialog.subscribeCurrent)
      ElMessage.success(tp('北向凭证已更新'))
    } else {
      const res = await createNorthboundApp({
        appName: northboundDialog.form.appName.trim(),
        webhookUrl: northboundDialog.form.webhookUrl?.trim() || '',
        description: northboundDialog.form.description?.trim() || '',
        subscribedProductIds: northboundDialog.subscribeCurrent ? [productId.value] : []
      })
      const created = res?.data || {}
      nbSecretModal.appKey = created.appKey || ''
      nbSecretModal.plainAppSecret = created.plainAppSecret || ''
      nbSecretModal.visible = true
      ElMessage.success(tp('北向凭证已创建'))
    }
    northboundDialog.visible = false
    const listRes = await listNorthboundApps({ productId: productId.value })
    northboundApps.value = Array.isArray(listRes?.data) ? listRes.data : []
  } finally {
    northboundDialog.saving = false
  }
}

async function handleToggleNorthboundSub(row, subscribed) {
  await toggleNorthboundAppSubscription(row.id, productId.value, Boolean(subscribed))
  row.subscribedToProduct = Boolean(subscribed)
  ElMessage.success(subscribed ? tp('已启用当前模型北向订阅') : tp('已取消当前模型北向订阅'))
}

async function handleRotateNorthboundSecret(row) {
  const res = await rotateNorthboundAppSecret(row.id)
  const rotated = res?.data || {}
  nbSecretModal.appKey = rotated.appKey || row.appKey
  nbSecretModal.plainAppSecret = rotated.plainAppSecret || ''
  nbSecretModal.visible = true
  ElMessage.success(tp('密钥轮换成功'))
}

async function handleDeleteNorthboundApp(id) {
  await deleteNorthboundApp(id)
  northboundApps.value = northboundApps.value.filter(item => item.id !== id)
  ElMessage.success(tp('北向凭证已删除'))
}

function openTriggerDialog(enableLinkage = false, row = null) {
  const isEdit = row && row.id
  triggerDialog.linkage = isEdit ? Number(row.linkageEnabled) === 1 : Boolean(enableLinkage)
  triggerDialog.templatePreset = ''
  triggerDialog.contactsText = isEdit ? parseJsonArraySafe(row.notifyContactsJson).join(', ') : ''
  triggerDialog.channels = isEdit ? parseJsonArraySafe(row.notifyChannelsJson, ['WEB_INBOX']) : ['WEB_INBOX']
  triggerDialog.form = isEdit
    ? {
        id: row.id,
        name: row.name || '',
        identifier: row.identifier || '',
        conditionOp: row.conditionOp || 'GT',
        thresholdX: row.thresholdX ?? 30,
        thresholdY: row.thresholdY ?? 10,
        alarmTemplate: row.alarmTemplate || '设备 ${deviceId} 指标 ${identifier} 触发告警 (${value})',
        durationMinutes: row.durationMinutes ?? 0,
        cooldownSeconds: row.cooldownSeconds ?? 60,
        enabled: row.enabled ?? 1,
        linkageTargetDeviceId: row.linkageTargetDeviceId || '',
        linkageServiceIdentifier: row.linkageServiceIdentifier || ''
      }
    : {
        id: '',
        name: '',
        identifier: tsl.value.properties?.[0]?.identifier || '',
        conditionOp: 'GT',
        thresholdX: 30,
        thresholdY: 10,
        alarmTemplate: '设备 ${deviceId} 指标 ${identifier} 触发告警 (${value})',
        durationMinutes: 0,
        cooldownSeconds: 60,
        enabled: 1,
        linkageTargetDeviceId: '',
        linkageServiceIdentifier: ''
      }
  if (triggerDialog.form.linkageTargetDeviceId) {
    void onLinkageTargetChange(triggerDialog.form.linkageTargetDeviceId)
  }
  triggerDialog.visible = true
}

function onTriggerSelectionChange(rows) {
  selectedTriggerRows.value = Array.isArray(rows) ? rows : []
}

async function reloadTriggers() {
  const res = await listIotTriggers(productId.value)
  triggers.value = res?.data || []
}

async function submitTrigger() {
  const contacts = triggerDialog.contactsText
    .split(/[,，、\s]+/)
    .map(s => s.trim())
    .filter(Boolean)
  await saveIotTrigger(productId.value, {
    ...triggerDialog.form,
    id: triggerDialog.form.id || undefined,
    notifyContactsJson: JSON.stringify(contacts),
    notifyChannelsJson: JSON.stringify(triggerDialog.channels.length ? triggerDialog.channels : ['WEB_INBOX']),
    linkageEnabled: triggerDialog.linkage ? 1 : 0
  })
  ElMessage.success(tp('触发器已保存'))
  triggerDialog.visible = false
  await reloadTriggers()
}

async function toggleTriggerEnabled(row, enabledBool) {
  await saveIotTrigger(productId.value, {
    ...row,
    enabled: enabledBool ? 1 : 0
  })
  row.enabled = enabledBool ? 1 : 0
  ElMessage.success(enabledBool ? tp('触发器已开启') : tp('触发器已关闭'))
}

async function batchToggleTriggers(enabledVal) {
  if (!selectedTriggerRows.value.length) return
  for (const row of selectedTriggerRows.value) {
    await saveIotTrigger(productId.value, { ...row, enabled: enabledVal })
  }
  ElMessage.success(enabledVal ? tp('已批量开启触发器') : tp('已批量关闭触发器'))
  await reloadTriggers()
}

async function batchDeleteTriggers() {
  if (!selectedTriggerRows.value.length) return
  for (const row of selectedTriggerRows.value) {
    await deleteIotTrigger(productId.value, row.id)
  }
  selectedTriggerRows.value = []
  ElMessage.success(tp('已批量删除触发器'))
  await reloadTriggers()
}

async function removeTrigger(id) {
  await deleteIotTrigger(productId.value, id)
  triggers.value = triggers.value.filter(item => item.id !== id)
}

async function openAlarmLogsDrawer() {
  alarmDrawer.keyword = ''
  const res = await listIotAlarmLogs(productId.value)
  alarmDrawer.logs = res?.data || []
  alarmDrawer.visible = true
}

function openScheduleDialog(row = null) {
  const isEdit = row && row.id
  scheduleDialog.aiGenerating = false
  scheduleDialog.form = isEdit
    ? {
        id: row.id,
        name: row.name || '',
        execMode: row.execMode || 'RECURRING',
        serviceIdentifier: row.serviceIdentifier || '',
        commandPayloadJson: row.commandPayloadJson || '{}',
        cycleType: row.cycleType || 'DAILY',
        intervalDays: row.intervalDays || 1,
        triggerTime: row.triggerTime || '08:00:00',
        startTime: row.startTime || '',
        endTime: row.endTime || '',
        description: row.description || '',
        enabled: row.enabled ?? 1
      }
    : {
        id: '',
        name: '',
        execMode: 'RECURRING',
        serviceIdentifier: tsl.value.services?.[0]?.identifier || '',
        commandPayloadJson: '{}',
        cycleType: 'DAILY',
        intervalDays: 1,
        triggerTime: '08:00:00',
        startTime: '',
        endTime: '',
        description: '',
        enabled: 1
      }
  scheduleDialog.visible = true
}

function onSelectSchedulePhrase(phrase) {
  const text = String(phrase || '').trim()
  if (!text) return
  scheduleDialog.form.description = text.slice(0, 200)
}

async function handleGenerateScheduleDescription() {
  const taskName = String(scheduleDialog.form.name || '').trim()
  const modelName = String(product.value?.name || taskName || '').trim()
  if (!modelName) {
    ElMessage.warning(tp('请先输入任务名称'))
    return
  }
  scheduleDialog.aiGenerating = true
  try {
    const res = await generateIotModelDescriptionWithOortCloud({
      name: `${modelName} · ${taskName || tp('定时任务')}`,
      nodeType: product.value.nodeType,
      protocolType: product.value.protocolType,
      traitCodes: selectedTraits.value,
      existingText: scheduleDialog.form.description,
      maxLength: 200,
      scene: 'SCHEDULE_DESC'
    })
    if (res?.data?.text) {
      scheduleDialog.form.description = res.data.text
      ElMessage.success(tp('已通过 OortCloud 生成任务描述'))
    }
  } catch (err) {
    const msg = String(err?.message || '')
    ElMessage.warning(
      msg.includes('OortCloud')
        ? tp('请先点击右上角 OortCloud 完成登录授权，或在「大模型管理」中授权 OortCloud')
        : (msg || tp('生成描述失败'))
    )
  } finally {
    scheduleDialog.aiGenerating = false
  }
}

function onScheduleSelectionChange(rows) {
  selectedScheduleRows.value = Array.isArray(rows) ? rows : []
}

async function reloadSchedules() {
  const res = await listIotSchedules(productId.value)
  schedules.value = res?.data || []
}

async function submitSchedule() {
  await saveIotSchedule(productId.value, {
    ...scheduleDialog.form,
    id: scheduleDialog.form.id || undefined,
    startTime: scheduleDialog.form.startTime || null,
    endTime: scheduleDialog.form.endTime || null
  })
  ElMessage.success(tp('定时任务已保存'))
  scheduleDialog.visible = false
  await reloadSchedules()
}

async function toggleScheduleEnabled(row, enabledBool) {
  await saveIotSchedule(productId.value, {
    ...row,
    enabled: enabledBool ? 1 : 0
  })
  row.enabled = enabledBool ? 1 : 0
  ElMessage.success(enabledBool ? tp('定时任务已开启') : tp('定时任务已关闭'))
}

async function batchToggleSchedules(enabledVal) {
  if (!selectedScheduleRows.value.length) return
  for (const row of selectedScheduleRows.value) {
    await saveIotSchedule(productId.value, { ...row, enabled: enabledVal })
  }
  ElMessage.success(enabledVal ? tp('已批量开启定时任务') : tp('已批量关闭定时任务'))
  await reloadSchedules()
}

async function batchDeleteSchedules() {
  if (!selectedScheduleRows.value.length) return
  for (const row of selectedScheduleRows.value) {
    await deleteIotSchedule(productId.value, row.id)
  }
  selectedScheduleRows.value = []
  ElMessage.success(tp('已批量删除定时任务'))
  await reloadSchedules()
}

async function removeSchedule(id) {
  await deleteIotSchedule(productId.value, id)
  schedules.value = schedules.value.filter(item => item.id !== id)
}

async function handleRunScheduleNow(row) {
  const res = await runIotScheduleNow(productId.value, row.id)
  const created = Array.isArray(res?.data) ? res.data : []
  ElMessage.success(`${tp('已触发立即执行，生成日志')} ${created.length} ${tp('条')}`)
  await openScheduleLogsDrawer()
}

async function openScheduleLogsDrawer() {
  scheduleLogDrawer.visible = true
  scheduleLogDrawer.loading = true
  try {
    const res = await listIotScheduleLogs(productId.value)
    scheduleLogDrawer.logs = Array.isArray(res?.data) ? res.data : []
  } finally {
    scheduleLogDrawer.loading = false
  }
}

function openWebhookDialog(row = null) {
  const isEdit = row && row.id
  const cfg = isEdit ? parseRouteConfig(row.configJson) : {}
  webhookDialog.id = isEdit ? row.id : ''
  webhookDialog.name = isEdit ? (row.name || '') : ''
  webhookDialog.url = cfg.url || ''
  webhookDialog.visible = true
}

async function submitWebhook() {
  await saveIotRoute(productId.value, {
    id: webhookDialog.id || undefined,
    name: webhookDialog.name,
    routeType: 'API_WEBHOOK',
    configJson: JSON.stringify({ url: webhookDialog.url, method: 'POST' })
  })
  ElMessage.success(tp('转发规则已保存'))
  webhookDialog.visible = false
  const res = await listIotRoutes(productId.value)
  routes.value = res?.data || []
}

function openOssRouteDialog(row = null) {
  const isEdit = row && row.id
  const cfg = isEdit ? parseRouteConfig(row.configJson) : {}
  ossRouteDialog.id = isEdit ? row.id : ''
  ossRouteDialog.name = isEdit ? (row.name || '默认 OSS 文件归档') : '默认 OSS 文件归档'
  ossRouteDialog.ossConfigKey = cfg.ossConfigKey || 'default'
  ossRouteDialog.pathSuffix = cfg.pathSuffix || 'records'
  ossRouteDialog.visible = true
}

async function submitOssRoute() {
  if (!String(ossRouteDialog.name || '').trim()) {
    ElMessage.warning(tp('请输入规则名称'))
    return
  }
  await saveIotRoute(productId.value, {
    id: ossRouteDialog.id || undefined,
    name: ossRouteDialog.name.trim(),
    routeType: 'OSS_FILE',
    configJson: JSON.stringify({
      ossConfigKey: ossRouteDialog.ossConfigKey.trim() || 'default',
      pathSuffix: ossRouteDialog.pathSuffix.trim() || 'records'
    })
  })
  ElMessage.success(tp('OSS 文件路由已保存'))
  ossRouteDialog.visible = false
  const res = await listIotRoutes(productId.value)
  routes.value = res?.data || []
}

function onSelectDetailPhrase(phrase) {
  const text = String(phrase || '').trim()
  if (!text) return
  product.value.description = text.slice(0, 500)
}

function parseRouteConfig(configJson) {
  if (!configJson) return {}
  if (typeof configJson === 'object') return configJson
  try {
    return JSON.parse(configJson) || {}
  } catch {
    return {}
  }
}

function defaultMqPort(mqType, useTls) {
  if (mqType === 'MQTT') return useTls ? 8883 : 1883
  return useTls ? 5671 : 5672
}

function onMqTypeChange(nextType) {
  mqDialog.testResult = null
  const current = Number(mqDialog.form.port)
  if (!current || [5672, 5671, 1883, 8883].includes(current)) {
    mqDialog.form.port = defaultMqPort(nextType, mqDialog.form.useTls)
  }
}

function onMqTlsChange(useTls) {
  mqDialog.testResult = null
  const current = Number(mqDialog.form.port)
  if (!current || [5672, 5671, 1883, 8883].includes(current)) {
    mqDialog.form.port = defaultMqPort(mqDialog.form.mqType, useTls)
  }
}

function openMqDialog(row = null) {
  const cfg = row ? parseRouteConfig(row.configJson) : {}
  const mqType = String(cfg.mqType || 'RABBITMQ').toUpperCase()
  const useTls = Boolean(cfg.useTls)
  mqDialog.testResult = null
  Object.assign(mqDialog.form, {
    id: row?.id || '',
    name: row?.name || '',
    enabled: row?.enabled == null ? 1 : Number(row.enabled),
    mqType,
    host: cfg.host || '',
    port: Number(cfg.port || defaultMqPort(mqType, useTls)),
    useTls,
    virtualHost: cfg.virtualHost || '/',
    username: cfg.username || '',
    password: '',
    hasPassword: Boolean(cfg.hasPassword),
    exchange: cfg.exchange || '',
    routingKey: cfg.routingKey || (row ? '' : 'vls.${productKey}.${deviceId}'),
    bootstrapServers: cfg.bootstrapServers || '',
    topic: cfg.topic || 'vls-iot-telemetry',
    securityProtocol: cfg.securityProtocol || 'PLAINTEXT',
    saslMechanism: cfg.saslMechanism || 'PLAIN',
    saslUsername: cfg.saslUsername || '',
    saslPassword: '',
    hasSaslPassword: Boolean(cfg.hasSaslPassword),
    qos: cfg.qos == null ? 1 : Number(cfg.qos),
    clientId: cfg.clientId || ''
  })
  mqDialog.visible = true
}

function validateAndBuildMqPayload() {
  const f = mqDialog.form
  if (!String(f.name || '').trim()) {
    ElMessage.warning(tp('请输入规则名称'))
    return null
  }
  const mqType = String(f.mqType || 'RABBITMQ').toUpperCase()
  let config = null
  if (mqType === 'RABBITMQ') {
    if (!String(f.host || '').trim()) {
      ElMessage.warning(tp('请输入 RabbitMQ 主机地址'))
      return null
    }
    if (!String(f.exchange || '').trim() && !String(f.routingKey || '').trim()) {
      ElMessage.warning(tp('Exchange 与 Routing Key 不能同时为空'))
      return null
    }
    config = {
      mqType: 'RABBITMQ',
      host: f.host.trim(),
      port: Number(f.port || defaultMqPort('RABBITMQ', f.useTls)),
      useTls: Boolean(f.useTls),
      virtualHost: String(f.virtualHost || '/').trim() || '/',
      username: String(f.username || '').trim(),
      password: f.password || '',
      exchange: String(f.exchange || '').trim(),
      routingKey: String(f.routingKey || '').trim()
    }
  } else if (mqType === 'KAFKA') {
    if (!String(f.bootstrapServers || '').trim()) {
      ElMessage.warning(tp('请输入 Kafka Bootstrap Servers'))
      return null
    }
    if (!String(f.topic || '').trim()) {
      ElMessage.warning(tp('请输入 Kafka Topic'))
      return null
    }
    if (f.securityProtocol !== 'PLAINTEXT' && !String(f.saslUsername || '').trim()) {
      ElMessage.warning(tp('启用 SASL 认证时用户名不能为空'))
      return null
    }
    config = {
      mqType: 'KAFKA',
      bootstrapServers: f.bootstrapServers.trim(),
      topic: f.topic.trim(),
      securityProtocol: f.securityProtocol || 'PLAINTEXT',
      ...(f.securityProtocol !== 'PLAINTEXT'
        ? {
            saslMechanism: f.saslMechanism || 'PLAIN',
            saslUsername: String(f.saslUsername || '').trim(),
            saslPassword: f.saslPassword || ''
          }
        : {})
    }
  } else {
    if (!String(f.host || '').trim()) {
      ElMessage.warning(tp('请输入 MQTT Broker 主机地址'))
      return null
    }
    const topic = String(f.topic || '').trim()
    if (!topic || topic.includes('+') || topic.includes('#')) {
      ElMessage.warning(tp('MQTT 转发 Topic 不能为空且不能包含 + / # 通配符'))
      return null
    }
    config = {
      mqType: 'MQTT',
      host: f.host.trim(),
      port: Number(f.port || defaultMqPort('MQTT', f.useTls)),
      useTls: Boolean(f.useTls),
      topic,
      qos: Number(f.qos ?? 1),
      clientId: String(f.clientId || '').trim(),
      username: String(f.username || '').trim(),
      password: f.password || ''
    }
  }
  return {
    id: f.id || undefined,
    name: f.name.trim(),
    routeType: 'MQ',
    enabled: Number(f.enabled ?? 1),
    configJson: JSON.stringify(config)
  }
}

async function handleTestMqForm() {
  const payload = validateAndBuildMqPayload()
  if (!payload) return
  mqDialog.testing = true
  mqDialog.testResult = null
  try {
    const res = await testIotRouteConnection(productId.value, payload)
    const data = res?.data || {}
    mqDialog.testResult = {
      ok: true,
      latencyMs: data.latencyMs,
      message: data.message || tp('连接测试成功')
    }
  } catch (err) {
    mqDialog.testResult = {
      ok: false,
      message: err?.message || tp('连接测试失败')
    }
  } finally {
    mqDialog.testing = false
  }
}

async function submitMq() {
  const payload = validateAndBuildMqPayload()
  if (!payload) return
  mqDialog.saving = true
  try {
    await saveIotRoute(productId.value, payload)
    ElMessage.success(tp('MQ 转发规则已保存'))
    mqDialog.visible = false
    const res = await listIotRoutes(productId.value)
    routes.value = res?.data || []
  } finally {
    mqDialog.saving = false
  }
}

function defaultDbPort(dbType) {
  return { MYSQL: 3306, POSTGRESQL: 5432, SQLSERVER: 1433, ORACLE: 1521 }[dbType] || 3306
}

function onDbTypeChange(nextType) {
  dbDialog.testResult = null
  const current = Number(dbDialog.form.port)
  if (!current || [3306, 5432, 1433, 1521].includes(current)) {
    dbDialog.form.port = defaultDbPort(nextType)
  }
}

function toSafeColumnName(raw, fallback = 'col_val') {
  const cleaned = String(raw || '')
    .replace(/([a-z0-9])([A-Z])/g, '$1_$2')
    .replace(/[^A-Za-z0-9_]/g, '_')
    .toLowerCase()
    .replace(/^[^A-Za-z_]+/, '')
  return cleaned || fallback
}

function importTslFieldsToDbMapping() {
  const rows = [
    { sourceField: '$deviceId', targetColumn: 'device_id' },
    { sourceField: '$reportedAt', targetColumn: 'reported_at' }
  ]
  const used = new Set(['device_id', 'reported_at'])
  const propList = tsl.value?.properties || []
  for (const prop of propList) {
    if (!prop?.identifier) continue
    let col = toSafeColumnName(prop.identifier, 'prop_val')
    while (used.has(col)) col += '_v'
    used.add(col)
    rows.push({ sourceField: prop.identifier, targetColumn: col })
  }
  if (!propList.length) {
    rows.push({ sourceField: '$payloadJson', targetColumn: 'payload_json' })
  }
  dbDialog.form.fieldMappings = rows
}

function addDbMappingRow() {
  dbDialog.form.fieldMappings.push({ sourceField: '', targetColumn: '' })
}

function removeDbMappingRow(index) {
  dbDialog.form.fieldMappings.splice(index, 1)
}

function buildExternalDbDdl(cfg, propList = []) {
  const dbType = String(cfg?.dbType || 'MYSQL').toUpperCase()
  const rawTable = String(cfg?.tableName || 'iot_telemetry_log').trim().replace(/[^A-Za-z0-9_.]/g, '') || 'iot_telemetry_log'
  const propMap = new Map((propList || []).map(p => [p.identifier, p]))
  const writeMode = String(cfg?.writeMode || 'STANDARD_JSON').toUpperCase()

  const colTypeFor = (sourceField) => {
    const tslType = String(propMap.get(sourceField)?.dataType || '').toUpperCase()
    const dtMap = {
      MYSQL: { num: 'DOUBLE', int: 'BIGINT', bool: 'TINYINT(1)', ts: 'DATETIME(3)', long: 'LONGTEXT', short: 'VARCHAR(64)', str: 'VARCHAR(255)' },
      POSTGRESQL: { num: 'DOUBLE PRECISION', int: 'BIGINT', bool: 'BOOLEAN', ts: 'TIMESTAMP(3)', long: 'TEXT', short: 'VARCHAR(64)', str: 'VARCHAR(255)' },
      SQLSERVER: { num: 'FLOAT', int: 'BIGINT', bool: 'BIT', ts: 'DATETIME2(3)', long: 'NVARCHAR(MAX)', short: 'NVARCHAR(64)', str: 'NVARCHAR(255)' },
      ORACLE: { num: 'BINARY_DOUBLE', int: 'NUMBER(19)', bool: 'NUMBER(1)', ts: 'TIMESTAMP(3)', long: 'CLOB', short: 'VARCHAR2(64)', str: 'VARCHAR2(256)' }
    }[dbType] || { num: 'DOUBLE', int: 'BIGINT', bool: 'TINYINT(1)', ts: 'DATETIME(3)', long: 'LONGTEXT', short: 'VARCHAR(64)', str: 'VARCHAR(255)' }
    if (sourceField === '$reportedAt') return dtMap.ts
    if (sourceField === '$payloadJson' || sourceField === '$alarmsJson') return dtMap.long
    if (['$deviceId', '$productKey', '$tenantId'].includes(sourceField)) return dtMap.short
    if (['DOUBLE', 'FLOAT', 'NUMERIC'].includes(tslType)) return dtMap.num
    if (tslType === 'INT') return dtMap.int
    if (tslType === 'BOOL') return dtMap.bool
    return dtMap.str
  }

  const columns = writeMode === 'FIELD_MAPPING'
    ? (cfg?.fieldMappings || [])
        .filter(item => String(item?.targetColumn || '').trim())
        .map(item => ({
          name: String(item.targetColumn).trim().replace(/[^A-Za-z0-9_]/g, '') || 'col_val',
          type: colTypeFor(String(item.sourceField || '').trim())
        }))
    : [
        { name: 'device_id', type: colTypeFor('$deviceId') },
        { name: 'product_key', type: colTypeFor('$productKey') },
        { name: 'tenant_id', type: colTypeFor('$tenantId') },
        { name: 'payload_json', type: colTypeFor('$payloadJson') },
        { name: 'alarms_json', type: colTypeFor('$alarmsJson') },
        { name: 'reported_at', type: colTypeFor('$reportedAt') }
      ]

  const finalCols = columns.length ? columns : [{ name: 'device_id', type: colTypeFor('$deviceId') }]
  if (dbType === 'POSTGRESQL') {
    const body = ['  id BIGSERIAL PRIMARY KEY', ...finalCols.map(c => `  ${c.name} ${c.type} NULL`)].join(',\n')
    return `CREATE TABLE IF NOT EXISTS ${rawTable} (\n${body}\n);`
  }
  if (dbType === 'SQLSERVER') {
    const body = ['  id BIGINT IDENTITY(1,1) PRIMARY KEY', ...finalCols.map(c => `  ${c.name} ${c.type} NULL`)].join(',\n')
    return `IF OBJECT_ID('${rawTable}', 'U') IS NULL\nCREATE TABLE ${rawTable} (\n${body}\n);`
  }
  if (dbType === 'ORACLE') {
    const body = ['  id NUMBER(19) GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY', ...finalCols.map(c => `  ${c.name} ${c.type} NULL`)].join(',\n')
    return `CREATE TABLE ${rawTable} (\n${body}\n);`
  }
  const mysqlBody = [
    '  `id` BIGINT NOT NULL AUTO_INCREMENT',
    ...finalCols.map(c => `  \`${c.name}\` ${c.type} NULL`),
    '  PRIMARY KEY (`id`)'
  ].join(',\n')
  return `CREATE TABLE IF NOT EXISTS \`${rawTable.replace(/\./g, '`.`')}\` (\n${mysqlBody}\n) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;`
}

async function copySqlText(sql) {
  const text = String(sql || '')
  if (!text) return
  try {
    if (navigator?.clipboard?.writeText) {
      await navigator.clipboard.writeText(text)
    } else {
      throw new Error('clipboard unavailable')
    }
  } catch {
    const ta = document.createElement('textarea')
    ta.value = text
    ta.style.position = 'fixed'
    ta.style.opacity = '0'
    document.body.appendChild(ta)
    ta.select()
    document.execCommand('copy')
    document.body.removeChild(ta)
  }
  ElMessage.success(tp('建表 SQL 已复制到剪贴板'))
}

function openDbDialog(row = null) {
  const cfg = row ? parseRouteConfig(row.configJson) : {}
  const dbType = String(cfg.dbType || 'MYSQL').toUpperCase()
  dbDialog.testResult = null
  Object.assign(dbDialog.form, {
    id: row?.id || '',
    name: row?.name || '',
    enabled: row?.enabled == null ? 1 : Number(row.enabled),
    dbType,
    host: cfg.host || '',
    port: Number(cfg.port || defaultDbPort(dbType)),
    database: cfg.database || '',
    tableName: cfg.tableName || 'iot_telemetry_log',
    username: cfg.username || '',
    password: '',
    hasPassword: Boolean(cfg.hasPassword),
    useSsl: Boolean(cfg.useSsl),
    writeMode: cfg.writeMode || 'STANDARD_JSON',
    fieldMappings: Array.isArray(cfg.fieldMappings)
      ? cfg.fieldMappings.map(m => ({ sourceField: m.sourceField || '', targetColumn: m.targetColumn || '' }))
      : []
  })
  dbDialog.visible = true
}

function openDbDdlDialog(row) {
  const cfg = parseRouteConfig(row?.configJson)
  ddlPreviewDialog.title = `${tp('推荐建表 SQL')} · ${row?.name || formatExternalDbType(cfg.dbType)}`
  ddlPreviewDialog.sql = buildExternalDbDdl(cfg, tsl.value?.properties || [])
  ddlPreviewDialog.visible = true
}

function validateAndBuildDbPayload() {
  const f = dbDialog.form
  if (!String(f.name || '').trim()) {
    ElMessage.warning(tp('请输入规则名称'))
    return null
  }
  if (!String(f.host || '').trim() || !String(f.database || '').trim() || !String(f.tableName || '').trim() || !String(f.username || '').trim()) {
    ElMessage.warning(tp('请完整填写数据库主机、库名、目标表名与用户名'))
    return null
  }
  let cleanMappings = []
  if (f.writeMode === 'FIELD_MAPPING') {
    cleanMappings = (f.fieldMappings || [])
      .map(m => ({
        sourceField: String(m.sourceField || '').trim(),
        targetColumn: String(m.targetColumn || '').trim()
      }))
      .filter(m => m.sourceField || m.targetColumn)
    if (!cleanMappings.length || cleanMappings.some(m => !m.sourceField || !m.targetColumn)) {
      ElMessage.warning(tp('字段映射模式下请确保每行源字段与目标列名均已填写'))
      return null
    }
  }
  return {
    id: f.id || undefined,
    name: f.name.trim(),
    routeType: 'EXTERNAL_DB',
    enabled: Number(f.enabled ?? 1),
    configJson: JSON.stringify({
      dbType: f.dbType,
      host: f.host.trim(),
      port: Number(f.port || defaultDbPort(f.dbType)),
      database: f.database.trim(),
      tableName: f.tableName.trim(),
      username: f.username.trim(),
      password: f.password || '',
      useSsl: Boolean(f.useSsl),
      writeMode: f.writeMode || 'STANDARD_JSON',
      fieldMappings: cleanMappings
    })
  }
}

async function handleTestDbForm() {
  const payload = validateAndBuildDbPayload()
  if (!payload) return
  dbDialog.testing = true
  dbDialog.testResult = null
  try {
    const res = await testIotRouteConnection(productId.value, payload)
    const data = res?.data || {}
    dbDialog.testResult = {
      ok: true,
      latencyMs: data.latencyMs,
      message: data.message || tp('连接测试成功')
    }
  } catch (err) {
    dbDialog.testResult = {
      ok: false,
      message: err?.message || tp('连接测试失败')
    }
  } finally {
    dbDialog.testing = false
  }
}

async function submitDb() {
  const payload = validateAndBuildDbPayload()
  if (!payload) return
  dbDialog.saving = true
  try {
    await saveIotRoute(productId.value, payload)
    ElMessage.success(tp('外部数据库同步规则已保存'))
    dbDialog.visible = false
    const res = await listIotRoutes(productId.value)
    routes.value = res?.data || []
  } finally {
    dbDialog.saving = false
  }
}

async function handleTestSavedRoute(row) {
  if (!row?.id) return
  testingRouteId.value = row.id
  try {
    const res = await testIotRouteConnection(productId.value, {
      id: row.id,
      name: row.name,
      routeType: row.routeType,
      configJson: row.configJson
    })
    const data = res?.data || {}
    ElMessage.success(`${data.message || tp('连接测试成功')} (${data.latencyMs || 1} ms)`)
  } catch (err) {
    if (err?.message) {
      ElMessage.error(err.message)
    }
  } finally {
    testingRouteId.value = ''
  }
}

async function removeRoute(id) {
  await deleteIotRoute(productId.value, id)
  routes.value = routes.value.filter(item => item.id !== id)
}

function openCodecDialog(row = null) {
  const isEdit = row && row.id
  codecDialog.mode = 'online'
  codecDialog.form = isEdit
    ? {
        id: row.id,
        name: row.name || '',
        codecType: row.codecType || 'JSONPATH',
        direction: row.direction || 'BOTH',
        enabled: row.enabled ?? 1,
        scriptContent: row.scriptContent || '',
        mappingJson: row.mappingJson || ''
      }
    : { id: '', name: '', codecType: 'JSONPATH', direction: 'BOTH', enabled: 1, scriptContent: '', mappingJson: '' }
  codecDialog.visible = true
}

async function toggleCodecEnabled(codec) {
  const next = Number(codec.enabled) === 0 ? 1 : 0
  await saveIotCodec(productId.value, {
    ...codec,
    enabled: next
  })
  codec.enabled = next
  ElMessage.success(next === 1 ? tp('解释器已启用') : tp('解释器已停用'))
}

function downloadCodecScript(codec) {
  const content = String(codec?.scriptContent || '')
  const ext = codec?.codecType === 'JSONPATH' ? 'json' : (codec?.codecType === 'TAG_RULE' ? 'txt' : 'lua')
  const blob = new Blob([content], { type: 'text/plain;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `${codec?.name || 'codec'}.${ext}`
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  URL.revokeObjectURL(url)
}

function triggerCodecFileUpload() {
  codecFileInputRef.value?.click()
}

function onCodecFileSelected(event) {
  const file = event.target?.files?.[0]
  if (event.target) event.target.value = ''
  if (!file) return
  const lower = file.name.toLowerCase()
  if (lower.endsWith('.so') || lower.endsWith('.dll')) {
    ElMessage.error(tp('安全红线：永久禁止上传 .so / .dll 原生动态库'))
    return
  }
  const reader = new FileReader()
  reader.onload = () => {
    if (typeof reader.result === 'string') {
      codecDialog.form.scriptContent = reader.result
    }
  }
  reader.readAsText(file)
}

async function submitCodec() {
  await saveIotCodec(productId.value, {
    ...codecDialog.form,
    id: codecDialog.form.id || undefined
  })
  ElMessage.success(tp('编解码规则已保存'))
  codecDialog.visible = false
  const res = await listIotCodecs(productId.value)
  codecs.value = res?.data || []
}

async function removeCodec(id) {
  await deleteIotCodec(productId.value, id)
  codecs.value = codecs.value.filter(item => item.id !== id)
}

function onSelectProtocolItem(key) {
  selectedProtocol.value = key
  if (key === 'mb_tcp' || key === 'mb_rtu') {
    gatewayProtocolFilter.value = 'MODBUS'
  } else if (key === 'coap') {
    gatewayProtocolFilter.value = 'COAP'
  } else if (key === 'tcp' || key === 'tcp_json') {
    gatewayProtocolFilter.value = 'TCP'
  } else {
    gatewayProtocolFilter.value = 'ALL'
  }
}

function loadCodecIntoDryRun(codec) {
  dryRun.codecId = codec.id
  if (codec.codecType === 'JSONPATH') {
    dryRun.payloadFormat = 'JSON'
  } else if (codec.codecType === 'TAG_RULE') {
    dryRun.payloadFormat = String(codec.scriptContent || '').includes('[HE:') ? 'HEX' : 'ASCII'
  } else {
    dryRun.payloadFormat = 'HEX'
  }
  fillDryRunSample()
}

function onDryRunCodecChange() {
  dryRun.result = null
}

function fillDryRunSample() {
  const selectedCodec = dryRun.codecId === '__TAG_BUILDER__'
    ? { codecType: 'TAG_RULE', scriptContent: compiledProtoTagString.value || '[HE:55 00] [DE[2]|AB] [DE[2]|AB] [CRC16]' }
    : codecs.value.find(c => c.id === dryRun.codecId)
  if (selectedCodec?.codecType === 'JSONPATH' || dryRun.payloadFormat === 'JSON') {
    dryRun.payloadFormat = 'JSON'
    dryRun.payload = JSON.stringify({ payload: { temp: 26.5, hum: 60 } }, null, 2)
    return
  }
  if (dryRun.payloadFormat === 'ASCII') {
    dryRun.payload = '#AA,26.5,60\r\n'
    return
  }
  dryRun.payloadFormat = 'HEX'
  dryRun.payload = '55 00 01 09 02 58 DD 7A'
}

async function executeCodecDryRun() {
  let codecType = 'TAG_RULE'
  let scriptContent = compiledProtoTagString.value || '[HE:55 00] [DE[2]|AB] [DE[2]|AB] [CRC16]'
  if (dryRun.codecId !== '__TAG_BUILDER__') {
    const picked = codecs.value.find(c => c.id === dryRun.codecId)
    if (!picked) {
      ElMessage.warning(tp('请先选择要试跑的解释器'))
      return
    }
    codecType = picked.codecType
    scriptContent = picked.scriptContent
  }
  dryRun.running = true
  try {
    const res = await dryRunIotCodec(productId.value, {
      codecType,
      scriptContent,
      payloadFormat: dryRun.payloadFormat,
      payload: dryRun.payload,
      mappingJson: dryRun.mappingJson || undefined
    })
    dryRun.result = res?.data || null
  } catch (err) {
    dryRun.result = { success: false, error: err?.message || String(err) }
  } finally {
    dryRun.running = false
  }
}

async function refreshGateways() {
  const res = await listIotGateways(productId.value)
  gateways.value = Array.isArray(res?.data) ? res.data : []
}

function onGatewayProtoTypeChange(proto) {
  const isModbus = proto === 'MODBUS_TCP' || proto === 'MODBUS_RTU'
  gatewayDialog.form.transportMode = isModbus ? 'CLIENT_POLL' : 'SERVER'
  if (isModbus && (!gatewayDialog.form.port || gatewayDialog.form.port === 5683)) {
    gatewayDialog.form.port = 502
  } else if (proto === 'COAP' && gatewayDialog.form.port === 502) {
    gatewayDialog.form.port = 5683
  }
}

function applyModbusRegisterPreset() {
  gatewayDialog.form.registerMappingJson = JSON.stringify([
    { identifier: 'temperature', address: 0, functionCode: 3, dataType: 'INT16', scale: 0.1, offset: 0 },
    { identifier: 'humidity', address: 1, functionCode: 3, dataType: 'UINT16', scale: 0.1, offset: 0 }
  ], null, 2)
}

function openGatewayDialog(row = null) {
  if (row) {
    Object.assign(gatewayDialog.form, {
      id: row.id,
      name: row.name,
      protocolType: row.protocolType || 'TCP',
      transportMode: row.transportMode || 'SERVER',
      host: row.host || '127.0.0.1',
      port: Number(row.port ?? 0),
      deviceId: row.deviceId || '',
      codecId: row.codecId || '',
      slaveId: Number(row.slaveId ?? 1),
      pollIntervalSeconds: Number(row.pollIntervalSeconds ?? 30),
      frameDelimiter: row.frameDelimiter ?? '\\r\\n',
      registerMappingJson: row.registerMappingJson || ''
    })
  } else {
    const defaultProto = selectedProtocol.value === 'mb_tcp'
      ? 'MODBUS_TCP'
      : (selectedProtocol.value === 'mb_rtu' ? 'MODBUS_RTU' : (selectedProtocol.value === 'coap' ? 'COAP' : (selectedProtocol.value === 'tcp_json' ? 'TCP_JSON' : 'TCP')))
    const isModbus = defaultProto.startsWith('MODBUS')
    Object.assign(gatewayDialog.form, {
      id: '',
      name: '',
      protocolType: defaultProto,
      transportMode: isModbus ? 'CLIENT_POLL' : 'SERVER',
      host: '127.0.0.1',
      port: isModbus ? 502 : 0,
      deviceId: productDevices.value[0]?.deviceId || '',
      codecId: codecs.value[0]?.id || '',
      slaveId: 1,
      pollIntervalSeconds: 30,
      frameDelimiter: defaultProto === 'TCP' ? '\\r\\n' : '',
      registerMappingJson: '[{"identifier":"temperature","address":0,"functionCode":3,"dataType":"INT16","scale":0.1},{"identifier":"humidity","address":1,"functionCode":3,"dataType":"UINT16","scale":0.1}]'
    })
  }
  gatewayDialog.visible = true
}

async function submitGateway() {
  if (!String(gatewayDialog.form.name || '').trim()) {
    ElMessage.warning(tp('请输入通道名称'))
    return
  }
  gatewayDialog.saving = true
  try {
    await saveIotGateway({
      ...gatewayDialog.form,
      id: gatewayDialog.form.id || undefined,
      productId: productId.value
    })
    ElMessage.success(tp('接入网关已保存'))
    gatewayDialog.visible = false
    await refreshGateways()
  } finally {
    gatewayDialog.saving = false
  }
}

async function handleStartGateway(row) {
  gatewayBusyId.value = row.id
  try {
    await startIotGateway(row.id)
    ElMessage.success(tp('网关监听已启动'))
    await refreshGateways()
  } finally {
    gatewayBusyId.value = ''
  }
}

async function handleStopGateway(row) {
  gatewayBusyId.value = row.id
  try {
    await stopIotGateway(row.id)
    ElMessage.success(tp('网关已停止'))
    await refreshGateways()
  } finally {
    gatewayBusyId.value = ''
  }
}

async function handlePollGatewayNow(row) {
  gatewayBusyId.value = row.id
  try {
    const res = await pollIotGatewayNow(row.id)
    ElMessage.success(`${tp('Modbus 轮询完成')}：${JSON.stringify(res?.data?.decodedProperties || res?.data || {})}`)
    await refreshGateways()
  } finally {
    gatewayBusyId.value = ''
  }
}

async function handleDeleteGateway(id) {
  await deleteIotGateway(id)
  gateways.value = gateways.value.filter(g => g.id !== id)
  ElMessage.success(tp('接入网关已删除'))
}

function openSimulateGatewayDialog(row) {
  gatewaySimDialog.gateway = row
  gatewaySimDialog.deviceId = row.deviceId || productDevices.value[0]?.deviceId || ''
  gatewaySimDialog.payloadFormat = String(row.protocolType || '').startsWith('MODBUS') ? 'MODBUS_HEX' : (row.protocolType === 'TCP_JSON' || row.protocolType === 'COAP' ? 'JSON' : 'HEX')
  gatewaySimDialog.result = null
  fillGatewaySimSample()
  gatewaySimDialog.visible = true
}

function fillGatewaySimSample() {
  if (gatewaySimDialog.payloadFormat === 'MODBUS_HEX') {
    gatewaySimDialog.payload = '01 03 04 01 09 02 58'
  } else if (gatewaySimDialog.payloadFormat === 'JSON') {
    gatewaySimDialog.payload = JSON.stringify({ temperature: 26.5, humidity: 60 }, null, 2)
  } else if (gatewaySimDialog.payloadFormat === 'ASCII') {
    gatewaySimDialog.payload = '#AA,26.5,60\r\n'
  } else {
    gatewaySimDialog.payload = '55 00 01 09 02 58 DD 7A'
  }
}

async function submitGatewaySimulate() {
  if (!gatewaySimDialog.gateway?.id) return
  gatewaySimDialog.running = true
  try {
    const res = await simulateIotGateway(gatewaySimDialog.gateway.id, {
      deviceId: gatewaySimDialog.deviceId || undefined,
      payloadFormat: gatewaySimDialog.payloadFormat,
      payload: gatewaySimDialog.payload
    })
    gatewaySimDialog.result = res?.data || null
    ElMessage.success(tp('网关帧模拟上报完成'))
    await refreshGateways()
  } catch (err) {
    gatewaySimDialog.result = { error: err?.message || String(err) }
  } finally {
    gatewaySimDialog.running = false
  }
}

function clearFeedTimer() {
  if (feedTimerId) {
    clearInterval(feedTimerId)
    feedTimerId = null
  }
}

function applyFeedInterval(secs) {
  clearFeedTimer()
  feedFreqPopoverVisible.value = false
  if (secs > 0) {
    feedTimerId = setInterval(() => {
      void runFeedSimulation()
    }, secs * 1000)
    ElMessage.success(`${tp('已开启定时模拟上报：每')} ${secs}s`)
  } else {
    ElMessage.info(tp('已关闭定时模拟上报'))
  }
}

async function runFeedSimulation() {
  try {
    const data = JSON.parse(feedForm.jsonText)
    const res = await simulateIotFeed(productId.value, {
      deviceId: feedForm.deviceId || undefined,
      dryRun: !feedForm.deviceId,
      data
    })
    feedResult.value = res?.data
    ElMessage.success(tp('模拟上报成功'))
  } catch (err) {
    feedResult.value = { error: err?.message || String(err) }
  }
}

async function loadDoc() {
  const res = await getIotIntegrationDoc(productId.value)
  integrationDoc.value = res?.data || null
}

async function submitRestream() {
  await createIotRestream(productId.value, { name: restreamDialog.name, targetRtmpUrl: restreamDialog.url, sourceStreamUrl: restreamDialog.sourceStreamUrl || undefined })
  ElMessage.success(tp('转推任务已添加'))
  restreamDialog.visible = false
  Object.assign(restreamDialog, { name: '', url: '', sourceStreamUrl: '' })
  const res = await getIotVideoIntegration(productId.value)
  videoIntegration.value = res?.data || null
}


watch(activeTab, tab => {
  if (tab === 'tsl') {
    void triggerAutoAiTslIfNeeded(false)
  }
})

watch(productId, () => {
  aiTslFeedback.value = null
  aiTslError.value = ''
  aiTslUndoSnapshot.value = null
})

onMounted(() => {
  const qTab = String(route.query?.tab || '')
  if (['info', 'tsl', 'shadow', 'control', 'biz'].includes(qTab)) {
    activeTab.value = qTab
  }
  const autoFromCreate = route.query?.autoAiTsl === '1'
  if (autoFromCreate) {
    const nextQuery = { ...route.query }
    delete nextQuery.autoAiTsl
    router.replace({ path: route.path, query: nextQuery })
  }
  void loadAll().then(() => {
    if (autoFromCreate) {
      activeTab.value = 'tsl'
      void triggerAutoAiTslIfNeeded(true)
    } else if (activeTab.value === 'tsl') {
      void triggerAutoAiTslIfNeeded(false)
    }
  })
})

onBeforeUnmount(() => {
  clearFeedTimer()
})
</script>

<style scoped>
.dme-topbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
  flex-wrap: wrap;
  gap: 10px;
}

.crumb-link {
  font-size: 14px;
  font-weight: 600;
  color: #475569;
  padding: 0;
}

.crumb-sep {
  color: #94a3b8;
}

.crumb-model-name {
  color: #64748b;
  font-weight: 400;
}

.tab-panel {
  padding-top: 4px;
}

.info-form {
  max-width: 1080px;
}

.field-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.meta-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.icon-upload-row {
  display: flex;
  align-items: center;
  gap: 14px;
}

.hint-caption {
  font-size: 12px;
  color: #94a3b8;
  line-height: 1.4;
}

.info-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 24px;
  padding-top: 16px;
  border-top: 1px solid #f1f5f9;
}

.trait-bar {
  background: #f8fafc;
  border: 1px solid #eef2f7;
  border-radius: 8px;
  padding: 10px 14px;
  margin-bottom: 16px;
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.trait-label {
  font-weight: 600;
  font-size: 13px;
  color: #334155;
}

.views-subtitle {
  font-size: 12px;
  color: #64748b;
  margin-bottom: 6px;
}

.view-card-top {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 8px;
}

.view-card-title {
  font-size: 14px;
  font-weight: 600;
  margin-bottom: 4px;
}

.view-card-sub {
  font-size: 12px;
  opacity: 0.85;
}

.view-card-sub.muted {
  color: #64748b;
}

.view-card-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  font-size: 12px;
  opacity: 0.85;
  min-width: 0;
}

.view-card-foot > span:first-child {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.view-card-foot > span:last-child {
  flex-shrink: 0;
  white-space: nowrap;
}

.view-card-foot.muted {
  color: #94a3b8;
}

.notice-banner {
  background: #f0f6ff;
  border: 1px solid #dbeafe;
  color: #1e40af;
  padding: 10px 14px;
  border-radius: 8px;
  font-size: 13px;
  margin-bottom: 16px;
}

.shadow-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

@media (max-width: 1100px) {
  .shadow-grid {
    grid-template-columns: 1fr;
  }
}

.preview-cards {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

@media (max-width: 1100px) {
  .preview-cards {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

.preview-card {
  border: 1px solid #eef1f7;
  border-radius: 8px;
  padding: 14px;
  background: #fafbfd;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.pc-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}

.pc-sub {
  font-size: 12px;
  color: #64748b;
}

.biz-split {
  display: grid;
  grid-template-columns: 185px 1fr;
  gap: 16px;
  align-items: start;
}

@media (max-width: 960px) {
  .biz-split {
    grid-template-columns: 1fr;
  }
}

.biz-content {
  min-width: 0;
}

.codec-add-tile {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 14px 16px;
  border: 1px dashed #cbd5e1;
  border-radius: 8px;
  color: #475569;
  font-size: 13px;
  cursor: pointer;
  margin-bottom: 12px;
  background: #fbfcfe;
}

.codec-add-tile:hover {
  border-color: #2468f2;
  color: #2468f2;
}

.codec-main {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.codec-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

.codec-active-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: #059669;
  font-size: 13px;
  font-weight: 500;
}

.tag-preview-box {
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 6px;
  padding: 12px 14px;
  margin-bottom: 14px;
  font-size: 13px;
}

.tag-preview-label {
  color: #64748b;
  margin-right: 8px;
}

.tag-palette {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.tag-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.tag-row-title {
  width: 90px;
  font-size: 13px;
  color: #64748b;
}

.schedule-box {
  width: 100%;
  background: #f8fafc;
  border: 1px solid #eef2f7;
  border-radius: 8px;
  padding: 12px 14px;
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}

.codec-dropzone {
  width: 100%;
  border: 1px dashed #cbd5e1;
  border-radius: 8px;
  padding: 20px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  color: #64748b;
  font-size: 12px;
  background: #fbfcfe;
}

.codec-dropzone:hover {
  border-color: #2468f2;
  background: #f5f9ff;
}

.icon-picker-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.icon-preset-item {
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  background: #ffffff;
  padding: 14px 8px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: #334155;
  cursor: pointer;
}

.icon-preset-item:hover,
.icon-preset-item.is-selected {
  border-color: #2468f2;
  background: #eef4ff;
  color: #2468f2;
}

.pro-phrase-bar {
  margin-top: 8px;
  width: 100%;
}

.pro-phrase-bar :deep(.add_common_btn) {
  margin-top: 4px;
  background: #eef4ff;
  border-color: #dbeafe;
  color: #2468f2;
  font-weight: 500;
}

.pro-phrase-bar :deep(.add_common_btn.disabled) {
  background: #eef4ff;
  border-color: #dbeafe;
  color: #6096f6;
  opacity: 0.78;
}

.pro-phrase-bar :deep(.common_content) {
  background: #eef4ff;
  color: #2468f2;
  padding: 2px 10px;
}

.rich-sep {
  display: inline-block;
  width: 1px;
  height: 14px;
  background: #cbd5e1;
  margin: 0 4px;
}

.proto-token-editor {
  min-height: 74px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  padding: 12px 14px;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.proto-token-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 5px 8px;
  border-radius: 6px;
  background: #ffffff;
  border: 1px solid #cbd5e1;
  font-family: Consolas, monospace;
  font-size: 12px;
}

.proto-token-chip.is-head {
  background: #ecfdf5;
  border-color: #10b981;
  color: #047857;
}

.proto-token-chip.is-tail {
  background: #fffbeb;
  border-color: #f59e0b;
  color: #b45309;
}

.tok-bracket {
  font-weight: 600;
}

.tok-inline-input {
  width: 58px;
  border: 1px solid #cbd5e1;
  border-radius: 4px;
  padding: 2px 5px;
  font-size: 12px;
  background: #ffffff;
  color: #1e293b;
}

.tok-op-btn {
  border: none;
  background: transparent;
  padding: 2px;
  cursor: pointer;
  color: #64748b;
  display: inline-flex;
  align-items: center;
}

.tok-op-btn:disabled {
  opacity: 0.35;
  cursor: not-allowed;
}

.tok-op-btn.is-danger {
  color: #ef4444;
}

.proto-action-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}

.tag-palette-inline {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.spec-doc-wrap {
  max-height: 520px;
  overflow: auto;
  padding-right: 4px;
}

.spec-sec-title {
  font-size: 14px;
  font-weight: 600;
  color: #1e293b;
  margin-bottom: 6px;
}

.spec-desc {
  font-size: 13px;
  color: #475569;
  margin: 0 0 12px;
}

.spec-example-box {
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 6px;
  padding: 10px 12px;
  font-size: 12px;
  line-height: 1.6;
  color: #334155;
}

.schedule-box-vertical {
  width: 100%;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.schedule-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.sched-lbl {
  width: 82px;
  font-size: 12px;
  color: #475569;
}

.file-trend-card {
  background: #ffffff;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  padding: 14px 16px;
}

.file-trend-svg {
  width: 100%;
  height: 160px;
  display: block;
}

.file-trend-labels {
  display: flex;
  justify-content: space-between;
  font-size: 11px;
  color: #94a3b8;
  margin-top: 6px;
}

.pro-form-grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 16px;
}

@media (max-width: 820px) {
  .pro-form-grid-2 {
    grid-template-columns: 1fr;
  }
}

.field-mapping-box {
  width: 100%;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 6px;
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.field-mapping-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}

.field-mapping-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.mapping-arrow {
  color: #64748b;
  font-weight: 600;
}

.ddl-preview-box {
  width: 100%;
  background: #0f172a;
  color: #e2e8f0;
  border-radius: 6px;
  padding: 10px 12px;
}

.ddl-preview-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 6px;
}

.ddl-preview-header .hint-caption {
  color: #94a3b8;
}

.ddl-code {
  margin: 0;
  font-family: Consolas, 'Courier New', monospace;
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-all;
  max-height: 210px;
  overflow: auto;
  background: #0f172a;
  color: #e2e8f0;
  padding: 8px 10px;
  border-radius: 6px;
}

.route-test-banner {
  margin-top: 8px;
}

.dryrun-panel {
  margin-top: 16px;
  padding: 16px 18px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
}

.dryrun-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.dryrun-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

@media (max-width: 980px) {
  .dryrun-grid {
    grid-template-columns: 1fr;
  }
}

.dryrun-col {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.dryrun-sub-label {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  font-weight: 600;
  color: #475569;
}

.dryrun-run-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 2px;
}

.dryrun-kv-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.dryrun-output-box {
  min-height: 112px;
  max-height: 200px;
  overflow: auto;
  margin: 0;
}

.dryrun-mapping-wrap {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.pro-pill-item.is-active-filter {
  background: #2468f2;
  color: #ffffff;
  border-radius: 16px;
  padding: 4px 12px;
}

.gateway-panel {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.m2m-ref-panel {
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px dashed #cbd5e1;
}

.m2m-ref-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.nb-key-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.nb-key-row code,
.nb-secret-row code {
  background: #f1f5f9;
  padding: 2px 7px;
  border-radius: 5px;
  font-family: Consolas, monospace;
  font-size: 12px;
  color: #0f172a;
}

.nb-secret-box {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px;
  border-radius: 8px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
}

.nb-secret-row {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
}

.nb-secret-row span {
  width: 78px;
  font-weight: 600;
  color: #475569;
}

.pro-device-chip.is-sub-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  background: #f8fbff;
  border-color: #d5e4ff;
  color: #334155;
}

.pro-device-chip.is-sub-chip:hover {
  background: #edf4ff;
  border-color: #93b8ff;
  color: #1d4ed8;
}

.pro-device-chip.is-sub-chip.is-active,
.pro-device-chip.is-sub-chip.is-active:hover {
  background: #2468f2;
  border-color: #2468f2;
  color: #ffffff;
  font-weight: 500;
  box-shadow: 0 2px 8px rgba(36, 104, 242, 0.24);
}

.pro-device-chip.is-sub-chip .sub-chip-prefix {
  color: #2468f2;
  font-weight: 500;
}

.pro-device-chip.is-sub-chip.is-active .sub-chip-prefix,
.pro-device-chip.is-sub-chip.is-active:hover .sub-chip-prefix {
  color: #ffffff;
}

.pro-device-chip.is-add-sub {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  border-style: dashed;
  border-color: #2468f2;
  background: #f5f9ff;
  color: #2468f2;
  font-weight: 500;
}

.pro-device-chip.is-add-sub:hover {
  background: #e8f0fe;
  border-color: #1d54c8;
  color: #1d54c8;
}

.biz-scope-bar {
  background: linear-gradient(180deg, #fafcff 0%, #f5f8fd 100%);
  border: 1px solid #e4ebf6;
  border-radius: 10px;
  padding: 12px 16px;
  margin-bottom: 14px;
}

.biz-scope-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.biz-scope-main,
.biz-scope-subs {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.biz-scope-pill {
  height: 32px;
  padding: 0 13px;
  border-radius: 7px;
  border: 1px solid #dbe4f2;
  background: #ffffff;
  color: #334155;
  font-size: 13px;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  transition: all 0.16s ease;
}

.biz-scope-pill:hover {
  border-color: #2468f2;
  color: #2468f2;
}

.biz-scope-pill.is-active,
.biz-scope-pill.is-active:hover {
  background: #2468f2;
  border-color: #2468f2;
  color: #ffffff;
  box-shadow: 0 3px 10px rgba(36, 104, 242, 0.22);
}

.biz-count-badge {
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  background: #eef3fb;
  color: #2468f2;
}

.biz-scope-pill.is-active .biz-count-badge {
  background: rgba(255, 255, 255, 0.22);
  color: #ffffff;
}

.biz-scope-divider {
  width: 1px;
  height: 18px;
  background: #dce4f0;
}

.biz-main-select {
  width: 280px;
  max-width: 100%;
}

.biz-opt-row {
  display: flex;
  align-items: center;
  gap: 7px;
  width: 100%;
  min-width: 0;
}

.biz-status-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex-shrink: 0;
}

.biz-status-dot.is-online {
  background: #10b981;
}

.biz-status-dot.is-offline {
  background: #94a3b8;
}

.biz-opt-name {
  font-size: 13px;
  color: #1e293b;
  font-weight: 500;
  white-space: nowrap;
}

.biz-opt-id {
  font-size: 12px;
  color: #94a3b8;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  min-width: 0;
}

.biz-opt-sub {
  font-size: 11px;
  padding: 1px 6px;
  border-radius: 999px;
  background: #eef3fb;
  color: #2468f2;
  flex-shrink: 0;
}

.biz-subs-label {
  font-size: 12px;
  color: #64748b;
  font-weight: 500;
}

.biz-empty-sub {
  font-size: 12px;
  color: #94a3b8;
  padding: 0 4px;
}

.pro-device-chip.is-sub-overflow {
  background: #f1f5f9;
  border-color: #cbd5e1;
  color: #475569;
  padding: 0 10px;
  font-weight: 500;
}

.pro-device-chip.is-sub-overflow:hover {
  background: #e2e8f0;
  border-color: #94a3b8;
  color: #1e293b;
}

.biz-scope-caption {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
  padding-top: 9px;
  border-top: 1px dashed #e2e8f0;
  font-size: 12px;
  color: #475569;
  line-height: 1.45;
}

.biz-caption-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex-shrink: 0;
}

.biz-caption-dot.is-blueprint {
  background: #2468f2;
}

.biz-caption-dot.is-device {
  background: #10b981;
}

.biz-caption-dot.is-sub {
  background: #8b5cf6;
}

.pro-btn-ai-magic {
  height: 32px;
  padding: 0 13px;
  border-radius: 7px;
  border: 1px solid #c7d7fe;
  background: linear-gradient(135deg, #eef4ff 0%, #f3efff 100%);
  color: #2468f2;
  font-size: 13px;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  transition: all 0.16s ease;
}

.pro-btn-ai-magic:hover:not(:disabled) {
  border-color: #2468f2;
  background: linear-gradient(135deg, #e2ecff 0%, #ebe5ff 100%);
  box-shadow: 0 2px 8px rgba(36, 104, 242, 0.16);
}

.pro-btn-ai-magic:disabled {
  opacity: 0.65;
  cursor: not-allowed;
}

.ai-tsl-pop-body {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.ai-tsl-pop-head {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 14px;
  font-weight: 600;
  color: #1e293b;
}

.ai-tsl-pop-desc {
  margin: 0;
  font-size: 12px;
  color: #64748b;
  line-height: 1.5;
}

.ai-tsl-pop-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.ai-tsl-pop-field > label {
  font-size: 12px;
  font-weight: 500;
  color: #334155;
}

.ai-tsl-pop-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 2px;
}

.ai-tsl-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 14px;
  border-radius: 9px;
  margin-bottom: 12px;
  font-size: 12px;
  line-height: 1.5;
}

.ai-tsl-banner.is-loading-state {
  background: linear-gradient(90deg, #eff5ff 0%, #f5f3ff 50%, #eff5ff 100%);
  border: 1px solid #d5e3fe;
  color: #2468f2;
}

.ai-tsl-banner.is-success-state {
  background: #f5f9ff;
  border: 1px solid #d7e4fd;
  color: #1e293b;
}

.ai-tsl-banner.is-error-state {
  background: #fffbeb;
  border: 1px solid #fde68a;
  color: #92400e;
}

.ai-tsl-banner-main {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
  flex: 1;
}

.ai-banner-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex-shrink: 0;
}

.ai-banner-dot.is-ok {
  background: #10b981;
}

.ai-banner-dot.is-warn {
  background: #f59e0b;
}

.ai-tsl-banner-copy {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.ai-tsl-banner-title {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.ai-count-chip {
  padding: 1px 7px;
  border-radius: 999px;
  background: #e6efff;
  color: #2468f2;
  font-size: 11px;
  font-weight: 600;
}

.ai-summary-inline {
  color: #475569;
}

.ai-tsl-banner-sub {
  font-size: 12px;
  color: #64748b;
}

.ai-tsl-banner-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.ai-banner-close {
  border: none;
  background: transparent;
  color: #94a3b8;
  font-size: 16px;
  line-height: 1;
  cursor: pointer;
  padding: 2px 4px;
}

.ai-banner-close:hover {
  color: #475569;
}
</style>
