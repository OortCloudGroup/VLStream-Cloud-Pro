# 意大利项目｜VLS Pro 平台开发任务书

**交付目标**　让意大利项目的 VLS 摄像机通过我方 MQTT 服务器接入。客流项目只传统计数据，摄像机本地保留 AI 调试画面。音频项目按七路测量、六路测向、声音分类三个阶段推进。

**给下一次 Codex 会话**　同一次开发覆盖 P0、P1 和 P2 的平台功能、协议样例、隔离测试和可交付配置。优先级只决定顺序。先读[开发参数与资料清单](ITALY_VLS_PRO_INPUTS.md)，已确认的事项无需再问。若缺硬件、客户证书或最终标签，用可配置的测试参数完成平台侧接收、查询、界面与告警验证，明确列出未验项。不要在 P0 结束时停工，也不得把模拟结果写成客户验收通过。

| 顺序 | 交付物 | 完成标准 |
| --- | --- | --- |
| P0-1 | 我方 MQTT 接入与证书联调方案 | 隔离环境验证 TLS、身份和权限，列出实际部署差异、切换和回退步骤 |
| P0-2 | 相机客流与纯数据上报 | 能接收双向人次，重传不重复计数，断流与零客流分开，纯数据模式不请求媒体 |
| P0-3 | 七路音频接入与展示 | 一套阵列七个通道，每路分别展示 dBFS 和 dB(A)，可查历史，能区分未校准、缺测和离线 |
| P1 | 六路 DOA 测向结果接入 | 方向图、角度映射、有效状态与历史查询通过测试，实机方向另验 |
| P2 | AI 声音类型识别 | 分类结果接入、可配置类别映射、事件查询和告警通过测试，实际模型效果另验 |
| 后续商机 | 意大利车牌、区域停车 | 暂不纳入已下单范围，见第 6 节 |

## 1. 已确认的范围和分工

- **已下单的是第 3 项步行街客流和第 4 项 Audio Movida。** 客流用于市政旅游统计，街宽约 5～6 米。客户未指定准确率、上报间隔、报表形式或声音类别，不能自行承诺指标。
- **MQTT 服务器由我方提供，证书由客户提供，用途尚未明确。** 不按“相机直连客户 Broker”或“Pro 转发到客户 Broker”开发。客户是否直接订阅我方数据、由谁持证、是否需要双向 TLS 都未定。证书要求来自客流项目，音频可复用接入能力，不能推定客户要求传原始音频。
- **摄像机由我方提供。** 板端管理页可填 MQTT 上报地址。独立统计、证书配置、关闭外传后保留本地调试、实际可用报文均需按最新固件验收。仓内 SDK 无法代表最新板端能力。
- **音频需求**　每路提供数字电平 dBFS 和 A 计权环境声级 dB(A)。七路中的六路用于声源测向（DOA），具体通道、排列和剩余一路用途未定。第三阶段用神经网络分类声音。内部确定以人群喧闹、喊叫、音乐、车辆噪声、其他五类联调，最终业务类别和告警要求待客户确认。
- **硬件团队**　确认阵列、采集同步、校准、相机本地计数、麦克风与相机的接口、固件上报和本地调试。I²C、RS485、LAN 尚未选定。若由相机采集后统一上报，平台无需实现三套硬件驱动。
- **平台与部署团队**　我方运维 MQTT 服务。Pro 负责权限、物模型、数据接收、展示和规则。WVP 继续负责摄像机归属、在线、通道及固件管理。开发广场的官方物模型和解析器目录由 Deployment 维护。保留现有业务边界。

建议的数据路径如下。虚线部分只有客户确认后才开通。

```text
麦克风模块 ── 测量或分析结果 ──┐
                              VLS 摄像机 ── MQTT/TLS ── 我方 Broker
相机本地 AI ── 进出人次 ──────┘                         ├─ Pro 接收统计、展示与告警
                                                       ├─ WVP 原有设备管理通道
                                                       └┄ 客户只读结果主题（可选）
```

## 2. P0-1　我方 MQTT 服务与客户证书

### 先做与证书类型无关的工作

