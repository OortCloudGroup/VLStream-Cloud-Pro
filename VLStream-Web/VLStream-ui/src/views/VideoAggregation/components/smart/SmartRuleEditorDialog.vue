<template>
  <el-dialog
    :model-value="visible"
    class="sre-dialog"
    width="min(1440px, 95vw)"
    align-center
    append-to-body
    :show-close="false"
    :close-on-click-modal="false"
    :close-on-press-escape="!anyOverlayOpen"
    :before-close="handleBeforeClose"
    @update:model-value="val => { if (!val) closeDialog() }"
  >
    <div class="sre-shell" :class="{ 'is-video-fit': isVideoFitLayout }">
      <!-- Top Bar 1: Command & Status Header (NO bottom footer!) -->
      <header class="sre-topbar">
        <div class="sre-topbar-left">
          <button
            type="button"
            class="sre-back-btn"
            aria-label="返回 Smart 事件"
            :disabled="saving || refBusy"
            @click="requestClose"
          >
            <ChevronLeft :size="16" />
          </button>
          <h3 class="sre-title">{{ headerTitle }} · {{ device?.deviceName || device?.deviceId }}</h3>
          <span v-if="activeRule" class="pro-status-pill sre-state-pill" :class="activeStatePillClass">
            <span class="sre-pill-dot" aria-hidden="true" />
            {{ ruleStateText(activeRule) }}
          </span>
          <span class="sre-vdiv" aria-hidden="true" />
          <div class="sre-statusline">
            <span>配置修订 v{{ revision }}</span>
            <template v-if="activeRule">
              <span class="sre-sep">·</span>
              <span>本次运行触发 <strong>{{ activeRuntime?.trigger_count ?? 0 }}</strong> 次</span>
            </template>
            <span class="sre-sep">·</span>
            <span :class="{ 'is-dirty': isDirty, 'is-warn': Boolean(pollNotice) }">{{ statusLineText }}</span>
          </div>
        </div>

        <div class="sre-topbar-right">
          <button
            type="button"
            class="sre-cmd-ghost is-link"
            :disabled="!activeRule"
            @click="testDialogVisible = true"
          >
            <FlaskConical :size="14" />
            <span>测试检测</span>
          </button>
          <button
            type="button"
            class="sre-cmd-ghost"
            :disabled="saving || refBusy || reloading"
            @click="handleReload"
          >
            <RefreshCw :size="14" :class="{ 'sre-spin': reloading }" />
            <span>重新读取</span>
          </button>
          <button
            type="button"
            class="sre-cmd-ghost"
            :disabled="!isDirty || saving || refBusy || testRunning"
            @click="cancelChanges"
          >
            <span>取消修改</span>
          </button>
          <button
            type="button"
            class="sre-cmd-primary"
            :disabled="revisionConflict || !isDirty || saving || refBusy || testRunning"
            @click="saveConfig"
          >
            <span>{{ saving ? '保存中…' : '保存配置' }}</span>
          </button>
        </div>
      </header>

      <!-- Error Banner -->
      <div v-if="bannerError" class="sre-banner-wrap">
        <el-alert type="error" show-icon :closable="false">
          <template #title>
            <div class="sre-banner-row">
              <span>{{ bannerError }}</span>
              <el-button v-if="revisionConflict" size="small" type="primary" link @click="handleReload">
                重新读取最新配置
              </el-button>
            </div>
          </template>
        </el-alert>
      </div>

      <!-- Top Bar 2: Horizontal Rule Switcher + 2-Tab Segmented Switch -->
      <div class="sre-rulebar">
        <div class="sre-rulebar-left">
          <div class="sre-rulebar-pinned">
            <template v-if="filterEventType">
              <div class="sre-scope-mini">
                <button
                  type="button"
                  class="sre-scope-chip"
                  :class="{ 'is-active': scopeFiltered }"
                  @click="toggleScope(true)"
                >
                  当前类型 ({{ filteredRuleCount }})
                </button>
                <button
                  type="button"
                  class="sre-scope-chip"
                  :class="{ 'is-active': !scopeFiltered }"
                  @click="toggleScope(false)"
                >
                  全部 ({{ rules.length }})
                </button>
              </div>
            </template>

            <el-select
              v-if="!filterEventType || !scopeFiltered"
              v-model="newEventType"
              filterable
              size="small"
              class="sre-type-select"
              placeholder="选择事件类型"
            >
              <el-option-group v-for="group in groupedOptions" :key="group.id" :label="group.label">
                <el-option v-for="item in group.items" :key="item.id" :label="item.name" :value="item.id" />
              </el-option-group>
            </el-select>

            <button
              type="button"
              class="sre-add-pill"
              :disabled="saving || refBusy || testRunning || rules.length >= maxRules"
              @click="addRule"
            >
              + 新增规则
            </button>

            <el-popover v-model:visible="quotaPopoverOpen" trigger="click" width="380" placement="bottom-start">
              <template #reference>
                <button type="button" class="sre-quota-link">
                  配额 {{ enabledCount }}/{{ maxEnabledRules }} · NPU {{ activeModelCount }}/{{ maxModels }}
                </button>
              </template>
              <div class="sre-quota-pop">
                <p><strong>设备配额与共享推理说明</strong></p>
                <p>最多保存 {{ maxRules }} 条规则，最多同时启用 {{ maxEnabledRules }} 条规则，最多同时激活 {{ maxModels }} 个 AI 模型（当前占用 {{ activeModelCount }}/{{ maxModels }} 槽位）。</p>
                <p>同一内置模型包内的多条规则共享一次推理，仅占 1 个 NPU 槽位；移动、遮挡、静物和音频基础检测不占用 NPU 槽位。</p>
                <p class="sre-quota-size" :class="{ 'is-error': rulesBytes > 36000 }">
                  当前配置序列化体积：<strong>{{ (rulesBytes / 1000).toFixed(1) }} / 36.0 KB</strong>（规则总数 {{ rules.length }}/{{ maxRules }}）
                </p>
              </div>
            </el-popover>
          </div>

          <div class="sre-rule-pills" role="tablist" aria-label="规则切换">
            <div
              v-for="rule in visibleRules"
              :key="rule.id"
              class="sre-rule-pill"
              :class="{ 'is-active': activeRuleId === rule.id }"
            >
              <button
                type="button"
                role="tab"
                :aria-selected="activeRuleId === rule.id"
                class="sre-rule-select"
                @click="activeRuleId = rule.id"
              >
                <span class="sre-pill-dot" :class="ruleDotClass(rule)" aria-hidden="true" />
                <span class="sre-pill-name">{{ rule.name || rule.id }}</span>
                <small>{{ ruleStateText(rule) }}</small>
              </button>
              <button
                type="button"
                class="sre-rule-del"
                :disabled="saving || refBusy || testRunning"
                :aria-label="`移除规则 ${rule.name}`"
                @click.stop="removeRule(rule.id)"
              >
                ×
              </button>
            </div>
          </div>
        </div>

        <div class="sre-seg-group" role="tablist" aria-label="工作区视图">
          <button
            type="button"
            role="tab"
            :aria-selected="activeTab === 'detect'"
            class="sre-seg-btn"
            :class="{ 'is-active': activeTab === 'detect' }"
            @click="activeTab = 'detect'"
          >
            画面与检测规则
          </button>
          <button
            type="button"
            role="tab"
            :aria-selected="activeTab === 'schedule_linkage'"
            class="sre-seg-btn"
            :class="{ 'is-active': activeTab === 'schedule_linkage' }"
            @click="activeTab = 'schedule_linkage'"
          >
            布防时间与联动方式
          </button>
        </div>
      </div>

      <!-- Main Workspace Body -->
      <div class="sre-body">
        <div v-if="!activeRule" class="sre-empty-wrap">
          <el-empty :image-size="76" description="当前筛选下暂无 Smart 事件规则">
            <el-button
              class="pro-btn-primary"
              size="small"
              :disabled="saving || rules.length >= maxRules"
              @click="addRule"
            >
              新建「{{ eventLabel(newEventType) }}」规则
            </el-button>
          </el-empty>
        </div>

        <!-- TAB 1: 画面与检测规则 -->
        <template v-else-if="activeTab === 'detect'">
          <!-- Audio Anomaly Dedicated 2-Column Layout -->
          <div v-if="activeMeta?.audio" class="sre-audio-layout">
            <section class="sre-card">
              <div class="sre-switch-row">
                <div>
                  <strong>启用当前规则</strong>
                  <small>保存配置后生效</small>
                </div>
                <el-switch v-model="activeRule.enabled" :disabled="saving || testRunning" />
              </div>

              <div class="sre-field">
                <label>规则名称</label>
                <el-input v-model="activeRule.name" size="small" maxlength="48" placeholder="请输入 1～96 字节名称" />
              </div>

              <div class="sre-audio-checks">
                <el-checkbox v-model="activeRule.parameters.abnormal_audio_input">异常音频输入</el-checkbox>
                <el-checkbox v-model="activeRule.parameters.sound_intensity_rises_steeply">声强陡升</el-checkbox>
                <el-checkbox v-model="activeRule.parameters.sound_intensity_drops_sharply">声强陡降</el-checkbox>
                <el-checkbox v-model="activeRule.parameters.low_level_enabled">持续低电平异常</el-checkbox>
              </div>

              <div class="sre-form-grid">
                <div class="sre-field">
                  <label>骤升灵敏度 (0–100)</label>
                  <div class="sre-slider-row">
                    <el-slider v-model="activeRule.parameters.sensitivity1" :min="0" :max="100" :disabled="!activeRule.parameters.sound_intensity_rises_steeply" />
                    <span class="sre-slider-val">{{ activeRule.parameters.sensitivity1 }}</span>
                  </div>
                </div>
                <div class="sre-field">
                  <label>声强阈值 (0–100)</label>
                  <div class="sre-slider-row">
                    <el-slider v-model="activeRule.parameters.sound_intensity_threshold" :min="0" :max="100" :disabled="!activeRule.parameters.sound_intensity_rises_steeply" />
                    <span class="sre-slider-val">{{ activeRule.parameters.sound_intensity_threshold }}</span>
                  </div>
                </div>
                <div class="sre-field">
                  <label>骤降灵敏度 (0–100)</label>
                  <div class="sre-slider-row">
                    <el-slider v-model="activeRule.parameters.sensitivity2" :min="0" :max="100" :disabled="!activeRule.parameters.sound_intensity_drops_sharply" />
                    <span class="sre-slider-val">{{ activeRule.parameters.sensitivity2 }}</span>
                  </div>
                </div>
                <template v-if="activeRule.parameters.low_level_enabled">
                  <div class="sre-field">
                    <label>低电平阈值 (-100 ～ -10 dBFS)</label>
                    <el-input-number
                      :model-value="activeRule.parameters.low_level_dbfs ?? -50"
                      :min="-100"
                      :max="-10"
                      :precision="0"
                      size="small"
                      style="width: 100%"
                      @update:model-value="val => activeRule.parameters.low_level_dbfs = val"
                    />
                  </div>
                  <div class="sre-field">
                    <label>低电平持续时间 (1–60 秒)</label>
                    <el-input-number
                      :model-value="activeRule.parameters.low_level_seconds ?? 10"
                      :min="1"
                      :max="60"
                      :precision="0"
                      size="small"
                      style="width: 100%"
                      @update:model-value="val => activeRule.parameters.low_level_seconds = val"
                    />
                  </div>
                </template>
              </div>

              <div class="sre-inspector-foot">
                <span class="sre-model-label">音频基础检测 · 不占 NPU 槽位</span>
                <el-popover v-model:visible="audioAdvPopoverOpen" trigger="click" width="380" placement="top-end">
                  <template #reference>
                    <button type="button" class="sre-adv-link">高级设置与说明 ›</button>
                  </template>
                  <div class="sre-adv-pop">
                    <div class="sre-field">
                      <label>规则 ID（稳定标识）</label>
                      <el-input v-model="editableRuleId" size="small" maxlength="64" :disabled="isActiveSaved" />
                    </div>
                    <p class="sre-hint">音频异常规则按 4.11 协议禁止配置非空检测区域及任何联动方式；需先在摄像机开启麦克风输入。</p>
                  </div>
                </el-popover>
              </div>
            </section>

            <section class="sre-card sre-audio-status-card">
              <h4 class="sre-subhead">音频检测运行状态</h4>
              <div class="sre-audio-kpis">
                <div class="sre-kpi">
                  <span>规则状态</span>
                  <strong>{{ ruleStateText(activeRule) }}</strong>
                </div>
                <div class="sre-kpi">
                  <span>本次运行触发</span>
                  <strong>{{ activeRuntime?.trigger_count ?? 0 }} 次</strong>
                </div>
                <div class="sre-kpi">
                  <span>最近触发原因</span>
                  <strong>{{ audioReasonText(activeRuntime?.last_audio_reason) }}</strong>
                </div>
                <div class="sre-kpi">
                  <span>最近上报电平</span>
                  <strong>
                    {{ activeRuntime?.rms_dbfs !== undefined ? `${Number(activeRuntime.rms_dbfs).toFixed(1)} dBFS` : '—' }}
                  </strong>
                </div>
              </div>
              <el-alert
                type="info"
                :closable="false"
                show-icon
                title="说明：MQTT 4.11 通道仅承载音频规则配置与运行状态回读，不推送实时音频波形流。如需查看实时 RMS / 峰值音量表，请前往原厂管理后台。"
              />
              <p v-if="activeRuntime?.last_trigger_at" class="sre-hint">
                最近触发时间：{{ formatEpoch(activeRuntime.last_trigger_at) }}
              </p>
              <p v-if="activeRule.enabled && enableBlockReason" class="sre-inline-warn" role="alert">
                {{ enableBlockReason }}
              </p>
            </section>
          </div>

          <!-- Standard Video-First 2-Column Workspace: LEFT ~70% Video Stage + RIGHT 356px Inspector -->
          <div v-else class="sre-video-layout">
            <div class="sre-stage-col">
              <SmartRuleGeometryEditor
                :key="activeRule.id"
                v-model="activeRule.parameters.geometry"
                :rule-id="activeRule.id"
                :event-type="activeRule.event_type"
                :direction="activeRule.parameters.direction"
                :counting-mode="activeRule.parameters.counting_mode || ''"
                :flow-shape="activeRule.parameters.flow_shape || ''"
                :entry-edge="Number(activeRule.parameters.entry_edge ?? 0)"
                :exit-edge="Number(activeRule.parameters.exit_edge ?? 1)"
                :device="device"
                :disabled="saving || testRunning"
              >
                <template #header-metrics>
                  <el-popover v-if="activeRule.event_type === 'passenger_flow'" v-model:visible="flowPopoverOpen" trigger="click" width="320">
                    <template #reference>
                      <button type="button" class="sre-metric-pill is-clickable">
                        进 {{ activeRuntime?.enter_count ?? '—' }} · 出 {{ activeRuntime?.leave_count ?? '—' }} · 净 {{ flowNet }}
                      </button>
                    </template>
                    <p class="sre-hint" style="margin: 0">
                      <template v-if="activeRule.parameters.counting_mode === 'region'">
                        其中区域内首次检出 {{ activeRuntime?.initial_enter_count ?? '—' }} 次。
                      </template>
                      统计值为人次（非去重人数），设备重启后清零；更改计数方式、入口边或区域会重置累计。
                    </p>
                  </el-popover>
                  <span v-else-if="activeRuntime?.target_count !== undefined" class="sre-metric-pill">
                    当前人数：{{ activeRuntime.target_count }}
                  </span>
                  <span v-if="activeRuntime?.density_percent !== undefined" class="sre-metric-pill">
                    密度：{{ Number(activeRuntime.density_percent).toFixed(1) }}%
                  </span>
                  <span v-if="activeRuntime?.absence_ms !== undefined" class="sre-metric-pill">
                    离岗：{{ (Number(activeRuntime.absence_ms) / 1000).toFixed(1) }}s
                  </span>
                </template>

                <template v-if="showFlowGatesBar" #above-video>
                  <div class="sre-flow-gates">
                    <label>
                      <span>外侧入口边</span>
                      <el-select v-model="activeRule.parameters.entry_edge" size="small" style="width: 112px" :disabled="saving">
                        <el-option
                          v-for="idx in edgeIndexes"
                          :key="idx"
                          :label="`${idx + 1} → ${(idx + 1) % edgeIndexes.length + 1}`"
                          :value="idx"
                          :disabled="idx === activeRule.parameters.exit_edge"
                        />
                      </el-select>
                    </label>
                    <label>
                      <span>内侧出口边</span>
                      <el-select v-model="activeRule.parameters.exit_edge" size="small" style="width: 112px" :disabled="saving">
                        <el-option
                          v-for="idx in edgeIndexes"
                          :key="idx"
                          :label="`${idx + 1} → ${(idx + 1) % edgeIndexes.length + 1}`"
                          :value="idx"
                          :disabled="idx === activeRule.parameters.entry_edge"
                        />
                      </el-select>
                    </label>
                    <el-button link type="primary" size="small" :disabled="saving" @click="swapFlowEdges">
                      反转内外方向
                    </el-button>
                  </div>
                </template>

                <template #footer-right>
                  <el-button
                    v-if="activeMeta?.staticObject"
                    size="small"
                    class="pro-btn-soft"
                    :loading="refBusy"
                    :disabled="!canCaptureRef"
                    @click="handleCaptureReference"
                  >
                    {{ activeRule.event_type === 'object_left' ? '建立空场基准' : '建立看守基准' }}
                  </el-button>
                  <span class="sre-bytes-meter" :class="{ 'is-error': rulesBytes > 36000 }">
                    rules {{ (rulesBytes / 1000).toFixed(1) }} / 36.0 KB
                  </span>
                </template>
              </SmartRuleGeometryEditor>
            </div>

            <!-- Right Fixed Parameter Inspector -->
            <div class="sre-inspector-col">
            <aside class="sre-inspector">
              <div class="sre-switch-row">
                <div>
                  <strong>启用当前规则</strong>
                  <small>保存配置后生效</small>
                </div>
                <el-switch v-model="activeRule.enabled" :disabled="saving || refBusy || testRunning" />
              </div>

              <div class="sre-field">
                <label>规则名称</label>
                <el-input v-model="activeRule.name" size="small" maxlength="48" placeholder="请输入 1～96 字节名称" />
              </div>

              <!-- Prominent Face Labeling Entry directly below Rule Name -->
              <button
                v-if="isFaceRule && !device?.dataOnly"
                type="button"
                class="sre-face-btn"
                :disabled="saving"
                @click="faceDialogVisible = true"
              >
                <UserCheck :size="15" />
                <span>人脸标注</span>
              </button>

              <div class="sre-form-grid">
                <!-- passenger_flow mode & shape -->
                <template v-if="activeRule.event_type === 'passenger_flow'">
                  <div class="sre-field">
                    <label>计数方式</label>
                    <el-select
                      :model-value="activeRule.parameters.counting_mode || ''"
                      size="small"
                      clearable
                      placeholder="旧版单线计数"
                      style="width: 100%"
                      @change="onFlowModeChanged"
                    >
                      <el-option label="区域进出计数" value="region" />
                      <el-option label="方向通行计数" value="directional" />
                    </el-select>
                  </div>

                  <div v-if="activeRule.parameters.counting_mode === 'directional'" class="sre-field">
                    <label>绘制方式</label>
                    <el-select
                      :model-value="activeRule.parameters.flow_shape || 'line'"
                      size="small"
                      style="width: 100%"
                      @change="onFlowShapeChanged"
                    >
                      <el-option label="线计数带" value="line" />
                      <el-option label="多边形计数带" value="polygon" />
                    </el-select>
                  </div>
                </template>

                <!-- Target Classes -->
                <div v-if="activeMeta?.modelRequired" class="sre-field" :class="{ 'is-span-2': !isFlowDirectionShape }">
                  <label>{{ classFieldLabel }}</label>
                  <el-select
                    v-if="classOptions.length"
                    v-model="activeRule.parameters.class_ids"
                    multiple
                    collapse-tags
                    collapse-tags-tooltip
                    size="small"
                    :multiple-limit="classLimit"
                    :disabled="isFixedBuiltinClass"
                    placeholder="请选择检测类别"
                    style="width: 100%"
                    @change="onClassIdsChanged"
                  >
                    <el-option
                      v-for="opt in classOptions"
                      :key="opt.id"
                      :label="`${opt.id} · ${opt.name}`"
                      :value="opt.id"
                    />
                  </el-select>
                  <el-input
                    v-else
                    :model-value="classSummaryInput"
                    size="small"
                    placeholder="如 0:person,1:fire"
                    @update:model-value="applyManualClasses"
                  />
                </div>

                <!-- Duration -->
                <div class="sre-field">
                  <label>{{ activeMeta?.durationLabel || '持续时间（秒）' }}</label>
                  <el-input-number
                    v-model="activeRule.parameters.duration_seconds"
                    :min="minDurationForRule"
                    :max="durationMax"
                    :precision="0"
                    size="small"
                    controls-position="right"
                    style="width: 100%"
                  />
                </div>

                <!-- Cooldown -->
                <div class="sre-field">
                  <label>{{ isFaceRule ? '同一姓名告警间隔（秒）' : '同规则告警间隔（秒）' }}</label>
                  <el-input-number
                    :model-value="activeRule.parameters.cooldown_seconds ?? 60"
                    :min="1"
                    :max="3600"
                    :precision="0"
                    size="small"
                    controls-position="right"
                    style="width: 100%"
                    @update:model-value="val => activeRule.parameters.cooldown_seconds = val"
                  />
                </div>

                <!-- Model-free sensitivity & area -->
                <template v-if="!activeMeta?.modelRequired">
                  <div class="sre-field">
                    <label>灵敏度 (1–100)</label>
                    <el-input-number
                      v-model="activeRule.parameters.sensitivity1"
                      :min="1"
                      :max="100"
                      :precision="0"
                      size="small"
                      controls-position="right"
                      style="width: 100%"
                    />
                  </div>
                  <div v-if="activeRule.event_type === 'motion_detection' || activeMeta?.staticObject" class="sre-field">
                    <label>最小变化面积 (%)</label>
                    <el-input-number
                      :model-value="activeRule.parameters.motion_area_percent ?? 3"
                      :min="0.1"
                      :max="activeMeta?.staticObject ? 60 : 100"
                      :step="0.5"
                      size="small"
                      controls-position="right"
                      style="width: 100%"
                      @update:model-value="val => activeRule.parameters.motion_area_percent = val"
                    />
                  </div>
                </template>

                <!-- Running sensitivity -->
                <div v-if="activeRule.event_type === 'running'" class="sre-field">
                  <label>奔跑速度灵敏度 (1–100)</label>
                  <el-input-number
                    v-model="activeRule.parameters.sensitivity1"
                    :min="1"
                    :max="100"
                    :precision="0"
                    size="small"
                    controls-position="right"
                    style="width: 100%"
                  />
                </div>

                <!-- Count threshold -->
                <div v-if="thresholdSpec" class="sre-field">
                  <label>{{ thresholdSpec.label }}</label>
                  <el-input-number
                    :model-value="activeRule.parameters.count_threshold"
                    :min="thresholdSpec.min"
                    :max="thresholdSpec.max"
                    :precision="0"
                    size="small"
                    controls-position="right"
                    style="width: 100%"
                    :placeholder="thresholdSpec.optional ? '留空仅统计' : ''"
                    @update:model-value="onCountThresholdChange"
                  />
                </div>

                <!-- Direction -->
                <div v-if="['line_crossing', 'passenger_flow', 'fire_equipment'].includes(activeRule.event_type)" class="sre-field">
                  <label>{{ activeRule.event_type === 'fire_equipment' ? '检测模式' : '方向模式' }}</label>
                  <el-select v-model="activeRule.parameters.direction" size="small" style="width: 100%">
                    <el-option :label="activeRule.event_type === 'fire_equipment' ? '缺失/变化 (both)' : '双向'" value="both" />
                    <el-option :label="activeRule.event_type === 'fire_equipment' ? '在位确认 (in)' : '进入'" value="in" />
                    <el-option :label="activeRule.event_type === 'fire_equipment' ? '缺失告警 (out)' : '离开'" value="out" />
                  </el-select>
                </div>
              </div>

              <!-- Confidence Slider -->
              <div v-if="activeMeta?.modelRequired" class="sre-field">
                <label>置信度阈值 (0–100)</label>
                <div class="sre-slider-row">
                  <el-slider v-model="activeRule.parameters.confidence" :min="0" :max="100" style="flex: 1" />
                  <el-input-number
                    v-model="activeRule.parameters.confidence"
                    :min="0"
                    :max="100"
                    :precision="0"
                    size="small"
                    controls-position="right"
                    style="width: 72px"
                  />
                </div>
              </div>

              <el-alert
                v-if="activeMeta?.staticObject"
                type="warning"
                :closable="false"
                show-icon
                class="sre-compact-alert"
                title="静物规则保存启用后需在画布右下角点击「建立基准」并保持稳定 5 秒。"
              />

              <p v-if="activeRule.enabled && enableBlockReason" class="sre-inline-warn" role="alert">
                {{ enableBlockReason }}
              </p>

              <!-- Quiet Footer Row inside Inspector -->
              <div class="sre-inspector-foot">
                <span class="sre-model-label" :title="boundModelLabel">{{ boundModelLabel }}</span>
                <el-popover v-model:visible="advPopoverOpen" trigger="click" width="420" placement="top-end">
                  <template #reference>
                    <button type="button" class="sre-adv-link">高级设置与说明 ›</button>
                  </template>
                  <div class="sre-adv-pop">
                    <div class="sre-field">
                      <label>规则 ID（稳定标识）</label>
                      <el-input
                        v-model="editableRuleId"
                        size="small"
                        maxlength="64"
                        :disabled="isActiveSaved"
                        placeholder="字母/数字/_/-，禁 ordinary_ 前缀"
                      />
                    </div>
                    <div v-if="activeMeta?.modelRequired" class="sre-field">
                      <label>绑定推理模型</label>
                      <el-select
                        v-if="!isFaceRule || !capabilities.builtin_face_model_id"
                        v-model="activeRule.model_id"
                        size="small"
                        clearable
                        filterable
                        allow-create
                        default-first-option
                        placeholder="留空由设备自动绑定内置模型"
                        style="width: 100%"
                        @change="onModelChanged"
                      >
                        <el-option
                          v-if="builtinOption"
                          :label="`${builtinLabel(builtinOption.modelId)}（内置自动绑定）`"
                          :value="builtinOption.modelId"
                        />
                        <el-option
                          v-for="m in customModelOptions"
                          :key="m.modelId"
                          :label="`${m.modelName} (${m.modelId})`"
                          :value="m.modelId"
                        />
                      </el-select>
                      <el-input
                        v-else
                        :model-value="`${capabilities.builtin_face_model_id}（内置人脸模型 · 固定绑定）`"
                        size="small"
                        disabled
                      />
                    </div>
                    <p v-if="activeMeta?.staticObject" class="sre-hint">
                      静物规则基于固定机位参考画面变化检测，不识别物品身份。修改规则或大幅移动机位后需重建基准。
                    </p>
                    <p v-else-if="isFaceRule" class="sre-hint">
                      点击上方「人脸标注」查看设备近期抓拍、填写姓名并勾选「用作识别样本」。检测置信度与姓名匹配相似度相互独立。
                    </p>
                    <p v-else-if="activeRule.event_type === 'unattended_hot_work'" class="sre-hint">
                      动火离人须同时绑定「火焰火花」与「人员」两类目标，在区域持续出现火焰且无人看守超过时长后告警。
                    </p>
                    <p v-else class="sre-hint">
                      事件类型代码：<code>{{ activeRule.event_type }}</code>。若规则绑定内置模型包，同包规则共享一次 NPU 推理。
                    </p>
                  </div>
                </el-popover>
              </div>
            </aside>
            </div>
          </div>
        </template>

        <!-- TAB 2: 布防时间与联动方式 -->
        <div v-else class="sre-sched-link-layout">
          <section class="sre-card sre-sched-card">
            <h4 class="sre-subhead">布防时间</h4>
            <SmartRuleScheduleEditor v-model="activeRule.schedule_time" :disabled="saving || testRunning" />
          </section>

          <section class="sre-card sre-link-card-wrap">
            <h4 class="sre-subhead">联动方式</h4>
            <el-alert
              v-if="linkageLockedAll"
              type="info"
              :closable="false"
              show-icon
              title="音频异常规则与草稿占位类型按 4.11 协议规定禁止开启任何联动。"
            />
            <div class="sre-linkage-list">
              <label class="sre-link-item">
                <div>
                  <strong>上报中心</strong>
                  <small>通过 MQTT / HTTP 通道上报告警事件</small>
                </div>
                <el-switch
                  v-model="activeRule.linkage_mode.upload_center"
                  :disabled="(device?.dataOnly && !activeRule.linkage_mode.upload_center) || linkageLockedAll || saving"
                  @change="val => { if (!val) activeRule.linkage_mode.recording = false }"
                />
              </label>

              <label class="sre-link-item">
                <div>
                  <strong>事件录像</strong>
                  <small>经 mqtt_media 上传临时片段，须先开启上报中心</small>
                </div>
                <el-switch
                  v-model="activeRule.linkage_mode.recording"
                  :disabled="(device?.dataOnly && !activeRule.linkage_mode.recording) || linkageLockedAll || !activeRule.linkage_mode.upload_center || saving"
                />
              </label>

              <label class="sre-link-item">
                <div>
                  <strong>FTP 存储联动</strong>
                  <small>
                    {{ capabilities.ftp ? (capabilities.ftp_enabled === false ? '固件支持，设备 FTP 未启用' : '归档告警截图至设备 FTP') : '当前固件未开放' }}
                  </small>
                </div>
                <el-switch
                  v-model="activeRule.linkage_mode.storage"
                  :disabled="(device?.dataOnly && !activeRule.linkage_mode.storage) || linkageLockedAll || !capabilities.ftp || saving"
                />
              </label>

              <label class="sre-link-item">
                <div>
                  <strong>邮件联动</strong>
                  <small>
                    {{ capabilities.email ? (capabilities.email_enabled === false ? '固件支持，设备邮件服务未启用' : '通过 SMTP 发送告警通知') : '当前固件未开放' }}
                  </small>
                </div>
                <el-switch
                  v-model="activeRule.linkage_mode.email_linkage"
                  :disabled="(device?.dataOnly && !activeRule.linkage_mode.email_linkage) || linkageLockedAll || !capabilities.email || saving"
                />
              </label>

              <label class="sre-link-item is-locked">
                <div>
                  <strong>硬件报警输出</strong>
                  <small>当前硬件不支持开关量输出（固定关闭）</small>
                </div>
                <el-switch :model-value="false" disabled />
              </label>
            </div>
          </section>
        </div>
      </div>
    </div>

    <!-- Independent Nested Dialog: Live Test -->
    <el-dialog
      v-model="testDialogVisible"
      title="测试检测"
      width="min(620px, 92vw)"
      append-to-body
      class="sre-sub-dialog"
      @closed="() => { if (testRunning) stopLiveTest('测试已停止') }"
    >
      <div v-if="activeRule" class="sre-test-box">
        <el-alert
          type="info"
          :closable="false"
          show-icon
          title="测试仅观察已保存、已启用规则的真实触发（最长 120 秒），不会修改配置或伪造告警。"
        />
        <p class="sre-test-guide">{{ testInstructionForEvent(activeRule.event_type) }}</p>
        <div class="sre-test-kpis">
          <div class="sre-kpi">
            <span>{{ flowTestMode ? '新增进出人次' : '新增触发次数' }}</span>
            <strong>{{ testHits }}</strong>
          </div>
          <div class="sre-kpi">
            <span>当前规则状态</span>
            <strong>{{ ruleStateText(activeRule) }}</strong>
          </div>
          <div class="sre-kpi">
            <span>最近联动状态</span>
            <strong>{{ formatLinkageStatus(activeRuntime?.linkage_status || 'none') }}</strong>
          </div>
        </div>
        <div class="sre-test-actions">
          <el-button class="pro-btn-primary" size="small" :disabled="!canStartTest || testRunning" @click="startLiveTest">
            开始 120 秒测试
          </el-button>
          <el-button v-if="testRunning" size="small" @click="stopLiveTest('已手动停止测试')">
            停止测试
          </el-button>
          <span class="sre-test-status" role="status">
            {{ testRunning ? `正在监听真实事件… 剩余 ${testRemaining} 秒` : (testMessage || '等待开始测试') }}
          </span>
        </div>
        <p v-if="!canStartTest" class="sre-hint">
          请先保存并启用该规则，等待设备进入「布防中」（静物规则须先建立参考基准）。
        </p>
      </div>
    </el-dialog>

    <!-- Independent Nested Dialog: Face Labeling -->
    <el-dialog
      v-model="faceDialogVisible"
      title="人脸标注"
      width="min(920px, 94vw)"
      append-to-body
      class="sre-sub-dialog"
    >
      <SmartRuleFaceHistoryPanel
        v-if="faceDialogVisible && activeRule && isFaceRule && !device?.dataOnly"
        :key="activeRule.id"
        :device-id="deviceId"
        :rule-id="activeRule.id"
        :saved="isActiveSaved"
        :last-trigger-at="Number(activeRuntime?.last_trigger_at || 0)"
        :remote-tunnel-ready="remoteTunnelReady"
        @open-remote-management="emit('open-remote-management')"
      />
    </el-dialog>
  </el-dialog>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ChevronLeft, FlaskConical, RefreshCw, UserCheck } from 'lucide-vue-next'
