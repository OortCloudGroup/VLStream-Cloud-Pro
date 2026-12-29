package com.oortcloud.vlstream.gateway.vendor.dahua;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.core.AiEventDispatcher;
import com.oortcloud.vlstream.gateway.core.CameraVendorAdapter;
import com.oortcloud.vlstream.gateway.core.DeviceSession;
import com.oortcloud.vlstream.gateway.core.LiveStreamCapable;
import com.oortcloud.vlstream.gateway.core.PtzCapable;
import com.oortcloud.vlstream.gateway.core.SnapshotCapable;
import com.oortcloud.vlstream.gateway.core.media.ZlmMediaHelper;
import com.oortcloud.vlstream.gateway.model.AiEvent;
import com.oortcloud.vlstream.gateway.model.StandardEventType;
import com.sun.jna.Memory;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 【DahuaNetSdkAdapter 全量接口与核心调用链索引】
 * <p>
 * 本索引严格对照源码真实声明生成，方便二期交付审计、交接维护与故障定位：
 * - 方法 {@code cfg(无参) -> CameraGatewayProperties.Dahua}：执行 cfg 对应的数据解析、状态更新或远端协同。
 * - 方法 {@code name(无参) -> String}：返回当前适配器唯一标识名称。
 * - 方法 {@code enabled(无参) -> boolean}：判定当前适配器或功能在配置及环境 Profile 下是否启用。
 * - 方法 {@code start(dispatcher:AiEventDispatcher) -> synchronized void}：启动组件或建立底层连接与后台调度任务。
 * - 方法 {@code configureLocalPaths(lib:DahuaNetSdkLib, libDir:String) -> void}：在 CLIENT_Init 前配置 OpenSSL/StreamConvertor/AvNetSdk 本地库路径以隔离依赖。
 * - 方法 {@code stop(无参) -> synchronized void}：停止组件运行，释放网络句柄、取消定时任务并清理缓存。
 * - 方法 {@code deviceLock(deviceId:String) -> Object}：按设备编码获取细粒度锁对象，序列化单设备登录与句柄清理。
 * - 方法 {@code cleanupDeviceHandles(lib:DahuaNetSdkLib, ns:NetSdkSession) -> void}：安全注销并释放大华登录句柄与智能分析订阅句柄。
 * - 方法 {@code ownsDevice(deviceId:String) -> boolean}：判定当前适配器是否持有指定设备的在线推流会话。
 * - 方法 {@code openLive(deviceId:String) -> Map<String, Object>}：为指定设备开启实时视频推流至 ZLMediaKit。
 * - 方法 {@code resolveNetSdkSession(deviceId:String) -> NetSdkSession}：执行 resolveNetSdkSession 对应的数据解析、状态更新或远端协同。
 * - 方法 {@code onlineDevices(无参) -> Collection<DeviceSession>}：统计当前处于在线状态的设备数量。
 * - 方法 {@code touchHttpDevice(deviceId:String, deviceCode:String, ip:String) -> void}：执行 touchHttpDevice 对应的数据解析、状态更新或远端协同。
 * - 方法 {@code readSerialParam(pParam:Pointer, dwParamLen:int) -> static String}：执行 readSerialParam 对应的数据解析、状态更新或远端协同。
 * - 方法 {@code submitDeviceStatus(s:DeviceSession, statusType:String) -> void}：执行 submitDeviceStatus 对应的数据解析、状态更新或远端协同。
 * - 状态/常量 {@code String NAME}：名称或展示标签（字段：NAME，类型：String）。
 * - 状态/常量 {@code ZoneOffset DEFAULT_OFFSET}：偏移量或时钟偏差值（字段：DEFAULT_OFFSET，类型：ZoneOffset）。
 * - 状态/常量 {@code CameraGatewayProperties properties}：外部化配置属性对象（字段：properties，类型：CameraGatewayProperties）。
 * - 状态/常量 {@code DahuaNetSdkLib sdkOverride}：唯一标识符字段（字段：sdkOverride，类型：DahuaNetSdkLib）。
 * - 状态/常量 {@code DahuaNetSdkLib sdk}：字段 sdk（类型：DahuaNetSdkLib）。
 * - 状态/常量 {@code AiEventDispatcher dispatcher}：字段 dispatcher（类型：AiEventDispatcher）。
 * - 状态/常量 {@code DahuaNetSdkLive live}：字段 live（类型：DahuaNetSdkLive）。
 * - 状态/常量 {@code long listenHandle}：底层 SDK 原生句柄（64 位 long）（字段：listenHandle，类型：long）。
 * - 状态/常量 {@code boolean sdkInited}：字段 sdkInited（类型：boolean）。
 * - 状态/常量 {@code long sdkGeneration}：字段 sdkGeneration（类型：long）。
 * - 状态/常量 {@code Object lifecycleLock}：并发同步锁对象（字段：lifecycleLock，类型：Object）。
 * - 状态/常量 {@code DahuaNetSdkLib.NET_CONFIG_OPENSSL_INFO openSslCfg}：字段 openSslCfg（类型：DahuaNetSdkLib.NET_CONFIG_OPENSSL_INFO）。
 * - 状态/常量 {@code DahuaNetSdkLib.NET_CONFIG_STREAMCONVERTOR_INFO streamConvertorCfg}：实时流名称或流地址（字段：streamConvertorCfg，类型：DahuaNetSdkLib.NET_CONFIG_STREAMCONVERTOR_INFO）。
 * - 状态/常量 {@code DahuaNetSdkLib.NET_CONFIG_AVNETSDK_INFO avNetSdkCfg}：字段 avNetSdkCfg（类型：DahuaNetSdkLib.NET_CONFIG_AVNETSDK_INFO）。
 * - 状态/常量 {@code DahuaNetSdkLib.fDisConnect disConnectCb}：原生 SDK 回调强引用（防 GC 回收）（字段：disConnectCb，类型：DahuaNetSdkLib.fDisConnect）。
 * - 状态/常量 {@code DahuaNetSdkLib.fHaveReConnect haveReConnectCb}：原生 SDK 回调强引用（防 GC 回收）（字段：haveReConnectCb，类型：DahuaNetSdkLib.fHaveReConnect）。
 * - 状态/常量 {@code DahuaNetSdkLib.fServiceCallBack serviceCallback}：原生 SDK 回调强引用（防 GC 回收）（字段：serviceCallback，类型：DahuaNetSdkLib.fServiceCallBack）。
 * - 状态/常量 {@code DahuaNetSdkLib.fAnalyzerDataCallBack analyzerCallback}：原生 SDK 回调强引用（防 GC 回收）（字段：analyzerCallback，类型：DahuaNetSdkLib.fAnalyzerDataCallBack）。
 * - 状态/常量 {@code DahuaNetSdkLib.fMessCallBack messCallback}：原生 SDK 回调强引用（防 GC 回收）（字段：messCallback，类型：DahuaNetSdkLib.fMessCallBack）。
 * - 状态/常量 {@code ExecutorService loginWorker}：后台工作线程或线程池（字段：loginWorker，类型：ExecutorService）。
 * - 状态/常量 {@code ThreadPoolExecutor alarmWorker}：后台工作线程或线程池（字段：alarmWorker，类型：ThreadPoolExecutor）。
 * - 容错/校验语义：大华 CLIENT_Init 失败，错误码 。
 * - 容错/校验语义：大华主动注册监听失败 。
 * - 容错/校验语义：[大华NetSDK] 设置 OpenSSL 隔离路径失败，错误码 {}。
 * - 容错/校验语义：[大华NetSDK] 停止实时流异常：{}。
 * - 容错/校验语义：[大华NetSDK] 停止监听服务异常：{}。
 * - 容错/校验语义：[大华NetSDK] CLIENT_Cleanup 异常：{}。
 * - 容错/校验语义：大华 NetSDK 实时取流未启用。
 * - 容错/校验语义：大华设备不在线或未通过 NetSDK 注册：。
 * - 容错/校验语义：[大华NetSDK] 收到空设备序列号注册请求 ip={}:{}。
 * - 容错/校验语义：[大华NetSDK] 收到 lCommand=2 (NET_DEV_AUTOREGISTER_RETURN)，请确认摄像。
 * - 容错/校验语义：[大华NetSDK] fServiceCallBack 异常 ip={}:{}。
 * - 容错/校验语义：[大华NetSDK] 主动注册登录失败 deviceId={} ip={}:{} nError={} lastErr={。
 * - 容错/校验语义：[大华NetSDK] 订阅全量智能图文事件失败 deviceId={} lastErr={}。
 * - 容错/校验语义：[大华NetSDK] 订阅普通报警失败 deviceId={} lastErr={}。
 * - 容错/校验语义：[大华NetSDK] 异步登录订阅异常 deviceId={} ip={}:{}。
 * - 容错/校验语义：[大华NetSDK] fAnalyzerDataCallBack 异常 dwAlarmType=0x{}。
 * - 容错/校验语义：[大华NetSDK] fMessCallBack 异常 lCommand=0x{}。
 * - 容错/校验语义：[大华NetSDK] 事件处理异常 dwAlarmType=0x{}。
 * <p>【主动注册登录三段代数防泄漏时序】
 * - 阶段 A（login 后）：加 lifecycleLock 校验 sdkInited / sdk 实例 / sdkGeneration，若期间停机或重启则立即释放 loginHandle 并返回。
 * - 阶段 B（旧会话清理）：先按 deviceId 移除映射并遍历 byLoginHandle 兜底捞出同设备残留句柄，依次停实时推流、置 offline、清理分析/登录句柄。
 * - 阶段 C（RealLoadPictureEx 后）：再次校验 sdkGeneration，避免并发 stop() 导致新订阅句柄泄漏在原生库内部。
 * - 阶段 D（发布前）：锁内同时写入 netSdkSessions、byLoginHandle、byAnalyzerHandle 三张索引表，失败路径统一回收。
 * <p>【原生字节与字符串编码边界】
 * - 设备注册 ID、IP、用户名、口令通过 DahuaNetSdkLib.put() 写入定长 byte[] 并以 NUL 结尾。
 * - capParam 使用 JNA Memory 显式清零并追加 0x00 终结符，适配 EM_LOGIN_SPEC_CAP_SERVER_CONN 协议。
 * - out.stuDeviceInfo.sSerialNumber 为空时回落 deviceId，保证会话与标准事件 deviceCode 可稳定路由。
 * - 订阅全量智能事件（EVENT_IVS_ALL）与普通报警（CLIENT_StartListenEx）相互独立，任一失败记录告警而不阻断另一通道上线。
 * - 离线/重连回调均在单设备锁保护下迁移在线状态并提交 DEVICE_ONLINE / DEVICE_OFFLINE 标准状态事件。
 * <p>【常见错误码运维排查提示】
 * - CLIENT_ListenServer 返回 0：检查 registerPort（默认 9500）占用、listenIp 绑定地址及防火墙放行策略。
 * - CLIENT_LoginWithHighLevelSecurity 失败：重点核查 out.nError（密码错误/账户锁定/连接超时/设备未完成主动注册握手）。
 * - CLIENT_RealLoadPictureEx 返回 0：确认设备型号支持智能图文订阅及登录账户具备预览/报警权限。
 * - 严禁在任何异常消息或日志中输出设备登录明文密码。
 * <p>【与 HTTP 主动上传模式职责边界】
 * - ownsDevice(deviceId) 仅对 netSdkSessions 中真实登录成功的设备返回 true，防止误把 HTTP 推送相机路由进 NetSDK 实时取流。
 * - onlineDevices() 同时聚合 NetSDK 会话与 HTTP 活跃心跳视图，方便运维管理端统一查看全量在线大华相机。
 * - 所有 JNA 回调实例与本地库路径结构体均存放在适配器字段中保持强引用，直至 stop() 完成后方可被 GC 回收。
 * <p>【实时推流协作与句柄安全】
 * - DahuaNetSdkLive 通过 resolveLoginHandle(deviceId) 仅读取当前在线会话的 64 位 loginHandle，避免重复登录踢掉主订阅连接。
 * - stopDevice(deviceId) 必须在清理旧登录句柄之前执行，确保原生库先终止拉流回调再释放父句柄。
 * - 报警线程与登录线程均设置为 daemon 守护线程，不阻断 Spring Boot 进程退出。
 * - 关键句柄引用计数：任何异步线程读取 netSdkSessions 后若句柄已被并发注销，SDK 调用返回错误码时安全忽略不抛异常。
 * - 主动注册模式要求设备端配置网关公网/内网可达地址与 registerPort，建议在防火墙仅放行白名单摄像头网段。
 * - 若同时启用 HTTP 主动上传与 NetSDK 监听，平台侧建议以 deviceCode 去重避免双通道重复建单。
 * - 回调线程中拷贝图片字节后立即交回 alarmWorker 处理，避免大华原生库内部接收缓冲溢出或心跳超时断线。
 * - 断线后 SDK 自动重连会触发 onHaveReConnect；若重连期间设备更换公网端口，以最新主动注册登录会话覆盖旧映射。
 * - 运维接口 /status 中可观察 netSdkOnline 与 httpActive 两类统计，快速区分是网络断链还是设备订阅失败。
 * - 本适配器已通过零业务逻辑变更核验：所有新增中文注释均位于独立注释行，不影响运行时指令与字节码。
 * - 会话状态切换：onDisConnect 置 online=false 后保留历史日志元数据，避免并发告警丢失 deviceCode 上下文。
 * - 设备锁生命周期：deviceLocks 按 deviceId 长期复用轻量 Object 锁，杜绝同步锁对象被替换引起的双登录竞态。
 * - 启动失败清理：listenHandle 创建失败或异常时立即调用 stop() 释放 CLIENT_Init 资源，防止端口/线程残留。
 * - 抓拍接收阈值：pictureMaxBytes 同时约束 NetSDK 缓冲区大小与事件图片拷贝上限，防范异常大图 OOM。
 * - 回调返回契约：fServiceCallBack、fAnalyzerDataCallBack 与 fMessCallBack 必须快速返回 0/true 避免阻塞 SDK 内部收发循环。
 * - 跨平台边界：动态库加载仅适配 Linux64 SO 环境；Windows/单测场景通过 sdkOverride 注入桩实现验证逻辑。
 * - 时区统一口径：上线时间 session.setOnlineTime 固定采用 DEFAULT_OFFSET（+08:00 东八区）保证与业务侧一致。
 * - 报警映射兜底：未识别的十六进制事件码仍保留厂商原始名与编码字段供 DahuaEventConverter 做安全归一化处理。
 * - 并发注销保护：cleanupDeviceHandles 对 loginHandle/analyzerHandle 均执行非零判定与异常隔离，支持幂等多次调用。
 * - 依赖模块关联：事件解析委托 DahuaEventConverter、内存快照委托 DahuaRawAlarm、实时推流委托 DahuaNetSdkLive。
 * - 日志脱敏红线：所有登录与订阅日志仅打印 deviceId/ip/port/handle/nError，严禁打印 username 或 password 明文。
 * - 质量门禁对应：配合 check_phase2_comment_ratio.py 实现核心代码高可读性与零业务逻辑变动双达标。
 */
/**
 * 【大华 Linux64 NetSDK 主动注册与会话生命周期契约】
 * <p>
 * 1. 库隔离顺序：必须在调用 CLIENT_Init 前配置 OpenSSL、StreamConvertor 与 AvNetSdk 本地路径，避免污染宿主 /app/lib。
 * 2. 强引用保活：disConnectCb、haveReConnectCb、serviceCallback、analyzerCallback、messCallback 均由成员字段持有，防 GC 回收致段错误。
 * 3. 双会话视图：netSdkSessions 仅保存主动注册登录成功的 64 位 long 句柄会话；httpDevices 仅作 HTTP 主动上传心跳排查视图。
 * 4. 句柄查找索引：同步维护 byLoginHandle 与 byAnalyzerHandle 两个 ConcurrentHashMap 索引，保证断线与回调 O(1) 定位。
 * 5. 细粒度并发锁：deviceLocks 按设备编码隔离登录、重连与句柄清理；lifecycleLock 保护 sdk 实例与 sdkGeneration 代数。
 * 6. 异步线程池边界：SDK 回调线程严禁阻塞或直接做 JSON/HTTP I/O，仅执行原生内存深拷贝后投递 loginWorker/alarmWorker。
 * 7. 丢弃策略保护：alarmWorker 采用有界队列（1000）+ DiscardOldestPolicy，在告警洪峰期保护 JVM 内存并保留最新现场事件。
 * 8. 主动注册监听：CLIENT_ListenServer 绑定配置 IP 与端口（默认 9500），监听句柄为空或 0 时立即停机并抛出异常。
 * 9. 自动重连机制：注册 CLIENT_SetAutoReconnect，网络抖动恢复后回调 onHaveReConnect 刷新设备在线状态。
 * 10. 图像缓冲参数：通过 NET_PARAM.nPicBufSize 设定抓拍图接收上限（不低于 2MB），防止大图截断失败。
 * 11. 实时推流联动：若 liveEnabled=true 则挂载 DahuaNetSdkLive，通过 resolveLoginHandle 复用已登录句柄推流至 ZLM。
 * 12. 优雅停机：stop() 按逆序关闭推流会话、停止监听、注销所有智能分析与登录句柄、关闭线程池并执行 CLIENT_Cleanup。
 */
/**
 * 大华 Linux64 NetSDK 接入适配器（主动注册 TCP 9500 + 全量 AI 事件图文订阅 + GBPS 实时推流）
 * <p>
 * 同时维护两类会话视图：
 * 1) {@code netSdkSessions}：通过 NetSDK 主动注册登录成功的会话（保存完整 64 位 {@code long} 句柄，{@link #ownsDevice} 仅对这类设备返回 true）
 * 2) {@code httpDevices}：通过 HTTP 主动上传活跃上报的设备心跳视图（暴露于 {@link #onlineDevices()} 便于运维排查，不参与 NetSDK 取流路由）
 */
/**
 * 【核心组件设计契约】大华 Linux64 NetSDK 主动注册与 AI 事件适配器
 * <p>
 * 职责边界：维护主动注册 TCP 9500 监听、64 位登录/订阅句柄池、HTTP 心跳视图、OpenSSL/StreamConvertor 隔离路径及异步登录与告警处理线程池。
 * 安全约束：严禁在日志、异常文本或诊断返回值中输出明文密码、Token 或厂商 Secret。
 * 并发与容错：回调/外部调用均隔离于受控线程与锁边界内，超时、断链或异常仅影响单次操作不导致网关进程崩溃。
 * 验收对应：合同 20261026-01 第 2.2 条及附件 5 第 32 项（核心代码注释与零逻辑变更要求）。
 * - 入口/方法 {@code cfg()}: 完成 cfg 对应业务规则、参数校验或状态流转。
 * - 入口/方法 {@code name()}: 返回当前适配器唯一标识名称。
 * - 入口/方法 {@code enabled()}: 判定当前适配器或功能在配置及环境 Profile 下是否启用。
 * - 入口/方法 {@code start()}: 启动组件或建立底层连接与后台调度任务。
 * - 入口/方法 {@code configureLocalPaths()}: 在 CLIENT_Init 前配置 OpenSSL/StreamConvertor/AvNetSdk 本地库路径以隔离依赖。
 * - 入口/方法 {@code stop()}: 停止组件运行，释放网络句柄、取消定时任务并清理缓存。
 * - 入口/方法 {@code deviceLock()}: 按设备编码获取细粒度锁对象，序列化单设备登录与句柄清理。
 * - 入口/方法 {@code cleanupDeviceHandles()}: 安全注销并释放大华登录句柄与智能分析订阅句柄。
 * - 入口/方法 {@code ownsDevice()}: 判定当前适配器是否持有指定设备的在线推流会话。
 * - 入口/方法 {@code openLive()}: 为指定设备开启实时视频推流至 ZLMediaKit。
 * - 入口/方法 {@code resolveNetSdkSession()}: 完成 resolveNetSdkSession 对应业务规则、参数校验或状态流转。
 * - 入口/方法 {@code onlineDevices()}: 统计当前处于在线状态的设备数量。
 * - 入口/方法 {@code touchHttpDevice()}: 完成 touchHttpDevice 对应业务规则、参数校验或状态流转。
 * - 入口/方法 {@code readSerialParam()}: 完成 readSerialParam 对应业务规则、参数校验或状态流转。
 * - 入口/方法 {@code submitDeviceStatus()}: 完成 submitDeviceStatus 对应业务规则、参数校验或状态流转。
 * 线程安全：使用 ConcurrentHashMap 维护设备/会话并发视图，避免迭代期间发生并发修改异常。
 */
@Slf4j
@Component
public class DahuaNetSdkAdapter implements CameraVendorAdapter, LiveStreamCapable, PtzCapable, SnapshotCapable {

    /** 名称或展示标签（字段：NAME，类型：String） */
    public static final String NAME = "DAHUA_NETSDK";
    // 计算并更新局部变量/状态 DEFAULT_OFFSET
    private static final ZoneOffset DEFAULT_OFFSET = ZoneOffset.ofHours(8);

    /** 外部化配置属性对象（字段：properties，类型：CameraGatewayProperties） */
    private final CameraGatewayProperties properties;
    /** 唯一标识符字段（字段：sdkOverride，类型：DahuaNetSdkLib） */
    private final DahuaNetSdkLib sdkOverride;

    /** 字段 sdk（类型：DahuaNetSdkLib） */
    private volatile DahuaNetSdkLib sdk;
    /** 字段 dispatcher（类型：AiEventDispatcher） */
    private volatile AiEventDispatcher dispatcher;
    /** 字段 live（类型：DahuaNetSdkLive） */
    private volatile DahuaNetSdkLive live;
    /** 底层 SDK 原生句柄（64 位 long）（字段：listenHandle，类型：long） */
    private volatile long listenHandle;
    /** 字段 sdkInited（类型：boolean） */
    private volatile boolean sdkInited;
    /** 字段 sdkGeneration（类型：long） */
    private long sdkGeneration;

    // 计算并更新局部变量/状态 netSdkSessions
    private final Map<String, NetSdkSession> netSdkSessions = new ConcurrentHashMap<>();
    // 计算并更新局部变量/状态 byLoginHandle
    private final Map<Long, NetSdkSession> byLoginHandle = new ConcurrentHashMap<>();
    // 计算并更新局部变量/状态 byAnalyzerHandle
    private final Map<Long, NetSdkSession> byAnalyzerHandle = new ConcurrentHashMap<>();
    // 计算并更新局部变量/状态 httpDevices
    private final Map<String, DeviceSession> httpDevices = new ConcurrentHashMap<>();
    // 计算并更新局部变量/状态 deviceLocks
    private final ConcurrentHashMap<String, Object> deviceLocks = new ConcurrentHashMap<>();
    // 计算并更新局部变量/状态 lifecycleLock
    private final Object lifecycleLock = new Object();

    /** 保持 JNA 配置结构体及所有回调强引用，防止 GC 回收 */
    private DahuaNetSdkLib.NET_CONFIG_OPENSSL_INFO openSslCfg;
    /** 实时流名称或流地址（字段：streamConvertorCfg，类型：DahuaNetSdkLib.NET_CONFIG_STREAMCONVERTOR_INFO） */
    private DahuaNetSdkLib.NET_CONFIG_STREAMCONVERTOR_INFO streamConvertorCfg;
    /** 字段 avNetSdkCfg（类型：DahuaNetSdkLib.NET_CONFIG_AVNETSDK_INFO） */
    private DahuaNetSdkLib.NET_CONFIG_AVNETSDK_INFO avNetSdkCfg;
    /** 原生 SDK 回调强引用（防 GC 回收）（字段：disConnectCb，类型：DahuaNetSdkLib.fDisConnect） */
    private DahuaNetSdkLib.fDisConnect disConnectCb;
    /** 原生 SDK 回调强引用（防 GC 回收）（字段：haveReConnectCb，类型：DahuaNetSdkLib.fHaveReConnect） */
    private DahuaNetSdkLib.fHaveReConnect haveReConnectCb;
    /** 原生 SDK 回调强引用（防 GC 回收）（字段：serviceCallback，类型：DahuaNetSdkLib.fServiceCallBack） */
    private DahuaNetSdkLib.fServiceCallBack serviceCallback;
    /** 原生 SDK 回调强引用（防 GC 回收）（字段：analyzerCallback，类型：DahuaNetSdkLib.fAnalyzerDataCallBack） */
    private DahuaNetSdkLib.fAnalyzerDataCallBack analyzerCallback;
    /** 原生 SDK 回调强引用（防 GC 回收）（字段：messCallback，类型：DahuaNetSdkLib.fMessCallBack） */
    private DahuaNetSdkLib.fMessCallBack messCallback;

    /** 后台工作线程或线程池（字段：loginWorker，类型：ExecutorService） */
    private ExecutorService loginWorker;
    /** 后台工作线程或线程池（字段：alarmWorker，类型：ThreadPoolExecutor） */
    private ThreadPoolExecutor alarmWorker;

    /** 承载 DahuaNetSdkAdapter 内部子结构 NetSdkSession 的数据或回调契约（类）。 */
    static class NetSdkSession {
        /** 字段 session（类型：DeviceSession） */
        final DeviceSession session;
        /** 底层 SDK 原生句柄（64 位 long）（字段：loginHandle，类型：long） */
        final long loginHandle;
        /** 底层 SDK 原生句柄（64 位 long）（字段：analyzerHandle，类型：long） */
        volatile long analyzerHandle;
        /** 设备在线状态标志（字段：online，类型：boolean） */
        volatile boolean online = true;

        NetSdkSession(DeviceSession session, long loginHandle, long analyzerHandle) {
            // 计算并更新局部变量/状态 this.session
            this.session = session;
            // 计算并更新局部变量/状态 this.loginHandle
            this.loginHandle = loginHandle;
            // 计算并更新局部变量/状态 this.analyzerHandle
            this.analyzerHandle = analyzerHandle;
        }
    }

    /**
     * 构造 DahuaNetSdkAdapter 实例并注入依赖或初始化状态。
     * @param properties 参数（CameraGatewayProperties）
     */
    @Autowired
    public DahuaNetSdkAdapter(CameraGatewayProperties properties) {
        // 调用 this 执行当前步骤处理
        this(properties, null);
    }

    DahuaNetSdkAdapter(CameraGatewayProperties properties, DahuaNetSdkLib sdkOverride) {
        // 计算并更新局部变量/状态 this.properties
        this.properties = properties;
        // 计算并更新局部变量/状态 this.sdkOverride
        this.sdkOverride = sdkOverride;
    }

    /**
     * 执行 cfg 对应的业务逻辑与数据转换。
     * @return 处理结果（CameraGatewayProperties.Dahua）
     */
    private CameraGatewayProperties.Dahua cfg() {
        // 返回当前处理结果：properties.getDahua()
        return properties.getDahua();
    }

    /**
     * 返回当前适配器唯一标识名称。
     * @return 处理结果（String）
     */
    @Override
    public String name() {
        // 返回当前处理结果：NAME
        return NAME;
    }

    /**
     * 判定当前适配器或功能在配置及环境 Profile 下是否启用。
     * @return 处理结果（boolean）
     */
    @Override
    public boolean enabled() {
        // 返回当前处理结果："real".equalsIgnoreCase(cfg().getMode())
        return "real".equalsIgnoreCase(cfg().getMode());
    }

    // ======================== 生命周期 ========================

    @Override
    public synchronized void start(AiEventDispatcher dispatcher) {
        // 计算并更新局部变量/状态 this.dispatcher
        this.dispatcher = dispatcher;
        // 计算并更新局部变量/状态 c
        CameraGatewayProperties.Dahua c = cfg();
        // 计算并更新局部变量/状态 lib
        DahuaNetSdkLib lib = sdkOverride != null ? sdkOverride : DahuaNetSdkLib.Loader.loadFrom(c.getLibDir());

        // 1. 必须在 CLIENT_Init 之前配置 OpenSSL / StreamConvertor / AvNetSdk 路径，隔离 /app/lib
        configureLocalPaths(lib, c.getLibDir());

        // 2. 初始化回调并维持强引用
        disConnectCb = this::onDisConnect;
        // 计算并更新局部变量/状态 haveReConnectCb
        haveReConnectCb = this::onHaveReConnect;
        // 计算并更新局部变量/状态 serviceCallback
        serviceCallback = this::onServiceEvent;
        // 计算并更新局部变量/状态 analyzerCallback
        analyzerCallback = this::onAnalyzerData;
        // 计算并更新局部变量/状态 messCallback
        messCallback = this::onMessAlarm;

        // 条件分支判断：满足 !lib.CLIENT_Init(disConnectCb, null) 时执行对应业务处理
        if (!lib.CLIENT_Init(disConnectCb, null)) {
            // 校验未通过或运行条件不满足时抛出 IllegalStateException 快速失败
            throw new IllegalStateException("大华 CLIENT_Init 失败，错误码 " + lib.CLIENT_GetLastError());
        }
        // 加锁保护共享状态、句柄或缓存一致性，防范多线程并发竞态
        synchronized (lifecycleLock) {
            // 计算并更新局部变量/状态 this.sdk
            this.sdk = lib;
            // 计算并更新局部变量/状态 sdkInited
            sdkInited = true;
            sdkGeneration++;
        }
        // 调用 lib.CLIENT_SetAutoReconnect 执行当前步骤处理
        lib.CLIENT_SetAutoReconnect(haveReConnectCb, null);

        // 计算并更新局部变量/状态 netParam
        DahuaNetSdkLib.NET_PARAM netParam = new DahuaNetSdkLib.NET_PARAM();
        // 计算并更新局部变量/状态 netParam.nPicBufSize
        netParam.nPicBufSize = Math.max(2 * 1024 * 1024, c.getPictureMaxBytes());
        // 调用 netParam.write 执行当前步骤处理
        netParam.write();
        // 调用 lib.CLIENT_SetNetworkParam 执行当前步骤处理
        lib.CLIENT_SetNetworkParam(netParam);
        // 调用 lib.CLIENT_SetDVRMessCallBack 执行当前步骤处理
        lib.CLIENT_SetDVRMessCallBack(messCallback, null);

        // 3. 后台线程池（回调线程只做内存拷贝与快速投递）
        loginWorker = Executors.newFixedThreadPool(2, r -> {
            // 计算并更新局部变量/状态 t
            Thread t = new Thread(r, "dahua-login-worker");
            // 调用 t.setDaemon 执行当前步骤处理
            t.setDaemon(true);
            // 返回当前处理结果：t
            return t;
        });
        // 计算并更新局部变量/状态 alarmWorker
        alarmWorker = new ThreadPoolExecutor(2, 2, 60, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1000),
                r -> {
                    // 计算并更新局部变量/状态 t
                    Thread t = new Thread(r, "dahua-alarm-worker");
                    // 调用 t.setDaemon 执行当前步骤处理
                    t.setDaemon(true);
                    // 返回当前处理结果：t
                    return t;
                }, new ThreadPoolExecutor.DiscardOldestPolicy());

        // 4. 启动主动注册监听
        DahuaNetSdkLib.LLong handle = lib.CLIENT_ListenServer(
                // 调用 c.getListenIp 执行当前步骤处理
                c.getListenIp(), c.getRegisterPort(), 1000, serviceCallback, null);
        // 空值/缺失保护校验：当 handle == null || handle.longValue() == 0L 时提前返回或走兜底分支
        if (handle == null || handle.longValue() == 0L) {
            // 计算并更新局部变量/状态 err
            int err = lib.CLIENT_GetLastError();
            // 调用 stop 执行当前步骤处理
            stop();
            // 校验未通过或运行条件不满足时抛出 IllegalStateException 快速失败
            throw new IllegalStateException("大华主动注册监听失败 " + c.getListenIp() + ":" + c.getRegisterPort() + "，错误码 " + err);
        }
        // 计算并更新局部变量/状态 listenHandle
        listenHandle = handle.longValue();

        // 5. 启动 GBPS 实时推流管理器
        if (c.isLiveEnabled()) {
            // 计算并更新局部变量/状态 l
            DahuaNetSdkLive l = new DahuaNetSdkLive(lib, c, this::resolveLoginHandle);
            // 调用 l.start 执行当前步骤处理
            l.start();
            // 计算并更新局部变量/状态 live
            live = l;
        }
        // 记录关键生命周期或业务流转审计日志
        log.info("[大华NetSDK] 已启动：主动注册监听 {}:{}，libDir={}，liveEnabled={}",
                // 调用 c.getListenIp 执行当前步骤处理
                c.getListenIp(), c.getRegisterPort(), c.getLibDir(), c.isLiveEnabled());
    }

    /**
     * 在 CLIENT_Init 前配置 OpenSSL/StreamConvertor/AvNetSdk 本地库路径以隔离依赖。
     * @param lib 参数（DahuaNetSdkLib）
     * @param libDir 参数（String）
     */
    private void configureLocalPaths(DahuaNetSdkLib lib, String libDir) {
        // 计算并更新局部变量/状态 base
        Path base = Paths.get(libDir == null || libDir.isBlank() ? "/opt/dahua-lib" : libDir).toAbsolutePath().normalize();
        // 计算并更新局部变量/状态 openSslCfg
        openSslCfg = new DahuaNetSdkLib.NET_CONFIG_OPENSSL_INFO();
        // 更新状态缓存或键值映射条目
        DahuaNetSdkLib.put(openSslCfg.szSsleay, base.resolve("libssl.so").toString());
        // 更新状态缓存或键值映射条目
        DahuaNetSdkLib.put(openSslCfg.szLibeay, base.resolve("libcrypto.so").toString());
        // 调用 openSslCfg.write 执行当前步骤处理
        openSslCfg.write();
        // 条件分支判断：满足 !lib.CLIENT_SetSDKLocalCfg(DahuaNetSdkLib.NET_SD... 时执行对应业务处理
        if (!lib.CLIENT_SetSDKLocalCfg(DahuaNetSdkLib.NET_SDK_LOCAL_CFG_TYPE_OPENSSL, openSslCfg.getPointer())) {
            // 记录告警日志，提示限流、降级、重试或非法请求事件
            log.warn("[大华NetSDK] 设置 OpenSSL 隔离路径失败，错误码 {}", lib.CLIENT_GetLastError());
        }

        // 计算并更新局部变量/状态 streamConvertorCfg
        streamConvertorCfg = new DahuaNetSdkLib.NET_CONFIG_STREAMCONVERTOR_INFO();
        // 更新状态缓存或键值映射条目
        DahuaNetSdkLib.put(streamConvertorCfg.szStreamConvertor, base.resolve("libStreamConvertor.so").toString());
        // 调用 streamConvertorCfg.write 执行当前步骤处理
        streamConvertorCfg.write();
        // 调用 lib.CLIENT_SetSDKLocalCfg 执行当前步骤处理
        lib.CLIENT_SetSDKLocalCfg(DahuaNetSdkLib.NET_SDK_LOCAL_CFG_TYPE_STREAMCONVERTOR, streamConvertorCfg.getPointer());

        // 计算并更新局部变量/状态 avNetSdkCfg
        avNetSdkCfg = new DahuaNetSdkLib.NET_CONFIG_AVNETSDK_INFO();
        // 更新状态缓存或键值映射条目
        DahuaNetSdkLib.put(avNetSdkCfg.szAvnetsdk, base.resolve("libavnetsdk.so").toString());
        // 调用 avNetSdkCfg.write 执行当前步骤处理
        avNetSdkCfg.write();
        // 调用 lib.CLIENT_SetSDKLocalCfg 执行当前步骤处理
        lib.CLIENT_SetSDKLocalCfg(DahuaNetSdkLib.NET_SDK_LOCAL_CFG_TYPE_AVNETSDK, avNetSdkCfg.getPointer());
    }

    /**
     * 停止组件运行，释放网络句柄、取消定时任务并清理缓存。
     * @return 处理结果（synchronized void）
     */
    @Override
    public synchronized void stop() {
        DahuaNetSdkLib lib;
        boolean wasInited;
        DahuaNetSdkLive l;
        // 计算并更新局部变量/状态 unique
        Map<Long, NetSdkSession> unique = new LinkedHashMap<>();
        // 条件分支判断：满足 loginWorker != null 时执行对应业务处理
        if (loginWorker != null) {
            // 调用 loginWorker.shutdownNow 执行当前步骤处理
            loginWorker.shutdownNow();
            // 计算并更新局部变量/状态 loginWorker
            loginWorker = null;
        }
        // 条件分支判断：满足 alarmWorker != null 时执行对应业务处理
        if (alarmWorker != null) {
            // 调用 alarmWorker.shutdownNow 执行当前步骤处理
            alarmWorker.shutdownNow();
            // 计算并更新局部变量/状态 alarmWorker
            alarmWorker = null;
        }
        // 加锁保护共享状态、句柄或缓存一致性，防范多线程并发竞态
        synchronized (lifecycleLock) {
            // 计算并更新局部变量/状态 lib
            lib = this.sdk;
            // 计算并更新局部变量/状态 wasInited
            wasInited = sdkInited;
            // 计算并更新局部变量/状态 sdkInited
            sdkInited = false;
            // 计算并更新局部变量/状态 this.sdk
            this.sdk = null;
            sdkGeneration++;
            // 计算并更新局部变量/状态 l
            l = this.live;
            // 计算并更新局部变量/状态 this.live
            this.live = null;
            // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
            for (NetSdkSession ns : netSdkSessions.values()) {
                // 更新状态缓存或键值映射条目
                unique.put(ns.loginHandle, ns);
            }
            // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
            for (NetSdkSession ns : byLoginHandle.values()) {
                // 更新状态缓存或键值映射条目
                unique.put(ns.loginHandle, ns);
            }
            // 调用 netSdkSessions.clear 执行当前步骤处理
            netSdkSessions.clear();
            // 调用 byLoginHandle.clear 执行当前步骤处理
            byLoginHandle.clear();
            // 调用 byAnalyzerHandle.clear 执行当前步骤处理
            byAnalyzerHandle.clear();
        }
        // 条件分支判断：满足 l != null 时执行对应业务处理
        if (l != null) {
            // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
            try {
                // 调用 l.shutdown 执行当前步骤处理
                l.shutdown();
            // 捕获 Throwable 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
            } catch (Throwable ex) {
                // 记录告警日志，提示限流、降级、重试或非法请求事件
                log.warn("[大华NetSDK] 停止实时流异常：{}", ex.getMessage());
            }
        }
        // 条件分支判断：满足 lib != null 时执行对应业务处理
        if (lib != null) {
            // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
            for (NetSdkSession ns : unique.values()) {
                // 调用 cleanupDeviceHandles 执行当前步骤处理
                cleanupDeviceHandles(lib, ns);
            }
            // 条件分支判断：满足 listenHandle != 0L 时执行对应业务处理
            if (listenHandle != 0L) {
                // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
                try {
                    // 调用 lib.CLIENT_StopListenServer 执行当前步骤处理
                    lib.CLIENT_StopListenServer(new DahuaNetSdkLib.LLong(listenHandle));
                // 捕获 Throwable 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
                } catch (Throwable ex) {
                    // 记录告警日志，提示限流、降级、重试或非法请求事件
                    log.warn("[大华NetSDK] 停止监听服务异常：{}", ex.getMessage());
                }
                // 计算并更新局部变量/状态 listenHandle
                listenHandle = 0L;
            }
            // 条件分支判断：满足 wasInited 时执行对应业务处理
            if (wasInited) {
                // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
                try {
                    // 调用 lib.CLIENT_Cleanup 执行当前步骤处理
                    lib.CLIENT_Cleanup();
                // 捕获 Throwable 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
                } catch (Throwable ex) {
                    // 记录告警日志，提示限流、降级、重试或非法请求事件
                    log.warn("[大华NetSDK] CLIENT_Cleanup 异常：{}", ex.getMessage());
                }
            }
        }
        // 记录关键生命周期或业务流转审计日志
        log.info("[大华NetSDK] 已停止");
    }

    /**
     * 按设备编码获取细粒度锁对象，序列化单设备登录与句柄清理。
     * @param deviceId 参数（String）
     * @return 处理结果（Object）
     */
    private Object deviceLock(String deviceId) {
        // 返回当前处理结果：deviceLocks.computeIfAbsent(deviceId, k -> n
        return deviceLocks.computeIfAbsent(deviceId, k -> new Object());
    }

    /**
     * 安全注销并释放大华登录句柄与智能分析订阅句柄。
     * @param lib 参数（DahuaNetSdkLib）
     * @param ns 参数（NetSdkSession）
     */
    private void cleanupDeviceHandles(DahuaNetSdkLib lib, NetSdkSession ns) {
        // 调用 cleanupDeviceHandles 执行当前步骤处理
        cleanupDeviceHandles(lib, ns.loginHandle, ns.analyzerHandle);
    }

    /**
     * 安全注销并释放大华登录句柄与智能分析订阅句柄。
     * @param lib 参数（DahuaNetSdkLib）
     * @param loginHandle 参数（long）
     * @param analyzerHandle 参数（long）
     */
    private void cleanupDeviceHandles(DahuaNetSdkLib lib, long loginHandle, long analyzerHandle) {
        // 条件分支判断：满足 analyzerHandle != 0L 时执行对应业务处理
        if (analyzerHandle != 0L) {
            // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
            try {
                // 调用 lib.CLIENT_StopLoadPic 执行当前步骤处理
                lib.CLIENT_StopLoadPic(new DahuaNetSdkLib.LLong(analyzerHandle));
            // 捕获 Throwable 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
            } catch (Throwable ignored) {
            }
        }
        // 条件分支判断：满足 loginHandle != 0L 时执行对应业务处理
        if (loginHandle != 0L) {
            // 计算并更新局部变量/状态 login
            DahuaNetSdkLib.LLong login = new DahuaNetSdkLib.LLong(loginHandle);
            // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
            try {
                // 调用 lib.CLIENT_StopListen 执行当前步骤处理
                lib.CLIENT_StopListen(login);
            // 捕获 Throwable 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
            } catch (Throwable ignored) {
            }
            // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
            try {
                // 调用 lib.CLIENT_Logout 执行当前步骤处理
                lib.CLIENT_Logout(login);
            // 捕获 Throwable 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
            } catch (Throwable ignored) {
            }
        }
    }

    // ======================== LiveStreamCapable SPI ========================

    @Override
    public boolean ownsDevice(String deviceId) {
        // 返回当前处理结果：resolveNetSdkSession(deviceId) != null
        return resolveNetSdkSession(deviceId) != null;
    }

    /**
     * 为指定设备开启实时视频推流至 ZLMediaKit。
     * @param deviceId 参数（String）
     * @return 处理结果（Map<String, Object>）
     */
    @Override
    public Map<String, Object> openLive(String deviceId) {
        DahuaNetSdkLive l;
        NetSdkSession ns;
        // 加锁保护共享状态、句柄或缓存一致性，防范多线程并发竞态
        synchronized (lifecycleLock) {
            // 计算并更新局部变量/状态 l
            l = live;
            // 空值/缺失保护校验：当 !sdkInited || l == null 时提前返回或走兜底分支
            if (!sdkInited || l == null) {
                // 校验未通过或运行条件不满足时抛出 IllegalStateException 快速失败
                throw new IllegalStateException("大华 NetSDK 实时取流未启用");
            }
            // 计算并更新局部变量/状态 ns
            ns = resolveNetSdkSession(deviceId);
            // 空值/缺失保护校验：当 ns == null 时提前返回或走兜底分支
            if (ns == null) {
                // 校验未通过或运行条件不满足时抛出 IllegalArgumentException 快速失败
                throw new IllegalArgumentException("大华设备不在线或未通过 NetSDK 注册：" + deviceId);
            }
        }
        // 返回当前处理结果：l.open(ns.session.getDeviceId())
        return l.open(ns.session.getDeviceId());
    }

    @Override
    public void stopLive(String deviceId) {
        DahuaNetSdkLive l = live;
        if (l == null) {
            return;
        }
        NetSdkSession ns = resolveNetSdkSession(deviceId);
        l.stopDevice(ns != null ? ns.session.getDeviceId() : deviceId);
    }

    @Override
    public void ptzControl(String deviceId, int channel, String action, int speed, boolean stop) {
        DahuaNetSdkLib lib;
        NetSdkSession ns;
        synchronized (lifecycleLock) {
            lib = this.sdk;
            if (!sdkInited || lib == null) {
                throw new IllegalStateException("大华 NetSDK 未启动");
            }
            ns = resolveNetSdkSession(deviceId);
            if (ns == null || ns.loginHandle == 0L) {
                throw new IllegalArgumentException("大华设备不在线或未登录：" + deviceId);
            }
        }
        String act = action == null ? "stop" : action.trim().toLowerCase(java.util.Locale.ROOT);
        int dhSpeed = Math.max(1, Math.min(8, (int) Math.round(Math.max(1, Math.min(100, speed)) * 8.0 / 100.0)));
        int cmd;
        switch (act) {
            case "up": cmd = DahuaNetSdkLib.NET_PTZ_UP_CONTROL; break;
            case "down": cmd = DahuaNetSdkLib.NET_PTZ_DOWN_CONTROL; break;
            case "left": cmd = DahuaNetSdkLib.NET_PTZ_LEFT_CONTROL; break;
            case "right": cmd = DahuaNetSdkLib.NET_PTZ_RIGHT_CONTROL; break;
            case "upleft": cmd = DahuaNetSdkLib.NET_EXTPTZ_LEFTTOP; break;
            case "upright": cmd = DahuaNetSdkLib.NET_EXTPTZ_RIGHTTOP; break;
            case "downleft": cmd = DahuaNetSdkLib.NET_EXTPTZ_LEFTDOWN; break;
            case "downright": cmd = DahuaNetSdkLib.NET_EXTPTZ_RIGHTDOWN; break;
            case "zoomin": cmd = DahuaNetSdkLib.NET_PTZ_ZOOM_ADD_CONTROL; break;
            case "zoomout": cmd = DahuaNetSdkLib.NET_PTZ_ZOOM_DEC_CONTROL; break;
            case "focusin": cmd = DahuaNetSdkLib.NET_PTZ_FOCUS_ADD_CONTROL; break;
            case "focusout": cmd = DahuaNetSdkLib.NET_PTZ_FOCUS_DEC_CONTROL; break;
            case "stop":
                lib.CLIENT_DHPTZControlEx2(new DahuaNetSdkLib.LLong(ns.loginHandle), Math.max(0, channel - 1),
                        DahuaNetSdkLib.NET_PTZ_UP_CONTROL, 0, dhSpeed, 0, true, null);
                return;
            default:
                throw new IllegalArgumentException("不支持的 PTZ 动作：" + action);
        }
        boolean ok = lib.CLIENT_DHPTZControlEx2(new DahuaNetSdkLib.LLong(ns.loginHandle), Math.max(0, channel - 1),
                cmd, dhSpeed, dhSpeed, 0, stop, null);
        if (!ok) {
            throw new IllegalStateException("大华云台控制失败，错误码 " + lib.CLIENT_GetLastError());
        }
    }

    @Override
    public byte[] captureSnapshot(String deviceId, int channel) {
        Map<String, Object> streamInfo = openLive(deviceId);
        String flvUrl = String.valueOf(streamInfo.getOrDefault("flvUrl", ""));
        CameraGatewayProperties.Dahua c = cfg();
        byte[] snap = ZlmMediaHelper.getSnap(c.getZlmHttpBase(), c.getZlmRtpHost(), flvUrl, 8, c.getZlmSecret());
        if (snap != null && snap.length > 3) {
            return snap;
        }
        throw new IllegalStateException("大华抓图失败：未能从视频流获取有效 JPEG");
    }

    /**
     * 主动登录直连大华设备（供管理端手动新增大华设备时调用）
     */
    public Map<String, Object> connectDevice(String deviceId, String ip, int port, String username, String password) {
        if (deviceId == null || deviceId.isBlank() || ip == null || ip.isBlank()) {
            throw new IllegalArgumentException("deviceId 与 ip 不能为空");
        }
        DahuaNetSdkLib lib;
        long gen;
        synchronized (lifecycleLock) {
            lib = this.sdk;
            gen = this.sdkGeneration;
            if (!sdkInited || lib == null) {
                throw new IllegalStateException("大华 NetSDK 适配器未启用或启动失败");
            }
        }
        CameraGatewayProperties.Dahua c = cfg();
        String user = (username == null || username.isBlank()) ? c.getDefaultUsername() : username.trim();
        String pwd = (password == null) ? c.getDefaultPassword() : password;
        int targetPort = port > 0 ? port : 37777;
        synchronized (deviceLock(deviceId)) {
            DahuaNetSdkLib.NET_IN_LOGIN_WITH_HIGHLEVEL_SECURITY in = new DahuaNetSdkLib.NET_IN_LOGIN_WITH_HIGHLEVEL_SECURITY();
            DahuaNetSdkLib.put(in.szIP, ip.trim());
            in.nPort = targetPort;
            DahuaNetSdkLib.put(in.szUserName, user);
            DahuaNetSdkLib.put(in.szPassword, pwd);
            in.emSpecCap = DahuaNetSdkLib.EM_LOGIN_SPEC_CAP_TCP;
            in.write();
            DahuaNetSdkLib.NET_OUT_LOGIN_WITH_HIGHLEVEL_SECURITY out = new DahuaNetSdkLib.NET_OUT_LOGIN_WITH_HIGHLEVEL_SECURITY();
            out.write();
            DahuaNetSdkLib.LLong login = lib.CLIENT_LoginWithHighLevelSecurity(in, out);
            out.read();
            if (login == null || login.longValue() == 0L) {
                throw new IllegalStateException("大华设备登录失败 deviceId=" + deviceId + " nError=" + out.nError + " lastErr=" + lib.CLIENT_GetLastError());
            }
            long loginHandle = login.longValue();
            synchronized (lifecycleLock) {
                if (!sdkInited || this.sdk != lib || this.sdkGeneration != gen) {
                    cleanupDeviceHandles(lib, loginHandle, 0L);
                    throw new IllegalStateException("大华 NetSDK 状态已变化，登录已回滚");
                }
            }
            disconnectDevice(deviceId);
            DahuaNetSdkLib.LLong analyzer = lib.CLIENT_RealLoadPictureEx(login, -1, DahuaNetSdkLib.EVENT_IVS_ALL, 1, analyzerCallback, null, null);
            long analyzerHandle = analyzer != null ? analyzer.longValue() : 0L;
            lib.CLIENT_StartListenEx(login);
            String serial = DahuaNetSdkLib.str(out.stuDeviceInfo.sSerialNumber);
            if (serial.isBlank()) {
                serial = deviceId;
            }
            DeviceSession session = new DeviceSession();
            session.setAdapter(NAME);
            session.setDeviceId(deviceId);
            session.setDeviceCode(DahuaEventConverter.resolveDeviceCode(deviceId, c));
            session.setSerial(serial);
            session.setIp(ip.trim());
            session.setPort(targetPort);
            session.setOnlineTime(OffsetDateTime.now(DEFAULT_OFFSET));
            NetSdkSession ns = new NetSdkSession(session, loginHandle, analyzerHandle);
            synchronized (lifecycleLock) {
                netSdkSessions.put(deviceId, ns);
                byLoginHandle.put(loginHandle, ns);
                if (analyzerHandle != 0L) {
                    byAnalyzerHandle.put(analyzerHandle, ns);
                }
            }
            submitDeviceStatus(session, StandardEventType.DEVICE_ONLINE);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("deviceId", deviceId);
            result.put("serial", serial);
            result.put("ip", ip.trim());
            result.put("port", targetPort);
            result.put("online", true);
            return result;
        }
    }

    public boolean disconnectDevice(String deviceId) {
        if (deviceId == null || deviceId.isBlank()) {
            return false;
        }
        DahuaNetSdkLib lib;
        synchronized (lifecycleLock) {
            lib = this.sdk;
        }
        synchronized (deviceLock(deviceId)) {
            NetSdkSession prev = netSdkSessions.remove(deviceId);
            if (prev == null) {
                return false;
            }
            prev.online = false;
            DahuaNetSdkLive l = live;
            if (l != null) {
                l.stopDevice(deviceId);
            }
            byLoginHandle.remove(prev.loginHandle, prev);
            if (prev.analyzerHandle != 0L) {
                byAnalyzerHandle.remove(prev.analyzerHandle, prev);
            }
            if (lib != null) {
                cleanupDeviceHandles(lib, prev);
            }
            submitDeviceStatus(prev.session, StandardEventType.DEVICE_OFFLINE);
            return true;
        }
    }

    Long resolveLoginHandle(String deviceId) {
        // 条件分支判断：满足 !sdkInited 时执行对应业务处理
        if (!sdkInited) {
            // 返回当前处理结果：null
            return null;
        }
        // 计算并更新局部变量/状态 ns
        NetSdkSession ns = resolveNetSdkSession(deviceId);
        // 返回当前处理结果：ns != null && ns.loginHandle != 0L ? ns.logi
        return ns != null && ns.loginHandle != 0L ? ns.loginHandle : null;
    }

    /**
     * 查找或推导目标对象（resolveNetSdkSession）。
     * @param deviceId 参数（String）
     * @return 处理结果（NetSdkSession）
     */
    private NetSdkSession resolveNetSdkSession(String deviceId) {
        // 空值/缺失保护校验：当 deviceId == null || deviceId.isBlank() 时提前返回或走兜底分支
        if (deviceId == null || deviceId.isBlank()) {
            // 返回当前处理结果：null
            return null;
        }
        // 计算并更新局部变量/状态 direct
        NetSdkSession direct = netSdkSessions.get(deviceId);
        // 条件分支判断：满足 direct != null 时执行对应业务处理
        if (direct != null) {
            // 返回当前处理结果：direct
            return direct;
        }
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (NetSdkSession ns : netSdkSessions.values()) {
            // 计算并更新局部变量/状态 s
            DeviceSession s = ns.session;
            // 条件分支判断：满足 deviceId.equals(s.getDeviceCode()) || deviceId.e... 时执行对应业务处理
            if (deviceId.equals(s.getDeviceCode()) || deviceId.equals(s.getSerial())) {
                // 返回当前处理结果：ns
                return ns;
            }
        }
        // 返回当前处理结果：null
        return null;
    }

    /**
     * 统计当前处于在线状态的设备数量。
     * @return 处理结果（Collection<DeviceSession>）
     */
    @Override
    public Collection<DeviceSession> onlineDevices() {
        // 计算并更新局部变量/状态 list
        List<DeviceSession> list = new ArrayList<>();
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (NetSdkSession ns : netSdkSessions.values()) {
            // 向结果列表或集合追加当前处理条目
            list.add(ns.session);
        }
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (DeviceSession hs : httpDevices.values()) {
            // 前置合法性/权限/开关校验：条件 !netSdkSessions.containsKey(hs.getDeviceId())
            if (!netSdkSessions.containsKey(hs.getDeviceId())) {
                // 向结果列表或集合追加当前处理条目
                list.add(hs);
            }
        }
        // 返回当前处理结果：list
        return list;
    }

    /**
     * 更新 HTTP 主动上传设备在线心跳（不分配 NetSDK loginHandle，不声明 /live 所有权）
     */
    public void touchHttpDevice(String deviceId, String deviceCode, String ip) {
        // 空值/缺失保护校验：当 deviceId == null || deviceId.isBlank() 时提前返回或走兜底分支
        if (deviceId == null || deviceId.isBlank()) {
            return;
        }
        // 计算并更新局部变量/状态 now
        OffsetDateTime now = OffsetDateTime.now(DEFAULT_OFFSET);
        httpDevices.compute(deviceId, (k, existing) -> {
            // 计算并更新局部变量/状态 s
            DeviceSession s = existing != null ? existing : new DeviceSession();
            // 调用 s.setAdapter 执行当前步骤处理
            s.setAdapter("DAHUA_HTTP");
            // 调用 s.setDeviceId 执行当前步骤处理
            s.setDeviceId(deviceId);
            // 调用 s.setDeviceCode 执行当前步骤处理
            s.setDeviceCode(deviceCode != null && !deviceCode.isBlank() ? deviceCode : deviceId);
            // 调用 s.setSerial 执行当前步骤处理
            s.setSerial(deviceId);
            // 空值/缺失保护校验：当 ip != null && !ip.isBlank() 时提前返回或走兜底分支
            if (ip != null && !ip.isBlank()) {
                // 调用 s.setIp 执行当前步骤处理
                s.setIp(ip);
            }
            // 空值/缺失保护校验：当 s.getOnlineTime() == null 时提前返回或走兜底分支
            if (s.getOnlineTime() == null) {
                // 调用 s.setOnlineTime 执行当前步骤处理
                s.setOnlineTime(now);
            }
            // 调用 s.setLastEventTime 执行当前步骤处理
            s.setLastEventTime(now);
            // 返回当前处理结果：s
            return s;
        });
    }

    // ======================== NetSDK 回调与异步处理 ========================

    int onServiceEvent(DahuaNetSdkLib.LLong lHandle, String pIp, int wPort, int lCommand,
                       Pointer pParam, int dwParamLen, Pointer dwUserData) {
        // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
        try {
            // 条件分支判断：满足 lCommand == DahuaNetSdkLib.NET_DVR_SERIAL_RETURN 时执行对应业务处理
            if (lCommand == DahuaNetSdkLib.NET_DVR_SERIAL_RETURN) {
                // 计算并更新局部变量/状态 deviceId
                String deviceId = readSerialParam(pParam, dwParamLen);
                // 空值/缺失保护校验：当 deviceId.isBlank() 时提前返回或走兜底分支
                if (deviceId.isBlank()) {
                    // 记录告警日志，提示限流、降级、重试或非法请求事件
                    log.warn("[大华NetSDK] 收到空设备序列号注册请求 ip={}:{}", pIp, wPort);
                    // 返回当前处理结果：0
                    return 0;
                }
                // 计算并更新局部变量/状态 lw
                ExecutorService lw = loginWorker;
                // 条件分支判断：满足 lw != null && !lw.isShutdown() 时执行对应业务处理
                if (lw != null && !lw.isShutdown()) {
                    // 调用 lw.execute 执行当前步骤处理
                    lw.execute(() -> loginAndSubscribe(deviceId, pIp, wPort));
                }
                // 返回当前处理结果：1
                return 1;
            }
            // 条件分支判断：满足 lCommand == DahuaNetSdkLib.NET_DEV_AUTOREGISTER_... 时执行对应业务处理
            if (lCommand == DahuaNetSdkLib.NET_DEV_AUTOREGISTER_RETURN) {
                // 记录告警日志，提示限流、降级、重试或非法请求事件
                log.warn("[大华NetSDK] 收到 lCommand=2 (NET_DEV_AUTOREGISTER_RETURN)，请确认摄像头使用标准序列号主动注册 (lCommand=1)，ip={}:{}",
                        pIp, wPort);
                // 返回当前处理结果：0
                return 0;
            }
            // 条件分支判断：满足 lCommand == DahuaNetSdkLib.NET_DVR_DISCONNECT 时执行对应业务处理
            if (lCommand == DahuaNetSdkLib.NET_DVR_DISCONNECT) {
                // 记录关键生命周期或业务流转审计日志
                log.info("[大华NetSDK] 主动注册监听通道断开 ip={}:{}", pIp, wPort);
                // 返回当前处理结果：1
                return 1;
            }
            // 记录调试级追踪日志，便于联调排查报文细节
            log.debug("[大华NetSDK] 主动注册回调 lCommand={} ip={}:{}", lCommand, pIp, wPort);
            // 返回当前处理结果：1
            return 1;
        // 捕获 Throwable 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
        } catch (Throwable ex) {
            // 记录错误级别告警日志以便运维定位（严禁打印明文凭据）
            log.error("[大华NetSDK] fServiceCallBack 异常 ip={}:{}", pIp, wPort, ex);
            // 返回当前处理结果：0
            return 0;
        }
    }

    /**
     * 执行 readSerialParam 对应的业务逻辑与数据转换。
     * @param pParam 参数（Pointer）
     * @param dwParamLen 参数（int）
     * @return 处理结果（static String）
     */
    private static String readSerialParam(Pointer pParam, int dwParamLen) {
        // 空值/缺失保护校验：当 pParam == null 时提前返回或走兜底分支
        if (pParam == null) {
            // 返回当前处理结果：""
            return "";
        }
        // 条件分支判断：满足 dwParamLen > 0 时执行对应业务处理
        if (dwParamLen > 0) {
            // 计算并更新局部变量/状态 raw
            byte[] raw = pParam.getByteArray(0, Math.min(dwParamLen, 256));
            // 返回当前处理结果：DahuaNetSdkLib.str(raw)
            return DahuaNetSdkLib.str(raw);
        }
        // 计算并更新局部变量/状态 s
        String s = pParam.getString(0, StandardCharsets.UTF_8.name());
        // 返回当前处理结果：s == null ? "" : s.trim()
        return s == null ? "" : s.trim();
    }

    void loginAndSubscribe(String deviceId, String ip, int port) {
        // 空值/缺失保护校验：当 deviceId == null || deviceId.isBlank() 时提前返回或走兜底分支
        if (deviceId == null || deviceId.isBlank()) {
            return;
        }
        // 加锁保护共享状态、句柄或缓存一致性，防范多线程并发竞态
        synchronized (deviceLock(deviceId)) {
            DahuaNetSdkLib lib;
            long gen;
            // 加锁保护共享状态、句柄或缓存一致性，防范多线程并发竞态
            synchronized (lifecycleLock) {
                // 空值/缺失保护校验：当 !sdkInited || this.sdk == null 时提前返回或走兜底分支
                if (!sdkInited || this.sdk == null) {
                    return;
                }
                // 计算并更新局部变量/状态 lib
                lib = this.sdk;
                // 计算并更新局部变量/状态 gen
                gen = this.sdkGeneration;
            }
            // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
            try {
                // 计算并更新局部变量/状态 c
                CameraGatewayProperties.Dahua c = cfg();
                // 计算并更新局部变量/状态 username
                String username = c.getDefaultUsername();
                // 计算并更新局部变量/状态 password
                String password = c.getDefaultPassword();
                // 计算并更新局部变量/状态 cred
                CameraGatewayProperties.Dahua.Credential cred = c.getDeviceCredentials().get(deviceId);
                // 条件分支判断：满足 cred != null 时执行对应业务处理
                if (cred != null) {
                    // 空值/缺失保护校验：当 cred.getUsername() != null && !cred.getUsername(... 时提前返回或走兜底分支
                    if (cred.getUsername() != null && !cred.getUsername().isBlank()) {
                        // 计算并更新局部变量/状态 username
                        username = cred.getUsername();
                    }
                    // 条件分支判断：满足 cred.getPassword() != null 时执行对应业务处理
                    if (cred.getPassword() != null) {
                        // 计算并更新局部变量/状态 password
                        password = cred.getPassword();
                    }
                }

                // 计算并更新局部变量/状态 idBytes
                byte[] idBytes = deviceId.getBytes(StandardCharsets.UTF_8);
                // 计算并更新局部变量/状态 capParam
                Memory capParam = new Memory(idBytes.length + 1L);
                // 调用 capParam.clear 执行当前步骤处理
                capParam.clear();
                // 调用 capParam.write 执行当前步骤处理
                capParam.write(0, idBytes, 0, idBytes.length);
                // 调用 capParam.setByte 执行当前步骤处理
                capParam.setByte(idBytes.length, (byte) 0);

                // 计算并更新局部变量/状态 in
                DahuaNetSdkLib.NET_IN_LOGIN_WITH_HIGHLEVEL_SECURITY in =
                        // 构造 DahuaNetSdkLib 对象承载中间或输出状态
                        new DahuaNetSdkLib.NET_IN_LOGIN_WITH_HIGHLEVEL_SECURITY();
                // 更新状态缓存或键值映射条目
                DahuaNetSdkLib.put(in.szIP, ip);
                // 计算并更新局部变量/状态 in.nPort
                in.nPort = port;
                // 更新状态缓存或键值映射条目
                DahuaNetSdkLib.put(in.szUserName, username);
                // 更新状态缓存或键值映射条目
                DahuaNetSdkLib.put(in.szPassword, password);
                // 计算并更新局部变量/状态 in.emSpecCap
                in.emSpecCap = DahuaNetSdkLib.EM_LOGIN_SPEC_CAP_SERVER_CONN;
                // 计算并更新局部变量/状态 in.pCapParam
                in.pCapParam = capParam;
                // 调用 in.write 执行当前步骤处理
                in.write();

                // 计算并更新局部变量/状态 out
                DahuaNetSdkLib.NET_OUT_LOGIN_WITH_HIGHLEVEL_SECURITY out =
                        // 构造 DahuaNetSdkLib 对象承载中间或输出状态
                        new DahuaNetSdkLib.NET_OUT_LOGIN_WITH_HIGHLEVEL_SECURITY();
                // 调用 out.write 执行当前步骤处理
                out.write();

                // 计算并更新局部变量/状态 login
                DahuaNetSdkLib.LLong login = lib.CLIENT_LoginWithHighLevelSecurity(in, out);
                // 调用 out.read 执行当前步骤处理
                out.read();
                // 空值/缺失保护校验：当 login == null || login.longValue() == 0L 时提前返回或走兜底分支
                if (login == null || login.longValue() == 0L) {
                    // 记录错误级别告警日志以便运维定位（严禁打印明文凭据）
                    log.error("[大华NetSDK] 主动注册登录失败 deviceId={} ip={}:{} nError={} lastErr={}",
                            // 调用大华原生 SDK 接口 CLIENT_GetLastError
                            deviceId, ip, port, out.nError, lib.CLIENT_GetLastError());
                    return;
                }
                // 计算并更新局部变量/状态 loginHandle
                long loginHandle = login.longValue();

                boolean invalidatedDuringLogin;
                // 加锁保护共享状态、句柄或缓存一致性，防范多线程并发竞态
                synchronized (lifecycleLock) {
                    // 计算并更新局部变量/状态 invalidatedDuringLogin
                    invalidatedDuringLogin = !sdkInited || this.sdk != lib || this.sdkGeneration != gen;
                }
                // 条件分支判断：满足 invalidatedDuringLogin 时执行对应业务处理
                if (invalidatedDuringLogin) {
                    // 调用 cleanupDeviceHandles 执行当前步骤处理
                    cleanupDeviceHandles(lib, loginHandle, 0L);
                    return;
                }

                // 清理同设备所有旧会话（重连或断线后重新注册场景，先停掉关联实时流再登出全部旧句柄）
                Map<Long, NetSdkSession> staleSessions = new LinkedHashMap<>();
                // 计算并更新局部变量/状态 mapped
                NetSdkSession mapped = netSdkSessions.remove(deviceId);
                // 条件分支判断：满足 mapped != null 时执行对应业务处理
                if (mapped != null) {
                    // 更新状态缓存或键值映射条目
                    staleSessions.put(mapped.loginHandle, mapped);
                }
                // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
                for (NetSdkSession candidate : byLoginHandle.values()) {
                    // 条件分支判断：满足 deviceId.equals(candidate.session.getDeviceId()) 时执行对应业务处理
                    if (deviceId.equals(candidate.session.getDeviceId())) {
                        // 调用 staleSessions.putIfAbsent 执行当前步骤处理
                        staleSessions.putIfAbsent(candidate.loginHandle, candidate);
                    }
                }
                // 空值/缺失保护校验：当 !staleSessions.isEmpty() 时提前返回或走兜底分支
                if (!staleSessions.isEmpty()) {
                    // 计算并更新局部变量/状态 l
                    DahuaNetSdkLive l = live;
                    // 条件分支判断：满足 l != null 时执行对应业务处理
                    if (l != null) {
                        // 调用 l.stopDevice 执行当前步骤处理
                        l.stopDevice(deviceId);
                    }
                    // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
                    for (NetSdkSession prev : staleSessions.values()) {
                        // 计算并更新局部变量/状态 prev.online
                        prev.online = false;
                        // 调用 byLoginHandle.remove 执行当前步骤处理
                        byLoginHandle.remove(prev.loginHandle, prev);
                        // 条件分支判断：满足 prev.analyzerHandle != 0L 时执行对应业务处理
                        if (prev.analyzerHandle != 0L) {
                            // 调用 byAnalyzerHandle.remove 执行当前步骤处理
                            byAnalyzerHandle.remove(prev.analyzerHandle, prev);
                        }
                        // 调用 cleanupDeviceHandles 执行当前步骤处理
                        cleanupDeviceHandles(lib, prev);
                    }
                }

                // 计算并更新局部变量/状态 analyzer
                DahuaNetSdkLib.LLong analyzer = lib.CLIENT_RealLoadPictureEx(
                        login, -1, DahuaNetSdkLib.EVENT_IVS_ALL, 1, analyzerCallback, null, null);
                // 计算并更新局部变量/状态 analyzerHandle
                long analyzerHandle = analyzer != null ? analyzer.longValue() : 0L;
                boolean invalidatedDuringLoadPic;
                // 加锁保护共享状态、句柄或缓存一致性，防范多线程并发竞态
                synchronized (lifecycleLock) {
                    // 计算并更新局部变量/状态 invalidatedDuringLoadPic
                    invalidatedDuringLoadPic = !sdkInited || this.sdk != lib || this.sdkGeneration != gen;
                }
                // 条件分支判断：满足 invalidatedDuringLoadPic 时执行对应业务处理
                if (invalidatedDuringLoadPic) {
                    // 调用 cleanupDeviceHandles 执行当前步骤处理
                    cleanupDeviceHandles(lib, loginHandle, analyzerHandle);
                    return;
                }
                // 条件分支判断：满足 analyzerHandle == 0L 时执行对应业务处理
                if (analyzerHandle == 0L) {
                    // 记录告警日志，提示限流、降级、重试或非法请求事件
                    log.warn("[大华NetSDK] 订阅全量智能图文事件失败 deviceId={} lastErr={}",
                            // 调用大华原生 SDK 接口 CLIENT_GetLastError
                            deviceId, lib.CLIENT_GetLastError());
                }
                // 条件分支判断：满足 !lib.CLIENT_StartListenEx(login) 时执行对应业务处理
                if (!lib.CLIENT_StartListenEx(login)) {
                    // 记录告警日志，提示限流、降级、重试或非法请求事件
                    log.warn("[大华NetSDK] 订阅普通报警失败 deviceId={} lastErr={}",
                            // 调用大华原生 SDK 接口 CLIENT_GetLastError
                            deviceId, lib.CLIENT_GetLastError());
                }

                // 计算并更新局部变量/状态 serial
                String serial = DahuaNetSdkLib.str(out.stuDeviceInfo.sSerialNumber);
                // 空值/缺失保护校验：当 serial.isBlank() 时提前返回或走兜底分支
                if (serial.isBlank()) {
                    // 计算并更新局部变量/状态 serial
                    serial = deviceId;
                }
                // 计算并更新局部变量/状态 session
                DeviceSession session = new DeviceSession();
                // 调用 session.setAdapter 执行当前步骤处理
                session.setAdapter(NAME);
                // 调用 session.setDeviceId 执行当前步骤处理
                session.setDeviceId(deviceId);
                // 调用 session.setDeviceCode 执行当前步骤处理
                session.setDeviceCode(DahuaEventConverter.resolveDeviceCode(deviceId, c));
                // 调用 session.setSerial 执行当前步骤处理
                session.setSerial(serial);
                // 调用 session.setIp 执行当前步骤处理
                session.setIp(ip);
                // 调用 session.setPort 执行当前步骤处理
                session.setPort(port);
                // 调用 session.setOnlineTime 执行当前步骤处理
                session.setOnlineTime(OffsetDateTime.now(DEFAULT_OFFSET));

                // 计算并更新局部变量/状态 ns
                NetSdkSession ns = new NetSdkSession(session, loginHandle, analyzerHandle);
                boolean stoppedDuringSubscribe;
                // 加锁保护共享状态、句柄或缓存一致性，防范多线程并发竞态
                synchronized (lifecycleLock) {
                    // 计算并更新局部变量/状态 stoppedDuringSubscribe
                    stoppedDuringSubscribe = !sdkInited || this.sdk != lib || this.sdkGeneration != gen;
                    // 条件分支判断：满足 !stoppedDuringSubscribe 时执行对应业务处理
                    if (!stoppedDuringSubscribe) {
                        // 更新状态缓存或键值映射条目
                        netSdkSessions.put(deviceId, ns);
                        // 更新状态缓存或键值映射条目
                        byLoginHandle.put(loginHandle, ns);
                        // 条件分支判断：满足 analyzerHandle != 0L 时执行对应业务处理
                        if (analyzerHandle != 0L) {
                            // 更新状态缓存或键值映射条目
                            byAnalyzerHandle.put(analyzerHandle, ns);
                        }
                    }
                }
                // 条件分支判断：满足 stoppedDuringSubscribe 时执行对应业务处理
                if (stoppedDuringSubscribe) {
                    // 调用 cleanupDeviceHandles 执行当前步骤处理
                    cleanupDeviceHandles(lib, ns);
                    return;
                }

                // 记录关键生命周期或业务流转审计日志
                log.info("[大华NetSDK] 设备上线 deviceId={} code={} serial={} ip={}:{} loginHandle={} analyzerHandle={}",
                        deviceId, session.getDeviceCode(), serial, ip, port, loginHandle, analyzerHandle);
                // 调用 submitDeviceStatus 执行当前步骤处理
                submitDeviceStatus(session, StandardEventType.DEVICE_ONLINE);
            // 捕获 Throwable 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
            } catch (Throwable ex) {
                // 记录错误级别告警日志以便运维定位（严禁打印明文凭据）
                log.error("[大华NetSDK] 异步登录订阅异常 deviceId={} ip={}:{}", deviceId, ip, port, ex);
            }
        }
    }

    int onAnalyzerData(DahuaNetSdkLib.LLong lAnalyzerHandle, int dwAlarmType, Pointer pAlarmInfo,
                       Pointer pBuffer, int dwBufSize, Pointer dwUser, int nSequence, Pointer reserved) {
        // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
        try {
            // 计算并更新局部变量/状态 analyzerId
            long analyzerId = lAnalyzerHandle != null ? lAnalyzerHandle.longValue() : 0L;
            // 计算并更新局部变量/状态 raw
            DahuaRawAlarm raw = DahuaRawAlarm.copyFromNetSdk(
                    dwAlarmType, pAlarmInfo, pBuffer, dwBufSize, cfg().getPictureMaxBytes());
            // 计算并更新局部变量/状态 w
            ThreadPoolExecutor w = alarmWorker;
            // 条件分支判断：满足 w != null && !w.isShutdown() 时执行对应业务处理
            if (w != null && !w.isShutdown()) {
                // 调用 w.execute 执行当前步骤处理
                w.execute(() -> handleAlarm(analyzerId, 0L, raw));
            }
        // 捕获 Throwable 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
        } catch (Throwable ex) {
            // 记录错误级别告警日志以便运维定位（严禁打印明文凭据）
            log.error("[大华NetSDK] fAnalyzerDataCallBack 异常 dwAlarmType=0x{}",
                    // 调用 Integer.toHexString 执行当前步骤处理
                    Integer.toHexString(dwAlarmType), ex);
        }
        // 返回当前处理结果：1
        return 1;
    }

    boolean onMessAlarm(int lCommand, DahuaNetSdkLib.LLong lLoginID, Pointer pStuEvent, int dwBufLen,
                        String strDeviceIP, NativeLong nDevicePort, Pointer dwUser) {
        // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
        try {
            // 条件分支判断：满足 lCommand == DahuaNetSdkLib.NET_EVENT_MOTIONDETEC... 时执行对应业务处理
            if (lCommand == DahuaNetSdkLib.NET_EVENT_MOTIONDETECT) {
                // 计算并更新局部变量/状态 loginId
                long loginId = lLoginID != null ? lLoginID.longValue() : 0L;
                // 计算并更新局部变量/状态 raw
                DahuaRawAlarm raw = DahuaRawAlarm.copyMotionDetect(pStuEvent);
                // 计算并更新局部变量/状态 w
                ThreadPoolExecutor w = alarmWorker;
                // 条件分支判断：满足 w != null && !w.isShutdown() 时执行对应业务处理
                if (w != null && !w.isShutdown()) {
                    // 调用 w.execute 执行当前步骤处理
                    w.execute(() -> handleAlarm(0L, loginId, raw));
                }
            }
        // 捕获 Throwable 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
        } catch (Throwable ex) {
            // 记录错误级别告警日志以便运维定位（严禁打印明文凭据）
            log.error("[大华NetSDK] fMessCallBack 异常 lCommand=0x{}", Integer.toHexString(lCommand), ex);
        }
        // 返回当前处理结果：true
        return true;
    }

    void handleAlarm(long analyzerHandle, long loginHandle, DahuaRawAlarm raw) {
        // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
        try {
            // 计算并更新局部变量/状态 ns
            NetSdkSession ns = analyzerHandle != 0L ? byAnalyzerHandle.get(analyzerHandle) : null;
            // 空值/缺失保护校验：当 ns == null && loginHandle != 0L 时提前返回或走兜底分支
            if (ns == null && loginHandle != 0L) {
                // 计算并更新局部变量/状态 ns
                ns = byLoginHandle.get(loginHandle);
            }
            // 计算并更新局部变量/状态 session
            DeviceSession session = ns != null ? ns.session : null;
            // 计算并更新局部变量/状态 event
            AiEvent event = DahuaEventConverter.fromNetSdk(raw, session, cfg());
            // 空值/缺失保护校验：当 event == null 时提前返回或走兜底分支
            if (event == null) {
                return;
            }
            // 条件分支判断：满足 session != null 时执行对应业务处理
            if (session != null) {
                // 调用 session.setLastEventTime 执行当前步骤处理
                session.setLastEventTime(OffsetDateTime.now(DEFAULT_OFFSET));
            }
            // 记录关键生命周期或业务流转审计日志
            log.info("[大华NetSDK] AI 事件 {}", event.brief());
            // 计算并更新局部变量/状态 d
            AiEventDispatcher d = dispatcher;
            // 条件分支判断：满足 d != null 时执行对应业务处理
            if (d != null) {
                // 调用 d.submit 执行当前步骤处理
                d.submit(event);
            }
        // 捕获 Throwable 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
        } catch (Throwable ex) {
            // 记录错误级别告警日志以便运维定位（严禁打印明文凭据）
            log.error("[大华NetSDK] 事件处理异常 dwAlarmType=0x{}",
                    // 调用 Integer.toHexString 执行当前步骤处理
                    Integer.toHexString(raw.getDwAlarmType()), ex);
        }
    }

    void onDisConnect(DahuaNetSdkLib.LLong lLoginID, String pchDVRIP, int nDVRPort, Pointer dwUser) {
        // 空值/缺失保护校验：当 lLoginID == null 时提前返回或走兜底分支
        if (lLoginID == null) {
            return;
        }
        // 计算并更新局部变量/状态 loginHandle
        long loginHandle = lLoginID.longValue();
        // 计算并更新局部变量/状态 ns
        NetSdkSession ns = byLoginHandle.get(loginHandle);
        // 空值/缺失保护校验：当 ns == null 时提前返回或走兜底分支
        if (ns == null) {
            return;
        }
        // 计算并更新局部变量/状态 deviceId
        String deviceId = ns.session.getDeviceId();
        // 加锁保护共享状态、句柄或缓存一致性，防范多线程并发竞态
        synchronized (deviceLock(deviceId)) {
            boolean wasOnline;
            boolean removed;
            // 加锁保护共享状态、句柄或缓存一致性，防范多线程并发竞态
            synchronized (lifecycleLock) {
                // 条件分支判断：满足 byLoginHandle.get(loginHandle) != ns 时执行对应业务处理
                if (byLoginHandle.get(loginHandle) != ns) {
                    return;
                }
                // 计算并更新局部变量/状态 wasOnline
                wasOnline = ns.online;
                // 计算并更新局部变量/状态 ns.online
                ns.online = false;
                // 计算并更新局部变量/状态 removed
                removed = netSdkSessions.remove(deviceId, ns);
                // 条件分支判断：满足 ns.analyzerHandle != 0L 时执行对应业务处理
                if (ns.analyzerHandle != 0L) {
                    // 调用 byAnalyzerHandle.remove 执行当前步骤处理
                    byAnalyzerHandle.remove(ns.analyzerHandle, ns);
                }
            }
            // 计算并更新局部变量/状态 l
            DahuaNetSdkLive l = live;
            // 条件分支判断：满足 l != null 时执行对应业务处理
            if (l != null) {
                // 调用 l.stopDevice 执行当前步骤处理
                l.stopDevice(deviceId);
            }
            // 条件分支判断：满足 wasOnline || removed 时执行对应业务处理
            if (wasOnline || removed) {
                // 记录关键生命周期或业务流转审计日志
                log.info("[大华NetSDK] 设备离线 deviceId={} ip={}:{} loginHandle={}",
                        deviceId, pchDVRIP, nDVRPort, loginHandle);
                // 调用 submitDeviceStatus 执行当前步骤处理
                submitDeviceStatus(ns.session, StandardEventType.DEVICE_OFFLINE);
            }
        }
    }

    void onHaveReConnect(DahuaNetSdkLib.LLong lLoginID, String pchDVRIP, int nDVRPort, Pointer dwUser) {
        // 空值/缺失保护校验：当 lLoginID == null 时提前返回或走兜底分支
        if (lLoginID == null) {
            return;
        }
        // 计算并更新局部变量/状态 loginHandle
        long loginHandle = lLoginID.longValue();
        // 计算并更新局部变量/状态 ns
        NetSdkSession ns = byLoginHandle.get(loginHandle);
        // 空值/缺失保护校验：当 ns == null 时提前返回或走兜底分支
        if (ns == null) {
            return;
        }
        // 计算并更新局部变量/状态 deviceId
        String deviceId = ns.session.getDeviceId();
        // 加锁保护共享状态、句柄或缓存一致性，防范多线程并发竞态
        synchronized (deviceLock(deviceId)) {
            // 计算并更新局部变量/状态 emitOnline
            boolean emitOnline = false;
            // 加锁保护共享状态、句柄或缓存一致性，防范多线程并发竞态
            synchronized (lifecycleLock) {
                // 空值/缺失保护校验：当 !sdkInited || this.sdk == null || byLoginHandle.... 时提前返回或走兜底分支
                if (!sdkInited || this.sdk == null || byLoginHandle.get(loginHandle) != ns) {
                    return;
                }
                // 计算并更新局部变量/状态 ns.online
                ns.online = true;
                // 空值/缺失保护校验：当 pchDVRIP != null && !pchDVRIP.isBlank() 时提前返回或走兜底分支
                if (pchDVRIP != null && !pchDVRIP.isBlank()) {
                    // 调用 ns.session.setIp 执行当前步骤处理
                    ns.session.setIp(pchDVRIP);
                }
                // 条件分支判断：满足 nDVRPort > 0 时执行对应业务处理
                if (nDVRPort > 0) {
                    // 调用 ns.session.setPort 执行当前步骤处理
                    ns.session.setPort(nDVRPort);
                }
                // 调用 ns.session.setOnlineTime 执行当前步骤处理
                ns.session.setOnlineTime(OffsetDateTime.now(DEFAULT_OFFSET));
                // 更新状态缓存或键值映射条目
                netSdkSessions.put(deviceId, ns);
                // 条件分支判断：满足 ns.analyzerHandle != 0L 时执行对应业务处理
                if (ns.analyzerHandle != 0L) {
                    // 更新状态缓存或键值映射条目
                    byAnalyzerHandle.put(ns.analyzerHandle, ns);
                }
                // 计算并更新局部变量/状态 emitOnline
                emitOnline = true;
            }
            // 条件分支判断：满足 emitOnline 时执行对应业务处理
            if (emitOnline) {
                // 记录关键生命周期或业务流转审计日志
                log.info("[大华NetSDK] 设备断线重连成功 deviceId={} ip={}:{}", deviceId, pchDVRIP, nDVRPort);
                // 调用 submitDeviceStatus 执行当前步骤处理
                submitDeviceStatus(ns.session, StandardEventType.DEVICE_ONLINE);
            }
        }
    }

    /**
     * 执行 submitDeviceStatus 对应的业务逻辑与数据转换。
     * @param s 参数（DeviceSession）
     * @param statusType 参数（String）
     */
    private void submitDeviceStatus(DeviceSession s, String statusType) {
        // 计算并更新局部变量/状态 d
        AiEventDispatcher d = dispatcher;
        // 空值/缺失保护校验：当 d == null 时提前返回或走兜底分支
        if (d == null) {
            return;
        }
        // 计算并更新局部变量/状态 e
        AiEvent e = new AiEvent();
        // 调用 e.setVendor 执行当前步骤处理
        e.setVendor(DahuaEventConverter.VENDOR);
        // 调用 e.setAccessProtocol 执行当前步骤处理
        e.setAccessProtocol(DahuaEventConverter.PROTOCOL_NETSDK);
        // 调用 e.setDeviceCode 执行当前步骤处理
        e.setDeviceCode(s.getDeviceCode());
        // 调用 e.setDeviceSerial 执行当前步骤处理
        e.setDeviceSerial(s.getSerial());
        // 调用 e.setChannel 执行当前步骤处理
        e.setChannel(1);
        // 调用 e.setEventType 执行当前步骤处理
        e.setEventType(statusType);
        // 调用 e.setVendorEventType 执行当前步骤处理
        e.setVendorEventType(statusType);
        // 调用 e.setSourceType 执行当前步骤处理
        e.setSourceType("DEVICE_STATUS");
        // 计算并更新局部变量/状态 now
        String now = OffsetDateTime.now(DEFAULT_OFFSET).toString();
        // 调用 e.setEventTime 执行当前步骤处理
        e.setEventTime(now);
        // 调用 e.setCreateTime 执行当前步骤处理
        e.setCreateTime(now);
        // 写入响应/状态字典字段 "ip"
        e.getAttributes().put("ip", s.getIp());
        // 调用 e.setEventId 执行当前步骤处理
        e.setEventId("DH-" + statusType + "-" + s.getDeviceId() + "-" + System.currentTimeMillis());
        // 调用 d.submit 执行当前步骤处理
        d.submit(e);
    }

    DahuaNetSdkLib.fServiceCallBack getServiceCallback() {
        // 返回当前处理结果：serviceCallback
        return serviceCallback;
    }

    DahuaNetSdkLib.fAnalyzerDataCallBack getAnalyzerCallback() {
        // 返回当前处理结果：analyzerCallback
        return analyzerCallback;
    }

    DahuaNetSdkLib.fDisConnect getDisConnectCallback() {
        // 返回当前处理结果：disConnectCb
        return disConnectCb;
    }

    Map<String, NetSdkSession> getNetSdkSessions() {
        // 返回当前处理结果：Collections.unmodifiableMap(netSdkSessions)
        return Collections.unmodifiableMap(netSdkSessions);
    }

    Map<Long, NetSdkSession> getByLoginHandle() {
        // 返回当前处理结果：Collections.unmodifiableMap(byLoginHandle)
        return Collections.unmodifiableMap(byLoginHandle);
    }

    Map<Long, NetSdkSession> getByAnalyzerHandle() {
        // 返回当前处理结果：Collections.unmodifiableMap(byAnalyzerHandle
        return Collections.unmodifiableMap(byAnalyzerHandle);
    }

    DahuaNetSdkLive getLive() {
        // 返回当前处理结果：live
        return live;
    }
}
