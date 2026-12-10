# VLStream-Cloud-Pro 总规划与 Sprint 1 实施蓝图（融合 AIoT 物模型 + MasterGo Pro 设计稿）

> **文档性质**：本文件是 `D:\work\ide\WorkSpace\VLStream-Pro` 仓库的**唯一主开发纲领**，完整融合：
> 1. **标准版架构与源码底座**（`Java 8 / Spring Boot 2.7 / RuoYi-Flowable-Plus / Vue 3 / EMQX / WVP / ZLMediaKit / MySQL / Redis / MinIO`，见 `BUSINESS_CONTEXT.md`、`BUSINESS_PROCESSES.md`、`docs/VLS-Protocol.md`）；
> 2. **视物融合 AIoT 顶层规格**（2016 COE 物联平台“三类交互 × 三类数据通道 × 直连/网关拓扑 × 南北向”思想现代化重构 + 产品/物模型/Trait 积木/设备总账/设备影子 + VLS-Protocol v3.0 向下兼容 v2.2）；
> 3. **33 张 MasterGo Pro 设计稿**（`Antigravity/pro-designs/download/`：工作台·服务商城 4 张 + 视频汇聚·设备模型 29 张，含全部缺陷纠偏与安全加固）。

---

## 0. 同源双仓机制与 `upstream` 上游同步规范

### 0.1 已核实的双仓血缘关系

- **当前仓库 `D:\work\ide\WorkSpace\VLStream-Pro`**：已通过同源接轨（`upstream` → `https://github.com/OortCloudGroup/VLStream-Cloud.git`）把 `main` 分支起点无损接到标准版提交 **`4e36a777b71d80f38d19c1f0feb3a10dc0e9fe62`**，共享标准版完整 Git 祖先链，后续可直接通过 `git fetch upstream main` / `git merge upstream/main` 同步标准版 bugfix 与特性演进。
- **独立运行与开发边界**：Pro 设计稿位于 `Antigravity/pro-designs/download/*.png`（已纳入 `.gitignore` 不进 Git），总纲文档为 `docs/VLSTREAM_PRO_MASTER_PLAN.md`；绝不直接修改原目录 `d:\work\ide\WorkSpace\VLStream-Cloud`。

### 0.2 Phase 0（S1-0）与 `upstream` 上游同步流程

Pro 作为 `VLStream-Cloud` 的**同源演进仓**，底座接入与后续上游同步按以下标准 Git 流程执行（使用 `pwsh`）：

```powershell
# 1. 绑定上游标准版远端仓库（仅需配置一次）
git remote add upstream https://github.com/OortCloudGroup/VLStream-Cloud.git

# 2. 日常拉取并合并标准版更新（如本地网络受限也可临时 fetch D:\work\ide\WorkSpace\VLStream-Cloud）
git fetch upstream main
git merge upstream/main
```

> **说明**：Pro 仓库已完整继承标准版 `.gitignore`、`AGENTS.md`、`BUSINESS_CONTEXT.md`、`BUSINESS_PROCESSES.md`、`tools/check-database-migrations.ps1`、前后端源码与截至 `V1_2_0_089` 的全部 Flyway 迁移；为防止与上游未来继续递增的 `V1_2_0_09x+` 脚本撞号，Pro 全部增量 SQL 统一使用 **`V2_0_0_001+`** 独立高号段，并在 `ruoyi-admin` 中默认开启 `spring.flyway.out-of-order: true`。

### 0.3 编译与工程硬约束（沿用标准版规范）

- **PowerShell**：必须使用系统环境变量中的 `pwsh`。
- **JDK 版本**：严格按 `VLStream-Cloud-Backend-Server/vls-stream/pom.xml` 中 `<java.version>1.8</java.version>` 使用 **JDK 8**（`C:\Users\oort\.jdks\corretto-1.8.0_442`）。
- **后端构建/测试**：在 `VLStream-Cloud-Backend-Server/vls-stream` 下执行 `mvn -ntp -Pdev test` / `mvn -ntp -Pdev clean package`。
- **前端构建/校验**：在 `VLStream-Web/VLStream-ui` 下执行 `npm run lint` 与 `npm run build`（VM 部署打包用 `npm run build:vm`）。
- **数据库迁移**：所有 DDL/初始化数据必须使用 Pro 独立号段新增 Flyway 迁移（`V2_0_0_001+`），并保持 `spring.flyway.out-of-order: true` 以兼容上游持续合入的 `V1_2_0_09x+`，绝不修改既有迁移，完成后必跑 `pwsh -File tools/check-database-migrations.ps1`。
- **Git 锁安全**：只读 Git 命令带 `GIT_OPTIONAL_LOCKS=0`；新增正式源码与文档按规范加入 Git，测试临时文件放 `Antigravity/` 并在验证后清理。

---

## 1. 总体产品定位与五层融合架构

**核心目标**：在 `VLStream-Cloud` 成熟企业级底座（多租户、Sa-Token、EMQX MQTT、WVP/ZLM、训练/OM/云端 AI、主动安全/Flowable 工单）之上，打造 **VLStream-Cloud-Pro ——「视物融合统一 AIoT 物模型平台 + 商业化服务商城」**：