import {
  captureSmartRuleReference,
  getSmartRuleConfig,
  parseSmartRuleError,
  saveAndReadSmartConfig
} from '@/api/smartRules'
import {
  SMART_EVENT_CATEGORIES,
  SMART_EVENT_MAP,
  SMART_PRESET_EVENT_CATALOG,
  buildNewSmartRule,
  countActiveModels,
  defaultCountThreshold,
  estimateRulesBytes,
  eventLabel,
  formatLinkageStatus,
  formatRuntimeState,
  preferredBuiltinBinding,
  resolveRuleClassOptions,
  serializeCanonicalSmartRule,
  testInstructionForEvent,
  validateAndNormalizeSmartConfig
} from '@/utils/smartRuleProtocol.mjs'
import SmartRuleGeometryEditor from './SmartRuleGeometryEditor.vue'
import SmartRuleScheduleEditor from './SmartRuleScheduleEditor.vue'
import SmartRuleFaceHistoryPanel from './SmartRuleFaceHistoryPanel.vue'

const BUILTIN_LABELS = {
  'builtin-person-vehicle-6cls': '内置六类人车模型',
  'builtin-face-detection': '内置人脸检测模型',
  'builtin-helmet-detection': '内置安全帽检测模型',
  'builtin-mask-detection': '内置口罩检测模型',
  'builtin-ppe-suite': '内置 PPE 综合模型',
  'builtin-fire-smoke': '内置烟火综合模型',
  'builtin-behavior-suite': '内置行为异常模型',
  'builtin-kitchen-suite': '内置明厨亮灶模型',
  'builtin-facility-safety': '内置社区消防模型'
}

