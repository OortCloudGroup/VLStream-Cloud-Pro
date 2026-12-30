# 意大利 VLS Pro 联调与交付说明

适用[开发任务书](ITALY_VLS_PRO_IMPLEMENTATION.md)及[参数与报文 A–E](ITALY_VLS_PRO_INPUTS.md)。本次范围为步行街双向客流和 Audio Movida。接入端为我方 Broker。四种结果报文是联调提案，待硬件团队对照固件确认。

**验证边界**　在本机回环网络启动真实 EMQX、Pro 服务、MySQL、Redis 和 Vue 控制台。摄像机报文、WVP 设备目录及 Smart 响应均由模拟器提供。客户证书、生产 Broker、真实 WVP 接入、实体阵列、模型准确率及客户验收均未验证。没有切换现网、部署共享服务、采集现场音视频或发送外部告警。

## 交付对照

下表按能力列证据。同一组测试覆盖多项能力，数量不能相加。截图编号见[本机验收目录](../codex/italy-acceptance/README.md)，该目录独立于 Git 源码，其他机器可按下文重新生成。

| 任务 | 交付及配置 | 关键验证 | 现场待验 |
| --- | --- | --- | --- |
| P0-1 | [TLS 和设备绑定示例](../tools/italy/application-italy.example.yml)、[监听器](../tools/italy/broker/emqx.conf)、[ACL](../tools/italy/broker/acl.conf)、[方向校验](../tools/italy/broker/vls_bus_guard.erl) | Java TLS 3 项、v3 与兼容桥 7 项、真实 Broker 检查见下文。WVP 归属变更及离线 2 项，权限 4 项，截图 12 | 域名、TLS 终止点、客户证书用途、板载信任链、WVP 服务与真实多租户登录 |
| P0-2 | [相机物模型](../tools/italy/models/camera.tsl.json)、Smart 定向线、区间与快照互斥、纯统计策略 | 快照单测 5 项、媒体策略 7 项、Smart 端到端 3 项。重放后仍进 2 出 1。截图 01–04、18 | 5～6 米实地双向计数误差，确认板端阻断外传仍可本地调试 |
| P0-3 | [七路阵列物模型](../tools/italy/models/array.tsl.json)、影子、时序值、明细和断点趋势，按通道分开显示两种单位 | 真实触发器连续 1 分钟测试 1 项，报文与持久化测试共用。截图 05、06、10、11、14、15、17 | 同步采样、通道编号、仪表标定和测量时间窗 |
| P1 | 测向独立采样、通道顺序、角度变换、跨零扇区、超时及历史 | 测向和扇区端到端 2 项，含 0°、90°、180°、270°、359°、360° 错误、乱序及无效。截图 05、07、09、13–16 | 真实 0°、旋向、偏角、六路对应关系及方位误差 |
| P2 | [测试标签顺序](../tools/italy/models/fixture-v1.yaml)、版本映射、分类事件、筛选、同源方向关联和本地告警 | 可控 ONNX 6 项、识别阈值与冷却集成测试、告警事务回滚。截图 08、09、13、16 | 客户类别和告警策略、实际模型及有授权的现场样本 |

## 一、部署前核对与回退

### 当前可确认的连接

| 对象 | 现状和差异 |
| --- | --- |
| 本地开发与生产目标 | 仓库开发 Compose 的 1883 为内部示例。协议修订 1.14 约定生产 TLS 8883。目标环境版本、域名、监听器、LB、证书角色、鉴权来源及既有设备名单均待运维核验 |
| 隔离 Broker | Docker 镜像 `emqx/emqx:5.4`，本次运行版本 OSS 5.4.1。仅向宿主 `127.0.0.1:28883` 映射 TLS 入口，证书 SAN 为 `localhost`。关闭 TCP、WS、WSS 和管理页，TLS 1.2/1.3 双向认证。临时 CA 签发各角色证书，校验通过的 CN 同时绑定用户名与 Client ID |
| Pro | `vlstream.mqtt.bus-tls=true` 使用 Java 专用 TLS 上下文和主机名校验，PEM 为信任根，PKCS#12 提供客户端身份。证书失效或加载失败时禁止明文降级。存在观测相机绑定时必须开 TLS。默认未绑定时沿用既有总线配置 |
| WVP | 另一仓库 `apaas-wvp-server/ruoyi-vlstream/.../mqtt/VlStreamMqttBus.java` 现用 `tcp://`。隔离环境只用独立 WVP 测试证书验证权限，并模拟 `/internal/vlstream/device/{deviceId}`。真实 WVP 需按现场要求实现独立的 TLS、CA、客户端身份及主机名校验，或使用已验证身份且隔离的内部入口。仅改端口无法启用 TLS |
| 兼容范围 | 测试入口专用于 v2.2。Pro 仍注册原有 v3 上行订阅，测试 ACL 没有开放 v3 发布。生产需保留既有 v3、管理和旧协议的独立身份、主题与路由。专用 TLS 模式下旧 `oortcloud` 短连接发布器不发送明文，不可直接替代共用 Broker 里的其他业务 |