1. **物联网一核统管（设备模型底座）**：
   - 拆开 **产品（模具 `iot_product`）** 与 **设备（个体 `iot_device`）**，区分 **直连设备** 与 **网关 + 子设备** 拓扑；
   - 摄像头不再是孤立硬编码，而是**挂载了标准能力积木（Trait：`basic_hardware`、`video_stream`、`ptz_control`、`recording`、`edge_ai`、`ota`）的复合型物模型产品**；
   - 翻转设备主从关系：**`iot_device`（VLStream-Cloud-Pro 统一设备注册中心）为全品类设备唯一权威总账**，WVP 下沉为挂载了 `video_stream` Trait 设备的“南向视频协议与媒体面适配器”。
2. **控制面与数据面严格分离**：
   - 小数据（属性、状态、控制、告警、影子）走 **MQTT（v3.0 兼容 v2.2）/ JSON**；
   - 大文件（抓拍、模型 `.om`/`.pt`、OTA 固件、录像归档）走 **对象存储（MinIO/S3）+ 短期签名 URL**；
   - 音视频实时流走 **独立媒体面（WVP + ZLMediaKit / WebRTC）**，物模型只存通道元数据与信令控制，绝不把视频流塞进 MQTT。
3. **商业化变现外壳（工作台 · 服务商城）**：
   - 把底层的平台录像、4G 物联网卡、端侧/云端 AI 检测包装成「**云存储 / 流量套餐 / 智能服务**」三类货架 SKU，通过统一的「订阅订单 → 设备权益许可（License）→ 底层执行门禁/自动下发」闭环交付。

```mermaid
flowchart TB
  subgraph North["1. 北向与前端交互层 (Vue 3 + Open API)"]
    WS["工作台首页 + 服务商城\n(云存储 / 流量套餐 / 智能服务)"]
    DM["视频汇聚 -> 设备模型\n(元件详情 / TSL与Trait / 主表状态表控制面板 / 业务From-To-Feed)"]
    DYN["Schema 驱动通用设备详情与操控面板\n(摄像头自动出现视频播放与云台)"]
    OPEN["北向 Open API / Webhook (Phase 4)"]
  end

  subgraph Biz["2. Pro 核心业务控制面 (ruoyi-vlstream 新增 pro.iot & pro.mall)"]
    REG["统一设备注册中心 + 网关/子设备拓扑\n(iot_product / iot_thing_model / iot_device / iot_device_shadow)"]
    RULE["规则引擎 / 触发器 / 定时下发 / 模拟 Feed"]
    MALL["订阅与设备权益中心\n(SKU / 订单 / Entitlement / SIM台账 / 智能服务编排)"]
  end

  subgraph South["3. 南向协议与媒体适配层"]
    MQTT["EMQX MQTT 总线\n(VLS-Protocol v3.0 + 100% 兼容 v2.2)"]
    CODEC["可插拔协议适配 & 沙箱编解码\n(JSONPath / TCP标签 / 受限沙箱Lua)"]
    WVP["WVP + ZLMediaKit 视频适配器\n(GB28181级联 / RTSP / ONVIF / CameraRTC / 多路转推)"]
  end

  subgraph Store["4. 冷热分层存储与既有 AI 底座"]
    MYSQL["MySQL 关系配置 & Flyway\n(产品/物模型/设备/规则/商城)"]
    REDIS["Redis 热快照\n(在线态 / 设备影子缓存)"]
    TSDB["时序存储抽象 IotTelemetryStore\n(V1: MySQL索引表 -> V2/V3: TDengine)"]
    MINIO["MinIO / S3\n(抓拍 / 录像 / 模型 / 固件)"]
    STD["既有 AI 与事件工单底座\n(PlatformRecording / CloudAi / ModelDispatch / Flowable)"]
  end

  WS --> MALL
  DM --> REG
  DM --> RULE
  DYN --> REG
  MALL --> STD
  REG --> MYSQL
  REG --> REDIS
  REG --> WVP
  RULE --> TSDB
  RULE --> STD
  MQTT --> CODEC
  CODEC --> REG
  CODEC --> TSDB
  WVP --> MINIO
```

---

## 2. 已确认的 4 项关键决策与工程红线（不可推翻）

### 2.1 四项用户已拍板决策

| 决策项 | 已确认方案 | 执行要求 |
| --- | --- | --- |
| **1. 目标工程** | **`D:\work\ide\WorkSpace\VLStream-Pro`** | 在该新仓库基于 `VLStream-Cloud` 纯净 `HEAD` 起步演进，不改动原标准版仓库正在进行的开发 |
| **2. 第一刀（Sprint 1）范围** | **双轨并行同时落地** | **Track A**：阶段一物模型内核（产品/TSL/Trait/设备总账/影子/MQTT v3.0 兼容 v2.2/3 样板产品）+ 设备模型前端；<br>**Track B**：工作台二级侧栏 + 首页审批真实化 + 服务商城（云存储/流量套餐/智能服务）全栈与前端 |
| **3. 时序数据存储（V1）** | **`IotTelemetryStore` 抽象接口 + MySQL 轻量索引表** | V1 不强制引入 TDengine/TimescaleDB 新中间件，保证当前环境零依赖可跑可测；业务代码严禁直连 SQL 写死，必须走 `IotTelemetryStore` 以便后续无痛切换 TDengine |
| **4. 范围裁剪与首批样板** | **裁剪 2016 COE 重资产 + 内置 3 类样板产品** | 内置官方样板：**① AI 摄像机**（挂载全部 6 个视频/AI/OTA Trait）、**② 温湿度环境传感器**（遥测属性+告警）、**③ 智能开关/边缘网关及子设备**（开关控制+网关代理拓扑） |