const props = defineProps({
  visible: { type: Boolean, default: false },
  device: { type: Object, default: null },
  configData: { type: Object, default: null },
  deviceModels: { type: Array, default: () => [] },
  filterEventType: { type: String, default: '' },
  remoteTunnelReady: { type: Boolean, default: false }
})

const emit = defineEmits(['update:visible', 'updated', 'open-remote-management'])

const rules = ref([])
const savedRules = ref([])
const baselineJson = ref('[]')
const revision = ref(0)
const capabilities = ref({})
const runtimeList = ref([])
const runtimeInstance = ref('')

const scopeFiltered = ref(Boolean(props.filterEventType))
const activeRuleId = ref('')
const activeTab = ref('detect')
const newEventType = ref('region_intrusion')

const saving = ref(false)
const reloading = ref(false)
const refBusy = ref(false)
const bannerError = ref('')
const revisionConflict = ref(false)
const pollNotice = ref('')

const testDialogVisible = ref(false)
const faceDialogVisible = ref(false)
const quotaPopoverOpen = ref(false)
const advPopoverOpen = ref(false)
const audioAdvPopoverOpen = ref(false)
const flowPopoverOpen = ref(false)
const anyOverlayOpen = computed(() => (
  quotaPopoverOpen.value
  || advPopoverOpen.value
  || audioAdvPopoverOpen.value
  || flowPopoverOpen.value
  || testDialogVisible.value
  || faceDialogVisible.value
))

