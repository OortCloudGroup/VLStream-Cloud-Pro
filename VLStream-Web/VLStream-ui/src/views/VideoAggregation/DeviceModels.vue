<template>
  <div class="pro-page">
    <div class="pro-surface">
      <div class="pro-toolbar">
        <div class="pro-toolbar-left">
          <el-button class="pro-btn-primary" @click="openCreateDialog">
            <el-icon><Plus /></el-icon>
            <span>{{ $tp('新建模型') }}</span>
          </el-button>

          <div class="pro-pill-group">
            <button type="button" class="pro-pill-item" @click="templateLibrary.open()">
              <el-icon><Grid /></el-icon>
              <span>{{ $tp('开发广场的物模型库') }}</span>
            </button>
            <span class="pro-pill-divider" />
            <button
              type="button"
              class="pro-pill-item"
              :disabled="!selectedRows.length || batchDeleting"
              @click="handleBatchDelete"
            >
              <el-icon><Delete /></el-icon>
              <span>{{ $tp('删除') }}</span>
            </button>
          </div>

          <el-select
            v-model="nodeTypeFilter"
            clearable
            :placeholder="$tp('节点类型')"
            style="width: 140px"
            @change="handleFilterChange"
          >
            <el-option :label="$tp('联网主设备')" value="DIRECT" />
            <el-option :label="$tp('网关主设备')" value="GATEWAY" />
          </el-select>
        </div>

        <div class="pro-toolbar-right">
          <el-tooltip
            v-if="telemetryStore"
            placement="bottom"
            :content="`${$tp('存储模式')}: ${telemetryStore.activeMode || 'mysql'}${telemetryStore.fallbackActive ? '（已降级回退 MySQL）' : ''} · ${$tp('数据库')}: ${telemetryStore.database || 'MySQL'}${telemetryStore.lastError ? ' · ' + telemetryStore.lastError : ''}`"
          >
            <span class="pro-status-pill" :class="telemetryBadgeTone">
              <span class="engine-dot" :class="{ 'is-live': telemetryStore.tdengineHealthy && !telemetryStore.fallbackActive && String(telemetryStore.activeMode || '').toLowerCase() !== 'mysql' }" />
              {{ telemetryBadgeText }}
            </span>
          </el-tooltip>
          <el-input
            v-model="keyword"
            class="pro-search-pill"
            clearable
            :placeholder="$tp('搜索模型名称 / ProductKey')"
            @keyup.enter="handleFilterChange"
            @clear="handleFilterChange"
          >
            <template #prefix>
              <el-icon><Search /></el-icon>
            </template>
          </el-input>
          <el-button class="pro-icon-btn" :title="$tp('刷新')" @click="loadProducts">
            <el-icon><RefreshRight /></el-icon>
          </el-button>
        </div>
      </div>

      <el-table
        ref="productsTableRef"
        v-loading="loading"
        :data="pagedProducts"
        :row-key="row => row?.product?.id"
        class="pro-table"
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="46" />
        <el-table-column type="index" :label="$tp('序号')" width="68" :index="rowIndex" />
        <el-table-column :label="$tp('模型图标')" width="96" align="center">
          <template #default="{ row }">
            <div class="pro-circular-icon">
              <img
                v-if="isImageUrl(row.product?.iconUrl)"
                :src="resolveMediaSrc(row.product.iconUrl)"
                :alt="row.product?.name || 'model'"
              />
              <el-icon v-else :size="18">
                <component :is="resolveModelIcon(row.product)" />
              </el-icon>
            </div>
          </template>
        </el-table-column>

        <el-table-column :label="$tp('设备模型名称')" min-width="240">
          <template #default="{ row }">
            <div class="pro-two-line">
              <div class="model-name-row">
                <el-button link type="primary" class="model-link-btn" @click="goEditor(row.product.id)">
                  {{ row.product.name }}
                </el-button>
                <span class="pro-status-pill" :class="row.product.publishedVersion > 0 ? 'is-green' : 'is-gray'">
                  {{ row.product.publishedVersion > 0 ? `v${row.product.publishedVersion}` : $tp('草稿') }}
                </span>
              </div>
              <span class="pro-sub-text" :title="row.product.productKey">
                {{ $tp(formatNodeType(row.product.nodeType)) }} · {{ $tp(formatProtocol(row.product.protocolType)) }}
              </span>
            </div>
          </template>
        </el-table-column>

        <el-table-column :label="$tp('设备数')" width="110" align="center">
          <template #default="{ row }">
            <el-button link type="primary" class="count-link-btn" @click="openDeviceDrawer(row.product)">
              {{ row.deviceCount || 0 }}
            </el-button>
          </template>
        </el-table-column>

        <el-table-column :label="$tp('备注')" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ row.product.description || '-' }}</template>
        </el-table-column>

        <el-table-column :label="$tp('创作者')" width="120">
          <template #default="{ row }">{{ row.product.createBy || 'system' }}</template>
        </el-table-column>

        <el-table-column :label="$tp('创建时间')" width="160">
          <template #default="{ row }">{{ formatTime(row.product.createTime) }}</template>
        </el-table-column>

        <el-table-column :label="$tp('操作')" width="250" align="right" fixed="right">
          <template #default="{ row }">
            <div class="pro-row-actions">
              <el-button
                link
                type="primary"
                size="small"
                :loading="Boolean(savingTemplateIds[row.product.id])"
                :disabled="Boolean(savingTemplateIds[row.product.id])"
                @click="handleSaveAsTemplate(row.product)"
              >
                {{ $tp('另存为物模型库模板') }}
              </el-button>
              <el-button link type="primary" :title="$tp('编辑')" @click="goEditor(row.product.id)">
                <el-icon><EditPen /></el-icon>
              </el-button>
              <el-button link type="primary" :title="$tp('设备台账')" @click="openDeviceDrawer(row.product)">
                <el-icon><Monitor /></el-icon>
              </el-button>
              <el-button
                link
                type="danger"
                :title="$tp('删除')"
                :loading="Boolean(deletingProductIds[row.product.id])"
                :disabled="Boolean(deletingProductIds[row.product.id]) || batchDeleting"
                @click="handleDelete(row.product)"
              >
                <el-icon><Delete /></el-icon>
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="pro-pagination">
        <span class="pro-pagination-total">{{ $tp('共') }} {{ products.length }} {{ $tp('条') }}</span>
        <el-pagination
          v-model:current-page="currentPage"
          v-model:page-size="pageSize"
          :page-sizes="[10, 20, 50]"
          :total="products.length"
          background
          layout="prev, pager, next, sizes"
        />
      </div>
    </div>

    <!-- Create Product Dialog (Option A: MasterGo Minimalist 2-field default + collapsible Advanced + Template Library mode) -->
    <el-dialog
      v-model="createDialog.visible"
      :title="$tp('新建模型')"
      :width="createDialog.mode === 'template' ? 'min(1060px, 94vw)' : 'min(560px, 92vw)'"
      class="pro-dialog"
      align-center
      append-to-body
      destroy-on-close
      :close-on-click-modal="!createDialogBusy"
      :close-on-press-escape="!createDialogBusy"
      :show-close="!createDialogBusy"
      @close="onCreateDialogClose"
    >
      <div class="create-model-mode-bar">
        <div class="pro-pill-group">
          <button
            type="button"
            class="pro-pill-item"
            :class="{ 'is-active-filter': createDialog.mode === 'blank' }"
            :disabled="createDialogBusy"
            @click="switchCreateDialogMode('blank')"
          >
            {{ $tp('空白新建') }}
          </button>
          <span class="pro-pill-divider" />
          <button
            type="button"
            class="pro-pill-item"
            :class="{ 'is-active-filter': createDialog.mode === 'template' }"
            :disabled="createDialogBusy"
            @click="switchCreateDialogMode('template')"
          >
            {{ $tp('基于已有模板创建') }}
          </button>
        </div>
      </div>

      <el-form v-if="createDialog.mode === 'blank'" label-width="110px">
        <el-form-item :label="$tp('模型名称')" required>
          <el-input v-model="createDialog.form.name" :placeholder="$tp('请输入设备模型名称')" />
        </el-form-item>
        <el-form-item :label="$tp('描述')">
          <div class="pro-ai-field-wrap">
            <div class="pro-ai-field-main">
              <el-input
                v-model="createDialog.form.description"
                type="textarea"
                :rows="5"
                maxlength="200"
                show-word-limit
                :placeholder="$tp('请输入模型描述')"
              />
            </div>
            <button
              type="button"
              class="pro-ai-btn"
              :disabled="createDialog.aiGenerating || createDialog.saving"
              :title="$tp('点击使用 OortCloud AI 一键生成描述')"
              @click="handleGenerateCreateDescription"
            >
              <el-icon v-if="createDialog.aiGenerating" class="is-loading"><Loading /></el-icon>
              <oort-svg-icon v-else width="14" height="14" name="ai" />
              <span>{{ createDialog.aiGenerating ? $tp('生成中') : 'AI' }}</span>
            </button>
          </div>
          <div class="pro-phrase-bar">
            <CommonExpressions :content="createDialog.form.description" @selectContent="onSelectCreatePhrase" />
          </div>
        </el-form-item>

        <button
          type="button"
          class="pro-advanced-toggle"
          @click="createDialog.showAdvanced = !createDialog.showAdvanced"
        >
          <el-icon><component :is="createDialog.showAdvanced ? ArrowDown : ArrowRight" /></el-icon>
          <span>{{ $tp('更多配置') }}</span>
          <span class="pro-advanced-summary">
            ({{ $tp(formatNodeType(createDialog.form.nodeType)) }} · {{ $tp(formatProtocol(createDialog.form.protocolType)) }} · {{ createDialog.selectedTraits.length }} {{ $tp('项预置能力') }})
          </span>
        </button>

        <div v-show="createDialog.showAdvanced" class="pro-advanced-box">
          <el-form-item :label="$tp('节点类型')">
            <el-select v-model="createDialog.form.nodeType" style="width: 100%" @change="changeNodeType">
              <el-option :label="$tp('联网主设备')" value="DIRECT" />
              <el-option :label="$tp('网关主设备')" value="GATEWAY" />
            </el-select>
          </el-form-item>
          <el-alert :title="$tp(nodeGuidance[createDialog.form.nodeType])" type="info" :closable="false" />
          <div class="sub-device-entry-hint">
            {{ $tp('串口传感器、电量仪、漏水等子设备无需单独创建，请在主设备编辑页点击「+ 添加子设备」从子设备模板库选用或新建。') }}
          </div>
          <el-form-item :label="$tp('接入协议')">
            <el-select v-model="createDialog.form.protocolType" style="width: 100%">
              <el-option
                v-for="opt in createProtocols"
                :key="opt.value"
                :label="$tp(opt.label)"
                :value="opt.value"
              />
            </el-select>
          </el-form-item>
          <el-form-item :label="$tp('预置能力模板')">
            <el-checkbox-group v-model="createDialog.selectedTraits">
              <el-checkbox v-for="t in traitOptions" :key="t.traitCode" :value="t.traitCode">
                {{ t.name }}
              </el-checkbox>
            </el-checkbox-group>
          </el-form-item>
        </div>
      </el-form>
      <IotTemplateLibraryPanel
        v-else
        ref="createTemplatePanelRef"
        node-scope="MAIN"
        compact
        @created="onCreateDialogTemplateCreated"
        @busy-change="createDialog.templateBusy = $event"
      />
      <template #footer>
        <el-button class="pro-btn-cancel" :disabled="createDialogBusy" @click="createDialog.visible = false">
          {{ createDialog.mode === 'template' ? $tp('关闭') : $tp('取消') }}
        </el-button>
        <el-button
          v-if="createDialog.mode === 'blank'"
          class="pro-btn-confirm"
          :loading="createDialog.saving"
          :disabled="createDialogBusy"
          @click="submitCreate"
        >
          {{ $tp('确定') }}
        </el-button>
      </template>
    </el-dialog>

    <IotTemplateLibrary ref="templateLibrary" node-scope="MAIN" @created="onCreatedFromTemplate" />

    <!-- Device Instance Ledger Drawer -->
    <el-drawer
      v-model="deviceDrawer.visible"
      :title="`${deviceDrawer.product?.name || ''} · ${$tp('统一设备台账')}`"
      size="68%"
      class="pro-drawer"
      @close="onDeviceDrawerClose"
    >
      <div class="pro-toolbar">
        <div class="pro-toolbar-left" style="flex-wrap: wrap; gap: 8px;">
          <el-button class="pro-btn-primary" @click="openRegisterDevice()">
            <el-icon><Plus /></el-icon>
            <span>{{ $tp('注册设备') }}</span>
          </el-button>
          <el-button
            v-if="deviceDrawer.product?.nodeType !== 'SUB_DEVICE'"
            class="pro-btn-soft"
            @click="openCameraImportDialog"
          >
            <el-icon><VideoCamera /></el-icon>
            <span>{{ $tp('导入已有摄像机') }}</span>
          </el-button>
        </div>
        <div class="pro-toolbar-right">
          <el-button class="pro-icon-btn" :title="$tp('刷新')" @click="loadDrawerDevices">
            <el-icon><RefreshRight /></el-icon>
          </el-button>
        </div>
      </div>

      <el-table v-loading="deviceDrawer.loading" :data="deviceDrawer.devices" class="pro-table">
        <el-table-column prop="deviceName" :label="$tp('设备名称')" min-width="150" />
        <el-table-column prop="deviceId" :label="$tp('设备编号')" min-width="160" show-overflow-tooltip />
        <el-table-column prop="onlineStatus" :label="$tp('在线状态')" width="110">
          <template #default="{ row }">
            <span class="pro-status-pill" :class="row.onlineStatus === 'ONLINE' ? 'is-green' : 'is-gray'">
              {{ $tp(formatOnlineStatus(row.onlineStatus)) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="parentGatewayDeviceId" :label="$tp('所属主设备')" width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.parentGatewayDeviceId || '-' }}</template>
        </el-table-column>
        <el-table-column :label="$tp('操作')" :width="deviceDrawer.product?.nodeType !== 'SUB_DEVICE' ? 305 : 240" align="right">
          <template #default="{ row }">
            <div class="pro-row-actions">
              <el-button v-if="deviceDrawer.product?.nodeType !== 'SUB_DEVICE'" link type="primary" @click="openSubManager(row)">{{ $tp('子设备') }}</el-button>
              <el-button link type="primary" size="small" @click="goDeviceDetail(row.deviceId)">
                {{ $tp('详情面板') }}
              </el-button>
              <el-button link type="warning" size="small" @click="handleRotateDeviceCredentials(row)">
                {{ $tp('重置凭据') }}
              </el-button>
              <el-button
                link
                type="danger"
                size="small"
                :loading="Boolean(deletingDeviceIds[row.deviceId])"
                :disabled="Boolean(deletingDeviceIds[row.deviceId])"
                @click="handleDeleteDevice(row.deviceId)"
              >
                {{ $tp('删除') }}
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <el-dialog
        v-model="deviceDrawer.registerVisible"
        :title="$tp('注册统一设备')"
        width="min(480px, 92vw)"
        class="pro-dialog"
        append-to-body
        :close-on-click-modal="!deviceDrawer.saving"
        :close-on-press-escape="!deviceDrawer.saving"
        :show-close="!deviceDrawer.saving"
      >
        <el-form label-width="115px">
          <el-form-item :label="$tp('设备名称')" required>
            <el-input v-model="deviceDrawer.form.deviceName" />
          </el-form-item>
          <el-form-item :label="$tp('设备ID (可选)')">
            <el-input v-model="deviceDrawer.form.deviceId" :placeholder="$tp('留空将自动生成唯一 deviceId')" />
          </el-form-item>
          <el-form-item v-if="deviceDrawer.product?.nodeType === 'SUB_DEVICE'" :label="$tp('所属主设备')">
            <el-select v-model="deviceDrawer.form.parentGatewayDeviceId" clearable filterable style="width: 100%">
              <el-option
                v-for="gw in gatewayOptions"
                :key="gw.deviceId"
                :label="`${gw.deviceName} (${gw.deviceId}) · ${$tp(formatNodeType(gw.nodeType))}`"
                :value="gw.deviceId"
              />
            </el-select>
          </el-form-item>
          <el-form-item :label="$tp('安装位置')">
            <el-input v-model="deviceDrawer.form.address" />
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button class="pro-btn-cancel" :disabled="deviceDrawer.saving" @click="deviceDrawer.registerVisible = false">{{ $tp('取消') }}</el-button>
          <el-button class="pro-btn-confirm" :loading="deviceDrawer.saving" :disabled="deviceDrawer.saving" @click="submitRegisterDevice">{{ $tp('确认注册') }}</el-button>
        </template>
      </el-dialog>
    </el-drawer>

    <SubDeviceManagerDrawer
      v-model="subManager.visible"
      :parent-device="subManager.parentDevice"
      @changed="handleSubDevicesChanged"
    />

    <!-- Selective Camera Import Picker Dialog (Single or Multi-Select) -->
    <el-dialog
      v-model="cameraImportDialog.visible"
      :title="`${$tp('导入已有摄像机')} · ${deviceDrawer.product?.name || ''}`"
      width="min(920px, 95vw)"
      class="pro-dialog"
      align-center
      append-to-body
      destroy-on-close
      :close-on-click-modal="!cameraImportDialog.submitting"
      :close-on-press-escape="!cameraImportDialog.submitting"
      :show-close="!cameraImportDialog.submitting"
      @close="onCameraImportDialogClose"
    >
      <div class="camera-import-toolbar">
        <div class="camera-import-filters">
          <el-select
            v-model="cameraImportDialog.protocol"
            style="width: 150px"
            :disabled="cameraImportDialog.submitting"
            @change="onCameraProtocolChange"
          >
            <el-option :label="$tp('全部协议')" value="ALL" />
            <el-option label="VLStream" value="VLSTREAM" />
            <el-option :label="$tp('国标 GB28181')" value="GB28181" />
            <el-option label="RTSP" value="RTSP" />
            <el-option label="ONVIF" value="ONVIF" />
            <el-option label="ISUP" value="ISUP" />
            <el-option label="EHome" value="EHOME" />
            <el-option :label="$tp('自定义')" value="CUSTOM" />
          </el-select>
          <el-input
            v-model="cameraImportDialog.keyword"
            class="pro-search-pill"
            clearable
            style="width: min(240px, 100%)"
            :placeholder="$tp('搜索摄像机名称 / 编号')"
          >
            <template #prefix>
              <el-icon><Search /></el-icon>
            </template>
          </el-input>
          <el-button
            class="pro-icon-btn"
            :loading="cameraImportDialog.loading"
            :disabled="cameraImportDialog.submitting"
            :title="$tp('刷新')"
            @click="loadCameraCandidates()"
          >
            <el-icon><RefreshRight /></el-icon>
          </el-button>
        </div>

        <div class="camera-import-summary">
          <span class="pro-status-pill is-blue">
            {{ $tp('已选') }} {{ cameraImportDialog.selected.length }} {{ $tp('台') }}
          </span>
          <span v-if="migratingSelection.length > 0" class="pro-status-pill is-amber">
            {{ $tp('含') }} {{ migratingSelection.length }} {{ $tp('台迁移') }}
          </span>
        </div>
      </div>

      <el-alert
        v-if="cameraImportDialog.loadError"
        :title="cameraImportDialog.loadError"
        type="error"
        :closable="false"
        show-icon
        class="camera-import-alert"
      />

      <el-alert
        v-if="cameraImportDialog.warnings.length"
        :title="cameraImportDialog.warnings.length === 1 ? cameraImportDialog.warnings[0] : `${$tp('后台告警')} (${cameraImportDialog.warnings.length})`"
        type="warning"
        :closable="false"
        show-icon
        class="camera-import-alert"
      >
        <ul v-if="cameraImportDialog.warnings.length > 1" class="camera-import-alert-list">
          <li v-for="(warning, idx) in cameraImportDialog.warnings" :key="`cam-warn-${idx}`">{{ warning }}</li>
        </ul>
      </el-alert>

      <el-alert
        v-if="cameraImportDialog.importFeedback"
        :title="cameraImportDialog.importFeedback.title"
        :type="cameraImportDialog.importFeedback.type"
        show-icon
        class="camera-import-alert"
        @close="cameraImportDialog.importFeedback = null"
      >
        <ul v-if="cameraImportDialog.importFeedback.details?.length" class="camera-import-alert-list">
          <li v-for="(detail, idx) in cameraImportDialog.importFeedback.details" :key="`cam-detail-${idx}`">{{ detail }}</li>
        </ul>
      </el-alert>

      <el-table
        ref="cameraImportTableRef"
        v-loading="cameraImportDialog.loading"
        :data="filteredCameraCandidates"
        row-key="deviceId"
        max-height="var(--camera-table-max-height)"
        class="pro-table camera-import-table"
        @selection-change="onCameraSelectionChange"
      >
        <el-table-column type="selection" width="48" :selectable="row => !row.alreadyInTarget" :reserve-selection="true" />
        <el-table-column :label="$tp('摄像机名称 / 编号')" min-width="230" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="pro-two-line">
              <strong class="pro-primary-text">{{ row.deviceName || row.deviceId }}</strong>
              <span class="pro-sub-text">{{ row.deviceId }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column :label="$tp('协议')" width="115">
          <template #default="{ row }">
            <span class="pro-status-pill is-blue">{{ row.protocol || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="$tp('在线状态')" width="100">
          <template #default="{ row }">
            <span
              class="pro-status-pill"
              :class="row.onlineStatus === 'ONLINE' ? 'is-green' : (row.onlineStatus === 'OFFLINE' ? 'is-gray' : 'is-amber')"
            >
              {{ $tp(formatOnlineStatus(row.onlineStatus)) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column :label="$tp('当前绑定模型')" min-width="210" show-overflow-tooltip>
          <template #default="{ row }">
            <div v-if="row.alreadyInTarget" class="binding-cell">
              <span class="pro-status-pill is-green">{{ $tp('已绑定当前模型') }}</span>
            </div>
            <div v-else-if="row.enrolled" class="binding-cell">
              <span class="pro-status-pill is-amber">{{ $tp('已绑其他模型') }}</span>
              <span class="binding-model-name">{{ row.currentProductName || row.currentProductKey || row.currentProductId }}</span>
            </div>
            <span v-else class="pro-status-pill is-gray">{{ $tp('未绑定') }}</span>
          </template>
        </el-table-column>
        <template #empty>
          <span class="pro-sub-text">{{ $tp('暂无可导入的视频摄像机') }}</span>
        </template>
      </el-table>

      <template #footer>
        <el-button class="pro-btn-cancel" :disabled="cameraImportDialog.submitting" @click="cameraImportDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button
          class="pro-btn-confirm"
          :disabled="!cameraImportDialog.selected.length || cameraImportDialog.submitting"
          :loading="cameraImportDialog.submitting"
          @click="confirmCameraImport"
        >
          {{ $tp('确认导入') }} ({{ cameraImportDialog.selected.length }})
        </el-button>
      </template>
    </el-dialog>
    <!-- One-time Device Credentials Dialog -->
    <el-dialog
      v-model="credentialModal.visible"
      :title="$tp('设备接入凭据（仅显示一次）')"
      width="min(560px, 92vw)"
      class="pro-dialog"
      append-to-body
      :close-on-click-modal="false"
    >
      <el-alert
        type="warning"
        show-icon
        :closable="false"
        style="margin-bottom: 14px"
        :title="$tp('请立即复制保存设备密钥与绑定证明；关闭弹窗后出于安全原因无法再次查看明文（如遗失请在台账中重置凭据）。')"
      />
      <el-form label-width="135px">
        <el-form-item :label="$tp('设备编号 (deviceId)')">
          <div style="display: flex; gap: 8px; width: 100%; align-items: center">
            <code style="flex: 1; word-break: break-all">{{ credentialModal.deviceId }}</code>
            <el-button link type="primary" size="small" @click="copyCredential(credentialModal.deviceId)">{{ $tp('复制') }}</el-button>
          </div>
        </el-form-item>
        <el-form-item :label="$tp('HTTP 密钥 (Secret)')">
          <div style="display: flex; gap: 8px; width: 100%; align-items: center">
            <code style="flex: 1; word-break: break-all">{{ credentialModal.deviceSecret || '-' }}</code>
            <el-button link type="primary" size="small" @click="copyCredential(credentialModal.deviceSecret)">{{ $tp('复制') }}</el-button>
          </div>
        </el-form-item>
        <el-form-item :label="$tp('绑定证明 (Proof)')">
          <div style="display: flex; gap: 8px; width: 100%; align-items: center">
            <code style="flex: 1; word-break: break-all">{{ credentialModal.bindingProof || '-' }}</code>
            <el-button link type="primary" size="small" @click="copyCredential(credentialModal.bindingProof)">{{ $tp('复制') }}</el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-confirm" @click="credentialModal.visible = false">{{ $tp('我已保存，关闭') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Aim,
  ArrowDown,
  ArrowRight,
  Connection,
  Cpu,
  Delete,
  EditPen,
  Grid,
  Loading,
  Monitor,
  Odometer,
  Plus,
  RefreshRight,
  Search,
  SwitchButton,
  VideoCamera
} from '@element-plus/icons-vue'
import { isImageMediaUrl, resolveModelIconMeta, resolveModelMediaUrl } from '@/utils/proModelIcons'
import {
  createIotProduct,
  deleteIotDevice,
  deleteIotProduct,
  generateIotModelDescriptionWithOortCloud,
  getTelemetryStoreStatus,
  listIotDevices,
  listIotProducts,
  listIotTraits,
  listWvpCameraCandidates,
  registerIotDevice,
  rotateIotDeviceCredentials,
  syncWvpCameras,
  saveIotProductAsTemplate
} from '@/api/proIot'
import { invalidateSubDeviceIndex } from '@/utils/subDeviceIndexStore'
import {
  buildCameraImportFeedback,
  canApplyAsyncDraftBackfill,
  createLatestRequestGuard,
  parseCameraCandidatesResponse,
  resolveCameraImportProtocol,
  runBatchDeleteProducts,
  runWithKeyLock,
  summarizeCameraImportReceipt
} from '@/utils/deviceModelsHelpers.mjs'
import {
  PROTOCOL_OPTIONS,
  formatNodeType,
  formatOnlineStatus,
  formatProtocol,
  getAllowedProtocolOptions
} from '@/utils/proLabels'
import CommonExpressions from '@/components/commonExpressions.vue'
import SubDeviceManagerDrawer from '@/components/SubDeviceManagerDrawer.vue'
import IotTemplateLibrary from './IotTemplateLibrary.vue'
import IotTemplateLibraryPanel from './IotTemplateLibraryPanel.vue'
import { translatePhrase as tp } from '@/i18n'

defineOptions({ name: 'DeviceModelsCatalog' })

const router = useRouter()
const productsTableRef = ref(null)
const loading = ref(false)
const batchDeleting = ref(false)
const keyword = ref('')
const nodeTypeFilter = ref('')
const products = ref([])
const selectedRows = ref([])
const currentPage = ref(1)
const pageSize = ref(10)
const traitOptions = ref([])
const gatewayOptions = ref([])
const telemetryStore = ref(null)
const savingTemplateIds = reactive({})
const deletingProductIds = reactive({})
const deletingDeviceIds = reactive({})

let isUnmounted = false
let createDialogSessionId = 0
const productsGuard = createLatestRequestGuard()
const drawerDevicesGuard = createLatestRequestGuard()
const registerOptionsGuard = createLatestRequestGuard()
const cameraCandidatesGuard = createLatestRequestGuard()
const createAiGuard = createLatestRequestGuard()

const pagedProducts = computed(() => {
  const start = (currentPage.value - 1) * pageSize.value
  return products.value.slice(start, start + pageSize.value)
})

const telemetryBadgeTone = computed(() => {
  const mode = String(telemetryStore.value?.activeMode || 'mysql').toLowerCase()
  if (telemetryStore.value?.fallbackActive) return 'is-amber'
  if (mode === 'mysql') return 'is-blue'
  return telemetryStore.value?.tdengineHealthy ? 'is-green' : 'is-amber'
})

const telemetryBadgeText = computed(() => {
  const mode = String(telemetryStore.value?.activeMode || 'mysql').toLowerCase()
  const ver = telemetryStore.value?.tdengineVersion ? ` v${telemetryStore.value.tdengineVersion}` : ''
  if (telemetryStore.value?.fallbackActive) return `${tp('已降级回退 MySQL')} (${mode.toUpperCase()})`
  if (mode === 'dual') return telemetryStore.value?.tdengineHealthy ? `${tp('TDengine 双写')}${ver}` : tp('双写异常（请检查 TDengine）')
  if (mode === 'tdengine') return telemetryStore.value?.tdengineHealthy ? `${tp('TDengine 时序')}${ver}` : tp('TDengine 不可用')
  return tp('MySQL 轻量时序')
})

const credentialModal = reactive({
  visible: false,
  deviceId: '',
  deviceSecret: '',
  bindingProof: ''
})

async function copyCredential(val) {
  if (!val) return
  try {
    await navigator.clipboard.writeText(String(val))
    ElMessage.success(tp('已复制'))
  } catch {
    ElMessage.warning(tp('复制失败，请手动选中复制'))
  }
}

function showIssuedCredentials(dev) {
  if (!dev?.issuedDeviceSecret && !dev?.issuedBindingProof) return
  credentialModal.deviceId = dev.deviceId || ''
  credentialModal.deviceSecret = dev.issuedDeviceSecret || ''
  credentialModal.bindingProof = dev.issuedBindingProof || ''
  credentialModal.visible = true
}

async function handleRotateDeviceCredentials(row) {
  if (!row?.deviceId) return
  try {
    await ElMessageBox.confirm(
      `${tp('确定重置设备')}「${row.deviceName || row.deviceId}」${tp('的接入凭据吗？重置后旧密钥与绑定证明立即失效。')}`,
      tp('重置凭据确认'),
      { type: 'warning', confirmButtonText: tp('确认重置'), cancelButtonText: tp('取消') }
    )
  } catch {
    return
  }
  const res = await rotateIotDeviceCredentials(row.deviceId)
  if (res?.data) {
    showIssuedCredentials(res.data)
    ElMessage.success(tp('设备凭据已重置'))
  }
}

function rowIndex(idx) {
  return (currentPage.value - 1) * pageSize.value + idx + 1
}

const ICON_COMPONENTS = {
  'video-camera': VideoCamera,
  aim: Aim,
  odometer: Odometer,
  connection: Connection,
  'switch-button': SwitchButton,
  cpu: Cpu,
  monitor: Monitor,
  grid: Grid
}

function isImageUrl(val) {
  return isImageMediaUrl(val)
}

function resolveMediaSrc(val) {
  return resolveModelMediaUrl(val, import.meta.env.VITE_APP_BASE_API || '')
}

function resolveModelIcon(product) {
  const meta = resolveModelIconMeta(product?.iconUrl, product?.nodeType === 'GATEWAY' ? 'gateway' : (product?.protocolType || product?.category))
  return ICON_COMPONENTS[meta.iconName] || Cpu
}

const createDialog = reactive({
  visible: false,
  mode: 'blank',
  saving: false,
  templateBusy: false,
  showAdvanced: false,
  aiGenerating: false,
  selectedTraits: ['basic_hardware'],
  form: {
    name: '',
    nodeType: 'DIRECT',
    protocolType: 'VLS_MQTT_V3',
    description: ''
  }
})
const createDialogBusy = computed(() => createDialog.saving || createDialog.templateBusy)
const createTemplatePanelRef = ref(null)

const nodeGuidance = {
    DIRECT: '联网主设备可直接通过 MQTT / 国标 / RTSP 等协议直连云端，且同样可下挂智能开关、传感器等子设备。',
    GATEWAY: '网关主设备作为边缘聚合节点直连云端，可统筹管理大量子设备并与子设备共同参与 3 级主从级联。',
    SUB_DEVICE: '子设备不独立直连云端，需挂载到任意联网主设备（含直连摄像头）或网关主设备名下，由主设备代理通信。'
}
const createProtocols = computed(() => getAllowedProtocolOptions(createDialog.form.nodeType))
function changeNodeType() {
  createDialog.showAdvanced = true
  if (!createProtocols.value.some(option => option.value === createDialog.form.protocolType)) createDialog.form.protocolType = 'VLS_MQTT_V3'
}
const cameraImportTableRef = ref(null)
const cameraImportDialog = reactive({
  visible: false,
  loading: false,
  submitting: false,
  protocol: 'ALL',
  keyword: '',
  loadError: '',
  warnings: [],
  importFeedback: null,
  candidates: [],
  selected: []
})

const filteredCameraCandidates = computed(() => {
  const kw = String(cameraImportDialog.keyword || '').trim().toLowerCase()
  if (!kw) return cameraImportDialog.candidates
  return cameraImportDialog.candidates.filter(item => {
    const name = String(item?.deviceName || '').toLowerCase()
    const id = String(item?.deviceId || '').toLowerCase()
    const proto = String(item?.protocol || '').toLowerCase()
    const prod = String(item?.currentProductName || '').toLowerCase()
    return name.includes(kw) || id.includes(kw) || proto.includes(kw) || prod.includes(kw)
  })
})

const migratingSelection = computed(() =>
  cameraImportDialog.selected.filter(item => item?.enrolled && !item?.alreadyInTarget)
)

async function openCameraImportDialog() {
  const targetProductId = deviceDrawer.product?.id
  if (!targetProductId) return
  cameraCandidatesGuard.invalidate()
  cameraImportDialog.protocol = 'ALL'
  cameraImportDialog.keyword = ''
  cameraImportDialog.loadError = ''
  cameraImportDialog.warnings = []
  cameraImportDialog.importFeedback = null
  cameraImportDialog.candidates = []
  cameraImportDialog.selected = []
  cameraImportDialog.submitting = false
  cameraImportDialog.visible = true
  await nextTick()
  if (!cameraImportDialog.visible || isUnmounted || deviceDrawer.product?.id !== targetProductId) return
  cameraImportTableRef.value?.clearSelection()
  await loadCameraCandidates()
}

function onCameraImportDialogClose() {
  cameraCandidatesGuard.invalidate()
  cameraImportDialog.loading = false
  cameraImportDialog.loadError = ''
  cameraImportDialog.warnings = []
  cameraImportDialog.importFeedback = null
  cameraImportDialog.selected = []
}

function onCameraProtocolChange() {
  cameraImportDialog.candidates = []
  void loadCameraCandidates()
}

async function loadCameraCandidates({ preserveFeedback = false } = {}) {
  const targetProductId = deviceDrawer.product?.id
  if (!targetProductId) return
  const protocol = cameraImportDialog.protocol || 'ALL'
  const reqToken = cameraCandidatesGuard.next()
  cameraImportDialog.loading = true
  cameraImportDialog.loadError = ''
  cameraImportDialog.warnings = []
  if (!preserveFeedback) {
    cameraImportDialog.importFeedback = null
  }
  try {
    const res = await listWvpCameraCandidates({
      protocol,
      productId: targetProductId
    })
    if (!cameraCandidatesGuard.isLatest(reqToken) || isUnmounted || !cameraImportDialog.visible || deviceDrawer.product?.id !== targetProductId) {
      return
    }
    const parsed = parseCameraCandidatesResponse(res?.data, targetProductId)
    cameraImportDialog.candidates = parsed.items
    cameraImportDialog.warnings = parsed.warnings
    if (cameraImportDialog.selected.length) {
      const freshById = new Map(parsed.items.map(item => [item.deviceId, item]))
      const newlyDisabled = []
      cameraImportDialog.selected = cameraImportDialog.selected.reduce((acc, row) => {
        const fresh = freshById.get(row?.deviceId)
        if (!fresh) {
          acc.push(row)
        } else if (fresh.alreadyInTarget) {
          newlyDisabled.push(fresh)
        } else {
          acc.push(fresh)
        }
        return acc
      }, [])
      if (newlyDisabled.length) {
        await nextTick()
        if (cameraCandidatesGuard.isLatest(reqToken) && cameraImportDialog.visible && deviceDrawer.product?.id === targetProductId) {
          newlyDisabled.forEach(row => cameraImportTableRef.value?.toggleRowSelection(row, false))
        }
      }
    }
  } catch (err) {
    if (!cameraCandidatesGuard.isLatest(reqToken) || isUnmounted || !cameraImportDialog.visible || deviceDrawer.product?.id !== targetProductId) {
      return
    }
    cameraImportDialog.candidates = []
    cameraImportDialog.loadError = err?.response?.data?.msg || err?.message || tp('加载可选摄像机失败')
  } finally {
    if (cameraCandidatesGuard.isLatest(reqToken)) {
      cameraImportDialog.loading = false
    }
  }
}

function onCameraSelectionChange(rows) {
  cameraImportDialog.selected = Array.isArray(rows) ? rows : []
}

async function confirmCameraImport() {
  if (cameraImportDialog.submitting || !deviceDrawer.product?.id || !cameraImportDialog.selected.length) return
  const targetProduct = deviceDrawer.product
  const targetProductId = targetProduct.id
  const targetProductName = targetProduct.name || targetProduct.productKey || targetProductId
  const selectedSnapshot = [...cameraImportDialog.selected]
  const deviceIds = selectedSnapshot.map(d => d?.deviceId).filter(Boolean)
  if (!deviceIds.length) return

  const migrating = selectedSnapshot.filter(item => item?.enrolled && !item?.alreadyInTarget)
  const submitProtocol = resolveCameraImportProtocol(selectedSnapshot, cameraImportDialog.protocol)

  if (migrating.length > 0) {
    const previewNames = migrating
      .slice(0, 3)
      .map(d => `${d.deviceName || d.deviceId}（${d.currentProductName || d.currentProductKey || tp('其他模型')}）`)
      .join('、')
    const suffix = migrating.length > 3 ? ` ${tp('等')}` : ''
    try {
      await ElMessageBox.confirm(
        `${tp('所选设备中有')} ${migrating.length} ${tp('台已绑定在其他设备模型下')}：${previewNames}${suffix}。${tp('确认导入后将把它们的归属模型迁移至当前模型')}「${targetProductName}」，${tp('是否继续？')}`,
        tp('确认迁移模型归属'),
        { type: 'warning' }
      )
    } catch {
      return
    }
    if (isUnmounted || !cameraImportDialog.visible || deviceDrawer.product?.id !== targetProductId || cameraImportDialog.submitting) {
      return
    }
  }

  cameraImportDialog.submitting = true
  cameraImportDialog.importFeedback = null
  try {
    const res = await syncWvpCameras({
      protocol: submitProtocol,
      productId: targetProductId,
      deviceIds,
      reassignExisting: migrating.length > 0
    })
    invalidateSubDeviceIndex()

    const receipt = summarizeCameraImportReceipt(res?.data || {}, {
      requestedDeviceIds: deviceIds,
      targetProductId,
      targetProductName,
      migratingDeviceIds: migrating.map(d => d.deviceId).filter(Boolean)
    })
    const feedback = buildCameraImportFeedback(receipt, tp)
    if (isUnmounted) return

    const stillSameDialog = cameraImportDialog.visible && deviceDrawer.product?.id === targetProductId
    if (receipt.outcome === 'success') {
      ElMessage.success(feedback.toastMessage)
      if (stillSameDialog) {
        cameraImportDialog.visible = false
        cameraImportDialog.selected = []
        cameraImportTableRef.value?.clearSelection()
      }
      const tasks = [loadProducts()]
      if (deviceDrawer.visible && deviceDrawer.product?.id === targetProductId) {
        tasks.push(loadDrawerDevices())
      }
      await Promise.all(tasks)
    } else {
      if (receipt.outcome === 'error') {
        ElMessage.error(feedback.toastMessage)
      } else {
        ElMessage.warning(feedback.toastMessage)
      }
      if (stillSameDialog) {
        cameraImportDialog.importFeedback = {
          type: feedback.type,
          title: feedback.title,
          details: feedback.details
        }
        cameraImportDialog.selected = []
        cameraImportTableRef.value?.clearSelection()
        await Promise.all([
          loadCameraCandidates({ preserveFeedback: true }),
          loadDrawerDevices(),
          loadProducts()
        ])
      } else {
        const tasks = [loadProducts()]
        if (deviceDrawer.visible && deviceDrawer.product?.id === targetProductId) {
          tasks.push(loadDrawerDevices())
        }
        await Promise.all(tasks)
      }
    }
  } catch (err) {
    if (!isUnmounted && cameraImportDialog.visible && deviceDrawer.product?.id === targetProductId) {
      cameraImportDialog.importFeedback = {
        type: 'error',
        title: err?.response?.data?.msg || err?.message || tp('摄像机导入失败'),
        details: []
      }
    }
  } finally {
    cameraImportDialog.submitting = false
  }
}

const templateLibrary = ref(null)

const subManager = reactive({
  visible: false,
  parentDevice: {}
})

function openSubManager(row) {
  if (!row?.deviceId) return
  subManager.parentDevice = {
    deviceId: row.deviceId,
    deviceName: row.deviceName || row.deviceId,
    protocol: '',
    ensured: true
  }
  subManager.visible = true
}

const deviceDrawer = reactive({
  visible: false,
  loading: false,
  saving: false,
  registerVisible: false,
  product: null,
  devices: [],
  form: {
    deviceName: '',
    deviceId: '',
    parentGatewayDeviceId: '',
    address: ''
  }
})

function formatTime(val) {
  return val ? String(val).replace('T', ' ').slice(0, 16) : '-'
}

function onSelectionChange(rows) {
  selectedRows.value = Array.isArray(rows) ? rows : []
}

function handleFilterChange() {
  currentPage.value = 1
  selectedRows.value = []
  productsTableRef.value?.clearSelection()
  void loadProducts()
}

async function loadProducts() {
  const reqToken = productsGuard.next()
  loading.value = true
  try {
    const res = await listIotProducts({
      keyword: keyword.value.trim() || undefined,
      nodeType: nodeTypeFilter.value || undefined,
      nodeScope: nodeTypeFilter.value ? undefined : 'MAIN'
    })
    if (!productsGuard.isLatest(reqToken) || isUnmounted) return
    products.value = Array.isArray(res?.data) ? res.data : []
    const maxPage = Math.max(1, Math.ceil(products.value.length / pageSize.value))
    if (currentPage.value > maxPage) currentPage.value = maxPage
  } catch {
    // Error toast is already displayed by the request interceptor.
  } finally {
    if (productsGuard.isLatest(reqToken)) {
      loading.value = false
    }
  }
}

function openCreateDialog() {
  if (createDialogBusy.value) return
  createDialogSessionId += 1
  createAiGuard.invalidate()
  createDialog.mode = 'blank'
  createDialog.templateBusy = false
  createDialog.form = { name: '', nodeType: 'DIRECT', protocolType: 'VLS_MQTT_V3', description: '' }
  createDialog.selectedTraits = ['basic_hardware']
  createDialog.showAdvanced = false
  createDialog.aiGenerating = false
  createDialog.saving = false
  createDialog.visible = true
}

async function switchCreateDialogMode(nextMode) {
  if (createDialogBusy.value || createDialog.mode === nextMode) return
  createDialog.mode = nextMode
  if (nextMode === 'template') {
    await nextTick()
    createTemplatePanelRef.value?.resetAndLoad()
  } else {
    createTemplatePanelRef.value?.cancelPending()
  }
}

function onCreateDialogTemplateCreated(id) {
  createDialog.visible = false
  createDialog.templateBusy = false
  void loadProducts()
  if (id) goEditor(id)
}

function onCreateDialogClose() {
  createDialogSessionId += 1
  createAiGuard.invalidate()
  createTemplatePanelRef.value?.cancelPending()
  createDialog.aiGenerating = false
  createDialog.templateBusy = false
  createDialog.mode = 'blank'
}

async function handleGenerateCreateDescription() {
  if (createDialog.aiGenerating || createDialog.saving) return
  const trimmedName = createDialog.form.name.trim()
  if (!trimmedName) {
    ElMessage.warning(tp('请输入设备模型名称'))
    return
  }
  const sessionId = createDialogSessionId
  const reqToken = createAiGuard.next()
  const initialDescription = createDialog.form.description
  const initialName = trimmedName
  createDialog.aiGenerating = true
  try {
    const res = await generateIotModelDescriptionWithOortCloud({
      name: trimmedName,
      nodeType: createDialog.form.nodeType,
      protocolType: createDialog.form.protocolType,
      traitCodes: [...createDialog.selectedTraits],
      existingText: initialDescription,
      maxLength: 200,
      scene: 'CREATE_DESCRIPTION'
    })
    if (!canApplyAsyncDraftBackfill({
      isLatestRequest: createAiGuard.isLatest(reqToken),
      isDialogVisible: createDialog.visible,
      isUnmounted,
      requestSessionId: sessionId,
      currentSessionId: createDialogSessionId,
      initialName,
      currentName: createDialog.form.name,
      initialDescription,
      currentDescription: createDialog.form.description
    })) {
      return
    }
    const generatedText = String(res?.data?.text || '').trim().slice(0, 200)
    if (generatedText) {
      createDialog.form.description = generatedText
      ElMessage.success(tp('已通过 OortCloud 生成描述'))
    }
  } catch (err) {
    if (!createAiGuard.isLatest(reqToken) || !createDialog.visible || isUnmounted || sessionId !== createDialogSessionId) {
      return
    }
    const msg = String(err?.message || '')
    ElMessage.warning(
      msg.includes('OortCloud')
        ? tp('请先点击右上角 OortCloud 完成登录授权，或在「大模型管理」中授权 OortCloud')
        : (msg || tp('生成描述失败'))
    )
  } finally {
    if (createAiGuard.isLatest(reqToken)) {
      createDialog.aiGenerating = false
    }
  }
}

async function submitCreate() {
  if (createDialog.saving) return
  const trimmedName = createDialog.form.name.trim()
  if (!trimmedName) {
    ElMessage.warning(tp('请输入设备模型名称'))
    return
  }
  const sessionId = createDialogSessionId
  createAiGuard.invalidate()
  createDialog.aiGenerating = false
  createDialog.saving = true
  try {
    const res = await createIotProduct({
      ...createDialog.form,
      name: trimmedName,
      description: String(createDialog.form.description || '').trim(),
      traitCodesJson: JSON.stringify(createDialog.selectedTraits)
    })
    if (isUnmounted) return
    ElMessage.success(tp('设备模型创建成功'))
    if (sessionId === createDialogSessionId) {
      createDialog.visible = false
    }
    const createdId = res?.data?.id
    if (createdId) {
      void loadProducts()
      goEditor(createdId, { tab: 'tsl', autoAiTsl: '1' })
    } else {
      await loadProducts()
    }
  } catch {
    // Error toast is already displayed by the request interceptor.
  } finally {
    createDialog.saving = false
  }
}

function onCreatedFromTemplate(id) {
  if (id) goEditor(id)
  else void loadProducts()
}

async function handleSaveAsTemplate(product) {
  const productId = product?.id
  if (!productId) return
  const hasPublished = Number(product.publishedVersion || 0) > 0
  let versionSource = hasPublished ? 'PUBLISHED' : 'DRAFT'
  if (hasPublished) {
    try {
      await ElMessageBox.confirm(
        `${tp('当前模型已发布版本')} v${product.publishedVersion}。${tp('请选择另存来源：点击「另存已发布版」复制线上发布版，点击「另存最新草稿」复制当前草稿内容。')}`,
        tp('选择另存模板版本'),
        {
          type: 'info',
          distinguishCancelAndClose: true,
          confirmButtonText: `${tp('另存已发布版')} (v${product.publishedVersion})`,
          cancelButtonText: tp('另存最新草稿')
        }
      )
      versionSource = 'PUBLISHED'
    } catch (action) {
      if (action === 'cancel') {
        versionSource = 'DRAFT'
      } else {
        return
      }
    }
  } else {
    try {
      await ElMessageBox.confirm(
        tp('该模型尚无已发布版本，将按当前最新草稿另存为租户模板，是否继续？'),
        tp('另存为物模型库模板'),
        { type: 'info', confirmButtonText: tp('确认另存'), cancelButtonText: tp('取消') }
      )
    } catch {
      return
    }
  }
  await runWithKeyLock(savingTemplateIds, productId, async () => {
    try {
      await saveIotProductAsTemplate(productId, versionSource)
      if (!isUnmounted) {
        ElMessage.success(`${tp('已按')}${versionSource === 'DRAFT' ? tp('最新草稿') : ` v${product.publishedVersion} ${tp('已发布版')}`}${tp('另存为物模型库模板')}`)
      }
    } catch {
      // Error toast is already displayed by the request interceptor.
    }
  })
}

function closeDrawerAndChildModals() {
  drawerDevicesGuard.invalidate()
  registerOptionsGuard.invalidate()
  cameraCandidatesGuard.invalidate()
  deviceDrawer.visible = false
  deviceDrawer.loading = false
  deviceDrawer.registerVisible = false
  deviceDrawer.devices = []
  deviceDrawer.product = null
  cameraImportDialog.visible = false
  subManager.visible = false
}

async function handleDelete(product) {
  const productId = product?.id
  if (!productId || batchDeleting.value) return
  await runWithKeyLock(deletingProductIds, productId, async () => {
    try {
      await ElMessageBox.confirm(tp('确认删除该设备模型吗？'), tp('删除确认'), { type: 'warning' })
    } catch {
      return
    }
    try {
      await deleteIotProduct(productId)
      if (deviceDrawer.visible && deviceDrawer.product?.id === productId) {
        closeDrawerAndChildModals()
      }
      if (!isUnmounted) {
        ElMessage.success(tp('已删除'))
      }
      await loadProducts()
    } catch {
      // Error toast is already displayed by the request interceptor.
    }
  })
}

async function handleBatchDelete() {
  if (batchDeleting.value || !selectedRows.value.length) return
  const targets = selectedRows.value.filter(row => row?.product?.id)
  if (!targets.length) return
  const withDevicesCount = targets.filter(row => Number(row?.deviceCount || 0) > 0).length
  const confirmMessage = withDevicesCount > 0
    ? `${tp('确认删除选中的设备模型吗？')}（${tp('其中')} ${withDevicesCount} ${tp('个模型仍有关联设备，可能无法删除')}）`
    : tp('确认删除选中的设备模型吗？')
  try {
    await ElMessageBox.confirm(confirmMessage, tp('删除确认'), { type: 'warning' })
  } catch {
    return
  }

  batchDeleting.value = true
  try {
    const result = await runBatchDeleteProducts(targets, id => deleteIotProduct(id))
    selectedRows.value = []
    productsTableRef.value?.clearSelection()

    if (deviceDrawer.visible && deviceDrawer.product?.id && result.succeededIds.has(deviceDrawer.product.id)) {
      closeDrawerAndChildModals()
    }

    await loadProducts()

    if (isUnmounted) return
    if (result.succeeded.length > 0 && result.failed.length === 0) {
      ElMessage.success(tp('批量删除成功'))
    } else if (result.succeeded.length > 0 && result.failed.length > 0) {
      const failedNames = result.failed.slice(0, 3).map(item => item.name).join('、')
      const suffix = result.failed.length > 3 ? ` ${tp('等')}` : ''
      ElMessage.warning(
        `${tp('已删除')}: ${result.succeeded.length} · ${tp('失败')}: ${result.failed.length}（${failedNames}${suffix}）`
      )
    } else if (result.failed.length > 1) {
      const failedNames = result.failed.slice(0, 3).map(item => item.name).join('、')
      const suffix = result.failed.length > 3 ? ` ${tp('等')}` : ''
      ElMessage.warning(`${tp('批量删除未完成')} · ${tp('失败')}: ${result.failed.length}（${failedNames}${suffix}）`)
    }
  } finally {
    batchDeleting.value = false
  }
}

function goEditor(id, query) {
  router.push({
    path: `/device-models/${encodeURIComponent(id)}/edit`,
    ...(query ? { query } : {})
  })
}

function goDeviceDetail(deviceId) {
  router.push(`/iot-devices/${encodeURIComponent(deviceId)}`)
}

async function openDeviceDrawer(product) {
  if (!product?.id) return
  const switchingProduct = deviceDrawer.product?.id !== product.id
  drawerDevicesGuard.invalidate()
  registerOptionsGuard.invalidate()
  if (switchingProduct) {
    cameraCandidatesGuard.invalidate()
    deviceDrawer.devices = []
    deviceDrawer.registerVisible = false
    deviceDrawer.saving = false
    gatewayOptions.value = []
    cameraImportDialog.visible = false
    subManager.visible = false
  }
  deviceDrawer.product = product
  deviceDrawer.visible = true
  await loadDrawerDevices()
}

function onDeviceDrawerClose() {
  drawerDevicesGuard.invalidate()
  registerOptionsGuard.invalidate()
  deviceDrawer.loading = false
  deviceDrawer.registerVisible = false
}

async function loadDrawerDevices() {
  const targetProductId = deviceDrawer.product?.id
  if (!targetProductId) return
  const reqToken = drawerDevicesGuard.next()
  deviceDrawer.loading = true
  try {
    const res = await listIotDevices({ productId: targetProductId })
    if (!drawerDevicesGuard.isLatest(reqToken) || isUnmounted || !deviceDrawer.visible || deviceDrawer.product?.id !== targetProductId) {
      return
    }
    deviceDrawer.devices = Array.isArray(res?.data) ? res.data : []
  } catch {
    // Error toast is already displayed by the request interceptor.
  } finally {
    if (drawerDevicesGuard.isLatest(reqToken)) {
      deviceDrawer.loading = false
    }
  }
}

function handleSubDevicesChanged() {
  invalidateSubDeviceIndex()
  void Promise.all([loadDrawerDevices(), loadProducts()])
}

async function openRegisterDevice() {
  const targetProduct = deviceDrawer.product
  const targetProductId = targetProduct?.id
  if (!targetProductId) return
  const reqToken = registerOptionsGuard.next()
  gatewayOptions.value = []
  deviceDrawer.saving = false
  deviceDrawer.form = { deviceName: '', deviceId: '', parentGatewayDeviceId: '', address: '' }
  try {
    if (targetProduct.nodeType === 'SUB_DEVICE') {
      const res = await listIotDevices()
      if (!registerOptionsGuard.isLatest(reqToken) || isUnmounted || !deviceDrawer.visible || deviceDrawer.product?.id !== targetProductId) {
        return
      }
      const rows = Array.isArray(res?.data) ? res.data : []
      rows.sort((a, b) => (a.nodeType === 'SUB_DEVICE' ? 1 : 0) - (b.nodeType === 'SUB_DEVICE' ? 1 : 0))
      gatewayOptions.value = rows
    }
    if (!registerOptionsGuard.isLatest(reqToken) || isUnmounted || !deviceDrawer.visible || deviceDrawer.product?.id !== targetProductId) {
      return
    }
    deviceDrawer.registerVisible = true
  } catch {
    // Error toast is already displayed by the request interceptor.
  }
}

async function submitRegisterDevice() {
  if (deviceDrawer.saving || !deviceDrawer.product?.id) return
  const trimmedName = deviceDrawer.form.deviceName.trim()
  if (!trimmedName) {
    ElMessage.warning(tp('请输入设备名称'))
    return
  }
  if (deviceDrawer.product.nodeType === 'SUB_DEVICE' && !deviceDrawer.form.parentGatewayDeviceId) return ElMessage.warning(tp('请选择所属主设备'))

  const targetProductId = deviceDrawer.product.id
  const payload = {
    productId: targetProductId,
    nodeType: deviceDrawer.product.nodeType,
    deviceName: trimmedName,
    deviceId: deviceDrawer.form.deviceId.trim() || undefined,
    parentGatewayDeviceId: deviceDrawer.form.parentGatewayDeviceId || undefined,
    address: deviceDrawer.form.address.trim() || undefined
  }
  deviceDrawer.saving = true
  try {
    const res = await registerIotDevice(payload)
    invalidateSubDeviceIndex()
    if (isUnmounted) return
    ElMessage.success(tp('设备注册成功'))
    deviceDrawer.registerVisible = false
    showIssuedCredentials(res?.data)
    const tasks = [loadProducts()]
    if (deviceDrawer.visible && deviceDrawer.product?.id === targetProductId) {
      tasks.push(loadDrawerDevices())
    }
    await Promise.all(tasks)
  } catch {
    // Error toast is already displayed by the request interceptor.
  } finally {
    deviceDrawer.saving = false
  }
}

function onSelectCreatePhrase(phrase) {
  const text = String(phrase || '').trim()
  if (!text) return
  createDialog.form.description = text.slice(0, 200)
}

async function handleDeleteDevice(deviceId) {
  if (!deviceId) return
  const targetProductId = deviceDrawer.product?.id
  await runWithKeyLock(deletingDeviceIds, deviceId, async () => {
    try {
      await ElMessageBox.confirm(tp('确认删除该设备吗？'), tp('删除确认'), { type: 'warning' })
    } catch {
      return
    }
    try {
      await deleteIotDevice(deviceId)
      invalidateSubDeviceIndex()
      if (!isUnmounted) {
        ElMessage.success(tp('设备已删除'))
      }
      const tasks = [loadProducts()]
      if (deviceDrawer.visible && targetProductId && deviceDrawer.product?.id === targetProductId) {
        tasks.push(loadDrawerDevices())
      }
      await Promise.all(tasks)
    } catch {
      // Error toast is already displayed by the request interceptor.
    }
  })
}

onMounted(async () => {
  void loadProducts()
  try {
    const [traitsRes, storeRes] = await Promise.allSettled([listIotTraits(), getTelemetryStoreStatus()])
    if (isUnmounted) return
    traitOptions.value = traitsRes.status === 'fulfilled' && Array.isArray(traitsRes.value?.data) ? traitsRes.value.data : []
    telemetryStore.value = storeRes.status === 'fulfilled' ? (storeRes.value?.data || null) : null
  } catch {
    if (!isUnmounted) {
      traitOptions.value = []
    }
  }
})

onBeforeUnmount(() => {
  isUnmounted = true
  createDialogSessionId += 1
  productsGuard.invalidate()
  drawerDevicesGuard.invalidate()
  registerOptionsGuard.invalidate()
  cameraCandidatesGuard.invalidate()
  createAiGuard.invalidate()
})
</script>

<style scoped>
.model-name-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.model-link-btn {
  font-weight: 500;
  padding: 0;
  height: auto;
}

.count-link-btn {
  font-weight: 600;
  font-size: 14px;
}

.engine-dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #2468f2;
  margin-right: 5px;
}

.engine-dot.is-live {
  background: #16a34a;
  box-shadow: 0 0 0 3px rgba(22, 163, 74, 0.18);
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

.camera-import-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.camera-import-filters,
.camera-import-summary {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.camera-import-alert {
  margin-bottom: 10px;
}

.camera-import-alert-list {
  margin: 4px 0 0;
  padding-left: 18px;
  max-height: 108px;
  overflow-y: auto;
  font-size: 12px;
  line-height: 1.5;
}

.camera-import-table {
  --camera-table-max-height: min(360px, 44vh);
}

@media (min-height: 860px) {
  .camera-import-table {
    --camera-table-max-height: 420px;
  }
}

.binding-cell {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.binding-model-name {
  font-size: 12px;
  color: #475569;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 145px;
}

.create-model-mode-bar {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  margin-bottom: 16px;
}

.sub-device-entry-hint {
  font-size: 12px;
  color: #64748b;
  line-height: 1.5;
  margin: 6px 0 10px;
}
</style>