### 2.2 工程与安全红线（开发 AI 必须一票否决）

1. **永久裁剪（禁止开发）**：
   - 2016 COE 文档中的：**硬件 PCB/BOM 元件库、芯片级自动生成固件工厂、独立原生「芯随大 APP」、AR 扫码联动**；
   - MasterGo 设计图中的：**上传 `.so` / `.dll` 原生二进制动态库作为解释器**（严重 RCE 与宿主机崩溃风险，只允许 JSONPath 映射或受限无 I/O 沙箱脚本）；
   - MasterGo 设计图中的：**按物模型动态 `CREATE TABLE` 物理表** 与 **自研拖拽式低代码表单设计器**（改为 TSL 元数据 Schema + 前端动态渲染标准表单/图表/控制面板）。
2. **防止接口命名撞车**：
   - 标准版现有 `VlsDeviceModelController`（`/vlsDeviceModels`）管理的是**“单台摄像机上部署的 AI 模型列表”**；
   - **严禁占用或修改 `/vlsDeviceModels`**！Pro 新建的“设备物模型”与“服务商城”分别使用独立前缀 **`/vls/iot/**`** 与 **`/vls/mall/**`**。
3. **SSRF 与任意文件写入防护**：
   - `To -> API Webhook` 必须拦截回环/内网保留网段（`127.0.0.1`、`169.254.169.254`、RFC1918 等），除非超管白名单显式放行；
   - `To -> 文件` 禁止填写服务器本地任意磁盘路径，只允许选择受控 `sys_oss_config` 对象存储配置 + 强制租户前缀。
4. **多租户与权属权威红线**：
   - 所有产品、物模型、设备、影子、遥测、订单、权益、SIM 卡、触发器必须从**服务端可信会话**取 `tenantId` 与 `userId`，严禁接受前端传参越权；
   - 菜单迁移必须兼容标准版 `vls_default_member_menu_sync`（`V1_2_0_085`）自动授权规则。

---

## 3. 33 张 MasterGo 设计稿 ↔ AIoT 物模型映射与缺陷纠偏清单

> **核心映射逻辑**：MasterGo 中的「设备模型」就是新架构里的 **产品（`iot_product`）+ 物模型（`iot_thing_model`）+ 南北向编排规则**；文件名前缀误标为 `创建主表-3.png` ~ `静态数据(JSON)-To-*.png` 的截图实际上全属于第 5 个 Tab「业务」。

### 3.1 设计图概念到 AIoT 领域模型的完整映射