function closeAllPopovers() {
  quotaPopoverOpen.value = false
  advPopoverOpen.value = false
  audioAdvPopoverOpen.value = false
  flowPopoverOpen.value = false
}

function handleEscapeKey(event) {
  if (event.key !== 'Escape' || !props.visible) return
  if (quotaPopoverOpen.value || advPopoverOpen.value || audioAdvPopoverOpen.value || flowPopoverOpen.value) {
    event.stopPropagation()
    closeAllPopovers()
  }
}

const testRunning = ref(false)
const testRemaining = ref(0)
const testHits = ref(0)
const testMessage = ref('')
let testTimer = null
let testSnapshot = null
let pollTimer = null
let pollInFlight = false

const deviceId = computed(() => String(props.device?.deviceId || ''))
const maxRules = computed(() => Number(capabilities.value?.max_rules || 24))
const maxEnabledRules = computed(() => Number(capabilities.value?.max_enabled_rules || 8))
const maxModels = computed(() => Number(capabilities.value?.max_concurrent_models || 2))

const headerTitle = computed(() => {
  if (props.filterEventType && scopeFiltered.value) return eventLabel(props.filterEventType)
  if (activeRule.value) return eventLabel(activeRule.value.event_type)
  return '全部已配规则'
})

const groupedOptions = computed(() => SMART_EVENT_CATEGORIES
  .filter(c => c.id !== 'all' && c.id !== 'smart_campus')
  .map(c => ({
    ...c,
    items: SMART_PRESET_EVENT_CATALOG.filter(item => item.category === c.id)
  })))