1. 查清目标 Broker 版本、TLS 终止点、对外域名、监听器、现有鉴权及各客户端连接方式。仓库 [开发 Compose](../VLStream-Cloud-Backend-Server/vls-stream/script/docker/docker-compose.yml) 示例内部使用 1883。[VLS 协议 §1.2](VLS-Protocol.docx) 约定生产 TLS 8883。均不证明线上配置。按实际环境出一份脱敏配置示例和运维清单。
2. 在隔离测试实例增加 TLS 入口，独立测试身份和权限。校验证书链、有效期和服务端主机名。现有 Pro 的 `VlsMqttBusService` 和 WVP 的 `VlStreamMqttBus` 使用 `tcp://`。若内部连接也要求 TLS，改成可配置的安全连接并分别验证，不能只改端口。保留现有设备管理通道，禁止对外暴露测试明文入口。
3. v2.2 相机只允许读写自身双向总线。单一主题的 ACL 无法区分消息方向，需验证实际发布身份与方向约束，防止冒用平台下发。Pro 和 WVP 使用各自的服务身份、Client ID 和权限。校验登录身份、主题、设备归属及消息内设备标识，保留原有租户绑定校验。
4. 若客户需要订阅，按授权设备提供独立只读结果主题。只发布约定的统计字段，不开放设备总线、控制指令、租户凭据、媒体地址或跨租户通配订阅。现有 `IotMqDispatcher` 是对外转发器，不能代替我方 Broker 的入站认证。本期不默认新增外部桥接或通用证书管理页面。

### 唯一需要向客户确认的证书问题

**客户提供的证书具体用于哪一端，谁向谁验证身份？** 可以请对方给出证书用途或脱敏接入说明，勿索取私钥。以下场景可以组合，确认后只实施所需分支。

| 证书用途 | 我方处理 | 验收重点 |
| --- | --- | --- |
| 我方 MQTT 服务端证书或客户 CA 为服务端签发 | 在实际 TLS 终止点配置匹配域名的证书链及受保护的密钥引用。代签时在我方生成密钥和签名请求 | 摄像机信任签发链并验证域名，错误域名或过期证书不通过 |
| 客户提供 CA，供连接方验证服务端 | 先核实该 CA 能验证实际服务端证书。将信任链配置在对应连接方 | 只拿到 CA 公钥证书不能当作服务端身份或客户端身份 |
| 摄像机持客户端证书接入 | 板端安全装载设备证书和对应私钥。Broker 校验客户签发链，将已验证身份绑定设备和主题权限 | 每台设备身份可区分，要求 mTLS 的入口拒绝无证、错误签发链及冒用设备 |
| 客户系统持证订阅我方数据 | 由客户保管其私钥。我方验证订阅方身份并授权结果主题，另行确认相机认证方式 | 可读指定结果，不能发布、控制设备或读取其他项目 |