| MasterGo 设计图模块（33 张） | 对应 AIoT 领域概念 | 设计图缺陷审查与开发必做纠偏 |
| --- | --- | --- |
| `工作台.png` | 工作台首页 | 保留布局；将标准版 `Workspace.vue` 中写死的 `12/4/76` KPI 与 `我的待审核` 接入真实 `VlsCameraApplyController` 与设备共享审批；放开 `layout/index.vue` 工作台左侧栏 |
| `工作台-云存储.png` | 订阅权益中心（`CLOUD_STORAGE`） | **纠偏**：顶部 KPI「服务中」「即将到期」错写了 `1,286 GB / 9 张卡`，改为真实 `台数`；录像存储量从 `vls_platform_record_segment` 真实汇总；作为 `PlatformRecordingService` 前置门禁 |
| `工作台-流量套餐.png` | SIM 卡台账 & `SimCarrierProvider` SPI | **纠偏**：`50GB` 已用 `36GB` 进度条错标 `92%`，改由后端返回 `usedMb/totalMb` 精确计算（72%）；新增手动录入/导入 ICCID 与 `ManualMockSimProvider` |
| `工作台-智能服务.png` | 技能商城 & `SmartServiceProvisioner` | **纠偏**：分组角标 `12 项` 与实际 `11/4` 不符；「近期上线」4 张卡片描述直接复制粘贴自第一行，改由 `vls_service_catalog` 驱动；**补齐开通后的「选设备+画 ROI 区域」绑定抽屉**，自动路由至标准版 `CloudDeviceController`(人流统计) / `CloudAiController` / `VlsModelDispatchController` |
| `视频汇聚-设备模型.png` & `新建模型.png` | 产品目录 (`iot_product`) & 模板库 (`main_loop元件库`) | **纠偏**：区分**产品（模具）**与**设备（个体）**；去掉新建弹窗里的演示私人名言常用语；支持基于官方样板产品克隆 |
| `编辑-元件详情.png` | 产品展示信息（图标/介绍图/说明） | **纠偏**：修复 `JPGE` 拼写为 `JPEG`、`请输入栏目名称` 改为 `模型名称` |
| `编辑-创建主表.png`（含 `-2.png` 重复图） | TSL **Properties / Events** Schema 定义 + Schema 驱动 UI 视图 | **纠偏**：修正 `NUMUIC` → `NUMERIC`、去除`奥尔特云`水印；**不做物理 DDL 与拖拽设计器**，用元数据自动渲染列表/曲线/表单；补齐缺失的 **Tab3「创建状态表（设备影子快照）」** 与 **Tab4「控制面板（TSL Services 指令定义）」** |
| `创建主表-3` / `编辑` / `编辑-2` / `编辑-3.png` | 南向协议适配器（TCP 自定义标签语法） | **高价值规范**：`编辑-3.png` 提供了完整的包头/分隔符/定长/变长/字节序/CRC16/CRC8 及互斥规则；Sprint 1 先跑通 MQTT v3.0/v2.2 JSON 与 HTTP JSON，Phase 3 完整实现 TCP 标签网关；修正表中行标题 `数据头标签` 笔误 |
| `解释器.png` / `新建.png` / `在线编辑.png` | 云端沙箱编解码脚本（`iot_protocol_codec`） | **红线纠偏**：弹窗写了支持 `.lua .so .dll`，**永久禁止 `.so/.dll`**；Phase 3 仅支持受限沙箱 Lua/JS，图内 LuCI 样例替换为标准 TSL 编解码示例 |
| `记录-触发器.png` / `添加.png` / `报警记录.png` | 规则引擎触发器 & 告警日志 | **纠偏**：`添加.png` 三个分组全写 `基本信息`、错字 `超过M分组`(应为`分钟`)、**漏选「监控字段」**、用了手机端词(`应用号/熄屏/顶部通知栏`)、联动缺目标指令；`报警记录.png` 抽屉标题错写 `添加触发器`。开发时全部补全并增加防环路/防抖 `cooldownSeconds` |
| `记录-定时任务.png` / `添加任务.png` | 定时下发 TSL Service 任务 | **纠偏**：弹窗**漏了「发送数据/下发指令」输入框及「生效设备范围」**，表格示例错抄了触发器条件；补全后固定 `Asia/Shanghai` 时区 |
| `API.png` / `MQ.png` / `数据库.png` / `文件.png` | 北向/外部数据转发规则 (`To`) | **纠偏**：图内多为 DataGrip/脑图/极简框占位；`API` 补齐 Method/Headers/HMAC/SSRF 检查/重试；`文件` 改为受控 `sys_oss_config`；`MQ (RabbitMQ/Kafka/MQTT)` 与 `外部数据库 (MySQL/PostgreSQL/SQL Server/Oracle)` 已于 Sprint 1 收口提前落地（异步分发+密文口令+多方言 DDL 预览+连通性测试） |
| `静态数据(JSON).png` / `-2.png` / `To.png` / `To-2.png` | Feed 模拟调试器 & 文件通道 | **纠偏**：`静态数据(JSON)` 黑框误贴了 `oortcloud-sync-helper` 日志，改为真实 JSON 仿真器+回执；`-2.png` 中 `总文件数 954 < 今日 1052` 逻辑矛盾，从 OSS 上传表真实统计 |
| `To-对接上级平台.png` / `NVR.png` / `推流.png` / `-2.png` | 音视频 Trait 编排（级联 / 录像 / 多路转推） | **纠偏**：`对接上级平台` 放成了下级接入本平台的 SIP 参数（方向放反），改为封装复用 WVP `/gbmanger/platform` 并另提供接入参数只读抽屉；`NVR` 桥接云存储套餐；`推流` 基于 ZLM 转推代理实现多路输出；**解耦业务 Tab 左侧树**（切到音视频不再显示 Modbus/TCP） |

> **补齐设计图缺失的 5 个关键界面**：`创建状态表（设备影子对比 Reported vs Desired）`、`控制面板（TSL Services 下发卡片）`、`业务→记录→To→M2M（跨设备联动）`、`业务→记录→doc（基于 TSL 自动生成对接文档）`、`业务→音视频→From（绑定 WVP 视频接入协议与 Trait）`。

---

## 4. 核心领域模型与 Flyway 数据库迁移蓝图

> 源仓库截至 `V1_2_0_089`（`V1_2_0_089__dataset_import_retry_revision.sql`），为避免与上游后续合入的 `V1_2_0_09x+` 撞号，Pro 版迁移统一从 **`V2_0_0_001`** 起顺序递增（配合 `spring.flyway.out-of-order: true`）。

```mermaid
erDiagram
  iot_product ||--o{ iot_thing_model : "版本化TSL(草稿/发布)"
  iot_product ||--o{ iot_device : "实例化为唯一设备"
  iot_trait_template ||--o{ iot_product : "注入能力积木Traits"
  iot_device ||--o| iot_device : "parentGatewayDeviceId网关拓扑"
  iot_device ||--|| iot_device_shadow : "1:1数字替身影子"
  iot_device ||--o{ iot_device_command_log : "下发控制幂等追踪"
  iot_device ||--o{ iot_telemetry_record : "IotTelemetryStore时序落库"
  iot_product ||--o{ iot_rule_trigger : "触发器规则"
  iot_rule_trigger ||--o{ iot_rule_alarm_log : "报警发送记录"
  iot_product ||--o{ iot_schedule_task : "定时控制任务"

  vls_service_catalog ||--o{ vls_subscription_order : "下单购买/试用"
  vls_subscription_order ||--o{ vls_device_entitlement : "发放设备权益License"
  vls_device_entitlement ||--o| vls_sim_card : "流量套餐绑定SIM"
  vls_device_entitlement ||--o| vls_smart_service_binding : "智能服务绑定设备"
```

### 4.1 迁移文件一：`V2_0_0_001__pro_iot_core.sql`

核心表清单与关键字段设计（统一带 `tenant_id`、`del_flag`、`revision` 乐观锁与审计时间）：