const visibleRules = computed(() => (scopeFiltered.value && props.filterEventType
  ? rules.value.filter(r => r.event_type === props.filterEventType)
  : rules.value))

const filteredRuleCount = computed(() => (props.filterEventType
  ? rules.value.filter(r => r.event_type === props.filterEventType).length
  : rules.value.length))

const activeRule = computed(() => rules.value.find(r => r.id === activeRuleId.value) || null)
const savedActiveRule = computed(() => savedRules.value.find(r => r.id === activeRuleId.value) || null)
const isActiveSaved = computed(() => Boolean(savedActiveRule.value))
const editableRuleId = computed({
  get: () => activeRule.value?.id ?? '',
  set(id) {
    const current = activeRule.value
    if (!current || isActiveSaved.value || rules.value.some(r => r !== current && r.id === id)) return
    current.id = id
    activeRuleId.value = id
  }
})
const activeMeta = computed(() => (activeRule.value ? SMART_EVENT_MAP.get(activeRule.value.event_type) : null))
const activeRuntime = computed(() => runtimeList.value.find(rt => rt.id === activeRuleId.value) || null)
const isFaceRule = computed(() => activeRule.value?.event_type === 'face_detection')
const isVideoFitLayout = computed(() => Boolean(activeRule.value) && activeTab.value === 'detect' && !activeMeta.value?.audio)
const linkageLockedAll = computed(() => Boolean(activeMeta.value?.audio || activeMeta.value?.draftOnly))
const isFlowDirectionShape = computed(() => activeRule.value?.event_type === 'passenger_flow' && activeRule.value?.parameters?.counting_mode === 'directional')
const durationMax = computed(() => (['motion_detection', 'video_occlusion'].includes(activeRule.value?.event_type) ? 60 : 3600))
const minDurationForRule = computed(() => {
  const t = activeRule.value?.event_type || ''
  return ['region_enter', 'region_leave', 'passenger_flow', 'line_crossing', 'region_intrusion'].includes(t) ? 0 : 1
})

const isDirty = computed(() => JSON.stringify(rules.value.map(serializeCanonicalSmartRule)) !== baselineJson.value)
const statusLineText = computed(() => {
  if (pollNotice.value) return pollNotice.value
  if (isDirty.value) return '有未保存修改'
  return '已同步'
})

const rulesBytes = computed(() => {
  try {
    return estimateRulesBytes(rules.value.map(serializeCanonicalSmartRule))
  } catch {
    return 0
  }
})
const enabledCount = computed(() => rules.value.filter(r => r.enabled).length)
const activeModelCount = computed(() => countActiveModels(rules.value))

const builtinOption = computed(() => (activeRule.value ? preferredBuiltinBinding(activeRule.value.event_type, capabilities.value) : null))
function builtinLabel(id) {
  return BUILTIN_LABELS[id] || id
}
const boundModelLabel = computed(() => {
  if (!activeMeta.value?.modelRequired) return '无需 AI 模型'
  const id = activeRule.value?.model_id
  if (!id) return '留空自动绑定内置模型'
  if (BUILTIN_LABELS[id]) return BUILTIN_LABELS[id]
  const found = (props.deviceModels || []).find(m => m && (m.modelId === id || m.id === id))
  return found?.modelName || found?.name || id
})

const customModelOptions = computed(() => (props.deviceModels || [])
  .filter(m => m && (m.modelId || m.id))
  .map(m => {
    const id = m.modelId || m.id
    const name = m.modelName || m.name || builtinLabel(id)
    return { modelId: id, modelName: name }
  }))

const classOptions = computed(() => (activeRule.value
  ? resolveRuleClassOptions(activeRule.value.event_type, activeRule.value.model_id, capabilities.value, props.deviceModels)
  : []))

const isFixedBuiltinClass = computed(() => (
  Boolean(activeRule.value?.model_id)
  && activeRule.value.model_id !== 'builtin-person-vehicle-6cls'
  && Boolean(BUILTIN_LABELS[activeRule.value.model_id])
))

const classLimit = computed(() => {
  const t = activeRule.value?.event_type || ''
  if (['over_occupancy', 'under_occupancy', 'post_absence', 'person_dwell', 'loitering', 'crowd_gathering', 'crowd_density', 'running', 'face_detection', 'no_helmet', 'no_mask'].includes(t)) {
    return 1
  }
  return 16
})

const classFieldLabel = computed(() => (classLimit.value === 1 ? '检测目标（单选）' : '检测目标'))

const classSummaryInput = computed(() => {
  const ids = activeRule.value?.parameters?.class_ids || []
  const names = activeRule.value?.parameters?.class_names || []
  return ids.map((id, idx) => `${id}:${names[idx] || ''}`).join(',')
})

const thresholdSpec = computed(() => {
  const t = activeRule.value?.event_type
  const range = SMART_EVENT_MAP.get(t)?.countThresholdRange
  if (!range) return null
  const labels = {
    over_occupancy: '最多允许人数 (1–31)',
    under_occupancy: '最少要求人数 (1–32)',
    crowd_gathering: '聚众最小人数 (2–32)',
    crowd_density: '密度阈值 (1–100%)',
    passenger_flow: '客流告警阈值（选填）'
  }
  return { min: range[0], max: range[1], label: labels[t] || '数量阈值', optional: t === 'passenger_flow' }
})

const edgeIndexes = computed(() => {
  const len = activeRule.value?.parameters?.geometry?.points?.length || 0
  return Array.from({ length: len }, (_, i) => i)
})

const showFlowGatesBar = computed(() => (
  activeRule.value?.event_type === 'passenger_flow'
  && activeRule.value?.parameters?.counting_mode === 'directional'
  && (activeRule.value?.parameters?.geometry?.points?.length || 0) >= 3
))

const flowNet = computed(() => {
  const rt = activeRuntime.value
  return Number.isFinite(rt?.enter_count) && Number.isFinite(rt?.leave_count)
    ? rt.enter_count - rt.leave_count
    : '—'
})

const flowTestMode = computed(() => (
  activeRule.value?.event_type === 'passenger_flow' && Boolean(activeRule.value?.parameters?.counting_mode)
))

const activeStatePillClass = computed(() => {
  const st = activeRuntime.value?.state
  if (!isActiveSaved.value) return 'is-gray'
  if (st === 'armed') return 'is-green'
  if (['waiting_reference', 'warming', 'low_texture', 'reference_invalid'].includes(st)) return 'is-amber'
  if (['error', 'capture_error', 'invalid_model_classes'].includes(st)) return 'is-red'
  return activeRule.value?.enabled ? 'is-blue' : 'is-gray'
})

const enableBlockReason = computed(() => {
  if (!activeRule.value) return '请先选择规则'
  try {
    validateAndNormalizeSmartConfig({
      revision: revision.value,
      rules: rules.value.map(r => (r.id === activeRule.value.id ? { ...r, enabled: true } : r))
    }, capabilities.value)
    return ''
  } catch (err) {
    return err.message
  }
})

const canCaptureRef = computed(() => (
  Boolean(activeMeta.value?.staticObject)
  && !props.device?.dataOnly
  && Boolean(capabilities.value?.object_reference_supported)
  && !isDirty.value
  && Boolean(savedActiveRule.value?.enabled)
  && !saving.value
  && !refBusy.value
  && !testRunning.value
))

const canStartTest = computed(() => (
  !isDirty.value
  && !saving.value
  && !refBusy.value
  && Boolean(savedActiveRule.value?.enabled)
  && activeRuntime.value?.state === 'armed'
))

function ruleStateText(rule) {
  if (!rule) return ''
  if (!savedRules.value.some(s => s.id === rule.id)) return '未保存'
  const rt = runtimeList.value.find(item => item.id === rule.id)
  return formatRuntimeState(rt?.state || (rule.enabled ? 'waiting_model' : 'disabled'))
}

