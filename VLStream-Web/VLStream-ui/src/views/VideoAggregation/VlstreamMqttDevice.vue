<!--
  SPDX-FileCopyrightText: 2026 OortCloud (https://vls.oortcloudsmart.com/en/)
  SPDX-License-Identifier: MIT
  Created by: ChaoQun Lei
  Updated by: ChaoQun Lei
-->

<template>
  <DeviceClassificationLayout
    protocol-type="VLSTREAM"
    :selected-device-keys="classificationDeviceKeys"
    @filter-change="handleClassificationFilter"
    @assigned="loadDevices"
  >
    <template #category-action="{ type, category }">
      <LlmReviewScopeButton :key="type + category.id" :type="type" :target-id="category.id" :label="category.categoryName" />
    </template>
    <div class="protocol-page">
      <section class="device-panel">
        <header class="device-header">
          <div class="device-heading">
            <h2 class="title">{{ $tp('VLStream 设备') }}</h2>
            <span class="media-chip" :class="'is-' + mediaTagType" :title="mediaError"><i class="media-dot" aria-hidden="true"></i>WVP ZLM {{ $tp(mediaLabel) }}</span>
          </div>
          <div class="filters">
            <el-input v-model="query.keyword" clearable :prefix-icon="Search" :placeholder="$tp('设备名称 / ID / 序列号')" @keyup.enter="search" />
            <el-button type="primary" @click="search">{{ $tp('搜索') }}</el-button>
            <el-button @click="reset">{{ $tp('重置') }}</el-button>
          </div>
        </header>

        <div class="device-stats" role="group" :aria-label="$tp('在线状态')">
          <button v-for="option in onlineOptions" :key="option.key" type="button" class="stat-tile"
            :class="['stat-' + option.key, { active: query.online === option.value }]" :aria-pressed="query.online === option.value"
            @click="filterOnline(option.value)">
            <span class="stat-label"><i class="stat-dot" aria-hidden="true"></i>{{ $tp(option.label) }}</span>
            <strong class="stat-value">{{ deviceStats[option.key] ?? '–' }}</strong>
          </button>
        </div>

        <el-alert v-if="serviceError" :title="serviceError" type="error" :closable="false" show-icon class="service-alert" />

        <div class="device-table-wrap">
          <el-table v-loading="loading" :data="devices" height="100%" scrollbar-always-on class="device-table" @selection-change="handleSelectionChange">
            <el-table-column type="selection" width="44" fixed="left" />
            <el-table-column :label="$tp('设备')" min-width="260">
              <template #default="{ row }">
                <div class="device-cell">
                  <div class="device-name-row">
                    <span class="device-name" :title="row.deviceName">{{ row.deviceName || row.deviceId }}</span>
                    <span class="online-status" :class="row.online ? 'is-online' : 'is-offline'">
                      <span class="status-dot" aria-hidden="true" />{{ row.online ? $tp('在线') : $tp('离线') }}
                    </span>
                  </div>
                  <span class="device-id">{{ row.deviceId }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column :label="$tp('设备型号')" min-width="170">
              <template #default="{ row }">
                <div class="stack-cell">
                  <span>{{ row.deviceModel || '–' }}</span>
                  <span v-if="hasDeviceSerial && row.deviceSerial" class="sub-text">{{ $tp('序列号') }} {{ row.deviceSerial }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="IP / RootFS" min-width="150">
              <template #default="{ row }">
                <div class="stack-cell">
                  <span class="mono">{{ row.ipAddr || '–' }}</span>
                  <span v-if="row.firmwareVersion" class="sub-text">RootFS {{ row.firmwareVersion }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column :label="$tp('设备能力')" min-width="180">
              <template #default="{ row }"><span class="clamp-text" :title="capabilityText(row.capabilitiesJson)">{{ capabilityText(row.capabilitiesJson) }}</span></template>
            </el-table-column>
            <el-table-column :label="$tp('最后心跳')" min-width="220">
              <template #default="{ row }">
                <div class="stack-cell nowrap-cell">
                  <span>{{ formatDeviceTime(row.lastHeartbeatTime) }}</span>
                  <span class="sub-text">{{ $tp('最近上线') }} {{ formatDeviceTime(row.lastOnlineTime) }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column :label="$tp('操作')" width="290" fixed="right">
              <template #default="{ row }">
                <div class="device-actions">
                  <el-button link type="primary" @click="openDetail(row)">{{ $tp('详情') }}</el-button>
                  <el-tag v-if="row.dataOnly" type="info" size="small">{{ $tp('纯统计模式') }}</el-tag>
                  <el-button v-else link type="primary" :disabled="row.online !== true" @click="openPreview(row)">{{ $tp('播放') }}</el-button>
                  <LlmReviewScopeButton v-if="!row.dataOnly" type="DEVICE" :row-id="row.id" :target-id="row.deviceId" :label="row.deviceName || row.deviceId" />
                  <PlatformRecordingActions v-if="!row.dataOnly" protocol="VLSTREAM" :row-id="row.id" :online="row.online === true" />
                </div>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <div class="pagination">
          <el-pagination v-model:current-page="query.pageNum" v-model:page-size="query.pageSize" background
            layout="total, sizes, prev, pager, next" :total="total" @change="loadDevices" />
        </div>
      </section>

      <el-dialog v-model="previewVisible" class="locale-dialog locale-dialog--wide" :title="previewDialogTitle"
        destroy-on-close @closed="releasePreview">
        <div class="stream-bar">
          <span>{{ $tp('视频流') }}</span>
          <el-select v-model="selectedStreamId" :placeholder="$tp('请选择视频流')" @change="startPreview">
            <el-option v-for="stream in streams" :key="stream.id" :value="stream.id"
              :label="`${stream.channelId || stream.streamName || stream.id} (${stream.streamType || stream.protocol || '-'})`" />
          </el-select>
        </div>
        <div v-loading="previewLoading" class="player">
          <rtc-player v-if="webrtcUrl" :video-url="webrtcUrl" :hasaudio="true" />
          <camera-rtc-player v-else-if="cameraRtcConfig" :device-id="cameraRtcConfig.cameraId"
            :socket-url="cameraRtcConfig.socketUrl" />
          <el-empty v-else :description="$tp('请选择可用视频流')" />
        </div>
        <PlatformRecordingActions v-if="currentDevice" protocol="VLSTREAM" :row-id="currentDevice.id" :online="currentDevice.online === true" />
      </el-dialog>

      <el-dialog v-model="detailVisible" class="locale-dialog locale-dialog--wide vls-clean-detail-dialog" align-center destroy-on-close>
        <template #header="{ titleId, titleClass }">
          <div class="vls-clean-dialog-header">
            <span :id="titleId" :class="titleClass">{{ $tp('设备详情') }}</span>
            <button
              v-if="detailDevice"
              type="button"
              class="vls-advanced-trigger-btn"
              @click="openAdvancedDrawer('status')"
            >
              <el-icon><Operation /></el-icon>
              <span>{{ $tp('高级功能') }}</span>
            </button>
          </div>
        </template>
        <div v-loading="detailLoading" class="vls-clean-detail-body">
          <el-tabs v-if="detailSubDevices.length > 0" v-model="detailActiveTab" class="detail-device-tabs">
            <el-tab-pane :label="$tp('主设备')" name="main" />
            <el-tab-pane :label="`${$tp('子设备')} (${detailSubDevices.length})`" name="sub" />
          </el-tabs>

          <div v-show="detailSubDevices.length === 0 || detailActiveTab === 'main'">
            <CameraObservations v-if="mainRuntimeProfile?.observations && mainRuntimeProfile.deviceId === currentDevice?.deviceId
              && detailActiveTab === 'main' && !advancedDrawerVisible && detailVisible"
              :profile="mainRuntimeProfile" style="margin-bottom: 16px" />
            <el-descriptions v-if="detailDevice" :column="2" border class="device-detail-descriptions">
              <el-descriptions-item
                v-for="field in activeDetailView.baseFields"
                :key="`base:${field.key}`"
                :label="$tp(field.label)"
                :span="baseFieldSpan(field.key)"
              >
                <div v-if="field.key === 'firmwareVersion'" class="firmware-version-actions">
                  <span>{{ detailDevice.firmwareVersion || '-' }}</span>
                  <el-button v-if="firmwareDetail?.availableUpgrades?.length > 0" type="primary" link @click="firmwareVisible = true">{{ $tp('固件升级') }}</el-button>
                </div>
                <span v-else-if="field.key === 'online'" class="vls-inline-online" :class="detailDevice.online ? 'is-online' : 'is-offline'">
                  <span class="vls-inline-online-dot" aria-hidden="true" />
                  {{ baseFieldText(field.key) }}
                </span>
                <template v-else>{{ baseFieldText(field.key) }}</template>
              </el-descriptions-item>
              <el-descriptions-item
                v-for="item in activeDetailView.properties"
                :key="`prop:${item.identifier}`"
                :label="item.label"
                :span="item.isLong || (item.isStructured && item.text.length > 24) ? 2 : 1"
              >
                <el-tooltip
                  v-if="item.isLong"
                  placement="top-start"
                  :show-after="200"
                  :popper-style="{ maxWidth: '520px' }"
                >
                  <template #content>
                    <div class="detail-prop-tooltip-content">{{ item.text }}</div>
                  </template>
                  <span class="detail-prop-value is-long" :class="{ 'is-structured': item.isStructured }">{{ item.text }}</span>
                </el-tooltip>
                <span
                  v-else
                  class="detail-prop-value"
                  :class="{ 'is-missing': item.missing, 'is-structured': item.isStructured }"
                  :title="item.text"
                >{{ item.text }}</span>
              </el-descriptions-item>
              <el-descriptions-item v-if="!currentDevice?.dataOnly" :label="$tp('设备管理后台')" :span="2">
                <div class="remote-management-entry">
                  <div class="remote-management-toolbar">
                    <el-button
                      v-if="!activeDetailView.baseFields.some(field => field.key === 'firmwareVersion') && firmwareDetail?.availableUpgrades?.length"
                      type="primary" link @click="firmwareVisible = true"
                    >{{ $tp('固件升级') }}</el-button>
                    <span v-if="remoteManagementVisible" class="remote-management-status"
                      :class="{ 'is-ready': remoteManagementReady, 'is-warning': remoteManagementStatus?.featureEnabled && remoteManagementStatus?.configured && !remoteManagementReady }">
                      <span class="remote-management-status-dot" aria-hidden="true" />
                      {{ remoteManagementReady ? $tp('远程管理可用') : remoteManagementBlockReason }}
                    </span>
                    <div v-if="remoteManagementStatus?.featureEnabled" class="remote-management-actions">
                      <el-button type="primary" link
                        :loading="remoteManagementOpening" :disabled="!remoteManagementReady"
                        @click="openRemoteManagement"> {{ $tp('打开管理后台') }} </el-button>
                      <el-button type="primary" link :loading="remoteManagementActionBusy"
                        @click="issueRemoteManagementEnrollment">
                        {{ remoteManagementStatus?.configured ? $tp('重新生成激活码') : $tp('生成激活码') }}
                      </el-button>
                      <el-button v-if="remoteManagementStatus?.configured && remoteManagementStatus?.desiredState !== 'REVOKED'"
                        type="primary" link :loading="remoteManagementActionBusy"
                        @click="changeRemoteManagementState(remoteManagementStatus?.desiredState === 'DISABLED' ? 'ENABLED' : 'DISABLED')">
                        {{ remoteManagementStatus?.desiredState === 'DISABLED' ? $tp('启用') : $tp('停用') }}
                      </el-button>
                      <el-button v-if="remoteManagementStatus?.configured && remoteManagementStatus?.desiredState !== 'REVOKED'"
                        type="danger" link :loading="remoteManagementActionBusy"
                        @click="changeRemoteManagementState('REVOKED')"> {{ $tp('吊销') }} </el-button>
                    </div>
                  </div>
                  <span class="remote-management-note" :title="$tp('通过短期安全会话访问，登录仍使用 IPC 自身账号。')">{{ $tp('通过短期安全会话访问，登录仍使用 IPC 自身账号。') }}</span>
                </div>
              </el-descriptions-item>
            </el-descriptions>

            <div class="vls-clean-section">
              <div class="model-heading">
                <div class="model-heading-title">
                  <h4 class="vls-clean-heading">{{ $tp('设备运行模型') }}</h4>
                  <span class="snapshot-note">{{ $tp('每 5 秒自动刷新') }}</span>
                </div>
                <div class="vls-model-actions">
                  <el-tooltip :disabled="!deployButtonDisabledReason" :content="deployButtonDisabledReason" placement="top">
                    <span class="tooltip-anchor">
                      <el-button type="primary" size="small" :loading="Boolean(activeDeployment) || modelBusy === 'deploy'"
                        :disabled="detailDevice?.online ? isModelMutationLocked : Boolean(modelBusy)" @click="openModelDeploy">
                        {{ deployButtonLabel }}
                      </el-button>
                    </span>
                  </el-tooltip>
                  <el-button size="small" :loading="modelBusy === 'query'" :disabled="modelBusy === 'query' || Boolean(deletingModelId)" @click="refreshModelSection(true)">{{ $tp('刷新') }}</el-button>
                </div>
              </div>
              <div v-if="deletingModelId" class="model-exec-card is-danger" role="status" aria-live="polite">
                <div class="model-exec-head">
                  <span class="pro-status-pill is-red is-pulse"><span class="pill-pulse-dot" />{{ $tp('正在卸载模型') }}</span>
                  <strong class="model-exec-name">{{ deletingModelName || deletingModelId }}</strong>
                </div>
                <p class="model-exec-detail">{{ $tp('已向设备发送删除指令，正在等待设备回执（最长约 15 秒），请勿重复点击或同时下发模型。') }}</p>
              </div>
              <div v-else-if="visibleDeploymentCard" class="model-exec-card" :class="`is-${visibleDeploymentCard.tone}`" role="status" aria-live="polite">
                <div class="model-exec-head">
                  <span class="pro-status-pill" :class="[deploymentPillClass(visibleDeploymentCard.tone), { 'is-pulse': visibleDeploymentCard.active }]">
                    <span v-if="visibleDeploymentCard.active" class="pill-pulse-dot" />{{ $tp(visibleDeploymentCard.label) }}
                  </span>
                  <strong class="model-exec-name">{{ visibleDeploymentCard.modelName }}</strong>
                  <span v-if="visibleDeploymentCard.updatedAt" class="model-exec-time">{{ formatDeviceTime(visibleDeploymentCard.updatedAt) }}</span>
                  <el-button v-if="!visibleDeploymentCard.active" class="model-exec-close" link size="small" :aria-label="$tp('关闭提示')" @click="dismissDeploymentCard(visibleDeploymentCard)">×</el-button>
                </div>
                <div v-if="visibleDeploymentCard.active" class="model-stepper" role="list" :aria-label="$tp('模型部署进度')">
                  <div v-for="(step, idx) in DEPLOYMENT_STEPS" :key="step.key" role="listitem" class="model-step"
                    :class="{ 'is-done': idx < visibleDeploymentCard.stageIndex, 'is-current': idx === visibleDeploymentCard.stageIndex }">
                    <span class="model-step-dot" aria-hidden="true">{{ idx < visibleDeploymentCard.stageIndex ? '✓' : idx + 1 }}</span>
                    <span class="model-step-label">{{ $tp(step.label) }}</span>
                    <span v-if="idx < DEPLOYMENT_STEPS.length - 1" class="model-step-line" aria-hidden="true" />
                  </div>
                </div>
                <p class="model-exec-detail">{{ $tp(visibleDeploymentCard.detailText) }}<span v-if="visibleDeploymentCard.active" class="model-exec-lock-hint"> · {{ $tp('安装期间已锁定下发与删除操作，防止并发导致设备异常') }}</span></p>
              </div>
              <el-alert v-if="modelTasksError" :title="modelTasksError" type="warning" :closable="false" show-icon />
              <el-alert v-if="modelError" :title="modelError" type="warning" :closable="false" show-icon />
              <el-table v-loading="modelBusy === 'query'" :data="reportedModels" border scrollbar-always-on class="vls-clean-table"
                :row-class-name="({ row }) => row.modelId && row.modelId === deletingModelId ? 'is-deleting-row' : ''"
                :empty-text="liveModels !== null ? $tp('设备当前无模型') : detailDevice?.modelsJson == null ? $tp('设备尚未上报模型信息') : $tp('设备上报的模型列表为空')">
                <el-table-column prop="modelId" :label="$tp('模型 ID')" min-width="170" show-overflow-tooltip />
                <el-table-column prop="modelName" :label="$tp('模型名称')" min-width="180" show-overflow-tooltip />
                <el-table-column prop="format" :label="$tp('格式')" width="84" />
                <el-table-column :label="$tp('状态')" width="118">
                  <template #default="{ row }">
                    <span class="pro-status-pill" :class="[rowStatusMeta(row).pillClass, { 'is-pulse': rowStatusMeta(row).pulse }]">
                      <span v-if="rowStatusMeta(row).pulse" class="pill-pulse-dot" />{{ rowStatusMeta(row).text }}
                    </span>
                  </template>
                </el-table-column>
                <el-table-column :label="$tp('操作')" width="98" fixed="right" align="right">
                  <template #default="{ row }">
                    <el-tooltip :disabled="!deleteButtonDisabledReason(row)" :content="deleteButtonDisabledReason(row)" placement="top">
                      <span class="tooltip-anchor">
                        <el-button link type="danger" :loading="modelBusy === `delete:${row.modelId}`"
                          :disabled="Boolean(deleteButtonDisabledReason(row))" @click="removeModel(row)">
                          {{ row.modelId && row.modelId === deletingModelId ? $tp('删除中…') : $tp('删除') }}
                        </el-button>
                      </span>
                    </el-tooltip>
                  </template>
                </el-table-column>
              </el-table>
            </div>

            <div v-if="!currentDevice?.dataOnly" class="vls-clean-section">
              <h4 class="vls-clean-heading">{{ $tp('视频源') }}</h4>
              <el-table :data="detailStreams" border scrollbar-always-on class="vls-clean-table" :empty-text="$tp('设备没有上报视频源')">
                <el-table-column prop="channelId" :label="$tp('通道')" min-width="100" />
                <el-table-column prop="streamType" :label="$tp('码流类型')" width="100" />
                <el-table-column prop="protocol" :label="$tp('协议')" width="90" />
                <el-table-column :label="$tp('默认流')" width="90"><template #default="{ row }">{{ row.defaultStream ? $tp('是') : $tp('否') }}</template></el-table-column>
                <el-table-column :label="$tp('视频源地址')" min-width="260" show-overflow-tooltip>
                  <template #default="{ row }">{{ row.sourceUrl || row.url || $tp('未上报') }}</template>
                </el-table-column>
              </el-table>
            </div>
          </div>

          <SubDeviceDetailPanel
            v-if="detailSubDevices.length > 0 && detailActiveTab === 'sub'"
            :parent-device-id="detailParentIotId || detailDevice?.deviceId || ''"
            :sub-devices="detailSubDevices"
            @updated="refreshDetailSubDevices"
            @navigate="detailVisible = false"
          />
        </div>
      </el-dialog>

      <el-drawer
        v-model="advancedDrawerVisible"
        size="min(1180px, 95vw)"
        :with-header="false"
        class="vls-advanced-drawer"
        append-to-body
        destroy-on-close
      >
        <div v-if="detailDevice" class="vls-adv-body">
          <UnifiedDeviceDetailPanel
            ref="advancedPanelRef"
            mode="drawer"
            tab-layout="grouped"
            :initial-tab="advancedInitialTab"
            :control-extra-badge="!detailActiveSubId ? smartEventTotal : ''"
            :loading="detailPanelLoading"
            :detaching="detailDetaching"
            :is-video-surface="!detailActiveSubId"
            :device-id="detailActiveSubId || detailDevice.deviceId"
            :wvp-device="detailActiveSubId ? null : detailDevice"
            :runtime-profile="detailActiveSubId ? subRuntimeProfile : mainRuntimeProfile"
            :sub-devices="detailSubDevices"
            :parent-device="detailActiveSubId ? subParentSummary : null"
            :sibling-sub-devices="detailActiveSubId ? detailSubDevices : []"
            :now="detailClock"
            :visible-status-keys="detailActiveSubId ? null : visibleStatusKeys"
            :can-detach="Boolean(detailActiveSubId)"
            :preferred-model-ids="blueprintSubModelIds"
            :wvp-bind-context="detailActiveSubId ? null : wvpBindContext"
            @close="advancedDrawerVisible = false"
            @refresh="handlePanelRefresh"
            @select-device="handlePanelSelectDevice"
            @open-full-page="openFullDetailPage"
            @detach="handleDetachActiveSub"
            @model-bound="handlePanelModelBound"
            @updated="handlePanelUpdated"
            @tab-change="handleAdvancedTabChange"
          >
            <template v-if="!detailActiveSubId" #control-extra="{ active }">
              <SmartRuleCatalogPanel
                ref="smartCatalogRef"
                :active="advancedDrawerVisible && active"
                :device="detailDevice"
                :device-models="reportedModels"
                :remote-tunnel-ready="remoteManagementReady"
                @open-remote-management="openRemoteManagement"
              />
            </template>

            <template #business="{ openBindDialog }">
              <div v-if="!activeDrawerProfile?.bound" class="vls-adv-biz-empty">
                <el-empty :description="$tp('该设备尚未关联设备模型，关联后可查看生效中的告警触发器、定时任务、数据转发与文件归档配置。')">
                  <el-button class="pro-btn-primary" @click="openBindDialog()">
                    {{ $tp('关联设备模型') }}
                  </el-button>
                </el-empty>
              </div>
              <div v-else v-loading="advancedBiz.loading" class="vls-adv-biz-stack">
                <div class="vls-adv-biz-toolbar">
                  <div class="vls-adv-biz-title-wrap">
                    <h3 class="vls-adv-biz-title">{{ $tp('业务与台账') }}</h3>
                    <span class="vls-adv-biz-chip">
                      {{ $tp('设备文件台账') }} · {{ advancedBiz.fileTotal }} {{ $tp('条') }}
                    </span>
                  </div>
                  <div class="vls-adv-biz-actions">
                    <button
                      type="button"
                      class="vls-adv-btn-ghost"
                      :disabled="advancedBiz.loading"
                      @click="loadAdvancedBusinessData(true)"
                    >
                      <RefreshCw :size="14" :class="{ 'vls-spin': advancedBiz.loading }" />
                      <span>{{ $tp('刷新') }}</span>
                    </button>
                    <button
                      type="button"
                      class="vls-adv-btn-primary"
                      @click="openModelBizConfig"
                    >
                      <span>{{ $tp('前往模型业务配置') }}</span>
                      <ExternalLink :size="13" />
                    </button>
                  </div>
                </div>

                <el-alert v-if="advancedBiz.error" type="warning" show-icon :closable="false">
                  <template #title>
                    <div class="vls-adv-biz-alert-row">
                      <span>{{ advancedBiz.error }}</span>
                      <el-button link type="primary" size="small" @click="loadAdvancedBusinessData(true)">{{ $tp('重试') }}</el-button>
                    </div>
                  </template>
                </el-alert>

                <div class="vls-adv-biz-kpis">
                  <div class="vls-adv-kpi-card">
                    <span class="vls-adv-kpi-label">{{ $tp('启用触发器') }}</span>
                    <strong class="vls-adv-kpi-val">{{ enabledBizTriggerCount }}</strong>
                  </div>
                  <div class="vls-adv-kpi-card">
                    <span class="vls-adv-kpi-label">{{ $tp('本设备近期告警') }}</span>
                    <strong class="vls-adv-kpi-val">{{ deviceBizAlarmLogs.length }}</strong>
                  </div>
                  <div class="vls-adv-kpi-card">
                    <span class="vls-adv-kpi-label">{{ $tp('生效定时任务') }}</span>
                    <strong class="vls-adv-kpi-val">{{ enabledBizScheduleCount }}</strong>
                  </div>
                  <div class="vls-adv-kpi-card">
                    <span class="vls-adv-kpi-label">{{ $tp('转发/归档路由') }}</span>
                    <strong class="vls-adv-kpi-val">{{ advancedBiz.routes.length }}</strong>
                  </div>
                </div>

                <div class="vls-adv-biz-section">
                  <div class="vls-adv-biz-subheading">{{ $tp('触发器规则') }}</div>
                  <el-table :data="advancedBiz.triggers" class="pro-table" size="small" :empty-text="$tp('当前模型暂无触发器规则')">
                    <el-table-column prop="name" :label="$tp('名称')" min-width="140" show-overflow-tooltip />
                    <el-table-column prop="identifier" :label="$tp('监控字段')" width="130" show-overflow-tooltip />
                    <el-table-column :label="$tp('触发条件')" min-width="150" show-overflow-tooltip>
                      <template #default="{ row }">{{ formatBizTriggerCondition(row) }}</template>
                    </el-table-column>
                    <el-table-column :label="$tp('状态')" width="90" align="right">
                      <template #default="{ row }">
                        <span class="pro-status-pill" :class="Number(row.enabled) !== 0 ? 'is-green' : 'is-gray'">
                          {{ Number(row.enabled) !== 0 ? $tp('启用中') : $tp('已停用') }}
                        </span>
                      </template>
                    </el-table-column>
                  </el-table>
                </div>

                <div class="vls-adv-biz-section">
                  <div class="vls-adv-biz-subheading">{{ $tp('本设备近期告警') }}</div>
                  <el-table :data="deviceBizAlarmLogs" class="pro-table" size="small" :empty-text="$tp('该设备暂无触发告警记录')">
                    <el-table-column prop="identifier" :label="$tp('监控字段')" width="120" show-overflow-tooltip />
                    <el-table-column prop="triggerValue" :label="$tp('触发值')" width="90" show-overflow-tooltip />
                    <el-table-column prop="alarmMessage" :label="$tp('报警内容')" min-width="180" show-overflow-tooltip />
                    <el-table-column :label="$tp('报警时间')" width="160">
                      <template #default="{ row }">{{ formatDeviceTime(row.triggeredAt) }}</template>
                    </el-table-column>
                  </el-table>
                </div>

                <div class="vls-adv-biz-section">
                  <div class="vls-adv-biz-subheading">{{ $tp('定时控制任务') }}</div>
                  <el-table :data="deviceBizSchedules" class="pro-table" size="small" :empty-text="$tp('当前设备无匹配定时控制任务')">
                    <el-table-column prop="name" :label="$tp('任务名称')" min-width="140" show-overflow-tooltip />
                    <el-table-column prop="serviceIdentifier" :label="$tp('下发指令')" width="130" show-overflow-tooltip />
                    <el-table-column :label="$tp('执行方式')" min-width="130" show-overflow-tooltip>
                      <template #default="{ row }">{{ $tp(formatExecMode(row.execMode)) }} · {{ $tp(formatCycleType(row.cycleType)) }}</template>
                    </el-table-column>
                    <el-table-column prop="triggerTime" :label="$tp('触发时间')" width="100" />
                    <el-table-column :label="$tp('状态')" width="90" align="right">
                      <template #default="{ row }">
                        <span class="pro-status-pill" :class="Number(row.enabled) !== 0 ? 'is-green' : 'is-gray'">
                          {{ Number(row.enabled) !== 0 ? $tp('启用中') : $tp('已停用') }}
                        </span>
                      </template>
                    </el-table-column>
                  </el-table>
                </div>

                <div class="vls-adv-biz-section">
                  <div class="vls-adv-biz-subheading">{{ $tp('数据转发与文件归档路由') }}</div>
                  <el-table :data="advancedBiz.routes" class="pro-table" size="small" :empty-text="$tp('当前模型暂无转发或归档路由')">
                    <el-table-column prop="name" :label="$tp('规则名称')" min-width="140" show-overflow-tooltip />
                    <el-table-column prop="routeType" :label="$tp('路由类型')" width="120" />
                    <el-table-column :label="$tp('投递目标')" min-width="180" show-overflow-tooltip>
                      <template #default="{ row }">{{ extractRouteTarget(row.configJson) }}</template>
                    </el-table-column>
                    <el-table-column :label="$tp('状态')" width="90" align="right">
                      <template #default="{ row }">
                        <span class="pro-status-pill" :class="Number(row.enabled) !== 0 ? 'is-green' : 'is-gray'">
                          {{ Number(row.enabled) !== 0 ? $tp('启用中') : $tp('已停用') }}
                        </span>
                      </template>
                    </el-table-column>
                  </el-table>
                </div>
              </div>
            </template>
          </UnifiedDeviceDetailPanel>
        </div>
      </el-drawer>
      <DeviceModelDrawer v-model="modelDeployVisible" :device="detailDevice"
        @busy="modelBusy = $event ? 'deploy' : ''" @submitted="refreshModelTasks" />
      <el-dialog v-model="enrollmentVisible" class="locale-dialog" :title="$tp('IPC Agent 激活信息')"
        destroy-on-close>
        <el-alert :title="$tp('激活码只在本次显示。请通过安全渠道交给设备端，设备注册成功后立即失效。')"
          type="warning" :closable="false" show-icon />
        <el-descriptions v-if="enrollmentView" :column="1" border class="enrollment-details">
          <el-descriptions-item :label="$tp('设备 ID')">{{ enrollmentView.deviceId }}</el-descriptions-item>
          <el-descriptions-item :label="$tp('一次性激活码')">
            <el-input :model-value="enrollmentView.enrollmentCode" readonly />
          </el-descriptions-item>
          <el-descriptions-item :label="$tp('过期时间')">{{ formatDeviceTime(enrollmentView.expiresAt) }}</el-descriptions-item>
        </el-descriptions>
      </el-dialog>
      <el-dialog v-model="firmwareVisible" class="locale-dialog locale-dialog--wide" :title="$tp('固件升级')" destroy-on-close>
        <el-alert v-if="firmwareDetail?.upgradeBlockedReason" :title="firmwareDetail.upgradeBlockedReason"
          type="info" :closable="false" show-icon class="firmware-alert" />

        <h4>{{ $tp('可用固件升级') }}</h4>
        <el-table :data="firmwareDetail?.availableUpgrades || []" border scrollbar-always-on :empty-text="$tp('没有更高版本的兼容固件')">
          <el-table-column :label="$tp('目标')" width="90"><template #default>RootFS</template></el-table-column>
          <el-table-column prop="currentVersion" :label="$tp('当前版本')" width="120" />
          <el-table-column prop="latestVersion" :label="$tp('最新版本')" width="120" />
          <el-table-column prop="fileName" :label="$tp('固件包')" min-width="220" show-overflow-tooltip />
          <el-table-column :label="$tp('操作')" width="110" align="center">
            <template #default="{ row }">
              <el-button type="primary" size="small" :loading="deployingFirmware"
                :disabled="!firmwareDetail?.canUpgrade" @click="deployFirmware(row)">{{ $tp('固件升级') }}</el-button>
            </template>
          </el-table-column>
        </el-table>

        <template v-if="firmwareDetail?.latestTask">
          <h4>{{ $tp('最近 OTA 任务') }}</h4>
          <el-descriptions :column="2" border>
            <el-descriptions-item :label="$tp('目标')">RootFS</el-descriptions-item>
            <el-descriptions-item :label="$tp('状态')">
              {{ taskStatusText(firmwareDetail.latestTask.deployStatus) }}
              <el-button v-if="isActiveTask(firmwareDetail.latestTask.deployStatus)" link type="danger"
                :loading="cancellingTask" @click="cancelLatestTask">{{ $tp('终止任务') }}</el-button>
            </el-descriptions-item>
            <el-descriptions-item :label="$tp('版本')">{{ firmwareDetail.latestTask.currentVersion }} → {{ firmwareDetail.latestTask.targetVersion }}</el-descriptions-item>
            <el-descriptions-item :label="$tp('任务 ID')">{{ firmwareDetail.latestTask.requestId }}</el-descriptions-item>
            <el-descriptions-item v-if="firmwareDetail.latestTask.failureReason" :label="$tp('说明')" :span="2">
              {{ firmwareDetail.latestTask.failureReason }}
            </el-descriptions-item>
          </el-descriptions>
        </template>

      </el-dialog>
    </div>
  </DeviceClassificationLayout>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import LlmReviewScopeButton from '@/components/LlmReviewScopeButton.vue'
import { translatePhrase as uiText } from '@/i18n'
import { useWvpMediaStatus } from '@/utils/useWvpMediaStatus'

import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { monitorDevicePreview } from '@/utils/devicePreviewGuard'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Operation, Search } from '@element-plus/icons-vue'
import { ExternalLink, RefreshCw } from 'lucide-vue-next'
import { SMART_PRESET_EVENT_CATALOG } from '@/utils/smartRuleProtocol.mjs'
import CameraRtcPlayer from '@/components/CameraRtcPlayer.vue'
import DeviceClassificationLayout from '@/components/DeviceClassificationLayout/index.vue'
import PlatformRecordingActions from '@/components/PlatformRecordingActions.vue'
import SubDeviceDetailPanel from '@/components/SubDeviceDetailPanel.vue'
import CameraObservations from '@/components/CameraObservations.vue'
import UnifiedDeviceDetailPanel from '@/components/UnifiedDeviceDetailPanel.vue'
import RtcPlayer from '@/components/rtcPlayer/index.vue'
import { fetchTenantSubDeviceIndex, findSubDevicesForRow, invalidateSubDeviceIndex } from '@/utils/subDeviceIndexStore'
import { capabilityText, deviceBootTimeText, deviceOnlineDurationText, deviceLocationText, formatDeviceTime, modelStatusMeta, parseSnapshot } from '@/utils/deviceStateDisplay'
import { parseCameraRtcConfig } from '@/utils/oplayer'
import { queryDeviceModels, deleteDeviceModel } from '@/api/deviceModels'
import { getDeviceModelTasks } from '@/api/deviceModelCatalog'
import { authManager } from '@/utils/auth'
import { captureComputeIdentity } from '@/utils/computeIdentityRequest'
import { DEPLOYMENT_STEPS, deploymentCardDismissKey, deviceLatestDeployment, isDeploymentCardFresh, persistDismissedDeploymentKey, readDismissedDeploymentKeys } from '@/utils/deviceModelDeployment.mjs'
import { createDeviceDetailViewController, resolveDeviceDetailView } from '@/utils/deviceDetailView.mjs'
import { partitionDetailBaseFields } from '@/utils/deviceRuntimeDetail.mjs'
import {
  detachIotSubDevice,
  getIotDeviceDetailView,
  getIotDeviceRuntimeProfile,
  listIotAlarmLogs,
  listIotProductFilesPage,
  listIotRoutes,
  listIotSchedules,
  listIotTriggers
} from '@/api/proIot'
import { extractRouteTarget, formatCondition, formatCycleType, formatExecMode } from '@/utils/proLabels'
import {
  changeIpcTunnelDesiredState,
  createIpcTunnelAccessSession,
  getIpcTunnelStatus,
  issueIpcTunnelEnrollment
} from '@/api/ipcTunnel'
import DeviceModelDrawer from './components/DeviceModelDrawer.vue'
import SmartRuleCatalogPanel from './components/smart/SmartRuleCatalogPanel.vue'
import { translatePhrase } from '@/i18n'
import {
  cancelMqttDeviceFirmwareTask,
  createMqttDevicePreview,
  deployMqttDeviceFirmware,
  getMqttDeviceDetail,
  getMqttDeviceMediaStatus,
  getMqttDeviceOnlineCount,
  getMqttDevicePage,
  getMqttDeviceStreams
} from '@/api/vlstreamMqttDevice'

const loading = ref(false)
const devices = ref([])
const hasDeviceSerial = computed(() => devices.value.some(device => String(device.deviceSerial ?? '').trim().length > 0))
const total = ref(0)
const { mediaLabel, mediaTagType, mediaError, loadMediaStatus } = useWvpMediaStatus(getMqttDeviceMediaStatus)
const serviceError = ref('')
const classificationDeviceKeys = ref([])
const previewVisible = ref(false)
const previewLoading = ref(false)
const currentDevice = ref(null)
const previewDialogTitle = computed(() => {
  const name = currentDevice.value?.deviceName || currentDevice.value?.deviceId || ''
  const title = translatePhrase('实时预览')
  return name ? `${name} - ${title}` : title
})
const streams = ref([])
const selectedStreamId = ref(null)
const webrtcUrl = ref('')
const cameraRtcConfig = ref(null)
const firmwareVisible = ref(false)
const detailVisible = ref(false)
const detailClock = ref(Date.now())
let detailClockTimer
watch(detailVisible, (visible) => {
  clearInterval(detailClockTimer)
  if (visible) {
    detailClock.value = Date.now()
    detailClockTimer = setInterval(() => { detailClock.value = Date.now() }, 1000)
  }
})
onBeforeUnmount(() => clearInterval(detailClockTimer))
const route = useRoute()
const router = useRouter()
const detailLoading = ref(false)
const detailStreams = ref([])
const detailActiveTab = ref('main')
const advancedDrawerVisible = ref(false)
const advancedInitialTab = ref('status')
const advancedActiveTab = ref('status')
const smartEventTotal = SMART_PRESET_EVENT_CATALOG.length
const advancedPanelRef = ref(null)
const smartCatalogRef = ref(null)
const advancedBiz = reactive({
  loading: false,
  loadedKey: '',
  error: '',
  triggers: [],
  alarmLogs: [],
  schedules: [],
  routes: [],
  fileTotal: 0
})
let advancedBizSeq = 0
const detailActiveSubId = ref('')
const detailSubDevices = ref([])
const detailParentIotId = ref('')
const mainRuntimeProfile = ref(null)
const subRuntimeProfile = ref(null)
const subProfileLoading = ref(false)
const detailDetaching = ref(false)
const firmwareDetail = ref(null)
const deployingFirmware = ref(false)
const cancellingTask = ref(false)
const remoteManagementOpening = ref(false)
const remoteManagementActionBusy = ref(false)
const remoteManagementVisible = ref(false)
const remoteManagementStatus = ref(null)
const enrollmentVisible = ref(false)
const enrollmentView = ref(null)
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '', online: undefined })
const detailDevice = computed(() => firmwareDetail.value?.device
  ? { ...firmwareDetail.value.device, dataOnly: Boolean(currentDevice.value?.dataOnly) }
  : currentDevice.value)
const FULL_SPAN_BASE_FIELDS = new Set(['lastHeartbeatTime', 'capabilities', 'location'])
const detailViewState = ref({ deviceId: '', payload: null })
const detailViewController = createDeviceDetailViewController({
  fetchDetailView: deviceId => getIotDeviceDetailView(deviceId),
  onChange: nextState => { detailViewState.value = nextState }
})
const activeDetailView = computed(() => {
  const currentId = String(detailDevice.value?.deviceId || '').trim()
  const state = detailViewState.value
  const payload = currentId && state.deviceId === currentId ? state.payload : null
  return resolveDeviceDetailView(payload, { translate: uiText, device: detailDevice.value })
})
const partitionedDetailFields = computed(() => partitionDetailBaseFields(activeDetailView.value.baseFields))
const staticDetailFields = computed(() => partitionedDetailFields.value.staticFields)
const visibleStatusKeys = computed(() => (
  activeDetailView.value.configured
    ? partitionedDetailFields.value.statusFields.map(field => field.key)
    : null
))
const blueprintSubModelIds = computed(() => {
  const list = mainRuntimeProfile.value?.blueprintSubModels
  if (!Array.isArray(list)) return []
  return list.map(item => item?.subProductId || item?.subProduct?.id).filter(Boolean)
})
const subParentSummary = computed(() => ({
  deviceId: detailParentIotId.value || detailDevice.value?.deviceId || '',
  deviceName: detailDevice.value?.deviceName || detailDevice.value?.deviceId || '',
  onlineStatus: detailDevice.value?.online ? 'ONLINE' : 'OFFLINE',
  nodeType: mainRuntimeProfile.value?.device?.nodeType || 'GATEWAY'
}))
const wvpBindContext = computed(() => {
  const dev = detailDevice.value
  if (!dev) return null
  return {
    wvpProtocol: 'VLSTREAM',
    wvpRowId: dev.id != null ? String(dev.id) : '',
    onlineStatus: dev.online ? 'ONLINE' : 'OFFLINE',
    longitude: typeof dev.longitude === 'number' ? dev.longitude : undefined,
    latitude: typeof dev.latitude === 'number' ? dev.latitude : undefined
  }
})
const detailPanelLoading = computed(() => detailLoading.value || subProfileLoading.value)

function baseFieldSpan(key) {
  return FULL_SPAN_BASE_FIELDS.has(key) ? 2 : 1
}

function baseFieldText(key) {
  const device = detailDevice.value
  if (!device) return '-'
  switch (key) {
    case 'deviceName': return device.deviceName || '-'
    case 'deviceId': return device.deviceId || '-'
    case 'deviceModel': return device.deviceModel || '-'
    case 'online': return device.online ? uiText('在线') : uiText('离线')
    case 'ipAddr': return device.ipAddr || '-'
    case 'firmwareVersion': return device.firmwareVersion || '-'
    case 'bootTime': return deviceBootTimeText(device)
    case 'onlineDuration': return deviceOnlineDurationText(device, detailClock.value)
    case 'lastHeartbeatTime': return formatDeviceTime(device.lastHeartbeatTime)
    case 'capabilities': return capabilityText(device.capabilitiesJson)
    case 'location': return deviceLocationText(device)
    default: return '-'
  }
}

const liveModels = ref(null)
const modelBusy = ref('')
const modelError = ref('')
const modelDeployVisible = ref(false)
let modelSession = 0
let modelPollTimer, detailIdentity
const modelTasks = ref([])
const modelTasksError = ref('')
const dismissedDeployKeys = ref(readDismissedDeploymentKeys())
const lastNotifiedTerminalTaskId = ref('')
const deletingModelName = ref('')
let tasksRefreshing = false
let snapshotRefreshing = false
let remoteStatusRequest = 0
const deletingModelId = computed(() => modelBusy.value.startsWith('delete:') ? modelBusy.value.slice(7) : '')
const currentTenantScope = () => authManager.getIdentitySnapshot()?.tenantId || 'default'
function dismissDeploymentCard(card) {
  if (!card || card.active) return
  const key = deploymentCardDismissKey(detailDevice.value?.deviceId, card, currentTenantScope())
  if (!key) return
  const persisted = persistDismissedDeploymentKey(key)
  dismissedDeployKeys.value = new Set([...dismissedDeployKeys.value, ...persisted, key])
}
const latestDeployment = computed(() => deviceLatestDeployment(modelTasks.value, detailDevice.value?.deviceId, detailClock.value))
const activeDeployment = computed(() => latestDeployment.value?.active ? latestDeployment.value : null)
const visibleDeploymentCard = computed(() => {
  const card = latestDeployment.value
  if (!card) return null
  if (card.active) return card
  if (!isDeploymentCardFresh(card, detailClock.value)) return null
  const key = deploymentCardDismissKey(detailDevice.value?.deviceId, card, currentTenantScope())
  return key && dismissedDeployKeys.value.has(key) ? null : card
})
const isModelMutationLocked = computed(() => Boolean(modelBusy.value) || Boolean(activeDeployment.value))
const deployButtonLabel = computed(() => {
  if (activeDeployment.value) return uiText(activeDeployment.value.label)
  if (deletingModelId.value) return uiText('删除中…')
  return detailDevice.value?.online ? uiText('模型下发') : uiText('查看模型')
})
const deployButtonDisabledReason = computed(() => {
  if (!detailDevice.value?.online) return ''
  if (activeDeployment.value) return uiText('设备正在执行模型部署（{value0}），请等待完成后再操作', { value0: uiText(activeDeployment.value.label) })
  if (deletingModelId.value) return uiText('正在卸载模型，请等待设备回执')
  if (modelBusy.value === 'deploy') return uiText('正在提交下发指令')
  if (modelBusy.value === 'query') return uiText('正在查询设备模型，请稍候')
  return ''
})
const deploymentPillClass = tone => ({ running: 'is-blue', success: 'is-green', danger: 'is-red', warning: 'is-amber' }[tone] || 'is-gray')
const rowStatusMeta = row => modelStatusMeta(row?.modelId && row.modelId === deletingModelId.value ? 'deleting' : row?.status)
function deleteButtonDisabledReason(row) {
  if (!detailDevice.value?.online) return uiText('设备离线，无法删除模型')
  if (!row?.modelId) return uiText('该模型缺少设备内标识，暂不支持卸载')
  if (activeDeployment.value) return uiText('设备正在安装模型，完成后才可卸载')
  if (deletingModelId.value) return uiText('已有模型正在卸载，请等待完成后再操作')
  if (modelBusy.value) return uiText('正在处理模型请求，请稍候')
  return ''
}
const reportedModels = computed(() => liveModels.value ?? parseSnapshot(detailDevice.value?.modelsJson) ?? [])
const remoteManagementReady = computed(() => {
  const status = remoteManagementStatus.value
  return Boolean(!detailDevice.value?.dataOnly && detailDevice.value?.online === true
    && status?.configured
    && status.featureEnabled
    && status.desiredState === 'ENABLED'
    && status.agentOnline
    && status.tunnelStatus === 'ONLINE'
    && status.localWebStatus === 'AVAILABLE'
    && status.routeStatus === 'APPLIED')
})
const remoteManagementBlockReason = computed(() => {
  const status = remoteManagementStatus.value
  if (!status?.featureEnabled) return uiText('功能未启用')
  if (!status?.configured) return uiText('尚未激活')
  if (status.desiredState === 'REVOKED') return uiText('已吊销')
  if (status.desiredState === 'DISABLED') return uiText('已停用')
  if (detailDevice.value?.online !== true) return uiText('设备离线')
  if (!status.agentOnline) return uiText('Agent 离线')
  if (status.routeStatus !== 'APPLIED') return status.routeStatus === 'FAILED' ? uiText('路由应用失败') : uiText('路由待生效')
  if (status.tunnelStatus !== 'ONLINE') return uiText('隧道未连接')
  if (status.localWebStatus !== 'AVAILABLE') return uiText('IPC 后台不可用')
  return uiText('暂不可用')
})

watch(detailVisible, visible => {
  clearInterval(modelPollTimer)
  if (!visible) {
    modelSession++
    modelDeployVisible.value = false
    advancedDrawerVisible.value = false
    detailActiveTab.value = 'main'
    modelTasks.value = []
    lastNotifiedTerminalTaskId.value = ''
    deletingModelName.value = ''
    detailViewController.reset()
  } else {
    dismissedDeployKeys.value = new Set([...dismissedDeployKeys.value, ...readDismissedDeploymentKeys()])
    modelPollTimer = setInterval(() => refreshModelSection(), 5000)
  }
})

watch(() => detailDevice.value?.deviceId, () => {
  lastNotifiedTerminalTaskId.value = ''
  deletingModelName.value = ''
})

watch(latestDeployment, (next, prev) => {
  if (!detailVisible.value || !prev?.active || !next || next.active || next.requestId !== prev.requestId) return
  refreshModelSnapshot().finally(() => {
    if (detailVisible.value && detailDevice.value?.online && !modelDeployVisible.value && !modelBusy.value) {
      refreshModels()
    }
  })
  if (lastNotifiedTerminalTaskId.value === next.requestId) return
  lastNotifiedTerminalTaskId.value = next.requestId
  if (next.state === 'SUCCESS') ElMessage.success(uiText('模型「{value0}」部署成功', { value0: next.modelName }))
  else if (next.state === 'FAILED') ElMessage.error(uiText('模型「{value0}」部署失败：{value1}', { value0: next.modelName, value1: next.detailText }))
})

watch(modelDeployVisible, (visible, wasVisible) => {
  if (visible || !wasVisible || !detailVisible.value) return
  refreshModelTasks().finally(() => {
    if (detailVisible.value && detailDevice.value?.online && !activeDeployment.value && !modelBusy.value) {
      refreshModelSnapshot().finally(() => {
        if (detailVisible.value && detailDevice.value?.online && !activeDeployment.value && !modelBusy.value) {
          refreshModels()
        }
      })
    }
  })
})

function modelSessionCurrent(session) {
  if (session !== modelSession || !detailVisible.value) return false
  try { detailIdentity?.assertCurrent(); return true } catch {
    modelSession++
    modelTasks.value = []; liveModels.value = null; firmwareDetail.value = null
    detailViewController.reset()
    currentDevice.value = null; detailVisible.value = false
    return false
  }
}

async function refreshModelTasks() {
  const session = modelSession
  if (tasksRefreshing || !modelSessionCurrent(session) || !detailDevice.value?.deviceId) return
  tasksRefreshing = true
  try {
    const result = await getDeviceModelTasks(detailDevice.value.deviceId)
    if (!modelSessionCurrent(session)) return
    if (!Array.isArray(result?.data)) throw new Error(uiText('设备下发状态返回无效'))
    modelTasks.value = result.data
    modelTasksError.value = ''
  } catch (error) {
    if (modelSessionCurrent(session)) modelTasksError.value = uiText('下发状态刷新失败，当前显示上次结果，将在 5 秒后重试')
  } finally { if (session === modelSession) tasksRefreshing = false }
}

async function refreshModelSnapshot() {
  const session = modelSession
  if (snapshotRefreshing || detailLoading.value || !modelSessionCurrent(session) || !currentDevice.value) return
  snapshotRefreshing = true
  try {
    const result = await getMqttDeviceDetail(currentDevice.value.id, { silentError: true })
    if (!modelSessionCurrent(session)) return
    if (result?.data?.device) {
      const device = { ...result.data.device }
      // Missing/invalid model telemetry is not an explicit empty inventory report.
      if (parseSnapshot(device.modelsJson) === null) device.modelsJson = detailDevice.value?.modelsJson
      if (device.modelsJson !== detailDevice.value?.modelsJson || device.modelReportRevision !== detailDevice.value?.modelReportRevision) {
        liveModels.value = null
        modelError.value = ''
      }
      firmwareDetail.value = { ...result.data, device }
    }
  } catch { /* Preserve the last snapshot; the next tick retries. */ }
  finally { if (session === modelSession) snapshotRefreshing = false }
}

async function refreshDetailView({ force = false, session = modelSession, deviceId = detailDevice.value?.deviceId } = {}) {
  const targetId = String(deviceId || '').trim()
  if ((!force && detailLoading.value) || !modelSessionCurrent(session) || !targetId) return
  if (detailViewController.getState().deviceId !== targetId) {
    detailViewController.open(targetId)
  }
  await detailViewController.load(targetId, {
    force,
    isActive: () => modelSessionCurrent(session) && String(detailDevice.value?.deviceId || '').trim() === targetId
  })
}

async function refreshModelSection(queryDevice = false) {
  const session = modelSession
  if (!modelSessionCurrent(session)) return
  // Each channel has its own in-flight guard: a slow device reply must not delay task progress.
  await Promise.allSettled([
    refreshModelTasks(),
    refreshModelSnapshot(),
    refreshDetailView({ force: queryDevice, session })
  ])
  if (queryDevice && modelSessionCurrent(session) && !modelDeployVisible.value) await refreshModels()
}

async function refreshModels() {
  if (modelBusy.value || !detailDevice.value?.online) return
  const session = modelSession
  const deviceId = detailDevice.value.deviceId
  const snapshotVersion = detailDevice.value.modelsJson
  const revision = detailDevice.value.modelReportRevision
  modelBusy.value = 'query'
  modelError.value = ''
  try {
    const result = await queryDeviceModels(deviceId, { silentError: true })
    if (!modelSessionCurrent(session)) return
    if (!Array.isArray(result?.data)) throw new Error('设备未返回有效模型列表')
    // A query started against an older heartbeat must not replace a newer report.
    if (snapshotVersion !== detailDevice.value?.modelsJson || revision !== detailDevice.value?.modelReportRevision) return
    if (!result.data.length && parseSnapshot(snapshotVersion)?.length) {
      liveModels.value = null
      modelError.value = ''
      return
    }
    liveModels.value = result.data
  } catch (error) {
    if (modelSessionCurrent(session)) modelError.value = modelErrorMessage(error, '查询设备模型失败')
  } finally { if (session === modelSession) modelBusy.value = '' }
}

async function removeModel(model) {
  const session = modelSession
  const deviceId = detailDevice.value?.deviceId
  if (isModelMutationLocked.value || !detailDevice.value?.online || !model.modelId) return
  const modelName = model.modelName || model.modelId
  try {
    await ElMessageBox.confirm(uiText('确认从当前设备删除“{value0}”？运行中的模型将先停止再卸载，平台模型库文件保留。', { value0: modelName }), uiText('删除设备模型'), { type: 'warning' })
  } catch { return }
  if (session !== modelSession || isModelMutationLocked.value) return
  modelBusy.value = `delete:${model.modelId}`
  deletingModelName.value = modelName
  modelError.value = ''
  try {
    await deleteDeviceModel(deviceId, model.modelId)
    if (session !== modelSession) return
    liveModels.value = reportedModels.value.filter(item => item.modelId !== model.modelId)
    ElMessage.success(uiText('模型「{value0}」已从设备卸载成功', { value0: modelName }))
    refreshModelSnapshot()
  } catch (error) {
    if (session === modelSession) modelError.value = modelErrorMessage(error, '删除结果未确认，请刷新列表核实')
  } finally {
    if (session === modelSession) {
      modelBusy.value = ''
      deletingModelName.value = ''
    }
  }
}

function openModelDeploy() {
  if (!detailDevice.value) return
  if (detailDevice.value.online && isModelMutationLocked.value) return
  if (!detailDevice.value.online && modelBusy.value) return
  modelDeployVisible.value = true
}

function errorMessage(error, fallback) { return error?.response?.data?.msg || error?.message || fallback }
function modelErrorMessage(error, fallback) {
  return error?.response?.status === 404
    ? uiText('当前后端尚未提供设备模型管理接口，请更新并重启 VLS 后端后重试')
    : errorMessage(error, fallback)
}

async function loadDevices() {
  loadDeviceStats()
  loading.value = true
  serviceError.value = ''
  try {
    const result = await getMqttDevicePage(query)
    devices.value = result?.rows || []
    total.value = Number(result?.total || 0)
  } catch (error) {
    devices.value = []
    total.value = 0
    serviceError.value = errorMessage(error, 'WVP 服务不可用，无法加载 VLStream 设备')
  } finally { loading.value = false }
}

function search() { query.pageNum = 1; loadDevices() }
// Presentation only: online/offline totals for the stat tiles, scoped to the current
// keyword and classification filters. Failures leave the tiles blank, never the table.
const onlineOptions = [
  { key: 'all', value: undefined, label: '全部' },
  { key: 'online', value: true, label: '在线' },
  { key: 'offline', value: false, label: '离线' }
]
const deviceStats = reactive({ all: null, online: null, offline: null })
let statsRequest = 0
async function loadDeviceStats() {
  const current = ++statsRequest
  const [online, offline] = await Promise.allSettled([
    getMqttDeviceOnlineCount({ ...query, online: true }),
    getMqttDeviceOnlineCount({ ...query, online: false })
  ])
  if (current !== statsRequest) return
  const count = result => result.status === 'fulfilled' ? Number(result.value?.total ?? 0) : null
  deviceStats.online = count(online)
  deviceStats.offline = count(offline)
  deviceStats.all = deviceStats.online === null || deviceStats.offline === null ? null : deviceStats.online + deviceStats.offline
}
function filterOnline(value) { query.online = value; search() }
function reset() {
  Object.assign(query, { pageNum: 1, pageSize: 10, keyword: '', online: undefined, categoryType: undefined, categoryId: undefined, unclassified: undefined })
  loadDevices()
}
function handleSelectionChange(selection) { classificationDeviceKeys.value = selection.map(item => String(item.id)) }
function handleClassificationFilter(filter) { Object.assign(query, filter, { pageNum: 1 }); loadDevices() }

async function loadMainRuntimeProfile(deviceId, session = modelSession) {
  const targetId = String(deviceId || '').trim()
  if (!targetId || !modelSessionCurrent(session)) return
  try {
    const res = await getIotDeviceRuntimeProfile(targetId)
    if (!modelSessionCurrent(session)) return
    if (String(detailDevice.value?.deviceId || '').trim() === targetId) {
      mainRuntimeProfile.value = res?.data || { bound: false, deviceId: targetId }
      if (Array.isArray(res?.data?.subDevices) && res.data.subDevices.length) {
        detailParentIotId.value = targetId
        detailSubDevices.value = res.data.subDevices
      }
    }
  } catch { /* Preserve previous profile; unbound devices keep WVP view. */ }
}

async function loadSubRuntimeProfile(subDeviceId, session = modelSession) {
  const targetId = String(subDeviceId || '').trim()
  if (!targetId || !modelSessionCurrent(session)) return
  subProfileLoading.value = true
  try {
    const res = await getIotDeviceRuntimeProfile(targetId)
    if (!modelSessionCurrent(session) || detailActiveSubId.value !== targetId) return
    subRuntimeProfile.value = res?.data || { bound: false, deviceId: targetId }
  } catch {
    if (modelSessionCurrent(session) && detailActiveSubId.value === targetId) {
      subRuntimeProfile.value = { bound: false, deviceId: targetId }
    }
  } finally {
    if (session === modelSession) subProfileLoading.value = false
  }
}

async function loadDetailSubDevices(device, session, { force = true } = {}) {
  if (!device) return
  try {
    const index = await fetchTenantSubDeviceIndex({ force })
    if (!modelSessionCurrent(session)) return
    const matched = findSubDevicesForRow(index, {
      deviceId: device.deviceId,
      protocol: 'VLSTREAM',
      rowId: device.id
    })
    detailParentIotId.value = matched.parentIotDeviceId
    detailSubDevices.value = matched.subDevices
    if (detailActiveSubId.value && !matched.subDevices.some(s => s.deviceId === detailActiveSubId.value)) {
      detailActiveSubId.value = ''
      subRuntimeProfile.value = null
    }
  } catch {
    if (!modelSessionCurrent(session)) return
    if (!mainRuntimeProfile.value?.subDevices?.length) {
      detailParentIotId.value = ''
      detailSubDevices.value = []
      detailActiveSubId.value = ''
      subRuntimeProfile.value = null
    }
  }
}

function refreshDetailSubDevices() {
  if (!currentDevice.value) return
  void loadDetailSubDevices(currentDevice.value, modelSession, { force: true })
  void loadMainRuntimeProfile(detailDevice.value?.deviceId, modelSession)
}

const activeDrawerProfile = computed(() => (detailActiveSubId.value ? subRuntimeProfile.value : mainRuntimeProfile.value))
const activeDrawerProduct = computed(() => (activeDrawerProfile.value?.bound ? activeDrawerProfile.value?.product || null : null))
const activeDrawerDeviceId = computed(() => String(detailActiveSubId.value || detailDevice.value?.deviceId || '').trim())
const enabledBizTriggerCount = computed(() => advancedBiz.triggers.filter(t => Number(t?.enabled) !== 0).length)
const deviceBizAlarmLogs = computed(() => {
  const devId = activeDrawerDeviceId.value
  if (!devId) return []
  return advancedBiz.alarmLogs.filter(a => a?.deviceId === devId).slice(0, 10)
})
const deviceBizSchedules = computed(() => {
  const devId = activeDrawerDeviceId.value
  return advancedBiz.schedules.filter(s => {
    if (!s) return false
    if (s.targetDeviceScope !== 'SPECIFIED_DEVICES') return true
    try {
      const ids = JSON.parse(s.targetDeviceIdsJson || '[]')
      return Array.isArray(ids) && ids.includes(devId)
    } catch {
      return false
    }
  })
})
const enabledBizScheduleCount = computed(() => deviceBizSchedules.value.filter(s => Number(s?.enabled) !== 0).length)

function formatBizTriggerCondition(row) {
  if (row?.conditionOp === 'OUT_OF_RANGE') {
    return `${uiText('高于')} ${row.thresholdX ?? '-'} ${uiText('或低于')} ${row.thresholdY ?? '-'}`
  }
  const op = String(row?.conditionOp || '').toUpperCase()
  const nonNumeric = ['CONTAINS', 'NOT_CONTAINS'].includes(op) || (row?.thresholdValue != null && String(row.thresholdValue).trim() !== '')
  const val = nonNumeric ? row.thresholdValue : row?.thresholdX
  return `${uiText(formatCondition(row?.conditionOp))} ${val ?? '-'}`
}

function resetAdvancedBiz() {
  advancedBizSeq++
  advancedBiz.loading = false
  advancedBiz.loadedKey = ''
  advancedBiz.error = ''
  advancedBiz.triggers = []
  advancedBiz.alarmLogs = []
  advancedBiz.schedules = []
  advancedBiz.routes = []
  advancedBiz.fileTotal = 0
}

async function loadAdvancedBusinessData(force = false) {
  const pid = String(activeDrawerProduct.value?.id || '').trim()
  const devId = activeDrawerDeviceId.value
  if (!pid || !devId) {
    resetAdvancedBiz()
    return
  }
  const key = `${pid}:${devId}`
  if (!force && advancedBiz.loadedKey === key) return
  const session = modelSession
  const seq = ++advancedBizSeq
  advancedBiz.loading = true
  advancedBiz.error = ''
  try {
    const [trigRes, alarmRes, schedRes, routeRes, fileRes] = await Promise.allSettled([
      listIotTriggers(pid, { silentError: true }),
      listIotAlarmLogs(pid, { silentError: true }),
      listIotSchedules(pid, { silentError: true }),
      listIotRoutes(pid, { silentError: true }),
      listIotProductFilesPage(pid, { deviceId: devId, pageNum: 1, pageSize: 1 }, { silentError: true })
    ])
    if (seq !== advancedBizSeq || !modelSessionCurrent(session)) return
    const failed = []
    if (trigRes.status === 'fulfilled') advancedBiz.triggers = Array.isArray(trigRes.value?.data) ? trigRes.value.data : []
    else { advancedBiz.triggers = []; failed.push(uiText('触发器规则')) }
    if (alarmRes.status === 'fulfilled') advancedBiz.alarmLogs = Array.isArray(alarmRes.value?.data) ? alarmRes.value.data : []
    else { advancedBiz.alarmLogs = []; failed.push(uiText('近期告警')) }
    if (schedRes.status === 'fulfilled') advancedBiz.schedules = Array.isArray(schedRes.value?.data) ? schedRes.value.data : []
    else { advancedBiz.schedules = []; failed.push(uiText('定时任务')) }
    if (routeRes.status === 'fulfilled') advancedBiz.routes = Array.isArray(routeRes.value?.data) ? routeRes.value.data : []
    else { advancedBiz.routes = []; failed.push(uiText('转发路由')) }
    if (fileRes.status === 'fulfilled') {
      const fData = fileRes.value?.data
      advancedBiz.fileTotal = Array.isArray(fData) ? fData.length : Number(fData?.total ?? 0)
    } else {
      advancedBiz.fileTotal = 0
      failed.push(uiText('设备文件台账'))
    }
    advancedBiz.loadedKey = failed.length ? '' : key
    advancedBiz.error = failed.length ? `${uiText('部分业务数据加载失败或无权限')}：${failed.join('、')}` : ''
  } finally {
    if (seq === advancedBizSeq) advancedBiz.loading = false
  }
}

function handleAdvancedTabChange(tabKey) {
  advancedActiveTab.value = tabKey
  if (tabKey === 'business') {
    void loadAdvancedBusinessData()
  }
}

function openModelBizConfig() {
  const pid = String(activeDrawerProduct.value?.id || '').trim()
  if (!pid) return
  advancedDrawerVisible.value = false
  detailVisible.value = false
  router.push({ path: `/device-models/${encodeURIComponent(pid)}/edit`, query: { tab: 'biz' } })
}

function handlePanelSelectDevice(targetId) {
  const cleanId = String(targetId || '').trim()
  if (!cleanId || cleanId === detailDevice.value?.deviceId || cleanId === detailParentIotId.value) {
    detailActiveSubId.value = ''
    subRuntimeProfile.value = null
    if (advancedActiveTab.value === 'business') void loadAdvancedBusinessData(true)
    return
  }
  detailActiveSubId.value = cleanId
  subRuntimeProfile.value = null
  void loadSubRuntimeProfile(cleanId, modelSession).then(() => {
    if (advancedActiveTab.value === 'business') void loadAdvancedBusinessData(true)
  })
}

function handlePanelRefresh() {
  if (detailActiveSubId.value) {
    void loadSubRuntimeProfile(detailActiveSubId.value, modelSession).then(() => {
      if (advancedActiveTab.value === 'business') void loadAdvancedBusinessData(true)
    })
    return
  }
  void refreshModelSection(true)
  void loadMainRuntimeProfile(detailDevice.value?.deviceId, modelSession).then(() => {
    if (advancedActiveTab.value === 'business') void loadAdvancedBusinessData(true)
  })
  refreshDetailSubDevices()
}

function handlePanelModelBound(updatedProfile) {
  resetAdvancedBiz()
  if (detailActiveSubId.value) {
    subRuntimeProfile.value = updatedProfile || subRuntimeProfile.value
    void loadSubRuntimeProfile(detailActiveSubId.value, modelSession).then(() => {
      if (advancedActiveTab.value === 'business') void loadAdvancedBusinessData(true)
    })
  } else {
    mainRuntimeProfile.value = updatedProfile || mainRuntimeProfile.value
    void refreshDetailView({ force: true, session: modelSession })
    void loadMainRuntimeProfile(detailDevice.value?.deviceId, modelSession).then(() => {
      if (advancedActiveTab.value === 'business') void loadAdvancedBusinessData(true)
    })
  }
}

function handlePanelUpdated(targetId) {
  if (detailActiveSubId.value && targetId === detailActiveSubId.value) {
    void loadSubRuntimeProfile(detailActiveSubId.value, modelSession)
  } else {
    void loadMainRuntimeProfile(detailDevice.value?.deviceId, modelSession)
    void refreshDetailView({ force: true, session: modelSession })
  }
}

function openAdvancedDrawer(initialTab = 'status') {
  if (!detailDevice.value) return
  detailActiveSubId.value = ''
  subRuntimeProfile.value = null
  advancedInitialTab.value = initialTab
  advancedActiveTab.value = initialTab
  resetAdvancedBiz()
  if (!mainRuntimeProfile.value) {
    void loadMainRuntimeProfile(detailDevice.value.deviceId, modelSession)
  }
  advancedDrawerVisible.value = true
  nextTick(() => {
    advancedPanelRef.value?.setActiveTab?.(initialTab)
    if (initialTab === 'control') {
      advancedPanelRef.value?.setControlSubTab?.('smart')
    }
  })
}

async function handleSmartDeepLink() {
  const targetId = String(route.query?.deviceId || '').trim()
  const openSmart = String(route.query?.openSmart || '') === '1'
  const eventType = String(route.query?.eventType || '').trim()
  if (!targetId || !openSmart) return
  let matched = devices.value.find(d => d.deviceId === targetId)
  if (!matched) {
    try {
      const res = await getMqttDevicePage({ keyword: targetId, pageNum: 1, pageSize: 20 })
      matched = (res?.rows || []).find(d => d.deviceId === targetId)
    } catch { /* fall through */ }
  }
  if (!matched) {
    ElMessage.warning(uiText('未在当前权限目录找到设备 {value0}', { value0: targetId }))
    return
  }
  await openDetail(matched)
  openAdvancedDrawer('control')
  await nextTick()
  advancedPanelRef.value?.setControlSubTab?.('smart')
  await nextTick()
  if (eventType) {
    smartCatalogRef.value?.openEditorForEvent?.(eventType)
  }
  const cleanQuery = { ...route.query }
  delete cleanQuery.openSmart
  delete cleanQuery.eventType
  delete cleanQuery.deviceId
  router.replace({ path: route.path, query: cleanQuery })
}

function openFullDetailPage(targetDeviceId) {
  if (!targetDeviceId) return
  advancedDrawerVisible.value = false
  detailVisible.value = false
  router.push(`/iot-devices/${encodeURIComponent(targetDeviceId)}`)
}

async function handleDetachActiveSub(subDeviceId) {
  const targetId = String(subDeviceId || detailActiveSubId.value || '').trim()
  if (!targetId || detailDetaching.value) return
  try {
    await ElMessageBox.confirm(
      uiText('确认解除该子设备与所属主设备的绑定关系吗？'),
      uiText('解绑确认'),
      { type: 'warning' }
    )
  } catch { return }
  detailDetaching.value = true
  try {
    await detachIotSubDevice(targetId)
    invalidateSubDeviceIndex()
    ElMessage.success(uiText('已解绑子设备'))
    detailActiveSubId.value = ''
    subRuntimeProfile.value = null
    refreshDetailSubDevices()
  } catch (error) {
    ElMessage.error(errorMessage(error, uiText('解绑失败')))
  } finally {
    detailDetaching.value = false
  }
}

async function openDetail(device) {
  const session = ++modelSession
  detailIdentity = captureComputeIdentity()
  modelTasks.value = []; modelTasksError.value = ''; tasksRefreshing = false; snapshotRefreshing = false
  liveModels.value = null
  modelError.value = ''
  modelBusy.value = ''
  modelDeployVisible.value = false
  advancedDrawerVisible.value = false
  advancedActiveTab.value = 'status'
  resetAdvancedBiz()
  detailActiveTab.value = 'main'
  currentDevice.value = device
  detailActiveSubId.value = ''
  detailSubDevices.value = []
  detailParentIotId.value = ''
  mainRuntimeProfile.value = null
  subRuntimeProfile.value = null
  subProfileLoading.value = false
  remoteManagementVisible.value = false
  remoteManagementStatus.value = null
  firmwareDetail.value = null
  detailStreams.value = []
  firmwareVisible.value = false
  detailVisible.value = true
  detailLoading.value = true
  const initialDeviceId = String(device?.deviceId || '').trim()
  detailViewController.open(initialDeviceId)
  const initialDetailViewPromise = initialDeviceId
    ? refreshDetailView({ force: true, session, deviceId: initialDeviceId })
    : Promise.resolve()
  const initialProfilePromise = initialDeviceId
    ? loadMainRuntimeProfile(initialDeviceId, session)
    : Promise.resolve()
  void loadDetailSubDevices(device, session, { force: true })
  try {
    const [streamsResult, detailResult] = await Promise.all([
      device.dataOnly ? Promise.resolve({ data: [] }) : getMqttDeviceStreams(device.id),
      getMqttDeviceDetail(device.id)
    ])
    if (!modelSessionCurrent(session)) return
    detailStreams.value = streamsResult?.data || []
    firmwareDetail.value = detailResult?.data || null
    refreshModelTasks()
    if (!detailDevice.value?.modelReportRevision) refreshModels()
    const resolvedDeviceId = String(detailResult?.data?.device?.deviceId || initialDeviceId).trim()
    const detailViewPromise = resolvedDeviceId && resolvedDeviceId !== initialDeviceId
      ? refreshDetailView({ force: true, session, deviceId: resolvedDeviceId })
      : initialDetailViewPromise
    const profilePromise = resolvedDeviceId && resolvedDeviceId !== initialDeviceId
      ? loadMainRuntimeProfile(resolvedDeviceId, session)
      : initialProfilePromise
    await Promise.all([
      device.dataOnly ? null : loadRemoteManagementStatus(resolvedDeviceId || device.deviceId),
      detailViewPromise,
      profilePromise
    ])
  }
  catch (error) {
    if (!modelSessionCurrent(session)) return
    detailStreams.value = []
    firmwareDetail.value = null
    ElMessage.error(errorMessage(error, uiText('加载设备详情失败')))
  }
  finally { if (session === modelSession) detailLoading.value = false }
}

async function loadRemoteManagementStatus(deviceId = detailDevice.value?.deviceId) {
  const session = modelSession
  const request = ++remoteStatusRequest
  if (!deviceId || !modelSessionCurrent(session)) return
  const isCurrent = () => request === remoteStatusRequest && modelSessionCurrent(session)
  try {
    const result = await getIpcTunnelStatus(deviceId)
    if (!isCurrent()) return
    remoteManagementStatus.value = result?.data || { configured: false, deviceId }
    remoteManagementVisible.value = true
  } catch (error) {
    if (!isCurrent()) return
    remoteManagementStatus.value = null
    remoteManagementVisible.value = false
  }
}

async function issueRemoteManagementEnrollment() {
  const deviceId = detailDevice.value?.deviceId
  if (!deviceId || remoteManagementActionBusy.value) return
  if (remoteManagementStatus.value?.configured) {
    try {
      await ElMessageBox.confirm(
        uiText('重新生成激活码会立即撤销当前 Agent Token 和未过期的浏览器会话。确认继续？'),
        uiText('重新激活远程管理'), { type: 'warning' }
      )
    } catch { return }
  }
  remoteManagementActionBusy.value = true
  try {
    const result = await issueIpcTunnelEnrollment(deviceId)
    enrollmentView.value = result?.data || null
    enrollmentVisible.value = Boolean(enrollmentView.value?.enrollmentCode)
    await loadRemoteManagementStatus(deviceId)
  } catch (error) {
    if (!error?.response) ElMessage.error(errorMessage(error, uiText('生成Agent激活码失败')))
  } finally {
    remoteManagementActionBusy.value = false
  }
}

async function changeRemoteManagementState(state) {
  const deviceId = detailDevice.value?.deviceId
  if (!deviceId || remoteManagementActionBusy.value) return
  if (state === 'REVOKED') {
    try {
      await ElMessageBox.confirm(
        uiText('吊销后当前 Agent Token、隧道和浏览器会话都将失效，恢复时必须重新激活。确认继续？'),
        uiText('吊销远程管理'), { type: 'warning' }
      )
    } catch { return }
  }
  remoteManagementActionBusy.value = true
  try {
    await changeIpcTunnelDesiredState(deviceId, state)
    await loadRemoteManagementStatus(deviceId)
    ElMessage.success(state === 'ENABLED' ? uiText('远程管理已启用') : state === 'DISABLED' ? uiText('远程管理已停用') : uiText('远程管理已吊销'))
  } finally {
    remoteManagementActionBusy.value = false
  }
}

async function reloadFirmwareDetail() {
  if (!currentDevice.value) return
  const session = modelSession
  const result = await getMqttDeviceDetail(currentDevice.value.id)
  if (session === modelSession) {
    firmwareDetail.value = result?.data || null
    void refreshDetailView({ force: true, session })
  }
}

async function openRemoteManagement() {
  const deviceId = detailDevice.value?.deviceId
  if (!deviceId || !remoteManagementReady.value || remoteManagementOpening.value) return
  const targetWindow = window.open('about:blank', '_blank')
  if (!targetWindow) {
    ElMessage.warning(uiText('浏览器已拦截新窗口，请允许本站打开弹窗后重试'))
    return
  }
  targetWindow.opener = null
  targetWindow.document.title = '正在建立安全连接'
  targetWindow.document.body.textContent = '正在建立 IPC 远程管理安全连接…'
  remoteManagementOpening.value = true
  try {
    const result = await createIpcTunnelAccessSession(deviceId)
    const accessUrl = result?.data?.accessUrl
    if (!accessUrl) throw new Error('平台未返回远程管理访问地址')
    targetWindow.location.replace(accessUrl)
  } catch (error) {
    targetWindow.close()
    if (!error?.response) ElMessage.error(errorMessage(error, uiText('创建远程管理会话失败')))
  } finally {
    remoteManagementOpening.value = false
  }
}

async function deployFirmware(candidate) {
  try {
    await ElMessageBox.confirm(
      uiText('确认将设备升级到 RootFS {value0}？升级过程中设备将重启。', { value0: candidate.latestVersion }),
      uiText('固件升级确认'), { type: 'warning' }
    )
  } catch { return }
  deployingFirmware.value = true
  try {
    await deployMqttDeviceFirmware(currentDevice.value.id, candidate.firmwareId)
    ElMessage.success(uiText('OTA 固件升级指令已下发'))
    await reloadFirmwareDetail()
  } catch (error) {
    ElMessage.error(errorMessage(error, uiText('固件升级指令下发失败')))
  } finally { deployingFirmware.value = false }
}

async function cancelLatestTask() {
  const task = firmwareDetail.value?.latestTask
  if (!task) return
  try {
    await ElMessageBox.confirm(
      uiText('终止只会解除 WVP 平台任务锁，不会向设备发送取消指令。请确认设备已经停止升级后再继续。'),
      uiText('终止 OTA 任务'), { type: 'warning' }
    )
  } catch { return }
  cancellingTask.value = true
  try {
    await cancelMqttDeviceFirmwareTask(currentDevice.value.id, task.requestId)
    ElMessage.success(uiText('平台 OTA 任务已终止'))
    await reloadFirmwareDetail()
  } finally { cancellingTask.value = false }
}

function isActiveTask(status) {
  return ['CREATED', 'PUBLISHED', 'ACCEPTED', 'DOWNLOADING', 'VERIFYING', 'INSTALLING', 'REBOOTING'].includes(status)
}

function taskStatusText(status) {
  return ({
    CREATED: uiText('待发布'), PUBLISHED: uiText('已下发'), ACCEPTED: uiText('设备已接收'), DOWNLOADING: uiText('下载中'),
    VERIFYING: uiText('校验中'), INSTALLING: uiText('安装中'), REBOOTING: uiText('重启中'), SUCCESS: uiText('升级成功'),
    FAILED: uiText('升级失败'), CANCELLED: uiText('已终止'), TIMED_OUT: uiText('已超时')
  })[status] || status || '-'
}

async function openPreview(device) {
  if (device?.dataOnly) return
  if (device.online !== true) return ElMessage.warning(uiText('设备离线，不允许播放'))
  currentDevice.value = device
  try {
    const data = (await getMqttDeviceStreams(device.id))?.data || []
    streams.value = data
    if (!data.length) return ElMessage.warning(uiText('设备没有上报可用视频流'))
    const preferred = data.find(item => item.defaultStream) || data[0]
    selectedStreamId.value = preferred.id
    previewVisible.value = true
    await startPreview(preferred.id)
  } catch (error) { ElMessage.error(errorMessage(error, uiText('加载视频源失败'))) }
}

let previewGeneration = 0
let stopPreviewMonitor = () => {}
watch(previewVisible, visible => { if (!visible) releasePreview() })

async function startPreview(streamId) {
  releasePreview()
  if (!streamId || !currentDevice.value) return
  const generation = previewGeneration
  const id = currentDevice.value.id
  previewLoading.value = true
  try {
    const device = (await getMqttDeviceDetail(id))?.data?.device
    if (generation !== previewGeneration || !previewVisible.value) return
    if (device?.online !== true) {
      currentDevice.value.online = false
      previewVisible.value = false
      return ElMessage.warning(uiText('设备离线，不允许播放'))
    }
    stopPreviewMonitor = monitorDevicePreview(async () => (await getMqttDeviceDetail(id))?.data?.device, () => {
      releasePreview()
      previewVisible.value = false
      ElMessage.warning(uiText('设备离线或状态无法确认，已停止播放'))
    })
    const stream = (await createMqttDevicePreview(currentDevice.value.id, streamId))?.data || {}
    if (generation !== previewGeneration || !previewVisible.value) return
    if (stream.playMode === 'cameraRTC' && stream.url) {
      cameraRtcConfig.value = parseCameraRtcConfig(stream.url)
      return
    }
    webrtcUrl.value = location.protocol === 'https:' ? (stream.rtcs || stream.webrtcUrl) : (stream.rtc || stream.webrtcUrl)
    if (!webrtcUrl.value) ElMessage.error(uiText('WVP 未返回可用播放地址'))
  } catch (error) { ElMessage.error(errorMessage(error, uiText('创建预览失败'))) }
  finally { previewLoading.value = false }
}

function releasePreview() {
  previewGeneration += 1
  stopPreviewMonitor()
  previewLoading.value = false
  cameraRtcConfig.value = null
  webrtcUrl.value = ''
}

onMounted(() => {
  loadDevices().then(() => { void handleSmartDeepLink() })
  loadMediaStatus()
})
watch(() => [route.query?.deviceId, route.query?.openSmart, route.query?.eventType], () => {
  if (String(route.query?.openSmart || '') === '1' && route.query?.deviceId) {
    void handleSmartDeepLink()
  }
})
onBeforeUnmount(releasePreview)
onBeforeUnmount(() => { modelSession++; clearInterval(modelPollTimer); detailViewController.reset() })
</script>

<style scoped>
.protocol-page { height: 100%; min-height: 0; box-sizing: border-box; display: flex; flex-direction: column; padding: 12px 8px 12px 16px; }
.device-panel { flex: 1; min-height: 0; display: flex; flex-direction: column; gap: 16px; }
.device-header { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 12px 16px; }
.device-heading { display: flex; align-items: center; gap: 12px; min-width: 0; }
.title { margin: 0; color: #172b4d; font-size: 18px; font-weight: 600; line-height: 26px; white-space: nowrap; }
.media-chip { display: inline-flex; align-items: center; gap: 6px; height: 24px; padding: 0 10px; border-radius: 999px; background: #f2f4f8; color: #64748b; font-size: 12px; font-weight: 500; white-space: nowrap; }
.media-dot { width: 7px; height: 7px; border-radius: 50%; background: currentColor; }
.media-chip.is-success { background: #eaf7f0; color: #1f7a4d; }
.media-chip.is-danger { background: #fdeeee; color: #c93b3b; }
.filters { display: flex; align-items: center; gap: 8px; }
.filters .el-input { width: 280px; }
.filters .el-button { margin: 0; }
.device-stats { display: flex; flex-wrap: wrap; gap: 8px; }
.stat-tile { display: inline-flex; align-items: center; gap: 8px; height: 32px; padding: 0 6px 0 12px; border: 1px solid #e3e8f2; border-radius: 999px; background: #fff; color: #526482; font: inherit; cursor: pointer; transition: border-color 0.2s, background-color 0.2s, color 0.2s; }
.stat-tile:hover { border-color: #b5c8ff; color: var(--el-color-primary); }
.stat-tile:focus-visible { outline: 2px solid var(--el-color-primary); outline-offset: 2px; }
.stat-tile.active { border-color: var(--el-color-primary); background: var(--el-color-primary); color: #fff; }
.stat-label { display: inline-flex; align-items: center; gap: 6px; font-size: 13px; line-height: 20px; }
.stat-dot { width: 7px; height: 7px; border-radius: 50%; background: #2454d6; }
.stat-online .stat-dot { background: #22a06b; }
.stat-offline .stat-dot { background: #98a2b3; }
.stat-tile.active .stat-dot { box-shadow: 0 0 0 2px rgba(255, 255, 255, 0.85); }
.stat-all.active .stat-dot { background: #fff; box-shadow: none; }
.stat-value { min-width: 20px; padding: 0 7px; box-sizing: border-box; border-radius: 999px; background: #f0f3f9; color: #526482; font-size: 12px; font-weight: 600; line-height: 20px; text-align: center; font-variant-numeric: tabular-nums; }
.stat-tile.active .stat-value { background: rgba(255, 255, 255, 0.22); color: #fff; }
@media (prefers-reduced-motion: reduce) { .stat-tile { transition: none; } }
.service-alert { flex: none; }
.device-table-wrap { flex: 1; min-height: 240px; }
.device-table { --el-table-header-bg-color: #f7f8fb; }
.device-table :deep(.el-table__cell) { padding: 10px 0; }
.device-table :deep(th.el-table__cell) { color: #64748b; font-size: 13px; font-weight: 500; }
.device-cell, .stack-cell { display: flex; flex-direction: column; min-width: 0; line-height: 20px; }
.device-name-row { display: flex; align-items: center; gap: 8px; min-width: 0; }
.device-name { min-width: 0; overflow: hidden; color: #172b4d; font-weight: 600; white-space: nowrap; text-overflow: ellipsis; }
.device-id { margin-top: 2px; color: #8a93a6; font-family: ui-monospace, SFMono-Regular, Consolas, monospace; font-size: 12px; line-height: 18px; overflow-wrap: anywhere; }
.sub-text { color: #8a93a6; font-size: 12px; line-height: 18px; }
.nowrap-cell > span { white-space: nowrap; }
.clamp-text { display: -webkit-box; overflow: hidden; -webkit-box-orient: vertical; -webkit-line-clamp: 2; line-height: 20px; }
.mono { font-variant-numeric: tabular-nums; }
.online-status { flex: none; display: inline-flex; align-items: center; height: 20px; padding: 0 8px; border-radius: 999px; font-size: 12px; font-weight: 500; line-height: 20px; white-space: nowrap; }
.online-status.is-online { background: #eaf7f0; color: #1f7a4d; }
.online-status.is-offline { background: #f2f4f8; color: #7a8399; }
.status-dot { display: inline-block; width: 7px; height: 7px; margin-right: 6px; border-radius: 50%; background: currentColor; }
.online-status.is-online .status-dot { background: #22a06b; box-shadow: 0 0 0 3px rgba(34, 160, 107, 0.16); }
/* One action style for all five entries (local links and shared components alike):
   same size, same padding, same soft hover chip, no button chrome. */
.device-actions { display: flex; align-items: center; flex-wrap: wrap; gap: 2px; }
.device-actions :deep(.recording-actions) { display: inline-flex; gap: 2px; }
.device-actions :deep(.el-button.el-button) { height: 26px; margin: 0; padding: 0 6px; border: 0; border-radius: 6px; background: transparent; box-shadow: none; color: var(--el-color-primary); font-size: 14px; font-weight: 500; transform: none; }
.device-actions :deep(.el-button.el-button:not(.is-disabled):hover),
.device-actions :deep(.el-button.el-button:not(.is-disabled):focus-visible) { background: #eef3ff; color: var(--el-color-primary); }
.device-actions :deep(.el-button.el-button.is-disabled) { background: transparent; color: var(--el-text-color-placeholder); }
.firmware-alert { margin-top: 14px; }
.pagination { flex: none; display: flex; justify-content: flex-end; padding-top: 4px; }
.stream-bar { display: flex; align-items: center; justify-content: flex-start; gap: 12px; margin-bottom: 12px; }
.stream-bar .el-select { width: 360px; }
.player { min-height: 480px; background: #000; display: flex; align-items: center; justify-content: center; }
.player :deep(#webRtcPlayerBox), .player :deep(#rtcPlayer) { width: 100%; max-height: 520px; }
.camera-rtc-player { width: 100%; height: 480px; }
.model-heading { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.model-heading-title { display: flex; flex: 1; min-width: 0; align-items: center; flex-wrap: wrap; gap: 10px; }
.vls-model-actions { display: inline-flex; align-items: center; gap: 8px; flex-shrink: 0; }
.vls-clean-dialog-header { display: flex; align-items: center; justify-content: space-between; gap: 16px; width: 100%; padding-right: 28px; box-sizing: border-box; }
.vls-advanced-trigger-btn { display: inline-flex; align-items: center; gap: 6px; height: 30px; padding: 0 13px; border-radius: 999px; border: 1px solid #bfdbfe; background: #eff5ff; color: #2468f2; font-size: 13px; font-weight: 500; cursor: pointer; transition: background-color 0.15s ease, border-color 0.15s ease; }
.vls-advanced-trigger-btn:hover { background: #dbeafe; border-color: #93c5fd; }
.vls-clean-detail-body { min-height: 200px; }
.vls-clean-section { display: flex; flex-direction: column; gap: 8px; margin-top: 14px; }
.vls-clean-heading { margin: 0; font-size: 14px; font-weight: 600; color: #172b4d; }
.vls-clean-table { --el-table-header-bg-color: #f7f8fb; }
.vls-clean-table :deep(th.el-table__cell) { color: #64748b; font-size: 13px; font-weight: 500; height: 34px; padding: 5px 0; }
.vls-clean-table :deep(td.el-table__cell) { padding: 6px 0; }
.vls-inline-online { display: inline-flex; align-items: center; gap: 6px; font-weight: 500; }
.vls-inline-online-dot { width: 7px; height: 7px; border-radius: 50%; background: #94a3b8; }
.vls-inline-online.is-online { color: #1f7a4d; }
.vls-inline-online.is-online .vls-inline-online-dot { background: #22a06b; }
.vls-inline-online.is-offline { color: #64748b; }
.vls-adv-header { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.vls-adv-title { font-size: 16px; font-weight: 600; color: #172b4d; line-height: 22px; }
.vls-adv-subtitle { font-size: 12.5px; color: #64748b; font-family: ui-monospace, SFMono-Regular, Consolas, monospace; }
.vls-adv-body { flex: 1; min-height: 0; height: 100%; display: flex; flex-direction: column; overflow: hidden; padding: 0; }
.vls-adv-biz-empty { padding: 28px 0; }
.vls-adv-biz-stack { display: flex; flex-direction: column; gap: 18px; }
.vls-adv-biz-toolbar { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 10px; }
.vls-adv-biz-title-wrap { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; }
.vls-adv-biz-title { margin: 0; font-size: 15px; font-weight: 600; color: #0f172a; line-height: 22px; }
.vls-adv-biz-chip { display: inline-flex; align-items: center; height: 22px; padding: 0 8px; border-radius: 6px; background: #f1f5f9; color: #475569; font-size: 11.5px; font-weight: 500; font-variant-numeric: tabular-nums; }
.vls-adv-biz-actions { display: inline-flex; align-items: center; gap: 8px; }
.vls-adv-btn-ghost, .vls-adv-btn-primary { display: inline-flex; align-items: center; justify-content: center; gap: 6px; height: 32px; padding: 0 12px; border-radius: 8px; font-size: 12.5px; font-weight: 500; cursor: pointer; white-space: nowrap; transition: all 0.14s ease; }
.vls-adv-btn-ghost { border: 1px solid #e2e8f0; background: #ffffff; color: #334155; }
.vls-adv-btn-ghost:hover:not(:disabled) { background: #f8fafc; border-color: #cbd5e1; color: #0f172a; }
.vls-adv-btn-ghost:disabled { opacity: 0.55; cursor: not-allowed; }
.vls-adv-btn-primary { border: 1px solid #2468f2; background: #2468f2; color: #ffffff; }
.vls-adv-btn-primary:hover { background: #1d4ed8; border-color: #1d4ed8; }
.vls-spin { animation: vls-adv-rotate 0.85s linear infinite; }
@keyframes vls-adv-rotate { from { transform: rotate(0deg); } to { transform: rotate(360deg); } }
.vls-adv-biz-alert-row { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.vls-adv-biz-kpis { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); border: 1px solid #e6ecf5; border-radius: 10px; background: #fafbfd; overflow: hidden; }
.vls-adv-kpi-card { display: flex; flex-direction: column; gap: 3px; padding: 12px 16px; min-width: 0; }
.vls-adv-kpi-card:not(:first-child) { border-left: 1px solid #eaeff6; }
.vls-adv-kpi-label { font-size: 11.5px; font-weight: 500; color: #64748b; }
.vls-adv-kpi-val { font-size: 20px; font-weight: 600; color: #0f172a; font-variant-numeric: tabular-nums; line-height: 26px; }
.vls-adv-biz-section { display: flex; flex-direction: column; gap: 8px; }
.vls-adv-biz-subheading { font-size: 13px; font-weight: 600; color: #1e293b; }
.udd-outline-btn.el-button { height: 32px; padding: 0 12px; border-radius: 8px; border-color: #e2e8f0; color: #334155; }
:global(.el-dialog.vls-clean-detail-dialog) { width: min(1020px, 92vw) !important; max-width: 92vw; border-radius: 12px; }
:global(.el-dialog.vls-clean-detail-dialog .el-dialog__header) { padding: 14px 22px 10px; margin-right: 0; border-bottom: 1px solid #eef2f7; }
:global(.el-dialog.vls-clean-detail-dialog .el-dialog__body) { max-height: calc(92vh - 64px); overflow-y: auto; padding: 12px 22px 18px; }
:global(.el-dialog.vls-clean-detail-dialog .device-detail-descriptions .el-descriptions__cell) { padding: 7px 12px !important; }
:global(.el-drawer.vls-advanced-drawer) { padding: 0 !important; }
:global(.el-drawer.vls-advanced-drawer .el-drawer__body) { padding: 0; overflow: hidden; display: flex; flex-direction: column; height: 100%; background: #ffffff; }
@media (max-width: 960px) { .vls-adv-biz-kpis { grid-template-columns: repeat(2, minmax(0, 1fr)); } .vls-adv-kpi-card:nth-child(3) { border-left: 0; border-top: 1px solid #eaeff6; } .vls-adv-kpi-card:nth-child(4) { border-top: 1px solid #eaeff6; } }
.tooltip-anchor { display: inline-flex; }
.model-exec-card { display: flex; flex-direction: column; gap: 8px; padding: 10px 14px; border-radius: 8px; border: 1px solid #dbe4f2; background: #f8fafc; }
.model-exec-card.is-running { border-color: #bfd7ff; background: #f2f7ff; }
.model-exec-card.is-success { border-color: #bbf0d2; background: #effbf4; }
.model-exec-card.is-danger { border-color: #fecdd3; background: #fff5f6; }
.model-exec-card.is-warning { border-color: #fde68a; background: #fffbeb; }
.model-exec-head { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; min-width: 0; }
.model-exec-name { font-size: 13px; font-weight: 600; color: #172b4d; overflow-wrap: anywhere; }
.model-exec-time { margin-inline-start: auto; font-size: 12px; color: #64748b; font-variant-numeric: tabular-nums; }
.model-exec-close { margin-left: 4px; padding: 0 4px; font-size: 16px; line-height: 1; color: #64748b; }
.model-exec-detail { margin: 0; font-size: 12.5px; line-height: 18px; color: #475569; overflow-wrap: anywhere; }
.model-exec-lock-hint { color: #2468f2; }
.model-stepper { display: flex; align-items: center; gap: 6px; overflow-x: auto; padding: 2px 0; }
.model-step { display: inline-flex; align-items: center; gap: 6px; flex: 1; min-width: max-content; color: #94a3b8; font-size: 12px; }
.model-step:last-child { flex: 0 0 auto; }
.model-step-dot { width: 18px; height: 18px; border-radius: 50%; display: inline-flex; align-items: center; justify-content: center; font-size: 11px; font-weight: 600; background: #e2e8f0; color: #64748b; flex-shrink: 0; }
.model-step-line { flex: 1; min-width: 14px; height: 2px; border-radius: 2px; background: #e2e8f0; }
.model-step.is-done { color: #1e40af; }
.model-step.is-done .model-step-dot { background: #2468f2; color: #fff; }
.model-step.is-done .model-step-line { background: #2468f2; }
.model-step.is-current { color: #1d4ed8; font-weight: 600; }
.model-step.is-current .model-step-dot { background: #fff; color: #2468f2; border: 2px solid #2468f2; box-shadow: 0 0 0 3px rgba(36, 104, 242, 0.16); }
.pill-pulse-dot { width: 6px; height: 6px; border-radius: 50%; background: currentColor; flex-shrink: 0; animation: vls-status-pulse 1.6s ease-in-out infinite; }
:deep(.vls-clean-table .is-deleting-row) { background: #fff5f6 !important; color: #9f1239; }
@keyframes vls-status-pulse { 0%, 100% { opacity: 1; transform: scale(1); } 50% { opacity: 0.45; transform: scale(0.8); } }
@media (prefers-reduced-motion: reduce) { .pill-pulse-dot { animation: none; } }
.firmware-version-actions { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; }
.remote-management-entry { display: flex; align-items: center; gap: 16px; width: 100%; }
.remote-management-toolbar { display: flex; flex-shrink: 0; align-items: center; gap: 16px; }
.remote-management-status { display: inline-flex; align-items: center; gap: 6px; color: var(--el-text-color-secondary); font-size: 13px; line-height: 22px; }
.remote-management-status.is-ready { color: var(--el-color-success); }
.remote-management-status.is-warning { color: var(--el-color-warning-dark-2); }
.remote-management-status-dot { flex-shrink: 0; width: 6px; height: 6px; border-radius: 50%; background: currentColor; }
.remote-management-actions { display: flex; align-items: center; gap: 20px; }
.remote-management-status + .remote-management-actions { padding-inline-start: 16px; border-inline-start: 1px solid var(--el-border-color-lighter); }
/* Global dialog hover rules add button chrome even to links; keep these actions text-only. */
.remote-management-entry .remote-management-actions > .el-button.is-link { margin: 0; padding: 2px 0; border: 0 !important; background: transparent !important; box-shadow: none !important; font-weight: 400; }
.remote-management-actions > .el-button.is-link:not(.is-disabled):hover { text-decoration: underline; text-underline-offset: 3px; }
.remote-management-note { flex: 1; width: 0; min-width: 0; color: var(--el-text-color-secondary); font-size: 12px; line-height: 18px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.enrollment-details { margin-top: 16px; }
.snapshot-note { color: #909399; font-size: 12px; }
.detail-device-tabs { margin: -8px 0 14px; }
.detail-device-tabs :deep(.el-tabs__header) { margin: 0; }
.detail-device-tabs :deep(.el-tabs__content) { display: none; }
.device-detail-descriptions :deep(.el-descriptions__table) { width: 100%; }
.device-detail-descriptions :deep(.el-descriptions__label) { width: 140px; min-width: 112px; word-break: break-word; }
.device-detail-descriptions :deep(.el-descriptions__content) { min-width: 0; overflow-wrap: anywhere; word-break: break-word; }
.detail-prop-value { display: inline-block; max-width: 100%; overflow-wrap: anywhere; word-break: break-word; white-space: pre-wrap; vertical-align: top; }
.detail-prop-value.is-long { display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 3; overflow: hidden; }
.detail-prop-value.is-missing { color: var(--el-text-color-secondary); }
.detail-prop-value.is-structured { font-family: ui-monospace, SFMono-Regular, Consolas, monospace; font-size: 12px; line-height: 18px; }
.detail-prop-tooltip-content { max-height: 260px; overflow: auto; white-space: pre-wrap; overflow-wrap: anywhere; word-break: break-word; font-size: 12px; line-height: 18px; }
h4 { margin: 18px 0 10px; }
@media (max-width: 1440px) { .device-detail-descriptions :deep(.el-descriptions__label) { width: 128px; } }
@media (max-width: 1200px) { .filters { width: 100%; } .filters .el-input { flex: 1; width: auto; } }
</style>