1. **`iot_trait_template`（系统能力积木模板表）**
   - 列：`id`, `trait_code` (UK, 预置 6 个：`basic_hardware`, `video_stream`, `ptz_control`, `recording`, `edge_ai`, `ota`), `name`, `description`, `properties_json`, `events_json`, `services_json`, `is_system`, `create_time`。
2. **`iot_product`（产品/设备模型主表）**
   - 列：`id` (varchar 36 PK), `tenant_id` (idx), `product_key` (UK), `name`, `vendor`, `node_type` (`DIRECT`/`GATEWAY`/`SUB_DEVICE`), `protocol_type` (`VLS_MQTT_V3`/`VLS_MQTT_V2`/`GB28181`/`RTSP`/`ONVIF`/`HTTP_JSON`/`TCP_RAW`/`MODBUS`), `data_format` (`TSL_JSON`/`CUSTOM_RAW`), `trait_codes_json` (挂载的能力积木数组), `icon_url`, `cover_images_json`, `description`, `detail_html`, `is_template` (0/1，支持「元件库」另存为模板), `source_template_id`, `published_version` (int), `status` (`DRAFT`/`PUBLISHED`/`DEPRECATED`), `revision`, `del_flag`, `create_by`, `create_time`, `update_time`。
   - **种子数据（3 个开箱样板产品，tenant_id=`000000` 系统共享模板）**：
     - `VLS-AI-IPC`：智能视觉摄像机（`DIRECT`，挂载全部 6 个 Trait，覆盖视频流/PTZ/录像/AI/OTA）；
     - `ENV-TH-SENSOR`：温湿度环境传感器（`DIRECT`，属性 `temperature`[-40~125℃]、`humidity`[0~100%]、`battery`[%]，事件 `high_temp_alert`）；
     - `EDGE-GW-SWITCH`：边缘网关与智能开关子设备（包含网关 `GATEWAY` 与子设备 `SUB_DEVICE` `SMART-SWITCH`，含读写属性 `power_switch` 与控制服务 `toggle_relay`）。
3. **`iot_thing_model`（物模型版本表）**
   - 列：`id`, `tenant_id`, `product_id` (idx), `version` (int), `state` (`DRAFT`/`PUBLISHED`), `tsl_json` (标准 TSL：`properties[]`, `events[]`, `services[]`, 含 `identifier`, `name`, `dataType`, `specs{min,max,step,unit,enumMap}`, `accessMode(r/rw)`, `storagePolicy`, `callType(sync/async)`), `published_at`, `create_time`, `UNIQUE KEY (product_id, version)`。
4. **`iot_device`（统一设备权威总账表）**
   - 列：`id`, `tenant_id` (idx), `device_id` (varchar 64 UK，全平台唯一业务主键), `product_id`, `product_key`, `model_version`, `device_name`, `node_type` (`DIRECT`/`GATEWAY`/`SUB_DEVICE`), `parent_gateway_device_id` (idx, 子设备归属网关), `online_status` (`ONLINE`/`OFFLINE`/`UNKNOWN`), `last_heartbeat_at`, `tenant_binding_proof` (HMAC 归属凭据), `device_secret_enc` (加密保存), `external_adapter_ref_json` (存视频面映射如 `{ "wvpProtocol":"VLSTREAM", "wvpRowId":"...", "wvpChannelId":"..." }`), `longitude`, `latitude`, `address`, `del_flag`, `create_time`, `update_time`。
5. **`iot_device_shadow`（设备影子表，同时双写 Redis 热缓存）**
   - 列：`device_id` (PK), `tenant_id` (idx), `reported_json`, `desired_json`, `metadata_json`, `reported_version` (bigint), `desired_version` (bigint), `updated_at`。
6. **`iot_device_command_log`（指令与服务调用幂等状态表）**
   - 列：`id`, `tenant_id`, `device_id` (idx), `message_id` (varchar 64 UK，MQTT 幂等键), `command_type` (`PROPERTY_SET`/`SERVICE_INVOKE`/`SHADOW_DELTA`), `identifier`, `request_payload_json`, `response_payload_json`, `status` (`PENDING`/`DISPATCHED`/`ACKED`/`TIMEOUT`/`FAILED`), `error_message`, `created_at`, `acked_at`。
7. **`iot_telemetry_record`（V1 时序遥测表 — 由 `IotTelemetryStore` 封装）**
   - 列：`id` (bigint AI / snowflake), `tenant_id`, `device_id`, `product_id`, `identifier` (属性或事件标识), `value_num` (double nullable), `value_str` (varchar 512 nullable), `payload_json`, `reported_at` (datetime(3)), `KEY idx_telemetry_query (tenant_id, device_id, identifier, reported_at)`。
8. **规则与编排相关表（与 MasterGo 业务 Tab 对齐）**：
   - `iot_protocol_codec`（编解码配置/沙箱脚本，禁用 `.so/.dll`）
   - `iot_rule_trigger`（必须显式绑定 `identifier`、条件、防抖 `cooldown_seconds`、通知渠道、联动动作 + 防循环深度标记）
   - `iot_rule_alarm_log`（触发值、发送状态、失败原因）
   - `iot_schedule_task` & `iot_schedule_log`（定时任务：设备范围 + 下发指令/JSON 报文 + `Asia/Shanghai` 周期）
   - `iot_route_rule`（外部转发 `API_WEBHOOK`/`OSS_FILE`/`MQ`/`EXTERNAL_DB`/`M2M`，凭据加密、SSRF 保护）
   - `iot_video_restream_task`（音视频多路转推任务）