function ruleDotClass(rule) {
  const rt = runtimeList.value.find(item => item.id === rule.id)
  if (!savedRules.value.some(s => s.id === rule.id)) return 'is-gray'
  if (rt?.state === 'armed') return 'is-green'
  if (['waiting_reference', 'warming', 'reference_invalid'].includes(rt?.state)) return 'is-amber'
  if (rule.enabled) return 'is-blue'
  return 'is-gray'
}

function audioReasonText(reason) {
  return ({
    sound_rise: '声强陡升',
    sound_drop: '声强陡降',
    sustained_low_level: '持续低电平',
    capture_failure: '音频采集失败'
  })[reason] || '暂无触发'
}

function formatEpoch(sec) {
  const n = Number(sec)
  return Number.isFinite(n) && n > 0 ? new Date(n * 1000).toLocaleString() : '-'
}

function hydrate(data) {
  const src = data || {}
  const incomingRules = Array.isArray(src.rules) ? src.rules.map(serializeCanonicalSmartRule) : []
  rules.value = JSON.parse(JSON.stringify(incomingRules))
  savedRules.value = JSON.parse(JSON.stringify(incomingRules))
  baselineJson.value = JSON.stringify(incomingRules)
  revision.value = Number(src.revision ?? 0)
  capabilities.value = src.capabilities && typeof src.capabilities === 'object' ? src.capabilities : {}
  runtimeList.value = Array.isArray(src.runtime) ? src.runtime : []
  runtimeInstance.value = String(src.runtime_instance || '')
  bannerError.value = ''
  revisionConflict.value = false
  pollNotice.value = ''

  if (props.filterEventType) {
    newEventType.value = props.filterEventType
    scopeFiltered.value = true
    const matched = rules.value.find(r => r.event_type === props.filterEventType)
    activeRuleId.value = matched?.id || ''
  } else {
    scopeFiltered.value = false
    if (!rules.value.some(r => r.id === activeRuleId.value)) {
      activeRuleId.value = rules.value[0]?.id || ''
    }
  }
}

function toggleScope(filtered) {
  scopeFiltered.value = filtered
  if (!visibleRules.value.some(r => r.id === activeRuleId.value)) {
    activeRuleId.value = visibleRules.value[0]?.id || ''
  }
}

function stopPolling() {
  if (pollTimer !== null) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

function startPolling() {
  stopPolling()
  if (!props.visible || !deviceId.value || !props.device?.online) return
  pollTimer = setInterval(() => {
    if (
      !props.visible
      || saving.value
      || reloading.value
      || testRunning.value
      || pollInFlight
      || document.visibilityState !== 'visible'
    ) {
      return
    }
    void refreshRuntimeQuietly()
  }, 5000)
}

async function refreshRuntimeQuietly() {
  pollInFlight = true
  const expectedRevision = revision.value
  const targetId = deviceId.value
  try {
    const res = await getSmartRuleConfig(deviceId.value)
    if (!props.visible || targetId !== deviceId.value || revision.value !== expectedRevision) return
    const data = res?.data
    if (!data) return
    if (data.revision === expectedRevision) {
      runtimeList.value = Array.isArray(data.runtime) ? data.runtime : []
      runtimeInstance.value = String(data.runtime_instance || '')
      pollNotice.value = ''
    } else {
      revisionConflict.value = true
      pollNotice.value = '设备配置已变化，请重新读取，草稿已保留'
    }
  } catch {
    if (props.visible) pollNotice.value = '状态轮询暂中断'
  } finally {
    pollInFlight = false
  }
}

watch(() => props.visible, open => {
  stopLiveTest('')
  faceDialogVisible.value = false
  testDialogVisible.value = false
  closeAllPopovers()
  if (open) {
    window.addEventListener('keydown', handleEscapeKey, true)
    activeTab.value = 'detect'
    hydrate(props.configData)
    startPolling()
  } else {
    window.removeEventListener('keydown', handleEscapeKey, true)
    stopPolling()
  }
}, { immediate: true })

watch(activeTab, () => closeAllPopovers())

watch(() => props.filterEventType, val => {
  if (val) {
    newEventType.value = val
    scopeFiltered.value = true
  }
})

watch(activeRuleId, () => {
  if (testRunning.value) stopLiveTest('规则已切换，测试已停止')
  testHits.value = 0
  testMessage.value = ''
})

function addRule() {
  if (rules.value.length >= maxRules.value) return
  const targetType = (props.filterEventType && scopeFiltered.value) ? props.filterEventType : newEventType.value
  const draft = buildNewSmartRule(targetType, capabilities.value)
  rules.value.push(draft)
  activeRuleId.value = draft.id
  activeTab.value = 'detect'
}

async function removeRule(id) {
  try {
    await ElMessageBox.confirm('确认移除该规则？点击「保存配置」后才会同步到设备。', '移除规则', { type: 'warning' })
  } catch {
    return
  }
  rules.value = rules.value.filter(r => r.id !== id)
  if (activeRuleId.value === id) {
    activeRuleId.value = visibleRules.value[0]?.id || rules.value[0]?.id || ''
  }
}

function onModelChanged() {
  if (!activeRule.value) return
  const opts = classOptions.value
  if (opts.length && opts.length === 1) {
    activeRule.value.parameters.class_ids = [opts[0].id]
    activeRule.value.parameters.class_names = [opts[0].name]
  } else {
    activeRule.value.parameters.class_ids = []
    activeRule.value.parameters.class_names = []
  }
}

function onClassIdsChanged(ids) {
  if (!activeRule.value) return
  const optMap = new Map(classOptions.value.map(o => [o.id, o.name]))
  activeRule.value.parameters.class_names = (ids || []).map(id => optMap.get(id) || String(id))
}

function applyManualClasses(raw) {
  if (!activeRule.value) return
  const text = String(raw || '').trim()
  if (!text) {
    activeRule.value.parameters.class_ids = []
    activeRule.value.parameters.class_names = []
    return
  }
  const ids = []
  const names = []
  for (const part of text.split(',')) {
    const [rawId, ...rest] = part.trim().split(':')
    const id = Number(rawId)
    const name = rest.join(':').trim()
    if (Number.isInteger(id) && id >= 0 && id <= 4095 && name) {
      ids.push(id)
      names.push(name)
    }
  }
  activeRule.value.parameters.class_ids = ids
  activeRule.value.parameters.class_names = names
}

function onCountThresholdChange(val) {
  if (!activeRule.value) return
  if (val === null || val === undefined || val === '') {
    delete activeRule.value.parameters.count_threshold
  } else {
    activeRule.value.parameters.count_threshold = Number(val)
  }
}

function onFlowModeChanged(val) {
  if (!activeRule.value) return
  const p = activeRule.value.parameters
  if (!val) {
    delete p.counting_mode
    delete p.flow_shape
    delete p.entry_edge
    delete p.exit_edge
    p.geometry = { points: [{ x: 0.2, y: 0.5 }, { x: 0.8, y: 0.5 }] }
    return
  }
  p.counting_mode = val
  if (val === 'region') {
    p.flow_shape = 'polygon'
    delete p.entry_edge
    delete p.exit_edge
    p.geometry = { points: [{ x: 0.2, y: 0.2 }, { x: 0.8, y: 0.2 }, { x: 0.8, y: 0.8 }, { x: 0.2, y: 0.8 }] }
  } else {
    p.flow_shape = 'line'
    p.geometry = { points: [{ x: 0.2, y: 0.5 }, { x: 0.8, y: 0.5 }] }
  }
}

function onFlowShapeChanged(val) {
  if (!activeRule.value) return
  const p = activeRule.value.parameters
  p.flow_shape = val
  if (val === 'line') {
    delete p.entry_edge
    delete p.exit_edge
    p.geometry = { points: [{ x: 0.2, y: 0.5 }, { x: 0.8, y: 0.5 }] }
  } else {
    p.geometry = { points: [{ x: 0.2, y: 0.2 }, { x: 0.8, y: 0.2 }, { x: 0.8, y: 0.8 }, { x: 0.2, y: 0.8 }] }
    p.entry_edge = 0
    p.exit_edge = 2
  }
}

function swapFlowEdges() {
  if (!activeRule.value) return
  const p = activeRule.value.parameters
  const prevEntry = Number(p.entry_edge ?? 0)
  const prevExit = Number(p.exit_edge ?? 1)
  p.entry_edge = prevExit
  p.exit_edge = prevEntry
}

async function cancelChanges() {
  if (!isDirty.value || saving.value || refBusy.value || testRunning.value) return
  try {
    await ElMessageBox.confirm('确认放弃当前未保存的草稿修改？', '取消修改', { type: 'warning' })
  } catch {
    return
  }
  rules.value = JSON.parse(baselineJson.value)
  if (!rules.value.some(r => r.id === activeRuleId.value)) {
    activeRuleId.value = visibleRules.value[0]?.id || rules.value[0]?.id || ''
  }
  bannerError.value = ''
  revisionConflict.value = false
}

async function handleReload() {
  if (isDirty.value) {
    try {
      await ElMessageBox.confirm('当前有未保存草稿，重新读取将放弃这些修改，是否继续？', '确认放弃修改', { type: 'warning' })
    } catch {
      return
    }
  }
  reloading.value = true
  try {
    const id = deviceId.value
    const res = await getSmartRuleConfig(id)
    if (props.visible && deviceId.value === id && res?.data) {
      hydrate(res.data)
      emit('updated', res.data)
      ElMessage.success('已重新读取设备最新 Smart 配置')
    }
  } catch (err) {
    bannerError.value = parseSmartRuleError(err, '重新读取设备配置失败').message
  } finally {
    reloading.value = false
  }
}

async function saveConfig() {
  if (saving.value || revisionConflict.value || !isDirty.value) return
  let validated
  try {
    validated = validateAndNormalizeSmartConfig({ revision: revision.value, rules: rules.value }, capabilities.value)
  } catch (err) {
    ElMessage.warning(err.message)
    return
  }

  saving.value = true
  bannerError.value = ''
  revisionConflict.value = false
  try {
    const id = deviceId.value
    const confirmed = await saveAndReadSmartConfig(id, validated, props.device?.dataOnly)
    if (props.visible && deviceId.value === id && confirmed) {
      hydrate(confirmed)
      emit('updated', confirmed)
      ElMessage.success('配置已原子保存至设备，请核对实时布防状态')
    }
  } catch (err) {
    const info = parseSmartRuleError(err, '保存 Smart 配置失败')
    bannerError.value = info.message
    revisionConflict.value = info.isRevisionConflict
  } finally {
    saving.value = false
  }
}

async function handleCaptureReference() {
  if (!canCaptureRef.value || !activeRule.value) return
  refBusy.value = true
  bannerError.value = ''
  try {
    const res = await captureSmartRuleReference(deviceId.value, {
      rule_id: activeRule.value.id,
      revision: revision.value
    })
    if (res?.data) {
      runtimeList.value = Array.isArray(res.data.runtime) ? res.data.runtime : runtimeList.value
      emit('updated', res.data)
    }
    ElMessage.success('已请求建立基准，请保持选定区域稳定 5 秒')
  } catch (err) {
    bannerError.value = parseSmartRuleError(err, '采集参考图失败').message
  } finally {
    refBusy.value = false
  }
}

function flowMetricValue(rt) {
  return Number.isFinite(rt?.enter_count) && Number.isFinite(rt?.leave_count)
    ? rt.enter_count + rt.leave_count
    : 0
}

function stopLiveTest(msg) {
  clearInterval(testTimer)
  testTimer = null
  testRunning.value = false
  testSnapshot = null
  if (msg) testMessage.value = msg
}

function startLiveTest() {
  if (!canStartTest.value || !activeRule.value) return
  const isFlow = flowTestMode.value
  testSnapshot = {
    ruleId: activeRule.value.id,
    revision: revision.value,
    instance: runtimeInstance.value,
    flow: isFlow,
    startCount: isFlow ? flowMetricValue(activeRuntime.value) : Number(activeRuntime.value?.trigger_count || 0),
    expiresAt: Date.now() + 120000
  }
  testHits.value = 0
  testRemaining.value = 120
  testRunning.value = true
  testMessage.value = ''

  testTimer = setInterval(async () => {
    if (!testSnapshot) return
    const left = Math.max(0, Math.ceil((testSnapshot.expiresAt - Date.now()) / 1000))
    testRemaining.value = left
    try {
      const res = await getSmartRuleConfig(deviceId.value)
      if (!testSnapshot) return
      const data = res?.data
      if (!data || data.revision !== testSnapshot.revision || String(data.runtime_instance || '') !== testSnapshot.instance) {
        stopLiveTest('设备配置或运行实例已变化，测试提前结束')
        return
      }
      runtimeList.value = Array.isArray(data.runtime) ? data.runtime : []
      const rt = runtimeList.value.find(item => item.id === testSnapshot.ruleId)
      const count = testSnapshot.flow ? flowMetricValue(rt) : Number(rt?.trigger_count ?? 0)
      testHits.value = Math.max(0, count - testSnapshot.startCount)
      if (left <= 0) {
        stopLiveTest(testHits.value > 0 ? '测试结束：已观察到真实触发变化' : '测试结束：未观察到触发')
      }
    } catch {
      stopLiveTest('状态轮询中断，已停止测试')
    }
  }, 2000)
}

async function confirmDiscardAndClose() {
  if (saving.value || refBusy.value) return false
  if (isDirty.value) {
    try {
      await ElMessageBox.confirm('当前有未保存修改，关闭将放弃这些草稿。', '确认关闭', { type: 'warning' })
    } catch {
      return false
    }
  }
  stopLiveTest('')
  stopPolling()
  return true
}

async function requestClose() {
  if (await confirmDiscardAndClose()) {
    emit('update:visible', false)
  }
}

async function handleBeforeClose(done) {
  if (await confirmDiscardAndClose()) {
    done()
  }
}

function closeDialog() {
  stopLiveTest('')
  stopPolling()
  emit('update:visible', false)
}

onBeforeUnmount(() => {
  window.removeEventListener('keydown', handleEscapeKey, true)
  stopLiveTest('')
  stopPolling()
})

watch(() => activeRule.value?.event_type, () => {
  if (
    activeRule.value
    && Boolean(SMART_EVENT_MAP.get(activeRule.value.event_type)?.countThresholdRange)
    && activeRule.value.parameters.count_threshold === undefined
    && activeRule.value.event_type !== 'passenger_flow'
  ) {
    activeRule.value.parameters.count_threshold = defaultCountThreshold(activeRule.value.event_type)
  }
})
</script>

<style scoped>
:global(.el-dialog.sre-dialog) {
  border-radius: 14px;
  overflow: hidden;
  padding: 0;
  box-shadow: 0 24px 64px rgba(15, 23, 42, 0.22);
}

:global(.el-dialog.sre-dialog .el-dialog__header) {
  display: none;
}

:global(.el-dialog.sre-dialog .el-dialog__body) {
  padding: 0;
  margin: 0;
}

.sre-shell {
  display: flex;
  flex-direction: column;
  height: min(760px, 88vh);
  background: #f5f7fa;
  color: #172b4d;
  overflow: hidden;
}

.sre-shell.is-video-fit {
  height: auto;
  max-height: min(860px, 94vh);
}

/* Row 1: Top Command Bar */
.sre-topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 50px;
  padding: 7px 18px;
  background: #ffffff;
  border-bottom: 1px solid #e5ebf5;
  flex-shrink: 0;
}