证书、私钥和口令不进入 Git、普通业务 JSON、日志、截图或交付样例。记录到期提醒、轮换、失效处理和回退步骤。使用临时测试 CA 覆盖正反例，证书角色未定时不切换生产认证。按安装版本核对 [EMQX 证书认证](https://docs.emqx.com/zh/emqx/latest/guides/access-control/authn/x509.html) 和 [安全检查清单](https://docs.emqx.com/zh/emqx/latest/guides/access-control/security-checklist.html)。

## 3. P0-2　步行街进出统计

**优先验证板端已有能力。** Pro 已有 Smart「人员进出统计」的线计数带、区域和方向配置。云端另有 GPU 过线与通行日报，依赖读取视频，不能作为客户要求的纯数据方案。不要重写画线编辑器，也不要把云端计数和相机计数相加。

- [ ] 用 §4.11 `aiBiz/smartRule` 的 `getCapabilities`、`getConfig` 核对 `passenger_flow` 的执行能力和定向规则。复用已有配置、全量保存及回读。`setConfig` 使用刚读到的配置 `revision`，保留其他规则，冲突时重新读取并由用户确认。固定坐标、方向及规则编号可在无远程画面时保存和回读。现场画面只在相机本地调试。
- [ ] 复用 §4.11.9 `payload.bizData.runtime[]` 的 `enter_count`、`leave_count` 做运行快照核对。`counter_scope=runtime_session` 的值不能逐次相加。若只有快照，在相同规则、配置及 `runtime_instance` 内对连续有效快照求差，首值建基线。遇重置、回退、缺口或实例切换标明数据不完整，不跨段相减，不与区间上报叠加。§4.10 `modelReport` 只反映配置与运行状态。
- [ ] 对该项目启用纯统计策略。检查设备详情、智能事件、视频广场、云端分析、录像和告警联动入口，不自动拉流、抓参考图、生成缩略图或上传媒体。对受限设备在服务端限制相关操作，保持其他设备行为不变。关闭告警或隐藏按钮不能证明相机已停止外传。
- [ ] 接入板端统计。区分进入与离开**人次**，同一人进、出、再进记为进 2、出 1。使用相机和规则标识、采集区间、数据有效性、稳定记录标识。无人经过仍能报零，断流、无采样、设备离线标为缺测，不补零。
- [ ] 按原始观测时间存储。重复、乱序、补发、设备重启不重复累加。先复用设备详情显示最近区间与进出值，提供查询验证。若需意大利日报，按项目时区 `Europe/Rome` 划日并测试夏令时，不改其他项目已有北京时间报表。
- [ ] 客户要求的交付点是证书 MQTT 上报。独立旅游大屏、报表导出、长期趋势专页及客户直订均待确认，不作为首轮前置条件。

**现场验收**　约 5～6 米宽街道，覆盖双向交错、多人同行、折返、零客流和断网恢复。人工记录对照进出数并报告误差。验证远端看不到视频和图片、相机本地仍可调试、MQTT 持续收到数字、WVP 管理连接未被覆盖。缺真机时给出可执行步骤和未验项。

## 4. P0-3　七路音频第一阶段

### 模型与数据

优先按一台摄像机挂一个可独立管理的麦克风阵列子设备设计，七路为通道。若实际是内置模块且无独立身份，改用相机扩展属性，沿用相同展示与字段，不虚构七台设备。硬件尚未定型，先用隔离租户样例走通一条路径。

- [ ] 复用现有物模型、影子、时序存储、主子设备切换和权限。独立阵列用 `SUB_DEVICE`，先关联主子模型蓝图，再挂真实实例。设备归属、父子关系及租户均由服务端校验。
- [ ] 提供可校验的阵列物模型定义和映射样例，先走租户草稿、发布、绑定。需要官方模板时按 Deployment 目录流程提交定义。不得靠修改既有迁移、写死模板或覆盖已发布租户副本实现。
- [ ] 每次报告保留采样时间、有效通道和校准状态。接收 1～7 路独立值。未校准的 dB(A) 显示“未校准”或“无数据”。平台不通过固定偏移量换算两种单位。§4.11 的 `audio_meter_supported` 和 `rms_dbfs` 仅作能力提示和规则级对照，不能复制成七路数据。

| 建议只读属性 | 类型 | 含义 |
| --- | --- | --- |
| `mic1_dbfs` 至 `mic7_dbfs` | DOUBLE × 7 | 各通道数字电平，dBFS，保留负值和合法零值 |
| `mic1_dba` 至 `mic7_dba` | DOUBLE × 7 | 各通道经校准的 A 计权声级，dB(A)，测量时间窗由板端接口说明 |
| `sampled_at`、`mic1_status` 至 `mic7_status` | 时间、状态 | 采样结束时间、各通道可用性与校准状态。方向另存 `doa_sampled_at` |
| `doa_angle`、`doa_valid` | DOUBLE、BOOL | P1 上报方向和有效状态，和采样时间对应，失效时不显示旧方向 |
| `sound_type`、`confidence` | 分类事件参数，STRING、DOUBLE | P2 每个识别结果独立记录，归一化置信度为 0～1。详情页可展示最近结果 |

### 页面和事件

- [ ] 在现有设备详情中给出七行通道表，分列显示 dBFS、dB(A)、状态及最近采样时间。可选通道和指标看历史曲线，两种单位分开显示。缺测断开曲线，不能用旧值伪装在线。换设备、切租户、乱序上报时不串数据。
- [ ] 优先配置现有详情和趋势组件。可复用阈值、持续时间和冷却告警，不自行设定意大利法定限值。报警只用有效数据，默认不上传或留存原始音频。需要声音样本时另确认采集授权及用途。
- [ ] 验收七路各报不同数字，有一路故障、一路未校准、全离线、恢复补发、零值和无权限的情况。其余通道不能受单路缺失影响。平台模拟输入不代表仪器精度验收。

## 5. 摄像机报文及 Pro 内部映射

**板端沿用 [VLS-Protocol 修订 1.14](VLS-Protocol.docx) 规定的 v2.2 总线。** 硬件可直接看[补充需求单](ITALY_VLS_HARDWARE_HANDOFF.docx)。字段、示例和异常处理以[开发参数与资料清单](ITALY_VLS_PRO_INPUTS.md)为准。下表左侧四种业务均为待双方确认的新增提案。若新固件已有同等输出，优先适配真实报文。不要让相机额外改用 v3.0 或重复上报。

| 拟增 `mainBizType/subBizType` | 平台归属 | Pro 内部映射 |
| --- | --- | --- |
| `aiBiz/passengerFlowReport` | 摄像机和 Smart 规则 | `pedestrian_flow` 事件，保存区间及进出增量 |
| `device/audioLevelReport` | 已绑定阵列或相机内置音频模块 | `channels[]` 按通道号映射为 `micN_dbfs`、`micN_dba` 及各通道状态 |
| `aiBiz/audioDoaReport` | 同一阵列或模块 | `doa_angle`、`doa_valid`、方向采样时间，按观测标识关联分类 |
| `aiBiz/audioClassReport` | 同一阵列或模块 | `sound_classification` 事件，原始标签映射为 `sound_type` |

**处理顺序**

1. `VlsMqttBusService` 已订阅 v2.2。沿用 `VlsMqttInboundDispatcher` 和 `VlsMqttMessageHandler` 增加明确的处理分支。处理器执行后还会调用 `VlsMqttV2CompatBridge`，该桥接会捕获异常。每类结果只允许一处入库并产生业务回执，不依赖旁路桥接判定成功。保留心跳、Smart 配置和原有 v3.0 接入行为。
2. 按实际认证绑定校验总线、`deviceId`、消息方向、设备归属和租户。`sensor_id` 只在当前相机绑定范围内查找。内置模块无独立 ID 时，按相机自身物模型接入。无权代报、跨租户、未绑定或无匹配产品的消息不得写入。先定义并验证数据类型、字段白名单及物模型映射。
3. 区分采集时间和到达时间。断线补发按原区间或采样时间归档，旧值不能覆盖更新的实时值。电平和方向各保留独立的时间与有效状态。分类与方向同源且观测标识一致时才可关联，不因同时出现就推定某声音来自该角度。
4. [MQTT QoS 1](https://docs.oasis-open.org/mqtt/mqtt/v3.1.1/mqtt-v3.1.1.html) 允许重传。校验和业务去重在通知、告警、转发前完成。持久化成功后按原总线返回业务回执。同请求重发返回原回执。覆盖断网重连、重复回执、不同消息 ID 重发同一记录、同一记录内容冲突、非法载荷和存储失败。

## 6. 本轮开发范围内的 P1 和 P2

### P1　六路 DOA 测向结果

- [ ] 用第 5 节的 `audioDoaReport` 接收采样时间、是否有效和角度。六路参与一次联合测向，先支持一条主声源方向，实际通道映射可配。方向和分贝可以分包，互不清空。若设备只报扇区，显示原扇区及覆盖范围，不能伪造角度精度。
- [ ] 设备详情展示相对设备正面的方向图、角度、采样时间和历史记录。支持设备朝向偏移及顺逆时针转换。未配置真实方位时不用东南西北。校验 0°、90°、180°、270°、359° 跨 0°、无效、超时和乱序。有效的 0° 与无方向严格区分。
- [ ] 平台接收和展示可用样例测完。真机确认阵列输出与安装朝向。若板端不能测向，单列算法与同步多通道输入缺口。当前监听会混为单声道，不能从单声道或七个分贝值恢复六路测向。

### P2　声音分类、事件与告警

- [ ] 接收[资料清单](ITALY_VLS_PRO_INPUTS.md)中的 `aiBiz/audioClassReport`，在 Pro 内生成 `sound_classification` 事件。支持模型原始标签到业务类别的可配置映射、中文及英文展示、启停、置信度阈值与冷却时间。保存事件时保留来源、设备、发生时间、类别、原始标签、模型版本和置信度，允许按设备、时间、类别筛选。
- [ ] 按同一设备和阵列的稳定观测标识关联方向与分类。无可靠关联时仍可单独显示。两类声音可在同一时刻出现，分别记录，不用最后一个标签覆盖前一个。重复上报不能重复计数或通知。未知、未映射或无结果不触发正式类别告警。
- [ ] 板端只发识别结果时走物模型事件通路。现有 `AudioMonitorEvents` 归档涉及音频片段，不要为纯数据事件生成虚假音频。告警复用现有规则与租户权限，不默认对外通知。测试阈值边界、冷却、不同设备隔离、重复事件、无附件、未授权访问及切换租户。
- [ ] 按模型输入、标签顺序及输出含义适配已有 ONNX 分类接口，用有授权的本地样本测试。没有真实模型时用可控测试输出验证接口和映射，标明真实推理未验。启用现场取音、改变推理位置或向摄像机发布音频权重须单独确认能力与授权，不能照搬视觉模型流程。

### 本次不实施的商机

| 任务 | 开发条件 | 平台工作与验收 |
| --- | --- | --- |
| 意大利车牌 | 客户启动后取得当地日夜和运动样本 | 对照完整号牌字符串验证检测及 OCR，评估模型授权和板端适配。若需展示，复用告警图片和结构化事件 |
| 区域停车 | 先分清空位统计还是免费停车范围 | 空位方案逐车位判断，抓拍叠加总数、占用、空闲，并报结构化数据。最后一辆车离场也要报。免费区域需另配区域及时段规则。不得把停车抓拍策略套用到步行街 |

## 7. 交给 Codex 的执行指引

开始前读仓库 [AGENTS.md](../AGENTS.md)、[业务索引](../BUSINESS_CONTEXT.md) 及 [业务流程](../BUSINESS_PROCESSES.md) 的 §2、§3、§5.3、§6.1、§6.3、§8。检查工作区及实际代码，保留已有修改。下面的文件名按本仓库检索，移动后以当前实现为准。

| 责任范围 | 从这些位置开始 |
| --- | --- |
| 通信与部署 | [板端协议](VLS-Protocol.docx)、[开发环境配置](../VLStream-Cloud-Backend-Server/vls-stream/script/docker/docker-compose.yml)、`VlsMqttProtocol`、`VlsMqttBusService`、`VlsMqttInboundDispatcher`、`VlsMqttMessageHandler`、`VlsMqttV2CompatBridge`。WVP 另查 `VlStreamMqttBus` |
| 模型与采集 | `IotProductService`、`IotDeviceService`、`IotTslValidator`、`IotPayloadCodecDecoder`、`IotTelemetryStore`、`IotRuleEngineService`、`DeviceModelEditor.vue` |
| 客流 | `SmartRuleService`、`SmartRuleValidator`、`smartRuleProtocol.mjs`、`SmartRuleEditorDialog.vue`。对照云端 `CloudDevicePassages` 与 `PassageReport.vue` 的统计边界 |
| 设备详情与音频 | `UnifiedDeviceDetailPanel.vue`、`DeviceStatusBlock.vue`、`IotDeviceDetail.vue`、`AudioMonitorPanel.vue`、`AudioLocalModelRuntime`、`audio_monitor_worker.py` |

**实现约束**

- 默认只改 VLStream-Pro。确需 WVP、Deployment 或板端配合时列出对接文件、接口和验证要求。不得改生产部署、替换现网证书、重置共享数据或停止现有服务。新增源码按项目要求加入 Git 管理。
- 后端先读 [模块指南](../VLStream-Cloud-Backend-Server/vls-stream/AGENTS.md)，按 [POM](../VLStream-Cloud-Backend-Server/vls-stream/pom.xml) 的 `java.version` 选择 JDK。需要改库时按 [迁移规范](../VLStream-Cloud-Backend-Server/vls-stream/DATABASE_MIGRATIONS.md) 追加新脚本。不得修改历史迁移。
- 新页面或明显改版遵循 `frontend-design-workflow`。复用项目国际化。用真实浏览器检查主子设备切换、权限、加载和空状态，至少覆盖 1366×768、1600×900。测试临时文件放根目录 `codex/`，完成后清理。
- 仅将已实现并核实的长期业务规则归并到原业务章节。若涉及训练、OM 或模型下发，按项目说明先查 `codex/VLSTREAM_AI_TRAINING_CONTEXT.md`。编写本任务书时该文件缺失，执行时若仍缺失，需说明并查 [转换说明](OM_CONVERSION.md) 和实际源码。

**建议回归命令**　使用系统 `pwsh`，分别从指定目录执行。将新增用例加入测试选择范围。测试未执行或数量为零不能视为通过。

后端目录 `VLStream-Cloud-Backend-Server/vls-stream`

```powershell
rtk bypass mvn -v
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
rtk mvn -ntp -Pdev -pl ruoyi-vlstream -am "-Dtest=VlsMqttV3AndCompatTest,IotProductSubModelServiceTest,IotDeviceRuntimeProfileTest,IotRuleEngineAndSecurityTest,SmartRuleValidatorTest,SmartRuleServiceTest,CloudDevicePassagesTest,AudioMonitorServiceTest,AudioLocalModelRuntimeTest" "-Dsurefire.failIfNoSpecifiedTests=false" test
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
```

前端目录 `VLStream-Web/VLStream-ui`

```powershell
rtk bypass node --test test/smart-rule-protocol.test.mjs test/passage-rules.test.mjs test/audio-monitor.test.mjs test/audio-algorithm-taxonomy.test.mjs test/iot-template-library.test.mjs test/device-models-helpers.test.mjs
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
rtk npm run build
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
```

**执行结束后交付**　按 P0-1、P0-2、P0-3、P1、P2 逐项列出改动、配置与迁移、测试数量、浏览器截图和未验项。给出硬件团队可直接联调的上报样例、回执、错误样例及预期结果。区分本机模拟、真实 Broker 联调、板端实测、模型效果与客户验收。车牌和停车另行安排。