### 4.2 迁移文件二：`V2_0_0_002__pro_service_mall.sql`

- `vls_service_catalog`（预置云存储 7/30/90 天、4G 流量 10GB/50GB/100GB、15 项智能服务 SKU，含准确文案与 `ACTIVE`/`COMING_SOON` 状态）
- `vls_subscription_order`（双轨开通：`PAID_OORTCLOUD`/`ADMIN_GRANT`/`FREE_TRIAL` + 幂等 `billing_business_id` + 权威 `payer_platform_user_id`）
- `vls_device_entitlement`（`license_code` UK + 关联 `device_id` + 到期状态机 `TRIAL/ACTIVE/EXPIRING_SOON/GRACE_PERIOD/EXPIRED/SUSPENDED`）
- `vls_sim_card` & `vls_sim_usage_log`（ICCID、运营商、绑定 `device_id`、`monthly_quota_mb`、`used_mb`）
- `vls_smart_service_binding`（绑定设备、ROI 区域、路由执行方式 `EDGE_OM`/`EDGE_EVENT`/`CLOUD_AI`）

### 4.3 迁移文件三：`V2_0_0_003__pro_menus.sql`

- 在 `sys_menu` 新增：
  - 工作台一级/二级子目录：`首页` (`/workspace`)、`服务商城`（`云存储` `/service-mall/cloud-storage`、`流量套餐` `/service-mall/traffic-plan`、`智能服务` `/service-mall/smart-services`）；
  - 视频汇聚下与「设备管理」同级新增：`设备模型` (`/device-models`) 及操作权限标识（`vls:iot:product:*`、`vls:mall:*`）。
- 严格遵守 `vls_default_member_menu_sync`，不注入任何 `system:*` 越权权限。

---

## 5. 通信协议演进规范（VLS-Protocol v2.2 → v3.0 平滑兼容）

### 5.1 100% 向下兼容 v2.2 存量设备

现有标准版 `VlsMqttProtocol.java`（Topic：`vlstream/v2.2/dev/{deviceId}/bus`）和 `VlsMqttInboundDispatcher.java` **保持原样运行不破坏**：
- 在 `VlsMqttInboundDispatcher` 内增加 v2.2 → v3.0 兼容桥接器：存量摄像头发来的 `device/state` 心跳、`aiBiz/faceEvent`、`aiBiz/struct`、`modelDeploy` 回执，除了走既有处理链外，同步更新 `iot_device` 在线态、`iot_device_shadow.reported_json` 与 `iot_telemetry_record`（确保老固件无需改一行代码即可在 Pro 新设备详情页看到实时属性与告警）。

### 5.2 新增 VLS-Protocol v3.0 物模型 MQTT 规范

- **Topic 规划**（保留 `{deviceId}` 防越权校验，拒绝 `+` / `#`）：
  - 上行：`vlstream/v3.0/dev/{deviceId}/up`（设备/网关 → 平台）
  - 下行：`vlstream/v3.0/dev/{deviceId}/down`（平台 → 设备/网关）
- **统一消息信封**（继承 v2.2 优秀头字段）：
  ```json
  {
    "protocolVersion": "3.0",
    "messageId": "uuid-v4-idempotent",
    "sourceMsgId": "optional-ack-target-id",
    "deviceId": "dev-001",
    "tenantId": "000000",
    "tenantBindingProof": "hmac-sha256-signature",
    "action": "property.report",
    "sentAt": "2026-12-09T02:00:00Z",
    "data": {}
  }
  ```
- **7 个标准 `action` 交互语义**：
  1. `property.report`：设备上报属性字典 → 校验 TSL `specs` → 更新影子 `reported` → 写 `IotTelemetryStore` → 异步触发规则引擎。
  2. `property.set`（及下行回执）：平台修改可写 (`rw`) 属性 → 更新影子 `desired` → 在线即刻下发，离线等待上线 Delta 同步。
  3. `event.post`：设备上报标准事件 (`info`/`alert`/`error`)，可携带 MinIO 对象键 → 入库 + 触发联动/主动安全事件。
  4. `service.invoke`（及回执）：平台调用 TSL Service（`sync`/`async`）→ 通过 `sourceMsgId` 关联 `iot_device_command_log` 终态。
  5. `shadow.sync`：设备上线主动拉取影子差异 (`delta = desired - reported`) 并确认。
  6. `gateway.subdev.status`：网关批量上报旗下子设备上线/离线状态；父网关离线时级联标记子设备 `OFFLINE`。
  7. `gateway.subdev.proxy`：网关代理子设备上下行消息（`data.subDeviceId` + 内部载荷），平台校验子设备归属该网关且同租户后路由处理。

---

## 6. 后端架构、包规划、REST API 与 SPI 接口设计

### 6.1 分包结构（Java 8 / `ruoyi-vlstream`）

- `com.ruoyi.vlstream.pro.iot`:
  - `controller`: `IotProductController` (`/vls/iot/products`), `IotThingModelController` (`/vls/iot/thing-models`), `IotDeviceController` (`/vls/iot/devices`), `IotRuleController` (`/vls/iot/rules`), `IotSimulationController` (`/vls/iot/feed`)
  - `service` / `mqtt`: `VlsMqttV3Dispatcher`, `VlsMqttV2CompatBridge`, `IotShadowService`, `IotCommandService`, `IotRuleEngineService` (含防循环深度限制 `maxDepth <= 3`)
  - `store`: `IotTelemetryStore` 接口 + `MysqlIotTelemetryStoreImpl` (V1 实现)
  - `adapter`: `WvpVideoTraitAdapter` (桥接 WVP 媒体/PTZ/级联)
