# VLStream-Camera-Gateway — 海康 ISUP 5.0 & 大华协议独立接入网关

独立部署的多协议摄像头接入网关，用于隔离厂商 C/C++ 原生动态库（海康 HCISUP SDK / 大华 NetSDK），通过 HTTP 与 `VLStream-Cloud-Backend-Server` 通信，并将实时视频流经 RTP over TCP 推送至 ZLMediaKit。

## 核心能力
- **海康 ISUP 5.0**：CMS 设备主动注册（7660）、AMS 报警订阅（7663/7662）、SS 抓拍图存储（6011）、SMS 实时推流（7665 → ZLM）、ISAPI 透传、云台 PTZ 与抓图。
- **大华协议**：NetSDK 主动注册监听（9500）、主动登录直连、全量智能图文报警订阅、HTTP 主动推送报警接收、GBPS 无界面实时推流至 ZLM、云台 PTZ 与抓图。
- **事件回推**：归一化 `AiEvent` 经有界队列 + 指数退避重试 + 熔断 + 本地 JSONL spool 补发，推送至主后端 `POST /vlsCameraGateway/internal/events`（鉴权头 `X-VLS-Gateway-Token`）。

## 接口清单（默认端口 8095）
- `GET /gateway/status`：适配器运行状态、熔断与事件队列统计
- `GET /gateway/devices`：在线设备列表
- `POST /gateway/adapters/{name}/restart`：重启指定适配器（`HIK_ISUP` / `DAHUA_NETSDK`）
- `POST /gateway/devices/{deviceId}/live`：开启实时流推流至 ZLM，返回流标识与播放地址
- `POST /gateway/devices/{deviceId}/stop`：停止实时流
- `POST /gateway/devices/{deviceId}/ptz`：基础云台控制（`action`: `up/down/left/right/upleft/upright/downleft/downright/zoomin/zoomout/focusin/focusout/stop`）
- `POST /gateway/devices/{deviceId}/snapshot`：实时抓图（返回 `image/jpeg`）
- `POST /gateway/devices/{deviceId}/isapi`：海康 ISUP ISAPI 透传
- `POST /gateway/dahua/devices/connect` / `DELETE /gateway/dahua/devices/{deviceId}`：大华设备动态注册/断开

## 构建与单测
```powershell
.\mvnw.cmd -B -ntp test package
```
