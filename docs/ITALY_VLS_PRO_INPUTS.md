# 意大利项目开发参数与联调样例

**平台现在可按 [任务书](ITALY_VLS_PRO_IMPLEMENTATION.md) 连续开发 P0、P1、P2。** 先用下方报文模拟相机，联调时用真实输出替换。硬件同事可直接收[对接补充需求单](ITALY_VLS_HARDWARE_HANDOFF.docx)，原协议不变。

## 1. 谁提供什么

| 时点 | 提供方 | 最少需要的材料 | 拿到后能验证什么 |
| --- | --- | --- | --- |
| 平台开发 | 项目负责人已提供 | [VLS-Protocol](VLS-Protocol.docx) 和五类联调标签 | 做接收、历史、权限、展示和告警测试。无需先备齐硬件、模型或客户证书 |
| 板端对接 | 我方硬件同事 | 回填补充需求单首页。提供相机型号与固件版本、阵列型号或方案、能输出的每类结果各一条脱敏样例。未定项写“待定” | 确定报文适配、实际通道、测量口径和计算位置 |
| MQTT 联调 | 我方运维与硬件同事 | 测试域名、端口、授权测试设备 ID、证书能力和纯数据模式说明或打码截图 | 核对相机连接、上报、业务回执、数据权限和无媒体外传。真实凭据仅在受控环境注入 |
| 交付前 | 客户 | 最终要统计和告警的声音类别、所供证书的用途 | 确定类别映射、告警开关和 TLS 认证分支。证书用途目前未定，先用测试 CA |

**可直接发给客户的两句话**

> For Audio Movida, which sounds should we report, and which should trigger alerts? We propose crowd noise, shouting, music, vehicle noise and other sounds.
>
> We will host the MQTT broker. Is the certificate you provide intended for the camera, your subscribing application, or our broker? If it is a CA certificate, whose identity should it verify?

硬件接口、六路位置、采样和校准由我方内部确认。若客户只需要统计，保留分类结果，关闭告警推送。不要索取或在群里传递私钥。

## 2. 硬件规格怎样定

先让硬件团队确认**能直接输出哪些结果**，只为缺少的结果补材料。测量、测向和分类可以由不同部件完成。建议相机汇总后一条 MQTT 连接上报，一台相机挂一个阵列，阵列有七个逻辑通道。能独立识别和管理才建子设备，内置模块由相机承载。

| 业务 | 板端直接报结果时 | 只能提供原始数据时 |
| --- | --- | --- |
| 七路声级 | 给出通道编号、单位、测量时间窗、故障状态和每路校准依据。确认有独立七路，区分 RMS、峰值与 A 计权等效声级 | 提供各路同步关系、采样率、位深、编码、通道顺序、增益或自动增益设置。声压级还要有麦克风灵敏度、采集链路标定与 A 计权处理依据 |
| 六路声源方向 | 说明哪六路参与、余下一路用途、0° 朝向、旋转方向、输出范围和无效标志。若只能报扇区，提供扇区边界 | 需六路同一时基的独立波形、通道到麦克风坐标的对应表、间距、固定时延和采样格式。七个音量值或一路混音不足以进行基于时差的测向 |
| 声音分类 | 给一份原始标签表、版本、置信度含义、是否多标签及脱敏事件。无需先提供权重 | 先明确允许在哪里推理。需要平台推理时，算法团队提供获准使用的模型、标签顺序、预处理和输入输出格式、测试样本及标注。用户无需自行找模型 |