.sre-topbar-left,
.sre-topbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.sre-topbar-left {
  flex: 1;
  overflow: hidden;
}

.sre-topbar-right {
  flex-shrink: 0;
}

.sre-back-btn {
  width: 30px;
  height: 30px;
  border-radius: 8px;
  border: 1px solid #e2e8f0;
  background: #ffffff;
  color: #475569;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  flex-shrink: 0;
  transition: border-color 0.14s ease, color 0.14s ease, background-color 0.14s ease;
}

.sre-back-btn:hover:not(:disabled) {
  border-color: #cbd5e1;
  background: #f8fafc;
  color: #0f172a;
}

.sre-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: #172b4d;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sre-state-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  flex-shrink: 0;
}

.sre-pill-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: currentColor;
  flex-shrink: 0;
}

.sre-pill-dot.is-green { background: #16a34a; }
.sre-pill-dot.is-blue { background: #2468f2; }
.sre-pill-dot.is-amber { background: #d97706; }
.sre-pill-dot.is-gray { background: #94a3b8; }

.sre-vdiv {
  width: 1px;
  height: 16px;
  background: #e2e8f0;
  flex-shrink: 0;
}

.sre-statusline {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #64748b;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  font-variant-numeric: tabular-nums;
}

.sre-statusline .is-dirty {
  color: #2468f2;
  font-weight: 500;
}

.sre-statusline .is-warn {
  color: #b45309;
  font-weight: 500;
}

.sre-sep {
  color: #cbd5e1;
}

.sre-cmd-ghost,
.sre-cmd-primary {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 32px;
  padding: 0 12px;
  border-radius: 8px;
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  transition: border-color 0.14s ease, background-color 0.14s ease, color 0.14s ease;
}

.sre-cmd-ghost {
  border: 1px solid #e2e8f0;
  background: #ffffff;
  color: #334155;
}

.sre-cmd-ghost:hover:not(:disabled) {
  background: #f8fafc;
  border-color: #cbd5e1;
  color: #0f172a;
}

.sre-cmd-ghost.is-link {
  border-color: transparent;
  background: transparent;
  color: #2468f2;
  padding: 0 8px;
}

.sre-cmd-ghost.is-link:hover:not(:disabled) {
  background: #eff5ff;
  color: #1d4ed8;
}

.sre-cmd-primary {
  border: 1px solid #2468f2;
  background: #2468f2;
  color: #ffffff;
}

.sre-cmd-primary:hover:not(:disabled) {
  background: #1d4ed8;
  border-color: #1d4ed8;
}

.sre-cmd-ghost:disabled,
.sre-cmd-primary:disabled {
  opacity: 0.48;
  cursor: not-allowed;
}

.sre-spin {
  animation: sre-rotate 0.85s linear infinite;
}

@keyframes sre-rotate {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}

/* Error Banner */
.sre-banner-wrap {
  padding: 10px 18px 0;
  flex-shrink: 0;
}

.sre-banner-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}

/* Row 2: Horizontal Rule Switcher + 2-Tab Switch */
.sre-rulebar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 42px;
  padding: 5px 18px;
  background: #fafcff;
  border-bottom: 1px solid #e5ebf5;
  flex-shrink: 0;
}

.sre-rulebar-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  flex: 1;
  overflow: hidden;
}

.sre-rulebar-pinned {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.sre-scope-mini {
  display: inline-flex;
  gap: 4px;
  flex-shrink: 0;
}

.sre-scope-chip {
  height: 26px;
  padding: 0 9px;
  border-radius: 6px;
  border: 1px solid #e2e8f0;
  background: #ffffff;
  color: #64748b;
  font-size: 12px;
  cursor: pointer;
  white-space: nowrap;
}

.sre-scope-chip.is-active {
  background: #eef4ff;
  border-color: #bfd6ff;
  color: #2468f2;
  font-weight: 500;
}

.sre-type-select {
  width: 148px;
  flex-shrink: 0;
}

.sre-rule-pills {
  display: flex;
  align-items: center;
  gap: 6px;
  flex: 1;
  min-width: 0;
  overflow-x: auto;
  scrollbar-width: thin;
  padding-bottom: 1px;
}

.sre-rule-pill {
  display: inline-flex;
  align-items: center;
  height: 28px;
  border-radius: 7px;
  border: 1px solid #e2e8f0;
  background: #ffffff;
  color: #475569;
  flex-shrink: 0;
  transition: border-color 0.14s ease, background-color 0.14s ease;
}

.sre-rule-pill.is-active {
  border-color: #93c5fd;
  background: #eef4ff;
  color: #2468f2;
}

.sre-rule-select {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 100%;
  padding: 0 6px 0 10px;
  border: 0;
  background: transparent;
  color: inherit;
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  max-width: 210px;
}

.sre-pill-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sre-rule-select small {
  font-size: 11px;
  opacity: 0.78;
  white-space: nowrap;
}

.sre-rule-del {
  width: 20px;
  height: 100%;
  border: 0;
  background: transparent;
  color: #94a3b8;
  font-size: 15px;
  cursor: pointer;
  padding: 0 6px 0 2px;
}

.sre-rule-del:hover:not(:disabled) {
  color: #dc2626;
}

.sre-add-pill {
  height: 28px;
  padding: 0 11px;
  border-radius: 7px;
  border: 1px dashed #cbd5e1;
  background: #ffffff;
  color: #475569;
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  flex-shrink: 0;
}

.sre-add-pill:hover:not(:disabled) {
  border-color: #2468f2;
  color: #2468f2;
}

.sre-add-pill:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.sre-quota-link {
  border: 0;
  background: transparent;
  color: #2468f2;
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  flex-shrink: 0;
  font-variant-numeric: tabular-nums;
}

.sre-quota-pop p {
  margin: 0 0 8px;
  font-size: 12.5px;
  line-height: 1.6;
  color: #475569;
}

.sre-quota-pop .sre-quota-size {
  margin-bottom: 0;
  color: #334155;
}

.sre-quota-size.is-error {
  color: #dc2626;
}

.sre-seg-group {
  display: inline-flex;
  padding: 3px;
  border-radius: 8px;
  background: #e9eef5;
  gap: 2px;
  flex-shrink: 0;
}

.sre-seg-btn {
  height: 26px;
  padding: 0 12px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: #475569;
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  transition: all 0.14s ease;
}

.sre-seg-btn.is-active {
  background: #ffffff;
  color: #2468f2;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.08);
  font-weight: 600;
}

/* Main Body */
.sre-body {
  flex: 1;
  min-height: 0;
  padding: 10px 14px;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.sre-empty-wrap {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 12px;
  border: 1px solid #e5ebf5;
  background: #ffffff;
}

/* Video-first 70/30 layout */
.sre-video-layout {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr) 356px;
  gap: 14px;
  align-items: stretch;
}

.sre-stage-col {
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.sre-metric-pill {
  display: inline-flex;
  align-items: center;
  height: 24px;
  padding: 0 9px;
  border-radius: 999px;
  background: #eef4ff;
  border: 1px solid #d6e4ff;
  color: #2468f2;
  font-size: 12px;
  font-weight: 500;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.sre-metric-pill.is-clickable {
  cursor: pointer;
}

.sre-flow-gates {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px 16px;
}

.sre-flow-gates label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #475569;
}

.sre-bytes-meter {
  font-size: 11.5px;
  color: #64748b;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.sre-bytes-meter.is-error {
  color: #dc2626;
  font-weight: 600;
}

/* Right Parameter Inspector */
.sre-inspector-col {
  position: relative;
  min-width: 0;
  min-height: 0;
}

.sre-inspector-col > .sre-inspector {
  position: absolute;
  inset: 0;
}

.sre-inspector {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
  padding: 14px 16px;
  border-radius: 12px;
  border: 1px solid #e5ebf5;
  background: #ffffff;
  overflow-y: auto;
}

.sre-switch-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding-bottom: 10px;
  border-bottom: 1px solid #eef2f7;
}

.sre-switch-row strong {
  display: block;
  font-size: 14px;
  font-weight: 600;
  color: #172b4d;
}

.sre-switch-row small {
  display: block;
  font-size: 11.5px;
  color: #64748b;
}

.sre-face-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  width: 100%;
  height: 38px;
  font-size: 13.5px;
  font-weight: 600;
  border-radius: 8px;
  border: 1px solid #2468f2;
  background: #2468f2;
  color: #ffffff;
  cursor: pointer;
  transition: background-color 0.14s ease, border-color 0.14s ease;
}

.sre-face-btn:hover:not(:disabled) {
  background: #1d4ed8;
  border-color: #1d4ed8;
}

.sre-face-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.sre-form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px 12px;
  align-items: end;
}

