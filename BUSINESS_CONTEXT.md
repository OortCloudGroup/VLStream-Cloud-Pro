# VLStream Pro 业务上下文

设备上线 → 视频接入 → 算法、数据与标注 → 固定训练包 → 训练、归档、转换 → 下发推理 → 事件、可选复核与处置。

## 先确认事实

- WVP 管设备、通道、归属、在线和视频。下发用业务 `deviceId`，详情和视频源用 WVP 行 ID。ZLM 管媒体，CameraRTC 独立。
- VLS 管租户、AI 和事件。区分 VLS、平台与 WVP 身份。接口验权限、可信租户和归属，异步恢复租户。改默认租户不迁移设备。
- 先查目标环境请求、日志、数据库和回执，再看源码、迁移、测试及文档。区分实现、部署与验收。结果不明查原单。
- 保存存储位置与对象键。区分公开附件与授权媒体，勿记凭据或签名链接。库表及初始化仅[新增 Flyway 迁移](VLStream-Cloud-Backend-Server/vls-stream/DATABASE_MIGRATIONS.md)。

## 按任务读原文

- [§1 租户、权限与助手](BUSINESS_PROCESSES.md#1-产品和身份边界)
- [§2 设备、视频、BIM、IPC 与 OTA](BUSINESS_PROCESSES.md#2-设备视频和远程管理) · [录像](docs/PLATFORM_RECORDING.md)
- [§3 算法与数据](BUSINESS_PROCESSES.md#3-算法数据和标注) · [导入](docs/dataset-import/README.md) · [智能标注](docs/dataset-import/SMART_ANNOTATION.md)
- [§4.1 固定包与删除保护](BUSINESS_PROCESSES.md#41-固定训练包和删除保护)
- [§4.2 训练](BUSINESS_PROCESSES.md#42-训练及自接算力) · [自接 AutoDL](docs/AI_COMPUTE_AUTODL.md)
- [§4.3 租约与结算](BUSINESS_PROCESSES.md#43-市场共享池和收费边界) · [算力市场](docs/COMPUTE_MARKET.md)
- [§5 模型与下发](BUSINESS_PROCESSES.md#5-模型转换归档与下发) · [OM 转换](docs/OM_CONVERSION.md)
- [§6 编排、事件、复核与工单](BUSINESS_PROCESSES.md#6-云端智能智能编排事件视觉复核与工单) · [云端智能](docs/CLOUD_AI.md)
- [§7 验收与待核项](BUSINESS_PROCESSES.md#7-验收与维护入口)
- [§8 Pro AIoT 物模型、网关与商城](BUSINESS_PROCESSES.md#8-pro-aiot-设备模型与服务商城)

训练、OM、Hi3519DV500、下发或 GPU 调度须读 `codex/VLSTREAM_AI_TRAINING_CONTEXT.md`。缺失时注明并核对源码和专项资料。

## 后续怎么维护

跨模块补读相关章节。细则见[业务流程](BUSINESS_PROCESSES.md)，本页仅维护主线、通则与索引。