- `com.ruoyi.vlstream.pro.mall`:
  - `controller`: `ProWorkspaceApprovalController` (`/vls/workspace/approvals`), `ServiceMallCatalogController` (`/vls/mall/catalog`), `CloudStorageMallController` (`/vls/mall/cloud-storage`), `TrafficPlanMallController` (`/vls/mall/traffic`), `SmartServiceMallController` (`/vls/mall/smart-services`)
  - `service` / `spi`: `SubscriptionOrderService`, `DeviceEntitlementService`, `EntitlementExpiryJob`, `ManualMockSimProvider`, `DefaultSmartServiceProvisioner`

### 6.2 核心 REST API 规划

| 域 | Method & Path | 权限标识 | 说明 |
| --- | --- | --- | --- |
| **IoT 产品** | `GET/POST/PUT/DELETE /vls/iot/products` | `vls:iot:product:*` | 产品（设备模型）CRUD、模板克隆、`POST /{id}/save-as-template` |
| **TSL 与 Trait** | `GET /vls/iot/traits`、`PUT /vls/iot/products/{id}/tsl`、`POST .../publish` | `vls:iot:product:edit` | 读取系统 Trait 积木、编辑草稿 TSL、发布不可变版本 |
| **统一设备** | `GET/POST /vls/iot/devices`、`GET /{deviceId}/shadow`、`POST /{deviceId}/services/{id}` | `vls:iot:device:*` | 统一设备台账、网关/子设备绑定、影子读写、指令下发 |
| **时序与调试** | `GET /vls/iot/devices/{deviceId}/telemetry`、`POST /vls/iot/products/{id}/feed-test` | `vls:iot:device:view` | 查历史曲线（走 `IotTelemetryStore`）、Feed 模拟 JSON 注入测试 |
| **规则与任务** | `CRUD /vls/iot/products/{id}/triggers`、`.../schedules`、`.../routes`、`GET .../alarm-logs` | `vls:iot:product:edit` | 触发器（含字段校验/防抖）、定时任务、Webhook(含 SSRF 检查) |
| **服务商城** | `GET /vls/mall/catalog`、`POST /vls/mall/orders` | `vls:mall:*` | 商品目录、幂等下单/试用/管理员授信 |
| **云存储** | `GET /vls/mall/cloud-storage/summary` & `/devices`、`PUT /entitlements/{id}/status` | `vls:mall:cloud-storage` | 4 个真实 KPI、设备录像权益状态管理（联动 `PlatformRecordingService`） |
| **流量套餐** | `GET /vls/mall/traffic/summary` & `/cards`、`POST /cards/import`、`POST /cards/{id}/sync` | `vls:mall:traffic` | SIM 卡台账、Excel/CSV 导入、用量同步（百分比精确计算） |
| **智能服务** | `POST /vls/mall/smart-services/{code}/bind-devices` | `vls:mall:smart-service` | 绑定设备+ROI 区域，经 `SmartServiceProvisioner` 分发到底层 |
| **工作台** | `GET /vls/workspace/approvals/summary` & `/pending` | `@SaCheckLogin` | 真实审批统计与待审核列表，替换 `Workspace.vue` Mock |

---

## 7. 前端架构与页面开发规格（Vue 3 + Element Plus）

1. **导航与路由调整**：
   - 修改 `VLStream-Web/VLStream-ui/src/layout/index.vue`：`menuRoutesMap['workspace']` 改为包含 `首页` (`/workspace`) 与 `服务商城`（`云存储`、`流量套餐`、`智能服务`），放开 `showSidebar` 逻辑；在 `video-aggregation` 下与 `设备管理` 同级新增 `设备模型` (`/device-models`)。
   - 在 `src/router/index.js` 注册上述路由及 `/device-models/:id/edit`（`hideInMenu: true`）、`/iot-devices/:deviceId`（Schema 驱动统一设备详情页），所有新增文案用 `$tp(...)` 包裹支持 12 种语言与阿拉伯语 RTL。
2. **Track B（工作台与服务商城页面）**：
   - `Workspace.vue`：移除硬编码 `12/4/76` 与假待审核列表，对接真实 `/vls/workspace/approvals/**`。
   - `CloudStorage.vue` & `TrafficPlan.vue`：左侧复用 `DeviceClassificationLayout` 区域/分组/标签树，修正设计图中的 KPI 单位与百分比计算 Bug。
   - `SmartServices.vue`：严格区分 `服务类型`（11 项）与 `近期上线`（4 项），增加「开通/试用抽屉」与「绑定摄像头+画 ROI 弹窗」。
