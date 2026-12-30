<template>
  <div class="udd-root" :class="[`is-${mode}`, { 'is-grouped-drawer': isGroupedDrawer }]">
    <!-- Grouped Drawer Unified 2-Row Header + Hairline KPI Strip -->
    <template v-if="isGroupedDrawer">
      <header class="udd-drawer-top">
        <div class="udd-drawer-head">
          <div class="udd-drawer-id-wrap">
            <div class="udd-drawer-badge" aria-hidden="true">
              <Camera v-if="isVideoSurface && !isSubDevice" :size="18" :stroke-width="1.8" />
              <Cpu v-else :size="18" :stroke-width="1.8" />
            </div>
            <div class="udd-drawer-meta">
              <div class="udd-drawer-title-row">
                <h2 class="udd-drawer-title" :title="displayName">{{ displayName }}</h2>
                <code class="udd-drawer-id">{{ activeDeviceId || '-' }}</code>
                <span class="udd-online-pill" :class="onlinePillTone">
                  <span class="udd-online-dot" aria-hidden="true" />
                  {{ onlinePillLabel }}
                </span>
                <span class="udd-role-tag">{{ rolePillLabel }}</span>
              </div>
              <div class="udd-drawer-model-row">
                <template v-if="isBound && boundProduct?.id">
                  <span class="udd-model-label">{{ $tp('模型') }}：</span>
                  <span class="udd-model-name">{{ boundProduct.name || boundProduct.productKey }}</span>
                  <span
                    class="udd-version-chip"
                    :class="modelState === 'PUBLISHED' ? 'is-published' : 'is-draft'"
                  >
                    {{ modelState === 'PUBLISHED' ? `v${modelVersion}` : `${$tp('草稿')} v${modelVersion}` }}
                  </span>
                  <span v-if="allowNavigation" class="udd-dot-sep" aria-hidden="true">·</span>
                  <button v-if="allowNavigation" type="button" class="udd-text-link" @click="openModelEditor">{{ $tp('编辑模型') }}</button>
                  <template v-if="canEditModelBinding">
                    <span class="udd-dot-sep" aria-hidden="true">·</span>
                    <button type="button" class="udd-text-link" @click="bindDialogVisible = true">{{ $tp('更换模型') }}</button>
                  </template>
                </template>
                <template v-else>
                  <span class="udd-unbound-inline">{{ $tp('未关联设备模型') }}</span>
                  <button
                    v-if="canEditModelBinding"
                    type="button"
                    class="udd-text-link"
                    @click="bindDialogVisible = true"
                  >
                    {{ $tp('关联设备模型') }}
                  </button>
                </template>
              </div>
            </div>
          </div>

          <div class="udd-drawer-actions">
            <button
              type="button"
              class="udd-btn-ghost"
              :disabled="loading"
              @click="emit('refresh')"
            >
              <RefreshCw :size="14" :class="{ 'udd-spin': loading }" />
              <span>{{ $tp('刷新') }}</span>
            </button>
            <button
              v-if="allowNavigation && isBound && activeDeviceId"
              type="button"
              class="udd-btn-ghost"
              @click="emit('open-full-page', activeDeviceId)"
            >
              <span>{{ $tp('完整台账页') }}</span>
              <ExternalLink :size="13" />
            </button>
            <button
              v-if="canDetach && isSubDevice"
              type="button"
              class="udd-btn-ghost is-danger"
              :disabled="detaching"
              @click="emit('detach', activeDeviceId)"
            >
              {{ $tp('解绑') }}
            </button>
            <span class="udd-action-vdiv" aria-hidden="true" />
            <button
              type="button"
              class="udd-icon-close"
              :aria-label="$tp('关闭')"
              @click="emit('close')"
            >
              <X :size="16" />
            </button>
          </div>
        </div>

        <div v-if="showSwitcher" class="udd-drawer-switcher" role="tablist" :aria-label="$tp('主子设备切换')">
          <button
            type="button"
            role="tab"
            :aria-selected="switcherMainActive"
            class="udd-switch-chip"
            :class="{ 'is-active': switcherMainActive }"
            @click="emit('select-device', switcherMainTargetId)"
          >
            <span>{{ switcherMainLabel }}</span>
          </button>
          <button
            v-for="sub in switcherSubItems"
            :key="sub.deviceId"
            type="button"
            role="tab"
            :aria-selected="sub.deviceId === activeDeviceId"
            class="udd-switch-chip"
            :class="{ 'is-active': sub.deviceId === activeDeviceId }"
            :title="`${$tp('子设备')}: ${sub.deviceName || sub.deviceId}`"
            @click="emit('select-device', sub.deviceId)"
          >
            <span class="udd-pill-dot" :class="subDotClass(sub.onlineStatus)" aria-hidden="true" />
            <span class="udd-pill-text">{{ $tp('子设备') }}: {{ sub.deviceName || sub.deviceId }}</span>
          </button>
        </div>

        <DeviceStatusBlock :tiles="statusTiles" :show-title="false" variant="strip" />
      </header>
    </template>

    <!-- Default Identity & Blueprint Model Header (Page & Modal Modes) -->
    <template v-else>
    <div class="udd-identity-card">
      <div v-if="mode === 'page'" class="udd-breadcrumb-row">
        <button type="button" class="udd-back-link" @click="emit('back')">
          ← {{ backLabel || $tp('返回设备列表') }}
        </button>
        <div v-if="parentDevice?.deviceId" class="udd-parent-ref">
          <span>{{ $tp('所属主设备') }}：</span>
          <el-button link type="primary" size="small" @click="emit('select-device', parentDevice.deviceId)">
            {{ parentDevice.deviceName || parentDevice.deviceId }} ({{ parentDevice.deviceId }})
          </el-button>
        </div>
      </div>

      <div class="udd-identity-main">
        <div class="udd-identity-left">
          <div class="udd-title-line">
            <h2 class="udd-device-title">{{ displayName }}</h2>
            <code class="udd-id-chip">{{ activeDeviceId || '-' }}</code>
            <span class="udd-online-pill" :class="onlinePillTone">
              <span class="udd-online-dot" aria-hidden="true" />
              {{ onlinePillLabel }}
            </span>
            <span class="pro-status-pill is-blue">{{ rolePillLabel }}</span>
          </div>

          <div class="udd-model-line">
            <template v-if="isBound && boundProduct?.id">
              <span class="udd-model-label">{{ $tp('模型') }}：</span>
              <span class="udd-model-name">{{ boundProduct.name || boundProduct.productKey }}</span>
              <span
                class="udd-version-chip"
                :class="modelState === 'PUBLISHED' ? 'is-published' : 'is-draft'"
              >
                {{ modelState === 'PUBLISHED' ? `v${modelVersion}` : `${$tp('草稿')} v${modelVersion}` }}
              </span>
              <el-button v-if="allowNavigation" link type="primary" size="small" @click="openModelEditor">
                {{ $tp('编辑模型') }}
              </el-button>
              <span v-if="allowNavigation && canEditModelBinding" class="udd-sep" aria-hidden="true" />
              <el-button
                v-if="canEditModelBinding"
                link
                type="primary"
                size="small"
                @click="bindDialogVisible = true"
              >
                {{ $tp('更换模型') }}
              </el-button>
            </template>
            <template v-else>
              <span class="udd-unbound-chip">{{ $tp('未关联设备模型') }}</span>
              <el-button
                v-if="canEditModelBinding"
                type="primary"
                link
                size="small"
                @click="bindDialogVisible = true"
              >
                {{ $tp('关联设备模型') }}
              </el-button>
            </template>
            <span v-if="mode === 'modal' && parentDevice?.deviceId" class="udd-modal-parent-inline">
              <span class="udd-sep" aria-hidden="true" />
              {{ $tp('所属主设备') }}：
              <el-button link type="primary" size="small" @click="emit('select-device', '')">
                {{ parentDevice.deviceName || parentDevice.deviceId }}
              </el-button>
            </span>
          </div>
        </div>

        <div class="udd-identity-actions">
          <el-button class="pro-btn-soft udd-action-btn" size="small" :loading="loading" @click="emit('refresh')">
            <el-icon><RefreshRight /></el-icon>
            <span>{{ $tp('刷新') }}</span>
          </el-button>
          <el-button
            v-if="allowNavigation && (mode === 'modal' || mode === 'drawer') && isBound && activeDeviceId"
            class="udd-outline-btn"
            size="small"
            @click="emit('open-full-page', activeDeviceId)"
          >
            {{ $tp('完整台账页') }} →
          </el-button>
          <el-button
            v-if="canDetach && isSubDevice"
            type="danger"
            link
            size="small"
            :loading="detaching"
            @click="emit('detach', activeDeviceId)"
          >
            {{ $tp('解绑') }}
          </el-button>
        </div>
      </div>
    </div>

    <!-- Main / Sub-Device Pill Switcher (shared design with DeviceModelEditor.vue) -->
    <div v-if="showSwitcher" class="udd-switcher-row" role="tablist" :aria-label="$tp('主子设备切换')">
      <button
        type="button"
        role="tab"
        :aria-selected="switcherMainActive"
        class="udd-pill"
        :class="{ 'is-active': switcherMainActive }"
        @click="emit('select-device', switcherMainTargetId)"
      >
        <span>{{ switcherMainLabel }}</span>
      </button>

      <button
        v-for="sub in switcherSubItems"
        :key="sub.deviceId"
        type="button"
        role="tab"
        :aria-selected="sub.deviceId === activeDeviceId"
        class="udd-pill is-sub"
        :class="{ 'is-active': sub.deviceId === activeDeviceId }"
        :title="`${$tp('子设备')}: ${sub.deviceName || sub.deviceId}`"
        @click="emit('select-device', sub.deviceId)"
      >
        <span class="udd-pill-dot" :class="subDotClass(sub.onlineStatus)" aria-hidden="true" />
        <span class="udd-pill-text">{{ $tp('子设备') }}: {{ sub.deviceName || sub.deviceId }}</span>
      </button>
    </div>

    <!-- Dedicated 5-Tile Runtime Status Block -->
    <DeviceStatusBlock :tiles="statusTiles" :show-title="true" />
    </template>

    <!-- Workspace Shell: Left Grouped Rail in Drawer Mode, Card Tabs in Page/Modal Mode -->
    <div :class="isGroupedDrawer ? 'udd-drawer-shell' : 'udd-work-card'">
      <nav v-if="isGroupedDrawer" class="udd-nav-rail" :aria-label="$tp('高级功能导航')">
        <div class="udd-nav-group">
          <div class="udd-nav-group-label">{{ $tp('运行状态') }}</div>
          <button
            type="button"
            class="udd-nav-item"
            :class="{ 'is-active': activeTab === 'status' && statusSubTab === 'properties' }"
            @click="selectRailItem('status', 'properties')"
          >
            <Activity :size="15" class="udd-nav-ico" />
            <span class="udd-nav-text">{{ $tp('实时属性') }}</span>
            <span class="udd-nav-badge">{{ propertyRows.length }}</span>
          </button>
          <button
            type="button"
            class="udd-nav-item"
            :class="{ 'is-active': activeTab === 'status' && statusSubTab === 'shadow' }"
            @click="selectRailItem('status', 'shadow')"
          >
            <Layers :size="15" class="udd-nav-ico" />
            <span class="udd-nav-text">{{ $tp('状态影子') }}</span>
            <span v-if="deltaCount > 0" class="udd-nav-badge is-amber">{{ deltaCount }}</span>
          </button>
        </div>

        <div class="udd-nav-group">
          <div class="udd-nav-group-label">{{ $tp('设备控制') }}</div>
          <button
            v-if="hasControlExtra"
            type="button"
            class="udd-nav-item"
            :class="{ 'is-active': activeTab === 'control' && controlSubTab === 'smart' }"
            @click="selectRailItem('control', 'smart')"
          >
            <ShieldCheck :size="15" class="udd-nav-ico" />
            <span class="udd-nav-text">{{ $tp('Smart 智能事件') }}</span>
            <span v-if="controlExtraBadge !== '' && controlExtraBadge != null" class="udd-nav-badge">{{ controlExtraBadge }}</span>
          </button>
          <button
            type="button"
            class="udd-nav-item"
            :class="{ 'is-active': activeTab === 'control' && (!hasControlExtra || controlSubTab === 'tsl') }"
            @click="selectRailItem('control', 'tsl')"
          >
            <Terminal :size="15" class="udd-nav-ico" />
            <span class="udd-nav-text">{{ $tp('物模型指令') }}</span>
            <span class="udd-nav-badge">{{ controlCount }}</span>
          </button>
        </div>

        <div class="udd-nav-group">
          <div class="udd-nav-group-label">{{ $tp('业务编排') }}</div>
          <button
            type="button"
            class="udd-nav-item"
            :class="{ 'is-active': activeTab === 'business' }"
            @click="selectRailItem('business')"
          >
            <Workflow :size="15" class="udd-nav-ico" />
            <span class="udd-nav-text">{{ $tp('业务与台账') }}</span>
          </button>
        </div>
      </nav>

      <div :class="isGroupedDrawer ? 'udd-drawer-main' : 'udd-work-inner'">
      <div v-if="!isGroupedDrawer" class="pro-underline-tabs udd-tabs" role="tablist">
        <button
          v-for="tab in tabs"
          :key="tab.key"
          type="button"
          role="tab"
          :aria-selected="activeTab === tab.key"
          class="pro-underline-tab"
          :class="{ 'is-active': activeTab === tab.key }"
          @click="activeTab = tab.key"
        >
          {{ tab.label }}
        </button>
      </div>

      <!-- TAB 1: 概览与视频 / 概览与信息 (Default Layout Only) -->
      <div v-if="tabLayout !== 'grouped'" v-show="activeTab === 'overview'" class="udd-tab-panel">
        <CameraObservations v-if="runtimeProfile?.observations && activeTab === 'overview' && activeDeviceId === runtimeProfile.deviceId"
          :key="activeDeviceId" :profile="runtimeProfile" @connectivity="observationOnline = $event" />
        <slot name="overview-top">
          <div class="udd-section">
            <div style="display: flex; align-items: center; justify-content: space-between; margin-bottom: 8px">
              <div class="pro-section-title" style="margin-bottom: 0">{{ $tp('基础信息') }}</div>
              <el-button
                v-if="hasDetailViewFilter"
                link
                type="primary"
                size="small"
                @click="showAllDetailFields = !showAllDetailFields"
              >
                {{ showAllDetailFields ? $tp('按模型视图精简') : $tp('显示全部字段') }}
              </el-button>
            </div>
            <el-descriptions :column="2" border class="udd-descriptions">
              <el-descriptions-item v-if="isDetailBaseVisible('deviceName')" :label="$tp('设备名称')">{{ displayName }}</el-descriptions-item>
              <el-descriptions-item v-if="isDetailBaseVisible('deviceId')" :label="$tp('设备 ID')">
                <span class="udd-mono">{{ activeDeviceId || '-' }}</span>
              </el-descriptions-item>
              <el-descriptions-item v-if="isDetailBaseVisible('deviceModel')" :label="$tp('所属设备模型')">
                <template v-if="boundProduct?.name">
                  {{ boundProduct.name }}
                  <span class="udd-muted-inline">({{ boundProduct.productKey }})</span>
                </template>
                <template v-else>{{ $tp('未关联设备模型') }}</template>
              </el-descriptions-item>
              <el-descriptions-item v-if="isDetailBaseVisible('online')" :label="$tp('节点类型')">{{ rolePillLabel }}</el-descriptions-item>
              <el-descriptions-item v-if="isDetailBaseVisible('capabilities')" :label="$tp('接入协议')">{{ protocolDisplayLabel || '-' }}</el-descriptions-item>
              <el-descriptions-item :label="$tp('所属主设备')">
                <el-button
                  v-if="parentDevice?.deviceId"
                  link
                  type="primary"
                  size="small"
                  @click="emit('select-device', parentDevice.deviceId)"
                >
                  {{ parentDevice.deviceName || parentDevice.deviceId }}
                </el-button>
                <span v-else>—</span>
              </el-descriptions-item>
              <el-descriptions-item v-if="isDetailBaseVisible('location')" :label="$tp('安装位置')">{{ iotDevice?.address || '-' }}</el-descriptions-item>
              <el-descriptions-item v-if="isDetailBaseVisible('lastHeartbeatTime')" :label="$tp('最后更新时间')">{{ formatDeviceTime(iotDevice?.updateTime) }}</el-descriptions-item>
            </el-descriptions>
          </div>
          <div v-if="overviewSelectedProperties.length" class="udd-section" style="margin-top: 12px">
            <div class="pro-section-title">{{ $tp('模型精选属性') }}</div>
            <el-descriptions :column="2" border class="udd-descriptions">
              <el-descriptions-item v-for="row in overviewSelectedProperties" :key="row.identifier" :label="row.name">
                <span :class="row.missing ? 'udd-val-missing' : 'udd-mono'">{{ row.valueText }}</span>
              </el-descriptions-item>
            </el-descriptions>
          </div>
        </slot>

        <slot v-if="!runtimeProfile?.dataOnly" name="overview-video" />
      </div>

      <!-- Grouped Mode Secondary Bar inside 状态 Tab (Non-Drawer Fallback) -->
      <div v-if="tabLayout === 'grouped' && !isGroupedDrawer && activeTab === 'status'" class="udd-subtab-bar">
        <div class="pro-pill-group udd-filter-pills">
          <button
            type="button"
            class="pro-pill-item"
            :class="{ 'is-active-filter': statusSubTab === 'properties' }"
            @click="statusSubTab = 'properties'"
          >
            {{ $tp('实时属性') }} ({{ propertyRows.length }})
          </button>
          <span class="pro-pill-divider" />
          <button
            type="button"
            class="pro-pill-item"
            :class="{ 'is-active-filter': statusSubTab === 'shadow' }"
            @click="statusSubTab = 'shadow'"
          >
            {{ $tp('状态影子') }}
          </button>
        </div>
        <div v-if="isBound" class="udd-toolbar-right">
          <span class="udd-shadow-meta">
            {{ $tp('最新上报') }} v{{ shadow?.reportedVersion || 0 }} · {{ $tp('期望') }} v{{ shadow?.desiredVersion || 0 }}
          </span>
          <span v-if="deltaCount > 0" class="pro-status-pill is-amber">{{ $tp('待同步') }} {{ deltaCount }}</span>
        </div>
      </div>

      <!-- TAB 2: 实时属性 + 历史数据趋势 -->
      <div v-show="(tabLayout !== 'grouped' && activeTab === 'properties') || (tabLayout === 'grouped' && activeTab === 'status' && statusSubTab === 'properties')" class="udd-tab-panel">
        <CameraObservations v-if="runtimeProfile?.observations && activeDeviceId === runtimeProfile.deviceId
          && (activeTab === 'properties' || (activeTab === 'status' && statusSubTab === 'properties'))"
          :key="activeDeviceId" :profile="runtimeProfile" @connectivity="observationOnline = $event" />
        <div v-if="!isBound" class="udd-unbound-panel">
          <el-empty :description="$tp('该设备尚未关联设备模型，关联后自动同步物模型属性与历史趋势。')">
            <el-button v-if="canEditModelBinding" class="pro-btn-primary" @click="bindDialogVisible = true">
              {{ $tp('关联设备模型') }}
            </el-button>
          </el-empty>
        </div>

        <template v-else-if="!runtimeProfile?.observations || propertyRows.length">
          <div v-if="isGroupedDrawer" class="udd-section-head">
            <div class="udd-section-head-left">
              <h3 class="udd-section-title">{{ $tp('实时属性') }}</h3>
              <span class="udd-meta-chip">
                {{ $tp('上报') }} v{{ shadow?.reportedVersion || 0 }} · {{ $tp('期望') }} v{{ shadow?.desiredVersion || 0 }}
              </span>
              <span class="udd-meta-chip" :class="deltaCount > 0 ? 'is-amber' : 'is-green'">
                {{ deltaCount > 0 ? `${$tp('待同步')} ${deltaCount}` : $tp('已同步') }}
              </span>
            </div>
            <div class="udd-section-head-right">
              <el-input
                v-model="propKeyword"
                clearable
                size="small"
                class="udd-drawer-search"
                :placeholder="$tp('筛选属性名称 / 标识')"
              >
                <template #prefix><SearchIcon :size="14" class="udd-search-ico" /></template>
              </el-input>
              <div class="udd-seg-control" role="tablist" :aria-label="$tp('属性权限筛选')">
                <button
                  type="button"
                  role="tab"
                  :aria-selected="propAccessFilter === 'all'"
                  class="udd-seg-btn"
                  :class="{ 'is-active': propAccessFilter === 'all' }"
                  @click="propAccessFilter = 'all'"
                >
                  {{ $tp('全部') }} <span>{{ propertyRows.length }}</span>
                </button>
                <button
                  type="button"
                  role="tab"
                  :aria-selected="propAccessFilter === 'rw'"
                  class="udd-seg-btn"
                  :class="{ 'is-active': propAccessFilter === 'rw' }"
                  @click="propAccessFilter = 'rw'"
                >
                  {{ $tp('可读写') }} <span>{{ writablePropertyCount }}</span>
                </button>
                <button
                  type="button"
                  role="tab"
                  :aria-selected="propAccessFilter === 'r'"
                  class="udd-seg-btn"
                  :class="{ 'is-active': propAccessFilter === 'r' }"
                  @click="propAccessFilter = 'r'"
                >
                  {{ $tp('只读') }} <span>{{ propertyRows.length - writablePropertyCount }}</span>
                </button>
              </div>
            </div>
          </div>

          <div v-else class="udd-toolbar">
            <div class="udd-toolbar-left">
              <el-input
                v-model="propKeyword"
                clearable
                size="small"
                class="udd-search-input"
                :prefix-icon="Search"
                :placeholder="$tp('筛选属性名称 / 标识')"
              />
              <div class="pro-pill-group udd-filter-pills">
                <button
                  type="button"
                  class="pro-pill-item"
                  :class="{ 'is-active-filter': propAccessFilter === 'all' }"
                  @click="propAccessFilter = 'all'"
                >
                  {{ $tp('全部') }} ({{ propertyRows.length }})
                </button>
                <span class="pro-pill-divider" />
                <button
                  type="button"
                  class="pro-pill-item"
                  :class="{ 'is-active-filter': propAccessFilter === 'rw' }"
                  @click="propAccessFilter = 'rw'"
                >
                  {{ $tp('可读写') }} ({{ writablePropertyCount }})
                </button>
                <span class="pro-pill-divider" />
                <button
                  type="button"
                  class="pro-pill-item"
                  :class="{ 'is-active-filter': propAccessFilter === 'r' }"
                  @click="propAccessFilter = 'r'"
                >
                  {{ $tp('只读') }} ({{ propertyRows.length - writablePropertyCount }})
                </button>
              </div>
            </div>
            <div v-if="tabLayout !== 'grouped'" class="udd-toolbar-right">
              <span class="udd-shadow-meta">
                {{ $tp('最新上报') }} v{{ shadow?.reportedVersion || 0 }} · {{ $tp('期望') }} v{{ shadow?.desiredVersion || 0 }}
              </span>
              <span v-if="deltaCount > 0" class="pro-status-pill is-amber">{{ $tp('待同步') }} {{ deltaCount }}</span>
            </div>
          </div>

          <el-table
            :data="filteredPropertyRows"
            class="pro-table udd-prop-table"
            :empty-text="propertyRows.length ? $tp('没有匹配的属性') : $tp('当前设备模型暂未定义属性')"
          >
            <el-table-column :label="$tp('属性名称')" min-width="150" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="udd-prop-name">{{ row.name }}</span>
              </template>
            </el-table-column>
            <el-table-column :label="$tp('属性标识')" min-width="150" show-overflow-tooltip>
              <template #default="{ row }">
                <code class="udd-mono-id">{{ row.identifier }}</code>
              </template>
            </el-table-column>
            <el-table-column :label="$tp('最新上报值')" min-width="170" show-overflow-tooltip>
              <template #default="{ row }">
                <div class="udd-val-cell">
                  <span :class="row.missing ? 'udd-val-missing' : 'udd-val-live'">{{ row.valueText }}</span>
                  <span v-if="row.hasDelta" class="udd-delta-hint">→ {{ row.desiredText }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column :label="$tp('读写权限')" width="96">
              <template #default="{ row }">
                <span class="pro-status-pill" :class="row.isWritable ? 'is-blue' : 'is-gray'">
                  {{ $tp(formatAccessMode(row.accessMode)) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column :label="$tp('快捷操作')" width="146" align="right">
              <template #default="{ row }">
                <div class="udd-row-actions">
                  <el-button
                    v-if="row.isWritable"
                    link
                    type="primary"
                    size="small"
                    @click="openDesiredDialog(row)"
                  >
                    {{ $tp('设期望') }}
                  </el-button>
                  <el-button
                    v-if="row.isNumeric"
                    link
                    type="primary"
                    size="small"
                    @click="focusTrend(row.identifier)"
                  >
                    {{ $tp('看趋势') }}
                  </el-button>
                  <span v-if="!row.isWritable && !row.isNumeric" class="udd-muted-dash">—</span>
                </div>
              </template>
            </el-table-column>
          </el-table>

          <!-- Compact Historical Trend Chart -->
          <div ref="trendCardRef" class="udd-trend-card">
            <div class="udd-trend-head">
              <div class="udd-trend-title-group">
                <span class="udd-trend-title">{{ $tp('历史数据趋势') }}</span>
                <el-select
                  v-model="selectedMetric"
                  size="small"
                  style="width: 190px"
                  :disabled="!numericProperties.length"
                  :placeholder="$tp('暂无数值指标')"
                  @change="loadTelemetry"
                >
                  <el-option
                    v-for="item in numericProperties"
                    :key="item.identifier"
                    :label="item.unit ? `${item.name} (${item.unit})` : item.name"
                    :value="item.identifier"
                  />
                </el-select>
                <el-tooltip
                  v-if="telemetryStore"
                  placement="top"
                  :content="`${$tp('存储模式')}: ${telemetryStore.activeMode || 'mysql'} · ${$tp('数据库')}: ${telemetryStore.database || 'MySQL'}`"
                >
                  <span class="pro-status-pill" :class="telemetryStore.tdengineHealthy ? 'is-green' : 'is-blue'">
                    {{ telemetryStore.tdengineHealthy
                      ? `${$tp('TDengine 时序库')} ${telemetryStore.tdengineVersion ? 'v' + telemetryStore.tdengineVersion : ''}`.trim()
                      : $tp('MySQL 轻量时序') }}
                  </span>
                </el-tooltip>
              </div>
              <div v-if="telemetryPoints.length" class="udd-chart-stats">
                <span>{{ $tp('最小') }}: <strong>{{ chartBounds.actualMin }}</strong></span>
                <span>{{ $tp('最新') }}: <strong>{{ telemetryPoints[telemetryPoints.length - 1]?.valueNum }}</strong></span>
                <span>{{ $tp('最大') }}: <strong>{{ chartBounds.actualMax }}</strong></span>
              </div>
            </div>

            <div v-loading="telemetryLoading" class="udd-trend-body">
              <div v-if="telemetryError" class="udd-empty-chart">{{ telemetryError }}</div>
              <div v-else-if="!numericProperties.length" class="udd-empty-chart">{{ $tp('当前模型没有可绘制曲线的数值属性') }}</div>
              <div v-else-if="!telemetryPoints.length" class="udd-empty-chart">{{ $tp('暂无该指标历史采样数据') }}</div>
              <svg v-else viewBox="0 0 680 156" class="udd-telemetry-svg" preserveAspectRatio="none">
                <defs>
                  <linearGradient :id="chartGradientId" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="0%" stop-color="#2468f2" stop-opacity="0.18" />
                    <stop offset="100%" stop-color="#2468f2" stop-opacity="0.01" />
                  </linearGradient>
                </defs>
                <line x1="20" y1="30" x2="660" y2="30" stroke="#e9eef6" stroke-dasharray="4 4" />
                <line x1="20" y1="80" x2="660" y2="80" stroke="#e9eef6" stroke-dasharray="4 4" />
                <line x1="20" y1="130" x2="660" y2="130" stroke="#e9eef6" />
                <path :d="chartAreaPath" :fill="`url(#${chartGradientId})`" />
                <polyline fill="none" stroke="#2468f2" stroke-width="2.2" :points="chartPolyline" />
                <circle
                  v-for="(pt, idx) in chartCoords"
                  :key="idx"
                  :cx="pt.x"
                  :cy="pt.y"
                  r="3.2"
                  fill="#ffffff"
                  stroke="#2468f2"
                  stroke-width="2"
                />
              </svg>
            </div>
          </div>
        </template>
      </div>

      <!-- TAB 3: 状态影子 -->
      <div v-show="(tabLayout !== 'grouped' && activeTab === 'shadow') || (tabLayout === 'grouped' && activeTab === 'status' && statusSubTab === 'shadow')" class="udd-tab-panel">
        <div v-if="!isBound" class="udd-unbound-panel">
          <el-empty :description="$tp('该设备尚未关联设备模型，关联后可查看上报值、期望值与待同步差异。')">
            <el-button v-if="canEditModelBinding" class="pro-btn-primary" @click="bindDialogVisible = true">
              {{ $tp('关联设备模型') }}
            </el-button>
          </el-empty>
        </div>

        <template v-else>
          <div v-if="isGroupedDrawer" class="udd-section-head">
            <div class="udd-section-head-left">
              <h3 class="udd-section-title">{{ $tp('状态影子') }}</h3>
              <span class="udd-meta-chip">{{ $tp('上报') }} v{{ shadow?.reportedVersion || 0 }}</span>
              <span class="udd-meta-chip">{{ $tp('期望') }} v{{ shadow?.desiredVersion || 0 }}</span>
              <span class="udd-meta-chip" :class="deltaCount > 0 ? 'is-amber' : 'is-green'">
                {{ deltaCount > 0 ? `${$tp('待同步')} ${deltaCount} ${$tp('项')}` : $tp('已同步') }}
              </span>
            </div>
            <div class="udd-section-head-right">
              <button type="button" class="udd-btn-ghost" :disabled="loading" @click="emit('refresh')">
                <RefreshCw :size="14" :class="{ 'udd-spin': loading }" />
                <span>{{ $tp('刷新影子') }}</span>
              </button>
              <button type="button" class="udd-btn-ghost" @click="copyShadowJson">
                <Copy :size="14" />
                <span>{{ $tp('复制 JSON') }}</span>
              </button>
            </div>
          </div>

          <div v-else class="udd-toolbar">
            <div class="udd-toolbar-left">
              <span class="pro-status-pill is-blue">{{ $tp('上报版本') }} v{{ shadow?.reportedVersion || 0 }}</span>
              <span class="pro-status-pill is-gray">{{ $tp('期望版本') }} v{{ shadow?.desiredVersion || 0 }}</span>
              <span class="pro-status-pill" :class="deltaCount > 0 ? 'is-amber' : 'is-green'">
                {{ deltaCount > 0 ? `${$tp('待同步')} ${deltaCount} ${$tp('项')}` : $tp('已同步') }}
              </span>
            </div>
            <div class="udd-toolbar-right">
              <el-button class="pro-btn-soft" size="small" @click="emit('refresh')">{{ $tp('刷新影子') }}</el-button>
              <el-button class="udd-outline-btn" size="small" @click="copyShadowJson">{{ $tp('复制 JSON') }}</el-button>
            </div>
          </div>

          <el-table
            :data="shadowRows"
            class="pro-table"
            :empty-text="$tp('暂无影子属性数据')"
          >
            <el-table-column :label="$tp('属性名称 / 标识')" min-width="190" show-overflow-tooltip>
              <template #default="{ row }">
                <div class="udd-two-line">
                  <span class="udd-prop-name">{{ row.name }}</span>
                  <code class="udd-mono-id">{{ row.identifier }}</code>
                </div>
              </template>
            </el-table-column>
            <el-table-column :label="$tp('设备上报 (reported)')" min-width="160" show-overflow-tooltip>
              <template #default="{ row }">
                <span :class="row.missingReported ? 'udd-val-missing' : 'udd-mono'">{{ row.reportedText }}</span>
              </template>
            </el-table-column>
            <el-table-column :label="$tp('平台期望 (desired)')" min-width="160" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="udd-mono">{{ row.desiredText }}</span>
              </template>
            </el-table-column>
            <el-table-column :label="$tp('同步状态')" width="110">
              <template #default="{ row }">
                <span
                  class="pro-status-pill"
                  :class="row.syncState === 'pending' ? 'is-amber' : (row.syncState === 'synced' ? 'is-green' : 'is-gray')"
                >
                  {{ row.syncState === 'pending' ? $tp('待同步') : (row.syncState === 'synced' ? $tp('已同步') : $tp('未上报')) }}
                </span>
              </template>
            </el-table-column>
          </el-table>

          <div class="udd-json-box">
            <div class="udd-json-head">
              <span>{{ $tp('原始影子快照 (JSON)') }}</span>
              <span v-if="shadow?.updatedAt" class="udd-muted-inline">{{ $tp('更新于') }} {{ formatDeviceTime(shadow.updatedAt) }}</span>
            </div>
            <pre class="pro-dark-terminal udd-terminal">{{ shadowJsonPreview }}</pre>
          </div>
        </template>
      </div>

      <!-- TAB 4: 控制面板 / 控制 -->
      <div v-show="activeTab === 'control'" class="udd-tab-panel">
        <div v-if="tabLayout === 'grouped' && !isGroupedDrawer && hasControlExtra" class="udd-subtab-bar udd-control-subtab-bar">
          <div class="pro-pill-group udd-filter-pills">
            <button
              type="button"
              class="pro-pill-item"
              :class="{ 'is-active-filter': controlSubTab === 'smart' }"
              @click="controlSubTab = 'smart'"
            >
              {{ $tp('Smart 智能事件') }}
            </button>
            <span class="pro-pill-divider" />
            <button
              type="button"
              class="pro-pill-item"
              :class="{ 'is-active-filter': controlSubTab === 'tsl' }"
              @click="controlSubTab = 'tsl'"
            >
              {{ $tp('物模型指令与参数') }} ({{ controlCount }})
            </button>
          </div>
        </div>

        <div v-if="tabLayout === 'grouped' && hasControlExtra" v-show="controlSubTab === 'smart'">
          <slot
            name="control-extra"
            :switch-tab="switchActiveTab"
            :open-bind-dialog="openBindModelDialog"
            :active="activeTab === 'control' && controlSubTab === 'smart'"
          />
        </div>

        <div v-show="tabLayout !== 'grouped' || !hasControlExtra || controlSubTab === 'tsl'">
        <div v-if="!isBound && tabLayout !== 'grouped' && $slots['control-extra']" class="udd-unbound-inline-banner">
          <span>{{ $tp('该设备尚未关联设备模型，关联后可按蓝图下发服务指令与可写参数。') }}</span>
          <el-button v-if="canEditModelBinding" type="primary" link @click="openBindModelDialog">
            {{ $tp('关联设备模型') }}
          </el-button>
        </div>
        <div v-else-if="!isBound" class="udd-unbound-panel">
          <el-empty :description="$tp('该设备尚未关联设备模型，关联后可按蓝图下发服务指令与可写参数。')">
            <el-button v-if="canEditModelBinding" class="pro-btn-primary" @click="openBindModelDialog">
              {{ $tp('关联设备模型') }}
            </el-button>
          </el-empty>
        </div>

        <template v-else>
          <div class="udd-section">
            <div class="pro-section-title">{{ $tp('远程指令下发') }}</div>
            <div v-if="!tslServices.length" class="udd-muted-empty">{{ $tp('当前设备模型未定义控制服务') }}</div>
            <div v-else class="udd-control-grid">
              <div
                v-for="svc in tslServices"
                :key="svc.identifier"
                :data-control-target="svc.identifier"
                class="udd-control-card"
                :class="{ 'is-target-highlight': highlightedTarget === svc.identifier }"
              >
                <div class="udd-control-top">
                  <div>
                    <div class="udd-control-title">{{ svc.name || svc.identifier }}</div>
                    <code class="udd-mono-id">{{ svc.identifier }}</code>
                  </div>
                  <span class="pro-status-pill is-blue">{{ $tp(formatCallType(svc.callType)) }}</span>
                </div>
                <div v-if="svc.inputParams?.length" class="udd-svc-params">
                  <div v-for="param in svc.inputParams" :key="param.identifier" class="udd-param-row">
                    <span class="udd-param-label">{{ param.name || param.identifier }}</span>
                    <el-switch
                      v-if="String(param.dataType || '').toUpperCase() === 'BOOL'"
                      v-model="serviceParams[svc.identifier][param.identifier]"
                      size="small"
                    />
                    <el-input
                      v-else
                      v-model="serviceParams[svc.identifier][param.identifier]"
                      size="small"
                      :placeholder="param.identifier"
                      style="flex: 1"
                    />
                  </div>
                </div>
                <div class="udd-control-foot">
                  <el-button
                    class="pro-btn-primary"
                    size="small"
                    :loading="busyKey === `svc:${svc.identifier}`"
                    @click="runService(svc)"
                  >
                    {{ $tp('执行') }}
                  </el-button>
                </div>
              </div>
            </div>
          </div>

          <div class="udd-section">
            <div class="pro-section-title">{{ $tp('可写属性参数下发') }}</div>
            <div v-if="!writablePropertyRows.length" class="udd-muted-empty">{{ $tp('当前设备模型没有可读写属性') }}</div>
            <div v-else class="udd-control-grid">
              <div
                v-for="prop in writablePropertyRows"
                :key="prop.identifier"
                :data-control-target="prop.identifier"
                class="udd-control-card"
                :class="{ 'is-target-highlight': highlightedTarget === prop.identifier }"
              >
                <div class="udd-control-top">
                  <div>
                    <div class="udd-control-title">{{ prop.name }}</div>
                    <code class="udd-mono-id">{{ prop.identifier }}</code>
                  </div>
                  <span class="pro-status-pill is-green">{{ $tp('可读写') }}</span>
                </div>
                <div class="udd-param-current">
                  <span>{{ $tp('当前上报') }}：</span>
                  <strong>{{ prop.valueText }}</strong>
                </div>
                <div class="udd-param-row">
                  <el-switch
                    v-if="prop.dataType === 'BOOL'"
                    v-model="desiredDraft[prop.identifier]"
                    :loading="busyKey === `prop:${prop.identifier}`"
                    @change="val => submitDesired(prop, val)"
                  />
                  <template v-else-if="prop.dataType === 'ENUM' && enumOptions(prop.prop).length">
                    <el-select v-model="desiredDraft[prop.identifier]" size="small" style="flex: 1">
                      <el-option v-for="opt in enumOptions(prop.prop)" :key="opt.value" :label="opt.label" :value="opt.value" />
                    </el-select>
                    <el-button
                      class="pro-btn-soft"
                      size="small"
                      :loading="busyKey === `prop:${prop.identifier}`"
                      @click="submitDesired(prop, desiredDraft[prop.identifier])"
                    >
                      {{ $tp('下发') }}
                    </el-button>
                  </template>
                  <template v-else>
                    <el-input v-model="desiredDraft[prop.identifier]" size="small" style="flex: 1" />
                    <el-button
                      class="pro-btn-soft"
                      size="small"
                      :loading="busyKey === `prop:${prop.identifier}`"
                      @click="submitDesired(prop, desiredDraft[prop.identifier])"
                    >
                      {{ $tp('下发') }}
                    </el-button>
                  </template>
                </div>
              </div>
            </div>
          </div>

          <div class="udd-section">
            <div class="pro-section-title">{{ $tp('最近指令下发追踪') }}</div>
            <el-table :data="commands" class="pro-table" :empty-text="$tp('暂无指令下发记录')">
              <el-table-column prop="identifier" :label="$tp('指令/属性')" min-width="140" show-overflow-tooltip />
              <el-table-column :label="$tp('类型')" width="110">
                <template #default="{ row }">{{ $tp(formatCommandType(row.commandType)) }}</template>
              </el-table-column>
              <el-table-column :label="$tp('状态')" width="140">
                <template #default="{ row }">
                  <el-tooltip :disabled="!row.errorMessage" :content="row.errorMessage" placement="top">
                    <span
                      class="pro-status-pill"
                      :class="commandPillClass(row.status)"
                    >
                      {{ $tp(formatDispatchStatus(row.status)) }}
                    </span>
                  </el-tooltip>
                </template>
              </el-table-column>
              <el-table-column prop="messageId" :label="$tp('流水号')" min-width="160" show-overflow-tooltip />
              <el-table-column :label="$tp('下发时间')" width="165">
                <template #default="{ row }">{{ formatDeviceTime(row.createdAt) }}</template>
              </el-table-column>
            </el-table>
          </div>
        </template>

        <div v-if="tabLayout !== 'grouped' && $slots['control-extra']" class="udd-control-extra-wrap">
          <slot name="control-extra" :switch-tab="switchActiveTab" :open-bind-dialog="openBindModelDialog" :active="activeTab === 'control'" />
        </div>
        </div>
      </div>

      <!-- TAB 5: 业务 (Grouped Layout Only) -->
      <div v-if="tabLayout === 'grouped'" v-show="activeTab === 'business'" class="udd-tab-panel">
        <slot name="business" :switch-tab="switchActiveTab" :open-bind-dialog="openBindModelDialog" />
      </div>
      </div>
    </div>

    <!-- Inline Desired-Value Mini Dialog -->
    <el-dialog
      v-model="desiredDialog.visible"
      :title="desiredDialog.prop ? `${$tp('设置期望值')} · ${desiredDialog.prop.name}` : $tp('设置期望值')"
      width="min(420px, 92vw)"
      class="pro-dialog"
      append-to-body
      destroy-on-close
    >
      <div v-if="desiredDialog.prop" class="udd-desired-form">
        <div class="udd-desired-meta">
          <span>{{ $tp('属性标识') }}：<code>{{ desiredDialog.prop.identifier }}</code></span>
          <span>{{ $tp('当前上报') }}：<strong>{{ desiredDialog.prop.valueText }}</strong></span>
        </div>
        <el-switch
          v-if="desiredDialog.prop.dataType === 'BOOL'"
          v-model="desiredDialog.value"
          :active-text="$tp('开启')"
          :inactive-text="$tp('关闭')"
        />
        <el-select
          v-else-if="desiredDialog.prop.dataType === 'ENUM' && enumOptions(desiredDialog.prop.prop).length"
          v-model="desiredDialog.value"
          style="width: 100%"
        >
          <el-option v-for="opt in enumOptions(desiredDialog.prop.prop)" :key="opt.value" :label="opt.label" :value="opt.value" />
        </el-select>
        <el-input
          v-else
          v-model="desiredDialog.value"
          :placeholder="desiredDialog.prop.unit ? `${$tp('单位')}：${desiredDialog.prop.unit}` : $tp('请输入期望值')"
        />
      </div>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="desiredDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button
          class="pro-btn-confirm"
          :loading="Boolean(desiredDialog.prop && busyKey === `prop:${desiredDialog.prop.identifier}`)"
          @click="confirmDesiredDialog"
        >
          {{ $tp('下发期望值') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- Model Bind / Change Dialog -->
    <DeviceModelBindDialog
      v-model="bindDialogVisible"
      :device-id="activeDeviceId"
      :device-name="displayName"
      :current-product-id="boundProduct?.id || ''"
      :preferred-product-ids="preferredModelIds"
      :prefer-video="isVideoSurface && !isSubDevice"
      :wvp-context="wvpBindContext"
      @bound="onModelBound"
    />
  </div>
</template>

<script setup>
import { computed, nextTick, reactive, ref, useSlots, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { RefreshRight, Search } from '@element-plus/icons-vue'
import {
  Activity,
  Camera,
  Copy,
  Cpu,
  ExternalLink,
  Layers,
  RefreshCw,
  Search as SearchIcon,
  ShieldCheck,
  Terminal,
  Workflow,
  X
} from 'lucide-vue-next'
import {
  getIotDeviceTelemetry,
  getTelemetryStoreStatus,
  invokeIotDeviceService,
  setIotDeviceDesired
} from '@/api/proIot'
import {
  buildLivePropertyRows,
  buildShadowComparisonRows,
  filterPropertyRows,
  resolveRuntimeStatusTiles
} from '@/utils/deviceRuntimeDetail.mjs'
import { formatDeviceTime } from '@/utils/deviceStateDisplay'
import {
  formatAccessMode,
  formatCallType,
  formatCommandType,
  formatDispatchStatus,
  formatNodeType,
  formatProtocol
} from '@/utils/proLabels'
import { translatePhrase as tp } from '@/i18n'
import DeviceStatusBlock from './DeviceStatusBlock.vue'
import CameraObservations from './CameraObservations.vue'
import { genericProperties } from '@/utils/observationView.mjs'
import DeviceModelBindDialog from './DeviceModelBindDialog.vue'

defineOptions({ name: 'UnifiedDeviceDetailPanel' })

const props = defineProps({
  mode: { type: String, default: 'page' },
  loading: { type: Boolean, default: false },
  detaching: { type: Boolean, default: false },
  isVideoSurface: { type: Boolean, default: false },
  backLabel: { type: String, default: '' },
  deviceId: { type: String, default: '' },
  wvpDevice: { type: Object, default: null },
  runtimeProfile: { type: Object, default: null },
  subDevices: { type: Array, default: () => [] },
  parentDevice: { type: Object, default: null },
  siblingSubDevices: { type: Array, default: () => [] },
  now: { type: Number, default: () => Date.now() },
  visibleStatusKeys: { type: Array, default: null },
  canEditModelBinding: { type: Boolean, default: true },
  allowNavigation: { type: Boolean, default: true },
  canDetach: { type: Boolean, default: false },
  tabLayout: { type: String, default: 'default' },
  initialTab: { type: String, default: 'overview' },
  initialTarget: { type: String, default: '' },
  controlExtraBadge: { type: [Number, String], default: '' },
  preferredModelIds: { type: Array, default: () => [] },
  wvpBindContext: { type: Object, default: null }
})

const emit = defineEmits([
  'back',
  'close',
  'refresh',
  'select-device',
  'open-full-page',
  'detach',
  'model-bound',
  'updated',
  'tab-change',
  'control-subtab-change'
])

const router = useRouter()
const slots = useSlots()
const hasControlExtra = computed(() => Boolean(slots['control-extra']))
const isGroupedDrawer = computed(() => props.mode === 'drawer' && props.tabLayout === 'grouped')
const activeTab = ref(props.initialTab || (props.tabLayout === 'grouped' ? 'status' : 'overview'))
const statusSubTab = ref('properties')
const controlSubTab = ref(props.initialTarget ? 'tsl' : 'smart')
const bindDialogVisible = ref(false)
function openBindModelDialog() {
  bindDialogVisible.value = true
}
const propKeyword = ref('')
const propAccessFilter = ref('all')
const busyKey = ref('')
const desiredDraft = reactive({})
const serviceParams = reactive({})
const desiredDialog = reactive({ visible: false, prop: null, value: '' })

const trendCardRef = ref(null)
const selectedMetric = ref('')
const highlightedTarget = ref('')
const showAllDetailFields = ref(false)
const telemetryPoints = ref([])
const telemetryLoading = ref(false)
const telemetryError = ref('')
const telemetryStore = ref(null)
const chartGradientId = `udd-grad-${Math.random().toString(36).slice(2, 9)}`
let telemetrySeq = 0

watch(() => props.initialTab, nextTab => {
  if (nextTab) activeTab.value = nextTab
})

watch(() => props.initialTarget, target => {
  if (String(target || '').trim()) {
    controlSubTab.value = 'tsl'
  }
})

watch(controlSubTab, nextSub => {
  emit('control-subtab-change', nextSub)
})

const isBound = computed(() => Boolean(props.runtimeProfile?.bound))
const iotDevice = computed(() => (isBound.value ? props.runtimeProfile?.device || null : null))
const boundProduct = computed(() => (isBound.value ? props.runtimeProfile?.product || null : null))
const modelState = computed(() => String(props.runtimeProfile?.modelState || 'DRAFT').toUpperCase())
const modelVersion = computed(() => Number(props.runtimeProfile?.modelVersion || boundProduct.value?.publishedVersion || 1))
const shadow = computed(() => props.runtimeProfile?.shadow || { reported: {}, desired: {}, delta: {}, reportedVersion: 0, desiredVersion: 0 })
const tsl = computed(() => props.runtimeProfile?.tsl || { properties: [], events: [], services: [] })
const tslProperties = computed(() => (Array.isArray(tsl.value?.properties) ? tsl.value.properties : []))
const tslServices = computed(() => (Array.isArray(tsl.value?.services) ? tsl.value.services : []))
const commands = computed(() => (Array.isArray(props.runtimeProfile?.commands) ? props.runtimeProfile.commands : []))

const activeDeviceId = computed(() => String(props.deviceId || props.wvpDevice?.deviceId || iotDevice.value?.deviceId || '').trim())
const displayName = computed(() => props.wvpDevice?.deviceName || iotDevice.value?.deviceName || activeDeviceId.value || '-')

const isSubDevice = computed(() => {
  if (props.parentDevice?.deviceId) return true
  return String(iotDevice.value?.nodeType || '').toUpperCase() === 'SUB_DEVICE'
})

const observationOnline = ref(null)
watch(activeDeviceId, () => { observationOnline.value = null })
const statusDevice = computed(() => props.runtimeProfile?.observations && typeof observationOnline.value === 'boolean'
  ? { ...props.wvpDevice, online: observationOnline.value } : props.wvpDevice)
const onlineState = computed(() => {
  if (typeof statusDevice.value?.online === 'boolean') return statusDevice.value.online ? 'ONLINE' : 'OFFLINE'
  const raw = String(iotDevice.value?.onlineStatus || '').toUpperCase()
  return raw === 'ONLINE' || raw === 'OFFLINE' ? raw : 'UNKNOWN'
})

const onlinePillTone = computed(() => {
  if (onlineState.value === 'ONLINE') return 'is-online'
  if (onlineState.value === 'OFFLINE') return 'is-offline'
  return 'is-unknown'
})

const onlinePillLabel = computed(() => (
  onlineState.value === 'ONLINE' ? tp('在线') : (onlineState.value === 'OFFLINE' ? tp('离线') : tp('未知'))
))

const rolePillLabel = computed(() => {
  if (iotDevice.value?.nodeType) return tp(formatNodeType(iotDevice.value.nodeType))
  if (props.isVideoSurface) return tp('摄像机主设备')
  return tp('联网主设备')
})

const protocolDisplayLabel = computed(() => {
  if (boundProduct.value?.protocolType) return tp(formatProtocol(boundProduct.value.protocolType))
  if (props.isVideoSurface) return 'VLStream MQTT'
  return ''
})

const statusTiles = computed(() => resolveRuntimeStatusTiles({
  wvpDevice: statusDevice.value,
  iotDevice: iotDevice.value,
  product: boundProduct.value,
  shadow: shadow.value,
  protocolLabel: protocolDisplayLabel.value,
  roleLabel: rolePillLabel.value,
  now: props.now,
  translate: tp,
  visibleStatusKeys: props.visibleStatusKeys
}))

const propertyRows = computed(() => buildLivePropertyRows({
  properties: genericProperties(tslProperties.value, props.runtimeProfile),
  reported: shadow.value?.reported,
  desired: shadow.value?.desired,
  delta: shadow.value?.delta,
  wvpDevice: props.wvpDevice,
  translate: tp
}))

const writablePropertyRows = computed(() => propertyRows.value.filter(row => row.isWritable))
const writablePropertyCount = computed(() => writablePropertyRows.value.length)
const filteredPropertyRows = computed(() => filterPropertyRows(propertyRows.value, {
  keyword: propKeyword.value,
  accessFilter: propAccessFilter.value
}))
const numericProperties = computed(() => propertyRows.value.filter(row => row.isNumeric))

const detailViewConfig = computed(() => tsl.value?.viewConfig?.detail || null)
const hasDetailViewFilter = computed(() => Boolean(detailViewConfig.value && (Array.isArray(detailViewConfig.value.baseFields) || Array.isArray(detailViewConfig.value.properties))))
function isDetailBaseVisible(key) {
  if (showAllDetailFields.value || !detailViewConfig.value || !Array.isArray(detailViewConfig.value.baseFields)) return true
  return detailViewConfig.value.baseFields.includes(key)
}
const overviewSelectedProperties = computed(() => {
  if (!detailViewConfig.value || !Array.isArray(detailViewConfig.value.properties) || !detailViewConfig.value.properties.length) return []
  const allowed = new Set(detailViewConfig.value.properties)
  return propertyRows.value.filter(row => allowed.has(row.identifier))
})

const shadowRows = computed(() => buildShadowComparisonRows({
  properties: tslProperties.value,
  reported: shadow.value?.reported,
  desired: shadow.value?.desired,
  delta: shadow.value?.delta,
  wvpDevice: props.wvpDevice,
  translate: tp
}))

const deltaCount = computed(() => Object.keys(shadow.value?.delta || {}).length)
const controlCount = computed(() => tslServices.value.length + writablePropertyCount.value)

const shadowJsonPreview = computed(() => JSON.stringify({
  reportedVersion: shadow.value?.reportedVersion || 0,
  desiredVersion: shadow.value?.desiredVersion || 0,
  reported: shadow.value?.reported || {},
  desired: shadow.value?.desired || {},
  delta: shadow.value?.delta || {}
}, null, 2))

const tabs = computed(() => {
  if (props.tabLayout === 'grouped') {
    return [
      { key: 'status', label: `${tp('状态')} (${propertyRows.value.length})` },
      { key: 'control', label: hasControlExtra.value ? tp('控制') : `${tp('控制')} (${controlCount.value})` },
      { key: 'business', label: tp('业务') }
    ]
  }
  return [
    { key: 'overview', label: props.isVideoSurface && !props.runtimeProfile?.dataOnly ? tp('概览与视频') : tp('概览与信息') },
    { key: 'properties', label: props.runtimeProfile?.observations ? tp('实时属性') : `${tp('实时属性')} (${propertyRows.value.length})` },
    { key: 'shadow', label: tp('状态影子') },
    { key: 'control', label: `${tp('控制面板')} (${controlCount.value})` }
  ]
})

function switchActiveTab(key) {
  if (tabs.value.some(t => t.key === key)) {
    activeTab.value = key
  }
}

watch(tabs, nextTabs => {
  if (!nextTabs.some(t => t.key === activeTab.value)) {
    activeTab.value = nextTabs[0]?.key || 'properties'
  }
}, { immediate: true })

watch(activeTab, tab => {
  emit('tab-change', tab)
})

const switcherMainActive = computed(() => !isSubDevice.value)
const switcherMainTargetId = computed(() => (props.parentDevice?.deviceId ? props.parentDevice.deviceId : ''))
const switcherMainLabel = computed(() => {
  if (props.parentDevice?.deviceId) {
    return `${tp('主设备')}: ${props.parentDevice.deviceName || props.parentDevice.deviceId}`
  }
  return tp('主设备')
})

const switcherSubItems = computed(() => {
  if (props.parentDevice?.deviceId && props.siblingSubDevices?.length) {
    return props.siblingSubDevices
  }
  return Array.isArray(props.subDevices) ? props.subDevices : []
})

const hasSubDeviceTopology = computed(() => (
  switcherSubItems.value.length > 0 || Boolean(props.parentDevice?.deviceId)
))
const showSwitcher = computed(() => hasSubDeviceTopology.value)

function subDotClass(status) {
  const s = String(status || '').toUpperCase()
  if (s === 'ONLINE') return 'is-online'
  if (s === 'OFFLINE') return 'is-offline'
  return 'is-unknown'
}

function enumOptions(prop) {
  const map = prop?.specs?.enumMap
  if (!map || typeof map !== 'object') return []
  return Object.entries(map).map(([value, label]) => ({ value, label: `${label} (${value})` }))
}

function syncDrafts() {
  for (const row of propertyRows.value) {
    if (!row.isWritable) continue
    const val = row.hasDesired ? row.desiredValue : (row.missing ? (row.dataType === 'BOOL' ? false : '') : row.rawValue)
    desiredDraft[row.identifier] = row.dataType === 'BOOL' ? Boolean(val) : (val ?? '')
  }
  for (const key of Object.keys(serviceParams)) {
    delete serviceParams[key]
  }
  for (const svc of tslServices.value) {
    const bucket = {}
    for (const p of (svc.inputParams || [])) {
      bucket[p.identifier] = String(p.dataType || '').toUpperCase() === 'BOOL' ? false : ''
    }
    serviceParams[svc.identifier] = bucket
  }
  const targetId = String(props.initialTarget || '').trim()
  if (targetId && numericProperties.value.some(p => p.identifier === targetId)) {
    selectedMetric.value = targetId
  } else if (!selectedMetric.value || !numericProperties.value.some(p => p.identifier === selectedMetric.value)) {
    selectedMetric.value = numericProperties.value[0]?.identifier || ''
  }
  if (targetId) {
    highlightedTarget.value = targetId
    if (activeTab.value === 'control') {
      nextTick(() => {
        const el = document.querySelector(`[data-control-target="${targetId.replace(/"/g, '')}"]`)
        if (el && typeof el.scrollIntoView === 'function') {
          el.scrollIntoView({ behavior: 'smooth', block: 'center' })
        }
      })
    }
  }
}

watch(
  () => [props.runtimeProfile, activeDeviceId.value],
  () => {
    syncDrafts()
    const viewingProps = (props.tabLayout === 'grouped' && activeTab.value === 'status' && statusSubTab.value === 'properties')
      || (props.tabLayout !== 'grouped' && activeTab.value === 'properties')
    if (viewingProps && isBound.value && selectedMetric.value) {
      void loadTelemetry()
    }
  },
  { immediate: true, deep: false }
)

watch([activeTab, statusSubTab], ([tab, subTab]) => {
  const viewingProps = (props.tabLayout === 'grouped' && tab === 'status' && subTab === 'properties')
    || (props.tabLayout !== 'grouped' && tab === 'properties')
  if (viewingProps && isBound.value) {
    void loadTelemetryStore()
    if (selectedMetric.value) {
      void loadTelemetry()
    }
  }
}, { immediate: true })

async function loadTelemetryStore() {
  if (telemetryStore.value) return
  try {
    const res = await getTelemetryStoreStatus()
    telemetryStore.value = res?.data || null
  } catch { /* Non-fatal metadata badge */ }
}

async function loadTelemetry() {
  const id = activeDeviceId.value
  const metric = selectedMetric.value
  if (!isBound.value || !id || !metric) {
    telemetryPoints.value = []
    telemetryError.value = ''
    return
  }
  const seq = ++telemetrySeq
  telemetryLoading.value = true
  telemetryError.value = ''
  try {
    const res = await getIotDeviceTelemetry(id, { identifier: metric, limit: 60 })
    if (seq !== telemetrySeq) return
    telemetryPoints.value = Array.isArray(res?.data) ? res.data : []
  } catch (err) {
    if (seq !== telemetrySeq) return
    telemetryPoints.value = []
    telemetryError.value = err?.response?.data?.msg || err?.message || tp('加载历史采样数据失败')
  } finally {
    if (seq === telemetrySeq) telemetryLoading.value = false
  }
}

const chartBounds = computed(() => {
  const vals = telemetryPoints.value.map(p => Number(p.valueNum)).filter(v => Number.isFinite(v))
  if (!vals.length) return { min: 0, max: 100, actualMin: 0, actualMax: 0 }
  const min = Math.min(...vals)
  const max = Math.max(...vals)
  return { min, max: max === min ? min + 1 : max, actualMin: min, actualMax: max }
})

const chartCoords = computed(() => {
  const pts = telemetryPoints.value.filter(p => Number.isFinite(Number(p.valueNum)))
  if (!pts.length) return []
  const { min, max } = chartBounds.value
  return pts.map((p, idx) => {
    const x = pts.length === 1 ? 340 : (20 + (idx / (pts.length - 1)) * 640)
    const y = 130 - ((Number(p.valueNum) - min) / (max - min)) * 100
    return { x: Number(x.toFixed(1)), y: Number(y.toFixed(1)) }
  })
})

const chartPolyline = computed(() => chartCoords.value.map(c => `${c.x},${c.y}`).join(' '))
const chartAreaPath = computed(() => {
  const pts = chartCoords.value
  if (pts.length < 2) return ''
  const line = pts.map(c => `L ${c.x} ${c.y}`).join(' ')
  return `M ${pts[0].x} 130 L ${pts[0].x} ${pts[0].y} ${line} L ${pts[pts.length - 1].x} 130 Z`
})

function coerceByDataType(dataType, rawVal) {
  const dt = String(dataType || '').toUpperCase()
  if (dt === 'BOOL') return Boolean(rawVal)
  if (dt === 'INT' || dt === 'INTEGER' || dt === 'LONG') {
    const n = Number.parseInt(String(rawVal), 10)
    return Number.isNaN(n) ? rawVal : n
  }
  if (['DOUBLE', 'FLOAT', 'NUMERIC', 'NUMBER'].includes(dt)) {
    const n = Number(rawVal)
    return Number.isNaN(n) ? rawVal : n
  }
  return rawVal
}

function commandPillClass(status) {
  const s = String(status || '').toUpperCase()
  if (s === 'FAILED' || s === 'TIMEOUT') return 'is-red'
  if (s === 'PENDING' || s === 'UNKNOWN') return 'is-amber'
  return 'is-green'
}

async function submitDesired(row, rawVal) {
  if (!activeDeviceId.value || !row?.identifier) return
  busyKey.value = `prop:${row.identifier}`
  try {
    const res = await setIotDeviceDesired(activeDeviceId.value, {
      [row.identifier]: coerceByDataType(row.dataType, rawVal)
    })
    const status = String(res?.data?.status || '').toUpperCase()
    if (status === 'PENDING') {
      ElMessage.warning(res?.data?.errorMessage || tp('设备当前离线，期望值已暂存待同步'))
    } else if (status === 'UNKNOWN') {
      ElMessage.warning(res?.data?.errorMessage || tp('指令结果未确认，请回读核实'))
    } else {
      ElMessage.success(`${tp('已下发期望属性')} ${row.name}`)
    }
    emit('updated', activeDeviceId.value)
    return true
  } catch (err) {
    if (row.dataType === 'BOOL') desiredDraft[row.identifier] = !rawVal
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('下发期望值失败'))
    return false
  } finally {
    busyKey.value = ''
  }
}

function openDesiredDialog(row) {
  desiredDialog.prop = row
  const initVal = row.hasDesired ? row.desiredValue : (row.missing ? (row.dataType === 'BOOL' ? false : '') : row.rawValue)
  desiredDialog.value = row.dataType === 'BOOL' ? Boolean(initVal) : (initVal ?? '')
  desiredDialog.visible = true
}

async function confirmDesiredDialog() {
  if (!desiredDialog.prop) return
  const ok = await submitDesired(desiredDialog.prop, desiredDialog.value)
  if (ok) desiredDialog.visible = false
}

async function runService(svc) {
  if (!activeDeviceId.value || !svc?.identifier) return
  busyKey.value = `svc:${svc.identifier}`
  try {
    const params = {}
    const draft = serviceParams[svc.identifier] || {}
    for (const p of (svc.inputParams || [])) {
      const val = draft[p.identifier]
      if (val !== '' && val !== undefined) {
        params[p.identifier] = coerceByDataType(p.dataType, val)
      }
    }
    const res = await invokeIotDeviceService(activeDeviceId.value, svc.identifier, params)
    const status = String(res?.data?.status || '').toUpperCase()
    if (status === 'PENDING') {
      ElMessage.warning(res?.data?.errorMessage || tp('设备当前离线，服务指令已暂存待同步'))
    } else {
      ElMessage.success(`${tp('服务指令已下发')}: ${svc.name || svc.identifier}`)
    }
    emit('updated', activeDeviceId.value)
  } catch (err) {
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('指令下发失败'))
  } finally {
    busyKey.value = ''
  }
}

async function focusTrend(identifier) {
  selectedMetric.value = identifier
  await loadTelemetryStore()
  await loadTelemetry()
  await nextTick()
  trendCardRef.value?.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
}

async function copyShadowJson() {
  try {
    await navigator.clipboard.writeText(shadowJsonPreview.value)
    ElMessage.success(tp('已复制到剪贴板'))
  } catch {
    ElMessage.warning(tp('复制失败，请手动选中复制'))
  }
}

function openModelEditor() {
  if (!props.allowNavigation || !boundProduct.value?.id) return
  if (props.mode === 'modal') {
    const url = router.resolve(`/device-models/${encodeURIComponent(boundProduct.value.id)}/edit`).href
    window.open(url, '_blank', 'noopener')
    return
  }
  router.push(`/device-models/${encodeURIComponent(boundProduct.value.id)}/edit`)
}

function onModelBound(updatedProfile) {
  emit('model-bound', updatedProfile)
  emit('updated', activeDeviceId.value)
}

function setActiveTab(tabKey) {
  if (!tabKey) return
  if (isGroupedDrawer.value && (tabKey === 'properties' || tabKey === 'shadow')) {
    activeTab.value = 'status'
    statusSubTab.value = tabKey
    return
  }
  activeTab.value = tabKey
}

function setControlSubTab(subKey) {
  if (subKey === 'smart' || subKey === 'tsl') {
    controlSubTab.value = subKey
  }
}

function selectRailItem(tab, subTab = '') {
  activeTab.value = tab
  if (tab === 'status' && (subTab === 'properties' || subTab === 'shadow')) {
    statusSubTab.value = subTab
  }
  if (tab === 'control' && (subTab === 'smart' || subTab === 'tsl')) {
    controlSubTab.value = subTab
  }
}

defineExpose({
  setActiveTab,
  setControlSubTab
})
</script>

<style scoped>
.udd-root {
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-width: 0;
}

.udd-root.is-modal {
  gap: 11px;
}

.udd-identity-card {
  background: #f8fafd;
  border: 1px solid #e6edf7;
  border-radius: 10px;
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.udd-root.is-modal .udd-identity-card {
  padding: 11px 15px;
  gap: 6px;
}

.udd-root.is-page .udd-identity-card {
  background: #ffffff;
  border-color: #eef1f7;
  padding: 16px 20px;
  box-shadow: 0 1px 4px rgba(15, 23, 42, 0.03);
}

.udd-breadcrumb-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.udd-back-link {
  border: 0;
  background: transparent;
  padding: 0;
  color: #2468f2;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
}

.udd-back-link:hover {
  text-decoration: underline;
}

.udd-parent-ref {
  font-size: 12.5px;
  color: #64748b;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.udd-identity-main {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.udd-identity-left {
  display: flex;
  flex-direction: column;
  gap: 7px;
  min-width: 0;
  flex: 1;
}

.udd-title-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.udd-device-title {
  margin: 0;
  font-size: 18px;
  font-weight: 700;
  color: #0f172a;
  line-height: 1.3;
}

.udd-id-chip {
  padding: 2px 8px;
  border-radius: 6px;
  background: #eef2f7;
  color: #475569;
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  font-size: 12px;
}

.udd-online-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 22px;
  padding: 0 9px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
  white-space: nowrap;
}

.udd-online-pill.is-online {
  background: #eaf7f0;
  color: #1f7a4d;
}

.udd-online-pill.is-offline {
  background: #f1f5f9;
  color: #64748b;
}

.udd-online-pill.is-unknown {
  background: #fffbeb;
  color: #b45309;
}

.udd-online-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: currentColor;
}

.udd-model-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 12.5px;
  color: #475569;
}

.udd-model-line :deep(.el-button.is-link) {
  margin: 0;
  padding: 0 2px;
  height: auto;
}

.udd-model-label {
  color: #64748b;
}

.udd-model-name {
  font-weight: 600;
  color: #1e293b;
}

.udd-version-chip {
  padding: 0 7px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  line-height: 18px;
}

.udd-version-chip.is-published {
  background: #eaf7f0;
  color: #1f7a4d;
}

.udd-version-chip.is-draft {
  background: #f1f5f9;
  color: #64748b;
}

.udd-unbound-chip {
  padding: 1px 8px;
  border-radius: 999px;
  background: #f1f5f9;
  color: #64748b;
  font-size: 12px;
}

.udd-sep {
  width: 1px;
  height: 12px;
  background: #cbd5e1;
  margin: 0 2px;
}

.udd-modal-parent-inline {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: #64748b;
}

.udd-identity-actions {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.udd-action-btn.el-button {
  height: 32px;
  padding: 0 14px;
  margin: 0;
}

.udd-outline-btn.el-button {
  height: 32px;
  padding: 0 14px;
  margin: 0;
  border-radius: 20px;
  background: #ffffff;
  border-color: #d7e1ef;
  color: #334155;
  font-weight: 500;
}

.udd-outline-btn.el-button:hover {
  border-color: #2468f2;
  color: #2468f2;
  background: #f5f9ff;
}

/* Main / Sub-Device Pill Switcher matching DeviceModelEditor.vue */
.udd-switcher-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  min-width: 0;
}

.udd-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 32px;
  padding: 0 14px;
  border-radius: 999px;
  border: 1px solid #dbe4f2;
  background: #ffffff;
  color: #334155;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition: border-color 0.15s ease, background-color 0.15s ease, color 0.15s ease;
  max-width: 240px;
}

.udd-pill:hover {
  border-color: #93b8ff;
  color: #2468f2;
  background: #f5f9ff;
}

.udd-pill.is-active {
  background: #2468f2;
  border-color: #2468f2;
  color: #ffffff;
  font-weight: 600;
}

.udd-pill-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex-shrink: 0;
  background: #94a3b8;
}

