# VLStream CMS 桌面版

Windows 10 / 11 x64 · 单租户 · 当前 Windows 用户独立安装

运行安装程序，点击「立即安装」。程序会在桌面与开始菜单添加快捷方式。安装前请在系统盘预留至少 6 GB，运行时还需为业务数据留出空间。桌面版内置业务服务、设备服务、媒体服务、数据库与缓存，无需另装 Docker、浏览器、Java 或 Node.js。

从 0.1.0 或 0.1.1 升级时，请先退出旧版并备份本机数据目录，再运行新版 EXE，选择「重新安装」。已有账号、密码和业务数据会保留。缺少本机设备库时首次启动会自动创建。双击桌面的 **VLStream CMS** 即可打开，无需在浏览器中输入网址。

## 首次启动

首次启动请设置本机管理员密码并妥善保管。等待数据库初始化完成后，在 AI 首页点击「登录」，输入账号 `admin` 和刚设置的密码。密码由本人设置，桌面版没有预设密码，也不会生成明文密码文件。

登录后可从顶部切换 AI 首页和工作台，或从业务菜单进入设备、事件等页面。管理员可从右上角用户名进入「个人设置」修改密码。窗口关闭时程序会停止本机服务，请等待退出后再重新安装。

## 登录 OortCloud 和使用 AI

1. 先用本机管理员登录，再点击右上角 **OortCloud → 登录 OortCloud**。在独立窗口完成平台登录并确认授权。取消后仍可使用本机业务。
2. 返回原页面后，在右上角查看账号与用量。在「大模型管理」确认 OortCloud 已授权。需要有启用的 API 令牌、可用模型和额度。使用在线 AI 会把问题及处理所需的数据发往平台并可能扣费。
3. 在 AI 首页输入「本机共有多少台设备？」或在工作台底部的助手里提问。新装无设备时返回 0 台属于正常情况。

新安装的助手使用官方验票接口，无需填写应用密钥。首次授权会核对账号模型目录。若已有模型下线或不可用，请在「大模型管理」重新选择该账号可用的模型并测试连接。换号和重新登录保留已有选择。收费算力需单独授权。企业已配置的接入参数仍会生效。

## 数据和外部服务

- 程序安装到 `%LOCALAPPDATA%\Programs\VLStream CMS`，业务数据位于 `%LOCALAPPDATA%\VLStream CMS\Instance`。不同电脑或 Windows 用户之间不会自动同步。
- 本机数据目录中的 `integrations.json` 用于外部服务配置。进入主窗口后点击顶部信息按钮可打开此目录。修改后退出并重新启动。不要上传此目录、日志或密钥。
- 默认自动启动本机 WVP 和 ZLMediaKit。打开「设备管理 → VLStream 协议」检查绿色媒体状态。新安装尚未接入设备，数量为 0。可以点击左侧空白树提示新增区域。打开「事件管理 → 主动安全」可以切换处理状态。
- 接入已有设备服务时才填写 `WVP_ORIGIN`。该设置会替代本机设备服务，不会迁移设备。已有外部媒体服务可填写 `VLSTREAM_ZLM_BASE_URL` 和 `VLSTREAM_ZLM_SECRET`。仅使用可信站点。只在本机监听的服务无法直接接收其他电脑或硬件主动推送，现场接入要配置相应网络、摄像机、协议网关、厂商 SDK、MQTT 或 CameraRTC。安装包不附带这些外部资源。
- 关闭应用后备份整个 `Instance` 目录。卸载请使用 Windows「已安装的应用」中的 VLStream CMS。卸载保留本机数据，重新安装后继续使用原账号密码。请勿删除数据库或手动重置密钥来解决登录问题。
- 如遇启动失败，先检查磁盘和内存，再通过「打开日志目录」查看相关服务状态。问题反馈请先去掉个人信息与凭据。

## 运行组件与许可

本程序以独立进程运行下列组件。发行包中保留了对应的许可文件和第三方说明。组件源码与上游项目见以下链接。

- [Electron 45.8.2](https://github.com/electron/electron/releases/tag/v45.8.2) · 根目录 LICENSE、LICENSES.chromium.html
- [Node.js 24.24.0](https://nodejs.org/dist/v24.24.0/) · node/LICENSE
- [Eclipse Temurin 8u514-b01](https://github.com/adoptium/temurin8-binaries/releases/tag/jdk8u514-b01) · jre/LICENSE、jre/ASSEMBLY_EXCEPTION、jre/THIRD_PARTY_README
- [MySQL Community Server 8.0.46](https://cdn.mysql.com/Downloads/MySQL-8.0/mysql-8.0.46.tar.gz) · mysql/LICENSE
- [Redis 7.4.11](https://github.com/redis/redis/tree/7.4.11) · [Windows MSYS2 打包](https://github.com/redis-windows/redis-windows/releases/tag/7.4.11) · [MSYS2 runtime](https://github.com/msys2/msys2-runtime)
- VLStream CMS · cms/LICENSE、cms/THIRD_PARTY_NOTICES.md 与 cms/LICENSES
- [VLStream-Cloud-Lite 设备服务](https://github.com/OortCloudGroup/VLStream-Cloud-Lite/tree/25eac5e40bfdd2ecca74a545c0f96f92f2e2732e) · devices/LICENSE.txt
- [ZLMediaKit](https://github.com/ZLMediaKit/ZLMediaKit/tree/0629d2ad72cda3b339b16e1f82042c939b63b2bb) · media/LICENSE.txt
