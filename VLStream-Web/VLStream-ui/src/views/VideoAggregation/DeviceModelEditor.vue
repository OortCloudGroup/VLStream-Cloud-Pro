<template>
  <div v-loading="loading" class="pro-page dme-page">
    <div class="pro-surface">
      <!-- Top Breadcrumb + Version + Publish Bar -->
      <div class="dme-topbar">
        <div class="pro-section-title">
          <el-button link class="crumb-link" @click="router.push('/device-models')">
            {{ $tp('设备模型') }}
          </el-button>
          <span class="crumb-sep">/</span>
          <span>{{ $tp('编辑模型') }}</span>
          <span v-if="mainProduct.name" class="crumb-model-name">· {{ mainProduct.name }}</span>
          <span
            v-if="loadedProductId === productId && !isEditingSubModel"
            class="pro-status-pill"
            :class="modelStatusBadge.tone"
          >
            {{ modelStatusBadge.text }}
          </span>
        </div>
        <div class="pro-toolbar-right">
          <el-button
            class="pro-btn-soft"
            :loading="savingDraft"
            :disabled="savingDraft || publishing || savingInfo || !canSaveWorkingModel"
            @click="saveAllDraft"
          >
            {{ $tp('保存草稿') }}
          </el-button>
          <el-button
            class="pro-btn-primary"
            :loading="publishing"
            :disabled="savingDraft || publishing || savingInfo || !canSaveWorkingModel"
            @click="handlePublish"
          >
            {{ $tp('发布版本') }}
          </el-button>
        </div>
      </div>

      <el-alert
        v-if="loadError"
        type="error"
        show-icon
        :closable="false"
        class="dme-load-alert"
      >
        <template #title>
          <div class="dme-load-alert-row">
            <span>{{ loadError }}</span>
            <el-button type="primary" link size="small" :loading="loading" @click="confirmReloadAll">
              {{ $tp('重新加载') }}
            </el-button>
          </div>
        </template>
      </el-alert>

      <!-- TIER 1: Collapsible Main-Model Details Strip (default collapsed: only 物模型名称) -->
      <div class="dme-detail-card">
        <div class="pro-underline-tabs dme-basic-tabs">
          <button type="button" class="pro-underline-tab is-active">
            {{ $tp('基础信息') }}
          </button>
        </div>
        <div class="dme-detail-bar">
          <div class="dme-detail-name-group">
            <label class="dme-name-label" for="dme-main-model-name">
              <span class="dme-req-star">*</span>{{ $tp('物模型名称') }}
            </label>
            <el-input
              id="dme-main-model-name"
              v-model="mainProduct.name"
              class="dme-name-input"
              maxlength="128"
              :placeholder="$tp('请输入模型名称')"
            />
          </div>
          <div class="dme-detail-actions">
            <el-button
              v-if="isMainDetailsDirty"
              class="pro-btn-soft"
              size="small"
              :loading="savingInfo"
              :disabled="savingInfo || savingDraft || publishing || !canSaveMainInfo"
              @click="saveProductInfo"
            >
              {{ $tp('保存基本信息') }}
            </el-button>
            <button
              type="button"
              class="dme-expand-btn"
              :aria-expanded="detailsExpanded"
              @click="detailsExpanded = !detailsExpanded"
            >
              <span>{{ detailsExpanded ? $tp('收起更多详情') : $tp('展开更多详情') }}</span>
              <el-icon class="dme-expand-icon" :class="{ 'is-open': detailsExpanded }"><ArrowDown /></el-icon>
            </button>
          </div>
        </div>

        <el-collapse-transition>
          <div v-show="detailsExpanded" class="dme-detail-body">
            <el-form label-width="100px" class="info-form">
              <el-form-item :label="$tp('介绍图')">
                <div class="field-block">
                  <div class="pro-upload-grid">
                    <div
                      v-for="(img, idx) in coverImages"
                      :key="`cover-${idx}`"
                      class="pro-upload-tile"
                    >
                      <img :src="resolveMediaSrc(img)" alt="cover" />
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

              <el-form-item :label="$tp('模型规格')">
                <div class="meta-row">
                  <el-input
                    v-model="mainProduct.vendor"
                    :placeholder="$tp('厂商')"
                    style="width: 180px"
                  />
                  <el-select v-model="mainProduct.nodeType" :placeholder="$tp('节点类型')" style="width: 150px" @change="onMainNodeTypeChange">
                    <el-option :label="$tp('联网主设备')" value="DIRECT" />
                    <el-option :label="$tp('网关主设备')" value="GATEWAY" />
                    <el-option v-if="mainProduct.nodeType === 'SUB_DEVICE'" :label="$tp('子设备')" value="SUB_DEVICE" disabled />
                  </el-select>
                  <el-select v-model="mainProduct.protocolType" :placeholder="$tp('接入协议')" style="width: 170px">
                    <el-option
                      v-for="opt in editProtocolOptions"
                      :key="opt.value"
                      :label="$tp(opt.label)"
                      :value="opt.value"
                    />
                  </el-select>
                </div>
              </el-form-item>

              <el-form-item :label="$tp('模型分类')">
                <div class="meta-row">
                  <el-input v-model.trim="mainProduct.category" maxlength="64" :placeholder="$tp('分类')" style="width: 180px" />
                  <el-input v-model.trim="mainProduct.serialParams" maxlength="128" :placeholder="$tp('串口参数参考，如 9600 8N1')" style="width: 330px" />
                </div>
              </el-form-item>

              <el-form-item :label="$tp('设备图标')">
                <div class="field-block">
                  <div class="icon-upload-row">
                    <div class="pro-upload-tile" @click="triggerIconUpload">
                      <img v-if="isImageUrl(mainProduct.iconUrl)" :src="resolveMediaSrc(mainProduct.iconUrl)" alt="icon" />
                      <el-icon v-else-if="mainProduct.iconUrl" :size="28" color="#2468f2">
                        <component :is="resolveIconComp(mainProduct.iconUrl)" />
                      </el-icon>
                      <el-icon v-else :size="22" color="#94a3b8"><Plus /></el-icon>
                      <button
                        v-if="mainProduct.iconUrl"
                        type="button"
                        class="pro-upload-remove"
                        :title="$tp('删除')"
                        @click.stop="mainProduct.iconUrl = ''"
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
                      :disabled="aiRecommendingIcon"
                      :title="$tp('AI 智能推荐图标')"
                      @click="handleAiPickIcon"
                    >
                      <el-icon v-if="aiRecommendingIcon" class="is-loading"><Loading /></el-icon>
                      <oort-svg-icon v-else width="14" height="14" name="ai" />
                      <span>{{ aiRecommendingIcon ? $tp('推荐中') : 'AI' }}</span>
                    </button>
                    <input
                      ref="iconInputRef"
                      type="file"
                      accept="image/jpeg,image/png,image/webp"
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
                      v-model="mainProduct.description"
                      type="textarea"
                      :autosize="{ minRows: 4, maxRows: 16 }"
                      maxlength="1000"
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
                  <CommonExpressions :content="(mainProduct.description || '').slice(0, 200)" @selectContent="onSelectDetailPhrase" />
                </div>
              </el-form-item>

              <el-form-item :label="$tp('详细介绍')">
                <div class="pro-rich-editor" style="width: 100%; max-width: 960px">
                  <div class="pro-rich-toolbar">
                    <span class="hint-caption" style="margin-right: 8px; font-weight: 500">{{ $tp('简易格式工具栏 (Markdown 风格)') }}</span>
                    <button type="button" class="pro-rich-tool-btn" :disabled="!detailUndoStack.length" :title="$tp('撤销')" @click="undoDetailHtml">↶</button>
                    <button type="button" class="pro-rich-tool-btn" :disabled="!detailRedoStack.length" :title="$tp('重做')" @click="redoDetailHtml">↷</button>
                    <span class="rich-sep" />
                    <button type="button" class="pro-rich-tool-btn" :title="$tp('加粗')" @click="applyDetailFormat('bold')">B</button>
                    <button type="button" class="pro-rich-tool-btn" :title="$tp('斜体')" @click="applyDetailFormat('italic')"><i>I</i></button>
                    <button type="button" class="pro-rich-tool-btn" :title="$tp('下划线')" @click="applyDetailFormat('underline')"><u>U</u></button>
                    <button type="button" class="pro-rich-tool-btn" :title="$tp('删除线')" @click="applyDetailFormat('strike')"><s>S</s></button>
                    <span class="rich-sep" />
                    <button type="button" class="pro-rich-tool-btn" :title="$tp('二级标题')" @click="applyDetailFormat('h2')">H2</button>
                    <button type="button" class="pro-rich-tool-btn" :title="$tp('无序列表')" @click="applyDetailFormat('list')">• List</button>
                    <button type="button" class="pro-rich-tool-btn" :title="$tp('链接')" @click="applyDetailFormat('link')">🔗</button>
                    <button type="button" class="pro-rich-tool-btn" :title="$tp('行内代码')" @click="applyDetailFormat('code')">&lt;/&gt;</button>
                    <button type="button" class="pro-rich-tool-btn" @click="clearDetailHtml">{{ $tp('清空') }}</button>
                    <span class="rich-sep" />
                    <button type="button" class="pro-rich-tool-btn" @click="detailPreviewMode = !detailPreviewMode">
                      {{ detailPreviewMode ? $tp('编辑') : $tp('预览') }}
                    </button>
                  </div>
                  <div v-if="detailPreviewMode" class="pro-rich-preview" style="min-height: 138px; padding: 12px; border-top: 1px solid #e2e8f0; background: #fafcff; line-height: 1.65" v-html="renderedDetailHtml" />
                  <textarea
                    v-else
                    ref="detailHtmlInputRef"
                    v-model="mainProduct.detailHtml"
                    rows="6"
                    class="pro-rich-textarea"
                    style="width: 100%; border: 0; outline: none; padding: 10px 12px; font-family: inherit; font-size: 13px; line-height: 1.6; resize: vertical; box-sizing: border-box"
                    :placeholder="$tp('请输入详细介绍或接入说明（支持 Markdown 语法与选中文本快捷排版）')"
                    @input="onDetailHtmlInput"
                    @blur="commitDetailHistorySnapshot"
                  />
                </div>
              </el-form-item>
            </el-form>

            <div class="dme-detail-footer">
              <el-button class="pro-btn-cancel" size="small" @click="detailsExpanded = false">
                {{ $tp('收起') }}
              </el-button>
              <el-button
                class="pro-btn-confirm"
                size="small"
                :loading="savingInfo"
                :disabled="savingInfo || savingDraft || publishing || !canSaveMainInfo"
                @click="saveProductInfo"
              >
                {{ $tp('保存基本信息') }}
              </el-button>
            </div>
          </div>
        </el-collapse-transition>
      </div>

      <!-- TIER 2: Main / Sub-Device Switcher Bar (switches ALL 4 tabs below) -->
      <div class="biz-model-strip">
        <button
          type="button"
          class="biz-model-chip is-main-chip"
          :class="{ 'is-active': !activeSubProductId }"
          @click="requestSwitchDevice('')"
        >
          {{ $tp('主设备') }}
        </button>
        <button
          v-for="sub in visibleSubModelChips"
          :key="sub.subProductId"
          type="button"
          class="biz-model-chip is-sub-model-chip"
          :class="{ 'is-active': activeSubProductId === sub.subProductId }"
          :title="`${$tp('子设备')}:${resolveSubModelLabel(sub)}`"
          @click="requestSwitchDevice(sub.subProductId)"
        >
          <span class="biz-chip-text">{{ $tp('子设备') }}:{{ resolveSubModelLabel(sub) }}</span>
          <span
            class="biz-chip-detach"
            role="button"
            :title="$tp('移除子设备关联')"
            @click.stop="handleDetachSubModel(sub)"
          >×</span>
        </button>
        <button
          v-if="hasMoreSubModels"
          type="button"
          class="biz-more-btn"
          @click="openSubModelMoreDialog"
        >
          <span>{{ $tp('更多') }}</span>
          <el-icon><ArrowRight /></el-icon>
        </button>
        <button
          type="button"
          class="biz-model-chip is-add-sub-chip"
          @click="openAddSubModelDialog"
        >
          <el-icon><Plus /></el-icon>
          <span>{{ $tp('添加子设备') }}</span>
        </button>
      </div>

      <div v-if="isEditingSubModel" class="dme-sub-banner">
        <div class="dme-sub-banner-main">
          <span class="biz-sub-dot" aria-hidden="true" />
          <span>
            {{ $tp('当前正在编辑子设备') }}
            <strong>「{{ activeSubLabel }}」</strong>
            {{ $tp('的物模型与业务配置') }}
          </span>
          <code v-if="workingProduct.productKey" class="biz-sub-key">{{ workingProduct.productKey }}</code>
          <span
            v-if="loadedWorkingProductId === activeWorkingProductId && !workingLoadError"
            class="pro-status-pill"
            :class="modelStatusBadge.tone"
          >
            {{ modelStatusBadge.text }}
          </span>
        </div>
        <div class="dme-sub-banner-actions">
          <el-button link type="primary" size="small" @click="requestSwitchDevice('')">
            {{ $tp('返回主设备') }}
          </el-button>
        </div>
      </div>

      <el-alert
        v-if="workingLoadError && isEditingSubModel"
        type="error"
        show-icon
        :closable="false"
        class="dme-load-alert"
      >
        <template #title>
          <div class="dme-load-alert-row">
            <span>{{ workingLoadError }}</span>
            <el-button type="primary" link size="small" :loading="workingSwitching" @click="confirmReloadWorkingModel">
              {{ $tp('重新加载') }}
            </el-button>
          </div>
        </template>
      </el-alert>

      <!-- TIER 3: 4 Working Tabs scoped to the selected Main / Sub Device -->
      <div v-loading="workingSwitching && !loading" class="dme-working-shell">
        <div class="pro-underline-tabs">
          <button
            v-for="tab in editorTabs"
            :key="tab.key"
            type="button"
            class="pro-underline-tab"
            :class="{ 'is-active': activeTab === tab.key }"
            @click="handleTabClick(tab.key)"
          >
            {{ $tp(tab.label) }}
          </button>
        </div>

      <!-- TAB 1: 创建主表 (Schema 驱动物模型 TSL + 视图卡片) -->
      <div v-show="activeTab === 'tsl'" class="tab-panel">
        <div class="dme-table-section-head">
          <div class="dme-table-section-title-group">
            <div class="pro-section-title">{{ $tp('主表') }}</div>
            <span class="dme-table-count-pill">
              <template v-if="propKeyword.trim()">
                {{ $tp('匹配') }} {{ filteredProperties.length }} / {{ (tsl.properties || []).length }}
              </template>
              <template v-else>{{ (tsl.properties || []).length }}</template>
            </span>
          </div>
          <button
            v-if="propertiesTableView.canCollapse && !propertiesTableView.forceExpand"
            type="button"
            class="dme-expand-btn"
            :aria-expanded="propertiesTableView.isExpanded"
            @click="propsTableExpanded = !propsTableExpanded"
          >
            <span>{{ propertiesTableView.isExpanded ? $tp('收起') : $tp('展开全部') }}</span>
            <el-icon class="dme-expand-icon" :class="{ 'is-open': propertiesTableView.isExpanded }"><ArrowDown /></el-icon>
          </button>
        </div>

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
                  :disabled="aiGeneratingTsl || loading || workingSwitching || !canSaveWorkingModel"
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
              <button
                type="button"
                class="pro-pill-item"
                :disabled="savingDraft || publishing || savingInfo || !canSaveWorkingModel"
                @click="saveAllDraft"
              >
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
              <span class="pro-pill-divider" />
              <button
                type="button"
                class="pro-pill-item dme-more-traits-btn"
                :class="{ 'is-open': traitsExpanded }"
                :aria-expanded="traitsExpanded"
                @click="traitsExpanded = !traitsExpanded"
              >
                <span>{{ $tp('更多') }}</span>
                <span v-if="selectedTraits.length" class="dme-more-count">{{ selectedTraits.length }}</span>
                <el-icon class="dme-more-arrow" :class="{ 'is-open': traitsExpanded }"><ArrowDown /></el-icon>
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
            <el-button class="pro-icon-btn" :loading="loading" :disabled="loading" :title="$tp('刷新')" @click="confirmReloadAll">
              <el-icon><RefreshRight /></el-icon>
            </el-button>
          </div>
        </div>

        <el-collapse-transition>
          <div v-show="traitsExpanded" class="trait-bar dme-trait-panel">
            <span class="trait-label">{{ $tp('预置能力') }}：</span>
            <el-checkbox-group
              v-model="selectedTraits"
              :disabled="savingDraft || publishing || loading || workingSwitching || !canSaveWorkingModel"
              @change="onTraitsChanged"
            >
              <el-checkbox v-for="t in allTraits" :key="t.traitCode" :value="t.traitCode">
                {{ t.name }}
              </el-checkbox>
            </el-checkbox-group>
          </div>
        </el-collapse-transition>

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
            <el-button
              v-if="aiTslUndoSnapshot"
              link
              type="warning"
              size="small"
              :disabled="savingDraft || publishing || aiGeneratingTsl || !canSaveWorkingModel"
              @click="undoAiGenerateTsl"
            >
              {{ $tp('撤销本次 AI 生成') }}
            </el-button>
            <button type="button" class="ai-banner-close" aria-label="close" @click="aiTslFeedback = null">×</button>
          </div>
        </div>

        <el-alert
          v-if="workingLoadErrors.devices"
          type="warning"
          show-icon
          :closable="false"
          style="margin-bottom: 10px"
        >
          <template #title>
            <div class="dme-load-alert-row">
              <span>{{ $tp('绑定设备列表加载失败') }}：{{ workingLoadErrors.devices }}</span>
              <el-button link type="primary" size="small" @click="retryWorkingBucket('devices')">{{ $tp('重试') }}</el-button>
            </div>
          </template>
        </el-alert>

        <el-table
          :data="propertiesTableView.visibleItems"
          row-key="identifier"
          class="pro-table"
          :class="{ 'has-fold-bar': propertiesTableView.canCollapse && !propertiesTableView.forceExpand }"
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
              <template v-if="numericTypes.has(row.dataType) && (row.specs?.min != null || row.specs?.max != null)">
                {{ row.specs?.min ?? '-' }} ~ {{ row.specs?.max ?? '-' }} {{ row.specs?.unit || '' }}
              </template>
              <template v-else>{{ row.specs?.unit || '-' }}</template>
            </template>
          </el-table-column>
          <el-table-column :label="$tp('操作')" width="140" align="right">
            <template #default="{ row, $index }">
              <div class="pro-row-actions">
                <el-button link type="primary" @click="openPropDialog(row, findPropIndex(row))">
                  <el-icon><EditPen /></el-icon>
                </el-button>
                <el-button link type="danger" @click="removePropertyAt(row, $index)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
        <div v-if="propertiesTableView.canCollapse && !propertiesTableView.forceExpand" class="dme-table-fold-bar">
          <button
            type="button"
            class="dme-table-fold-btn"
            :aria-expanded="propertiesTableView.isExpanded"
            @click="propsTableExpanded = !propsTableExpanded"
          >
            <template v-if="propertiesTableView.isExpanded">
              <span>{{ $tp('收起字段列表') }} · {{ $tp('仅显示前') }} {{ propertiesTableView.limit }} {{ $tp('项') }}</span>
            </template>
            <template v-else>
              <span>{{ $tp('展开剩余') }} {{ propertiesTableView.hiddenCount }} {{ $tp('个字段') }} · {{ $tp('共') }} {{ propertiesTableView.total }}</span>
            </template>
            <el-icon class="dme-expand-icon" :class="{ 'is-open': propertiesTableView.isExpanded }"><ArrowDown /></el-icon>
          </button>
        </div>

        <div class="pro-toolbar" style="margin-top: 22px">
          <div class="dme-table-section-title-group">
            <div class="pro-section-title">{{ $tp('事件定义') }}</div>
            <span class="dme-table-count-pill">{{ (tsl.events || []).length }}</span>
          </div>
          <div class="pro-toolbar-right">
            <button
              v-if="eventsTableView.canCollapse"
              type="button"
              class="dme-expand-btn"
              :aria-expanded="eventsTableView.isExpanded"
              @click="eventsTableExpanded = !eventsTableExpanded"
            >
              <span>{{ eventsTableView.isExpanded ? $tp('收起') : $tp('展开全部') }}</span>
              <el-icon class="dme-expand-icon" :class="{ 'is-open': eventsTableView.isExpanded }"><ArrowDown /></el-icon>
            </button>
            <el-button class="pro-btn-soft" size="small" @click="openEventDialog()">
              <el-icon><Plus /></el-icon>
              <span>{{ $tp('新增事件') }}</span>
            </el-button>
          </div>
        </div>

        <el-table
          :data="eventsTableView.visibleItems"
          row-key="identifier"
          class="pro-table"
          :class="{ 'has-fold-bar': eventsTableView.canCollapse }"
        >
          <el-table-column type="index" :label="$tp('序号')" width="68" />
          <el-table-column prop="identifier" :label="$tp('标识符')" min-width="150" show-overflow-tooltip />
          <el-table-column prop="name" :label="$tp('事件名称')" min-width="160" show-overflow-tooltip />
          <el-table-column prop="level" :label="$tp('事件级别')" width="120">
            <template #default="{ row }">
              <span class="pro-status-pill" :class="row.level === 'error' ? 'is-red' : (row.level === 'alert' ? 'is-amber' : 'is-blue')">
                {{ row.level }}
              </span>
            </template>
          </el-table-column>
          <el-table-column :label="$tp('输出参数')" min-width="180" show-overflow-tooltip>
            <template #default="{ row }">
              {{ row.outputParams?.length ? row.outputParams.map(p => p?.name || p?.identifier || '-').join(', ') : $tp('无参数') }}
            </template>
          </el-table-column>
          <el-table-column :label="$tp('操作')" width="120" align="right">
            <template #default="{ row, $index }">
              <div class="pro-row-actions">
                <el-button link type="primary" :title="$tp('编辑')" @click="openEventDialog(row, $index)">
                  <el-icon><EditPen /></el-icon>
                </el-button>
                <el-button link type="danger" :title="$tp('删除')" @click="removeEventAt($index)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
        <div v-if="eventsTableView.canCollapse" class="dme-table-fold-bar">
          <button
            type="button"
            class="dme-table-fold-btn"
            :aria-expanded="eventsTableView.isExpanded"
            @click="eventsTableExpanded = !eventsTableExpanded"
          >
            <template v-if="eventsTableView.isExpanded">
              <span>{{ $tp('收起事件列表') }} · {{ $tp('仅显示前') }} {{ eventsTableView.limit }} {{ $tp('项') }}</span>
            </template>
            <template v-else>
              <span>{{ $tp('展开剩余') }} {{ eventsTableView.hiddenCount }} {{ $tp('个事件') }} · {{ $tp('共') }} {{ eventsTableView.total }}</span>
            </template>
            <el-icon class="dme-expand-icon" :class="{ 'is-open': eventsTableView.isExpanded }"><ArrowDown /></el-icon>
          </button>
        </div>

        <!-- MasterGo 界面 Section (Schema-Driven Views) -->
        <div class="views-section-head">
          <div class="pro-section-title">{{ $tp('界面') }}</div>
          <span class="views-scope-hint">
            {{ $tp('点击「设备详情总览」选择要显示的字段。分组仅用于整理卡片。') }}
          </span>
        </div>
        <div class="views-subtitle">{{ $tp('编辑器默认分组') }}</div>
        <div v-if="defaultSchemaViews.length" class="pro-view-cards">
          <div
            v-for="card in defaultSchemaViews"
            :key="card.key"
            class="pro-view-card is-default"
            @click="handleViewCardClick(card)"
          >
            <div class="view-card-top">
              <div class="view-card-meta">
                <div class="view-card-title">{{ $tp(card.title) }}</div>
                <div class="view-card-sub">{{ formatViewCardSubtitle(card) }}</div>
              </div>
              <div class="view-card-menu" @click.stop>
                <el-dropdown trigger="click" @command="cmd => handleViewCardAction(cmd, card)">
                  <el-button link style="color: #ffffff; padding: 0">•••</el-button>
                  <template #dropdown>
                    <el-dropdown-menu>
                      <el-dropdown-item :command="card.primaryActionCommand">
                        {{ $tp(card.primaryActionLabel) }}
                      </el-dropdown-item>
                      <el-dropdown-item v-if="card.matchedPagePath" command="openMatchedPage">
                        {{ $tp(card.matchedPageLabel) }}
                      </el-dropdown-item>
                      <el-dropdown-item command="json">{{ $tp('查看模型配置') }}</el-dropdown-item>
                      <el-dropdown-item command="export">{{ $tp('导出界面 (JSON)') }}</el-dropdown-item>
                      <el-dropdown-item command="toggleDefault">{{ $tp('移出编辑器默认分组') }}</el-dropdown-item>
                      <el-dropdown-item command="meta">{{ $tp('界面属性') }}</el-dropdown-item>
                    </el-dropdown-menu>
                  </template>
                </el-dropdown>
              </div>
            </div>
            <div class="view-card-foot">
              <span :title="workingProduct.createBy || 'system'">{{ workingProduct.createBy || 'system' }}</span>
              <span>{{ formatShortDate(workingProduct.updateTime || workingProduct.createTime) }}</span>
            </div>
          </div>
        </div>
        <div v-else class="views-empty-hint">
          {{ $tp('暂无编辑器默认分组卡片，可在下方视图菜单点击“加入编辑器默认分组”。') }}
        </div>

        <div class="views-subtitle" style="margin-top: 16px">{{ $tp('其他编辑器视图') }}</div>
        <div v-if="secondarySchemaViews.length" class="pro-view-cards">
          <div
            v-for="card in secondarySchemaViews"
            :key="card.key"
            class="pro-view-card is-secondary"
            @click="handleViewCardClick(card)"
          >
            <div class="view-card-top">
              <div class="view-card-meta">
                <div class="view-card-title">{{ $tp(card.title) }}</div>
                <div class="view-card-sub muted">{{ formatViewCardSubtitle(card) }}</div>
              </div>
              <div class="view-card-menu" @click.stop>
                <el-dropdown trigger="click" @command="cmd => handleViewCardAction(cmd, card)">
                  <el-button link style="color: #64748b; padding: 0">•••</el-button>
                  <template #dropdown>
                    <el-dropdown-menu>
                      <el-dropdown-item :command="card.primaryActionCommand">
                        {{ $tp(card.primaryActionLabel) }}
                      </el-dropdown-item>
                      <el-dropdown-item v-if="card.matchedPagePath" command="openMatchedPage">
                        {{ $tp(card.matchedPageLabel) }}
                      </el-dropdown-item>
                      <el-dropdown-item command="json">{{ $tp('查看模型配置') }}</el-dropdown-item>
                      <el-dropdown-item command="export">{{ $tp('导出界面 (JSON)') }}</el-dropdown-item>
                      <el-dropdown-item command="toggleDefault">{{ $tp('加入编辑器默认分组') }}</el-dropdown-item>
                      <el-dropdown-item command="meta">{{ $tp('界面属性') }}</el-dropdown-item>
                    </el-dropdown-menu>
                  </template>
                </el-dropdown>
              </div>
            </div>
            <div class="view-card-foot muted">
              <span :title="workingProduct.productKey">{{ workingProduct.productKey }}</span>
              <span>{{ workingProduct.publishedVersion > 0 ? `${$tp('版本')} v${workingProduct.publishedVersion}` : $tp('草稿') }}</span>
            </div>
          </div>
        </div>
        <div v-else class="views-empty-hint">
          {{ $tp('全部视图已加入编辑器默认分组。') }}
        </div>
      </div>

      <!-- TAB 3: 创建状态表 (数字影子) -->
      <div v-show="activeTab === 'shadow'" class="tab-panel">
        <div class="pro-toolbar" style="margin-bottom: 12px; flex-wrap: wrap; gap: 10px">
          <div class="pro-pill-group">
            <button
              type="button"
              class="pro-pill-item"
              :class="{ 'is-active-filter': shadowViewMode === 'blueprint' }"
              @click="shadowViewMode = 'blueprint'"
            >
              {{ $tp('数据结构蓝图') }}
            </button>
            <span class="pro-pill-divider" />
            <button
              type="button"
              class="pro-pill-item"
              :class="{ 'is-active-filter': shadowViewMode === 'live' }"
              @click="switchShadowMode('live')"
            >
              {{ $tp('真实设备影子') }}
            </button>
          </div>
          <div v-if="shadowViewMode === 'live'" class="pro-toolbar-right">
            <el-select
              v-model="shadowLive.deviceId"
              filterable
              :placeholder="$tp('选择绑定设备查看影子')"
              style="width: 260px"
              @change="loadLiveShadow"
            >
              <el-option v-for="d in workingDevices" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
            </el-select>
            <el-button class="pro-btn-soft" size="small" :loading="shadowLive.loading" :disabled="!shadowLive.deviceId" @click="loadLiveShadow">
              {{ $tp('刷新影子') }}
            </el-button>
          </div>
        </div>
        <template v-if="shadowViewMode === 'blueprint'">
          <div class="notice-banner">
            {{ $tp('状态表根据主表属性自动生成，自动记录设备最新上报值与平台下发期望值，无需手动建表。') }}
          </div>
          <div class="shadow-grid">
            <div>
              <div class="dme-table-section-head">
                <div class="dme-table-section-title-group">
                  <div class="pro-section-title">{{ $tp('状态字段映射') }}</div>
                  <span class="dme-table-count-pill">{{ (tsl.properties || []).length }}</span>
                </div>
                <button
                  v-if="shadowPropertiesTableView.canCollapse"
                  type="button"
                  class="dme-expand-btn"
                  :aria-expanded="shadowPropertiesTableView.isExpanded"
                  @click="shadowPropsExpanded = !shadowPropsExpanded"
                >
                  <span>{{ shadowPropertiesTableView.isExpanded ? $tp('收起') : $tp('展开全部') }}</span>
                  <el-icon class="dme-expand-icon" :class="{ 'is-open': shadowPropertiesTableView.isExpanded }"><ArrowDown /></el-icon>
                </button>
              </div>
              <el-table
                :data="shadowPropertiesTableView.visibleItems"
                row-key="identifier"
                class="pro-table"
                :class="{ 'has-fold-bar': shadowPropertiesTableView.canCollapse }"
              >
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
              <div v-if="shadowPropertiesTableView.canCollapse" class="dme-table-fold-bar">
                <button
                  type="button"
                  class="dme-table-fold-btn"
                  :aria-expanded="shadowPropertiesTableView.isExpanded"
                  @click="shadowPropsExpanded = !shadowPropsExpanded"
                >
                  <template v-if="shadowPropertiesTableView.isExpanded">
                    <span>{{ $tp('收起字段列表') }} · {{ $tp('仅显示前') }} {{ shadowPropertiesTableView.limit }} {{ $tp('项') }}</span>
                  </template>
                  <template v-else>
                    <span>{{ $tp('展开剩余') }} {{ shadowPropertiesTableView.hiddenCount }} {{ $tp('个字段') }} · {{ $tp('共') }} {{ shadowPropertiesTableView.total }}</span>
                  </template>
                  <el-icon class="dme-expand-icon" :class="{ 'is-open': shadowPropertiesTableView.isExpanded }"><ArrowDown /></el-icon>
                </button>
              </div>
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
        </template>
        <template v-else>
          <el-alert v-if="shadowLive.error" type="error" show-icon :closable="false" style="margin-bottom: 12px" :title="shadowLive.error" />
          <div v-if="!workingDevices.length" class="notice-banner">
            {{ $tp('当前模型下暂无绑定设备，请先注册设备后再查看真实设备影子。') }}
          </div>
          <div v-else-if="shadowLive.data" v-loading="shadowLive.loading">
            <div class="dme-shadow-meta-bar">
              <span class="pro-status-pill is-blue">{{ $tp('上报版本') }} v{{ shadowLive.data.reportedVersion ?? 0 }}</span>
              <span class="pro-status-pill is-green">{{ $tp('期望版本') }} v{{ shadowLive.data.desiredVersion ?? 0 }}</span>
              <span class="hint-caption">{{ $tp('最近更新时间') }}：{{ shadowLive.data.updatedAt || '-' }}</span>
            </div>
            <div class="dme-shadow-live-grid">
              <div>
                <div class="hint-caption" style="margin-bottom: 6px">{{ $tp('Reported (设备最新上报)') }}</div>
                <pre class="pro-dark-terminal" style="min-height: 220px">{{ JSON.stringify(shadowLive.data.reported || {}, null, 2) }}</pre>
              </div>
              <div>
                <div class="hint-caption" style="margin-bottom: 6px">{{ $tp('Desired (平台期望值)') }}</div>
                <pre class="pro-dark-terminal" style="min-height: 220px">{{ JSON.stringify(shadowLive.data.desired || {}, null, 2) }}</pre>
              </div>
              <div>
                <div class="hint-caption" style="margin-bottom: 6px">{{ $tp('Delta (待同步差异)') }}</div>
                <pre class="pro-dark-terminal" style="min-height: 220px">{{ JSON.stringify(shadowLive.data.delta || {}, null, 2) }}</pre>
              </div>
            </div>
          </div>
          <el-empty v-else-if="!shadowLive.error" :description="$tp('请选择设备并点击刷新影子')" :image-size="48" />
        </template>
      </div>

      <!-- TAB 4: 控制面板 -->
      <div v-show="activeTab === 'control'" class="tab-panel">
        <div class="pro-toolbar">
          <div class="dme-table-section-title-group">
            <div class="pro-section-title">{{ $tp('控制指令定义') }}</div>
            <span class="dme-table-count-pill">{{ (tsl.services || []).length }}</span>
          </div>
          <div class="pro-toolbar-right">
            <button
              v-if="servicesTableView.canCollapse"
              type="button"
              class="dme-expand-btn"
              :aria-expanded="servicesTableView.isExpanded"
              @click="servicesTableExpanded = !servicesTableExpanded"
            >
              <span>{{ servicesTableView.isExpanded ? $tp('收起') : $tp('展开全部') }}</span>
              <el-icon class="dme-expand-icon" :class="{ 'is-open': servicesTableView.isExpanded }"><ArrowDown /></el-icon>
            </button>
            <el-button class="pro-btn-primary" @click="openServiceDialog()">
              <el-icon><Plus /></el-icon>
              <span>{{ $tp('新增指令') }}</span>
            </el-button>
          </div>
        </div>

        <el-table
          :data="servicesTableView.visibleItems"
          row-key="identifier"
          class="pro-table"
          :class="{ 'has-fold-bar': servicesTableView.canCollapse }"
        >
          <el-table-column prop="identifier" :label="$tp('指令标识')" min-width="150" show-overflow-tooltip />
          <el-table-column prop="name" :label="$tp('指令名称')" min-width="160" show-overflow-tooltip />
          <el-table-column prop="callType" :label="$tp('调用方式')" width="120">
            <template #default="{ row }">
              <span class="pro-status-pill is-blue">{{ $tp(formatCallType(row.callType)) }}</span>
            </template>
          </el-table-column>
          <el-table-column :label="$tp('输入参数')" min-width="160" show-overflow-tooltip>
            <template #default="{ row }">
              {{ row.inputParams?.length ? row.inputParams.map(p => p?.name || p?.identifier || '-').join(', ') : $tp('无参数') }}
            </template>
          </el-table-column>
          <el-table-column :label="$tp('输出参数')" min-width="160" show-overflow-tooltip>
            <template #default="{ row }">
              {{ row.outputParams?.length ? row.outputParams.map(p => p?.name || p?.identifier || '-').join(', ') : $tp('无参数') }}
            </template>
          </el-table-column>
          <el-table-column :label="$tp('操作')" width="120" align="right">
            <template #default="{ row, $index }">
              <div class="pro-row-actions">
                <el-button link type="primary" :title="$tp('编辑')" @click="openServiceDialog(row, $index)">
                  <el-icon><EditPen /></el-icon>
                </el-button>
                <el-button link type="danger" :title="$tp('删除')" @click="removeServiceAt($index)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
        <div v-if="servicesTableView.canCollapse" class="dme-table-fold-bar">
          <button
            type="button"
            class="dme-table-fold-btn"
            :aria-expanded="servicesTableView.isExpanded"
            @click="servicesTableExpanded = !servicesTableExpanded"
          >
            <template v-if="servicesTableView.isExpanded">
              <span>{{ $tp('收起指令列表') }} · {{ $tp('仅显示前') }} {{ servicesTableView.limit }} {{ $tp('项') }}</span>
            </template>
            <template v-else>
              <span>{{ $tp('展开剩余') }} {{ servicesTableView.hiddenCount }} {{ $tp('条指令') }} · {{ $tp('共') }} {{ servicesTableView.total }}</span>
            </template>
            <el-icon class="dme-expand-icon" :class="{ 'is-open': servicesTableView.isExpanded }"><ArrowDown /></el-icon>
          </button>
        </div>

        <div class="pro-toolbar" style="margin: 22px 0 10px">
          <div class="pro-toolbar-left" style="gap: 10px">
            <div class="pro-section-title">{{ $tp('自动生成控制卡片预览') }}</div>
            <span class="pro-status-pill" :class="protocolDownlinkCap.tone">
              {{ $tp(protocolDownlinkCap.label) }}
            </span>
          </div>
        </div>
        <div
          v-if="!protocolDownlinkCap.canInvokeService || !protocolDownlinkCap.canWriteProperty"
          class="notice-banner"
          style="margin-bottom: 12px; border-color: #f59e0b; background: #fffbeb; color: #92400e"
        >
          {{ $tp(protocolDownlinkCap.note) }}
        </div>
        <div class="preview-cards">
          <div v-for="svc in tsl.services" :key="svc.identifier" class="preview-card">
            <div class="pc-head">
              <strong>{{ svc.name }}</strong>
              <span class="pro-status-pill" :class="protocolDownlinkCap.canInvokeService ? 'is-blue' : 'is-gray'">
                {{ protocolDownlinkCap.canInvokeService ? $tp('远程控制') : $tp('当前协议不支持') }}
              </span>
            </div>
            <div class="pc-sub">{{ svc.identifier }}</div>
            <el-tooltip :disabled="protocolDownlinkCap.canInvokeService" :content="$tp(protocolDownlinkCap.note)" placement="top">
              <span style="align-self: flex-end">
                <el-button
                  class="pro-btn-soft"
                  size="small"
                  :disabled="!protocolDownlinkCap.canInvokeService"
                  @click="openControlTargetDialog('service', svc)"
                >
                  {{ $tp('下发指令') }}
                </el-button>
              </span>
            </el-tooltip>
          </div>
          <div
            v-for="rwProp in writableProperties"
            :key="`rw-${rwProp.identifier}`"
            class="preview-card"
          >
            <div class="pc-head">
              <strong>{{ rwProp.name }}</strong>
              <span class="pro-status-pill" :class="protocolDownlinkCap.canWriteProperty ? 'is-green' : 'is-gray'">
                {{ protocolDownlinkCap.canWriteProperty ? $tp('参数设置') : $tp('只读协议') }}
              </span>
            </div>
            <div class="pc-sub">{{ rwProp.identifier }} ({{ $tp(formatDataType(rwProp.dataType)) }})</div>
            <el-tooltip :disabled="protocolDownlinkCap.canWriteProperty" :content="$tp(protocolDownlinkCap.note)" placement="top">
              <span style="align-self: flex-end">
                <el-button
                  class="pro-btn-soft"
                  size="small"
                  :disabled="!protocolDownlinkCap.canWriteProperty"
                  @click="openControlTargetDialog('property', rwProp)"
                >
                  {{ $tp('期望值设置') }}
                </el-button>
              </span>
            </el-tooltip>
          </div>
        </div>
      </div>

      <!-- TAB 4: 业务 (记录/文件/音视频 + From/To/Feed/doc) -->
      <div v-show="activeTab === 'biz'" class="tab-panel">
        <div class="biz-workspace-wrap">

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
                <span style="flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap">{{ $tp(item.label) }}</span>
                <span v-if="isModelSidebarProtocol(item.key)" class="pro-status-pill is-green" style="font-size: 10px; padding: 1px 6px">{{ $tp('当前') }}</span>
              </div>
            </div>
          </div>

          <!-- Right Panel Content -->
          <div v-loading="bizBucketsLoading && !loading && !workingSwitching" class="biz-content">
            <!-- RECORD CHANNEL -->
            <template v-if="bizChannel === 'record'">
              <!-- record -> From -->
              <template v-if="recordStage === 'from'">
                <div class="dme-from-tabs-bar">
                  <div class="pro-underline-tabs">
                    <button
                      type="button"
                      class="pro-underline-tab"
                      :class="{ 'is-active': recordFromSubTab === 'codec' }"
                      @click="recordFromSubTab = 'codec'"
                    >
                      <span>{{ $tp('解释器') }}</span>
                      <span v-if="codecs.length" class="dme-subtab-badge">{{ codecs.length }}</span>
                    </button>
                    <button
                      type="button"
                      class="pro-underline-tab"
                      :class="{ 'is-active': recordFromSubTab === 'tags' }"
                      @click="recordFromSubTab = 'tags'"
                    >
                      <span>{{ $tp('协议标签') }}</span>
                      <span v-if="savedTagRuleCodecs.length" class="dme-subtab-badge">{{ savedTagRuleCodecs.length }}</span>
                    </button>
                  </div>
                  <el-button
                    v-if="selectedProtocolSupportsConnection"
                    class="pro-btn-soft"
                    size="small"
                    @click="protocolConnectDialogVisible = true"
                  >
                    {{ $tp('采集连接配置') }}
                  </el-button>
                </div>

                <!-- 解释器 List -->
                <div v-if="recordFromSubTab === 'codec'">
                  <el-alert v-if="workingLoadErrors.codecs" type="warning" show-icon :closable="false" style="margin-bottom: 10px">
                    <template #title>
                      <div class="dme-load-alert-row">
                        <span>{{ $tp('解释器列表加载失败') }}：{{ workingLoadErrors.codecs }}</span>
                        <el-button link type="primary" size="small" @click="retryWorkingBucket('codecs')">{{ $tp('重试') }}</el-button>
                      </div>
                    </template>
                  </el-alert>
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
                      <div class="codec-title-row">
                        <strong class="codec-name" :title="codec.name">{{ codec.name }}</strong>
                        <span class="pro-status-pill is-blue">{{ $tp(formatCodecType(codec.codecType)) }}</span>
                        <span class="pro-status-pill is-gray">{{ $tp(formatCodecDirection(codec.direction)) }}</span>
                        <span v-if="countCodecLines(codec.scriptContent) > 1" class="codec-line-count">
                          {{ countCodecLines(codec.scriptContent) }} {{ $tp('行') }}
                        </span>
                      </div>
                      <div class="codec-preview-line" :title="summarizeCodecScript(codec.scriptContent, 260)">
                        {{ summarizeCodecScript(codec.scriptContent) }}
                      </div>
                    </div>
                    <div class="codec-actions">
                      <el-button
                        v-if="isTagRuleCodec(codec)"
                        link
                        type="primary"
                        size="small"
                        @click="openSavedTagCodecInBuilder(codec)"
                      >
                        {{ $tp('编辑标签') }}
                      </el-button>
                      <el-button link type="primary" size="small" @click="loadCodecIntoDryRun(codec)">
                        {{ $tp('试跑') }}
                      </el-button>
                      <el-button
                        v-if="canOpenInLuaEditor(codec)"
                        link
                        type="primary"
                        size="small"
                        @click="openCodecInLuaEditor(codec)"
                      >
                        {{ $tp('Lua 可视化') }}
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
                <div v-else>
                  <div class="dme-saved-tag-panel">
                    <div class="dme-saved-tag-head">
                      <div class="dme-table-section-title-group">
                        <div class="pro-section-title">{{ $tp('已保存的协议标签规则') }}</div>
                        <span class="dme-table-count-pill">{{ savedTagRuleCodecs.length }}</span>
                        <span class="hint-caption">{{ $tp('仅展示协议标签类型，手写 Lua / 字段映射请在「解释器」管理') }}</span>
                      </div>
                      <el-button
                        v-if="editingTagCodecId || protoTags.length"
                        class="pro-btn-soft"
                        size="small"
                        @click="startNewProtoTagRule"
                      >
                        <el-icon><Plus /></el-icon>
                        <span>{{ $tp('新建标签规则') }}</span>
                      </el-button>
                    </div>
                    <div v-if="savedTagRuleCodecs.length" class="dme-saved-tag-list">
                      <div
                        v-for="codec in savedTagRuleCodecs"
                        :key="codec.id"
                        class="dme-saved-tag-row"
                        :class="{
                          'is-editing': codec.id === editingTagCodecId,
                          'is-active': Number(codec.enabled) !== 0
                        }"
                        @click="loadSavedTagCodec(codec)"
                      >
                        <div class="dme-saved-tag-main">
                          <div class="codec-title-row">
                            <strong class="codec-name" :title="codec.name">{{ codec.name }}</strong>
                            <span class="pro-status-pill" :class="Number(codec.enabled) !== 0 ? 'is-green' : 'is-gray'">
                              {{ Number(codec.enabled) !== 0 ? $tp('当前生效') : $tp('备选') }}
                            </span>
                            <span v-if="codec.id === editingTagCodecId" class="pro-status-pill is-blue">
                              {{ $tp('编辑中') }}
                            </span>
                          </div>
                          <div class="dme-saved-tag-rule" :title="unwrapTagRuleScript(codec.scriptContent)">
                            {{ summarizeCodecScript(unwrapTagRuleScript(codec.scriptContent), 96) }}
                          </div>
                        </div>
                        <div class="codec-actions" @click.stop>
                          <el-button link type="primary" size="small" @click="loadSavedTagCodec(codec)">
                            {{ $tp('回填编辑') }}
                          </el-button>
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
                            {{ Number(codec.enabled) !== 0 ? $tp('停用') : $tp('设为生效') }}
                          </el-button>
                          <el-button link type="danger" :title="$tp('删除')" @click="removeCodec(codec.id)">
                            <el-icon><Delete /></el-icon>
                          </el-button>
                        </div>
                      </div>
                    </div>
                    <div v-else class="dme-saved-tag-empty">
                      {{ $tp('暂无已保存的协议标签规则，可在下方拼装积木或从开发广场引入后保存。') }}
                    </div>
                  </div>

                  <div class="pro-toolbar">
                    <div class="pro-section-title">{{ $tp('编辑协议标签') }}</div>
                    <el-button class="pro-btn-soft" size="small" @click="tagSpecDialogVisible = true">
                      ? {{ $tp('协议标签规则') }}
                    </el-button>
                  </div>
                  <div class="tag-preview-box tag-preview-flex">
                    <div class="tag-preview-main">
                      <span class="tag-preview-label">{{ $tp('当前协议') }}：</span>
                      <code v-if="compiledProtoTagString">{{ compiledProtoTagString }}</code>
                      <span v-else class="hint-caption">{{ $tp('暂未添加标签（保存前请先添加标签或引入预设模板）') }}</span>
                      <span class="pro-status-pill is-green" style="margin-left: 8px">{{ $tp('底层统一由 Lua 沙箱编译执行') }}</span>
                    </div>
                    <div class="tag-preview-actions">
                      <el-button link type="primary" size="small" @click="toggleProtoTagLuaPreview">
                        {{ showProtoTagLuaPreview ? $tp('收起 Lua 预览') : $tp('查看生成的 Lua') }}
                      </el-button>
                      <el-button link type="primary" size="small" @click="openProtoTagsInLuaEditor">
                        {{ $tp('转入 Lua 编辑器') }}
                      </el-button>
                    </div>
                  </div>
                  <div v-if="showProtoTagLuaPreview" class="dme-server-lua-wrap">
                    <div class="dme-server-lua-head">
                      <span class="pro-status-pill" :class="protoTagServerLua.source === 'server' ? 'is-green' : 'is-amber'">
                        {{ protoTagServerLua.source === 'server' ? $tp('服务端权威编译预览') : $tp('本地参考预览') }}
                      </span>
                      <el-button link type="primary" size="small" :loading="protoTagServerLua.loading" @click="refreshProtoTagServerLua">
                        {{ $tp('刷新服务端预览') }}
                      </el-button>
                    </div>
                    <pre class="pro-dark-terminal tag-lua-preview">{{ protoTagServerLua.script || protoTagLuaPreview }}</pre>
                  </div>

                  <div class="proto-token-editor">
                    <div v-if="!protoTags.length" class="dme-tags-empty">
                      <span class="hint-caption">{{ $tp('尚未配置协议标签，点击下方标签按钮或快捷加载模板：') }}</span>
                      <el-button size="small" class="pro-btn-soft" @click="applyPresetProtocol('ASCII_DEC')">{{ $tp('载入 ASCII 模板') }}</el-button>
                      <el-button size="small" class="pro-btn-soft" @click="applyPresetProtocol('HEX_CRC16')">{{ $tp('载入 HEX+CRC16 模板') }}</el-button>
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

                  <div class="proto-save-meta-bar">
                    <span class="pro-status-pill" :class="editingTagCodec ? 'is-blue' : 'is-gray'">
                      {{ editingTagCodec ? $tp('编辑中') : $tp('新建规则') }}
                    </span>
                    <el-input
                      v-model="protoTagName"
                      class="proto-save-name-input"
                      size="small"
                      clearable
                      maxlength="80"
                      :placeholder="$tp('协议标签规则名称（如：电表 TCP 定长帧）')"
                    />
                    <el-checkbox v-model="protoTagEnableOnSave" class="proto-enable-checkbox">
                      {{ $tp('保存后立即生效') }}
                    </el-checkbox>
                    <span
                      v-if="protoTagEnableOnSave && overlappingActiveUplinkCodec"
                      class="proto-save-warn-hint"
                    >
                      {{ $tp('启用后将自动停用') }}「{{ overlappingActiveUplinkCodec.name }}」
                    </span>
                  </div>

                  <div class="proto-action-bar">
                    <div class="proto-action-left">
                      <el-select
                        v-model="presetProtoKey"
                        clearable
                        filterable
                        :loading="plazaPresetState.loading || plazaPresetState.applying"
                        :placeholder="$tp('引入已有协议')"
                        class="proto-preset-select"
                        popper-class="proto-preset-select-popper"
                        @visible-change="onProtoPresetDropdownVisible"
                        @change="applyPresetProtocol"
                      >
                        <el-option-group
                          v-if="plazaTagRuleParsers.length"
                          :label="$tp('开发广场 · 协议标签（直接回填积木）')"
                        >
                          <el-option
                            v-for="item in plazaTagRuleParsers"
                            :key="`plaza-tag-${item.uid}`"
                            :label="formatPlazaPresetLabel(item)"
                            :value="`plaza:${item.uid}`"
                          >
                            <div class="proto-preset-opt-row">
                              <span class="proto-preset-opt-name" :title="item.name">{{ item.name }}</span>
                              <span class="proto-preset-opt-meta">
                                <span class="pro-status-pill is-blue">{{ item.protocol || 'TAG' }}</span>
                                <span v-if="item.version" class="proto-preset-ver">v{{ String(item.version).replace(/^v/i, '') }}</span>
                              </span>
                            </div>
                          </el-option>
                        </el-option-group>
                        <el-option-group
                          v-if="plazaScriptParsers.length"
                          :label="$tp('开发广场 · 解释器脚本（转入解释器保存）')"
                        >
                          <el-option
                            v-for="item in plazaScriptParsers"
                            :key="`plaza-script-${item.uid}`"
                            :label="formatPlazaPresetLabel(item)"
                            :value="`plaza:${item.uid}`"
                          >
                            <div class="proto-preset-opt-row">
                              <span class="proto-preset-opt-name" :title="item.name">{{ item.name }}</span>
                              <span class="proto-preset-opt-meta">
                                <span class="pro-status-pill is-gray">{{ item.protocol || item.codecType }}</span>
                                <span class="proto-preset-ver">{{ formatPlazaScriptKind(item) }}</span>
                              </span>
                            </div>
                          </el-option>
                        </el-option-group>
                        <el-option-group :label="$tp('内置快捷示例')">
                          <el-option :label="$tp('ASCII 十进制报文 ([H:#AA])')" value="ASCII_DEC" />
                          <el-option :label="$tp('16 进制整形字符串 ([H:+NVn:])')" value="HEX_STR" />
                          <el-option :label="$tp('16 进制整形 + CRC16 ([HE:5500])')" value="HEX_CRC16" />
                        </el-option-group>
                      </el-select>
                      <el-button
                        class="pro-btn-soft"
                        size="small"
                        :disabled="plazaPresetState.applying"
                        @click="openPlazaProtoPickerDialog"
                      >
                        {{ $tp('浏览开发广场') }}
                      </el-button>
                    </div>
                    <div class="pro-pill-group">
                      <button
                        type="button"
                        class="pro-pill-item"
                        :disabled="savingProtoTag"
                        @click="saveProtoTagsAsCodec({ saveAsNew: false })"
                      >
                        {{ editingTagCodecId ? $tp('更新协议标签规则') : $tp('保存协议标签规则') }}
                      </button>
                      <template v-if="editingTagCodecId">
                        <span class="pro-pill-divider" />
                        <button
                          type="button"
                          class="pro-pill-item"
                          :disabled="savingProtoTag"
                          @click="saveProtoTagsAsCodec({ saveAsNew: true })"
                        >
                          {{ $tp('另存为新规则') }}
                        </button>
                      </template>
                      <span class="pro-pill-divider" />
                      <button type="button" class="pro-pill-item" @click="clearProtoTags">
                        {{ $tp('清空标签') }}
                      </button>
                    </div>
                  </div>
                  <div v-if="plazaPresetState.error" class="proto-plaza-error-bar" role="alert">
                    <span>{{ $tp('开发广场解析器加载失败') }}：{{ plazaPresetState.error }}</span>
                    <el-button link type="primary" size="small" @click="loadPlazaProtoPresets(true)">
                      {{ $tp('重试') }}
                    </el-button>
                  </div>
                  <div v-if="selectedPlazaTagSource" class="proto-plaza-status-bar" role="status">
                    <span>
                      {{ $tp('已从开发广场引入协议标签') }}：<strong>{{ selectedPlazaTagSource.name }}</strong>
                      <template v-if="selectedPlazaTagSource.version"> (v{{ String(selectedPlazaTagSource.version).replace(/^v/i, '') }})</template>
                      ，{{ $tp('可按需微调积木后点击「保存协议标签规则」') }}
                    </span>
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
                      <button type="button" class="pro-tag-chip" @click="addProtoToken('data', 'DE[', '', '2]|AB', true)">[DE[长度]|字节序]</button>
                      <button type="button" class="pro-tag-chip" @click="addProtoToken('data', 'DEC[', '', '2]|AB', true)">[DEC[长度]|字节序]</button>
                      <button type="button" class="pro-tag-chip" @click="addProtoToken('data', 'DSF[', '', '4]|ABCD', true)">[DSF[长度]|字节序]</button>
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

                <!-- Online Codec Dry-Run Card (Visible on 解释器 & 协议标签) -->
                <div class="dryrun-panel">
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
                          {{ dryRun.result.success
                            ? `${$tp(dryRun.result.executionEngine === 'LUA' ? 'Lua 沙箱执行' : '解析成功')} · ${dryRun.result.elapsedMs ?? 0}ms`
                            : $tp('校验失败') }}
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
                      <details v-if="dryRun.result?.compiledLua" class="dryrun-lua-details">
                        <summary>{{ $tp('查看本次执行的 Lua 代码') }}</summary>
                        <pre class="pro-dark-terminal dryrun-lua-box">{{ dryRun.result.compiledLua }}</pre>
                      </details>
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
                  <el-alert v-if="workingLoadErrors.triggers" type="warning" show-icon :closable="false" style="margin-bottom: 10px">
                    <template #title>
                      <div class="dme-load-alert-row">
                        <span>{{ $tp('触发器加载失败') }}：{{ workingLoadErrors.triggers }}</span>
                        <el-button link type="primary" size="small" @click="retryWorkingBucket('triggers')">{{ $tp('重试') }}</el-button>
                      </div>
                    </template>
                  </el-alert>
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
                  <el-alert v-if="workingLoadErrors.schedules" type="warning" show-icon :closable="false" style="margin-bottom: 10px">
                    <template #title>
                      <div class="dme-load-alert-row">
                        <span>{{ $tp('定时任务加载失败') }}：{{ workingLoadErrors.schedules }}</span>
                        <el-button link type="primary" size="small" @click="retryWorkingBucket('schedules')">{{ $tp('重试') }}</el-button>
                      </div>
                    </template>
                  </el-alert>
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
                  <el-alert v-if="workingLoadErrors.routes" type="warning" show-icon :closable="false" style="margin-bottom: 10px">
                    <template #title>
                      <div class="dme-load-alert-row">
                        <span>{{ $tp('转发路由加载失败') }}：{{ workingLoadErrors.routes }}</span>
                        <el-button link type="primary" size="small" @click="retryWorkingBucket('routes')">{{ $tp('重试') }}</el-button>
                      </div>
                    </template>
                  </el-alert>
                  <div class="pro-toolbar">
                    <div class="pro-section-title">{{ $tp('API Webhook 转发') }}</div>
                    <div class="pro-toolbar-right">
                      <el-button class="pro-btn-soft" @click="openRouteLogsDrawer('API_WEBHOOK')">{{ $tp('投递日志') }}</el-button>
                      <el-button class="pro-btn-primary" @click="openWebhookDialog()">
                        <el-icon><Plus /></el-icon>
                        <span>{{ $tp('新增 Webhook') }}</span>
                      </el-button>
                    </div>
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
                    <el-table-column :label="$tp('操作')" width="190" align="right">
                      <template #default="{ row }">
                        <el-button link type="primary" :loading="testingRouteId === row.id" @click="handleTestSavedRoute(row)">
                          {{ $tp('测试连接') }}
                        </el-button>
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
                  <el-alert v-if="workingLoadErrors.routes" type="warning" show-icon :closable="false" style="margin-bottom: 10px">
                    <template #title>
                      <div class="dme-load-alert-row">
                        <span>{{ $tp('转发路由加载失败') }}：{{ workingLoadErrors.routes }}</span>
                        <el-button link type="primary" size="small" @click="retryWorkingBucket('routes')">{{ $tp('重试') }}</el-button>
                      </div>
                    </template>
                  </el-alert>
                  <div class="pro-toolbar">
                    <div class="pro-section-title">{{ $tp('遥测/事件 JSON 快照归档路由 (OSS_FILE)') }}</div>
                    <div class="pro-toolbar-right">
                      <el-button class="pro-btn-soft" @click="openRouteLogsDrawer('OSS_FILE')">{{ $tp('投递日志') }}</el-button>
                      <el-button class="pro-btn-primary" @click="openOssRouteDialog()">{{ $tp('绑定 OSS 文件路由') }}</el-button>
                    </div>
                  </div>
                  <div class="notice-banner" style="margin-bottom: 12px">
                    {{ $tp('启用后将设备遥测/事件 JSON 快照按租户隔离写入平台对象存储；设备主动上传的二进制附件请前往「业务 → 文件 → From」。') }}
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
                  <el-alert v-if="workingLoadErrors.routes" type="warning" show-icon :closable="false" style="margin-bottom: 10px">
                    <template #title>
                      <div class="dme-load-alert-row">
                        <span>{{ $tp('转发路由加载失败') }}：{{ workingLoadErrors.routes }}</span>
                        <el-button link type="primary" size="small" @click="retryWorkingBucket('routes')">{{ $tp('重试') }}</el-button>
                      </div>
                    </template>
                  </el-alert>
                  <div class="pro-toolbar">
                    <div class="pro-section-title">{{ $tp('MQ 消息队列转发') }}</div>
                    <div class="pro-toolbar-right">
                      <el-button class="pro-btn-soft" @click="openRouteLogsDrawer('MQ')">{{ $tp('投递日志') }}</el-button>
                      <el-button class="pro-btn-primary" @click="openMqDialog()">
                        <el-icon><Plus /></el-icon>
                        <span>{{ $tp('新增 MQ 转发') }}</span>
                      </el-button>
                    </div>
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
                  <el-alert v-if="workingLoadErrors.routes" type="warning" show-icon :closable="false" style="margin-bottom: 10px">
                    <template #title>
                      <div class="dme-load-alert-row">
                        <span>{{ $tp('转发路由加载失败') }}：{{ workingLoadErrors.routes }}</span>
                        <el-button link type="primary" size="small" @click="retryWorkingBucket('routes')">{{ $tp('重试') }}</el-button>
                      </div>
                    </template>
                  </el-alert>
                  <div class="pro-toolbar">
                    <div class="pro-section-title">{{ $tp('外部数据库数据同步') }}</div>
                    <div class="pro-toolbar-right">
                      <el-button class="pro-btn-soft" @click="openRouteLogsDrawer('EXTERNAL_DB')">{{ $tp('投递日志') }}</el-button>
                      <el-button class="pro-btn-primary" @click="openDbDialog()">
                        <el-icon><Plus /></el-icon>
                        <span>{{ $tp('新增数据库同步') }}</span>
                      </el-button>
                    </div>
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

                <!-- Northbound Open API Apps (Unified with /vls/iot/open-apps & OpenApiGuard) -->
                <template v-else-if="toSubTab === 'northbound'">
                  <div class="pro-toolbar">
                    <div class="pro-toolbar-left">
                      <div class="pro-section-title">{{ $tp('北向开放 (Open API AppKey)') }}</div>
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

                  <el-alert v-if="workingLoadErrors.openApps" type="warning" show-icon :closable="false" style="margin-bottom: 10px">
                    <template #title>
                      <div class="dme-load-alert-row">
                        <span>{{ $tp('北向应用列表加载失败') }}：{{ workingLoadErrors.openApps }}</span>
                        <el-button link type="primary" size="small" @click="retryWorkingBucket('openApps')">{{ $tp('重试') }}</el-button>
                      </div>
                    </template>
                  </el-alert>
                  <div class="notice-banner" style="margin-bottom: 10px">
                    {{ $tp('此处直接管理平台真实 HMAC-SHA256 开放平台凭证池（与 /open/v1/iot/** 鉴权网关同源），支持按模型订阅隔离、作用域授权、限流与实时验签自测。') }}
                  </div>
                  <div class="pro-toolbar" style="margin-bottom: 10px">
                    <div class="pro-pill-group">
                      <button
                        type="button"
                        class="pro-pill-item"
                        :class="{ 'is-active-filter': openAppFilterMode === 'all' }"
                        @click="openAppFilterMode = 'all'"
                      >
                        {{ $tp('全部租户应用') }} ({{ northboundApps.length }})
                      </button>
                      <span class="pro-pill-divider" />
                      <button
                        type="button"
                        class="pro-pill-item"
                        :class="{ 'is-active-filter': openAppFilterMode === 'subscribed' }"
                        @click="openAppFilterMode = 'subscribed'"
                      >
                        {{ $tp('仅已订阅本模型') }} ({{ subscribedOpenAppCount }})
                      </button>
                    </div>
                  </div>

                  <el-table :data="filteredNorthboundApps" class="pro-table">
                    <el-table-column :label="$tp('应用名称')" min-width="145">
                      <template #default="{ row }">
                        <div class="pro-two-line">
                          <span class="pro-primary-text">{{ row.appName }}</span>
                          <span class="pro-sub-text">{{ row.description || '-' }}</span>
                        </div>
                      </template>
                    </el-table-column>
                    <el-table-column label="AppKey" min-width="165">
                      <template #default="{ row }">
                        <div class="nb-key-row">
                          <code>{{ row.appKey }}</code>
                          <el-button link type="primary" size="small" @click="copyText(row.appKey)">{{ $tp('复制') }}</el-button>
                        </div>
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('权限作用域')" min-width="190">
                      <template #default="{ row }">
                        <div style="display: flex; flex-wrap: wrap; gap: 4px">
                          <el-tag v-for="scope in parseJsonArraySafe(row.scopesJson)" :key="scope" size="small" effect="plain">
                            {{ scope }}
                          </el-tag>
                          <span v-if="!parseJsonArraySafe(row.scopesJson).length" class="hint-caption">{{ $tp('未授权') }}</span>
                        </div>
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('限流/调用')" width="110" align="center">
                      <template #default="{ row }">
                        <div class="pro-two-line">
                          <span>{{ row.rateLimitQps || 20 }} QPS</span>
                          <span class="pro-sub-text">{{ row.callCount || 0 }} {{ $tp('次') }}</span>
                        </div>
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('本模型订阅')" width="102" align="center">
                      <template #default="{ row }">
                        <el-switch
                          :model-value="isOpenAppSubscribedToCurrent(row)"
                          @change="val => handleToggleOpenAppSubscription(row, val)"
                        />
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('启用')" width="78" align="center">
                      <template #default="{ row }">
                        <el-switch
                          :model-value="Number(row.enabled) === 1"
                          @change="val => handleToggleOpenAppEnabled(row, val)"
                        />
                      </template>
                    </el-table-column>
                    <el-table-column :label="$tp('操作')" width="260" align="right">
                      <template #default="{ row }">
                        <el-button link type="primary" size="small" :loading="openAppTestLoadingId === row.id" @click="handleLiveTestOpenApp(row)">
                          {{ $tp('验签自测') }}
                        </el-button>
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

                  <el-alert
                    v-if="openAppTestResult"
                    style="margin-top: 12px"
                    :type="openAppTestResult.ok ? 'success' : 'error'"
                    :closable="true"
                    show-icon
                    :title="`${$tp('实时验签自测结果')} · HTTP ${openAppTestResult.statusCode ?? '-'} · ${openAppTestResult.latencyMs || 0}ms`"
                    :description="openAppTestResult.error || `${$tp('已验证')} GET ${openAppTestResult.path} ${$tp('并返回真实租户数据')}`"
                    @close="openAppTestResult = null"
                  />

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
                    <el-select v-model="feedForm.deviceId" clearable :placeholder="$tp('仅校验格式（可选绑定设备）')" style="width: 230px">
                      <el-option v-for="d in workingDevices" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
                    </el-select>
                    <el-switch
                      v-model="feedForm.writeReal"
                      :disabled="!feedForm.deviceId"
                      :active-text="$tp('写入真实设备')"
                      :inactive-text="$tp('纯仿真')"
                    />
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
                <div v-if="feedForm.writeReal && feedForm.deviceId" class="notice-banner" style="margin-bottom: 12px; border-color: #f59e0b; background: #fffbeb; color: #92400e">
                  {{ $tp('警告：当前已开启“写入真实设备”，模拟上报会更新真实设备在线状态、影子、时序并可能触发告警/Webhook/MQ/M2M 联动！') }}
                </div>
                <div v-if="isGatewayProtocolModel" class="notice-banner" style="margin-bottom: 12px">
                  {{ $tp('提示：当前模型为网关/工业协议，此处验证 TSL JSON 语义与触发器；如需验证真实 TCP/HEX/Modbus 原始帧切分与 Lua 解码，请前往「From → 采集连接配置」的在线仿真。') }}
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
                    <div v-if="feedResult && Array.isArray(feedResult.matchedTriggers)" class="dme-matched-triggers">
                      <span class="hint-caption">{{ $tp('命中触发器预览') }}：</span>
                      <span
                        v-for="mt in feedResult.matchedTriggers"
                        :key="mt.triggerId"
                        class="pro-status-pill is-amber"
                      >
                        {{ mt.name }} ({{ mt.identifier }} = {{ mt.actualValue }}<template v-if="mt.linkageEnabled"> · M2M</template>)
                      </span>
                      <span v-if="!feedResult.matchedTriggers.length" class="pro-status-pill is-green">
                        {{ $tp('未命中启用中的触发器') }}
                      </span>
                    </div>
                    <pre class="pro-dark-terminal" style="min-height: 280px">{{ feedResult ? JSON.stringify(feedResult, null, 2) : $tp('点击“执行模拟上报”查看实时校验、影子对比与触发器结果') }}</pre>
                  </div>
                </div>
              </template>

              <!-- record -> doc -->
              <template v-else>
                <div class="pro-toolbar">
                  <div class="pro-toolbar-left">
                    <div class="pro-section-title">{{ $tp('自动生成协议对接文档') }}</div>
                    <span v-if="integrationDoc" class="pro-status-pill" :class="integrationDoc.isModelProtocol ? 'is-green' : 'is-blue'">
                      {{ $tp(formatProtocol(integrationDoc.protocolType)) }}
                    </span>
                  </div>
                  <div class="pro-toolbar-right">
                    <el-button v-if="integrationDoc?.markdown" class="pro-btn-soft" size="small" @click="copyText(integrationDoc.markdown)">
                      {{ $tp('复制 Markdown') }}
                    </el-button>
                    <el-button class="pro-btn-soft" size="small" :loading="docLoading" @click="loadDoc">{{ $tp('刷新文档') }}</el-button>
                  </div>
                </div>
                <el-alert
                  v-if="docLoadError"
                  type="error"
                  show-icon
                  :closable="false"
                  style="margin-bottom: 12px"
                  :title="docLoadError"
                />
                <div v-else-if="integrationDoc && !integrationDoc.isModelProtocol" class="notice-banner" style="margin-bottom: 12px">
                  {{ $tp('当前正在预览') }} <strong>{{ $tp(formatProtocol(integrationDoc.protocolType)) }}</strong> {{ $tp('对接文档') }}；{{ $tp('本模型当前配置协议为') }} <strong>{{ $tp(formatProtocol(integrationDoc.modelProtocolType)) }}</strong>。
                </div>
                <table v-if="integrationDoc" class="pro-zebra-table" style="margin-bottom: 14px">
                  <thead>
                    <tr>
                      <th style="width: 210px">{{ $tp('参数') }}</th>
                      <th>{{ $tp('说明 / 示例值') }}</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="row in (integrationDoc.details || [])" :key="row.label">
                      <td>{{ $tp(row.label) }}</td>
                      <td>
                        <code v-if="row.code">{{ row.value }}</code>
                        <span v-else>{{ row.value }}</span>
                      </td>
                    </tr>
                    <tr v-if="integrationDoc.luaCodecNote">
                      <td>{{ $tp('编解码说明') }}</td>
                      <td>{{ integrationDoc.luaCodecNote }}</td>
                    </tr>
                  </tbody>
                </table>
                <template v-if="integrationDoc">
                  <div class="hint-caption" style="margin-bottom: 6px">{{ $tp(integrationDoc.samplePayloadTitle || '上报报文示例') }}</div>
                  <pre class="pro-dark-terminal" style="margin-bottom: 12px">{{ JSON.stringify(integrationDoc.samplePayload, null, 2) }}</pre>
                  <template v-if="integrationDoc.rawSamplePayload">
                    <div class="hint-caption" style="margin-bottom: 6px">{{ $tp('原始报文（Lua 沙箱解码）示例') }}</div>
                    <pre class="pro-dark-terminal">{{ JSON.stringify(integrationDoc.rawSamplePayload, null, 2) }}</pre>
                  </template>
                </template>
                <el-empty v-else-if="!docLoadError" :description="docLoading ? $tp('正在生成文档...') : $tp('暂无对接文档')" :image-size="48" />
              </template>
            </template>

            <!-- FILE CHANNEL (Real upload / SHA-256 validation / ledger + OSS_FILE routes) -->
            <template v-else-if="bizChannel === 'file'">
              <template v-if="fileStage === 'from'">
                <div class="pro-kpi-grid cols-3" style="margin-bottom: 16px">
                  <div class="pro-kpi-card">
                    <div class="pro-kpi-badge tone-blue"><el-icon><Document /></el-icon></div>
                    <div>
                      <div class="pro-kpi-label">{{ $tp('已记录文件 / 归档') }}</div>
                      <div class="pro-kpi-value-row">
                        <span class="pro-kpi-value">{{ fileRecordsTotal }}</span>
                        <span class="pro-kpi-unit">{{ $tp('条') }}</span>
                      </div>
                    </div>
                  </div>
                  <div class="pro-kpi-card">
                    <div class="pro-kpi-badge tone-green"><el-icon><CircleCheckFilled /></el-icon></div>
                    <div>
                      <div class="pro-kpi-label">{{ $tp('已绑定 OSS 路由') }}</div>
                      <div class="pro-kpi-value-row">
                        <span class="pro-kpi-value">{{ ossRoutes.length }}</span>
                        <span class="pro-kpi-unit">{{ $tp('条') }}</span>
                      </div>
                    </div>
                  </div>
                </div>

                <!-- File Mode Panel switched by left tree: HTTPS Signed Upload vs MQTT Event Attachment -->
                <div v-if="selectedProtocol === 'mqtt_image'" class="pro-surface dme-upload-surface" style="padding: 14px; margin-bottom: 14px">
                  <div class="pro-toolbar" style="margin-bottom: 8px">
                    <div class="pro-section-title">{{ $tp('MQTT 事件图片 / 附件回传') }}</div>
                    <el-button class="pro-btn-primary" size="small" :loading="fileUploading" @click="triggerMqttAttachmentUpload">
                      <el-icon><UploadFilled /></el-icon>
                      <span>{{ $tp('模拟 MQTT 附件上报入库') }}</span>
                    </el-button>
                    <input ref="mqttAttachmentInputRef" type="file" accept="image/*,.json,.txt,.bin" style="display: none" @change="onMqttAttachmentSelected" />
                  </div>
                  <div class="meta-row" style="gap: 10px; margin-bottom: 10px; flex-wrap: wrap">
                    <el-select v-model="fileUploadForm.deviceId" clearable :placeholder="$tp('关联设备（可选）')" style="width: 210px">
                      <el-option v-for="d in workingDevices" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
                    </el-select>
                    <el-input v-model.trim="mqttAttachmentForm.eventIdentifier" :placeholder="$tp('事件标识，如 alarm_snapshot')" style="width: 220px" />
                    <span class="hint-caption">{{ $tp('单文件上限 10MB，支持 Base64 附件直写台账与对象存储') }}</span>
                  </div>
                  <pre class="pro-dark-terminal" style="font-size: 12px">{{ mqttAttachmentSampleJson }}</pre>
                </div>

                <div v-else class="pro-surface dme-upload-surface" style="padding: 14px; margin-bottom: 14px">
                  <div class="pro-section-title" style="margin-bottom: 10px">{{ $tp('HTTPS 签名直传签发与文件上传') }}</div>
                  <div class="meta-row" style="flex-wrap: wrap; gap: 10px; margin-bottom: 10px">
                    <el-select v-model="fileUploadForm.deviceId" clearable :placeholder="$tp('关联设备（可选）')" style="width: 210px">
                      <el-option v-for="d in workingDevices" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
                    </el-select>
                    <el-input v-model="fileUploadForm.allowedExtensions" :placeholder="$tp('允许扩展名，如 png,jpg,csv,bin')" style="width: 210px" />
                    <el-input-number v-model="fileUploadForm.maxSizeMb" :min="1" :max="100" />
                    <span class="hint-caption">MB</span>
                    <el-input-number v-model="signedTokenForm.ttlSeconds" :min="60" :max="86400" style="width: 130px" />
                    <span class="hint-caption">{{ $tp('秒有效') }}</span>
                    <el-button class="pro-btn-soft" :loading="signedTokenForm.issuing" @click="handleIssueSignedUploadToken">
                      {{ $tp('签发直传链接') }}
                    </el-button>
                    <el-button class="pro-btn-primary" :loading="fileUploading" @click="triggerRealFileUpload">
                      <el-icon><UploadFilled /></el-icon>
                      <span>{{ $tp('直接上传文件') }}</span>
                    </el-button>
                    <input ref="realFileInputRef" type="file" style="display: none" @change="onRealFileSelected" />
                  </div>
                  <div v-if="signedTokenForm.result" class="ddl-preview-box">
                    <div class="ddl-preview-header">
                      <span class="hint-caption">{{ $tp('已签发一次性 HTTPS 直传 URL（过期时间：') }}{{ signedTokenForm.result.expiresAt }}）</span>
                      <el-button link type="primary" size="small" @click="copyText(signedUploadCurl)">{{ $tp('复制 cURL') }}</el-button>
                    </div>
                    <pre class="ddl-code">{{ signedUploadCurl }}</pre>
                  </div>
                </div>

                <el-alert v-if="workingLoadErrors.files" type="warning" show-icon :closable="false" style="margin-bottom: 10px">
                  <template #title>
                    <div class="dme-load-alert-row">
                      <span>{{ $tp('文件台账加载失败') }}：{{ workingLoadErrors.files }}</span>
                      <el-button link type="primary" size="small" @click="retryWorkingBucket('files')">{{ $tp('重试') }}</el-button>
                    </div>
                  </template>
                </el-alert>
                <div class="pro-toolbar" style="margin-bottom: 8px">
                  <div class="pro-toolbar-left" style="gap: 10px">
                    <div class="pro-section-title">{{ $tp('文件记录与 OSS 自动归档台账') }}</div>
                    <span class="pro-status-pill is-blue">
                      {{ $tp('上传目标 OSS 配置') }}：{{ activeOssConfigKey }}
                    </span>
                  </div>
                  <el-button class="pro-btn-soft" size="small" :loading="fileRecordsLoading" @click="refreshFileRecords(fileRecordsPageNum)">{{ $tp('刷新') }}</el-button>
                </div>
                <el-table v-loading="fileRecordsLoading" :data="fileRecords" class="pro-table">
                  <el-table-column prop="fileName" :label="$tp('文件名')" min-width="180" show-overflow-tooltip />
                  <el-table-column :label="$tp('设备ID')" width="130" show-overflow-tooltip>
                    <template #default="{ row }">{{ row.deviceId || '-' }}</template>
                  </el-table-column>
                  <el-table-column :label="$tp('大小')" width="96">
                    <template #default="{ row }">{{ formatFileSize(row.sizeBytes) }}</template>
                  </el-table-column>
                  <el-table-column label="SHA-256" width="130" show-overflow-tooltip>
                    <template #default="{ row }"><code>{{ String(row.sha256 || '').slice(0, 12) }}…</code></template>
                  </el-table-column>
                  <el-table-column prop="storageBackend" :label="$tp('存储后端')" width="115" />
                  <el-table-column :label="$tp('状态')" width="110">
                    <template #default="{ row }">
                      <el-tooltip :disabled="!row.errorMessage" :content="row.errorMessage" placement="top">
                        <span class="pro-status-pill" :class="row.status === 'FAILED' ? 'is-red' : (row.status === 'VALIDATED' ? 'is-blue' : 'is-green')">
                          {{ row.status }}
                        </span>
                      </el-tooltip>
                    </template>
                  </el-table-column>
                  <el-table-column :label="$tp('操作')" width="120" align="right">
                    <template #default="{ row }">
                      <a v-if="row.downloadUrl" :href="resolveMediaSrc(row.downloadUrl)" target="_blank" rel="noopener" class="el-button el-button--primary is-link el-button--small">
                        {{ $tp('下载') }}
                      </a>
                      <el-button link type="danger" size="small" @click="handleDeleteFileRecord(row.id)">
                        <el-icon><Delete /></el-icon>
                      </el-button>
                    </template>
                  </el-table-column>
                  <template #empty>
                    <el-empty :description="$tp('暂无文件上传或归档记录')" :image-size="48" />
                  </template>
                </el-table>
                <div v-if="fileRecordsTotal > 0" class="dme-pagination-bar">
                  <el-pagination
                    v-model:current-page="fileRecordsPageNum"
                    v-model:page-size="fileRecordsPageSize"
                    :total="fileRecordsTotal"
                    :page-sizes="[10, 20, 50]"
                    layout="total, sizes, prev, pager, next"
                    small
                    background
                    @current-change="refreshFileRecords"
                    @size-change="() => refreshFileRecords(1)"
                  />
                </div>
              </template>
              <template v-else-if="fileStage === 'to'">
                <div class="pro-toolbar" style="margin-bottom: 12px">
                  <div class="pro-section-title">{{ $tp('已配置 OSS 自动归档路由') }}</div>
                  <el-button class="pro-btn-primary" size="small" @click="openOssRouteDialog()">
                    <el-icon><Plus /></el-icon>
                    <span>{{ $tp('绑定 OSS 文件路由') }}</span>
                  </el-button>
                </div>
                <div class="notice-banner" style="margin-bottom: 12px">
                  {{ $tp('启用后的 OSS_FILE 路由会在设备遥测/事件到达时真实写入对象存储，并将 ARCHIVED 或 FAILED 结果记入文件台账；设备主动上传文件也会优先使用最新启用的 ossConfigKey。') }}
                  <span v-if="activeOssConfigKey" style="margin-left: 8px">
                    {{ $tp('当前生效') }}：<strong>{{ activeOssConfigKey }}</strong>
                  </span>
                </div>
                <el-table :data="ossRoutes" class="pro-table">
                  <el-table-column prop="name" :label="$tp('路由名称')" min-width="160" show-overflow-tooltip />
                  <el-table-column :label="$tp('存储配置')" min-width="120">
                    <template #default="{ row }">
                      <span class="pro-status-pill is-blue">{{ parseRouteConfig(row.configJson).ossConfigKey || 'default' }}</span>
                    </template>
                  </el-table-column>
                  <el-table-column :label="$tp('归档子目录')" min-width="150">
                    <template #default="{ row }"><code>{{ parseRouteConfig(row.configJson).pathSuffix || 'records' }}</code></template>
                  </el-table-column>
                  <el-table-column :label="$tp('状态')" width="90">
                    <template #default="{ row }">
                      <span class="pro-status-pill" :class="Number(row.enabled) === 0 ? 'is-gray' : 'is-green'">
                        {{ Number(row.enabled) === 0 ? $tp('已停用') : $tp('启用中') }}
                      </span>
                    </template>
                  </el-table-column>
                  <el-table-column :label="$tp('操作')" width="120" align="right">
                    <template #default="{ row }">
                      <el-button link type="primary" @click="openOssRouteDialog(row)"><el-icon><EditPen /></el-icon></el-button>
                      <el-button link type="danger" @click="removeRoute(row.id)"><el-icon><Delete /></el-icon></el-button>
                    </template>
                  </el-table-column>
                </el-table>
              </template>
              <template v-else>
                <div class="pro-toolbar" style="margin-bottom: 12px; flex-wrap: wrap; gap: 10px">
                  <div class="pro-section-title">{{ $tp('文件摘要与一致性校验（纯校验，不落盘不入台账）') }}</div>
                  <div class="pro-toolbar-right">
                    <el-input
                      v-model.trim="fileFeedExpectedSha256"
                      clearable
                      :placeholder="$tp('预期 SHA-256（选填，用于一致性比对）')"
                      style="width: 290px"
                    />
                    <el-button class="pro-btn-primary" :loading="fileUploading" @click="triggerQuickValidateFile">
                      {{ $tp('选择文件执行校验') }}
                    </el-button>
                  </div>
                  <input ref="quickValidateFileInputRef" type="file" style="display: none" @change="onQuickValidateFileSelected" />
                </div>
                <pre class="pro-dark-terminal" style="min-height: 220px">{{ fileFeedResult ? JSON.stringify(fileFeedResult, null, 2) : $tp('选择本地文件后将调用真实后端计算 SHA-256；不会写入存储或污染台账。') }}</pre>
              </template>
            </template>

            <!-- AUDIO & VIDEO CHANNEL (Real WVP / ZLM status & protocol-scoped views) -->
            <template v-else>
              <template v-if="avStage === 'from'">
                <el-alert v-if="workingLoadErrors.video" type="warning" show-icon :closable="false" style="margin-bottom: 10px">
                  <template #title>
                    <div class="dme-load-alert-row">
                      <span>{{ $tp('音视频集成状态探测失败') }}：{{ workingLoadErrors.video }}</span>
                      <el-button link type="primary" size="small" @click="retryWorkingBucket('video')">{{ $tp('重试') }}</el-button>
                    </div>
                  </template>
                </el-alert>
                <div class="pro-toolbar" style="margin-bottom: 12px">
                  <div class="pro-toolbar-left">
                    <div class="pro-section-title">{{ selectedAvMeta.title }}</div>
                    <span class="pro-status-pill" :class="videoLoading ? 'is-blue' : (videoIntegration?.zlmReachable ? 'is-green' : 'is-amber')">
                      {{ videoLoading ? $tp('探测中...') : (videoIntegration?.zlmReachable ? $tp('流媒体在线') : $tp('流媒体待确认/离线')) }}
                    </span>
                  </div>
                  <el-button class="pro-btn-soft" size="small" :loading="videoLoading" @click="refreshVideoOverview()">{{ $tp('探测状态') }}</el-button>
                </div>
                <div class="notice-banner" style="margin-bottom: 14px">
                  {{ selectedAvMeta.desc }}
                </div>
                <table class="pro-zebra-table">
                  <thead>
                    <tr>
                      <th style="width: 210px">{{ $tp('检查项') }}</th>
                      <th>{{ $tp('实时状态 / 配置值') }}</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr><td>{{ $tp('模型当前协议') }}</td><td>{{ $tp(formatProtocol(videoIntegration?.protocolType || workingProduct.protocolType)) }}</td></tr>
                    <tr><td>{{ $tp('ZLMediaKit 探测') }}</td><td>{{ videoIntegration?.zlmStatusMessage || $tp('尚未探测') }}</td></tr>
                    <tr><td>{{ $tp('WVP 国标配置') }}</td><td>{{ videoIntegration?.wvpConfigured ? $tp('已配置 WVP 服务地址') : $tp('未配置 vlstream.wvp.base-url') }}</td></tr>
                    <tr><td>{{ $tp('绑定设备 / 在线 / 视频源') }}</td><td>{{ videoIntegration?.boundDeviceCount ?? workingDevices.length }} / {{ videoIntegration?.onlineDeviceCount ?? 0 }} / {{ videoIntegration?.videoDeviceCount ?? 0 }}</td></tr>
                    <tr><td>{{ $tp('已启用视频能力') }}</td><td>{{ selectedTraits.filter(t => t === 'video_stream' || t === 'ptz_control').map(t => $tp(formatTraitLabel(t))).join('、') || '-' }}</td></tr>
                    <tr><td>{{ $tp('流媒体默认空间') }}</td><td><code>{{ videoIntegration?.zlmVhost || '-' }} / {{ videoIntegration?.zlmApp || '-' }}</code></td></tr>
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
                    <el-button class="pro-btn-primary" @click="router.push({ path: videoIntegration?.cascadeRoute || '/gbmanger/platform', query: { productId: activeWorkingProductId, productName: workingProduct.name || '' } })">
                      {{ $tp('前往国标级联配置') }}
                    </el-button>
                  </div>
                  <p class="hint-caption" style="margin-bottom: 12px">
                    {{ $tp('国标级联配置由 WVP 平台级联模块统一维护；本模型仅展示真实探测状态与跳转入口，不再硬编码启用状态。') }}
                  </p>
                  <table class="pro-zebra-table">
                    <tbody>
                      <tr><td style="width: 210px">{{ $tp('WVP 地址配置状态') }}</td><td>{{ videoIntegration?.wvpConfigured ? $tp('已配置') : $tp('未配置') }}</td></tr>
                      <tr><td>{{ $tp('级联管理入口') }}</td><td><code>{{ videoIntegration?.cascadeRoute || '/gbmanger/platform' }}</code></td></tr>
                      <tr><td>{{ $tp('已关联视频设备数') }}</td><td>{{ videoIntegration?.videoDeviceCount ?? 0 }}</td></tr>
                    </tbody>
                  </table>
                </div>

                <div v-else-if="avToSubTab === 'nvr'">
                  <div class="notice-banner" style="margin-bottom: 14px">
                    {{ $tp('平台连续录像与保留策略由服务商城云存储权益模块统一管理。') }}
                  </div>
                  <div v-if="videoIntegration?.recordingSummary" class="pro-kpi-grid cols-3" style="margin-bottom: 14px">
                    <div class="pro-kpi-card">
                      <div class="pro-kpi-badge tone-blue"><el-icon><VideoCamera /></el-icon></div>
                      <div>
                        <div class="pro-kpi-label">{{ $tp('已关联视频设备') }}</div>
                        <div class="pro-kpi-value-row">
                          <span class="pro-kpi-value">{{ videoIntegration.recordingSummary.boundVideoDevices ?? 0 }}</span>
                          <span class="pro-kpi-unit">{{ $tp('台') }}</span>
                        </div>
                      </div>
                    </div>
                    <div class="pro-kpi-card">
                      <div class="pro-kpi-badge tone-green"><el-icon><CircleCheckFilled /></el-icon></div>
                      <div>
                        <div class="pro-kpi-label">{{ $tp('已开通云存储设备') }}</div>
                        <div class="pro-kpi-value-row">
                          <span class="pro-kpi-value">{{ videoIntegration.recordingSummary.available ? (videoIntegration.recordingSummary.activatedDeviceCount ?? 0) : '-' }}</span>
                          <span class="pro-kpi-unit">{{ videoIntegration.recordingSummary.available ? $tp('台') : $tp('暂未接入') }}</span>
                        </div>
                      </div>
                    </div>
                    <div class="pro-kpi-card">
                      <div class="pro-kpi-badge tone-blue"><el-icon><Monitor /></el-icon></div>
                      <div>
                        <div class="pro-kpi-label">{{ $tp('云存储已用空间') }}</div>
                        <div class="pro-kpi-value-row">
                          <span class="pro-kpi-value">{{ videoIntegration.recordingSummary.available ? formatFileSize(videoIntegration.recordingSummary.totalStorageBytes) : '-' }}</span>
                        </div>
                      </div>
                    </div>
                  </div>
                  <el-button class="pro-btn-primary" @click="router.push('/service-mall/cloud-storage')">
                    {{ $tp('前往云存储服务') }}
                  </el-button>
                </div>

                <div v-else>
                  <div class="pro-toolbar">
                    <div class="pro-section-title">{{ $tp('RTMP / SRT 多路转推任务') }}</div>
                    <el-button class="pro-btn-primary" @click="openRestreamDialog()">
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
                    <el-table-column :label="$tp('操作')" min-width="310">
                      <template #default="{ row }">
                        <el-button link type="primary" :disabled="restreamBusy.has(row.id) || row.status === 'PUSHING'" @click="openRestreamDialog(row)">{{ $tp('编辑') }}</el-button>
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
                <div class="notice-banner" style="margin-bottom: 12px">
                  {{ $tp('展示当前模型名下已绑定设备（标注是否已关联视频适配器）；如需管理多路转推任务，请前往「To → 推流」。') }}
                </div>
                <el-table :data="workingDevices" class="pro-table">
                  <el-table-column prop="deviceName" :label="$tp('设备名称')" min-width="125" show-overflow-tooltip />
                  <el-table-column prop="deviceId" :label="$tp('设备通道 ID')" min-width="125" show-overflow-tooltip />
                  <el-table-column :label="$tp('视频源')" width="88">
                    <template #default="{ row }">
                      <span class="pro-status-pill" :class="row.externalAdapterRefJson ? 'is-green' : 'is-gray'">
                        {{ row.externalAdapterRefJson ? $tp('已关联') : $tp('未关联') }}
                      </span>
                    </template>
                  </el-table-column>
                  <el-table-column :label="$tp('媒体协议 / 来源')" min-width="140" show-overflow-tooltip>
                    <template #default="{ row }">
                      <span>{{ formatAdapterSummary(row) }}</span>
                    </template>
                  </el-table-column>
                  <el-table-column :label="$tp('在线状态')" width="82">
                    <template #default="{ row }">
                      <span class="pro-status-pill" :class="row.onlineStatus === 'ONLINE' ? 'is-green' : 'is-gray'">
                        {{ row.onlineStatus === 'ONLINE' ? $tp('在线') : $tp('离线') }}
                      </span>
                    </template>
                  </el-table-column>
                  <el-table-column :label="$tp('操作')" width="110" align="right" fixed="right">
                    <template #default="{ row }">
                      <el-tooltip :disabled="Boolean(row.externalAdapterRefJson)" :content="$tp('请先在设备管理中关联视频源后再打开播放器')" placement="top">
                        <span>
                          <el-button
                            link
                            type="primary"
                            :disabled="!row.externalAdapterRefJson"
                            @click="router.push(`/iot-devices/${encodeURIComponent(row.deviceId)}`)"
                          >
                            {{ $tp('打开播放器') }}
                          </el-button>
                        </span>
                      </el-tooltip>
                    </template>
                  </el-table-column>
                </el-table>
              </template>
            </template>
          </div>
        </div>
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
          :class="{ 'is-selected': mainProduct.iconUrl === preset.key }"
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
          <div>协议标签：<code>[H:+NVn:3] [S:,] [DEC[2]|AB] [S:,] [DEC[2]|AB] [TE:0D0A]</code> → 解析 <code>0x01A4 = 420</code></div>
          <div style="margin-top: 6px"><strong>例3：16进制整型+CRC16</strong> · 数据包：<code>[HEX] 55 00 01 19 02 BE 5D 35</code></div>
          <div>协议标签：<code>[HE:55 00] [DE[2]|AB] [DE[2]|AB] [CRC16]</code> → 解析 <code>0x0119 = 281</code>（末两字节为 CRC16）</div>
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
            <button type="button" class="pro-tag-chip" @click="selectBatchTemplate('data', 'DE[', '', '2]|AB', true)">[DE[长度]|字节序]</button>
            <button type="button" class="pro-tag-chip" @click="selectBatchTemplate('data', 'DEC[', '', '2]|AB', true)">[DEC[长度]|字节序]</button>
            <button type="button" class="pro-tag-chip" @click="selectBatchTemplate('data', 'DSF[', '', '4]|ABCD', true)">[DSF[长度]|字节序]</button>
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
        <el-descriptions-item :label="$tp('关联物模型字段数')">{{ viewMetaFieldCount(viewMetaDialog.card) }}</el-descriptions-item>
        <el-descriptions-item :label="$tp('编辑器默认分组')">{{ defaultViewKeys.includes(viewMetaDialog.card.key) ? $tp('是') : $tp('否') }}</el-descriptions-item>
        <template v-if="viewMetaDialog.card.key === 'detail'">
          <el-descriptions-item :label="$tp('设备基础信息字段')">
            {{ effectiveDetailSelection.baseFields.length }} / {{ DETAIL_BASE_FIELDS.length }}
            {{ effectiveDetailSelection.configured ? '' : `（${$tp('默认全选')}）` }}
          </el-descriptions-item>
          <el-descriptions-item :label="$tp('设备详情物模型属性')">
            {{ effectiveDetailSelection.properties.length }}
          </el-descriptions-item>
          <el-descriptions-item :label="$tp('设备管理操作行')">
            {{ $tp('固定保留') }}
          </el-descriptions-item>
        </template>
      </el-descriptions>
      <template #footer>
        <el-button
          v-if="viewMetaDialog.card?.key === 'detail'"
          class="pro-btn-soft"
          @click="viewMetaDialog.visible = false; openDetailViewConfigDialog()"
        >
          {{ $tp('配置显示字段') }}
        </el-button>
        <el-button class="pro-btn-confirm" @click="viewMetaDialog.visible = false">{{ $tp('关闭') }}</el-button>
      </template>
    </el-dialog>

    <DeviceDetailViewConfigDialog
      v-model="detailViewConfigVisible"
      :tsl="tsl"
      :product="workingProduct"
      :sample-device="detailPreviewSampleDevice"
      @apply="handleApplyDetailViewConfig"
    />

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
            <el-option label="JSON" value="JSON" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('读写权限')">
          <el-select v-model="propDialog.form.accessMode" style="width: 100%">
            <el-option :label="$tp('只读 (r)')" value="r" />
            <el-option :label="$tp('读写 (rw)')" value="rw" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="propDialog.form.dataType === 'ENUM'" :label="$tp('枚举映射')">
          <el-input v-model="propDialog.form.enumJson" type="textarea" :rows="3" placeholder='{"0":"关闭","1":"开启"}' />
        </el-form-item>
        <template v-if="numericTypes.has(propDialog.form.dataType)">
          <el-form-item :label="$tp('最小值')"><el-input-number v-model="propDialog.form.min" /></el-form-item>
          <el-form-item :label="$tp('最大值')"><el-input-number v-model="propDialog.form.max" /></el-form-item>
        </template>
        <el-form-item :label="$tp('单位')"><el-input v-model="propDialog.form.unit" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="propDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="savePropDialog">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Event Dialog -->
    <el-dialog
      v-model="eventDialog.visible"
      :title="eventDialog.editIndex >= 0 ? $tp('编辑事件') : $tp('新增事件')"
      width="min(580px, 92vw)"
      class="pro-dialog"
      align-center
      append-to-body
    >
      <el-form label-width="100px">
        <el-form-item :label="$tp('标识符')" required>
          <el-input
            v-model="eventDialog.form.identifier"
            maxlength="64"
            :placeholder="$tp('以字母开头，仅含字母、数字和下划线，如 high_temp_alarm')"
          />
        </el-form-item>
        <el-form-item :label="$tp('事件名称')" required>
          <el-input v-model="eventDialog.form.name" :placeholder="$tp('请输入事件名称')" />
        </el-form-item>
        <el-form-item :label="$tp('事件级别')">
          <el-select v-model="eventDialog.form.level" style="width: 100%">
            <el-option label="info" value="info" />
            <el-option label="alert" value="alert" />
            <el-option label="error" value="error" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('输出参数')">
          <div class="tsl-param-editor">
            <el-input
              v-model="eventDialog.form.outputParamsJson"
              type="textarea"
              :rows="5"
              class="tsl-json-textarea"
              :placeholder="EVENT_OUTPUT_PARAMS_EXAMPLE"
            />
            <div class="tsl-param-hint-row">
              <span class="hint-caption">
                {{ $tp('JSON 数组格式（留空或 [] 表示无参数），每项需含 identifier、name、dataType，未知字段自动保留。') }}
              </span>
              <el-button link type="primary" size="small" @click="eventDialog.form.outputParamsJson = EVENT_OUTPUT_PARAMS_EXAMPLE">
                {{ $tp('填入示例') }}
              </el-button>
            </div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="eventDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="saveEventDialog">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Service Dialog -->
    <el-dialog
      v-model="serviceDialog.visible"
      :title="serviceDialog.editIndex >= 0 ? $tp('编辑控制指令') : $tp('新增控制指令')"
      width="min(580px, 92vw)"
      class="pro-dialog"
      align-center
      append-to-body
    >
      <el-form label-width="100px">
        <el-form-item :label="$tp('指令标识')" required>
          <el-input
            v-model="serviceDialog.form.identifier"
            maxlength="64"
            :placeholder="$tp('以字母开头，仅含字母、数字和下划线，如 set_relay')"
          />
        </el-form-item>
        <el-form-item :label="$tp('指令名称')" required>
          <el-input v-model="serviceDialog.form.name" :placeholder="$tp('请输入指令名称')" />
        </el-form-item>
        <el-form-item :label="$tp('调用方式')">
          <el-select v-model="serviceDialog.form.callType" style="width: 100%">
            <el-option label="sync" value="sync" />
            <el-option label="async" value="async" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('输入参数')">
          <div class="tsl-param-editor">
            <el-input
              v-model="serviceDialog.form.inputParamsJson"
              type="textarea"
              :rows="4"
              class="tsl-json-textarea"
              :placeholder="SERVICE_INPUT_PARAMS_EXAMPLE"
            />
            <div class="tsl-param-hint-row">
              <span class="hint-caption">
                {{ $tp('JSON 数组格式（留空或 [] 表示无参数），每项需含 identifier、name、dataType，未知字段自动保留。') }}
              </span>
              <el-button link type="primary" size="small" @click="serviceDialog.form.inputParamsJson = SERVICE_INPUT_PARAMS_EXAMPLE">
                {{ $tp('填入示例') }}
              </el-button>
            </div>
          </div>
        </el-form-item>
        <el-form-item :label="$tp('输出参数')">
          <div class="tsl-param-editor">
            <el-input
              v-model="serviceDialog.form.outputParamsJson"
              type="textarea"
              :rows="4"
              class="tsl-json-textarea"
              :placeholder="SERVICE_OUTPUT_PARAMS_EXAMPLE"
            />
            <div class="tsl-param-hint-row">
              <span class="hint-caption">
                {{ $tp('JSON 数组格式（留空或 [] 表示无参数），每项需含 identifier、name、dataType，未知字段自动保留。') }}
              </span>
              <el-button link type="primary" size="small" @click="serviceDialog.form.outputParamsJson = SERVICE_OUTPUT_PARAMS_EXAMPLE">
                {{ $tp('填入示例') }}
              </el-button>
            </div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="serviceDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="saveServiceDialog">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Control Preview Jump-to-Device Picker Dialog -->
    <el-dialog
      v-model="controlTargetDialog.visible"
      :title="controlTargetDialog.kind === 'telemetry' ? $tp('选择设备查看历史趋势') : $tp('选择设备前往控制页')"
      width="min(500px, 92vw)"
      class="pro-dialog"
      align-center
      append-to-body
    >
      <div class="notice-banner" style="margin-bottom: 14px">
        {{ $tp('请选择已绑定的设备。打开详情不会向设备下发指令。') }}
      </div>
      <el-form label-width="96px">
        <el-form-item v-if="controlTargetDialog.kind !== 'telemetry'" :label="controlTargetDialog.kind === 'service' ? $tp('预览指令') : $tp('预览属性')">
          <div class="control-target-meta">
            <strong>{{ controlTargetDialog.targetName }}</strong>
            <code v-if="controlTargetDialog.targetIdentifier">{{ controlTargetDialog.targetIdentifier }}</code>
          </div>
        </el-form-item>
        <el-form-item :label="$tp('已绑定设备')" required>
          <el-select
            v-model="controlTargetDialog.selectedDeviceId"
            filterable
            style="width: 100%"
            :placeholder="$tp('请选择当前模型下已绑定设备')"
          >
            <el-option
              v-for="dev in boundModelDevices"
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
                <span class="pro-status-pill" :class="dev.onlineStatus === 'ONLINE' ? 'is-green' : 'is-gray'">
                  {{ dev.onlineStatus === 'ONLINE' ? $tp('在线') : $tp('离线') }}
                </span>
              </div>
            </el-option>
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="controlTargetDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="confirmJumpToDeviceControl">{{ controlTargetDialog.kind === 'telemetry' ? $tp('查看历史趋势') : $tp('前往设备控制页') }}</el-button>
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
          <el-select v-model="triggerDialog.form.identifier" style="width: 100%" @change="onTriggerIdentifierChange">
            <el-option v-for="p in tsl.properties" :key="p.identifier" :label="`${p.name} (${p.identifier}) · ${$tp(formatDataType(p.dataType))}`" :value="p.identifier" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('条件规则')">
          <div class="meta-row" style="width: 100%">
            <el-select v-model="triggerDialog.form.conditionOp" style="width: 220px">
              <el-option
                v-for="op in triggerOpMeta.operators"
                :key="op.value"
                :label="$tp(op.label)"
                :value="op.value"
              />
            </el-select>
            <template v-if="triggerOpMeta.inputKind === 'number'">
              <el-input-number v-model="triggerDialog.form.thresholdX" placeholder="X" />
              <template v-if="triggerDialog.form.conditionOp === 'OUT_OF_RANGE'">
                <span class="hint-caption">Y:</span>
                <el-input-number v-model="triggerDialog.form.thresholdY" placeholder="Y" />
              </template>
            </template>
            <el-select v-else-if="triggerOpMeta.inputKind === 'bool'" v-model="triggerDialog.form.thresholdValue" style="width: 180px" :placeholder="$tp('选择布尔值')">
              <el-option :label="$tp('开启 / true')" value="true" />
              <el-option :label="$tp('关闭 / false')" value="false" />
            </el-select>
            <el-select v-else-if="triggerOpMeta.inputKind === 'enum'" v-model="triggerDialog.form.thresholdValue" style="width: 210px" :placeholder="$tp('选择枚举值')">
              <el-option
                v-for="opt in triggerEnumOptions"
                :key="opt.value"
                :label="`${opt.label} (${opt.value})`"
                :value="opt.value"
              />
            </el-select>
            <el-input
              v-else
              v-model="triggerDialog.form.thresholdValue"
              style="flex: 1; min-width: 180px"
              :placeholder="$tp('请输入目标匹配文本')"
            />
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
          <div style="display: flex; flex-direction: column; gap: 6px; width: 100%">
            <el-checkbox-group v-model="triggerDialog.channels">
              <el-checkbox value="WEB_INBOX">{{ $tp('站内信（告警记录）') }}</el-checkbox>
              <el-checkbox
                v-for="ch in notificationChannels"
                :key="ch.id"
                :value="ch.id"
              >
                {{ ch.name }} ({{ $tp(formatNotifyChannel(ch.channelType)) }})
              </el-checkbox>
            </el-checkbox-group>
            <span v-if="!notificationChannels.length" class="hint-caption">
              {{ $tp('暂未配置外部通知渠道，可在') }}
              <el-button link type="primary" size="small" @click="router.push('/iot-scene-linkage')">{{ $tp('场景联动中心') }}</el-button>
              {{ $tp('添加企业微信 / 钉钉 / 邮件 / Webhook 渠道。') }}
            </span>
          </div>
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
            <div style="width: 100%; display: flex; flex-direction: column; gap: 6px">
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
              <div v-if="linkageServiceLoadError" class="dme-inline-warn">
                <span>{{ $tp('加载目标设备服务列表失败') }}：{{ linkageServiceLoadError }}</span>
                <el-button link type="primary" size="small" @click="onLinkageTargetChange(triggerDialog.form.linkageTargetDeviceId, true)">{{ $tp('重试') }}</el-button>
              </div>
            </div>
          </el-form-item>
          <el-form-item :label="$tp('联动参数 (JSON)')">
            <el-input
              v-model="triggerDialog.form.linkageParamsJson"
              type="textarea"
              :rows="2"
              placeholder='{}'
            />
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
        <el-table-column prop="triggeredAt" :label="$tp('报警时间')" width="170" />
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

        <el-form-item :label="$tp('目标设备范围')">
          <el-radio-group v-model="scheduleDialog.form.targetDeviceScope">
            <el-radio value="ALL_PRODUCT_DEVICES">{{ $tp('当前模型全部设备') }}</el-radio>
            <el-radio value="SPECIFIED_DEVICES">{{ $tp('仅指定设备') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="scheduleDialog.form.targetDeviceScope === 'SPECIFIED_DEVICES'" :label="$tp('指定设备')">
          <el-select v-model="scheduleDialog.targetDeviceIds" multiple filterable style="width: 100%" :placeholder="$tp('请选择要下发的设备')">
            <el-option v-for="d in workingDevices" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
          </el-select>
        </el-form-item>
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
      <div class="dme-pagination-bar">
        <el-pagination
          v-model:current-page="scheduleLogDrawer.pageNum"
          v-model:page-size="scheduleLogDrawer.pageSize"
          :total="scheduleLogDrawer.total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          small
          background
          @current-change="loadScheduleLogsPage"
          @size-change="() => loadScheduleLogsPage(1)"
        />
      </div>
    </el-drawer>

    <!-- Route Outbound Delivery Logs Drawer -->
    <el-drawer v-model="routeLogDrawer.visible" :title="$tp('转发路由投递日志')" size="72%" class="pro-drawer">
      <div class="pro-toolbar" style="margin-bottom: 12px; flex-wrap: wrap; gap: 10px">
        <div class="pro-toolbar-left" style="gap: 10px">
          <el-select v-model="routeLogDrawer.routeType" clearable :placeholder="$tp('全部路由类型')" style="width: 170px" @change="() => loadRouteLogsPage(1)">
            <el-option :label="$tp('外部数据库')" value="EXTERNAL_DB" />
            <el-option label="MQ" value="MQ" />
            <el-option label="API Webhook" value="API_WEBHOOK" />
            <el-option :label="$tp('OSS 文件归档')" value="OSS_FILE" />
          </el-select>
          <el-select v-model="routeLogDrawer.status" clearable :placeholder="$tp('全部状态')" style="width: 130px" @change="() => loadRouteLogsPage(1)">
            <el-option :label="$tp('成功')" value="SUCCESS" />
            <el-option :label="$tp('失败')" value="FAILED" />
          </el-select>
        </div>
        <el-button class="pro-btn-soft" size="small" :loading="routeLogDrawer.loading" @click="() => loadRouteLogsPage(routeLogDrawer.pageNum)">
          {{ $tp('刷新') }}
        </el-button>
      </div>
      <el-table v-loading="routeLogDrawer.loading" :data="routeLogDrawer.logs" class="pro-table">
        <el-table-column prop="routeType" :label="$tp('路由类型')" width="120" />
        <el-table-column prop="eventType" :label="$tp('事件类型')" width="110" />
        <el-table-column prop="deviceId" :label="$tp('设备ID')" width="130" show-overflow-tooltip />
        <el-table-column prop="targetSummary" :label="$tp('投递目标')" min-width="180" show-overflow-tooltip />
        <el-table-column :label="$tp('状态')" width="100">
          <template #default="{ row }">
            <el-tooltip :disabled="!row.errorMessage" :content="row.errorMessage" placement="top">
              <span class="pro-status-pill" :class="row.status === 'SUCCESS' ? 'is-green' : 'is-red'">
                {{ row.status === 'SUCCESS' ? $tp('成功') : $tp('失败') }}{{ row.httpStatus ? ` (${row.httpStatus})` : '' }}
              </span>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column prop="errorMessage" :label="$tp('错误详情')" min-width="160" show-overflow-tooltip />
        <el-table-column prop="deliveredAt" :label="$tp('投递时间')" width="165" />
        <el-table-column :label="$tp('操作')" width="88" align="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'FAILED'"
              link
              type="primary"
              size="small"
              :loading="routeLogDrawer.retryingId === row.id"
              @click="handleRetryRouteLog(row)"
            >
              {{ $tp('重试') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="dme-pagination-bar">
        <el-pagination
          v-model:current-page="routeLogDrawer.pageNum"
          v-model:page-size="routeLogDrawer.pageSize"
          :total="routeLogDrawer.total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          small
          background
          @current-change="loadRouteLogsPage"
          @size-change="() => loadRouteLogsPage(1)"
        />
      </div>
    </el-drawer>

    <!-- AI TSL Draft Preview & Diff Confirm Dialog -->
    <el-dialog
      v-model="aiTslPreviewDialog.visible"
      :title="$tp('AI 生成物模型草案预览与差异确认')"
      width="min(760px, 94vw)"
      class="pro-dialog"
      append-to-body
    >
      <div v-if="aiTslPreviewDialog.summary" class="notice-banner" style="margin-bottom: 12px">
        {{ aiTslPreviewDialog.summary }}
      </div>
      <div class="dme-diff-summary">
        <span class="pro-status-pill is-green">{{ $tp('新增属性') }} +{{ aiTslPreviewDialog.diff?.properties?.added?.length || 0 }}</span>
        <span class="pro-status-pill is-blue">{{ $tp('变更属性') }} ~{{ aiTslPreviewDialog.diff?.properties?.modified?.length || 0 }}</span>
        <span class="pro-status-pill is-red">{{ $tp('移除属性') }} -{{ aiTslPreviewDialog.diff?.properties?.removed?.length || 0 }}</span>
        <span class="pro-status-pill is-green">{{ $tp('新增事件') }} +{{ aiTslPreviewDialog.diff?.events?.added?.length || 0 }}</span>
        <span class="pro-status-pill is-green">{{ $tp('新增指令') }} +{{ aiTslPreviewDialog.diff?.services?.added?.length || 0 }}</span>
      </div>
      <div class="dme-diff-lists">
        <div v-for="sec in aiTslDiffSections" :key="sec.key" class="dme-diff-section">
          <div class="pro-section-title" style="margin-bottom: 6px; font-size: 13px">{{ $tp(sec.label) }}</div>
          <div v-if="!sec.added.length && !sec.modified.length && !sec.removed.length" class="hint-caption">{{ $tp('无变更') }}</div>
          <div v-else class="dme-diff-items">
            <div v-for="item in sec.added" :key="`add-${sec.key}-${item.identifier}`" class="dme-diff-row is-add">
              + {{ item.name || item.identifier }} (<code>{{ item.identifier }}</code>)
            </div>
            <div v-for="pair in sec.modified" :key="`mod-${sec.key}-${pair.after.identifier}`" class="dme-diff-row is-mod">
              ~ {{ pair.after.name || pair.after.identifier }} (<code>{{ pair.after.identifier }}</code>)
            </div>
            <div v-for="item in sec.removed" :key="`rem-${sec.key}-${item.identifier}`" class="dme-diff-row is-rem">
              - {{ item.name || item.identifier }} (<code>{{ item.identifier }}</code>)
            </div>
          </div>
        </div>
      </div>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="discardAiTslPreview">{{ $tp('放弃草案') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="savingDraft" @click="confirmApplyAiTslPreview">
          {{ $tp('确认写入草稿') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- Webhook Dialog -->
    <el-dialog v-model="webhookDialog.visible" :title="webhookDialog.id ? $tp('编辑 API Webhook 转发') : $tp('新增 API Webhook 转发')" width="480px" class="pro-dialog" append-to-body>
      <el-form label-width="100px">
        <el-form-item :label="$tp('规则名称')" required><el-input v-model="webhookDialog.name" /></el-form-item>
        <el-form-item label="URL" required><el-input v-model="webhookDialog.url" placeholder="https://example.com/hook" /></el-form-item>
        <el-form-item :label="$tp('签名密钥')"><el-input v-model="webhookDialog.secret" show-password :placeholder="$tp('可选：留空保持原密钥')" /></el-form-item>
        <el-form-item :label="$tp('启用规则')"><el-switch v-model="webhookDialog.enabled" :active-value="1" :inactive-value="0" /></el-form-item>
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
        <el-form-item :label="$tp('启用规则')"><el-switch v-model="ossRouteDialog.enabled" :active-value="1" :inactive-value="0" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="ossRouteDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="submitOssRoute">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Sandbox Codec Dialog -->
    <el-dialog
      v-model="codecDialog.visible"
      :title="codecDialog.form.id ? $tp('编辑解释器') : $tp('新建解释器')"
      :width="codecDialogWidth"
      class="pro-dialog dme-codec-dialog"
      align-center
      append-to-body
      :close-on-click-modal="false"
      destroy-on-close
    >
      <el-form label-width="96px" class="dme-codec-form">
        <el-alert v-if="codecDialog.plazaSelected?.verifyStatus === 'TEMPLATE'" type="warning" show-icon :closable="false"
          :title="$tp('参考模板脚本：请根据真机协议帧调整后再启用')" />
        <el-form-item :label="$tp('解释器名称')" required>
          <el-input
            v-model="codecDialog.form.name"
            :placeholder="$tp('输入解释器名称')"
            maxlength="128"
            class="dme-codec-name-input"
          />
        </el-form-item>

        <el-form-item :label="$tp('解释器')" class="dme-codec-mode-item">
          <div class="dme-codec-mode-bar">
            <el-radio-group v-model="codecDialog.mode">
              <el-radio value="online">{{ $tp('在线编辑') }}</el-radio>
              <el-radio value="upload">{{ $tp('上传脚本文件') }}</el-radio>
              <el-radio value="plaza">{{ $tp('开发广场') }}</el-radio>
            </el-radio-group>
            <el-button
              link
              size="small"
              class="dme-codec-adv-btn"
              @click="codecDialog.showAdvanced = !codecDialog.showAdvanced"
            >
              {{ codecDialog.showAdvanced ? $tp('收起高级选项') : $tp('高级选项') }} {{ codecDialog.showAdvanced ? '▴' : '▾' }}
            </el-button>
          </div>

          <div v-if="codecDialog.showAdvanced" class="dme-codec-advanced-panel">
            <div class="dme-codec-adv-grid">
              <div class="dme-codec-adv-field">
                <span class="dme-codec-adv-label">{{ $tp('编解码方向') }}</span>
                <el-radio-group v-model="codecDialog.form.direction" size="small">
                  <el-radio-button value="UPLINK">{{ $tp('上行') }}</el-radio-button>
                  <el-radio-button value="DOWNLINK">{{ $tp('下行') }}</el-radio-button>
                  <el-radio-button value="BOTH">{{ $tp('双向') }}</el-radio-button>
                </el-radio-group>
              </div>
              <div class="dme-codec-adv-field">
                <span class="dme-codec-adv-label">{{ $tp('编解码类型') }}</span>
                <el-select v-model="codecDialog.form.codecType" size="small" style="width: 220px">
                  <el-option :label="$tp('Lua 沙箱脚本')" value="SANDBOX_SCRIPT" />
                  <el-option :label="$tp('JSONPath 映射')" value="JSONPATH" />
                  <el-option :label="$tp('协议标签规则')" value="TAG_RULE" />
                </el-select>
              </div>
            </div>
            <div class="dme-codec-adv-mapping">
              <span class="dme-codec-adv-label">{{ $tp('字段映射与缩放 JSON') }}</span>
              <el-input
                v-model="codecDialog.form.mappingJson"
                type="textarea"
                :rows="2"
                placeholder='{"field0":{"identifier":"temperature","scale":0.1},"field1":{"identifier":"humidity","scale":0.1}}'
              />
            </div>
          </div>

          <!-- Strictly mutually exclusive mode bodies -->
          <div class="dme-codec-stage">
            <IotLuaVisualEditor
              v-if="codecDialog.visible && codecDialog.mode === 'online'"
              embedded
              v-model="codecDialog.form.scriptContent"
              v-model:view-mode="codecDialog.editorView"
              v-model:direction="codecDialog.form.direction"
              v-model:mapping-json="codecDialog.form.mappingJson"
              :product-id="activeWorkingProductId"
              :tsl-properties="tsl.properties || []"
              :tsl-services="tsl.services || []"
              :is-starter-script="codecDialog.isStarterScript"
              :sample-hint="codecDialog.sampleHint"
              @preset-applied="onCodecDialogPresetApplied"
            />

            <div
              v-else-if="codecDialog.mode === 'upload'"
              class="dme-codec-upload-stage"
            >
              <div
                class="codec-dropzone dme-codec-dropzone-lg"
                @click="triggerCodecFileUpload"
                @dragover.prevent
                @drop.prevent="onCodecFileDropped"
              >
                <el-icon :size="30" color="#2468f2"><UploadFilled /></el-icon>
                <span class="dme-upload-title">{{ $tp('点击选择或拖拽脚本文件到此处') }}</span>
                <span class="dme-upload-sub">{{ $tp('仅支持 UTF-8 文本规则（.lua / .js / .json / .txt），禁止原生驱动') }}</span>
              </div>
              <input
                ref="codecFileInputRef"
                type="file"
                accept=".lua,.js,.json,.txt"
                style="display: none"
                @change="onCodecFileSelected"
              />
              <div v-if="codecDialog.uploadedFile" class="dme-codec-uploaded-card">
                <div class="dme-uploaded-info">
                  <el-icon color="#2468f2"><Document /></el-icon>
                  <strong>{{ codecDialog.uploadedFile.name }}</strong>
                  <span class="pro-sub-text">{{ codecDialog.uploadedFile.size }} · {{ codecDialog.uploadedFile.lines }} {{ $tp('行') }}</span>
                  <span class="pro-status-pill is-green">{{ $tp('已载入') }}</span>
                </div>
                <div class="dme-uploaded-ops">
                  <el-button link type="primary" size="small" @click="triggerCodecFileUpload">
                    {{ $tp('重新上传') }}
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    size="small"
                    @click="codecDialog.mode = 'online'; codecDialog.editorView = 'code'"
                  >
                    {{ $tp('切到在线编辑查看') }}
                  </el-button>
                </div>
              </div>
            </div>

            <div
              v-else-if="codecDialog.visible && codecDialog.mode === 'plaza'"
              class="dme-codec-plaza-stage"
            >
              <IotPlazaParserPicker
                :key="workingProduct.id"
                embedded
                :prefer-thing-model-uid="workingProduct.sourceDeploymentUid"
                @select="onPlazaParserSelected"
                @busy="codecDialog.selecting = $event"
              />
              <div v-if="codecDialog.plazaSelected" class="dme-codec-plaza-footer">
                <span class="pro-sub-text">
                  {{ $tp('当前选用') }}：{{ codecDialog.plazaSelected.name }} (v{{ String(codecDialog.plazaSelected.version || '').replace(/^v/i, '') }})
                </span>
                <el-button
                  link
                  type="primary"
                  size="small"
                  @click="codecDialog.mode = 'online'; codecDialog.editorView = 'code'"
                >
                  {{ $tp('切到在线编辑微调') }}
                </el-button>
              </div>
            </div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel dme-codec-footer-btn" @click="codecDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm dme-codec-footer-btn" :loading="codecDialog.saving" :disabled="codecDialog.selecting" @click="submitCodec">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Development Plaza Protocol Parser Picker Dialog (from Protocol Tags tab) -->
    <el-dialog
      v-model="plazaProtoPickerDialog.visible"
      :title="$tp('从开发广场引入协议解析器')"
      width="min(1220px, 94vw)"
      class="pro-dialog"
      align-center
      append-to-body
      destroy-on-close
      :close-on-click-modal="!plazaProtoPickerDialog.busy"
      :close-on-press-escape="!plazaProtoPickerDialog.busy"
      :show-close="!plazaProtoPickerDialog.busy"
    >
      <IotPlazaParserPicker
        :key="workingProduct.id"
        :prefer-thing-model-uid="workingProduct.sourceDeploymentUid"
        @select="onProtoTagPlazaPickerSelect"
        @busy="plazaProtoPickerDialog.busy = $event"
      />
      <template #footer>
        <el-button
          class="pro-btn-cancel"
          :disabled="plazaProtoPickerDialog.busy"
          @click="plazaProtoPickerDialog.visible = false"
        >
          {{ $tp('关闭') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- Protocol Connection Config Dialog (Modbus/SNMP/TCP/UDP/CoAP only) -->
    <el-dialog
      v-model="protocolConnectDialogVisible"
      :title="$tp('采集连接配置')"
      width="min(980px, 94vw)"
      class="pro-dialog"
      align-center
      append-to-body
      destroy-on-close
    >
      <IotProtocolConnectionPanel
        :prefer-thing-model-uid="workingProduct.sourceDeploymentUid || workingProduct.sourceTemplateUid"
        :product-id="activeWorkingProductId"
        :canonical-protocol="selectedCanonicalProtocol"
        :model-protocol-type="workingProduct.protocolType"
        :devices="workingDevices"
        :codecs="codecs"
        :tsl-properties="tsl.properties || []"
        @open-doc="() => { protocolConnectDialogVisible = false; openDocForSelectedProtocol() }"
      />
    </el-dialog>

    <!-- Restream Dialog -->
    <el-dialog v-model="restreamDialog.visible" :title="restreamDialog.id ? $tp('编辑多路转推任务') : $tp('新增多路转推目标')" width="500px" class="pro-dialog" append-to-body @closed="resetRestreamDialogForm">
      <el-form label-width="100px">
        <el-form-item :label="$tp('任务名称')" required><el-input v-model.trim="restreamDialog.name" /></el-form-item>
        <el-form-item :label="$tp('源流地址')" required><el-input v-model.trim="restreamDialog.sourceStreamUrl" :placeholder="$tp('例如：rtsp://192.168.1.100:554/stream1')" /></el-form-item>
        <el-form-item :label="$tp('RTMP/SRT 地址')" required><el-input v-model.trim="restreamDialog.url" placeholder="rtmp://live.example.com/app/stream" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="restreamDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="restreamDialog.saving" @click="submitRestream">{{ $tp('确定') }}</el-button>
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
          <div class="notice-banner" style="margin-bottom: 12px">
            {{ $tp('MQTT 转发为平台向外部 Broker 出站推送（非设备接入）；主题支持 ${deviceId} 与 ${productKey} 占位符。') }}
          </div>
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
              <div style="display: flex; align-items: center; gap: 6px">
                <el-switch v-model="dbDialog.form.useSsl" />
                <el-tooltip :content="$tp(dbSslHintText)" placement="top">
                  <span class="hint-caption" style="cursor: help">?</span>
                </el-tooltip>
              </div>
            </el-form-item>
            <el-form-item :label="$tp('启用状态')">
              <el-switch v-model="dbDialog.form.enabled" :active-value="1" :inactive-value="0" />
            </el-form-item>
          </div>
        </div>
        <el-form-item v-if="dbDialog.form.dbType === 'SQLSERVER' && dbDialog.form.useSsl" :label="$tp('忽略证书校验')">
          <div style="display: flex; align-items: center; gap: 10px">
            <el-switch v-model="dbDialog.form.trustServerCertificate" />
            <span class="hint-caption">{{ $tp('仅建议内网自签证书使用；生产环境请保持关闭') }}</span>
          </div>
        </el-form-item>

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
        :type="dbDialog.testResult.ok ? (dbDialog.testResult.missingColumns?.length ? 'warning' : 'success') : 'error'"
        show-icon
        :closable="false"
        :title="dbDialog.testResult.ok
          ? `${dbDialog.testResult.message} (${dbDialog.testResult.latencyMs || 1} ms)`
          : dbDialog.testResult.message"
        :description="dbDialog.testResult.sslSemantics || (dbDialog.testResult.missingColumns?.length ? `${$tp('缺少列')}: ${dbDialog.testResult.missingColumns.join(', ')}` : '')"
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

    <!-- Northbound Open API App Create / Edit Dialog -->
    <el-dialog
      v-model="northboundDialog.visible"
      :title="northboundDialog.form.id ? $tp('编辑开放平台凭证') : $tp('创建开放平台凭证')"
      width="560px"
      class="pro-dialog"
      append-to-body
    >
      <el-form label-width="115px">
        <el-form-item :label="$tp('应用名称')" required>
          <el-input v-model="northboundDialog.form.appName" :placeholder="$tp('例如：智慧楼宇第三方系统')" />
        </el-form-item>
        <el-form-item :label="$tp('权限作用域')">
          <el-checkbox-group v-model="northboundDialog.scopes">
            <el-checkbox value="iot:product:read">iot:product:read</el-checkbox>
            <el-checkbox value="iot:device:read">iot:device:read</el-checkbox>
            <el-checkbox value="iot:telemetry:read">iot:telemetry:read</el-checkbox>
            <el-checkbox value="iot:telemetry:write">iot:telemetry:write</el-checkbox>
            <el-checkbox value="iot:command:write">iot:command:write</el-checkbox>
          </el-checkbox-group>
        </el-form-item>
        <el-form-item :label="$tp('限流 (QPS)')">
          <el-input-number v-model="northboundDialog.form.rateLimitQps" :min="1" :max="1000" />
        </el-form-item>
        <el-form-item :label="$tp('启用状态')">
          <el-switch v-model="northboundDialog.form.enabled" :active-value="1" :inactive-value="0" />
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

    <el-dialog
      v-model="addSubModelDialog.visible"
      :title="addSubModelDialog.mode === 'template' ? $tp('开发广场子设备库') : $tp('添加子设备')"
      :width="addSubModelDialog.mode === 'template' ? 'min(1240px, 94vw)' : 'min(540px, 92vw)'"
      class="pro-dialog"
      align-center
      append-to-body
      :close-on-click-modal="!addSubModelDialog.saving"
      :close-on-press-escape="!addSubModelDialog.saving"
      :show-close="!addSubModelDialog.saving"
      @close="onAddSubModelDialogClose"
    >
      <div class="sub-model-mode-bar">
        <div class="pro-pill-group">
          <button
            type="button"
            class="pro-pill-item"
            :class="{ 'is-active-filter': addSubModelDialog.mode === 'template' }"
            @click="switchAddSubModelMode('template')"
          >
            {{ $tp('开发广场子设备库') }}
          </button>
          <span class="pro-pill-divider" />
          <button
            type="button"
            class="pro-pill-item"
            :class="{ 'is-active-filter': addSubModelDialog.mode === 'attach' }"
            @click="switchAddSubModelMode('attach')"
          >
            {{ $tp('关联已有物模型') }}
          </button>
          <span class="pro-pill-divider" />
          <button
            type="button"
            class="pro-pill-item"
            :class="{ 'is-active-filter': addSubModelDialog.mode === 'create' }"
            @click="switchAddSubModelMode('create')"
          >
            {{ $tp('新建子设备模型') }}
          </button>
        </div>
      </div>

      <IotTemplateLibraryPanel
        v-if="addSubModelDialog.mode === 'template'"
        ref="subTemplatePanelRef"
        node-scope="SUB_DEVICE"
        :parent-product-id="productId"
        compact
        @attached="onSubModelAttachedFromTemplate"
        @busy-change="addSubModelDialog.saving = $event"
      />

      <el-form v-else-if="addSubModelDialog.mode === 'attach'" label-width="110px">
        <el-form-item :label="$tp('选择物模型')" required>
          <el-select
            v-model="addSubModelDialog.selectedSubProductId"
            filterable
            clearable
            style="width: 100%"
            :loading="addSubModelDialog.loadingOptions"
            :placeholder="$tp('搜索要关联的子设备物模型')"
          >
            <el-option
              v-for="item in attachableSubModelOptions"
              :key="item.id"
              :label="`${item.name} (${item.productKey})`"
              :value="item.id"
            >
              <div class="biz-opt-row">
                <span class="biz-opt-name">{{ item.name }}</span>
                <span class="pro-status-pill is-blue" style="margin-left: auto; font-size: 11px">{{ $tp(formatNodeType(item.nodeType)) }}</span>
                <span class="biz-opt-id">{{ item.productKey }}</span>
              </div>
            </el-option>
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('显示名称')">
          <el-input
            v-model.trim="addSubModelDialog.displayAlias"
            maxlength="128"
            :placeholder="$tp('选填，默认使用所选物模型名称')"
          />
        </el-form-item>
      </el-form>

      <el-form v-else label-width="110px">
        <el-form-item :label="$tp('子设备模型名称')" required>
          <el-input
            v-model.trim="addSubModelDialog.createForm.name"
            maxlength="128"
            :placeholder="$tp('例如：打印机 / 投影仪 / RS485温湿度探头')"
          />
        </el-form-item>
        <el-form-item :label="$tp('接入协议')">
          <el-select v-model="addSubModelDialog.createForm.protocolType" style="width: 100%">
            <el-option
              v-for="opt in subProtocolOptions"
              :key="opt.value"
              :label="$tp(opt.label)"
              :value="opt.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('显示名称')">
          <el-input
            v-model.trim="addSubModelDialog.createForm.displayAlias"
            maxlength="128"
            :placeholder="$tp('选填，默认使用子设备模型名称')"
          />
        </el-form-item>
        <el-form-item :label="$tp('简介')">
          <el-input
            v-model="addSubModelDialog.createForm.description"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            :placeholder="$tp('选填，说明该子设备的用途或协议特征')"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button class="pro-btn-cancel" :disabled="addSubModelDialog.saving" @click="addSubModelDialog.visible = false">
          {{ addSubModelDialog.mode === 'template' ? $tp('关闭') : $tp('取消') }}
        </el-button>
        <el-button
          v-if="addSubModelDialog.mode !== 'template'"
          class="pro-btn-confirm"
          :loading="addSubModelDialog.saving"
          @click="submitAddSubModel"
        >
          {{ $tp('确定') }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="subModelMoreDialog.visible"
      :title="$tp('全部子设备模型')"
      width="780px"
      class="pro-dialog"
      append-to-body
    >
      <div class="pro-toolbar" style="margin-bottom: 12px">
        <el-input
          v-model="subModelMoreDialog.keyword"
          class="pro-search-pill"
          clearable
          :placeholder="$tp('搜索子设备名称 / ProductKey')"
          style="max-width: 300px"
        >
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <el-button class="pro-btn-primary" size="small" @click="subModelMoreDialog.visible = false; openAddSubModelDialog()">
          <el-icon><Plus /></el-icon>
          <span>{{ $tp('添加子设备') }}</span>
        </el-button>
      </div>
      <el-table :data="filteredAllSubModels" class="pro-table" max-height="420">
        <el-table-column :label="$tp('显示名称')" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">
            <strong>{{ resolveSubModelLabel(row) }}</strong>
          </template>
        </el-table-column>
        <el-table-column :label="$tp('子设备物模型')" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="pro-two-line">
              <span class="pro-primary-text">{{ row.subProduct?.name || row.subProductId }}</span>
              <span class="pro-sub-text">{{ row.subProduct?.productKey || '-' }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column :label="$tp('接入协议')" width="130">
          <template #default="{ row }">
            <span class="pro-status-pill is-blue">{{ $tp(formatProtocol(row.subProduct?.protocolType)) }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="$tp('操作')" width="180" align="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="subModelMoreDialog.visible = false; requestSwitchDevice(row.subProductId)">
              {{ $tp('切换编辑') }}
            </el-button>
            <el-button link type="danger" size="small" @click="handleDetachSubModel(row)">
              {{ $tp('移除关联') }}
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :description="$tp('暂未关联子设备模型')" :image-size="48" />
        </template>
      </el-table>
    </el-dialog>

  </div>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import IotLuaVisualEditor from '@/components/IotLuaVisualEditor.vue'
import IotProtocolConnectionPanel from '@/components/IotProtocolConnectionPanel.vue'
import DeviceDetailViewConfigDialog from './DeviceDetailViewConfigDialog.vue'
import { DETAIL_BASE_FIELDS } from '@/utils/deviceDetailView.mjs'
import {
  DEFAULT_EDITOR_VIEW_KEYS,
  applyDetailViewConfig,
  buildEditorSchemaViews,
  buildSchemaViewExportPayload,
  cloneTslSnapshot,
  createEmptyTsl,
  getEditorDefaultViewKeys,
  mergeAiGeneratedTsl,
  normalizeTslDocument,
  reconcileViewConfigOnPropertyDelete,
  reconcileViewConfigOnPropertyRename,
  resolveEffectiveDetailSelection,
  resolveModelStatus,
  toggleEditorDefaultViewKey
} from './deviceModelViewConfig.mjs'
import {
  buildMainDetailSnapshot,
  buildWorkingModelSnapshot,
  computeVisibleSubModelChips,
  filterAttachableSubModels,
  isMainDetailDirty,
  isWorkingModelDirty,
  normalizeEditorTab,
  resolveActiveBizTarget,
  resolveSubModelLabel
} from '@/utils/bizSubModelStrip.mjs'
import { isSafeCodecText, readCodecText } from '@/utils/iotGateway.mjs'
import {
  compileProtoTagsPreviewLua,
  createDefaultLuaBuilderState,
  generateLuaFromBlocks,
  isLuaCodecScript
} from '@/utils/iotLuaBuilder.mjs'
import {
  analyzeIdentifierReferences,
  buildDefaultDryRunMapping,
  computeTslDiff,
  resolveTriggerOperatorsForType
} from '@/utils/iotModelAuditHelpers.mjs'
import {
  Aim,
  ArrowDown,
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
  attachIotProductSubModel,
  createAndAttachIotProductSubModel,
  createIotRestream,
  updateIotRestream,
  startIotRestream,
  stopIotRestream,
  syncIotRestream,
  deleteIotCodec,
  deleteIotProductFile,
  issueIotSignedUploadToken,
  simulateIotMqttAttachment,
  deleteIotRestream,
  deleteIotRoute,
  deleteIotSchedule,
  deleteIotTrigger,
  deleteOpenApp,
  detachIotProductSubModel,
  createOpenApp,
  compileIotCodecToLua,
  dryRunIotCodec,
  generateIotModelDescriptionWithOortCloud,
  generateIotTslWithOortCloud,
  getIotIntegrationDoc,
  getIotDeviceShadow,
  getIotProductTsl,
  getIotVideoIntegration,
  getPlazaParserDetail,
  listIotAlarmLogs,
  listIotCodecs,
  listIotDevices,
  listIotProductFilesPage,
  listIotProductSubModels,
  listIotProducts,
  listIotReferencedTriggers,
  listIotRouteLogs,
  listIotRoutes,
  listNotificationChannels,
  listOpenApps,
  listPlazaParsers,
  recommendIotProductIconWithOortCloud,
  retryIotRouteLog,
  rotateOpenAppSecret,
  testOpenAppLive,
  toggleOpenAppSubscription,
  updateOpenApp,
  uploadIotProductFile,
  uploadIotProductMedia,
  listIotScheduleLogsPage,
  listIotSchedules,
  listIotTraits,
  listIotTriggers,
  publishIotProductTsl,
  registerIotDevice,
  runIotScheduleNow,
  saveIotCodec,
  saveIotProductTsl,
  saveIotRoute,
  saveIotSchedule,
  saveIotTrigger,
  simulateIotFeed,
  testIotRouteConnection,
  updateIotProduct
} from '@/api/proIot'
import {
  countCodecLines,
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
  formatMqType,
  formatNodeType,
  formatNotifyChannel,
  formatProtocol,
  formatTraitLabel,
  getAllowedProtocolOptions,
  getProtocolDownlinkCapabilities,
  summarizeCodecScript,
  mapCanonicalToSidebarProtocol,
  mapSidebarProtocolToCanonical,
  normalizeProtocolValue
} from '@/utils/proLabels'
import {
  CANONICAL_MODEL_ICONS,
  isImageMediaUrl,
  resolveModelIconMeta,
  resolveModelMediaUrl
} from '@/utils/proModelIcons'
import CommonExpressions from '@/components/commonExpressions.vue'
import IotTemplateLibraryPanel from './IotTemplateLibraryPanel.vue'
import IotPlazaParserPicker from './IotPlazaParserPicker.vue'
import { matchesPlazaKind } from '@/utils/iotTemplateLibrary.mjs'
import { translatePhrase as tp } from '@/i18n'
import {
  buildTagRuleCodecPayload,
  classifyPlazaParserImport,
  filterSavedTagRuleCodecs,
  findOverlappingActiveUplinkCodec,
  hydrateSavedTagRuleCodec,
  isTagRuleCodec,
  partitionPlazaParsers,
  unwrapTagRuleScript
} from '@/utils/iotProtoTagRule.mjs'
import { DEFAULT_COLLAPSE_LIMITS, computeCollapsibleSlice } from '@/utils/iotTableCollapse.mjs'

defineOptions({ name: 'DeviceModelEditor' })

const route = useRoute()
const router = useRouter()
const productId = computed(() => String(route.params.id || ''))

const editorTabs = [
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

const ICON_COMP_MAP = {
  'video-camera': VideoCamera,
  aim: Aim,
  odometer: Odometer,
  connection: Connection,
  'switch-button': SwitchButton,
  cpu: Cpu,
  monitor: Monitor,
  grid: Grid
}

const iconPresets = CANONICAL_MODEL_ICONS.map(item => ({
  key: item.key,
  label: item.label,
  comp: ICON_COMP_MAP[item.iconName] || Cpu
}))

const loading = ref(false)
const loadedProductId = ref('')
const loadError = ref('')
const loadedWorkingProductId = ref('')
const workingLoadError = ref('')
const workingLoadErrors = reactive({
  devices: '',
  codecs: '',
  triggers: '',
  schedules: '',
  routes: '',
  openApps: '',
  files: '',
  video: ''
})
const shadowViewMode = ref('blueprint')
const shadowLive = reactive({ deviceId: '', loading: false, error: '', data: null })
const savingDraft = ref(false)
const publishing = ref(false)
const savingInfo = ref(false)
let loadSeq = 0
let workingLoadSeq = 0
let persistOpSeq = 0
let aiOpSeq = 0
const activeTab = ref('tsl')
const detailsExpanded = ref(false)
const traitsExpanded = ref(false)
const propsTableExpanded = ref(false)
const eventsTableExpanded = ref(false)
const shadowPropsExpanded = ref(false)
const servicesTableExpanded = ref(false)
const activeSubProductId = ref('')
const workingSwitching = ref(false)
const bizBucketsLoading = ref(false)
const videoLoading = ref(false)
const subModels = ref([])
const allProductsForSub = ref([])
const mainDetailBaseline = ref('')
const workingBaseline = ref('')
const bizChannel = ref('record')
const recordStage = ref('from')
const fileStage = ref('from')
const avStage = ref('from')
const recordFromSubTab = ref('codec')
const protocolConnectDialogVisible = ref(false)
const toSubTab = ref('triggers')
const avToSubTab = ref('cascade')
const selectedProtocol = ref('mqtt')
const feedFreqPopoverVisible = ref(false)
const feedIntervalSeconds = ref(0)
let feedTimerId = null

const mainProduct = ref({})
const workingProduct = ref({})
const currentModel = ref(null)
const coverImages = ref([])
const detailUndoStack = ref([])
const detailRedoStack = ref([])
const detailPreviewMode = ref(false)
const detailHtmlInputRef = ref(null)
const aiRecommendingIcon = ref(false)
let lastDetailCommittedText = ''
let detailInputDebounceTimer = null
let detailSummarySeq = 0
const notificationChannels = ref([])
const fileRecords = ref([])
const fileRecordsTotal = ref(0)
const fileRecordsPageNum = ref(1)
const fileRecordsPageSize = ref(20)
const fileRecordsLoading = ref(false)
const fileUploading = ref(false)
const fileFeedResult = ref(null)
const fileFeedExpectedSha256 = ref('')
const realFileInputRef = ref(null)
const quickValidateFileInputRef = ref(null)
const mqttAttachmentInputRef = ref(null)
const mqttAttachmentForm = reactive({
  eventIdentifier: 'alarm_snapshot'
})
const signedTokenForm = reactive({
  ttlSeconds: 900,
  issuing: false,
  result: null
})
const docLoading = ref(false)
const docLoadError = ref('')
const fileUploadForm = reactive({
  deviceId: '',
  allowedExtensions: '',
  maxSizeMb: 50,
  validateOnly: false
})
const openAppTestLoadingId = ref('')
const openAppTestResult = ref(null)
const browserOrigin = computed(() => (typeof window !== 'undefined' && window.location?.origin ? window.location.origin : 'https://<host>'))
const defaultViewKeys = ref([...DEFAULT_EDITOR_VIEW_KEYS])
const detailViewConfigVisible = ref(false)
const coverInputRef = ref(null)
const iconInputRef = ref(null)
const codecFileInputRef = ref(null)

const tsl = ref(createEmptyTsl())
const allTraits = ref([])
const selectedTraits = ref([])
const propKeyword = ref('')
const selectedPropRows = ref([])

const workingDevices = ref([])
const allTenantDevices = ref([])
const activeWorkingProductId = computed(() => resolveActiveBizTarget(productId.value, activeSubProductId.value))
const isEditingSubModel = computed(() => Boolean(activeSubProductId.value))
const activeSubLink = computed(() =>
  subModels.value.find(item => item.subProductId === activeSubProductId.value) || null
)
const activeSubLabel = computed(() =>
  resolveSubModelLabel(activeSubLink.value) || workingProduct.value?.name || activeSubProductId.value
)
const isMainDetailsDirty = computed(() =>
  isMainDetailDirty(mainDetailBaseline.value, mainProduct.value, coverImages.value)
)
const hasUnsavedWorkingChanges = computed(() =>
  isWorkingModelDirty(workingBaseline.value, tsl.value, selectedTraits.value)
)
const editProtocolOptions = computed(() => getAllowedProtocolOptions(mainProduct.value?.nodeType))
const subProtocolOptions = computed(() => getAllowedProtocolOptions('SUB_DEVICE'))
const protocolDownlinkCap = computed(() => getProtocolDownlinkCapabilities(workingProduct.value?.protocolType))
const isGatewayProtocolModel = computed(() =>
  ['MODBUS', 'MODBUS_TCP', 'MODBUS_RTU', 'TCP', 'TCP_RAW', 'TCP_JSON', 'UDP', 'COAP', 'SNMP']
    .includes(String(workingProduct.value?.protocolType || '').toUpperCase())
)
const activeOssConfigKey = computed(() => {
  const enabled = (routes.value || []).filter(r => r.routeType === 'OSS_FILE' && Number(r.enabled) !== 0)
  if (!enabled.length) return 'default'
  return parseRouteConfig(enabled[0].configJson).ossConfigKey || 'default'
})
const visibleChipState = computed(() => computeVisibleSubModelChips(subModels.value, activeSubProductId.value, 6))
const visibleSubModelChips = computed(() => visibleChipState.value.visibleChips)
const hasMoreSubModels = computed(() => visibleChipState.value.hasMore)
const attachableSubModelOptions = computed(() =>
  filterAttachableSubModels(allProductsForSub.value, productId.value, subModels.value)
)
const subTemplatePanelRef = ref(null)
const addSubModelDialog = reactive({
  visible: false,
  mode: 'template',
  loadingOptions: false,
  saving: false,
  selectedSubProductId: '',
  displayAlias: '',
  createForm: {
    name: '',
    protocolType: 'VLS_MQTT_V3',
    displayAlias: '',
    description: ''
  }
})
const subModelMoreDialog = reactive({
  visible: false,
  keyword: ''
})
const filteredAllSubModels = computed(() => {
  const kw = String(subModelMoreDialog.keyword || '').trim().toLowerCase()
  if (!kw) return subModels.value
  return subModels.value.filter(row => {
    const label = resolveSubModelLabel(row).toLowerCase()
    const name = String(row.subProduct?.name || '').toLowerCase()
    const key = String(row.subProduct?.productKey || '').toLowerCase()
    return label.includes(kw) || name.includes(kw) || key.includes(kw)
  })
})
const selectedCanonicalProtocol = computed(() => mapSidebarProtocolToCanonical(selectedProtocol.value))
const selectedProtocolSupportsConnection = computed(() =>
  ['MODBUS_TCP', 'MODBUS_RTU', 'SNMP', 'TCP', 'TCP_JSON', 'UDP', 'COAP'].includes(selectedCanonicalProtocol.value)
)

function isModelSidebarProtocol(sidebarKey) {
  const itemCanonical = mapSidebarProtocolToCanonical(sidebarKey)
  const modelCanonical = mapSidebarProtocolToCanonical(mapCanonicalToSidebarProtocol(workingProduct.value?.protocolType))
  return itemCanonical === modelCanonical
}

const AV_PROTOCOL_META = {
  av_vlstream: {
    title: 'VLStream 协议接入',
    desc: '通过平台 VLStream 协议注册的摄像机，控制信令与实时媒体流分离，在线状态与视频通道由 WVP / ZLMediaKit 同步。'
  },
  av_gb28181: {
    title: 'GB/T 28181 国标接入',
    desc: '国标摄像机注册与上下级级联统一由 WVP 国标模块维护；此处展示真实配置状态与关联视频源统计。'
  },
  av_rtsp: {
    title: 'RTSP 拉流接入',
    desc: '适用于 IPC/NVR 固定 RTSP 流地址接入；可通过「To → 推流」创建可编辑的 ZLMediaKit 转推任务。'
  },
  av_onvif: {
    title: 'ONVIF 协议接入',
    desc: 'ONVIF 设备探测与云台能力依赖视频管理平面；此处展示当前模型已关联的视频设备与实时流媒体状态。'
  },
  av_rtmp: {
    title: 'RTMP 推流与转推',
    desc: '查看 ZLMediaKit 流媒体服务连通状态；多路 RTMP / SRT 转发请在「To → 推流」维护。'
  }
}

const selectedAvMeta = computed(() => {
  const meta = AV_PROTOCOL_META[selectedProtocol.value] || AV_PROTOCOL_META.av_vlstream
  return { title: tp(meta.title), desc: tp(meta.desc) }
})

const mqttAttachmentSampleJson = computed(() => JSON.stringify({
  protocolVersion: '3.0',
  messageId: 'msg-file-001',
  deviceId: fileUploadForm.deviceId || '<your-device-id>',
  tenantId: '<tenantId>',
  tenantBindingProof: '<device-binding-proof>',
  action: 'file.report',
  data: {
    eventIdentifier: mqttAttachmentForm.eventIdentifier || 'alarm_snapshot',
    fileName: 'snapshot.png',
    contentType: 'image/png',
    sha256: '<optional-expected-sha256>',
    base64: '<BASE64_CONTENT_MAX_10MB>'
  }
}, null, 2))

const signedUploadCurl = computed(() => {
  const r = signedTokenForm.result
  if (!r?.uploadPath) return ''
  return `curl -X POST "${browserOrigin.value}${r.uploadPath}" \\\n  -F "file=@./local-file.bin"`
})
const referencedTriggers = ref([])
const northboundApps = ref([])
const openAppFilterMode = ref('all')
const linkageServiceLoadError = ref('')
const targetModelServicesCache = reactive({})
const isOpenAppSubscribedToCurrent = (row) => {
  const list = Array.isArray(row?.subscribedProductIds)
    ? row.subscribedProductIds
    : parseJsonArraySafe(row?.subscribedProductIdsJson, [])
  return list.includes(activeWorkingProductId.value)
}
const subscribedOpenAppCount = computed(() => northboundApps.value.filter(isOpenAppSubscribedToCurrent).length)
const filteredNorthboundApps = computed(() =>
  openAppFilterMode.value === 'subscribed'
    ? northboundApps.value.filter(isOpenAppSubscribedToCurrent)
    : northboundApps.value
)
const northboundDialog = reactive({
  visible: false,
  saving: false,
  scopes: ['iot:product:read', 'iot:device:read', 'iot:telemetry:read'],
  form: { id: '', appName: '', rateLimitQps: 20, enabled: 1, description: '' }
})
const nbSecretModal = reactive({ visible: false, appKey: '', plainAppSecret: '' })

const linkageDeviceOptions = computed(() => {
  const list = [...allTenantDevices.value]
  list.sort((a, b) => (a.productId === activeWorkingProductId.value ? 1 : 0) - (b.productId === activeWorkingProductId.value ? 1 : 0))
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
  const devId = workingDevices.value[0]?.deviceId || '<DEVICE_ID>'
  const firstSvc = tsl.value?.services?.[0]?.identifier || '<service_identifier>'
  const origin = browserOrigin.value
  return [
    `# 查询当前租户设备列表 (${workingProduct.value?.name || activeWorkingProductId.value})`,
    `curl -sS "${origin}/open/v1/iot/devices?productId=${activeWorkingProductId.value}" \\`,
    `  -H "X-Vls-App-Key: ${activeKey}" \\`,
    `  -H "X-Vls-Timestamp: <UNIX_SECONDS>" \\`,
    `  -H "X-Vls-Nonce: <UNIQUE_NONCE_MIN_8_CHARS>" \\`,
    `  -H "X-Vls-Signature: <HEX_HMAC_SHA256(secret, method\\npath\\ntimestamp\\nnonce\\nsha256(body))>"`,
    ``,
    `# 读取影子 / 上报遥测 (需 iot:telemetry:write) / 下发指令 (需 iot:command:write)`,
    `curl -sS "${origin}/open/v1/iot/devices/${devId}/shadow" -H "X-Vls-App-Key: ${activeKey}" ...`,
    `curl -sS -X POST "${origin}/open/v1/iot/devices/${devId}/commands" \\`,
    `  -H "Content-Type: application/json" -H "X-Vls-App-Key: ${activeKey}" ... \\`,
    `  -d '{"serviceIdentifier":"${firstSvc}","params":{}}'`
  ].join('\n')
})
const codecs = ref([])
const dryRun = reactive({
  codecId: '__TAG_BUILDER__',
  payloadFormat: 'HEX',
  payload: '',
  mappingJson: '{}',
  showMapping: false,
  running: false,
  result: null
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
const editingTagCodecId = ref('')
const protoTagName = ref('')
const protoTagEnableOnSave = ref(false)
const savingProtoTag = ref(false)
const presetProtoKey = ref('')
const selectedPlazaTagSource = ref(null)
const savedTagRuleCodecs = computed(() => filterSavedTagRuleCodecs(codecs.value || []))
const editingTagCodec = computed(() => savedTagRuleCodecs.value.find(c => c.id === editingTagCodecId.value) || null)
const overlappingActiveUplinkCodec = computed(() => findOverlappingActiveUplinkCodec(codecs.value || [], editingTagCodecId.value))
const plazaPresetState = reactive({
  loading: false,
  applying: false,
  loaded: false,
  loadedForUid: null,
  error: '',
  rows: []
})
const plazaProtoPickerDialog = reactive({
  visible: false,
  busy: false
})
let plazaPresetLoadSeq = 0
let plazaPresetApplySeq = 0
const partitionedPlazaParsers = computed(() => partitionPlazaParsers(plazaPresetState.rows))
const plazaTagRuleParsers = computed(() => partitionedPlazaParsers.value.tagRuleParsers)
const plazaScriptParsers = computed(() => partitionedPlazaParsers.value.scriptParsers)
const showProtoTagLuaPreview = ref(false)
const protoTagServerLua = reactive({ loading: false, source: 'local', script: '' })
let protoTagPreviewTimer = null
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

const feedForm = reactive({ deviceId: '', writeReal: false, jsonText: '{}' })
const propDialog = reactive({ visible: false, editIndex: -1, form: { identifier: '', name: '', dataType: 'DOUBLE', accessMode: 'r', min: 0, max: 100, unit: '' } })
const eventDialog = reactive({
  visible: false,
  editIndex: -1,
  form: { identifier: '', name: '', level: 'info', outputParamsJson: '[]' }
})
const serviceDialog = reactive({
  visible: false,
  editIndex: -1,
  form: { identifier: '', name: '', callType: 'sync', inputParamsJson: '[]', outputParamsJson: '[]' }
})
const controlTargetDialog = reactive({
  visible: false,
  kind: 'service',
  targetName: '',
  targetIdentifier: '',
  selectedDeviceId: ''
})
const boundModelDevices = computed(() => (workingDevices.value || []).filter(d => d && d.deviceId))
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
    thresholdValue: '',
    alarmTemplate: '设备 ${deviceId} 指标 ${identifier} 触发告警 (${value})',
    durationMinutes: 0,
    cooldownSeconds: 60,
    enabled: 1,
    linkageTargetDeviceId: '',
    linkageServiceIdentifier: '',
    linkageParamsJson: '{}'
  }
})
const alarmDrawer = reactive({ visible: false, keyword: '', logs: [] })
const scheduleDialog = reactive({
  visible: false,
  aiGenerating: false,
  targetDeviceIds: [],
  form: {
    id: '',
    name: '',
    execMode: 'RECURRING',
    targetDeviceScope: 'ALL_PRODUCT_DEVICES',
    targetDeviceIdsJson: '[]',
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
const scheduleLogDrawer = reactive({ visible: false, loading: false, logs: [], pageNum: 1, pageSize: 20, total: 0 })
const routeLogDrawer = reactive({ visible: false, loading: false, routeType: '', status: '', logs: [], pageNum: 1, pageSize: 20, total: 0, retryingId: '' })
const aiTslPreviewDialog = reactive({ visible: false, summary: '', mode: 'MERGE', counts: null, diff: null, candidateTsl: null, previousSnapshot: null, targetId: '', loadSeq: 0 })
const aiTslDiffSections = computed(() => {
  const diff = aiTslPreviewDialog.diff || {}
  return [
    { key: 'properties', label: '属性定义', added: diff.properties?.added || [], modified: diff.properties?.modified || [], removed: diff.properties?.removed || [] },
    { key: 'events', label: '事件定义', added: diff.events?.added || [], modified: diff.events?.modified || [], removed: diff.events?.removed || [] },
    { key: 'services', label: '控制指令', added: diff.services?.added || [], modified: diff.services?.modified || [], removed: diff.services?.removed || [] }
  ]
})
const triggerPropMeta = computed(() => (tsl.value?.properties || []).find(p => p.identifier === triggerDialog.form.identifier) || null)
const triggerOpMeta = computed(() => resolveTriggerOperatorsForType(triggerPropMeta.value?.dataType))
const triggerEnumOptions = computed(() => {
  const map = triggerPropMeta.value?.specs?.enumMap || {}
  return Object.entries(map).map(([value, label]) => ({ value: String(value), label: String(label) }))
})
const dbSslHintText = computed(() => {
  const dt = String(dbDialog.form.dbType || 'MYSQL').toUpperCase()
  if (dt === 'ORACLE') return 'Oracle 启用 SSL 将使用 TCPS 协议连接，请确认监听端口为 TCPS 端口（通常 2484）。'
  if (dt === 'SQLSERVER') return 'SQL Server 启用 encrypt=true；如需内网自签证书请开启“忽略证书校验”。'
  if (dt === 'POSTGRESQL') return 'PostgreSQL 启用 sslmode=require 强制加密传输。'
  return 'MySQL 启用 useSSL=true&requireSSL=true 加密传输。'
})
const webhookDialog = reactive({ visible: false, id: '', name: '', url: '', secret: '', enabled: 1 })
const ossRouteDialog = reactive({ visible: false, id: '', name: '默认 OSS 文件归档', ossConfigKey: 'default', pathSuffix: 'records', enabled: 1 })
const codecDialog = reactive({
  visible: false,
  selecting: false,
  saving: false,
  mode: 'online',
  editorView: 'code',
  showAdvanced: false,
  isStarterScript: false,
  uploadedFile: null,
  plazaSelected: null,
  sampleHint: null,
  form: { id: '', name: '', codecType: 'SANDBOX_SCRIPT', direction: 'UPLINK', enabled: 1, scriptContent: '', mappingJson: '{}' }
})
const codecDialogWidth = computed(() => {
  if (codecDialog.mode === 'online' && codecDialog.editorView === 'visual') return 'min(1240px, 95vw)'
  if (codecDialog.mode === 'online') return 'min(960px, 92vw)'
  if (codecDialog.mode === 'plaza') return 'min(1220px, 95vw)'
  return 'min(720px, 92vw)'
})
const restreamDialog = reactive({ visible: false, saving: false, id: '', name: '', url: '', sourceStreamUrl: '' })
const restreamBusy = reactive(new Set())
let videoOverviewSeq = 0
function ensureVideoIntegrationObject(productId) {
  if (!videoIntegration.value || videoIntegration.value.productId !== productId) {
    videoIntegration.value = {
      productId,
      protocolType: workingProduct.value?.protocolType,
      cascadeRoute: '/gbmanger/platform',
      nvrCloudStorageRoute: '/service-mall/cloud-storage',
      restreams: [],
      restreamStats: { total: 0, pushing: 0, error: 0 }
    }
  }
  if (!Array.isArray(videoIntegration.value.restreams)) {
    videoIntegration.value.restreams = []
  }
  return videoIntegration.value
}
function recomputeRestreamStats(target) {
  const list = Array.isArray(target?.restreams) ? target.restreams : []
  target.restreamStats = {
    total: list.length,
    pushing: list.filter(r => String(r?.status || '').toUpperCase() === 'PUSHING').length,
    error: list.filter(r => String(r?.status || '').toUpperCase() === 'ERROR').length
  }
}
function resetRestreamDialogForm() {
  if (restreamDialog.visible) return
  restreamDialog.id = ''
  restreamDialog.name = ''
  restreamDialog.url = ''
  restreamDialog.sourceStreamUrl = ''
}
async function controlRestream(row, action) {
  if (restreamBusy.has(row.id)) return
  const targetId = activeWorkingProductId.value
  const seq = workingLoadSeq
  restreamBusy.add(row.id)
  try {
    const res = await action(targetId, row.id)
    if (seq !== workingLoadSeq || targetId !== activeWorkingProductId.value) return
    videoOverviewSeq++
    const current = ensureVideoIntegrationObject(targetId)
    if (action === deleteIotRestream) {
      current.restreams = current.restreams.filter(item => item.id !== row.id)
    } else if (res?.data && res.data.id) {
      const idx = current.restreams.findIndex(item => item.id === res.data.id)
      if (idx >= 0) current.restreams.splice(idx, 1, res.data)
      else current.restreams.unshift(res.data)
    }
    recomputeRestreamStats(current)
  } catch (err) {
    if (seq === workingLoadSeq) {
      ElMessage.error(err?.response?.data?.msg || err?.message || tp('操作转推任务失败'))
    }
  } finally {
    restreamBusy.delete(row.id)
  }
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
    trustServerCertificate: false,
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

const propertiesTableView = computed(() =>
  computeCollapsibleSlice(filteredProperties.value, {
    limit: DEFAULT_COLLAPSE_LIMITS.properties,
    expanded: propsTableExpanded.value,
    forceExpand: Boolean(propKeyword.value.trim())
  })
)

const eventsTableView = computed(() =>
  computeCollapsibleSlice(tsl.value.events || [], {
    limit: DEFAULT_COLLAPSE_LIMITS.events,
    expanded: eventsTableExpanded.value
  })
)

const shadowPropertiesTableView = computed(() =>
  computeCollapsibleSlice(tsl.value.properties || [], {
    limit: DEFAULT_COLLAPSE_LIMITS.shadowProperties,
    expanded: shadowPropsExpanded.value
  })
)

const servicesTableView = computed(() =>
  computeCollapsibleSlice(tsl.value.services || [], {
    limit: DEFAULT_COLLAPSE_LIMITS.services,
    expanded: servicesTableExpanded.value
  })
)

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
        { key: 'snmp', label: 'SNMP' },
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

const canSaveMainInfo = computed(() =>
  Boolean(productId.value) &&
  loadedProductId.value === productId.value &&
  !loading.value &&
  !loadError.value
)

const canSaveWorkingModel = computed(() =>
  Boolean(activeWorkingProductId.value) &&
  loadedWorkingProductId.value === activeWorkingProductId.value &&
  !loading.value &&
  !workingSwitching.value &&
  !loadError.value &&
  !workingLoadError.value
)

const modelStatusBadge = computed(() => {
  const status = resolveModelStatus(currentModel.value, workingProduct.value)
  if (status.state === 'PUBLISHED') {
    return {
      tone: status.tone,
      text: status.version > 0 ? `v${status.version} ${tp('已发布')}` : tp('已发布')
    }
  }
  if (status.state === 'DRAFT') {
    return {
      tone: status.tone,
      text: status.publishedVersion > 0
        ? `${tp('草稿')} · v${status.publishedVersion} ${tp('已发布')}`
        : tp('草稿')
    }
  }
  return {
    tone: status.tone,
    text: tp(status.state)
  }
})

const detailPreviewSampleDevice = computed(() =>
  workingDevices.value.find(d => !d.parentGatewayDeviceId) || workingDevices.value[0] || null
)

const effectiveDetailSelection = computed(() =>
  resolveEffectiveDetailSelection(tsl.value, DETAIL_BASE_FIELDS)
)

const allSchemaViews = computed(() =>
  buildEditorSchemaViews({
    traitCodes: selectedTraits.value,
    protocolType: workingProduct.value?.protocolType,
    tsl: tsl.value,
    baseFieldDefs: DETAIL_BASE_FIELDS
  })
)

const defaultSchemaViews = computed(() => allSchemaViews.value.filter(v => defaultViewKeys.value.includes(v.key)))
const secondarySchemaViews = computed(() => allSchemaViews.value.filter(v => !defaultViewKeys.value.includes(v.key)))

const compiledProtoTagString = computed(() =>
  protoTags.value
    .map(t => (t.editable ? `[${t.prefix}${t.value || ''}${t.suffix || ''}]` : `[${t.prefix}]`))
    .join(' ')
)

const shadowSchemaPreview = computed(() => {
  const reported = {}
  const desired = {}
  for (const p of tsl.value.properties || []) {
    const dt = String(p.dataType || '').toUpperCase()
    let sample = 0
    if (dt === 'BOOL') sample = false
    else if (dt === 'STRING') sample = ''
    else if (dt === 'JSON') sample = {}
    else if (dt === 'ENUM') {
      const keys = Object.keys(p.specs?.enumMap || {})
      sample = keys.length ? keys[0] : ''
    } else if (dt === 'DOUBLE' || dt === 'FLOAT' || dt === 'NUMERIC') sample = 0.0
    reported[p.identifier] = sample
    if (p.accessMode === 'rw') desired[p.identifier] = sample
  }
  return JSON.stringify({ reported, desired, delta: {} }, null, 2)
})

function isImageUrl(val) {
  return isImageMediaUrl(val)
}

function resolveMediaSrc(val) {
  return resolveModelMediaUrl(val, import.meta.env.VITE_APP_BASE_API || '')
}

function resolveIconComp(key) {
  const meta = resolveModelIconMeta(key)
  return ICON_COMP_MAP[meta.iconName] || Cpu
}

function viewMetaFieldCount(card) {
  if (!card) return 0
  if (card.key === 'control') return (tsl.value?.services || []).length + writableProperties.value.length
  if (card.key === 'alarms') return (triggers.value || []).length
  if (card.key === 'av') {
    const videoTraits = (selectedTraits.value || []).filter(t => t === 'video_stream' || t === 'ptz_control').length
    return videoTraits + (videoIntegration.value?.restreams || []).length
  }
  if (card.key === 'detail') return effectiveDetailSelection.value.baseFields.length + effectiveDetailSelection.value.properties.length
  return (tsl.value?.properties || []).length
}

function formatAdapterSummary(row) {
  if (!row?.externalAdapterRefJson) return tp('未关联视频源')
  try {
    const ref = typeof row.externalAdapterRefJson === 'string'
      ? JSON.parse(row.externalAdapterRefJson)
      : row.externalAdapterRefJson
    const proto = ref?.protocol || ref?.streamProtocol || ref?.adapterType || ''
    const src = ref?.deviceId || ref?.gbDeviceId || ref?.channelId || ref?.streamUrl || ref?.source || ''
    if (proto && src) return `${proto} · ${src}`
    return proto || src || tp('已关联视频适配器')
  } catch {
    return tp('已关联视频适配器')
  }
}

async function confirmDiscardUnsavedChanges(messageText = '') {
  if (!isMainDetailsDirty.value && !hasUnsavedWorkingChanges.value) return true
  try {
    await ElMessageBox.confirm(
      messageText || tp('当前存在未保存的更改，继续操作将丢失未保存内容，确定继续吗？'),
      tp('未保存更改提示'),
      { type: 'warning', confirmButtonText: tp('继续并丢弃'), cancelButtonText: tp('取消') }
    )
    return true
  } catch {
    return false
  }
}

async function confirmReloadAll() {
  if (!(await confirmDiscardUnsavedChanges())) return
  await loadAll()
}

async function confirmReloadWorkingModel() {
  if (!(await confirmDiscardUnsavedChanges())) return
  await loadWorkingModel(activeWorkingProductId.value)
}

async function handleTabClick(tabKey) {
  if (tabKey === activeTab.value) return
  activeTab.value = tabKey
}

function onMainNodeTypeChange(nextNodeType) {
  if (String(nextNodeType || '').toUpperCase() === 'GATEWAY' && ['GB28181', 'RTSP'].includes(String(mainProduct.value?.protocolType || '').toUpperCase())) {
    mainProduct.value.protocolType = 'VLS_MQTT_V3'
    ElMessage.warning(tp('网关主设备不支持 GB28181/RTSP，已自动切换为 VLStream MQTT'))
  }
}

function switchShadowMode(mode) {
  shadowViewMode.value = mode
  if (mode === 'live') {
    if (!shadowLive.deviceId && workingDevices.value.length) {
      shadowLive.deviceId = workingDevices.value[0].deviceId
    }
    if (shadowLive.deviceId) void loadLiveShadow()
  }
}

async function loadLiveShadow() {
  const devId = String(shadowLive.deviceId || '').trim()
  if (!devId) return
  shadowLive.loading = true
  shadowLive.error = ''
  try {
    const res = await getIotDeviceShadow(devId, true)
    shadowLive.data = res?.data || null
  } catch (err) {
    shadowLive.data = null
    shadowLive.error = err?.response?.data?.msg || err?.message || tp('获取设备影子失败')
  } finally {
    shadowLive.loading = false
  }
}

function formatFileSize(bytes) {
  const n = Number(bytes || 0)
  if (!Number.isFinite(n) || n <= 0) return '0 B'
  if (n < 1024) return `${n} B`
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`
  return `${(n / (1024 * 1024)).toFixed(2)} MB`
}

function formatShortDate(val) {
  return val ? String(val).slice(0, 10) : '-'
}

function clearWorkingTransientState() {
  clearFeedTimer()
  feedIntervalSeconds.value = 0
  feedFreqPopoverVisible.value = false
  feedForm.deviceId = ''
  feedForm.writeReal = false
  feedResult.value = null
  fileUploadForm.deviceId = ''
  fileFeedResult.value = null
  fileFeedExpectedSha256.value = ''
  signedTokenForm.result = null
  docLoadError.value = ''
  dryRun.codecId = '__TAG_BUILDER__'
  dryRun.mappingJson = JSON.stringify(buildDefaultDryRunMapping(tsl.value?.properties || []), null, 2)
  dryRun.result = null
  shadowLive.deviceId = ''
  shadowLive.data = null
  shadowLive.error = ''
  fileRecordsPageNum.value = 1
  fileRecordsTotal.value = 0
  protoTagServerLua.script = ''
  protoTagServerLua.source = 'local'
  Object.keys(workingLoadErrors).forEach(k => { workingLoadErrors[k] = '' })
  propKeyword.value = ''
  selectedPropRows.value = []
  propsTableExpanded.value = false
  eventsTableExpanded.value = false
  shadowPropsExpanded.value = false
  servicesTableExpanded.value = false
  selectedTriggerRows.value = []
  selectedScheduleRows.value = []
  protoTags.value = []
  editingTagCodecId.value = ''
  protoTagName.value = ''
  protoTagEnableOnSave.value = false
  savingProtoTag.value = false
  presetProtoKey.value = ''
  selectedPlazaTagSource.value = null
  plazaPresetLoadSeq += 1
  plazaPresetApplySeq += 1
  plazaPresetState.loading = false
  plazaPresetState.applying = false
  plazaPresetState.loaded = false
  plazaPresetState.loadedForUid = null
  plazaPresetState.error = ''
  plazaProtoPickerDialog.visible = false
  plazaProtoPickerDialog.busy = false
  aiTslFeedback.value = null
  aiTslError.value = ''
  aiTslUndoSnapshot.value = null
  aiTslPopoverVisible.value = false
}

async function requestSwitchDevice(nextSubProductId) {
  const cleanId = String(nextSubProductId || '').trim()
  if (cleanId === activeSubProductId.value) return true
  if (savingDraft.value || publishing.value || aiGeneratingTsl.value) {
    ElMessage.warning(tp('正在处理中，请稍后再切换'))
    return false
  }
  if (hasUnsavedWorkingChanges.value) {
    const currentLabel = isEditingSubModel.value
      ? `${tp('子设备')}「${activeSubLabel.value}」`
      : tp('主设备')
    try {
      await ElMessageBox.confirm(
        `${currentLabel}${tp('存在未保存的修改，切换前是否保存草稿？')}`,
        tp('未保存的修改'),
        {
          confirmButtonText: tp('保存并切换'),
          cancelButtonText: tp('放弃改动'),
          distinguishCancelAndClose: true,
          type: 'warning'
        }
      )
      const ok = await saveAllDraft()
      if (!ok) return false
    } catch (action) {
      if (action !== 'cancel') return false
    }
  }
  activeSubProductId.value = cleanId
  await loadWorkingModel(activeWorkingProductId.value)
  return true
}

async function loadWorkingBusinessBuckets(targetId, seq) {
  bizBucketsLoading.value = true
  try {
    const results = await Promise.allSettled([
      listIotDevices({ productId: targetId }),
      listIotCodecs(targetId),
      listIotTriggers(targetId),
      listIotReferencedTriggers(targetId),
      listIotSchedules(targetId),
      listIotRoutes(targetId),
      listOpenApps(),
      listNotificationChannels()
    ])
    if (seq !== workingLoadSeq || targetId !== activeWorkingProductId.value) return
    const [devRes, codecRes, trigRes, refTrigRes, schedRes, routeRes, nbRes, notifyRes] = results
    const bucketErr = (r) => r?.status === 'rejected'
      ? (r.reason?.response?.data?.msg || r.reason?.message || tp('请求失败'))
      : ''
    workingDevices.value = devRes.status === 'fulfilled' ? (devRes.value?.data || []) : []
    workingLoadErrors.devices = bucketErr(devRes)
    codecs.value = codecRes.status === 'fulfilled' ? (codecRes.value?.data || []) : []
    workingLoadErrors.codecs = bucketErr(codecRes)
    triggers.value = trigRes.status === 'fulfilled' ? (trigRes.value?.data || []) : []
    workingLoadErrors.triggers = bucketErr(trigRes)
    referencedTriggers.value = refTrigRes.status === 'fulfilled' && Array.isArray(refTrigRes.value?.data) ? refTrigRes.value.data : []
    schedules.value = schedRes.status === 'fulfilled' ? (schedRes.value?.data || []) : []
    workingLoadErrors.schedules = bucketErr(schedRes)
    routes.value = routeRes.status === 'fulfilled' ? (routeRes.value?.data || []) : []
    workingLoadErrors.routes = bucketErr(routeRes)
    northboundApps.value = nbRes.status === 'fulfilled' && Array.isArray(nbRes.value?.data) ? nbRes.value.data : []
    workingLoadErrors.openApps = bucketErr(nbRes)
    notificationChannels.value = notifyRes?.status === 'fulfilled' && Array.isArray(notifyRes.value?.data)
      ? notifyRes.value.data.filter(ch => Number(ch?.enabled) !== 0)
      : []
  } finally {
    if (seq === workingLoadSeq) {
      bizBucketsLoading.value = false
    }
  }
}

async function loadWorkingModel(targetId, preloadedTslData = null) {
  if (!targetId) return false
  const seq = ++workingLoadSeq
  const isSub = targetId !== productId.value
  if (!preloadedTslData) {
    workingSwitching.value = true
  }
  workingLoadError.value = ''
  clearWorkingTransientState()
  workingDevices.value = []
  codecs.value = []
  triggers.value = []
  referencedTriggers.value = []
  schedules.value = []
  routes.value = []
  northboundApps.value = []
  notificationChannels.value = []
  integrationDoc.value = null
  videoIntegration.value = null
  fileRecords.value = []
  fileRecordsTotal.value = 0
  try {
    let payload = preloadedTslData
    let tslErr = null
    if (!payload) {
      try {
        const tslRes = await getIotProductTsl(targetId)
        payload = tslRes?.data || null
      } catch (err) {
        tslErr = err
      }
    }
    if (seq !== workingLoadSeq || targetId !== activeWorkingProductId.value) return false
    if (payload?.product?.id === targetId && payload?.tsl) {
      const normalizedProduct = {
        ...payload.product,
        protocolType: normalizeProtocolValue(payload.product.protocolType)
      }
      workingProduct.value = normalizedProduct
      selectedProtocol.value = bizChannel.value === 'file'
        ? (selectedProtocol.value === 'mqtt_image' ? 'mqtt_image' : 'oss_signed')
        : (bizChannel.value === 'av' ? selectedProtocol.value : mapCanonicalToSidebarProtocol(normalizedProduct.protocolType))
      currentModel.value = payload.currentModel || null
      tsl.value = normalizeTslDocument(payload.tsl, DETAIL_BASE_FIELDS)
      defaultViewKeys.value = getEditorDefaultViewKeys(tsl.value.viewConfig)
      selectedTraits.value = Array.isArray(payload.traitCodes) ? payload.traitCodes : []
      loadedWorkingProductId.value = targetId
      workingLoadError.value = ''
      workingBaseline.value = buildWorkingModelSnapshot(tsl.value, selectedTraits.value)
    } else {
      const fallbackLink = isSub ? subModels.value.find(item => item.subProductId === targetId) : null
      workingProduct.value = fallbackLink?.subProduct ? { ...fallbackLink.subProduct } : (isSub ? {} : { ...mainProduct.value })
      currentModel.value = null
      tsl.value = createEmptyTsl()
      defaultViewKeys.value = [...DEFAULT_EDITOR_VIEW_KEYS]
      selectedTraits.value = []
      loadedWorkingProductId.value = ''
      workingBaseline.value = ''
      workingLoadError.value = tslErr?.response?.data?.msg || tslErr?.message || tp('加载设备模型失败，为避免覆盖数据已暂停保存，请重新加载')
    }
    dryRun.mappingJson = JSON.stringify(buildDefaultDryRunMapping(tsl.value?.properties || []), null, 2)
    openAppTestResult.value = null
    lastDetailCommittedText = mainProduct.value?.detailHtml || ''
    rebuildFeedSampleJson()

    void loadWorkingBusinessBuckets(targetId, seq)
    if (activeTab.value === 'biz' && bizChannel.value === 'record' && recordStage.value === 'doc') {
      void loadDoc()
    }
    if (activeTab.value === 'biz' && bizChannel.value === 'file') {
      void refreshFileRecords(1)
    }
    if (activeTab.value === 'biz' && bizChannel.value === 'av') {
      void refreshVideoOverview({ silent: true })
    }
    return loadedWorkingProductId.value === targetId && !workingLoadError.value
  } finally {
    if (seq === workingLoadSeq) {
      workingSwitching.value = false
    }
  }
}

async function refreshSubModels() {
  const targetId = productId.value
  const seq = loadSeq
  const res = await listIotProductSubModels(targetId)
  if (seq !== loadSeq || targetId !== productId.value) return
  subModels.value = Array.isArray(res?.data) ? res.data : []
}

async function openAddSubModelDialog() {
  addSubModelDialog.mode = 'template'
  addSubModelDialog.selectedSubProductId = ''
  addSubModelDialog.displayAlias = ''
  allProductsForSub.value = []
  addSubModelDialog.createForm = {
    name: '',
    protocolType: mainProduct.value?.protocolType || 'VLS_MQTT_V3',
    displayAlias: '',
    description: ''
  }
  addSubModelDialog.visible = true
  await nextTick()
  subTemplatePanelRef.value?.resetAndLoad()
}

async function switchAddSubModelMode(mode) {
  if (addSubModelDialog.saving) return
  addSubModelDialog.mode = mode
  if (mode === 'template') {
    await nextTick()
    subTemplatePanelRef.value?.resetAndLoad()
    return
  }
  if (mode === 'attach' && !allProductsForSub.value.length && !addSubModelDialog.loadingOptions) {
    addSubModelDialog.loadingOptions = true
    try {
      const res = await listIotProducts()
      allProductsForSub.value = Array.isArray(res?.data) ? res.data : []
    } finally {
      addSubModelDialog.loadingOptions = false
    }
  }
}

function onAddSubModelDialogClose() {
  subTemplatePanelRef.value?.cancelPending()
}

async function onSubModelAttachedFromTemplate(linkData, templateRow) {
  const attachedSubId = linkData?.subProductId || linkData?.subProduct?.id || ''
  await refreshSubModels()
  allProductsForSub.value = []
  addSubModelDialog.visible = false
  if (attachedSubId) {
    await requestSwitchDevice(attachedSubId)
  }
}

function openSubModelMoreDialog() {
  subModelMoreDialog.keyword = ''
  subModelMoreDialog.visible = true
}

async function submitAddSubModel() {
  if (addSubModelDialog.saving) return
  const mainId = productId.value
  if (addSubModelDialog.mode === 'attach') {
    if (!addSubModelDialog.selectedSubProductId) {
      ElMessage.warning(tp('请选择要关联的子设备物模型'))
      return
    }
    addSubModelDialog.saving = true
    try {
      const res = await attachIotProductSubModel(mainId, {
        subProductId: addSubModelDialog.selectedSubProductId,
        displayAlias: addSubModelDialog.displayAlias || undefined
      })
      const attachedSubId = res?.data?.subProductId || addSubModelDialog.selectedSubProductId
      await refreshSubModels()
      addSubModelDialog.visible = false
      ElMessage.success(tp('已添加子设备模型'))
      await requestSwitchDevice(attachedSubId)
    } finally {
      addSubModelDialog.saving = false
    }
    return
  }

  const name = String(addSubModelDialog.createForm.name || '').trim()
  if (!name) {
    ElMessage.warning(tp('请输入子设备模型名称'))
    return
  }
  addSubModelDialog.saving = true
  try {
    const res = await createAndAttachIotProductSubModel(mainId, {
      name,
      protocolType: addSubModelDialog.createForm.protocolType || mainProduct.value?.protocolType || 'VLS_MQTT_V3',
      displayAlias: addSubModelDialog.createForm.displayAlias || undefined,
      description: addSubModelDialog.createForm.description || undefined
    })
    const createdSubId = res?.data?.subProductId || res?.data?.subProduct?.id || ''
    await refreshSubModels()
    addSubModelDialog.visible = false
    ElMessage.success(tp('已新建并关联子设备模型'))
    if (createdSubId) await requestSwitchDevice(createdSubId)
  } finally {
    addSubModelDialog.saving = false
  }
}

async function handleDetachSubModel(sub) {
  const subId = String(sub?.subProductId || '').trim()
  if (!subId) return
  const label = resolveSubModelLabel(sub)
  try {
    await ElMessageBox.confirm(
      `${tp('确定移除与子设备')}「${label}」${tp('的关联吗？不会删除该子设备物模型本身。')}`,
      tp('移除子设备关联'),
      { type: 'warning' }
    )
  } catch {
    return
  }
  await detachIotProductSubModel(productId.value, subId)
  subModels.value = subModels.value.filter(item => item.subProductId !== subId)
  ElMessage.success(tp('已移除子设备模型关联'))
  if (activeSubProductId.value === subId) {
    if (hasUnsavedWorkingChanges.value) {
      try {
        await ElMessageBox.confirm(
          tp('当前子设备存在未保存改动，移除关联后将切回主设备并丢弃未保存内容，确定继续吗？'),
          tp('未保存更改提示'),
          { type: 'warning', confirmButtonText: tp('继续并切回主设备'), cancelButtonText: tp('取消') }
        )
      } catch {
        return
      }
    }
    activeSubProductId.value = ''
    await loadWorkingModel(productId.value)
  }
}

async function refreshBizDevices() {
  const targetWorkingId = activeWorkingProductId.value
  const seq = workingLoadSeq
  const [devRes, allDevRes] = await Promise.allSettled([
    listIotDevices({ productId: targetWorkingId }),
    listIotDevices()
  ])
  if (seq !== workingLoadSeq || targetWorkingId !== activeWorkingProductId.value) return
  if (devRes.status === 'fulfilled') workingDevices.value = devRes.value?.data || []
  if (allDevRes.status === 'fulfilled') allTenantDevices.value = allDevRes.value?.data || []
}

async function retryWorkingBucket(bucket) {
  const targetId = activeWorkingProductId.value
  const seq = workingLoadSeq
  if (!targetId) return
  try {
    if (bucket === 'devices') {
      const res = await listIotDevices({ productId: targetId })
      if (seq === workingLoadSeq) { workingDevices.value = res?.data || []; workingLoadErrors.devices = '' }
    } else if (bucket === 'codecs') {
      const res = await listIotCodecs(targetId)
      if (seq === workingLoadSeq) { codecs.value = res?.data || []; workingLoadErrors.codecs = '' }
    } else if (bucket === 'triggers') {
      const res = await listIotTriggers(targetId)
      if (seq === workingLoadSeq) { triggers.value = res?.data || []; workingLoadErrors.triggers = '' }
    } else if (bucket === 'schedules') {
      const res = await listIotSchedules(targetId)
      if (seq === workingLoadSeq) { schedules.value = res?.data || []; workingLoadErrors.schedules = '' }
    } else if (bucket === 'routes') {
      const res = await listIotRoutes(targetId)
      if (seq === workingLoadSeq) { routes.value = res?.data || []; workingLoadErrors.routes = '' }
    } else if (bucket === 'openApps') {
      const res = await listOpenApps()
      if (seq === workingLoadSeq) { northboundApps.value = Array.isArray(res?.data) ? res.data : []; workingLoadErrors.openApps = '' }
    } else if (bucket === 'files') {
      await refreshFileRecords(fileRecordsPageNum.value)
    } else if (bucket === 'video') {
      const res = await getIotVideoIntegration(targetId)
      if (seq === workingLoadSeq) { videoIntegration.value = res?.data || null; workingLoadErrors.video = '' }
    }
  } catch (err) {
    workingLoadErrors[bucket] = err?.response?.data?.msg || err?.message || tp('重试失败')
  }
}

async function switchBizChannel(ch) {
  if (ch === bizChannel.value) return
  if (ch !== 'record' || recordStage.value !== 'feed') {
    clearFeedTimer()
    feedIntervalSeconds.value = 0
  }
  bizChannel.value = ch
  selectedProtocol.value = ch === 'file'
    ? 'oss_signed'
    : (ch === 'av' ? 'av_vlstream' : mapCanonicalToSidebarProtocol(workingProduct.value?.protocolType))
  if (ch === 'file') void refreshFileRecords(1)
  if (ch === 'av' && (!videoIntegration.value || videoIntegration.value.productId !== activeWorkingProductId.value)) {
    void refreshVideoOverview()
  }
  if (ch === 'record' && recordStage.value === 'doc') void loadDoc()
}

async function selectStage(stage) {
  if (bizChannel.value === 'record') {
    if (stage !== 'feed') {
      clearFeedTimer()
      feedIntervalSeconds.value = 0
    }
    recordStage.value = stage
    if (stage === 'doc') void loadDoc()
  } else if (bizChannel.value === 'file') {
    fileStage.value = stage
    if (stage === 'from') void refreshFileRecords(fileRecordsPageNum.value)
  } else {
    avStage.value = stage
    if ((stage === 'from' || stage === 'to') && (!videoIntegration.value || videoIntegration.value.productId !== activeWorkingProductId.value)) {
      void refreshVideoOverview()
    }
  }
}

async function refreshFileRecords(page = fileRecordsPageNum.value) {
  const targetId = activeWorkingProductId.value
  if (!targetId) return
  const nextPage = Math.max(1, Number(page || 1))
  fileRecordsPageNum.value = nextPage
  fileRecordsLoading.value = true
  try {
    const res = await listIotProductFilesPage(targetId, {
      pageNum: nextPage,
      pageSize: fileRecordsPageSize.value
    })
    const fData = res?.data
    if (Array.isArray(fData)) {
      fileRecords.value = fData
      fileRecordsTotal.value = fData.length
    } else {
      fileRecords.value = Array.isArray(fData?.rows) ? fData.rows : []
      fileRecordsTotal.value = Number(fData?.total ?? fileRecords.value.length)
    }
    workingLoadErrors.files = ''
  } catch (err) {
    fileRecords.value = []
    fileRecordsTotal.value = 0
    workingLoadErrors.files = err?.response?.data?.msg || err?.message || tp('加载文件台账失败')
  } finally {
    fileRecordsLoading.value = false
  }
}

function triggerRealFileUpload() {
  realFileInputRef.value?.click()
}

function triggerQuickValidateFile() {
  quickValidateFileInputRef.value?.click()
}

async function submitProductFileUpload(file, validateOnlyOverride = null, expectedSha256 = '') {
  const targetId = activeWorkingProductId.value
  if (!targetId || !file) return null
  const form = new FormData()
  form.append('file', file)
  if (fileUploadForm.deviceId) form.append('deviceId', fileUploadForm.deviceId)
  if (fileUploadForm.allowedExtensions.trim()) form.append('allowedExtensions', fileUploadForm.allowedExtensions.trim())
  form.append('maxSizeMb', String(fileUploadForm.maxSizeMb || 50))
  const validateOnly = validateOnlyOverride !== null ? validateOnlyOverride : false
  form.append('validateOnly', validateOnly ? 'true' : 'false')
  if (String(expectedSha256 || '').trim()) {
    form.append('expectedSha256', String(expectedSha256).trim())
  }
  fileUploading.value = true
  try {
    const res = await uploadIotProductFile(targetId, form)
    const rec = res?.data || null
    if (!validateOnly) {
      await refreshFileRecords()
    }
    return rec
  } finally {
    fileUploading.value = false
  }
}

async function handleIssueSignedUploadToken() {
  const targetId = activeWorkingProductId.value
  if (!targetId) return
  signedTokenForm.issuing = true
  try {
    const res = await issueIotSignedUploadToken(targetId, {
      deviceId: fileUploadForm.deviceId || undefined,
      allowedExtensions: fileUploadForm.allowedExtensions.trim() || undefined,
      maxSizeMb: fileUploadForm.maxSizeMb || 50,
      ttlSeconds: signedTokenForm.ttlSeconds || 900
    })
    signedTokenForm.result = res?.data || null
    ElMessage.success(tp('已签发 HTTPS 签名直传链接'))
  } finally {
    signedTokenForm.issuing = false
  }
}

function triggerMqttAttachmentUpload() {
  mqttAttachmentInputRef.value?.click()
}

function fileToBase64(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result || ''))
    reader.onerror = () => reject(new Error(tp('读取文件失败')))
    reader.readAsDataURL(file)
  })
}

async function onMqttAttachmentSelected(event) {
  const file = event.target?.files?.[0]
  if (event.target) event.target.value = ''
  if (!file) return
  if (file.size > 10 * 1024 * 1024) {
    ElMessage.warning(tp('MQTT 事件附件单文件不能超过 10MB'))
    return
  }
  fileUploading.value = true
  try {
    const b64 = await fileToBase64(file)
    const res = await simulateIotMqttAttachment(activeWorkingProductId.value, {
      deviceId: fileUploadForm.deviceId || undefined,
      eventIdentifier: mqttAttachmentForm.eventIdentifier || 'alarm_snapshot',
      fileName: file.name,
      contentType: file.type || 'application/octet-stream',
      base64: b64
    })
    if (res?.data) {
      ElMessage.success(`${tp('MQTT 附件已入库')}: ${res.data.fileName}`)
      await refreshFileRecords()
    }
  } catch (err) {
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('MQTT 附件上报失败'))
  } finally {
    fileUploading.value = false
  }
}

async function onRealFileSelected(event) {
  const file = event.target?.files?.[0]
  if (event.target) event.target.value = ''
  if (!file) return
  try {
    const rec = await submitProductFileUpload(file, false)
    if (rec) {
      ElMessage.success(`${tp('文件已上传')}: ${rec.fileName} (${rec.storageBackend})`)
    }
  } catch (err) {
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('文件上传失败'))
  }
}

async function onQuickValidateFileSelected(event) {
  const file = event.target?.files?.[0]
  if (event.target) event.target.value = ''
  if (!file) return
  try {
    const rec = await submitProductFileUpload(file, true, fileFeedExpectedSha256.value)
    fileFeedResult.value = rec
    if (rec?.checksumMatched === false) {
      ElMessage.error(tp('SHA-256 校验不匹配！'))
    } else {
      ElMessage.success(tp('文件摘要校验完成（未写入存储或台账）'))
    }
  } catch (err) {
    fileFeedResult.value = { error: err?.response?.data?.msg || err?.message || tp('文件校验失败') }
  }
}

async function handleDeleteFileRecord(fileId) {
  await deleteIotProductFile(activeWorkingProductId.value, fileId)
  ElMessage.success(tp('文件记录已删除'))
  await refreshFileRecords(fileRecordsPageNum.value)
}

function triggerCoverUpload() {
  coverInputRef.value?.click()
}

async function onCoverFileSelected(event) {
  const file = event.target?.files?.[0]
  if (event.target) event.target.value = ''
  if (!file) return
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) {
    ElMessage.warning(tp('仅支持 JPG / JPEG / PNG / WEBP 格式图片'))
    return
  }
  if (file.size > 5 * 1024 * 1024) {
    ElMessage.warning(tp('图片大小不能超过 5MB'))
    return
  }
  if (coverImages.value.length >= 5) {
    ElMessage.warning(tp('最多上传 5 张介绍图'))
    return
  }
  try {
    const res = await uploadIotProductMedia('cover', file)
    const refUrl = res?.data?.previewUrl || res?.data?.storageRef
    if (refUrl) {
      coverImages.value.push(refUrl)
      ElMessage.success(tp('介绍图已上传'))
    }
  } catch (err) {
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('介绍图上传失败'))
  }
}

function removeCoverImage(idx) {
  coverImages.value.splice(idx, 1)
}

function triggerIconUpload() {
  iconInputRef.value?.click()
}

async function onIconFileSelected(event) {
  const file = event.target?.files?.[0]
  if (event.target) event.target.value = ''
  if (!file) return
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) {
    ElMessage.warning(tp('仅支持 JPG / JPEG / PNG / WEBP 格式图片'))
    return
  }
  if (file.size > 2 * 1024 * 1024) {
    ElMessage.warning(tp('图标大小不能超过 2MB'))
    return
  }
  try {
    const res = await uploadIotProductMedia('icon', file)
    const refUrl = res?.data?.previewUrl || res?.data?.storageRef
    if (refUrl) {
      mainProduct.value.iconUrl = refUrl
      ElMessage.success(tp('图标已上传'))
    }
  } catch (err) {
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('图标上传失败'))
  }
}

function selectPresetIcon(key) {
  mainProduct.value.iconUrl = key
  iconLibraryDialog.visible = false
}

let iconPickSeq = 0
async function handleAiPickIcon() {
  if (aiRecommendingIcon.value) return
  const mainTraits = isEditingSubModel.value ? [] : selectedTraits.value
  if (!String(mainProduct.value?.name || '').trim() && !String(mainProduct.value?.description || '').trim()) {
    ElMessage.warning(tp('请先填写物模型名称或简介后再使用 AI 推荐图标'))
    return
  }
  const targetId = productId.value
  const reqSeq = ++iconPickSeq
  const initialIcon = mainProduct.value?.iconUrl || ''
  aiRecommendingIcon.value = true
  try {
    const res = await recommendIotProductIconWithOortCloud({
      name: mainProduct.value?.name || '',
      category: mainProduct.value?.category || '',
      nodeType: mainProduct.value?.nodeType || '',
      protocolType: mainProduct.value?.protocolType || '',
      description: mainProduct.value?.description || '',
      traitCodes: mainTraits
    })
    if (reqSeq !== iconPickSeq || targetId !== productId.value) return
    const picked = res?.data?.iconKey
    if (!picked) {
      throw new Error(tp('未获取到有效的 AI 推荐图标'))
    }
    if ((mainProduct.value?.iconUrl || '') !== initialIcon) {
      try {
        await ElMessageBox.confirm(
          tp('生成期间图标已手动修改，是否使用 AI 推荐结果覆盖当前图标？'),
          tp('覆盖确认'),
          { type: 'warning', confirmButtonText: tp('覆盖'), cancelButtonText: tp('保留当前修改') }
        )
      } catch {
        return
      }
    }
    mainProduct.value.iconUrl = picked
    const preset = iconPresets.find(i => i.key === picked)
    const reason = res?.data?.reason ? `：${res.data.reason}` : ''
    const modelTag = res?.data?.modelName ? ` (${res.data.modelName})` : ''
    ElMessage.success(`${tp('AI 已推荐')}「${tp(preset?.label || picked)}」${reason}${modelTag}`)
  } catch (err) {
    if (reqSeq !== iconPickSeq || targetId !== productId.value) return
    const msg = String(err?.message || '')
    ElMessage.warning(
      msg.includes('OortCloud')
        ? tp('请先点击右上角 OortCloud 完成登录授权，或在「大模型管理」中授权 OortCloud')
        : (msg || tp('AI 图标推荐失败'))
    )
  } finally {
    if (reqSeq === iconPickSeq) aiRecommendingIcon.value = false
  }
}

function pushDetailUndoSnapshot(prev) {
  if (detailUndoStack.value[detailUndoStack.value.length - 1] === prev) return
  detailUndoStack.value.push(prev)
  if (detailUndoStack.value.length > 30) detailUndoStack.value.shift()
  detailRedoStack.value = []
}

function onDetailHtmlInput() {
  clearTimeout(detailInputDebounceTimer)
  detailInputDebounceTimer = setTimeout(() => {
    commitDetailHistorySnapshot()
  }, 400)
}

function commitDetailHistorySnapshot() {
  const current = mainProduct.value.detailHtml || ''
  if (current !== lastDetailCommittedText) {
    pushDetailUndoSnapshot(lastDetailCommittedText)
    lastDetailCommittedText = current
  }
}

function applyDetailFormat(mode) {
  detailPreviewMode.value = false
  const el = detailHtmlInputRef.value
  const current = mainProduct.value.detailHtml || ''
  pushDetailUndoSnapshot(current)
  const start = el && typeof el.selectionStart === 'number' ? el.selectionStart : current.length
  const end = el && typeof el.selectionEnd === 'number' ? el.selectionEnd : current.length
  const selected = current.slice(start, end)
  let wrapped = selected
  let cursorOffset = 0
  if (mode === 'bold') {
    wrapped = `**${selected || '加粗文本'}**`
  } else if (mode === 'italic') {
    wrapped = `*${selected || '斜体文本'}*`
  } else if (mode === 'underline') {
    wrapped = `<u>${selected || '下划线文本'}</u>`
  } else if (mode === 'strike') {
    wrapped = `~~${selected || '删除线文本'}~~`
  } else if (mode === 'h2') {
    wrapped = `\n## ${selected || '章节标题'}\n`
  } else if (mode === 'list') {
    const lines = (selected || '列表项说明').split(/\r?\n/).map(line => (line.startsWith('- ') ? line : `- ${line}`))
    wrapped = `\n${lines.join('\n')}\n`
  } else if (mode === 'link') {
    const label = selected || '链接文字'
    ElMessageBox.prompt(tp('请输入链接地址（支持 https:// 或相对路径）'), tp('插入链接'), {
      confirmButtonText: tp('插入'),
      cancelButtonText: tp('取消'),
      inputValue: 'https://',
      inputValidator: v => /^https?:\/\/.+|^\/.+/.test(String(v || '').trim()) || tp('请输入合法的链接地址')
    }).then(({ value }) => {
      const insertText = `[${label}](${String(value).trim()})`
      const latest = String(mainProduct.value.detailHtml || '')
      const nextText = `${latest.slice(0, start)}${insertText}${latest.slice(end)}`
      mainProduct.value.detailHtml = nextText
      lastDetailCommittedText = nextText
    }).catch(() => {})
    return
  } else if (mode === 'code') {
    wrapped = `\`${selected || '字段标识'}\``
  }
  const nextText = `${current.slice(0, start)}${wrapped}${current.slice(end)}`
  mainProduct.value.detailHtml = nextText
  lastDetailCommittedText = nextText
  cursorOffset = start + wrapped.length
  if (el) {
    requestAnimationFrame(() => {
      el.focus()
      el.setSelectionRange(cursorOffset, cursorOffset)
    })
  }
}

function escapeHtml(raw) {
  return String(raw || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

const renderedDetailHtml = computed(() => {
  const escaped = escapeHtml(mainProduct.value?.detailHtml || '')
  if (!escaped.trim()) return `<span style="color:#94a3b8">${escapeHtml(tp('暂无详细介绍内容'))}</span>`
  return escaped
    .replace(/^##\s+(.+)$/gm, '<h3 style="margin:8px 0 4px;font-size:15px">$1</h3>')
    .replace(/&lt;u&gt;([\s\S]*?)&lt;\/u&gt;/g, '<u>$1</u>')
    .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
    .replace(/~~([^~]+)~~/g, '<s>$1</s>')
    .replace(/\*([^*]+)\*/g, '<em>$1</em>')
    .replace(/`([^`]+)`/g, '<code style="background:#eef2ff;padding:1px 4px;border-radius:4px">$1</code>')
    .replace(/\[([^\]]+)\]\((https?:\/\/[^\s)]+)\)/g, '<a href="$2" target="_blank" rel="noopener noreferrer">$1</a>')
    .replace(/^- (.+)$/gm, '<div style="padding-left:14px">• $1</div>')
    .replace(/\r?\n/g, '<br />')
})

function undoDetailHtml() {
  if (!detailUndoStack.value.length) return
  const current = mainProduct.value.detailHtml || ''
  detailRedoStack.value.push(current)
  const prev = detailUndoStack.value.pop()
  mainProduct.value.detailHtml = prev
  lastDetailCommittedText = prev
}

function redoDetailHtml() {
  if (!detailRedoStack.value.length) return
  const current = mainProduct.value.detailHtml || ''
  detailUndoStack.value.push(current)
  const next = detailRedoStack.value.pop()
  mainProduct.value.detailHtml = next
  lastDetailCommittedText = next
}

function clearDetailHtml() {
  if (!mainProduct.value.detailHtml) return
  pushDetailUndoSnapshot(mainProduct.value.detailHtml)
  mainProduct.value.detailHtml = ''
  lastDetailCommittedText = ''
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
    let nextId = `${src.identifier.slice(0, 59)}_copy`
    let n = 2
    while (existingIds.has(nextId)) {
      const suffix = `_copy_${n++}`
      nextId = src.identifier.slice(0, 64 - suffix.length) + suffix
    }
    existingIds.add(nextId)
    tsl.value.properties.push({
      ...JSON.parse(JSON.stringify(src)),
      identifier: nextId,
      name: `${src.name || src.identifier} (${tp('副本')})`
    })
    count++
  }
  if (count > 0 && (tsl.value.properties || []).length > DEFAULT_COLLAPSE_LIMITS.properties) {
    propsTableExpanded.value = true
  }
  ElMessage.success(`${tp('已复制')} ${count} ${tp('个属性字段')}`)
  rebuildFeedSampleJson()
}

function formatImpactSummary(analysis) {
  const r = analysis?.refs || {}
  const parts = []
  if (r.triggers?.length) parts.push(`${tp('触发器')} ${r.triggers.length}`)
  if (r.schedules?.length) parts.push(`${tp('定时任务')} ${r.schedules.length}`)
  if (r.routes?.length) parts.push(`${tp('数据库字段映射')} ${r.routes.length}`)
  if (r.codecs?.length) parts.push(`${tp('编解码规则')} ${r.codecs.length}`)
  if (r.gateways?.length) parts.push(`${tp('网关映射')} ${r.gateways.length}`)
  if (r.viewConfig?.length) parts.push(`${tp('详情视图')} ${r.viewConfig.length}`)
  return parts.join('、')
}

async function migrateRenamedIdentifierReferences(kind, oldId, newId, analysis) {
  const targetId = activeWorkingProductId.value
  if (!targetId || !analysis?.refs) return
  const { triggers: refTrigs, schedules: refScheds, routes: refRoutes } = analysis.refs
  if (kind === 'property') {
    for (const trig of refTrigs || []) {
      await saveIotTrigger(targetId, { ...trig, identifier: newId })
    }
    for (const r of refRoutes || []) {
      const cfg = parseRouteConfig(r.configJson)
      if (Array.isArray(cfg.fieldMappings)) {
        const nextMappings = cfg.fieldMappings.map(m => m?.sourceField === oldId ? { ...m, sourceField: newId } : m)
        await saveIotRoute(targetId, { ...r, configJson: JSON.stringify({ ...cfg, fieldMappings: nextMappings }) })
      }
    }
    if (refTrigs?.length) await reloadTriggers()
    if (refRoutes?.length) {
      const rRes = await listIotRoutes(targetId)
      routes.value = rRes?.data || []
    }
  } else {
    for (const trig of refTrigs || []) {
      await saveIotTrigger(targetId, { ...trig, linkageServiceIdentifier: newId })
    }
    for (const sched of refScheds || []) {
      await saveIotSchedule(targetId, { ...sched, serviceIdentifier: newId })
    }
    if (refTrigs?.length) await reloadTriggers()
    if (refScheds?.length) await reloadSchedules()
  }
}

async function removePropertyAt(row, fallback = 0) {
  const list = tsl.value.properties || []
  const idx = findPropIndex(row, fallback)
  if (idx < 0 || idx >= list.length) return
  const removedId = list[idx]?.identifier || row?.identifier
  if (removedId) {
    const analysis = analyzeIdentifierReferences({
      kind: 'property',
      identifier: removedId,
      triggers: triggers.value,
      schedules: schedules.value,
      routes: routes.value,
      codecs: codecs.value,
      viewConfig: tsl.value.viewConfig
    })
    if (analysis.total > 0) {
      try {
        await ElMessageBox.confirm(
          `${tp('属性')}「${removedId}」${tp('正被以下配置引用')}：${formatImpactSummary(analysis)}。${tp('删除后相关规则可能失效，确定继续删除吗？')}`,
          tp('删除引用影响提示'),
          { type: 'warning', confirmButtonText: tp('仍要删除'), cancelButtonText: tp('取消') }
        )
      } catch {
        return
      }
    }
  }
  const [removed] = list.splice(idx, 1)
  const finalId = removed?.identifier || removedId
  if (finalId) {
    selectedPropRows.value = selectedPropRows.value.filter(r => r.identifier !== finalId)
    tsl.value = reconcileViewConfigOnPropertyDelete(tsl.value, [finalId], DETAIL_BASE_FIELDS)
    defaultViewKeys.value = getEditorDefaultViewKeys(tsl.value.viewConfig)
  }
  rebuildFeedSampleJson()
}

async function deleteSelectedProps() {
  if (!selectedPropRows.value.length) return
  const ids = selectedPropRows.value.map(r => r.identifier).filter(Boolean)
  const impacted = ids.filter(id => analyzeIdentifierReferences({
    kind: 'property',
    identifier: id,
    triggers: triggers.value,
    schedules: schedules.value,
    routes: routes.value,
    codecs: codecs.value,
    viewConfig: tsl.value.viewConfig
  }).total > 0)
  if (impacted.length) {
    try {
      await ElMessageBox.confirm(
        `${tp('以下属性存在引用关系')}：${impacted.join('、')}。${tp('删除后相关规则/映射可能失效，确定继续批量删除吗？')}`,
        tp('批量删除引用影响提示'),
        { type: 'warning', confirmButtonText: tp('仍要删除'), cancelButtonText: tp('取消') }
      )
    } catch {
      return
    }
  }
  const removeIds = new Set(ids)
  tsl.value.properties = (tsl.value.properties || []).filter(p => !removeIds.has(p.identifier))
  selectedPropRows.value = []
  tsl.value = reconcileViewConfigOnPropertyDelete(tsl.value, [...removeIds], DETAIL_BASE_FIELDS)
  defaultViewKeys.value = getEditorDefaultViewKeys(tsl.value.viewConfig)
  rebuildFeedSampleJson()
}

function removeEventAt(idx) {
  if (idx >= 0 && idx < (tsl.value.events || []).length) {
    tsl.value.events.splice(idx, 1)
  }
}

async function removeServiceAt(idx) {
  const list = tsl.value.services || []
  if (idx < 0 || idx >= list.length) return
  const svcId = list[idx]?.identifier
  if (svcId) {
    const analysis = analyzeIdentifierReferences({
      kind: 'service',
      identifier: svcId,
      triggers: triggers.value,
      schedules: schedules.value,
      codecs: codecs.value
    })
    if (analysis.total > 0) {
      try {
        await ElMessageBox.confirm(
          `${tp('控制指令')}「${svcId}」${tp('正被以下配置引用')}：${formatImpactSummary(analysis)}。${tp('删除后相关联动/定时任务可能失效，确定继续删除吗？')}`,
          tp('删除引用影响提示'),
          { type: 'warning', confirmButtonText: tp('仍要删除'), cancelButtonText: tp('取消') }
        )
      } catch {
        return
      }
    }
  }
  list.splice(idx, 1)
}

function formatViewCardSubtitle(card) {
  if (card?.key === 'detail' && card.detailSummary) {
    if (card.detailSummary.configured) {
      return `${tp('基础')} ${card.detailSummary.baseCount}/${card.detailSummary.totalBaseCount} · ${tp('属性')} ${card.detailSummary.propCount}`
    }
    return `${tp('默认全选基础信息')} · ${tp('点击配置显示字段')}`
  }
  return tp(card?.sub || '')
}

function openDetailViewConfigDialog() {
  detailViewConfigVisible.value = true
}

function handleApplyDetailViewConfig(selection) {
  tsl.value = applyDetailViewConfig(tsl.value, selection, DETAIL_BASE_FIELDS)
  defaultViewKeys.value = getEditorDefaultViewKeys(tsl.value.viewConfig)
  ElMessage.success(tp('已应用到当前编辑内容，发布版本后生效'))
}

function openEditorViewTarget(card) {
  if (card?.key === 'telemetry') return openControlTargetDialog('telemetry', card)
  if (!card?.target) return
  if (card.target.tab) activeTab.value = card.target.tab
  if (card.target.channel) switchBizChannel(card.target.channel)
  if (card.key === 'av') {
    avStage.value = workingDevices.value.length ? 'feed' : 'from'
  } else if (card.target.stage) {
    selectStage(card.target.stage)
  }
  if (card.target.subTab) {
    toSubTab.value = card.target.subTab
  }
}

function handleViewCardClick(card) {
  if (!card) return
  if (card.primaryActionCommand === 'configureDetail') {
    openDetailViewConfigDialog()
    return
  }
  openEditorViewTarget(card)
}

function exportSchemaView(card) {
  const payload = buildSchemaViewExportPayload({
    card,
    product: workingProduct.value,
    currentModel: currentModel.value,
    tsl: tsl.value,
    baseFieldDefs: DETAIL_BASE_FIELDS
  })
  const blob = new Blob([JSON.stringify(payload, null, 2)], { type: 'application/json;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `${workingProduct.value.productKey || 'model'}-${card.key}-schema.json`
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  URL.revokeObjectURL(url)
  ElMessage.success(tp('界面配置 JSON 已导出'))
}

function handleViewCardAction(cmd, card) {
  if (cmd === 'configureDetail') {
    openDetailViewConfigDialog()
    return
  }
  if (cmd === 'openView') {
    openEditorViewTarget(card)
    return
  }
  if (cmd === 'openMatchedPage') {
    if (card?.matchedPagePath) {
      router.push(card.matchedPagePath)
    }
    return
  }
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
    const result = toggleEditorDefaultViewKey(tsl.value, card.key, DETAIL_BASE_FIELDS)
    tsl.value = result.tsl
    defaultViewKeys.value = result.defaultViewKeys
    ElMessage.success(
      result.added
        ? tp('已加入编辑器默认分组（保存草稿后持久化）')
        : tp('已移出编辑器默认分组（保存草稿后持久化）')
    )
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
  selectedPlazaTagSource.value = null
}

function formatPlazaPresetLabel(item) {
  if (!item) return ''
  const proto = item.protocol || item.codecType || ''
  return proto ? `${item.name} (${proto})` : String(item.name || '')
}

function formatPlazaScriptKind(item) {
  const ct = String(item?.codecType || '').toUpperCase()
  if (ct === 'JSONPATH') return 'JSONPath'
  if (item?.language) return String(item.language)
  return formatCodecType(ct)
}

async function loadPlazaProtoPresets(force = false) {
  const preferUid = String(workingProduct.value?.sourceDeploymentUid || '').trim()
  if (!force && plazaPresetState.loaded && plazaPresetState.loadedForUid === preferUid && !plazaPresetState.error) {
    return
  }
  const reqSeq = ++plazaPresetLoadSeq
  plazaPresetState.loading = true
  plazaPresetState.error = ''
  try {
    const res = await listPlazaParsers({
      parserKind: 'SCRIPT',
      preferThingModelUid: preferUid || undefined,
      pageNum: 1,
      pageSize: 100
    })
    if (reqSeq !== plazaPresetLoadSeq) return
    plazaPresetState.rows = Array.isArray(res?.data?.rows) ? res.data.rows.filter(row => matchesPlazaKind(row.codecType)) : []
    plazaPresetState.loaded = true
    plazaPresetState.loadedForUid = preferUid
  } catch (err) {
    if (reqSeq !== plazaPresetLoadSeq) return
    plazaPresetState.error = err?.response?.data?.msg || err?.msg || err?.message || tp('开发广场服务暂不可用，请稍后重试')
  } finally {
    if (reqSeq === plazaPresetLoadSeq) plazaPresetState.loading = false
  }
}

function onProtoPresetDropdownVisible(visible) {
  if (visible) {
    void loadPlazaProtoPresets(false)
  }
}

function openPlazaProtoPickerDialog() {
  plazaProtoPickerDialog.busy = false
  plazaProtoPickerDialog.visible = true
}

function applyClassifiedPlazaParser(parserData) {
  if (!matchesPlazaKind(parserData?.codecType)) return ElMessage.warning(tp('解析器类型不匹配，请刷新后重试'))
  const routed = classifyPlazaParserImport(parserData)
  if (routed.action === 'LOAD_TAGS') {
    editingTagCodecId.value = ''
    protoTagName.value = routed.source.name || ''
    protoTagEnableOnSave.value = !findOverlappingActiveUplinkCodec(codecs.value || [])
    protoTags.value = routed.tokens.map(tok =>
      buildProtoToken(tok.kind, tok.prefix, tok.suffix, tok.value, tok.editable)
    )
    dryRun.codecId = '__TAG_BUILDER__'
    dryRun.payloadFormat = routed.payloadFormat
    if (routed.mappingJson) {
      dryRun.mappingJson = routed.mappingJson
      dryRun.showMapping = true
    }
    selectedPlazaTagSource.value = routed.source
    if (showProtoTagLuaPreview.value) {
      void refreshProtoTagServerLua()
    }
    ElMessage.success(`${tp('已从开发广场引入协议标签')}「${routed.source.name}」`)
    return
  }
  presetProtoKey.value = ''
  openCodecDialog(null, {
    editorView: 'code',
    prefillName: routed.fields.name,
    prefillScript: routed.fields.scriptContent,
    codecType: routed.fields.codecType,
    direction: routed.fields.direction,
    mappingJson: routed.fields.mappingJson || '{}',
    sourceParserUid: routed.fields.sourceParserUid,
    sourceParserVersion: routed.fields.sourceParserVersion,
    showAdvanced: routed.showAdvanced,
    plazaSelected: {
      verifyStatus: parserData.verifyStatus,
      name: routed.fields.name,
      version: routed.fields.sourceParserVersion || '1.0.0',
      codecType: routed.fields.codecType
    }
  })
  ElMessage.info(`${tp('已带入解释器编辑器')}：「${routed.fields.name}」，${tp('确认后即可保存')}`)
}

function onProtoTagPlazaPickerSelect(fields, verifyStatus) {
  plazaProtoPickerDialog.visible = false
  if (String(fields?.codecType || '').toUpperCase() === 'TAG_RULE' && fields?.sourceParserUid) {
    presetProtoKey.value = `plaza:${fields.sourceParserUid}`
  }
  applyClassifiedPlazaParser({ ...fields, verifyStatus })
}

async function applyPresetProtocol(key) {
  if (!key) {
    selectedPlazaTagSource.value = null
    return
  }
  const keyStr = String(key)
  if (keyStr.startsWith('plaza:')) {
    const uid = keyStr.slice(6).trim()
    if (!uid) return
    const reqSeq = ++plazaPresetApplySeq
    const targetId = activeWorkingProductId.value
    plazaPresetState.applying = true
    try {
      const res = await getPlazaParserDetail(uid)
      if (reqSeq !== plazaPresetApplySeq || targetId !== activeWorkingProductId.value) return
      if (!res?.data) throw new Error(tp('未获取到解析器详情'))
      applyClassifiedPlazaParser(res.data)
    } catch (err) {
      if (reqSeq !== plazaPresetApplySeq) return
      presetProtoKey.value = ''
      ElMessage.error(err?.response?.data?.msg || err?.msg || err?.message || tp('解析器加载失败，请重试'))
    } finally {
      if (reqSeq === plazaPresetApplySeq) plazaPresetState.applying = false
    }
    return
  }
  selectedPlazaTagSource.value = null
  if (!editingTagCodecId.value) {
    protoTagEnableOnSave.value = !findOverlappingActiveUplinkCodec(codecs.value || [])
  }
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
      buildProtoToken('data', 'STR?', '', '', false),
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

watch(recordFromSubTab, nextTab => {
  if (nextTab === 'tags') {
    if (!editingTagCodecId.value) {
      protoTagEnableOnSave.value = !findOverlappingActiveUplinkCodec(codecs.value || [])
    }
    void loadPlazaProtoPresets(false)
  }
})

function startNewProtoTagRule() {
  editingTagCodecId.value = ''
  protoTagName.value = ''
  protoTagEnableOnSave.value = !findOverlappingActiveUplinkCodec(codecs.value || [])
  protoTags.value = []
  presetProtoKey.value = ''
  selectedPlazaTagSource.value = null
  dryRun.codecId = '__TAG_BUILDER__'
  dryRun.mappingJson = ''
  dryRun.result = null
}

function loadSavedTagCodec(codec, { switchTab = false } = {}) {
  const hydrated = hydrateSavedTagRuleCodec(codec)
  if (!hydrated.ok) {
    ElMessage.warning(`${tp('该协议标签规则格式无法拆解为积木')}：${hydrated.error}`)
    return false
  }
  editingTagCodecId.value = hydrated.id
  protoTagName.value = hydrated.name
  protoTagEnableOnSave.value = hydrated.enabled
  protoTags.value = hydrated.tokens.map(tok =>
    buildProtoToken(tok.kind, tok.prefix, tok.suffix, tok.value, tok.editable)
  )
  presetProtoKey.value = ''
  selectedPlazaTagSource.value = hydrated.source
  dryRun.codecId = '__TAG_BUILDER__'
  dryRun.payloadFormat = hydrated.payloadFormat
  dryRun.mappingJson = hydrated.mappingJson
  dryRun.showMapping = Boolean(hydrated.mappingJson)
  dryRun.result = null
  if (showProtoTagLuaPreview.value) {
    void refreshProtoTagServerLua()
  }
  if (switchTab) {
    recordFromSubTab.value = 'tags'
  }
  return true
}

function openSavedTagCodecInBuilder(codec) {
  loadSavedTagCodec(codec, { switchTab: true })
}

function toggleProtoTagLuaPreview() {
  showProtoTagLuaPreview.value = !showProtoTagLuaPreview.value
  if (showProtoTagLuaPreview.value) {
    void refreshProtoTagServerLua()
  }
}

async function refreshProtoTagServerLua() {
  const rule = compiledProtoTagString.value.trim()
  if (!rule) {
    protoTagServerLua.script = protoTagLuaPreview.value
    protoTagServerLua.source = 'local'
    return
  }
  const targetId = activeWorkingProductId.value
  if (!targetId) return
  protoTagServerLua.loading = true
  try {
    const compiledRes = await compileIotCodecToLua(targetId, {
      codecType: 'TAG_RULE',
      scriptContent: rule,
      mappingJson: String(dryRun.mappingJson || '').trim() || '{}'
    })
    if (targetId !== activeWorkingProductId.value) return
    const lua = compiledRes?.data?.luaScript
    if (lua) {
      protoTagServerLua.script = lua
      protoTagServerLua.source = 'server'
    } else {
      protoTagServerLua.script = protoTagLuaPreview.value
      protoTagServerLua.source = 'local'
    }
  } catch {
    protoTagServerLua.script = protoTagLuaPreview.value
    protoTagServerLua.source = 'local'
  } finally {
    protoTagServerLua.loading = false
  }
}

const protoTagLuaPreview = computed(() =>
  compileProtoTagsPreviewLua(compiledProtoTagString.value || '[H:#AA] [S:,] [D?] [TE:0D0A]', dryRun.mappingJson)
)

watch([compiledProtoTagString, () => dryRun.mappingJson], () => {
  if (!showProtoTagLuaPreview.value) return
  clearTimeout(protoTagPreviewTimer)
  protoTagPreviewTimer = setTimeout(() => {
    void refreshProtoTagServerLua()
  }, 350)
})

async function saveProtoTagsAsCodec(options = {}) {
  const saveAsNew = Boolean(options && options.saveAsNew === true)
  const targetCodecId = saveAsNew ? '' : editingTagCodecId.value
  const built = buildTagRuleCodecPayload({
    id: targetCodecId,
    name: protoTagName.value,
    fallbackName: `${tp('协议标签解析规则')} (${selectedProtocol.value})`,
    rule: compiledProtoTagString.value,
    mappingJson: dryRun.mappingJson,
    enabled: protoTagEnableOnSave.value,
    source: selectedPlazaTagSource.value
  })
  if (!built.ok) {
    ElMessage.warning(tp(built.error))
    return
  }
  if (![built.payload.name, built.payload.scriptContent, built.payload.mappingJson].every(s => isSafeCodecText(s || ''))) {
    ElMessage.error(tp('规则含原生驱动引用、二进制内容或超出长度限制'))
    return
  }
  const targetId = activeWorkingProductId.value
  const seq = workingLoadSeq
  savingProtoTag.value = true
  try {
    const savedRes = await saveIotCodec(targetId, built.payload)
    if (seq !== workingLoadSeq || targetId !== activeWorkingProductId.value) return
    const saved = savedRes?.data
    const res = await listIotCodecs(targetId)
    if (seq !== workingLoadSeq || targetId !== activeWorkingProductId.value) return
    codecs.value = res?.data || []
    const nextId = saved?.id || targetCodecId
    const nextEnabled = Number(saved?.enabled ?? built.payload.enabled) !== 0
    editingTagCodecId.value = nextId
    protoTagName.value = saved?.name || built.payload.name
    protoTagEnableOnSave.value = nextEnabled
    const baseMsg = targetCodecId ? tp('已更新协议标签规则') : tp('已保存协议标签规则')
    const stateMsg = nextEnabled ? tp('（当前已生效）') : tp('（已保存为备选，未影响当前生效解释器）')
    ElMessage.success(`${baseMsg}${stateMsg}`)
  } finally {
    savingProtoTag.value = false
  }
}

async function openProtoTagsInLuaEditor() {
  const rule = compiledProtoTagString.value.trim() || '[H:#AA] [S:,] [D?] [TE:0D0A]'
  const compiledRes = await compileIotCodecToLua(activeWorkingProductId.value, {
    codecType: 'TAG_RULE',
    scriptContent: rule,
    mappingJson: String(dryRun.mappingJson || '').trim() || '{}'
  })
  const luaScript = compiledRes?.data?.luaScript
  if (!luaScript) return
  const sampleFormat = (rule.includes('[HE:') || rule.includes('[DE[') || rule.includes('[CRC')) ? 'HEX' : 'ASCII'
  const samplePayload = (dryRun.payload?.trim() && dryRun.payloadFormat === sampleFormat)
    ? dryRun.payload
    : (sampleFormat === 'ASCII' ? '#AA,26.5,60\r\n' : '55 00 01 09 02 58 DD 7A')
  const plazaSrc = selectedPlazaTagSource.value
  openCodecDialog(null, {
    editorView: 'visual',
    prefillName: plazaSrc?.name || `${tp('协议标签解析规则')} (${selectedProtocol.value})`,
    prefillScript: luaScript,
    direction: 'UPLINK',
    mappingJson: String(dryRun.mappingJson || '').trim() || '{}',
    sourceParserUid: plazaSrc?.uid,
    sourceParserVersion: plazaSrc?.version,
    sampleHint: { format: sampleFormat, payload: samplePayload }
  })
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
  const value = String(txt ?? '')
  try {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      await navigator.clipboard.writeText(value)
      ElMessage.success(tp('已复制到剪贴板'))
      return
    }
  } catch { /* fall through to textarea fallback */ }
  try {
    const ta = document.createElement('textarea')
    ta.value = value
    ta.style.position = 'fixed'
    ta.style.opacity = '0'
    document.body.appendChild(ta)
    ta.select()
    const ok = document.execCommand('copy')
    document.body.removeChild(ta)
    if (ok) ElMessage.success(tp('已复制到剪贴板'))
    else ElMessage.info(tp('请手动复制预览内容'))
  } catch {
    ElMessage.info(tp('请手动复制预览内容'))
  }
}

function resetModelState() {
  clearFeedTimer()
  feedIntervalSeconds.value = 0
  feedFreqPopoverVisible.value = false
  loadedProductId.value = ''
  loadError.value = ''
  loadedWorkingProductId.value = ''
  workingLoadError.value = ''
  savingDraft.value = false
  publishing.value = false
  savingInfo.value = false
  detailsExpanded.value = false
  traitsExpanded.value = false
  propsTableExpanded.value = false
  eventsTableExpanded.value = false
  shadowPropsExpanded.value = false
  servicesTableExpanded.value = false
  mainProduct.value = {}
  workingProduct.value = {}
  mainDetailBaseline.value = ''
  workingBaseline.value = ''
  currentModel.value = null
  coverImages.value = []
  detailUndoStack.value = []
  detailRedoStack.value = []
  tsl.value = createEmptyTsl()
  defaultViewKeys.value = [...DEFAULT_EDITOR_VIEW_KEYS]
  selectedTraits.value = []
  propKeyword.value = ''
  selectedPropRows.value = []
  workingDevices.value = []
  allTenantDevices.value = []
  activeSubProductId.value = ''
  workingSwitching.value = false
  subModels.value = []
  allProductsForSub.value = []
  codecs.value = []
  triggers.value = []
  referencedTriggers.value = []
  selectedTriggerRows.value = []
  schedules.value = []
  selectedScheduleRows.value = []
  routes.value = []
  northboundApps.value = []
  integrationDoc.value = null
  videoIntegration.value = null
  feedForm.deviceId = ''
  feedForm.jsonText = '{}'
  feedResult.value = null
  protoTags.value = []
  editingTagCodecId.value = ''
  protoTagName.value = ''
  protoTagEnableOnSave.value = false
  savingProtoTag.value = false
  presetProtoKey.value = ''
  selectedPlazaTagSource.value = null
  dryRun.codecId = '__TAG_BUILDER__'
  dryRun.payload = ''
  dryRun.result = null
  aiGeneratingSummary.value = false
  aiGeneratingTsl.value = false
  aiTslPopoverVisible.value = false
  aiTslFeedback.value = null
  aiTslError.value = ''
  aiTslUndoSnapshot.value = null
  aiTslPreviewDialog.visible = false
  routeLogDrawer.visible = false
  protocolConnectDialogVisible.value = false
  Object.keys(workingLoadErrors).forEach(k => { workingLoadErrors[k] = '' })
  detailViewConfigVisible.value = false
  iconLibraryDialog.visible = false
  tslJsonDialog.visible = false
  tagSpecDialogVisible.value = false
  batchTagDialog.visible = false
  viewMetaDialog.visible = false
  viewMetaDialog.card = null
  propDialog.visible = false
  eventDialog.visible = false
  serviceDialog.visible = false
  controlTargetDialog.visible = false
  triggerDialog.visible = false
  alarmDrawer.visible = false
  scheduleDialog.visible = false
  scheduleLogDrawer.visible = false
  webhookDialog.visible = false
  ossRouteDialog.visible = false
  codecDialog.visible = false
  restreamDialog.visible = false
  mqDialog.visible = false
  dbDialog.visible = false
  ddlPreviewDialog.visible = false
  northboundDialog.visible = false
  nbSecretModal.visible = false
  addSubModelDialog.visible = false
  subModelMoreDialog.visible = false
}

async function loadAll() {
  const targetId = productId.value
  if (!targetId) return false
  const seq = ++loadSeq
  loading.value = true
  loadError.value = ''
  try {
    const [tslRes, traitsRes, subModelRes] = await Promise.allSettled([
      getIotProductTsl(targetId),
      listIotTraits(),
      listIotProductSubModels(targetId)
    ])
    if (seq !== loadSeq || targetId !== productId.value) return false
    let mainTslPayload = null
    if (tslRes.status === 'fulfilled' && tslRes.value?.data?.product?.id === targetId && tslRes.value.data.tsl) {
      mainTslPayload = tslRes.value.data
      mainProduct.value = {
        ...(mainTslPayload.product || {}),
        protocolType: normalizeProtocolValue(mainTslPayload.product?.protocolType)
      }
      try {
        const parsed = JSON.parse(mainProduct.value.coverImagesJson || '[]')
        coverImages.value = Array.isArray(parsed) ? parsed.slice(0, 5) : []
      } catch {
        coverImages.value = []
      }
      mainDetailBaseline.value = buildMainDetailSnapshot(mainProduct.value, coverImages.value)
      loadedProductId.value = targetId
      loadError.value = ''
    } else {
      const errReason = tslRes.status === 'rejected' ? tslRes.reason : null
      loadError.value = errReason?.response?.data?.msg || errReason?.message || tp('加载设备模型失败，为避免覆盖数据已暂停保存，请重新加载')
    }
    if (traitsRes.status === 'fulfilled') allTraits.value = traitsRes.value?.data || []
    if (subModelRes.status === 'fulfilled') {
      subModels.value = Array.isArray(subModelRes.value?.data) ? subModelRes.value.data : []
    }
    listIotDevices()
      .then(res => {
        if (seq === loadSeq && targetId === productId.value) {
          allTenantDevices.value = res?.data || []
        }
      })
      .catch(() => {})
    if (activeSubProductId.value && !subModels.value.some(item => item.subProductId === activeSubProductId.value)) {
      activeSubProductId.value = ''
    }
    const targetWorkingId = activeWorkingProductId.value
    await loadWorkingModel(targetWorkingId, targetWorkingId === targetId ? mainTslPayload : null)
    return loadedProductId.value === targetId && !loadError.value
  } finally {
    if (seq === loadSeq) {
      loading.value = false
    }
  }
}

async function saveProductInfo() {
  if (!canSaveMainInfo.value) {
    ElMessage.warning(tp('模型数据尚未加载完成，无法保存'))
    return false
  }
  const cleanName = String(mainProduct.value?.name || '').trim()
  if (!cleanName) {
    ElMessage.warning(tp('请输入设备模型名称'))
    return false
  }
  if (savingInfo.value || savingDraft.value || publishing.value) return false
  const targetId = productId.value
  const seq = loadSeq
  const opSeq = ++persistOpSeq
  savingInfo.value = true
  try {
    mainProduct.value.name = cleanName
    mainProduct.value.coverImagesJson = JSON.stringify(coverImages.value)
    // Send only basic-info fields so we never clobber concurrently saved traitCodesJson.
    const basicPatch = {
      id: targetId,
      name: cleanName,
      vendor: mainProduct.value.vendor,
      nodeType: mainProduct.value.nodeType,
      protocolType: mainProduct.value.protocolType,
      category: mainProduct.value.category,
      serialParams: mainProduct.value.serialParams,
      iconUrl: mainProduct.value.iconUrl,
      description: mainProduct.value.description,
      detailHtml: mainProduct.value.detailHtml,
      coverImagesJson: mainProduct.value.coverImagesJson
    }
    const res = await updateIotProduct(targetId, basicPatch)
    if (targetId !== productId.value || seq !== loadSeq) return false
    if (res?.data && typeof res.data === 'object') {
      mainProduct.value = {
        ...mainProduct.value,
        ...res.data,
        protocolType: normalizeProtocolValue(res.data.protocolType ?? mainProduct.value.protocolType)
      }
    }
    mainDetailBaseline.value = buildMainDetailSnapshot(mainProduct.value, coverImages.value)
    if (!isEditingSubModel.value) {
      workingProduct.value = { ...workingProduct.value, ...mainProduct.value }
      selectedProtocol.value = mapCanonicalToSidebarProtocol(mainProduct.value.protocolType)
      if (recordStage.value === 'doc') void loadDoc()
    }
    ElMessage.success(tp('模型基本信息已保存'))
    return true
  } catch {
    return false
  } finally {
    if (opSeq === persistOpSeq) {
      savingInfo.value = false
    }
  }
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
  if (!canSaveWorkingModel.value || aiGeneratingTsl.value || savingDraft.value || publishing.value) return
  const metaSource = isEditingSubModel.value ? workingProduct.value : mainProduct.value
  const modelName = String(metaSource?.name || '').trim()
  if (!modelName) {
    if (!auto) ElMessage.warning(tp('请输入设备模型名称'))
    return
  }
  const targetId = activeWorkingProductId.value
  const seq = workingLoadSeq
  const opSeq = ++aiOpSeq
  aiGeneratingTsl.value = true
  aiTslError.value = ''
  try {
    const previousSnapshot = cloneTslSnapshot(tsl.value)
    const res = await generateIotTslWithOortCloud({
      productId: targetId,
      name: modelName,
      vendor: metaSource?.vendor,
      nodeType: metaSource?.nodeType,
      protocolType: metaSource?.protocolType,
      traitCodes: selectedTraits.value,
      description: metaSource?.description,
      detailHtml: metaSource?.detailHtml,
      userHint: String(userHint || '').trim() || undefined,
      existingTslJson: JSON.stringify(tsl.value || createEmptyTsl()),
      mode
    })
    if (seq !== workingLoadSeq || targetId !== activeWorkingProductId.value) return
    const data = res?.data || {}
    if (data.tsl) {
      if (JSON.stringify(tsl.value) !== JSON.stringify(previousSnapshot)) {
        ElMessage.warning(tp('生成期间物模型已修改，已保留你的编辑，请重新生成'))
        return
      }
      const nextTsl = mergeAiGeneratedTsl(data.tsl, previousSnapshot.viewConfig, DETAIL_BASE_FIELDS)
      const diff = computeTslDiff(previousSnapshot, nextTsl)
      const counts = {
        addedProperties: Number(data.addedProperties || diff.properties.added.length || 0),
        addedEvents: Number(data.addedEvents || diff.events.added.length || 0),
        addedServices: Number(data.addedServices || diff.services.added.length || 0),
        skippedDuplicates: Number(data.skippedDuplicates || 0)
      }
      aiTslPreviewDialog.summary = data.summary || ''
      aiTslPreviewDialog.mode = mode
      aiTslPreviewDialog.counts = counts
      aiTslPreviewDialog.diff = diff
      aiTslPreviewDialog.candidateTsl = nextTsl
      aiTslPreviewDialog.previousSnapshot = previousSnapshot
      aiTslPreviewDialog.targetId = targetId
      aiTslPreviewDialog.loadSeq = seq
      aiTslPreviewDialog.visible = true
      if (!auto) {
        ElMessage.info(tp('已生成 AI 草案，请在弹窗中核对差异后确认写入草稿'))
      }
    }
  } catch (err) {
    if (seq !== workingLoadSeq || targetId !== activeWorkingProductId.value) return
    const msg = String(err?.message || '')
    const friendly = msg.includes('OortCloud')
      ? tp('请先点击右上角 OortCloud 完成登录授权，或在「大模型管理」中授权 OortCloud')
      : (msg || tp('生成失败'))
    aiTslError.value = friendly
    if (!auto) ElMessage.warning(friendly)
  } finally {
    if (opSeq === aiOpSeq) {
      aiGeneratingTsl.value = false
    }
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
  if (!aiTslUndoSnapshot.value || !canSaveWorkingModel.value || aiGeneratingTsl.value || savingDraft.value || publishing.value) return
  const targetId = activeWorkingProductId.value
  const seq = workingLoadSeq
  const opSeq = ++persistOpSeq
  const restored = normalizeTslDocument(cloneTslSnapshot(aiTslUndoSnapshot.value), DETAIL_BASE_FIELDS)
  savingDraft.value = true
  try {
    const saveRes = await saveIotProductTsl(targetId, {
      tslJson: JSON.stringify(restored),
      traitCodes: selectedTraits.value
    })
    if (seq !== workingLoadSeq || targetId !== activeWorkingProductId.value) return
    tsl.value = restored
    defaultViewKeys.value = getEditorDefaultViewKeys(tsl.value.viewConfig)
    workingBaseline.value = buildWorkingModelSnapshot(tsl.value, selectedTraits.value)
    rebuildFeedSampleJson()
    applyPersistResponse(saveRes?.data, 'DRAFT')
    aiTslUndoSnapshot.value = null
    aiTslFeedback.value = null
    ElMessage.success(tp('已撤销本次 AI 生成并恢复原有主表'))
  } catch {
    return
  } finally {
    if (opSeq === persistOpSeq) {
      savingDraft.value = false
    }
  }
}

async function triggerAutoAiTslIfNeeded(forceFromCreate = false) {
  if (loading.value || workingSwitching.value || aiGeneratingTsl.value || !canSaveWorkingModel.value) return
  const pid = String(workingProduct.value?.id || activeWorkingProductId.value || '').trim()
  const modelName = String(workingProduct.value?.name || '').trim()
  if (!pid || !modelName || autoAiTslTriggeredIds.has(pid)) return
  const isEmptyTsl =
    !(tsl.value?.properties?.length) &&
    !(tsl.value?.events?.length) &&
    !(tsl.value?.services?.length)
  if (!forceFromCreate && !isEmptyTsl) return
  autoAiTslTriggeredIds.add(pid)
  await runAiGenerateTsl({ mode: 'MERGE', auto: true })
}

function discardAiTslPreview() {
  aiTslPreviewDialog.visible = false
  aiTslPreviewDialog.candidateTsl = null
  aiTslPreviewDialog.previousSnapshot = null
  aiTslPreviewDialog.diff = null
}

async function confirmApplyAiTslPreview() {
  const { candidateTsl, previousSnapshot, targetId, loadSeq: reqSeq, mode, counts, summary } = aiTslPreviewDialog
  if (!candidateTsl || !targetId || targetId !== activeWorkingProductId.value || reqSeq !== workingLoadSeq) {
    discardAiTslPreview()
    return
  }
  if (JSON.stringify(tsl.value) !== JSON.stringify(previousSnapshot)) {
    discardAiTslPreview()
    ElMessage.warning(tp('预览期间物模型已修改，已放弃本次 AI 草案以防覆盖'))
    return
  }
  const opSeq = ++persistOpSeq
  savingDraft.value = true
  try {
    const saveRes = await saveIotProductTsl(targetId, {
      tslJson: JSON.stringify(candidateTsl),
      traitCodes: selectedTraits.value
    })
    if (reqSeq !== workingLoadSeq || targetId !== activeWorkingProductId.value) return
    aiTslUndoSnapshot.value = previousSnapshot
    tsl.value = candidateTsl
    defaultViewKeys.value = getEditorDefaultViewKeys(tsl.value.viewConfig)
    if (Number(counts?.addedProperties || 0) > 0 && (candidateTsl?.properties || []).length > DEFAULT_COLLAPSE_LIMITS.properties) {
      propsTableExpanded.value = true
    }
    if (Number(counts?.addedEvents || 0) > 0 && (candidateTsl?.events || []).length > DEFAULT_COLLAPSE_LIMITS.events) {
      eventsTableExpanded.value = true
    }
    if (Number(counts?.addedServices || 0) > 0 && (candidateTsl?.services || []).length > DEFAULT_COLLAPSE_LIMITS.services) {
      servicesTableExpanded.value = true
    }
    workingBaseline.value = buildWorkingModelSnapshot(tsl.value, selectedTraits.value)
    rebuildFeedSampleJson()
    applyPersistResponse(saveRes?.data, 'DRAFT')
    aiTslFeedback.value = { mode, summary: summary || '', ...(counts || { addedProperties: 0, addedEvents: 0, addedServices: 0, skippedDuplicates: 0 }) }
    discardAiTslPreview()
    ElMessage.success(tp('AI 草案已写入草稿'))
  } finally {
    if (opSeq === persistOpSeq) savingDraft.value = false
  }
}

async function handleGenerateDetailSummary() {
  const modelName = String(mainProduct.value?.name || '').trim()
  if (!modelName) {
    ElMessage.warning(tp('请输入设备模型名称'))
    return
  }
  const targetId = productId.value
  const initialDesc = mainProduct.value?.description || ''
  const reqSeq = ++detailSummarySeq
  aiGeneratingSummary.value = true
  try {
    const res = await generateIotModelDescriptionWithOortCloud({
      name: modelName,
      nodeType: mainProduct.value.nodeType,
      protocolType: mainProduct.value.protocolType,
      traitCodes: isEditingSubModel.value ? [] : selectedTraits.value,
      existingText: initialDesc,
      maxLength: 500,
      scene: 'DETAIL_SUMMARY'
    })
    if (reqSeq !== detailSummarySeq || targetId !== productId.value) return
    if (res?.data?.text) {
      if ((mainProduct.value?.description || '') !== initialDesc) {
        try {
          await ElMessageBox.confirm(
            tp('生成期间简介已手动修改，是否使用 AI 生成结果覆盖？'),
            tp('覆盖确认'),
            { type: 'warning', confirmButtonText: tp('覆盖'), cancelButtonText: tp('保留当前修改') }
          )
        } catch {
          return
        }
      }
      mainProduct.value.description = res.data.text
      ElMessage.success(tp('已通过 OortCloud 生成描述'))
    }
  } catch (err) {
    if (reqSeq !== detailSummarySeq || targetId !== productId.value) return
    const msg = String(err?.message || '')
    ElMessage.warning(
      msg.includes('OortCloud')
        ? tp('请先点击右上角 OortCloud 完成登录授权，或在「大模型管理」中授权 OortCloud')
        : (msg || tp('生成描述失败'))
    )
  } finally {
    if (reqSeq === detailSummarySeq) {
      aiGeneratingSummary.value = false
    }
  }
}

function buildTslPersistPayload() {
  tsl.value = normalizeTslDocument(tsl.value, DETAIL_BASE_FIELDS)
  defaultViewKeys.value = getEditorDefaultViewKeys(tsl.value.viewConfig)
  if (isEditingSubModel.value) {
    return {
      tslJson: JSON.stringify(tsl.value),
      traitCodes: selectedTraits.value
    }
  }
  mainProduct.value.coverImagesJson = JSON.stringify(coverImages.value)
  return {
    product: mainProduct.value,
    tslJson: JSON.stringify(tsl.value),
    traitCodes: selectedTraits.value
  }
}

function applyPersistResponse(data, fallbackState = '') {
  if (data?.product && typeof data.product === 'object') {
    const mergedWorking = {
      ...workingProduct.value,
      ...data.product,
      protocolType: normalizeProtocolValue(data.product.protocolType ?? workingProduct.value.protocolType)
    }
    workingProduct.value = mergedWorking
    if (!isEditingSubModel.value) {
      mainProduct.value = {
        ...mainProduct.value,
        ...data.product,
        protocolType: normalizeProtocolValue(data.product.protocolType ?? mainProduct.value.protocolType)
      }
      mainDetailBaseline.value = buildMainDetailSnapshot(mainProduct.value, coverImages.value)
    }
  }
  if (data?.currentModel && typeof data.currentModel === 'object') {
    currentModel.value = data.currentModel
  } else if (data && typeof data.state === 'string') {
    currentModel.value = { ...(currentModel.value || {}), ...data }
  } else if (fallbackState) {
    currentModel.value = { ...(currentModel.value || {}), state: fallbackState }
  }
}

async function onTraitsChanged() {
  const targetId = activeWorkingProductId.value
  let prevTraits = []
  try {
    const parsed = JSON.parse(workingBaseline.value || '{}')
    if (Array.isArray(parsed.traitCodes)) prevTraits = parsed.traitCodes
  } catch { /* ignore */ }
  const ok = await saveAllDraft({ silent: true })
  if (ok) {
    ElMessage.success(isEditingSubModel.value ? `${tp('子设备')}「${activeSubLabel.value}」${tp('草稿已保存')}` : tp('草稿已保存'))
    await loadWorkingModel(targetId)
  } else {
    selectedTraits.value = prevTraits
  }
}

async function saveAllDraft(options = {}) {
  const silent = Boolean(options && typeof options === 'object' && options.silent === true)
  if (!canSaveWorkingModel.value) {
    if (!silent) ElMessage.warning(tp('模型数据尚未加载完成，无法保存'))
    return false
  }
  if (savingDraft.value || publishing.value || savingInfo.value) return false
  const targetId = activeWorkingProductId.value
  const seq = workingLoadSeq
  const opSeq = ++persistOpSeq
  const wasSub = isEditingSubModel.value
  const subLabel = activeSubLabel.value
  savingDraft.value = true
  try {
    const res = await saveIotProductTsl(targetId, buildTslPersistPayload())
    if (targetId !== activeWorkingProductId.value || seq !== workingLoadSeq) return false
    applyPersistResponse(res?.data, 'DRAFT')
    if (!wasSub) {
      mainDetailBaseline.value = buildMainDetailSnapshot(mainProduct.value, coverImages.value)
    }
    workingBaseline.value = buildWorkingModelSnapshot(tsl.value, selectedTraits.value)
    if (!silent) {
      ElMessage.success(wasSub ? `${tp('子设备')}「${subLabel}」${tp('草稿已保存')}` : tp('草稿已保存'))
    }
    return true
  } catch {
    return false
  } finally {
    if (opSeq === persistOpSeq) {
      savingDraft.value = false
    }
  }
}

async function handlePublish() {
  if (!canSaveWorkingModel.value) {
    ElMessage.warning(tp('模型数据尚未加载完成，无法发布'))
    return false
  }
  if (publishing.value || savingDraft.value || savingInfo.value) return false
  const targetId = activeWorkingProductId.value
  const seq = workingLoadSeq
  const opSeq = ++persistOpSeq
  const wasSub = isEditingSubModel.value
  const subLabel = activeSubLabel.value
  publishing.value = true
  try {
    const res = await publishIotProductTsl(targetId, buildTslPersistPayload())
    if (targetId !== activeWorkingProductId.value || seq !== workingLoadSeq) return false
    applyPersistResponse(res?.data, 'PUBLISHED')
    workingBaseline.value = buildWorkingModelSnapshot(tsl.value, selectedTraits.value)
    ElMessage.success(wasSub ? `${tp('子设备')}「${subLabel}」${tp('版本已发布')}` : tp('物模型版本已发布'))
    await loadWorkingModel(targetId)
    return true
  } catch {
    return false
  } finally {
    if (opSeq === persistOpSeq) {
      publishing.value = false
    }
  }
}

const numericTypes = new Set(['INT', 'FLOAT', 'DOUBLE', 'NUMERIC'])

function openPropDialog(row = null, idx = -1) {
  propDialog.editIndex = idx
  propDialog.form = row
    ? { identifier: row.identifier, name: row.name, dataType: row.dataType, accessMode: row.accessMode || 'r', min: row.specs?.min, max: row.specs?.max, unit: row.specs?.unit || '' }
    : { identifier: '', name: '', dataType: 'DOUBLE', accessMode: 'r', min: 0, max: 100, unit: '' }
  propDialog.form.enumJson = JSON.stringify(row?.specs?.enumMap || {}, null, 2)
  propDialog.visible = true
}

async function savePropDialog() {
  const identifier = String(propDialog.form.identifier || '').trim()
  const name = String(propDialog.form.name || '').trim()
  if (!identifier || !name) {
    return ElMessage.warning(tp('请填写属性标识符与属性名称'))
  }
  if (!TSL_IDENTIFIER_PATTERN.test(identifier)) {
    return ElMessage.warning(tp('标识符须以字母开头，仅支持字母、数字和下划线，最长 64 位'))
  }
  const properties = tsl.value.properties || []
  const duplicated = properties.some((prop, idx) => idx !== propDialog.editIndex && prop?.identifier === identifier)
  if (duplicated) {
    return ElMessage.warning(tp('属性标识符已存在，请更换其他标识符'))
  }
  const original = propDialog.editIndex >= 0 ? properties[propDialog.editIndex] : null
  const specs = { ...original?.specs, min: propDialog.form.min, max: propDialog.form.max, unit: propDialog.form.unit }
  if (!numericTypes.has(propDialog.form.dataType)) {
    delete specs.min
    delete specs.max
  } else if (specs.min != null && specs.max != null && specs.min > specs.max) {
    return ElMessage.warning(tp('最小值不能大于最大值'))
  }
  if (original?.dataType === 'ENUM' && propDialog.form.dataType !== 'ENUM') delete specs.enumMap
  if (propDialog.form.dataType === 'ENUM') {
    try {
      specs.enumMap = JSON.parse(propDialog.form.enumJson)
      if (!specs.enumMap || typeof specs.enumMap !== 'object' || Array.isArray(specs.enumMap)) throw new Error()
    } catch {
      return ElMessage.warning(tp('枚举映射必须为 JSON 键值对象'))
    }
  }
  const item = {
    ...original,
    identifier,
    name,
    dataType: propDialog.form.dataType,
    accessMode: propDialog.form.accessMode,
    specs
  }
  if (propDialog.editIndex >= 0) {
    const oldId = original?.identifier
    let shouldMigrateRefs = false
    let refAnalysis = null
    if (oldId && oldId !== item.identifier) {
      refAnalysis = analyzeIdentifierReferences({
        kind: 'property',
        identifier: oldId,
        triggers: triggers.value,
        schedules: schedules.value,
        routes: routes.value,
        codecs: codecs.value,
        viewConfig: tsl.value.viewConfig
      })
      if (refAnalysis.total > 0) {
        try {
          await ElMessageBox.confirm(
            `${tp('属性')}「${oldId}」→「${item.identifier}」${tp('存在以下引用')}：${formatImpactSummary(refAnalysis)}。${tp('是否同步更新关联触发器/数据库字段映射及详情视图？')}`,
            tp('标识符重命名影响提示'),
            { type: 'warning', confirmButtonText: tp('同步更新引用'), cancelButtonText: tp('仅重命名属性'), distinguishCancelAndClose: true }
          )
          shouldMigrateRefs = true
        } catch (action) {
          if (action !== 'cancel') return
        }
      }
    }
    tsl.value.properties.splice(propDialog.editIndex, 1, item)
    if (oldId && oldId !== item.identifier) {
      tsl.value = reconcileViewConfigOnPropertyRename(tsl.value, oldId, item.identifier, DETAIL_BASE_FIELDS)
      defaultViewKeys.value = getEditorDefaultViewKeys(tsl.value.viewConfig)
      if (shouldMigrateRefs && refAnalysis) {
        await migrateRenamedIdentifierReferences('property', oldId, item.identifier, refAnalysis)
      }
    }
  } else {
    tsl.value.properties.push(item)
    if (tsl.value.properties.length > DEFAULT_COLLAPSE_LIMITS.properties) {
      propsTableExpanded.value = true
    }
  }
  rebuildFeedSampleJson()
  propDialog.visible = false
}

const TSL_IDENTIFIER_PATTERN = /^[A-Za-z][A-Za-z0-9_]{0,63}$/
const TSL_PARAM_DATA_TYPES = new Set([
  'INT', 'INT32', 'INT64', 'INTEGER', 'LONG',
  'FLOAT', 'FLOAT32', 'FLOAT64', 'DOUBLE', 'NUMERIC', 'NUMBER',
  'BOOL', 'BOOLEAN',
  'STRING', 'TEXT', 'ENUM', 'JSON', 'OBJECT', 'STRUCT', 'ARRAY', 'DATE', 'TIMESTAMP', 'BYTES'
])
const EVENT_OUTPUT_PARAMS_EXAMPLE = JSON.stringify([
  { identifier: 'temperature', name: '当前温度', dataType: 'DOUBLE' }
], null, 2)
const SERVICE_INPUT_PARAMS_EXAMPLE = JSON.stringify([
  { identifier: 'state', name: '开关状态', dataType: 'BOOL' }
], null, 2)
const SERVICE_OUTPUT_PARAMS_EXAMPLE = JSON.stringify([
  { identifier: 'result', name: '执行结果', dataType: 'BOOL' }
], null, 2)

function cloneTslEntry(entry) {
  return entry && typeof entry === 'object' ? JSON.parse(JSON.stringify(entry)) : {}
}

function parseAndValidateTslParams(rawJson, fieldLabel) {
  const text = String(rawJson ?? '').trim()
  if (!text) return { ok: true, params: [] }
  let parsed
  try {
    parsed = JSON.parse(text)
  } catch {
    return { ok: false, error: `${fieldLabel}${tp('必须为合法的 JSON 数组')}` }
  }
  if (!Array.isArray(parsed)) {
    return { ok: false, error: `${fieldLabel}${tp('必须为 JSON 数组')}` }
  }
  const seen = new Set()
  const params = []
  for (let i = 0; i < parsed.length; i++) {
    const item = parsed[i]
    if (!item || typeof item !== 'object' || Array.isArray(item)) {
      return { ok: false, error: `${fieldLabel} #${i + 1} ${tp('必须为 JSON 对象')}` }
    }
    const paramId = typeof item.identifier === 'string' ? item.identifier.trim() : ''
    if (!paramId) {
      return { ok: false, error: `${fieldLabel} #${i + 1} ${tp('缺少参数标识符 identifier')}` }
    }
    if (!TSL_IDENTIFIER_PATTERN.test(paramId)) {
      return { ok: false, error: `${fieldLabel} #${i + 1} ${tp('参数标识符格式不合法（需以字母开头，仅含字母、数字和下划线，长度 1~64）')}` }
    }
    if (seen.has(paramId)) {
      return { ok: false, error: `${fieldLabel} ${tp('存在重复的参数标识符')}：${paramId}` }
    }
    seen.add(paramId)
    const paramName = typeof item.name === 'string' ? item.name.trim() : ''
    if (!paramName) {
      return { ok: false, error: `${fieldLabel} #${i + 1} ${tp('缺少参数名称 name')}` }
    }
    const paramDataType = typeof item.dataType === 'string' ? item.dataType.trim() : ''
    if (!paramDataType || !TSL_PARAM_DATA_TYPES.has(paramDataType.toUpperCase())) {
      return { ok: false, error: `${fieldLabel} #${i + 1} ${tp('参数数据类型 dataType 不合法')}` }
    }
    params.push({
      ...item,
      identifier: paramId,
      name: paramName,
      dataType: paramDataType
    })
  }
  return { ok: true, params }
}

function openEventDialog(row = null, idx = -1) {
  const isEdit = Number.isInteger(idx) && idx >= 0 && row && typeof row === 'object'
  eventDialog.editIndex = isEdit ? idx : -1
  eventDialog.form = isEdit
    ? {
        identifier: String(row.identifier || ''),
        name: String(row.name || ''),
        level: String(row.level || 'info'),
        outputParamsJson: Array.isArray(row.outputParams) && row.outputParams.length
          ? JSON.stringify(row.outputParams, null, 2)
          : '[]'
      }
    : {
        identifier: '',
        name: '',
        level: 'info',
        outputParamsJson: '[]'
      }
  eventDialog.visible = true
}

function saveEventDialog() {
  if (!Array.isArray(tsl.value.events)) tsl.value.events = []
  const identifier = String(eventDialog.form.identifier || '').trim()
  const name = String(eventDialog.form.name || '').trim()
  if (!identifier) {
    ElMessage.warning(tp('请输入事件标识符'))
    return
  }
  if (!TSL_IDENTIFIER_PATTERN.test(identifier)) {
    ElMessage.warning(tp('事件标识符必须以字母开头，仅支持字母、数字和下划线，长度 1~64 位'))
    return
  }
  if (!name) {
    ElMessage.warning(tp('请输入事件名称'))
    return
  }
  const duplicate = tsl.value.events.some(
    (ev, idx) => idx !== eventDialog.editIndex && String(ev?.identifier || '').trim() === identifier
  )
  if (duplicate) {
    ElMessage.warning(tp('事件标识符已存在，请勿重复定义'))
    return
  }
  const parsedOutput = parseAndValidateTslParams(eventDialog.form.outputParamsJson, tp('输出参数'))
  if (!parsedOutput.ok) {
    ElMessage.warning(parsedOutput.error)
    return
  }
  const isEdit = eventDialog.editIndex >= 0 && eventDialog.editIndex < tsl.value.events.length
  const original = isEdit ? cloneTslEntry(tsl.value.events[eventDialog.editIndex]) : {}
  const item = {
    ...original,
    identifier,
    name,
    level: String(eventDialog.form.level || 'info').trim() || 'info',
    outputParams: parsedOutput.params
  }
  if (isEdit) tsl.value.events.splice(eventDialog.editIndex, 1, item)
  else {
    tsl.value.events.push(item)
    if (tsl.value.events.length > DEFAULT_COLLAPSE_LIMITS.events) {
      eventsTableExpanded.value = true
    }
  }
  eventDialog.visible = false
}

function openServiceDialog(row = null, idx = -1) {
  const isEdit = Number.isInteger(idx) && idx >= 0 && row && typeof row === 'object'
  serviceDialog.editIndex = isEdit ? idx : -1
  serviceDialog.form = isEdit
    ? {
        identifier: String(row.identifier || ''),
        name: String(row.name || ''),
        callType: String(row.callType || 'sync'),
        inputParamsJson: Array.isArray(row.inputParams) && row.inputParams.length
          ? JSON.stringify(row.inputParams, null, 2)
          : '[]',
        outputParamsJson: Array.isArray(row.outputParams) && row.outputParams.length
          ? JSON.stringify(row.outputParams, null, 2)
          : '[]'
      }
    : {
        identifier: '',
        name: '',
        callType: 'sync',
        inputParamsJson: '[]',
        outputParamsJson: '[]'
      }
  serviceDialog.visible = true
}

async function saveServiceDialog() {
  if (!Array.isArray(tsl.value.services)) tsl.value.services = []
  const identifier = String(serviceDialog.form.identifier || '').trim()
  const name = String(serviceDialog.form.name || '').trim()
  if (!identifier) {
    ElMessage.warning(tp('请输入指令标识符'))
    return
  }
  if (!TSL_IDENTIFIER_PATTERN.test(identifier)) {
    ElMessage.warning(tp('指令标识符必须以字母开头，仅支持字母、数字和下划线，长度 1~64 位'))
    return
  }
  if (!name) {
    ElMessage.warning(tp('请输入指令名称'))
    return
  }
  const duplicate = tsl.value.services.some(
    (svc, idx) => idx !== serviceDialog.editIndex && String(svc?.identifier || '').trim() === identifier
  )
  if (duplicate) {
    ElMessage.warning(tp('控制指令标识符已存在，请勿重复定义'))
    return
  }
  const parsedInput = parseAndValidateTslParams(serviceDialog.form.inputParamsJson, tp('输入参数'))
  if (!parsedInput.ok) {
    ElMessage.warning(parsedInput.error)
    return
  }
  const parsedOutput = parseAndValidateTslParams(serviceDialog.form.outputParamsJson, tp('输出参数'))
  if (!parsedOutput.ok) {
    ElMessage.warning(parsedOutput.error)
    return
  }
  const isEdit = serviceDialog.editIndex >= 0 && serviceDialog.editIndex < tsl.value.services.length
  const original = isEdit ? cloneTslEntry(tsl.value.services[serviceDialog.editIndex]) : {}
  const item = {
    ...original,
    identifier,
    name,
    callType: String(serviceDialog.form.callType || 'sync').trim() || 'sync',
    inputParams: parsedInput.params,
    outputParams: parsedOutput.params
  }
  if (isEdit) {
    const oldId = original?.identifier
    let shouldMigrateRefs = false
    let refAnalysis = null
    if (oldId && oldId !== item.identifier) {
      refAnalysis = analyzeIdentifierReferences({
        kind: 'service',
        identifier: oldId,
        triggers: triggers.value,
        schedules: schedules.value,
        codecs: codecs.value
      })
      if (refAnalysis.total > 0) {
        try {
          await ElMessageBox.confirm(
            `${tp('控制指令')}「${oldId}」→「${item.identifier}」${tp('存在以下引用')}：${formatImpactSummary(refAnalysis)}。${tp('是否同步更新关联触发器联动与定时任务？')}`,
            tp('指令标识重命名影响提示'),
            { type: 'warning', confirmButtonText: tp('同步更新引用'), cancelButtonText: tp('仅重命名指令'), distinguishCancelAndClose: true }
          )
          shouldMigrateRefs = true
        } catch (action) {
          if (action !== 'cancel') return
        }
      }
    }
    tsl.value.services.splice(serviceDialog.editIndex, 1, item)
    if (shouldMigrateRefs && refAnalysis) {
      await migrateRenamedIdentifierReferences('service', oldId, item.identifier, refAnalysis)
    }
  } else {
    tsl.value.services.push(item)
    if (tsl.value.services.length > DEFAULT_COLLAPSE_LIMITS.services) {
      servicesTableExpanded.value = true
    }
  }
  serviceDialog.visible = false
}

function openControlTargetDialog(kind, item) {
  const devices = boundModelDevices.value
  if (!devices.length) {
    ElMessage.warning(tp('当前模型下暂无已绑定设备，请先注册或绑定设备'))
    return
  }
  controlTargetDialog.kind = kind
  controlTargetDialog.targetName = item?.name || item?.identifier || ''
  controlTargetDialog.targetIdentifier = item?.identifier || ''
  const preferred = devices.find(d => d.onlineStatus === 'ONLINE') || devices[0]
  controlTargetDialog.selectedDeviceId = preferred.deviceId
  controlTargetDialog.visible = true
}

function confirmJumpToDeviceControl() {
  const targetId = String(controlTargetDialog.selectedDeviceId || '').trim()
  if (!targetId) {
    ElMessage.warning(tp('请选择要前往控制的设备'))
    return
  }
  const exists = boundModelDevices.value.some(d => d.deviceId === targetId)
  if (!exists) {
    ElMessage.warning(tp('所选设备未绑定到当前模型，请重新选择'))
    return
  }
  controlTargetDialog.visible = false
  const section = controlTargetDialog.kind === 'property' ? 'control' : controlTargetDialog.kind
  router.push({
    name: 'IotDeviceDetail',
    params: { deviceId: targetId },
    query: {
      section,
      ...(controlTargetDialog.targetIdentifier ? { target: controlTargetDialog.targetIdentifier } : {})
    }
  })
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
  const op = String(row?.conditionOp || '').toUpperCase()
  const nonNumeric = ['CONTAINS', 'NOT_CONTAINS'].includes(op) || (row?.thresholdValue != null && String(row.thresholdValue).trim() !== '')
  const val = nonNumeric ? row.thresholdValue : row?.thresholdX
  return `${tp(formatCondition(row?.conditionOp))} ${val ?? '-'}`
}

function onTriggerIdentifierChange() {
  const allowed = triggerOpMeta.value.operators.map(o => o.value)
  if (!allowed.includes(triggerDialog.form.conditionOp)) {
    triggerDialog.form.conditionOp = allowed[0] || 'EQ'
  }
  if (triggerOpMeta.value.inputKind !== 'number') {
    if (triggerOpMeta.value.inputKind === 'bool' && !['true', 'false'].includes(String(triggerDialog.form.thresholdValue || ''))) {
      triggerDialog.form.thresholdValue = 'true'
    } else if (triggerOpMeta.value.inputKind === 'enum' && triggerEnumOptions.value.length && !triggerEnumOptions.value.some(o => o.value === String(triggerDialog.form.thresholdValue || ''))) {
      triggerDialog.form.thresholdValue = triggerEnumOptions.value[0].value
    }
  }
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

async function onLinkageTargetChange(targetDeviceId, forceRetry = false) {
  linkageServiceLoadError.value = ''
  const dev = allTenantDevices.value.find(d => d.deviceId === targetDeviceId)
  const prodId = dev?.productId
  if (!prodId) return
  if (forceRetry || !Object.prototype.hasOwnProperty.call(targetModelServicesCache, prodId)) {
    try {
      const res = await getIotProductTsl(prodId)
      const svcs = res?.data?.tsl?.services
      targetModelServicesCache[prodId] = Array.isArray(svcs) ? svcs : []
    } catch (err) {
      delete targetModelServicesCache[prodId]
      linkageServiceLoadError.value = err?.response?.data?.msg || err?.message || tp('无法拉取目标模型服务指令')
      return
    }
  }
  const available = targetModelServicesCache[prodId] || []
  if (available.length && !available.some(s => s.identifier === triggerDialog.form.linkageServiceIdentifier)) {
    triggerDialog.form.linkageServiceIdentifier = available[0].identifier
  }
}

async function handleToggleOpenAppSubscription(row, subscribedBool) {
  const targetId = activeWorkingProductId.value
  if (!targetId || !row?.id) return
  const res = await toggleOpenAppSubscription(row.id, targetId, Boolean(subscribedBool))
  const updated = res?.data
  if (updated && Array.isArray(updated.subscribedProductIds)) {
    row.subscribedProductIds = updated.subscribedProductIds
    row.subscribedProductIdsJson = updated.subscribedProductIdsJson || JSON.stringify(updated.subscribedProductIds)
  } else {
    const set = new Set(Array.isArray(row.subscribedProductIds) ? row.subscribedProductIds : parseJsonArraySafe(row.subscribedProductIdsJson, []))
    if (subscribedBool) set.add(targetId)
    else set.delete(targetId)
    row.subscribedProductIds = [...set]
    row.subscribedProductIdsJson = JSON.stringify(row.subscribedProductIds)
  }
  ElMessage.success(subscribedBool ? tp('已订阅当前模型') : tp('已取消订阅当前模型'))
}

function openNorthboundDialog(row = null) {
  northboundDialog.scopes = row
    ? parseJsonArraySafe(row.scopesJson, ['iot:product:read', 'iot:device:read', 'iot:telemetry:read'])
    : ['iot:product:read', 'iot:device:read', 'iot:telemetry:read']
  northboundDialog.form = row
    ? {
        id: row.id,
        appName: row.appName || '',
        rateLimitQps: Number(row.rateLimitQps || 20),
        enabled: row.enabled == null ? 1 : Number(row.enabled),
        description: row.description || ''
      }
    : { id: '', appName: '', rateLimitQps: 20, enabled: 1, description: '' }
  northboundDialog.visible = true
}

async function submitNorthboundApp() {
  if (!String(northboundDialog.form.appName || '').trim()) {
    ElMessage.warning(tp('请输入应用名称'))
    return
  }
  northboundDialog.saving = true
  try {
    const payload = {
      appName: northboundDialog.form.appName.trim(),
      scopesJson: JSON.stringify(northboundDialog.scopes || []),
      rateLimitQps: Number(northboundDialog.form.rateLimitQps || 20),
      enabled: Number(northboundDialog.form.enabled ?? 1),
      description: northboundDialog.form.description?.trim() || ''
    }
    if (northboundDialog.form.id) {
      await updateOpenApp(northboundDialog.form.id, payload)
      ElMessage.success(tp('开放平台凭证已更新'))
    } else {
      const res = await createOpenApp(payload)
      const created = res?.data || {}
      nbSecretModal.appKey = created.app?.appKey || created.appKey || ''
      nbSecretModal.plainAppSecret = created.rawSecret || created.appSecret || created.plainAppSecret || ''
      nbSecretModal.visible = true
      ElMessage.success(tp('开放平台凭证已创建'))
    }
    northboundDialog.visible = false
    const listRes = await listOpenApps()
    northboundApps.value = Array.isArray(listRes?.data) ? listRes.data : []
  } finally {
    northboundDialog.saving = false
  }
}

async function handleToggleOpenAppEnabled(row, enabledBool) {
  const nextVal = enabledBool ? 1 : 0
  await updateOpenApp(row.id, { enabled: nextVal })
  row.enabled = nextVal
  row.revision = Number(row.revision || 1) + 1
  ElMessage.success(enabledBool ? tp('已启用该凭证') : tp('已禁用该凭证'))
}

async function handleLiveTestOpenApp(row) {
  openAppTestLoadingId.value = row.id
  openAppTestResult.value = null
  try {
    const res = await testOpenAppLive(row.id, { method: 'GET', path: '/open/v1/iot/products' })
    const data = res?.data || {}
    const statusCode = data.statusCode ?? data.status ?? 0
    const respErr = data.response?.error || data.response?.msg || data.error || ''
    const ok = statusCode >= 200 && statusCode < 300 && !respErr
    openAppTestResult.value = {
      path: '/open/v1/iot/products',
      statusCode,
      latencyMs: data.latencyMs || 0,
      ok,
      error: ok ? '' : (respErr || `${tp('验签请求返回异常状态')} HTTP ${statusCode || '-'}`)
    }
  } catch (err) {
    openAppTestResult.value = {
      statusCode: err?.response?.status || 500,
      path: '/open/v1/iot/products',
      ok: false,
      latencyMs: 0,
      error: err?.response?.data?.msg || err?.message || tp('验签自测失败')
    }
  } finally {
    openAppTestLoadingId.value = ''
  }
}

async function handleRotateNorthboundSecret(row) {
  try {
    await ElMessageBox.confirm(
      `${tp('确定轮换应用')}「${row.appName || row.appKey}」${tp('的密钥吗？该操作影响整个租户共用凭证，旧密钥会立即失效。')}`,
      tp('轮换密钥确认'),
      { type: 'warning', confirmButtonText: tp('确认轮换'), cancelButtonText: tp('取消') }
    )
  } catch {
    return
  }
  const res = await rotateOpenAppSecret(row.id)
  const rotated = res?.data || {}
  nbSecretModal.appKey = rotated.app?.appKey || rotated.appKey || row.appKey
  nbSecretModal.plainAppSecret = rotated.rawSecret || rotated.appSecret || rotated.plainAppSecret || ''
  nbSecretModal.visible = true
  const listRes = await listOpenApps()
  northboundApps.value = Array.isArray(listRes?.data) ? listRes.data : []
  ElMessage.success(tp('密钥轮换成功'))
}

async function handleDeleteNorthboundApp(id) {
  const row = northboundApps.value.find(item => item.id === id)
  try {
    await ElMessageBox.confirm(
      `${tp('确定删除租户开放平台凭证')}「${row?.appName || row?.appKey || id}」${tp('吗？依赖该凭证的外部系统将立即无法调用 API。')}`,
      tp('删除凭证确认'),
      { type: 'warning', confirmButtonText: tp('确认删除'), cancelButtonText: tp('取消') }
    )
  } catch {
    return
  }
  await deleteOpenApp(id)
  northboundApps.value = northboundApps.value.filter(item => item.id !== id)
  ElMessage.success(tp('开放平台凭证已删除'))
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
        thresholdValue: row.thresholdValue ?? '',
        alarmTemplate: row.alarmTemplate || '设备 ${deviceId} 指标 ${identifier} 触发告警 (${value})',
        durationMinutes: row.durationMinutes ?? 0,
        cooldownSeconds: row.cooldownSeconds ?? 60,
        enabled: row.enabled ?? 1,
        linkageTargetDeviceId: row.linkageTargetDeviceId || '',
        linkageServiceIdentifier: row.linkageServiceIdentifier || '',
        linkageParamsJson: row.linkageParamsJson || '{}'
      }
    : {
        id: '',
        name: '',
        identifier: tsl.value.properties?.[0]?.identifier || '',
        conditionOp: 'GT',
        thresholdX: 30,
        thresholdY: 10,
        thresholdValue: '',
        alarmTemplate: '设备 ${deviceId} 指标 ${identifier} 触发告警 (${value})',
        durationMinutes: 0,
        cooldownSeconds: 60,
        enabled: 1,
        linkageTargetDeviceId: '',
        linkageServiceIdentifier: '',
        linkageParamsJson: '{}'
      }
  if (triggerDialog.form.linkageTargetDeviceId) {
    void onLinkageTargetChange(triggerDialog.form.linkageTargetDeviceId)
  } else {
    linkageServiceLoadError.value = ''
  }
  triggerDialog.visible = true
  if (!isEdit) onTriggerIdentifierChange()
}

function onTriggerSelectionChange(rows) {
  selectedTriggerRows.value = Array.isArray(rows) ? rows : []
}

async function reloadTriggers() {
  const targetId = activeWorkingProductId.value
  const seq = workingLoadSeq
  const res = await listIotTriggers(targetId)
  if (seq !== workingLoadSeq || targetId !== activeWorkingProductId.value) return
  triggers.value = res?.data || []
}

async function submitTrigger() {
  const targetId = activeWorkingProductId.value
  const contacts = triggerDialog.contactsText
    .split(/[,，、\s]+/)
    .map(s => s.trim())
    .filter(Boolean)
  const isNumeric = triggerOpMeta.value.inputKind === 'number'
  if (!isNumeric && (triggerDialog.form.thresholdValue === '' || triggerDialog.form.thresholdValue == null)) {
    ElMessage.warning(tp('请填写目标匹配值'))
    return
  }
  await saveIotTrigger(targetId, {
    ...triggerDialog.form,
    id: triggerDialog.form.id || undefined,
    thresholdValue: isNumeric ? null : String(triggerDialog.form.thresholdValue),
    notifyContactsJson: JSON.stringify(contacts),
    notifyChannelsJson: JSON.stringify(triggerDialog.channels.length ? triggerDialog.channels : ['WEB_INBOX']),
    linkageEnabled: triggerDialog.linkage ? 1 : 0
  })
  ElMessage.success(tp('触发器已保存'))
  triggerDialog.visible = false
  await reloadTriggers()
}

async function toggleTriggerEnabled(row, enabledBool) {
  await saveIotTrigger(activeWorkingProductId.value, {
    ...row,
    enabled: enabledBool ? 1 : 0
  })
  row.enabled = enabledBool ? 1 : 0
  ElMessage.success(enabledBool ? tp('触发器已开启') : tp('触发器已关闭'))
}

async function batchToggleTriggers(enabledVal) {
  if (!selectedTriggerRows.value.length) return
  for (const row of selectedTriggerRows.value) {
    await saveIotTrigger(activeWorkingProductId.value, { ...row, enabled: enabledVal })
  }
  ElMessage.success(enabledVal ? tp('已批量开启触发器') : tp('已批量关闭触发器'))
  await reloadTriggers()
}

async function batchDeleteTriggers() {
  if (!selectedTriggerRows.value.length) return
  for (const row of selectedTriggerRows.value) {
    await deleteIotTrigger(activeWorkingProductId.value, row.id)
  }
  selectedTriggerRows.value = []
  ElMessage.success(tp('已批量删除触发器'))
  await reloadTriggers()
}

async function removeTrigger(id) {
  await deleteIotTrigger(activeWorkingProductId.value, id)
  triggers.value = triggers.value.filter(item => item.id !== id)
}

async function openAlarmLogsDrawer() {
  alarmDrawer.keyword = ''
  const res = await listIotAlarmLogs(activeWorkingProductId.value)
  alarmDrawer.logs = res?.data || []
  alarmDrawer.visible = true
}

function openScheduleDialog(row = null) {
  const isEdit = row && row.id
  scheduleDialog.aiGenerating = false
  const parsedIds = isEdit ? parseJsonArraySafe(row.targetDeviceIdsJson, []) : []
  scheduleDialog.targetDeviceIds = parsedIds
  scheduleDialog.form = isEdit
    ? {
        id: row.id,
        name: row.name || '',
        execMode: row.execMode || 'RECURRING',
        targetDeviceScope: row.targetDeviceScope || 'ALL_PRODUCT_DEVICES',
        targetDeviceIdsJson: row.targetDeviceIdsJson || '[]',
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
        targetDeviceScope: 'ALL_PRODUCT_DEVICES',
        targetDeviceIdsJson: '[]',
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
  const modelName = String(workingProduct.value?.name || taskName || '').trim()
  if (!modelName) {
    ElMessage.warning(tp('请先输入任务名称'))
    return
  }
  scheduleDialog.aiGenerating = true
  try {
    const res = await generateIotModelDescriptionWithOortCloud({
      name: `${modelName} · ${taskName || tp('定时任务')}`,
      nodeType: workingProduct.value.nodeType,
      protocolType: workingProduct.value.protocolType,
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
  const targetId = activeWorkingProductId.value
  const seq = workingLoadSeq
  const res = await listIotSchedules(targetId)
  if (seq !== workingLoadSeq || targetId !== activeWorkingProductId.value) return
  schedules.value = res?.data || []
}

async function submitSchedule() {
  const rawParams = String(scheduleDialog.form.commandPayloadJson || '{}').trim() || '{}'
  try {
    const parsed = JSON.parse(rawParams)
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) throw new Error()
  } catch {
    ElMessage.warning(tp('下发参数必须为合法的 JSON 对象'))
    return
  }
  const scope = scheduleDialog.form.targetDeviceScope || 'ALL_PRODUCT_DEVICES'
  const ids = Array.isArray(scheduleDialog.targetDeviceIds) ? scheduleDialog.targetDeviceIds : []
  if (scope === 'SPECIFIED_DEVICES' && !ids.length) {
    ElMessage.warning(tp('请选择至少一台指定设备'))
    return
  }
  await saveIotSchedule(activeWorkingProductId.value, {
    ...scheduleDialog.form,
    id: scheduleDialog.form.id || undefined,
    intervalDays: scheduleDialog.form.cycleType === 'EVERY_N_DAYS' ? Math.max(1, Number(scheduleDialog.form.intervalDays || 1)) : 1,
    targetDeviceScope: scope,
    targetDeviceIdsJson: scope === 'SPECIFIED_DEVICES' ? JSON.stringify(ids) : '[]',
    commandPayloadJson: rawParams,
    startTime: scheduleDialog.form.startTime || null,
    endTime: scheduleDialog.form.endTime || null
  })
  ElMessage.success(tp('定时任务已保存'))
  scheduleDialog.visible = false
  await reloadSchedules()
}

async function toggleScheduleEnabled(row, enabledBool) {
  await saveIotSchedule(activeWorkingProductId.value, {
    ...row,
    enabled: enabledBool ? 1 : 0
  })
  row.enabled = enabledBool ? 1 : 0
  ElMessage.success(enabledBool ? tp('定时任务已开启') : tp('定时任务已关闭'))
}

async function batchToggleSchedules(enabledVal) {
  if (!selectedScheduleRows.value.length) return
  for (const row of selectedScheduleRows.value) {
    await saveIotSchedule(activeWorkingProductId.value, { ...row, enabled: enabledVal })
  }
  ElMessage.success(enabledVal ? tp('已批量开启定时任务') : tp('已批量关闭定时任务'))
  await reloadSchedules()
}

async function batchDeleteSchedules() {
  if (!selectedScheduleRows.value.length) return
  for (const row of selectedScheduleRows.value) {
    await deleteIotSchedule(activeWorkingProductId.value, row.id)
  }
  selectedScheduleRows.value = []
  ElMessage.success(tp('已批量删除定时任务'))
  await reloadSchedules()
}

async function removeSchedule(id) {
  await deleteIotSchedule(activeWorkingProductId.value, id)
  schedules.value = schedules.value.filter(item => item.id !== id)
}

async function handleRunScheduleNow(row) {
  const targetId = activeWorkingProductId.value
  let res = null
  try {
    res = await runIotScheduleNow(targetId, row.id, false)
  } catch (err) {
    const status = err?.response?.status ?? err?.code
    const msg = String(err?.response?.data?.msg || err?.message || '')
    if (status === 409 || msg.includes('停用') || msg.includes('有效期') || msg.includes('强制执行')) {
      try {
        await ElMessageBox.confirm(
          msg || tp('该任务当前未启用或不在有效期内，确定强制立即执行一次吗？'),
          tp('强制执行确认'),
          { type: 'warning', confirmButtonText: tp('强制执行'), cancelButtonText: tp('取消') }
        )
      } catch {
        return
      }
      res = await runIotScheduleNow(targetId, row.id, true)
    } else {
      throw err
    }
  }
  const created = Array.isArray(res?.data) ? res.data : []
  ElMessage.success(`${tp('已触发立即执行，生成日志')} ${created.length} ${tp('条')}`)
  await openScheduleLogsDrawer()
}

async function openScheduleLogsDrawer() {
  scheduleLogDrawer.visible = true
  await loadScheduleLogsPage(1)
}

async function loadScheduleLogsPage(page = scheduleLogDrawer.pageNum) {
  scheduleLogDrawer.pageNum = Math.max(1, Number(page || 1))
  scheduleLogDrawer.loading = true
  try {
    const res = await listIotScheduleLogsPage(activeWorkingProductId.value, {
      pageNum: scheduleLogDrawer.pageNum,
      pageSize: scheduleLogDrawer.pageSize
    })
    const data = res?.data
    if (Array.isArray(data)) {
      scheduleLogDrawer.logs = data
      scheduleLogDrawer.total = data.length
    } else {
      scheduleLogDrawer.logs = Array.isArray(data?.rows) ? data.rows : []
      scheduleLogDrawer.total = Number(data?.total ?? scheduleLogDrawer.logs.length)
    }
  } finally {
    scheduleLogDrawer.loading = false
  }
}

async function openRouteLogsDrawer(routeType = '') {
  routeLogDrawer.routeType = routeType
  routeLogDrawer.status = ''
  routeLogDrawer.visible = true
  await loadRouteLogsPage(1)
}

async function loadRouteLogsPage(page = routeLogDrawer.pageNum) {
  routeLogDrawer.pageNum = Math.max(1, Number(page || 1))
  routeLogDrawer.loading = true
  try {
    const res = await listIotRouteLogs(activeWorkingProductId.value, {
      routeType: routeLogDrawer.routeType || undefined,
      status: routeLogDrawer.status || undefined,
      pageNum: routeLogDrawer.pageNum,
      pageSize: routeLogDrawer.pageSize
    })
    const data = res?.data
    if (Array.isArray(data)) {
      routeLogDrawer.logs = data
      routeLogDrawer.total = data.length
    } else {
      routeLogDrawer.logs = Array.isArray(data?.rows) ? data.rows : []
      routeLogDrawer.total = Number(data?.total ?? routeLogDrawer.logs.length)
    }
  } finally {
    routeLogDrawer.loading = false
  }
}

async function handleRetryRouteLog(row) {
  if (!row?.id) return
  routeLogDrawer.retryingId = row.id
  try {
    await retryIotRouteLog(activeWorkingProductId.value, row.id)
    ElMessage.success(tp('已触发重新投递'))
    await loadRouteLogsPage(routeLogDrawer.pageNum)
  } finally {
    routeLogDrawer.retryingId = ''
  }
}

function openWebhookDialog(row = null) {
  const isEdit = row && row.id
  const cfg = isEdit ? parseRouteConfig(row.configJson) : {}
  webhookDialog.id = isEdit ? row.id : ''
  webhookDialog.name = isEdit ? (row.name || '') : ''
  webhookDialog.url = cfg.url || ''
  webhookDialog.secret = ''
  webhookDialog.enabled = isEdit && row.enabled != null ? Number(row.enabled) : 1
  webhookDialog.visible = true
}

async function submitWebhook() {
  await saveIotRoute(activeWorkingProductId.value, {
    id: webhookDialog.id || undefined,
    name: webhookDialog.name,
    routeType: 'API_WEBHOOK',
    enabled: Number(webhookDialog.enabled ?? 1),
    configJson: JSON.stringify({
      url: webhookDialog.url,
      method: 'POST',
      secret: webhookDialog.secret || ''
    })
  })
  ElMessage.success(tp('转发规则已保存'))
  webhookDialog.visible = false
  const res = await listIotRoutes(activeWorkingProductId.value)
  routes.value = res?.data || []
}

function openOssRouteDialog(row = null) {
  const isEdit = row && row.id
  const cfg = isEdit ? parseRouteConfig(row.configJson) : {}
  ossRouteDialog.id = isEdit ? row.id : ''
  ossRouteDialog.name = isEdit ? (row.name || '默认 OSS 文件归档') : '默认 OSS 文件归档'
  ossRouteDialog.ossConfigKey = cfg.ossConfigKey || 'default'
  ossRouteDialog.pathSuffix = cfg.pathSuffix || 'records'
  ossRouteDialog.enabled = isEdit && row.enabled != null ? Number(row.enabled) : 1
  ossRouteDialog.visible = true
}

async function submitOssRoute() {
  if (!String(ossRouteDialog.name || '').trim()) {
    ElMessage.warning(tp('请输入规则名称'))
    return
  }
  await saveIotRoute(activeWorkingProductId.value, {
    id: ossRouteDialog.id || undefined,
    name: ossRouteDialog.name.trim(),
    routeType: 'OSS_FILE',
    enabled: Number(ossRouteDialog.enabled ?? 1),
    configJson: JSON.stringify({
      ossConfigKey: ossRouteDialog.ossConfigKey.trim() || 'default',
      pathSuffix: ossRouteDialog.pathSuffix.trim() || 'records'
    })
  })
  ElMessage.success(tp('OSS 文件路由已保存'))
  ossRouteDialog.visible = false
  const res = await listIotRoutes(activeWorkingProductId.value)
  routes.value = res?.data || []
}

function onSelectDetailPhrase(phrase) {
  const text = String(phrase || '').trim()
  if (!text) return
  mainProduct.value.description = text.slice(0, 500)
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
    const res = await testIotRouteConnection(activeWorkingProductId.value, payload)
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
    await saveIotRoute(activeWorkingProductId.value, payload)
    ElMessage.success(tp('MQ 转发规则已保存'))
    mqDialog.visible = false
    const res = await listIotRoutes(activeWorkingProductId.value)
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
    trustServerCertificate: Boolean(cfg.trustServerCertificate),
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
      trustServerCertificate: Boolean(f.trustServerCertificate),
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
    const res = await testIotRouteConnection(activeWorkingProductId.value, payload)
    const data = res?.data || {}
    const ok = data.connected !== false
    dbDialog.testResult = {
      ok,
      latencyMs: data.latencyMs,
      missingColumns: Array.isArray(data.missingColumns) ? data.missingColumns : [],
      sslSemantics: data.sslSemantics || '',
      message: data.message || (ok ? tp('连接测试成功') : tp('连接校验失败'))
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
    await saveIotRoute(activeWorkingProductId.value, payload)
    ElMessage.success(tp('外部数据库同步规则已保存'))
    dbDialog.visible = false
    const res = await listIotRoutes(activeWorkingProductId.value)
    routes.value = res?.data || []
  } finally {
    dbDialog.saving = false
  }
}

async function handleTestSavedRoute(row) {
  if (!row?.id) return
  testingRouteId.value = row.id
  try {
    const res = await testIotRouteConnection(activeWorkingProductId.value, {
      id: row.id,
      name: row.name,
      routeType: row.routeType,
      configJson: row.configJson
    })
    const data = res?.data || {}
    const ok = data.connected !== false
    const msg = `${data.message || (ok ? tp('连接测试成功') : tp('连接校验失败'))} (${data.latencyMs || 1} ms)`
    if (ok) ElMessage.success(msg)
    else ElMessage.error(msg)
  } catch (err) {
    if (err?.message) {
      ElMessage.error(err.message)
    }
  } finally {
    testingRouteId.value = ''
  }
}

async function removeRoute(id) {
  await deleteIotRoute(activeWorkingProductId.value, id)
  routes.value = routes.value.filter(item => item.id !== id)
}

function normalizeCodecDirection(raw) {
  const upper = String(raw || '').toUpperCase()
  if (upper === 'UP' || upper === 'UPLINK' || upper === 'DECODE') return 'UPLINK'
  if (upper === 'DOWN' || upper === 'DOWNLINK' || upper === 'ENCODE') return 'DOWNLINK'
  if (upper === 'BOTH') return 'BOTH'
  return 'UPLINK'
}

function openCodecDialog(row = null, opts = {}) {
  const isEdit = Boolean(row && row.id)
  codecDialog.mode = 'online'
  codecDialog.editorView = opts.editorView || 'code'
  codecDialog.showAdvanced = false
  codecDialog.uploadedFile = null
  codecDialog.plazaSelected = null
  codecDialog.sampleHint = opts.sampleHint || null
  codecDialog.selecting = false
  codecDialog.saving = false
  if (isEdit) {
    codecDialog.isStarterScript = false
    codecDialog.form = {
      id: row.id,
      name: row.name || '',
      codecType: row.codecType || 'SANDBOX_SCRIPT',
      direction: normalizeCodecDirection(row.direction),
      sourceParserUid: row.sourceParserUid,
      sourceParserVersion: row.sourceParserVersion,
      enabled: row.enabled ?? 1,
      scriptContent: row.scriptContent || '',
      mappingJson: row.mappingJson || '{}'
    }
  } else if (opts.prefillScript) {
    const nextCodecType = opts.codecType || 'SANDBOX_SCRIPT'
    codecDialog.isStarterScript = false
    codecDialog.plazaSelected = opts.plazaSelected || null
    codecDialog.showAdvanced = Boolean(opts.showAdvanced) || nextCodecType !== 'SANDBOX_SCRIPT'
    codecDialog.form = {
      id: '',
      name: opts.prefillName || '',
      codecType: nextCodecType,
      direction: normalizeCodecDirection(opts.direction || 'UPLINK'),
      sourceParserUid: opts.sourceParserUid,
      sourceParserVersion: opts.sourceParserVersion,
      enabled: 1,
      scriptContent: opts.prefillScript,
      mappingJson: opts.mappingJson || '{}'
    }
  } else {
    const starterState = createDefaultLuaBuilderState(tsl.value?.properties || [])
    codecDialog.isStarterScript = true
    codecDialog.form = {
      id: '',
      name: '',
      codecType: 'SANDBOX_SCRIPT',
      direction: 'UPLINK',
      enabled: 1,
      scriptContent: generateLuaFromBlocks(starterState),
      mappingJson: '{}'
    }
  }
  codecDialog.visible = true
}

function onCodecDialogPresetApplied({ name }) {
  if (!String(codecDialog.form.name || '').trim() && name) {
    codecDialog.form.name = name
  }
}

async function toggleCodecEnabled(codec) {
  const next = Number(codec.enabled) === 0 ? 1 : 0
  await saveIotCodec(activeWorkingProductId.value, {
    ...codec,
    enabled: next
  })
  const res = await listIotCodecs(activeWorkingProductId.value)
  codecs.value = res?.data || []
  if (editingTagCodecId.value === codec.id) {
    protoTagEnableOnSave.value = Number(next) === 1
  } else if (!editingTagCodecId.value) {
    protoTagEnableOnSave.value = !findOverlappingActiveUplinkCodec(codecs.value)
  }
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

async function handleCodecFile(file) {
  if (!file) return
  const form = codecDialog.form
  const content = await readCodecText(file)
  if (content == null) return ElMessage.error(tp('仅支持不含原生驱动引用的 UTF-8 文本规则，最多 16384 个字符'))
  if (!codecDialog.visible || codecDialog.form !== form) return
  form.scriptContent = content
  codecDialog.isStarterScript = false
  if (!String(form.name || '').trim()) {
    form.name = file.name.replace(/\.[^.]+$/, '')
  }
  let detectedType = 'SANDBOX_SCRIPT'
  if (/\.json$/i.test(file.name) && !/\bfunction\s+/.test(content)) {
    try {
      const parsed = JSON.parse(content)
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        detectedType = 'JSONPATH'
      }
    } catch {
      detectedType = 'SANDBOX_SCRIPT'
    }
  }
  form.codecType = detectedType
  codecDialog.uploadedFile = {
    name: file.name,
    size: formatFileSize(file.size),
    lines: content.split(/\r?\n/).length
  }
}

async function onCodecFileSelected(event) {
  const file = event.target?.files?.[0]
  if (event.target) event.target.value = ''
  await handleCodecFile(file)
}

async function onCodecFileDropped(event) {
  const file = event.dataTransfer?.files?.[0]
  await handleCodecFile(file)
}

function onPlazaParserSelected(fields, verifyStatus) {
  const normalized = {
    ...fields,
    direction: normalizeCodecDirection(fields?.direction)
  }
  Object.assign(codecDialog.form, normalized)
  codecDialog.isStarterScript = false
  codecDialog.plazaSelected = {
    verifyStatus,
    name: fields?.name || '',
    version: fields?.sourceParserVersion || '1.0.0',
    codecType: fields?.codecType || ''
  }
}

async function submitCodec() {
  const { name, scriptContent, mappingJson } = codecDialog.form
  if (!String(name || '').trim()) {
    return ElMessage.warning(tp('请填写解释器名称'))
  }
  if (codecDialog.mode === 'upload' && !codecDialog.uploadedFile) {
    return ElMessage.warning(tp('请先上传脚本文件'))
  }
  if (codecDialog.mode === 'plaza' && !codecDialog.plazaSelected) {
    return ElMessage.warning(tp('请先从开发广场选用一个解析器'))
  }
  if (!String(scriptContent || '').trim()) {
    return ElMessage.warning(tp('请先编写或生成解析脚本'))
  }
  if (![name, scriptContent, mappingJson].every(s => isSafeCodecText(s || ''))) {
    return ElMessage.error(tp('规则含原生驱动引用、二进制内容或超出长度限制'))
  }
  const cleanMapping = String(mappingJson || '').trim() || '{}'
  try {
    const parsed = JSON.parse(cleanMapping)
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      return ElMessage.warning(tp('字段映射 JSON 必须是对象格式'))
    }
  } catch {
    return ElMessage.warning(tp('字段映射 JSON 格式不合法'))
  }
  codecDialog.saving = true
  try {
    await saveIotCodec(activeWorkingProductId.value, {
      ...codecDialog.form,
      id: codecDialog.form.id || undefined,
      name: name.trim(),
      mappingJson: cleanMapping
    })
    ElMessage.success(tp('解释器已保存'))
    codecDialog.visible = false
    const res = await listIotCodecs(activeWorkingProductId.value)
    codecs.value = res?.data || []
    if (editingTagCodecId.value) {
      const refreshed = codecs.value.find(c => c.id === editingTagCodecId.value)
      if (!refreshed || !isTagRuleCodec(refreshed)) {
        editingTagCodecId.value = ''
        protoTagEnableOnSave.value = !findOverlappingActiveUplinkCodec(codecs.value)
      } else {
        protoTagName.value = refreshed.name || ''
        protoTagEnableOnSave.value = Number(refreshed.enabled) !== 0
        const hydrated = hydrateSavedTagRuleCodec(refreshed)
        if (hydrated.ok) {
          protoTags.value = hydrated.tokens.map(tok =>
            buildProtoToken(tok.kind, tok.prefix, tok.suffix, tok.value, tok.editable)
          )
          dryRun.payloadFormat = hydrated.payloadFormat
          dryRun.mappingJson = hydrated.mappingJson
          dryRun.showMapping = Boolean(hydrated.mappingJson)
        }
      }
    } else {
      protoTagEnableOnSave.value = !findOverlappingActiveUplinkCodec(codecs.value)
    }
  } finally {
    codecDialog.saving = false
  }
}

async function removeCodec(id) {
  await deleteIotCodec(activeWorkingProductId.value, id)
  codecs.value = codecs.value.filter(item => item.id !== id)
  if (dryRun.codecId === id) {
    dryRun.codecId = '__TAG_BUILDER__'
    dryRun.result = null
  }
  if (editingTagCodecId.value === id) {
    editingTagCodecId.value = ''
  }
  if (!editingTagCodecId.value) {
    protoTagEnableOnSave.value = !findOverlappingActiveUplinkCodec(codecs.value)
  }
}

function openDocForSelectedProtocol() {
  clearFeedTimer()
  feedIntervalSeconds.value = 0
  recordStage.value = 'doc'
  void loadDoc()
}

async function onSelectProtocolItem(key) {
  clearFeedTimer()
  feedIntervalSeconds.value = 0
  selectedProtocol.value = key
  if (bizChannel.value === 'file') {
    fileStage.value = 'from'
    void refreshFileRecords(1)
    return
  }
  if (bizChannel.value === 'av') {
    if (!videoIntegration.value || videoIntegration.value.productId !== activeWorkingProductId.value) {
      void refreshVideoOverview()
    }
    return
  }
  if (recordStage.value === 'doc') {
    void loadDoc()
  }
}

function canOpenInLuaEditor(codec) {
  const type = String(codec?.codecType || '').toUpperCase()
  return isLuaCodecScript(codec) || type === 'TAG_RULE' || type === 'PROTO_TAG' || type === 'JSONPATH'
}

async function openCodecInLuaEditor(codec) {
  const type = String(codec?.codecType || '').toUpperCase()
  if (isLuaCodecScript(codec)) {
    openCodecDialog(codec, { editorView: 'visual' })
    return
  }
  if (type === 'TAG_RULE' || type === 'PROTO_TAG' || type === 'JSONPATH') {
    const compiledRes = await compileIotCodecToLua(activeWorkingProductId.value, {
      codecType: type,
      scriptContent: codec.scriptContent || '',
      mappingJson: codec.mappingJson || '{}'
    })
    const luaScript = compiledRes?.data?.luaScript
    if (!luaScript) return
    const sampleFormat = type === 'JSONPATH'
      ? 'JSON'
      : (String(codec.scriptContent || '').includes('[HE:') ? 'HEX' : 'ASCII')
    const samplePayload = sampleFormat === 'JSON'
      ? JSON.stringify({ payload: { temp: 26.5, hum: 60 } }, null, 2)
      : (sampleFormat === 'ASCII' ? '#AA,26.5,60\r\n' : '55 00 01 09 02 58 DD 7A')
    openCodecDialog(null, {
      editorView: 'visual',
      prefillName: `${codec.name || tp('解析规则')} (Lua)`,
      prefillScript: luaScript,
      direction: 'UPLINK',
      mappingJson: codec.mappingJson || '{}',
      sampleHint: { format: sampleFormat, payload: samplePayload }
    })
  }
}

function loadCodecIntoDryRun(codec) {
  dryRun.codecId = codec.id
  dryRun.mappingJson = codec.mappingJson || ''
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
  if (dryRun.codecId !== '__TAG_BUILDER__') {
    const picked = codecs.value.find(c => c.id === dryRun.codecId)
    if (picked) {
      dryRun.mappingJson = picked.mappingJson || ''
      if (picked.codecType === 'JSONPATH') dryRun.payloadFormat = 'JSON'
      else if (picked.codecType === 'TAG_RULE') dryRun.payloadFormat = String(picked.scriptContent || '').includes('[HE:') ? 'HEX' : 'ASCII'
    }
  }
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
    const res = await dryRunIotCodec(activeWorkingProductId.value, {
      codecType,
      direction: dryRun.codecId === '__TAG_BUILDER__'
        ? 'DECODE'
        : (['DOWN', 'DOWNLINK', 'ENCODE'].includes(String(codecs.value.find(c => c.id === dryRun.codecId)?.direction || '').toUpperCase()) ? 'ENCODE' : 'DECODE'),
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
      void runFeedSimulation({ silent: true })
    }, secs * 1000)
    ElMessage.success(`${tp('已开启定时模拟上报：每')} ${secs}s`)
  } else {
    ElMessage.info(tp('已关闭定时模拟上报'))
  }
}

async function runFeedSimulation(options = {}) {
  const silent = Boolean(options && typeof options === 'object' && options.silent === true)
  try {
    const data = JSON.parse(feedForm.jsonText)
    const shouldWriteReal = Boolean(feedForm.deviceId && feedForm.writeReal)
    const res = await simulateIotFeed(activeWorkingProductId.value, {
      deviceId: shouldWriteReal ? feedForm.deviceId : undefined,
      dryRun: !shouldWriteReal,
      data
    })
    feedResult.value = res?.data
    if (!silent) ElMessage.success(shouldWriteReal ? tp('已写入真实设备并完成联动校验') : tp('纯仿真校验通过（未修改设备数据）'))
  } catch (err) {
    feedResult.value = { error: err?.message || String(err) }
  }
}

async function loadDoc() {
  const targetId = activeWorkingProductId.value
  if (!targetId) return
  const seq = workingLoadSeq
  const proto = bizChannel.value === 'record' ? mapSidebarProtocolToCanonical(selectedProtocol.value) : undefined
  docLoading.value = true
  docLoadError.value = ''
  try {
    const res = await getIotIntegrationDoc(targetId, proto)
    if (seq !== workingLoadSeq || targetId !== activeWorkingProductId.value) return
    integrationDoc.value = res?.data || null
  } catch (err) {
    if (seq !== workingLoadSeq || targetId !== activeWorkingProductId.value) return
    integrationDoc.value = null
    docLoadError.value = err?.response?.data?.msg || err?.message || tp('加载对接文档失败')
  } finally {
    if (seq === workingLoadSeq) {
      docLoading.value = false
    }
  }
}

async function refreshVideoOverview(options = {}) {
  const silent = Boolean(options && typeof options === 'object' && options.silent === true)
  const targetId = activeWorkingProductId.value
  if (!targetId) return
  const seq = workingLoadSeq
  const vSeq = ++videoOverviewSeq
  videoLoading.value = true
  try {
    const res = await getIotVideoIntegration(targetId)
    if (vSeq !== videoOverviewSeq || seq !== workingLoadSeq || targetId !== activeWorkingProductId.value) return
    videoIntegration.value = res?.data || null
    workingLoadErrors.video = ''
  } catch (err) {
    if (vSeq === videoOverviewSeq && seq === workingLoadSeq) {
      const msg = err?.response?.data?.msg || err?.message || tp('探测音视频状态失败')
      workingLoadErrors.video = msg
      if (!silent) ElMessage.error(msg)
    }
  } finally {
    if (vSeq === videoOverviewSeq && seq === workingLoadSeq) {
      videoLoading.value = false
    }
  }
}

function openRestreamDialog(row = null) {
  restreamDialog.saving = false
  restreamDialog.id = row?.id || ''
  restreamDialog.name = row?.name || ''
  restreamDialog.sourceStreamUrl = row?.sourceStreamUrl || ''
  restreamDialog.url = row?.targetRtmpUrl || ''
  restreamDialog.visible = true
}

async function submitRestream() {
  if (!restreamDialog.name || !restreamDialog.sourceStreamUrl || !restreamDialog.url) {
    ElMessage.warning(tp('请填写任务名称、源流地址与目标 RTMP/SRT 地址'))
    return
  }
  if (restreamDialog.saving) return
  const targetId = activeWorkingProductId.value
  const seq = workingLoadSeq
  const editingId = restreamDialog.id
  const payload = {
    name: restreamDialog.name,
    targetRtmpUrl: restreamDialog.url,
    sourceStreamUrl: restreamDialog.sourceStreamUrl
  }
  restreamDialog.saving = true
  try {
    const res = editingId
      ? await updateIotRestream(targetId, editingId, payload)
      : await createIotRestream(targetId, payload)
    if (seq !== workingLoadSeq || targetId !== activeWorkingProductId.value) return
    videoOverviewSeq++
    const current = ensureVideoIntegrationObject(targetId)
    const saved = res?.data
    if (saved && saved.id) {
      const idx = current.restreams.findIndex(item => item.id === saved.id)
      if (idx >= 0) current.restreams.splice(idx, 1, saved)
      else current.restreams.unshift(saved)
      recomputeRestreamStats(current)
    }
    ElMessage.success(editingId ? tp('转推任务已更新') : tp('转推任务已添加'))
    restreamDialog.visible = false
  } catch (err) {
    if (seq === workingLoadSeq) {
      ElMessage.error(err?.response?.data?.msg || err?.message || tp('保存转推任务失败'))
    }
  } finally {
    restreamDialog.saving = false
  }
}

function loadCurrentModelRoute() {
  const { tab, expandDetails } = normalizeEditorTab(route.query?.tab)
  activeTab.value = tab
  detailsExpanded.value = expandDetails
  const autoFromCreate = route.query?.autoAiTsl === '1'
  if (autoFromCreate) {
    const nextQuery = { ...route.query }
    delete nextQuery.autoAiTsl
    router.replace({ path: route.path, query: nextQuery })
  }
  const targetId = productId.value
  void loadAll().then(loaded => {
    if (!loaded || targetId !== productId.value) return
    if (route.query?.panel === 'lua') {
      activeTab.value = 'biz'
      recordFromSubTab.value = 'codec'
      openCodecDialog(null, { editorView: 'visual' })
    }
    if (autoFromCreate) {
      activeTab.value = 'tsl'
      void triggerAutoAiTslIfNeeded(true)
    } else if (activeTab.value === 'tsl') {
      void triggerAutoAiTslIfNeeded(false)
    }
  })
}

watch(activeTab, tab => {
  if (tab !== 'biz') {
    clearFeedTimer()
    feedIntervalSeconds.value = 0
  } else {
    if (bizChannel.value === 'record' && recordStage.value === 'doc' && !integrationDoc.value && !docLoading.value) {
      void loadDoc()
    }
    if (bizChannel.value === 'file' && !fileRecords.value.length && !fileRecordsLoading.value) {
      void refreshFileRecords(1)
    }
    if (bizChannel.value === 'av' && (!videoIntegration.value || videoIntegration.value.productId !== activeWorkingProductId.value) && !videoLoading.value) {
      void refreshVideoOverview({ silent: true })
    }
  }
  if (tab === 'tsl') {
    void triggerAutoAiTslIfNeeded(false)
  }
})

watch(productId, (nextId, prevId) => {
  if (!nextId || nextId === prevId) return
  loadSeq++
  workingLoadSeq++
  persistOpSeq++
  aiOpSeq++
  resetModelState()
  loadCurrentModelRoute()
})

onMounted(() => {
  loadCurrentModelRoute()
})

onBeforeRouteLeave(async () => {
  clearFeedTimer()
  if (!isMainDetailsDirty.value && !hasUnsavedWorkingChanges.value) return true
  try {
    await ElMessageBox.confirm(
      tp('当前页面存在未保存的更改，离开将丢失未保存内容，确定离开吗？'),
      tp('未保存更改提示'),
      { type: 'warning', confirmButtonText: tp('离开'), cancelButtonText: tp('留在本页') }
    )
    return true
  } catch {
    return false
  }
})

onBeforeUnmount(() => {
  clearFeedTimer()
  clearTimeout(detailInputDebounceTimer)
  clearTimeout(protoTagPreviewTimer)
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

.dme-load-alert {
  margin-bottom: 12px;
}

.dme-load-alert-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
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
}

.trait-bar {
  background: #f8fafc;
  border: none;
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

.views-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 26px;
  margin-bottom: 12px;
}

.views-scope-hint {
  font-size: 12px;
  color: #64748b;
  line-height: 1.4;
}

.views-subtitle {
  font-size: 12px;
  color: #64748b;
  margin-bottom: 6px;
}

.views-empty-hint {
  padding: 12px 14px;
  border-radius: 8px;
  border: 1px dashed #cbd5e1;
  background: #f8fafc;
  color: #94a3b8;
  font-size: 12px;
}

.pro-view-card.is-default {
  cursor: pointer;
}

.pro-view-card.is-default:hover {
  background: #1a53e6;
  box-shadow: 0 6px 16px rgba(36, 104, 242, 0.22);
}

.view-card-top {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 8px;
}

.view-card-meta {
  min-width: 0;
  flex: 1;
}

.view-card-menu {
  flex-shrink: 0;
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
  border: none;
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
  border: none;
  border-radius: 8px;
  padding: 14px;
  background: #f6f8fc;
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
  gap: 20px;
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
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.codec-title-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  min-width: 0;
}

.codec-name {
  font-size: 13.5px;
  color: #0f172a;
  max-width: 340px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.codec-line-count {
  font-size: 11px;
  color: #64748b;
}

.codec-preview-line {
  font-size: 12px;
  color: #64748b;
  font-family: Consolas, 'JetBrains Mono', Monaco, monospace;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}

.codec-actions {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 12px;
  white-space: nowrap;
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

.tag-preview-flex {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}

.tag-preview-main,
.tag-preview-actions {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.tag-lua-preview {
  margin: -6px 0 14px;
  max-height: 220px;
  overflow: auto;
  font-size: 12px;
  line-height: 1.5;
}

.dryrun-lua-details {
  margin-top: 8px;
  font-size: 12px;
  color: #2468f2;
}

.dryrun-lua-details summary {
  cursor: pointer;
  user-select: none;
}

.dryrun-lua-box {
  margin-top: 6px;
  max-height: 200px;
  overflow: auto;
  font-size: 12px;
  line-height: 1.5;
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

.dme-subtab-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 18px;
  height: 18px;
  margin-left: 6px;
  padding: 0 6px;
  border-radius: 999px;
  background: #eef4ff;
  color: #2468f2;
  font-size: 11px;
  font-weight: 600;
  line-height: 1;
}

.dme-saved-tag-panel {
  margin-bottom: 16px;
  padding: 12px 14px;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  background: #f8fafd;
}

.dme-saved-tag-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.dme-saved-tag-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.dme-saved-tag-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 9px 12px;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  background: #ffffff;
  cursor: pointer;
  transition: border-color 0.15s ease, background-color 0.15s ease;
}

.dme-saved-tag-row:hover {
  border-color: #93c5fd;
  background: #f8fbff;
}

.dme-saved-tag-row.is-active {
  border-color: #bbf7d0;
  background: #f6fef9;
}

.dme-saved-tag-row.is-editing {
  border-color: #2468f2;
  box-shadow: 0 0 0 2px rgba(36, 104, 242, 0.1);
}

.dme-saved-tag-main {
  flex: 1 1 260px;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.dme-saved-tag-rule {
  font-family: Consolas, Menlo, monospace;
  font-size: 12px;
  color: #475569;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dme-saved-tag-empty {
  padding: 8px 10px;
  border: 1px dashed #cbd5e1;
  border-radius: 8px;
  background: #ffffff;
  color: #64748b;
  font-size: 12px;
  line-height: 1.5;
}

.proto-save-meta-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 10px;
  padding: 8px 12px;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  background: #f8fafc;
}

.proto-save-name-input {
  width: min(300px, 100%);
}

.proto-enable-checkbox {
  margin-right: 0;
  height: auto;
}

.proto-save-warn-hint {
  font-size: 12px;
  color: #b45309;
  background: #fffbeb;
  border: 1px solid #fde68a;
  border-radius: 6px;
  padding: 2px 8px;
  line-height: 1.5;
  overflow-wrap: anywhere;
}

.proto-action-left {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  flex: 1 1 320px;
  min-width: 0;
}

.proto-preset-select {
  width: min(340px, 100%);
}

.proto-preset-opt-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  min-width: 0;
}

.proto-preset-opt-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  min-width: 0;
}

.proto-preset-opt-meta {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.proto-preset-ver {
  font-size: 11px;
  color: #64748b;
}

.proto-plaza-status-bar,
.proto-plaza-error-bar {
  margin-top: 8px;
  padding: 7px 12px;
  border-radius: 8px;
  font-size: 12px;
  line-height: 1.5;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  overflow-wrap: anywhere;
}

.proto-plaza-status-bar {
  background: #eef4ff;
  border: 1px solid #dbeafe;
  color: #1856ab;
}

.proto-plaza-error-bar {
  background: #fef2f2;
  border: 1px solid #fecaca;
  color: #b42318;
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

.tsl-param-editor {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.tsl-json-textarea :deep(textarea) {
  font-family: Consolas, 'Courier New', monospace;
  font-size: 12px;
  line-height: 1.5;
}

.tsl-param-hint-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.control-target-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 13px;
  color: #1e293b;
}

.control-target-meta code {
  background: #f1f5f9;
  padding: 2px 7px;
  border-radius: 5px;
  font-family: Consolas, monospace;
  font-size: 12px;
  color: #334155;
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
  border: none;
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

.m2m-ref-panel {
  margin-top: 24px;
  padding-top: 0;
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

.dme-page {
  padding-bottom: 84px;
}

.dme-page > .pro-surface {
  border: none;
}

.dme-page .pro-proto-tree {
  border-right: none;
  padding-right: 4px;
}

.dme-page .pro-view-card.is-secondary {
  border-color: transparent;
}

.dme-page .pro-view-card.is-secondary:hover {
  border-color: #2468f2;
}

.dme-upload-surface {
  background: #f8fafc;
  border: none;
  box-shadow: none;
}

.dme-detail-card {
  background: transparent;
  border: none;
  border-radius: 0;
  padding: 0;
  margin-bottom: 18px;
}

.dme-basic-tabs {
  margin-bottom: 10px;
}

.dme-detail-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.dme-detail-name-group {
  display: flex;
  align-items: center;
  gap: 12px;
  flex: 1;
  min-width: 0;
  flex-wrap: wrap;
}

.dme-name-label {
  font-size: 13px;
  font-weight: 500;
  color: #334155;
  white-space: nowrap;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.dme-req-star {
  color: #ef4444;
}

.dme-name-input {
  width: 280px;
  max-width: 100%;
}

.dme-name-input :deep(.el-input__wrapper) {
  background: #ffffff;
  border-radius: 7px;
  box-shadow: 0 0 0 1px #d7e1ef inset;
  height: 34px;
}

.dme-name-input :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 1px #2468f2 inset, 0 0 0 3px rgba(36, 104, 242, 0.08);
}

.dme-more-traits-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.dme-more-traits-btn.is-open {
  background: rgba(36, 104, 242, 0.12);
  font-weight: 600;
}

.dme-more-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: 999px;
  background: #2468f2;
  color: #ffffff;
  font-size: 11px;
  font-weight: 600;
  line-height: 1;
}

.dme-more-arrow {
  font-size: 12px;
  transition: transform 0.2s ease;
}

.dme-more-arrow.is-open {
  transform: rotate(180deg);
}

.dme-trait-panel {
  margin-top: -2px;
  margin-bottom: 14px;
}

.dme-detail-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.dme-expand-btn {
  border: none;
  background: transparent;
  color: #2468f2;
  font-size: 13px;
  font-weight: 500;
  padding: 6px 10px;
  border-radius: 6px;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  cursor: pointer;
  white-space: nowrap;
  transition: background-color 0.15s ease, color 0.15s ease;
}

.dme-expand-btn:hover {
  background: #edf3ff;
  color: #1d4ed8;
}

.dme-expand-icon {
  transition: transform 0.2s ease;
}

.dme-expand-icon.is-open {
  transform: rotate(180deg);
}

.dme-table-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}

.dme-table-section-title-group {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.dme-table-count-pill {
  display: inline-flex;
  align-items: center;
  padding: 1px 8px;
  border-radius: 999px;
  background: #eef4ff;
  color: #2468f2;
  font-size: 12px;
  font-weight: 600;
  line-height: 18px;
}

.pro-table.has-fold-bar {
  border-bottom-left-radius: 0;
  border-bottom-right-radius: 0;
}

.dme-table-fold-bar {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 8px 12px;
  background: linear-gradient(180deg, #f8fbff 0%, #f1f6ff 100%);
  border: 1px solid #e2e8f0;
  border-top: none;
  border-radius: 0 0 8px 8px;
}

.dme-table-fold-btn {
  border: none;
  background: transparent;
  color: #2468f2;
  font-size: 13px;
  font-weight: 500;
  padding: 4px 14px;
  border-radius: 999px;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  transition: background-color 0.15s ease, color 0.15s ease;
}

.dme-table-fold-btn:hover {
  background: #e2ecff;
  color: #1d4ed8;
}

.dme-detail-body {
  margin-top: 16px;
  padding-top: 0;
}

.dme-detail-footer {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 10px;
  margin-top: 8px;
  padding-top: 4px;
}

.dme-sub-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 8px 14px;
  margin-bottom: 10px;
  border-radius: 8px;
  background: #f4f8ff;
  border: none;
  font-size: 12px;
  color: #334155;
}

.dme-sub-banner-main,
.dme-sub-banner-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.dme-working-shell {
  min-height: 220px;
}

.biz-model-strip {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}

.biz-model-chip {
  height: 32px;
  padding: 0 15px;
  border-radius: 999px;
  border: 1px solid #dbe4f2;
  background: #ffffff;
  color: #334155;
  font-size: 13px;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 240px;
  cursor: pointer;
  transition: all 0.16s ease;
}

.biz-model-chip:hover {
  border-color: #2468f2;
  color: #2468f2;
  background: #f5f9ff;
}

.biz-model-chip.is-active,
.biz-model-chip.is-active:hover {
  background: #2468f2;
  border-color: #2468f2;
  color: #ffffff;
  box-shadow: 0 2px 8px rgba(36, 104, 242, 0.22);
}

.biz-model-chip.is-main-chip {
  padding: 0 18px;
}

.biz-model-chip.is-sub-model-chip {
  padding: 0 10px 0 14px;
}

.biz-chip-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.biz-chip-detach {
  width: 16px;
  height: 16px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  line-height: 1;
  color: #94a3b8;
  opacity: 0.72;
  flex-shrink: 0;
  transition: all 0.14s ease;
}

.biz-chip-detach:hover {
  background: rgba(239, 68, 68, 0.14);
  color: #ef4444;
  opacity: 1;
}

.biz-model-chip.is-active .biz-chip-detach {
  color: rgba(255, 255, 255, 0.82);
}

.biz-model-chip.is-active .biz-chip-detach:hover {
  background: rgba(255, 255, 255, 0.24);
  color: #ffffff;
}

.biz-more-btn {
  height: 32px;
  padding: 0 8px;
  border: none;
  background: transparent;
  color: #2468f2;
  font-size: 13px;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  gap: 2px;
  cursor: pointer;
}

.biz-more-btn:hover {
  color: #1d4ed8;
}

.biz-model-chip.is-add-sub-chip {
  border-style: dashed;
  border-color: #2468f2;
  background: #f5f9ff;
  color: #2468f2;
}

.biz-model-chip.is-add-sub-chip:hover {
  background: #e8f0fe;
  border-color: #1d54c8;
  color: #1d54c8;
}

.biz-sub-context-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 8px 14px;
  margin-bottom: 12px;
  border-radius: 8px;
  background: #f4f8ff;
  border: none;
  font-size: 12px;
  color: #334155;
}

.biz-sub-context-main,
.biz-sub-context-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.biz-sub-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #2468f2;
  flex-shrink: 0;
}

.biz-sub-key {
  background: #e6efff;
  color: #1d4ed8;
  padding: 1px 6px;
  border-radius: 4px;
  font-family: Consolas, monospace;
  font-size: 11px;
}

.biz-workspace-wrap {
  min-height: 180px;
}

.sub-model-mode-bar {
  display: flex;
  justify-content: flex-start;
  margin-bottom: 16px;
}

.biz-opt-row {
  display: flex;
  align-items: center;
  gap: 7px;
  width: 100%;
  min-width: 0;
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
  flex-shrink: 0;
}

.pro-btn-ai-magic {
  height: 34px;
  padding: 0 15px;
  border-radius: 20px;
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

.dme-unsaved-dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #f59e0b;
  margin-left: 5px;
  vertical-align: middle;
}

.dme-shadow-meta-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.dme-shadow-live-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.dme-server-lua-wrap {
  margin-bottom: 12px;
}

.dme-from-tabs-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}

.dme-codec-form {
  max-height: calc(100vh - 208px);
  overflow-y: auto;
  padding-right: 2px;
}

.dme-codec-name-input {
  max-width: 440px;
}

.dme-codec-mode-item {
  margin-bottom: 0;
}

.dme-codec-mode-item :deep(.el-form-item__content) {
  display: flex;
  flex-direction: column;
  align-items: stretch;
}

.dme-codec-mode-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  min-height: 32px;
}

.dme-codec-adv-btn {
  color: #64748b;
  font-size: 12px;
}

.dme-codec-adv-btn:hover {
  color: #2468f2;
}

.dme-codec-advanced-panel {
  margin-top: 8px;
  padding: 12px 14px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.dme-codec-adv-grid {
  display: flex;
  align-items: center;
  gap: 24px;
  flex-wrap: wrap;
}

.dme-codec-adv-field {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.dme-codec-adv-mapping {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.dme-codec-adv-label {
  font-size: 12px;
  color: #475569;
  font-weight: 500;
  white-space: nowrap;
}

.dme-codec-stage {
  width: 100%;
  margin-top: 10px;
}

.dme-codec-upload-stage {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.dme-codec-dropzone-lg {
  padding: 46px 24px;
  gap: 10px;
}

.dme-upload-title {
  font-size: 14px;
  font-weight: 600;
  color: #1e293b;
}

.dme-upload-sub {
  font-size: 12px;
  color: #64748b;
}

.dme-codec-uploaded-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 12px 14px;
  border: 1px solid #dbe3ef;
  border-radius: 8px;
  background: #f8fafd;
}

.dme-uploaded-info {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  color: #1e293b;
  font-size: 13px;
}

.dme-uploaded-ops {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.dme-codec-plaza-stage {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.dme-codec-plaza-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 8px 12px;
  background: #f0f6ff;
  border: 1px solid #dbeafe;
  border-radius: 8px;
}

.dme-codec-footer-btn {
  min-width: 108px;
  height: 36px;
}

.dme-server-lua-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
}

.dme-tags-empty {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.dme-matched-triggers {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 8px;
}

.dme-pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}

.dme-inline-warn {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 12px;
  color: #b45309;
  background: #fffbeb;
  border: 1px solid #fde68a;
  border-radius: 6px;
  padding: 4px 10px;
}

.dme-diff-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.dme-diff-lists {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  max-height: 360px;
  overflow-y: auto;
}

.dme-diff-section {
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  padding: 10px;
}

.dme-diff-items {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
}

.dme-diff-row.is-add { color: #15803d; }
.dme-diff-row.is-mod { color: #1d4ed8; }
.dme-diff-row.is-rem { color: #b91c1c; }

@media (max-width: 1400px) {
  .dme-shadow-live-grid,
  .dme-diff-lists {
    grid-template-columns: 1fr;
  }
}
</style>