.udd-pill-dot.is-online {
  background: #22a06b;
}

.udd-pill-dot.is-unknown {
  background: #f59e0b;
}

.udd-pill.is-active .udd-pill-dot {
  box-shadow: 0 0 0 2px rgba(255, 255, 255, 0.72);
}

.udd-pill-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* Working Tabs Surface */
.udd-root.is-drawer {
  gap: 12px;
}

.udd-root.is-drawer :deep(.dsb-tile) {
  padding: 10px 13px;
  gap: 4px;
}

.udd-root.is-drawer :deep(.dsb-section) {
  gap: 8px;
}

.udd-root.is-modal :deep(.dsb-tile) {
  padding: 10px 13px;
  gap: 4px;
}

.udd-root.is-modal :deep(.dsb-section) {
  gap: 6px;
}

.udd-root.is-modal .udd-work-card {
  padding: 4px 18px 16px;
}

.udd-root.is-modal .udd-tabs {
  margin-bottom: 12px;
}

.udd-work-card {
  background: #ffffff;
  border: 1px solid #eef1f7;
  border-radius: 10px;
  padding: 6px 18px 18px;
  min-width: 0;
}

.udd-root.is-page .udd-work-card {
  box-shadow: 0 1px 4px rgba(15, 23, 42, 0.03);
  padding: 8px 20px 20px;
}