3. **Track A（设备模型与 Schema 驱动页面）**：
   - `DeviceModels.vue`：模型列表、模板库弹窗（`内置样板 + 租户模板`）、新建模型。
   - `DeviceModelEditor.vue`：5 个页签对齐设计图并补全缺失页签：
     - Tab1 `元件详情`（修正 `JPEG` 拼写与占位文案）；
     - Tab2 `主表与属性/事件 (TSL Properties & Events)`（选择 Trait 积木 + 定义字段）；
     - Tab3 `状态表 (设备影子字段)`；
     - Tab4 `控制面板 (TSL Services 指令定义)`；
     - Tab5 `业务流转`（**按记录 / 文件 / 音视频解耦左侧视图**，Sprint 1 优先落地 `MQTT/HTTP JSON From` + `触发器/定时任务/API Webhook To` + `Feed JSON 仿真` + `doc 自动对接文档` + `音视频级联/NVR/转推封装`）。
   - `IotDeviceDetail.vue`：**Schema 驱动动态面板**——读取设备所属产品的 TSL + 影子状态，自动渲染实时属性卡片、历史时序折线图、控制指令表单；若产品挂载了 `video_stream` / `ptz_control` Trait，自动嵌入现有视频播放器与云台面板。

---

## 8. 总体 4 阶段路线图与 Sprint 1（S1-0 ~ S1-7）逐里程碑开工指令

| 阶段 | 范围定位 | 目标 |
| --- | --- | --- |
| **Sprint 1（本轮立即开发）** | **Phase 0 初始化 + AIoT 第一阶段核心底座 + 工作台与服务商城全栈** | 在 `VLStream-Pro` 跑通「产品/TSL/Trait/设备/影子/MQTT v3.0+v2.2 兼容/3 样板产品 + 设备模型前端 + 工作台服务商城前端后端」完整可编译、可单测、可预览闭环 |
| **Phase 2（已实现）** | WVP 摄像机自动入库与节点类型分级、`V2_0_0_004` ZLM 转推实时启停/同步、云存储录像门禁与 OSS 归档、智能服务多路下发回执 | 存量 IPC/BOX/NVR 纳入 `iot_device` 统一目录，`WvpVideoTraitAdapter` 协同 WVP/ZLM，`DefaultSmartServiceProvisioner` 对接云边命令与影子 |
| **Phase 3（已实现）** | `V2_0_0_006` 多协议 0 代码接入（TCP 标签引擎/Modbus/CoAP 独立网关 + 沙箱 JS/Lua + CRC16 试跑）+ TDengine REST 双写/回退 | 落地 `编辑-3.png` TCP 协议解析器、`IotSandboxCodecRunner` 在线试跑与非视频工业传感器接入 |
| **Phase 4（已实现）** | `V2_0_0_007` AI×IoT 跨设备场景联动、Webhook/钉钉/企微多通道告警、可配置 HTTP SIM 卡商 SPI、HMAC-SHA256 北向 Open API 与审计 | 开放 `AppKey/AppSecret`、防重放/Scope/QPS 鉴权、`IotSceneLinkage` 与 `IotOpenPlatform` 前端控制台 |

### Sprint 1 逐里程碑执行清单（S1-0 ~ S1-7）

- **S1-0（同源双仓底座接入）**：将 `VLStream-Pro` 接入标准版 `upstream` 并接回提交 `4e36a777`，保留本规划文档与 33 张设计图，验证 JDK 8 编译基础环境通畅。
- **S1-1（Flyway 迁移与种子数据）**：编写 `V2_0_0_001__pro_iot_core.sql`、`V2_0_0_002__pro_service_mall.sql`、`V2_0_0_003__pro_menus.sql`，运行 `pwsh -File tools/check-database-migrations.ps1` 校验通过。
- **S1-2（后端 AIoT 核心域）**：实现 `iot_product` / `iot_thing_model`（含草稿与发布状态机）/ `iot_trait_template` / `iot_device`（含网关-子设备拓扑）/ `iot_device_shadow` / `IotTelemetryStore`（MySQL 实现）及 JUnit 5 + Mockito 单测（覆盖多租户隔离、TSL 校验、影子 Delta 同步、指令幂等）。
- **S1-3（后端 MQTT v3.0 与 v2.2 兼容）**：实现 `VlsMqttV3Dispatcher`（7 个标准 action）与 `VlsMqttV2CompatBridge`，补齐 JUnit 5 单测证明老 v2.2 报文零回归且能同步写入新影子与遥测。
- **S1-4（后端工作台审批与服务商城）**：实现 `/vls/workspace/approvals/**` 与 `/vls/mall/**`（SKU、双轨订购/试用、云存储权益、SIM 台账+Mock SPI、智能服务绑定），补齐 JUnit 5 单测（防客户端越权 `tenantId`、百分比计算、配额限制）。
- **S1-5（前端工作台与服务商城）**：改造 `layout/index.vue`、`router/index.js`、`Workspace.vue`，开发 `CloudStorage.vue`、`TrafficPlan.vue`、`SmartServices.vue`，全部文案支持 `$tp()`。
- **S1-6（前端设备模型与 Schema 驱动详情）**：开发 `DeviceModels.vue`、`DeviceModelEditor.vue`（5 页签 + TSL/Trait + Feed 模拟 + Trigger/Schedule/Webhook 基础表单）及 `IotDeviceDetail.vue` 动态面板。
- **S1-7（全量回归与文档收尾）**：运行后端 `mvn -ntp -Pdev clean package`（JDK 8）、前端 `npm run lint && npm run build`、`pwsh -File tools/check-database-migrations.ps1`，并同步更新 `VLStream-Pro` 内的 `BUSINESS_CONTEXT.md` / `BUSINESS_PROCESSES.md` 记录 Pro 新增业务边界。