dBFS 描述数字电平。未做声学校准时不生成 dB(A)。核对 [麦克风灵敏度和参考量](https://www.analog.com/en/resources/analog-dialogue/articles/understanding-microphone-sensitivity.html)、[LAeq 与测量时间窗](https://www.nti-audio.com/en/support/know-how/what-are-laeq-and-lafmax) 和 [基于多通道时延的测向](https://www.mathworks.com/help/phased/ref/phased.gccestimator.step.html)。I²C、RS485 或 LAN 的选型由硬件同事处理。原协议 §5.1、§5.2 的 RS-485 配置不能证明已有阵列数据接口。

## 3. 已选的五类声音与可改的测试参数

项目负责人已选定以下五类供开发联调。示例原始标签仅供模拟，实际模型能否覆盖五类仍需验证。正式映射按真实模型的版本和标签表配置。

| 业务编码 | 中文 | 英文 | 测试原始标签 | 判定边界 |
| --- | --- | --- | --- | --- |
| `crowd` | 人群喧闹 | Crowd noise | `Crowd` | 多人交谈、聚集嘈杂声 |
| `shouting` | 喊叫 | Shouting | `Shout` | 明显的高声呼喊，与一般交谈分开 |
| `music` | 音乐 | Music | `Music` | 扩音或现场音乐，可与人群声并存 |
| `traffic` | 车辆噪声 | Vehicle noise | `Traffic` | 行驶、发动机及喇叭等车辆声 |
| `other` | 其他 | Other | `Other` | 由已知标签明确映射到其他的声音 |

- **未知与安静**　未映射标签保留原值，标为 `unknown`，不计入“其他”。静音或无识别结果不造事件。分数低于阈值时保留原始记录和低置信标记，不触发告警。
- **联调参数**　测试时置信度 ≥ 0.50 且类别规则启用才触发，按租户、设备、阵列、规则与类别分别冷却 30 秒。冷却只抑制重复通知，不丢独立观测。默认关闭真实外发。参数和标签都可改，不据此承诺识别率或法定限值。
- **模型联调**　先验证每类正例、安静背景、混合声和易混淆反例。多标签模型要核对每类独立分数，不能强制单选。检查 `audio_monitor_worker.py` 的单声道输入、输出形状和分数处理。未获授权不采集、不留存现场音频。

## 4. 已有协议与本次补充

核对基准为项目负责人指定的 `VLStream-Cloud/docs/VLS-Protocol.docx`。编写时与 [Pro 内同名文件](VLS-Protocol.docx) 的 SHA-256 一致。**文档修订号为 1.14，消息头的协议版本字段用 `2.2`。** 以下是协议所描述的能力，具体固件以实测为准。

| 章节 | 已定义 | 本项目处理 |
| --- | --- | --- |
| §1.2、§2、§6 | 单设备双向总线、公共头、回执、重试、TLS 8883 | 我方提供 Broker。板端已有地址配置入口，证书种类和装载能力另验 |
| §3.6 | `device/state` 和视频源清单 | 无已配置视频源时传 `streams: []`。暂不可用的已有源按原规则标记。单靠空数组不能证明外传已关 |
| §4.10 | `aiBiz/modelReport` 上报规则运行快照 | 不写入逐秒电平、进出累计或类别结果，不因采样递增快照版本 |
| §4.11.1、§4.11.9 | `getCapabilities`、`getConfig`、`setConfig`。`runtime[]` 可返回 `enter_count` / `leave_count`、`rms_dbfs` / `peak_dbfs` 和 `audio_sample_fresh` | 前两项是会话计数，后几项是音频异常规则指标。不能推定已有自动分时上报、七路校准声级、测向或声音分类 |

### 建议新增的四种上报

以下字段和时长为**开发草案**。固件若已有等效字段，按真实消息做映射，统一后只发一份。测试主题 `vlstream/v2.2/dev/cam-demo-01/bus`，替换设备时同步替换主题和消息体 ID。沿用 MQTT 3.1.1、QoS 1、业务消息 `retain=false`、UTF-8 JSON、UTC。时间以采集端为准，`sentAt` 是发包时间。每个代码块是一条独立消息。

**通用规则**　`messageId` 用 UUID v4，重传不变。`record_id` 在相机、传感器或规则、业务类型内稳定唯一，跨重启不能复用。音频的 `sensor_id` 对应已绑定的阵列，内置且无独立标识才省略。`sampled_at` 为采样结束时间。缺失、离线、未校准和有效的 0 均需区分。以下样例无媒体、凭据或真实设备数据。

### A. 客流增量

测试每 60 秒一条，时间区间左闭右开。`observed=true` 时两个计数均为本区间内的非负整数。无人也报两个 0。观测不完整用 `observed=false` 并省略两个计数。`rule_id` 对应已保存的定向规则。下例进 2 人次、出 1 人次，不是摄像机开机以来的累计数。

```json
{
  "protocolVersion": "2.2",
  "messageId": "9915b94a-d777-470f-995e-643a2abd402f",
  "deviceId": "cam-demo-01",
  "sentAt": "2026-12-16T10:01:02Z",
  "msgDir": "dev2platform",
  "mainBizType": "aiBiz",
  "subBizType": "passengerFlowReport",
  "payload": {
    "record_id": "flow-001",
    "rule_id": "gate-01",
    "window_start": "2026-12-16T10:00:00Z",
    "window_end": "2026-12-16T10:01:00Z",
    "observed": true,
    "enter_count": 2,
    "leave_count": 1
  }
}
```

### B. 七路电平

联调每秒一包，测试用 1 秒 RMS 数字电平和同时间窗的 A 计权等效声级（LAeq,1s）。`channel` 取 1～7，同包不重复。`ok` 要有两项测量，`uncalibrated` 只带 `rms_dbfs`，`fault` 或 `no_sample` 不带测量值。正常完整包覆盖七路，缺少的通道标为缺测，不沿用上一秒。若设备返回瞬时值或峰值，必须按真实口径另行映射。

```json
{
  "protocolVersion": "2.2",
  "messageId": "8b34d69e-d8fb-4a94-93c4-9e8f8fe0d552",
  "deviceId": "cam-demo-01",
  "sentAt": "2026-12-16T10:01:02Z",
  "msgDir": "dev2platform",
  "mainBizType": "device",
  "subBizType": "audioLevelReport",
  "payload": {
    "record_id": "level-001",
    "sensor_id": "mic-demo-01",
    "sampled_at": "2026-12-16T10:01:00Z",
    "window_ms": 1000,
    "channels": [
      {
        "channel": 1,
        "status": "ok",
        "rms_dbfs": -38.2,
        "laeq_dba": 54.1
      },
      {
        "channel": 2,
        "status": "ok",
        "rms_dbfs": -35.3,
        "laeq_dba": 55.7
      },
      {
        "channel": 3,
        "status": "ok",
        "rms_dbfs": -26.5,
        "laeq_dba": 66.9
      },
      {
        "channel": 4,
        "status": "ok",
        "rms_dbfs": -33.8,
        "laeq_dba": 57.2
      },
      {
        "channel": 5,
        "status": "ok",
        "rms_dbfs": -41.1,
        "laeq_dba": 51.6
      },
      {
        "channel": 6,
        "status": "ok",
        "rms_dbfs": -39.7,
        "laeq_dba": 53.5
      },
      {
        "channel": 7,
        "status": "ok",
        "rms_dbfs": -30.4,
        "laeq_dba": 62.3
      }
    ]
  }
}
```

### C. 六路联合测向

默认每秒一条主声源结果。测试约定正前方为 0°，顺时针向右 90°、后方 180°、左侧 270°，角度在 [0°, 360°) 内。`doa_valid=false` 时省略角度。测试超过 3 秒未收到新采样显示“已过期”，时长可调。硬件明确安装朝向前不显示地理方位。

```json
{
  "protocolVersion": "2.2",
  "messageId": "cee56fa6-97e2-4fe9-a9a3-933e908d8511",
  "deviceId": "cam-demo-01",
  "sentAt": "2026-12-16T10:01:02Z",
  "msgDir": "dev2platform",
  "mainBizType": "aiBiz",
  "subBizType": "audioDoaReport",
  "payload": {
    "record_id": "doa-001",
    "sensor_id": "mic-demo-01",
    "sampled_at": "2026-12-16T10:01:00Z",
    "observation_id": "obs-001",
    "doa_valid": true,
    "doa_angle": 90
  }
}
```

### D. 声音分类

每个识别结果独立一条。同一观测有多类声音时使用不同的 `record_id`。只有能证明方向与分类来自同一声源观测时才共用 `observation_id`，否则省略。平台按模型版本和 `raw_label` 生成 `sound_type`。`confidence` 必须是 0～1 的有限数字。

```json
{
  "protocolVersion": "2.2",
  "messageId": "93fbce07-8e98-403c-8a08-f07695e0996e",
  "deviceId": "cam-demo-01",
  "sentAt": "2026-12-16T10:01:02Z",
  "msgDir": "dev2platform",
  "mainBizType": "aiBiz",
  "subBizType": "audioClassReport",
  "payload": {
    "record_id": "sound-001",
    "sensor_id": "mic-demo-01",
    "sampled_at": "2026-12-16T10:01:00Z",
    "observation_id": "obs-001",
    "raw_label": "Music",
    "confidence": 0.86,
    "model_version": "fixture-v1"
  }
}
```

### E. 业务回执与重放测试

沿用 §2.3。平台在相同主题返回独立消息，保留两级业务类型，反转方向并填写 `payload.sourceMsgId`。MQTT PUBACK 只确认传输。样例 A 落库后返回成功，重发 A 不再增加人次。

```json
{
  "protocolVersion": "2.2",
  "messageId": "168b76cb-87a0-461a-acf3-1bb5d8f2fa3a",
  "deviceId": "cam-demo-01",
  "sentAt": "2026-12-16T10:01:03Z",
  "msgDir": "platform2dev",
  "mainBizType": "aiBiz",
  "subBizType": "passengerFlowReport",
  "payload": {
    "sourceMsgId": "9915b94a-d777-470f-995e-643a2abd402f",
    "code": 200,
    "msg": "accepted",
    "errCode": 0
  }
}
```

将 C 复制为新包，`messageId` 改为 `98ca9021-e7c3-4150-9245-97e2d545c2c1`，`record_id` 改为 `doa-invalid-001`，角度改为 360。预期拒绝且原方向不被覆盖。下方业务错误号为提案。

```json
{
  "protocolVersion": "2.2",
  "messageId": "01519dda-db36-438c-b645-11d6635d11ee",
  "deviceId": "cam-demo-01",
  "sentAt": "2026-12-16T10:01:03Z",
  "msgDir": "platform2dev",
  "mainBizType": "aiBiz",
  "subBizType": "audioDoaReport",
  "payload": {
    "sourceMsgId": "98ca9021-e7c3-4150-9245-97e2d545c2c1",
    "code": 400,
    "msg": "invalid angle",
    "errCode": 4001,
    "errDetail": "doa_angle must be in [0,360)"
  }
}
```

| 复测方式 | 预期 |
| --- | --- |
| 重放 A 原包，再仅改 `messageId` 重发相同业务记录 | 仍是进 2、出 1。新消息回执关联新请求。相同记录 ID 内容冲突返回 409 |
| B 的第 2 路改为未校准，第 5 路故障，第 7 路有效 0 dBFS | 分别仅显示数字电平、显示故障、保留零值。其余四路正常 |
| C 依次提供 359°、0°、无效、超时，随后补发旧包 | 方向正确跨零，无效或超时清除当前指向，旧样本只进历史 |
| D 逐一替换五个测试标签，另测未知标签、重复事件及 0.49、0.50 两个分数 | 五类映射准确，未知不告警。开启测试规则后验证阈值和冷却，禁止真实外发 |
| 模拟入库失败、其他设备冒用相机、租户切换 | 临时失败不回成功，非法身份不写入也不泄露信息，无跨租户访问 |

除专门测试重复和冲突外，新观测都要换新消息及记录 ID，并推进采样时间。400、409 停止重发并排查。超时或临时故障按 §6 退避，5、15、30、60 秒，最长 5 分钟。断网缓存容量和可补发时长由硬件团队说明。