.udd-tabs {
  margin-bottom: 14px;
}

.udd-tab-panel {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
}

.udd-section {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
}

.udd-descriptions :deep(.el-descriptions__label) {
  width: 132px;
  background: #f8fafd;
  color: #64748b;
  font-weight: 500;
}

.udd-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.udd-toolbar-left,
.udd-toolbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.udd-search-input {
  width: 220px;
}

.udd-search-input :deep(.el-input__wrapper) {
  height: 32px;
}

.udd-filter-pills {
  height: 32px;
  padding: 0 4px;
}

.udd-filter-pills .pro-pill-item {
  font-size: 12px;
  padding: 4px 11px;
  line-height: 1.2;
}

.udd-filter-pills .pro-pill-item.is-active-filter {
  background: #2468f2;
  color: #ffffff;
}

.udd-prop-table :deep(th.el-table__cell) {
  height: 38px;
}

.udd-prop-table :deep(td.el-table__cell) {
  height: 44px;
  padding: 6px 0;
}

.udd-shadow-meta {
  font-size: 12px;
  color: #64748b;
  font-variant-numeric: tabular-nums;
}

.udd-prop-name {
  font-weight: 600;
  color: #1e293b;
}

.udd-mono-id {
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  font-size: 12px;
  color: #64748b;
}