.sre-field {
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 0;
}

.sre-field.is-span-2 {
  grid-column: 1 / -1;
}

.sre-field > label {
  font-size: 12px;
  font-weight: 500;
  color: #475569;
  line-height: 16px;
}

.sre-slider-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.sre-slider-val {
  min-width: 28px;
  font-size: 12.5px;
  color: #334155;
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.sre-compact-alert {
  border-radius: 8px;
}

.sre-inline-warn {
  margin: 0;
  font-size: 12px;
  color: #b45309;
  line-height: 1.5;
}

.sre-inspector-foot {
  margin-top: auto;
  padding-top: 10px;
  border-top: 1px solid #eef2f7;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.sre-model-label {
  font-size: 12px;
  color: #64748b;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sre-adv-link {
  border: 0;
  background: transparent;
  padding: 0;
  color: #2468f2;
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  flex-shrink: 0;
}

.sre-adv-pop {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.sre-hint {
  margin: 0;
  font-size: 12px;
  line-height: 1.6;
  color: #64748b;
}

/* Audio & Schedule/Linkage Layouts */
.sre-audio-layout,
.sre-sched-link-layout {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  display: grid;
  grid-template-columns: minmax(0, 1fr) 340px;
  gap: 14px;
  align-items: start;
}

.sre-audio-layout {
  grid-template-columns: minmax(0, 1.15fr) minmax(0, 1fr);
}

.sre-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px 18px;
  border-radius: 12px;
  border: 1px solid #e5ebf5;
  background: #ffffff;
}

.sre-subhead {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: #172b4d;
}

.sre-audio-checks {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 18px;
}

.sre-audio-kpis,
.sre-test-kpis {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.sre-test-kpis {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.sre-kpi {
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px solid #e5ebf5;
  background: #f8fafd;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.sre-kpi span {
  font-size: 11.5px;
  color: #64748b;
}

.sre-kpi strong {
  font-size: 15px;
  color: #172b4d;
  font-variant-numeric: tabular-nums;
}

.sre-linkage-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.sre-link-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 11px 12px;
  border-radius: 9px;
  border: 1px solid #e5ebf5;
  background: #fafcff;
}

.sre-link-item.is-locked {
  opacity: 0.68;
  background: #f8fafc;
}

.sre-link-item strong {
  display: block;
  font-size: 13px;
  color: #172b4d;
}

.sre-link-item small {
  display: block;
  font-size: 11.5px;
  color: #64748b;
  margin-top: 2px;
}

/* Test Dialog */
.sre-test-box {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.sre-test-guide {
  margin: 0;
  font-size: 13px;
  color: #334155;
  line-height: 1.6;
}

.sre-test-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.sre-test-status {
  font-size: 12.5px;
  color: #2468f2;
  font-weight: 500;
}

@media (max-width: 1400px) {
  .sre-video-layout {
    grid-template-columns: minmax(0, 1fr) 340px;
  }
}

@media (max-width: 1220px) {
  .sre-video-layout {
    grid-template-columns: minmax(0, 1fr) 320px;
  }
}

@media (max-width: 960px) {
  .sre-shell {
    height: auto;
    max-height: 92vh;
  }
  .sre-body {
    overflow-y: auto;
  }
  .sre-video-layout,
  .sre-audio-layout,
  .sre-sched-link-layout {
    grid-template-columns: 1fr;
  }
  .sre-inspector-col > .sre-inspector {
    position: static;
  }
  .sre-topbar {
    flex-wrap: wrap;
  }
  .sre-rulebar {
    flex-wrap: wrap;
  }
  .sre-test-kpis {
    grid-template-columns: 1fr;
  }
}
</style>