1. 运维先盘点实际版本、客户端 ID、QoS、保留消息、遗嘱、原始 ACL、TLS 终止点、CA、设备和租户清单。留存原配置与恢复方法，检查旧设备与 v3 的连接基线。先在测试域名或独立监听器验证，禁止把测试明文入口映射到外网。
2. 向客户确认由哪端持证、哪端验证谁。若签发我方服务端证书，在 TLS 终止点生成密钥及 CSR，检查域名和完整证书链。若仅提供 CA，只作为适用连接方的信任锚。若要求摄像机 mTLS，逐设备绑定证书和业务 ID，禁止共享身份。若客户持证订阅，另开受限的结果主题，按项目和设备只读，限制到约定统计字段。当前没有客户订阅、外部桥接或凭证管理页面。
3. 在接收消息前完成证书、ACL 和实际发布者校验。相机只可订阅自身双向总线，只能以自身身份发布 `dev2platform`。Pro 负责统计回执、Smart 和授权业务下发，WVP 负责 `state`、`modelReport`、`firmwareDeploy`。禁止同一服务证书跨角色复用。校验业务版本、方向、设备、QoS 1 与 `retain=false`。仅靠主题 ACL 无法识别同主题的消息方向。
4. 隔离脚本对测试节点先加载 `message.publish` 钩子再开监听，重启后不会自动加载。正式环境须按所装版本做可持久的插件或等效接入网关，全部节点校验通过再放行。不得在共享集群全局照搬此钩子，它会阻止无关主题。对照 [EMQX X.509 认证](https://docs.emqx.com/en/emqx/latest/guides/access-control/authn/x509.html)、[钩子](https://docs.emqx.com/en/emqx/latest/guides/extensions/hooks.html)、[5.4.1 发布处理](https://raw.githubusercontent.com/emqx/emqx/v5.4.1/apps/emqx/src/emqx_broker.erl)和[安全检查清单](https://docs.emqx.com/zh/emqx/latest/guides/access-control/security-checklist.html)验证拒收、重启及集群一致性。
5. 用受控挂载注入 `ITALY_CA_PEM`、`ITALY_PRO_PKCS12`、`ITALY_PRO_STORE_PASSWORD`。`ITALY_BROKER_HOST` 须匹配 SAN，端口为 `ITALY_BROKER_PORT`。替换示例身份、租户、WVP 行 ID、设备及规则号。多实例分配独立 Client ID 和权限。敏感材料不写入业务 JSON、Git、截图或日志。配置到期提醒，先并行信任新旧链，再逐端换证，核验重连后撤下旧链。泄露或失效时撤权、断开旧会话、按部署能力吊销并验证拒绝重连。
6. 上线前由 WVP 或统一网关对相同设备同步限制 `preview`、`streams`、视频广场预览、云分析授权和已有媒体直链。清查正在运行的录像、取流、云分析、截图、媒体上传和历史凭证。Pro 已限制本服务的媒体操作与前端请求，独立 WVP 地址和固件外发必须分别验收。板端仍可本地调试，禁用远端媒体时不得覆盖管理连接。
7. 单机试切时核对原心跳、Smart、WVP 固件管理、四类结果、回执延迟、越权拒绝和补发。若任一异常，关新入口或撤销新身份，恢复上一个已验证且仍可信的证书、路由和应用配置，保留设备纯统计隔离。不得为恢复数据而开放明文、关闭校验或解除媒体限制。新增表保留，按稳定 ID 退避补发并核对缺口。未确认客户证书分支前不切换生产。

## 二、数据库、物模型和结果查询

- 先备份并按[迁移规范](../VLStream-Cloud-Backend-Server/vls-stream/DATABASE_MIGRATIONS.md)核对目标历史。只新增 [V2_0_0_025](../VLStream-Cloud-Backend-Server/vls-stream/ruoyi-admin/src/main/resources/db/migration/V2_0_0_025__camera_observations.sql)，包含 `iot_camera_observation`、`iot_camera_receipt`、`iot_camera_audio_settings`。隔离库用空表结构及必要初始化数据，从已有 2.0.0.024 结构验证 Flyway 2.0.0.025 成功。没有在共享库执行，也未验证从空库重放全仓所有历史脚本。
- 相机用租户网关产品，阵列用一个 `SUB_DEVICE` 子产品。先保存、校验和发布相机草稿，建立子模型蓝图，发布阵列草稿，再按 WVP 业务 ID 和行 ID 绑定主机，最后绑定同租户阵列。脚本 [provision.py](../tools/italy/provision.py) 只处理空测试租户。官方模板和解析器须交 Deployment 走目录流程。内置模块可把阵列字段与事件合入相机模型，省略 `sensor_id`，本轮端到端验证使用独立阵列。
- 观测记录按租户、相机和目标实例隔离，使用实际采集时刻归档。查询还核对 WVP 当前归属、行 ID、产品发布状态以及主子关系。历史重放不回写旧实时值。观测、成功回执、MySQL 遥测、影子与分类本地告警共用事务，提交后才评估已配置的联动。外部存储和外部接收者不在本地事务范围内。本次未测试 TDengine 或外部通知。按实测上报频率规划时序、记录和回执容量，先确认离线补发期限再设清理策略。
- 设备详情内查看最近区间、七路表格、方向图和最近分类。`GET /vls/iot/observations/{device}/latest` 返回当前状态、采样及服务端时间。`GET /vls/iot/observations/{device}/history` 接受 `kind=flow|level|doa|sound`、毫秒时间 `[from,to)`、`category`、`rule`、`offset` 和 `limit`（1～500）。`PUT /vls/iot/observations/{device}/settings` 需产品和设备编辑权限，携带当前 `revision`，冲突后重读再确认。`POST /vls/iot/observations/media-policy` 仅返回当前租户所提交标识中被限制的部分。
- 客流规则须先读取 `getCapabilities` 和 `getConfig`，确认支持定向 `passenger_flow`。用已保存规则号配置 `flow-rules`。按原规则全集、当前版本、归一化坐标和方向下发，回读核对，冲突不自动覆盖。样例相机 01 用 60 秒区间，02 开 `snapshot-only` 及 `collect-snapshots`，每 60 秒读一次配置，仅对连续有效的同实例同规则计数求差。首值建基线，实例或配置变化、回退、断档、无效时不跨段相减。不汇总云端通行数，不改变现有报表的划日方式。
- 阵列配置对后续观测生效。初始六路为 1～6，正前方 0°、向右 90°，采样超时 3 秒。偏移和旋向可调。扇区扩展用 `"sector":{"name":"A","start":355,"end":25}` 替代 `doa_angle`，保留原区间，不推算单点方向。测向和声级时间各自独立。未校准只展示数字电平，故障、缺测、过期和离线不补零。
- `fixture-v1` 映射 Crowd、Shout、Music、Traffic、Other。模型版本、原始标签、业务类别、中英文名称、开关、阈值和冷却均可改。默认分类告警关闭。测试启用阈值 0.50、冷却 30 秒，低分保留、未知不归“其他”。每个识别结果独立记录。只有同一设备实例、阵列及 `observation_id` 才关联方向。冷却只限制同一规则和类别的告警，本地记录标记 `LOCAL`。无音频附件。声级可另外使用已有物模型触发器，测试阈值不代表法定限值。

## 三、交硬件团队的报文和处理约定

在仓库根运行 `rtk bypass python tools/italy/samples.py` 即从[原始样例](ITALY_VLS_PRO_INPUTS.md#4-已有协议与本次补充)生成七个独立的 UTF-8 JSON 文件。地址和凭据另行安全配置。协议文档修订号 1.14，报文头版本 2.2。使用 MQTT 3.1.1，主题 `vlstream/v2.2/dev/cam-demo-01/bus`。换相机时同时替换证书绑定、主题、消息体及传感器 ID。样例日期固定，按原时刻查历史。演示实时值需推进采样、区间及发包时间，并换新 UUID v4、记录号和观测号。

| [文件](../codex/italy-acceptance/samples/) | 用途及预期 |
| --- | --- |
| `A-flow.json` | `aiBiz/passengerFlowReport`，规则 gate-01，60 秒进 2、出 1。相同区间不要用不同记录号重复上报。零客流传两个 0，缺测传 `observed=false` 并省略计数 |
| `B-level.json` | `device/audioLevelReport`，7 路各有独立 dBFS 和 dB(A)。改用 `uncalibrated` 时只留 `rms_dbfs`，`fault/no_sample` 必须去掉两个读数。只报部分通道时其余标为缺测 |
| `C-doa.json` | `aiBiz/audioDoaReport`，向右 90°。无效时只给 `doa_valid=false`，省略角度和扇区。0° 合法 |
| `D-sound.json` | `aiBiz/audioClassReport`，Music 0.86，和 C 共用 obs-001。不同标签分别发独立记录，无同源证据时不要共用观测号。静音不造分类事件 |
| `E-ack-200.json` | A 的成功回执示意。同一总线、同业务、方向反转，`sourceMsgId` 对应请求。相同成功请求返回原回执，换请求 ID 重送同一记录仅换回执，不重复统计或通知 |
| `F-invalid-angle.json`、`G-ack-400.json` | 发送 F 的 360°，预期 G 的 `400/4001` 和 `doa_angle must be in [0,360)`。不得覆盖上一个方向。回执自身 ID 和时间由服务生成 |

只向平台发 A～D、F。E、G 用来核对回执。采集及发包时间为 UTC，使用 `Z` 结尾，精确到毫秒，不能超前服务时间 60 秒以上。新增结果包上限 16 KiB，字段按示例白名单校验。业务记录 ID 在设备、目标实例、业务和规则范围内稳定，重启后不得复用。[MQTT QoS 1](https://docs.oasis-open.org/mqtt/mqtt/v3.1.1/mqtt-v3.1.1.html) 的 PUBACK 不能代替业务回执。

- `200/0` 表示已持久化。原请求重试保持请求和业务内容不变。
- `400/4001` 表示字段或映射有误。`409/4091` 表示标识内容冲突、区间重叠或观测号已对应另一条方向。停止盲重试，保留原记录并排查。错误号按本次草案。
- `503/5031` 或超时按协议退避 5、15、30、60 秒，最长 300 秒。无权代报、未知身份、主题或方向不符等请求可能被静默丢弃。持续无回执时核查 TLS、ACL、租户、设备、规则号和产品发布状态。
- 固件如已有等价输出，先送每类一条脱敏样例核对单位和字段。只保留一条上报通路，勿用 `modelReport` 重复传统计，也无需额外发 v3。

## 四、隔离复测顺序

脚本都在 [tools/italy](../tools/italy/)。仅在空白、隔离、可销毁的本机环境使用。先确认端口未被占用。所有命令使用系统 pwsh，根目录执行。测试证书生命周期约两天。启动失败时先检查临时目录和测试容器，不要删除共享资源。

1. 准备 Python 3.10+、Docker、JDK 8、Maven、Node 及 Chromium。依赖见 [requirements.txt](../tools/italy/requirements.txt)。浏览器脚本还需 Node 可解析 `playwright`，本次使用缓存的 Chromium。依赖如需临时安装，放在 `codex/italy-pro/` 并通过 `PYTHONPATH`、`NODE_PATH` 指定。
2. 先运行以下命令。`lab.py check` 会使用 Pro 和 WVP 的同名测试身份，须在它们和模拟相机均未连接时执行，避免挤掉在线会话。

```powershell
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
& ./tools/check-database-migrations.ps1
rtk bypass python tools/italy/samples.py
rtk bypass python tools/italy/test_classifier.py -v
rtk bypass python tools/italy/lab.py start
rtk bypass python tools/italy/lab.py check
rtk bypass python tools/italy/wvp_fixture.py
```

3. WVP 模拟目录占用 `127.0.0.1:29085`。另开终端启动隔离 Pro，使用空的测试业务租户 `000000`。测试 MySQL 8 为 `127.0.0.1:23316/italy_pro`，Redis 为 `127.0.0.1:26386`。使用项目标准初始化结构和登录权限数据，按实际历史执行迁移，不得对不明库设置 baseline。配置 `MYSQL_HOST/PORT/DB_NAME/USERNAME/PASSWORD`、`REDIS_HOST/PORT/PASSWORD`，不复用共享库。额外载入示例 YAML，使用 `localhost:28883` 及临时目录 `codex/italy-pro/mqtt/` 中的 `broker/ca.pem`、`pro.p12` 和受控口令文件 `store.pass`。Pro 仅监听 `127.0.0.1:28085`，`vlstream.wvp-device.base-url` 指向上述模拟目录，关闭外部同步、推送、隧道、录音及录像。WVP 管理状态时 Pro 的旧原生状态处理保持关闭。
4. 本地管理员登录后以环境变量 `VLS_LAB_SESSION` 提供本机短期会话，勿把令牌写入命令历史。首次运行 `provision.py`。临时库故障测试还需要 `VLS_LAB_DB_PASSWORD`，仅在上述测试库创建针对单个随机消息 ID 的回执故障触发器，结束即删除。阶段测试与连续模拟器不得并发使用同一个相机身份。低权限验证可另设 `VLS_LAB_READER_SESSION`。

```powershell
rtk bypass python tools/italy/provision.py
Push-Location tools/italy
try {
    rtk bypass python -m unittest -v test_transaction test_backfill test_ownership test_smart test_reports
    rtk bypass python check_access.py -v
} finally { Pop-Location }
rtk bypass python tools/italy/simulator.py --seconds 1200
```

5. Vite 监听 `127.0.0.1:23085`，入口 `/bus/vls-ui/`。配置 `VITE_DEV_PROXY_TARGET` 为隔离 Pro，`VITE_WVP_PROXY_TARGET` 为 WVP 模拟目录，SSO、平台、RTC 等代理也仅指向测试网络。等第二台相机取得两次快照后，另开终端运行 `rtk bypass node tools/italy/check_console.cjs`。`TEST_PASSWORD` 只用于本机测试管理员。启用 `VLS_CHECK_READER=1` 时还需无设备权限的隔离账户 `labreader`。要观察分类冷却，在阵列配置仅启用测试告警并保留 0.50 和 30 秒。模拟器对第 2 路标未校准、第 5 路标故障、第 7 路报合法零。
6. 让模拟器至少还可连续运行 90 秒，保持产品初始触发器列表为空，执行 `rtk bypass python tools/italy/check_live_meter.py -v`。脚本临时添加无通知渠道的四条触发器，验证持续时间、冷却和无效值，完成后移除。
7. 先停止本次模拟器、Vite、隔离 Pro 和 WVP 模拟目录，再运行 `rtk bypass python tools/italy/lab.py stop` 移除测试 Broker 和临时证书。仅销毁自己创建的隔离 MySQL、Redis 及临时构建目录。保留无敏感信息的截图和样例。

## 五、本轮实测结果

本地测试日期 2026-12-30。已重启隔离服务并用内置浏览器复核。以下数量按不同测试工具分列。

| 项目 | 结果与证据 |
| --- | --- |
| 后端 | JDK 8，dev profile，Maven 隔离构建及打包成功。ruoyi-vlstream 333 项、ruoyi-admin 3 项，失败、错误、跳过均为 0。包含任务书要求的全部测试，以及新增观测、TLS、媒体限制、批量入库和相关 IoT、Smart、录像、云分析、广场回归 |
| 前端 | 14 个相关测试文件 115/115。`rtk npm run build` 成功，保留项目既有 Sass、VForm 和包体积警告。视频广场用例同步了现有的就地回放、网关和空视频源行为。新词条在语言注册表逐项检查通过 |
| 扩大全量回归 | 132 个 Node 测试文件共 1,147 项，1,145 通过，2 失败。干净 HEAD 可复现 `i18n-locales.test.mjs:104` 的既有繁体词条“总部科技园”缺失，以及 `smart-annotation-dataset-selection.test.mjs:324` 的大模型标注确认分数断言。未更改无关翻译或标注规则 |
| 浏览器 | Chromium 检查 1366 × 768 和 1600 × 900，留存 18 张截图。主子设备切换、阵列编号校验和保存回读、历史、英文、意大利语、超时、离线恢复、空状态、加载和低权限均通过。受限设备在被测页面媒体请求 0 次，视频广场只列出普通相机。内置浏览器核对 Smart 配置保存回读、阵列读数、告警冷却和按“喊叫”筛选。前端租户变化通过切换测试身份上下文模拟，不等于真实 SSO 验收 |
| 连续上报 | 第二轮 20 分钟，数据库核对声级 1,200 条和测向 1,200 条，采样时刻各自唯一。120 条分类均有同源测向。跨 21 个分钟边界收到 21 条区间记录。另一台相机生成 20 个快照点，首点因模拟器实例变化重新建基线，之后 19 个有效差值。并行构建时个别样本到达耗时超过 3 秒，最长约 3.75 秒，页面按超时规则隐藏旧值。这是本机模拟结果，不能承诺生产容量和延迟 |
| 声级与权限 | 真实规则连续 1 分钟测试通过。第 7 路有效 0 dBFS 和持续达标声级各触发 1 条，冷却期间未重复，未校准声级及故障路各 0 条。测试关闭通知和联动，结束删除临时规则。无设备及产品权限账号访问实时值、声级历史、分类历史和修改配置分别返回 403 |
| 模型 | `test_classifier.py` 6/6。通过合成 ONNX Identity 图验证标签顺序、独立多标签、静音与低分、概率与两种 logits 语义、非法输出。`codex/VLSTREAM_AI_TRAINING_CONTEXT.md` 缺失，已核对 [OM 说明](OM_CONVERSION.md)及现有音频工作进程。没有真实声音模型、样本评价、训练、OM 转换或权重下发 |
| 真实 Broker | EMQX 31/31。拒绝 5 种 TLS 错误（无设备证、过期设备证、错误签发链、错误主机名、服务端 CA 不受信任），订阅权限 6 项，合法上报、回执、Smart 和 WVP 方向 6 项，越权或违规发布拒绝 14 项。验证的是隔离实例的实际消息投递 |
| MQTT 到 Pro | 20/20。包括报文 12、Smart 3、WVP 归属与离线 2、事务故障 2、集中补发 1。在写成功回执前对指定消息注入数据库故障，返回 503，观测、遥测、影子及已启用告警均无残留。撤销故障后重发成功，重复请求复用回执。集中补发 68 份业务回执对应 64 条独立观测，并发 Smart 查询完成 |

## 六、真机验收记录要求

1. 硬件返回[补充需求单](ITALY_VLS_HARDWARE_HANDOFF.docx)，列型号、固件、接口与脱敏报文。用授权设备逐台验证证书装载、域名、过期与错误链拒收、相机重启、断网缓存、补发、原 WVP 连接和固件管理。
2. 约 5～6 米宽街道实测双向交错、多人并行、折返、空场和断网。逐区间人工记录进、出人次和误差，折返按进 2 出 1。核对原始观测时间、合法零和无样本。相机本地 AI 可调试，同时检查网关、存储和网络出口均无远程图片、视频或原始音频。
3. 独立给七路输入，记录 RMS、LAeq 时间窗、标定依据和测量误差，逐路断开再恢复。用已知声源方向核对六路顺序、正前方、偏角、旋向、跨零及无效状态。板端若无法输出方向，需要同步六路独立波形、几何与延迟参数和测向算法，不能从单声道或七个响度数字恢复。
4. 用获得授权的真实模型和样本核对输入预处理、采样率、标签顺序、输出维度及分数语义。逐类记录正例、静音、混合声和易混淆反例，和客户确认类别、告警策略、授权接收人及证书用途。本轮不涉及独立旅游报表、意大利车牌或区域停车。