.udd-mono {
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  font-size: 12.5px;
  color: #334155;
  font-variant-numeric: tabular-nums;
}

.udd-val-cell {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.udd-val-live {
  font-weight: 600;
  color: #1d4ed8;
  font-variant-numeric: tabular-nums;
}

.udd-val-missing {
  color: #94a3b8;
}

.udd-delta-hint {
  font-size: 11.5px;
  color: #d97706;
}

.udd-row-actions {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.udd-muted-dash {
  color: #94a3b8;
}

.udd-muted-inline {
  color: #64748b;
  font-size: 12px;
}

.udd-two-line {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.udd-trend-card {
  border: 1px solid #e6edf7;
  border-radius: 10px;
  background: #f8fafd;
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.udd-trend-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.udd-trend-title-group {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.udd-trend-title {
  font-size: 13.5px;
  font-weight: 600;
  color: #1e293b;
}

.udd-chart-stats {
  display: flex;
  align-items: center;
  gap: 14px;
  font-size: 12px;
  color: #64748b;
  font-variant-numeric: tabular-nums;
}

.udd-chart-stats strong {
  color: #0f172a;
}

.udd-trend-body {
  min-height: 120px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.udd-telemetry-svg {
  width: 100%;
  height: 156px;
  display: block;
}

.udd-empty-chart {
  color: #94a3b8;
  font-size: 13px;
  padding: 28px 0;
  text-align: center;
}

.udd-json-box {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.udd-json-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12.5px;
  font-weight: 600;
  color: #475569;
}

.udd-terminal {
  min-height: 140px;
  max-height: 280px;
  overflow: auto;
  margin: 0;
}

.udd-control-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.udd-control-card {
  border: 1px solid #e6edf7;
  border-radius: 10px;
  background: #f8fafd;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.udd-control-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}

.udd-control-title {
  font-size: 13.5px;
  font-weight: 600;
  color: #0f172a;
}

.udd-svc-params {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.udd-param-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.udd-param-label {
  min-width: 78px;
  font-size: 12px;
  color: #475569;
}

.udd-param-current {
  font-size: 12px;
  color: #64748b;
}

.udd-param-current strong {
  color: #1e293b;
}

.udd-control-foot {
  display: flex;
  justify-content: flex-end;
}

.udd-muted-empty {
  padding: 18px;
  border-radius: 8px;
  background: #f8fafc;
  color: #64748b;
  font-size: 13px;
  text-align: center;
}

.udd-unbound-panel {
  padding: 12px 0;
}

.udd-desired-form {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.udd-desired-meta {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #f8fafd;
  border: 1px solid #e6edf7;
  font-size: 12.5px;
  color: #475569;
}

.udd-control-card.is-target-highlight {
  border-color: #2563eb;
  box-shadow: 0 0 0 3px rgba(37, 99, 235, 0.2);
}

.udd-subtab-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  padding: 12px 18px 0;
}

.udd-unbound-inline-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  padding: 10px 14px;
  border-radius: 8px;
  border: 1px dashed #cbd5e1;
  background: #f8fafc;
  color: #475569;
  font-size: 13px;
}

.udd-control-subtab-bar {
  padding: 0 0 12px;
  border-bottom: 1px solid #eef2f7;
  margin-bottom: 14px;
}

.udd-control-extra-wrap {
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px solid #eef2f7;
}

/* Arco / Linear Grouped Drawer Workspace */
.udd-root.is-grouped-drawer {
  gap: 0;
  height: 100%;
  min-height: 0;
  background: #ffffff;
  overflow: hidden;
}

.udd-drawer-top {
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
  background: #ffffff;
}

.udd-drawer-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 20px;
  min-width: 0;
}

.udd-drawer-id-wrap {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
  flex: 1;
}

.udd-drawer-badge {
  width: 36px;
  height: 36px;
  border-radius: 8px;
  background: #f0f5ff;
  border: 1px solid #d6e4ff;
  color: #2468f2;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.udd-drawer-meta {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.udd-drawer-title-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  min-width: 0;
}

.udd-drawer-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: #0f172a;
  line-height: 22px;
  letter-spacing: -0.01em;
}

.udd-drawer-id {
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  font-size: 12px;
  color: #475569;
  background: #f1f5f9;
  border: 1px solid #e2e8f0;
  border-radius: 6px;
  padding: 1px 7px;
  line-height: 18px;
}

.udd-role-tag {
  font-size: 11.5px;
  font-weight: 500;
  color: #475569;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 6px;
  padding: 1px 7px;
  line-height: 18px;
  white-space: nowrap;
}

.udd-drawer-model-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 12.5px;
  color: #64748b;
  line-height: 18px;
}

.udd-unbound-inline {
  color: #64748b;
}

.udd-dot-sep {
  color: #cbd5e1;
}

.udd-text-link {
  border: 0;
  background: transparent;
  padding: 0;
  font-size: 12.5px;
  font-weight: 500;
  color: #2468f2;
  cursor: pointer;
}

.udd-text-link:hover {
  color: #1d4ed8;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.udd-drawer-actions {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.udd-btn-ghost {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 32px;
  padding: 0 12px;
  border-radius: 8px;
  border: 1px solid #e2e8f0;
  background: #ffffff;
  color: #334155;
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  transition: border-color 0.14s ease, background-color 0.14s ease, color 0.14s ease;
}

.udd-btn-ghost:hover:not(:disabled) {
  background: #f8fafc;
  border-color: #cbd5e1;
  color: #0f172a;
}

.udd-btn-ghost.is-danger {
  color: #dc2626;
  border-color: #fecaca;
}

.udd-btn-ghost.is-danger:hover:not(:disabled) {
  background: #fef2f2;
  border-color: #fca5a5;
}

.udd-btn-ghost:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.udd-action-vdiv {
  width: 1px;
  height: 18px;
  background: #e2e8f0;
  margin: 0 2px;
}

.udd-icon-close {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  border: 1px solid transparent;
  background: transparent;
  color: #64748b;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transition: background-color 0.14s ease, color 0.14s ease;
}

.udd-icon-close:hover {
  background: #f1f5f9;
  color: #0f172a;
}

.udd-spin {
  animation: udd-rotate 0.85s linear infinite;
}

@keyframes udd-rotate {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}

.udd-drawer-switcher {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  padding: 0 20px 12px;
}

.udd-switch-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  padding: 0 11px;
  border-radius: 8px;
  border: 1px solid #e2e8f0;
  background: #ffffff;
  color: #475569;
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  max-width: 240px;
  transition: all 0.14s ease;
}

.udd-switch-chip:hover {
  border-color: #93b8ff;
  color: #2468f2;
  background: #f5f9ff;
}

.udd-switch-chip.is-active {
  background: #eff5ff;
  border-color: #bfd6ff;
  color: #1d4ed8;
  font-weight: 600;
}

.udd-drawer-shell {
  display: grid;
  grid-template-columns: 220px minmax(0, 1fr);
  flex: 1;
  min-height: 0;
  overflow: hidden;
  background: #ffffff;
}

.udd-nav-rail {
  display: flex;
  flex-direction: column;
  gap: 18px;
  padding: 16px 12px;
  background: #fafbfd;
  border-right: 1px solid #e6ecf5;
  overflow-y: auto;
  min-width: 0;
}

.udd-nav-group {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.udd-nav-group-label {
  padding: 0 10px 4px;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.02em;
  color: #8a94a6;
}

.udd-nav-item {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 34px;
  padding: 0 10px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: #475569;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  text-align: left;
  width: 100%;
  transition: background-color 0.14s ease, color 0.14s ease;
}

.udd-nav-item:hover {
  background: #f1f5f9;
  color: #0f172a;
}

.udd-nav-item.is-active {
  background: #ebf2ff;
  color: #2468f2;
  font-weight: 600;
}

.udd-nav-ico {
  flex-shrink: 0;
  color: #64748b;
}

.udd-nav-item.is-active .udd-nav-ico {
  color: #2468f2;
}

.udd-nav-text {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.udd-nav-badge {
  flex-shrink: 0;
  min-width: 20px;
  height: 18px;
  padding: 0 6px;
  border-radius: 999px;
  background: #edf2f7;
  color: #64748b;
  font-size: 11px;
  font-weight: 600;
  line-height: 18px;
  text-align: center;
  font-variant-numeric: tabular-nums;
}

.udd-nav-item.is-active .udd-nav-badge {
  background: #dbeafe;
  color: #1d4ed8;
}

.udd-nav-badge.is-amber {
  background: #fef3c7;
  color: #b45309;
}

.udd-drawer-main {
  min-width: 0;
  min-height: 0;
  overflow-y: auto;
  padding: 20px 24px 28px;
  background: #ffffff;
}

.udd-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px 14px;
}

.udd-section-head-left,
.udd-section-head-right {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.udd-section-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: #0f172a;
  line-height: 22px;
}

.udd-meta-chip {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: 6px;
  background: #f1f5f9;
  color: #475569;
  font-size: 11.5px;
  font-weight: 500;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.udd-meta-chip.is-green {
  background: #eaf7f0;
  color: #1f7a4d;
}

.udd-meta-chip.is-amber {
  background: #fff7e6;
  color: #b45309;
}

.udd-drawer-search {
  width: 210px;
}

.udd-drawer-search :deep(.el-input__wrapper) {
  height: 32px;
  border-radius: 8px;
  box-shadow: 0 0 0 1px #e2e8f0 inset;
  background: #ffffff;
}

.udd-drawer-search :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 1px #2468f2 inset, 0 0 0 3px rgba(36, 104, 242, 0.12);
}

.udd-search-ico {
  color: #94a3b8;
}

/* Arco-style recessed segmented control */
.udd-seg-control {
  display: inline-flex;
  align-items: center;
  padding: 3px;
  border-radius: 8px;
  background: #f1f5f9;
  gap: 2px;
  height: 32px;
  box-sizing: border-box;
}

.udd-seg-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 26px;
  padding: 0 10px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: #64748b;
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
  transition: background-color 0.14s ease, color 0.14s ease, box-shadow 0.14s ease;
}

.udd-seg-btn:hover {
  color: #0f172a;
}

.udd-seg-btn.is-active {
  background: #ffffff;
  color: #0f172a;
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.08);
}

/* Clean hairline table & cards inside grouped drawer */
.udd-root.is-grouped-drawer .udd-prop-table,
.udd-root.is-grouped-drawer .udd-drawer-main :deep(.pro-table) {
  --el-table-border-color: #eef2f7;
  --el-table-header-bg-color: transparent;
  border: 0;
}

.udd-root.is-grouped-drawer .udd-drawer-main :deep(.el-table::before),
.udd-root.is-grouped-drawer .udd-drawer-main :deep(.el-table__inner-wrapper::before) {
  background-color: #eef2f7;
}

.udd-root.is-grouped-drawer .udd-drawer-main :deep(th.el-table__cell) {
  background: transparent;
  color: #64748b;
  font-size: 12px;
  font-weight: 500;
  border-bottom: 1px solid #e6ecf5;
}

.udd-root.is-grouped-drawer .udd-drawer-main :deep(td.el-table__cell) {
  border-bottom: 1px solid #f1f5f9;
}

.udd-root.is-grouped-drawer .udd-trend-card {
  background: #ffffff;
  border: 1px solid #e6ecf5;
  border-radius: 10px;
}

.udd-root.is-grouped-drawer .udd-control-card {
  background: #fafbfd;
  border: 1px solid #e6ecf5;
  border-radius: 10px;
}

.udd-root.is-grouped-drawer .udd-control-card :deep(.el-button) {
  border-radius: 8px;
}

.udd-work-inner {
  min-width: 0;
}

@media (max-width: 900px) {
  .udd-control-grid {
    grid-template-columns: 1fr;
  }

  .udd-drawer-shell {
    grid-template-columns: 1fr;
    grid-template-rows: auto minmax(0, 1fr);
  }

  .udd-nav-rail {
    flex-direction: row;
    align-items: center;
    gap: 10px;
    padding: 8px 14px;
    border-right: 0;
    border-bottom: 1px solid #e6ecf5;
    overflow-x: auto;
    overflow-y: hidden;
  }

  .udd-nav-group {
    flex-direction: row;
    align-items: center;
    gap: 4px;
    flex-shrink: 0;
  }

  .udd-nav-group-label {
    display: none;
  }

  .udd-nav-item {
    width: auto;
    height: 30px;
    padding: 0 10px;
    flex-shrink: 0;
  }

  .udd-drawer-main {
    padding: 16px;
  }
}
</style>
