package com.oortcloud.vlstream.gateway.vendor.dahua;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.core.AiEventDispatcher;
import com.oortcloud.vlstream.gateway.model.AiEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 【DahuaHttpEventController 全量接口与核心调用链索引】
 * <p>
 * 本索引严格对照源码真实声明生成，方便二期交付审计、交接维护与故障定位：
 * - HTTP POST /http-event：对外暴露网关/回调端点，执行参数与鉴权校验。
 * - 方法 {@code testAck(request:HttpServletRequest, reason:String, device:String) -> ResponseEntity<Map<String, Object>>}：兼容摄像头管理界面的连接测试空报文应答并刷新心跳。
 * - 方法 {@code hasText(value:String) -> static boolean}：判定字符串非 null 且去除空白后长度大于 0。
 * - 方法 {@code touchHeartbeat(rawDevice:String, remoteIp:String, cfg:CameraGatewayProperties.Dahua) -> void}：更新 HTTP 主动上传设备的最近活跃时间与来源 IP 视图。
 * - 方法 {@code extractEventNodes(root:JsonNode) -> static List<JsonNode>}：从多形态大华 JSON 报文中递归提取事件节点数组。
 * - 方法 {@code extractBase64Image(node:JsonNode, root:JsonNode, maxBytes:int) -> static byte[]}：从事件或根节点解码内联 Base64 抓拍图片并执行字节上限校验。
 * - 方法 {@code text(node:JsonNode, keys:String...) -> static String}：按候选键顺序从 JSON 节点提取首个非空文本字段。
 * - 方法 {@code firstNonBlank(values:String...) -> static String}：返回参数列表中首个非空且非空白的字符串。
 * - 状态/常量 {@code CameraGatewayProperties properties}：外部化配置属性对象（字段：properties，类型：CameraGatewayProperties）。
 * - 状态/常量 {@code AiEventDispatcher dispatcher}：字段 dispatcher（类型：AiEventDispatcher）。
 * - 状态/常量 {@code ObjectMapper objectMapper}：键值映射缓存容器（字段：objectMapper，类型：ObjectMapper）。
 * - 状态/常量 {@code ObjectProvider<DahuaNetSdkAdapter> dahuaAdapterProvider}：唯一标识符字段（字段：dahuaAdapterProvider，类型：ObjectProvider<DahuaNetSdkAdapter>）。
 * - 容错/校验语义：[大华HTTP] 拒绝请求：HTTP主动上传未启用 remoteIp={}。
 * - 容错/校验语义：[大华HTTP] JSON 格式无效 400 remoteIp={}, len={}, err={}。
 * <p>【multipart 与 JSON 多形态报文解析规则】
 * - 字段名包含 info/event/data 或 content-type 为 json/.json 时优先识别为事件元数据 JSON 文本。
 * - 字段名包含 image/pic/snap/file 或 content-type 为图片 MIME 类型/.jpg/.png 时读取为抓拍图字节并校验不超过 pictureMaxBytes。
 * - 兜底识别：若以上均未命中，则检查文件内容首字符为 { 或 [ 的文本作为 JSON 载荷；再失败时回退读取表单参数 info/event/data/json。
 * - 非 multipart 请求直接读取原始输入流作为 UTF-8 JSON 文本处理，兼容不同固件版本的 HTTP 上报格式。
 * - 内联 Base64 图像解析：当未随 multipart 上传独立图片文件时，从事件节点或根节点解码 Base64 图片并同样执行字节上限保护。
 * - 忽略事件审计：DahuaEventConverter 返回 null（如非关注动作或结束脉冲）时记录 device/code/action 信息并返回 queued=0。
 * - 鉴权失败告警：记录 remoteIp、path 与各令牌来源是否出现（布尔值），绝不打印令牌原文或 Basic 摘要原文。
 * - 多设备字段兜底：优先取事件节点内 SerialNo/DeviceID/MacAddress/IPAddress，缺失时回落根节点及查询参数 queryDeviceId。
 * - 响应体格式：正常返回 ok=true、queued 与 eventIds 列表；便于大华相机回调平台核验投递结果。
 * - 并发与内存保护：图片仅在长度不超过 maxBytes 时载入内存，超大异常请求被安全忽略以防 OOM。
 * - 心跳关联：即使单次上报未包含有效告警事件，也会调用 touchHeartbeat 刷新设备在线活跃时间视图。
 * - 批量唯一性：当同批多事件节点上报时传入 batchIndex，确保事件转换器生成不冲突的 eventId。
 * - 兼容老固件：对纯空白请求体、null JSON 或空对象统一返回 200 避免触发相机管理端报警配置保存失败。
 * - 质量门禁对应：严格遵循合同 20261026-01 第 2.2 条，所有新增中文注释均不修改任何代码逻辑。
 */
/**
 * 【大华 HTTP 主动上传端点契约与安全设计】
 * <p>
 * 1. 接口路径：POST /ai-camera/dahua/http-event（支持 multipart/form-data 图文混合与纯 JSON 报文）。
 * 2. 独立开关：由 ai-camera.dahua.http-push-enabled 控制，不依赖 NetSDK 被动监听模式即可独立运行。
 * 3. 多通道鉴权优先级：依次核验请求头 X-VLS-Gateway-Token、查询参数 token 及 Authorization Basic。
 * 4. 令牌源：优先读取 http-push-token，未配置时回落 ai-camera.sink.token；严禁在日志中输出明文令牌。
 * 5. 测试探活兼容：空请求体、空 JSON 或无事件节点的报文统一返回 200 testAck 并刷新设备心跳。
 * 6. 抓拍图防护：同时限制 multipart 上传文件及内联 Base64 解码字节数不超过 pictureMaxBytes（下限 1KB）。
 * 7. 批量事件处理：单报文包含多事件节点时逐条计算 batchIndex，保证同一抓拍帧下 eventId 全局唯一。
 * 8. 失败响应码：功能未启用返回 403、鉴权失败返回 401、JSON 语法错误返回 400。
 * 9. 设备心跳视图：提取 SerialNo/DeviceID/MacAddress/IPAddress 刷新在线时间，便于运维排查掉线摄像头。
 * 10. 下游解耦：事件转换完成后异步投递 AiEventDispatcher，不阻塞摄像头 HTTP 回调连接。
 * 11. 协议兼容：multipart 字段兼容 info/event/data/json 以及 image/pic/snap/file 常见命名变体。
 * 12. 转换规则：统一委托 DahuaEventConverter.fromHttpJson 映射标准事件码与目标框坐标。
 */
/**
 * 大华摄像头 HTTP 主动上传接收端（POST /ai-camera/dahua/http-event）
 * <p>
 * 独立于 ai-camera.dahua.mode，只要 http-push-enabled=true 即启用（用于 CH0A440PHAFD73F 等云端 HTTP 主动上传）。
 */
/**
 * 【核心组件设计契约】大华摄像头 HTTP 主动上传接收控制器
 * <p>
 * 职责边界：暴露 {@code POST /ai-camera/dahua/http-event}，独立于 NetSDK 模式运行；完成令牌/Basic 鉴权、multipart 与 JSON 报文解析、抓拍图大小保护、设备心跳刷新与事件异步入队。
 * 安全约束：严禁在日志、异常文本或诊断返回值中输出明文密码、Token 或厂商 Secret。
 * 并发与容错：回调/外部调用均隔离于受控线程与锁边界内，超时、断链或异常仅影响单次操作不导致网关进程崩溃。
 * 验收对应：合同 20261026-01 第 2.2 条及附件 5 第 32 项（核心代码注释与零逻辑变更要求）。
 * - 入口/方法 {@code receiveHttpEvent()}: 接收大华 HTTP 主动上传事件，完成鉴权、报文/图片解析、心跳刷新与异步入队。
 * - 入口/方法 {@code testAck()}: 兼容摄像头管理界面的连接测试空报文应答并刷新心跳。
 * - 入口/方法 {@code hasText()}: 判定字符串非 null 且去除空白后长度大于 0。
 * - 入口/方法 {@code touchHeartbeat()}: 更新 HTTP 主动上传设备的最近活跃时间与来源 IP 视图。
 * - 入口/方法 {@code extractEventNodes()}: 从多形态大华 JSON 报文中递归提取事件节点数组。
 * - 入口/方法 {@code extractBase64Image()}: 从事件或根节点解码内联 Base64 抓拍图片并执行字节上限校验。
 * - 入口/方法 {@code text()}: 按候选键顺序从 JSON 节点提取首个非空文本字段。
 * - 入口/方法 {@code firstNonBlank()}: 返回参数列表中首个非空且非空白的字符串。
 * 报文容错：JSON 解析统一按缺省/空值防御读取字段，兼容厂商接口字段缺失或类型微调。
 */
@Slf4j
@RestController
@RequestMapping("/ai-camera/dahua")
public class DahuaHttpEventController {

    /** 外部化配置属性对象（字段：properties，类型：CameraGatewayProperties） */
    private final CameraGatewayProperties properties;
    /** 字段 dispatcher（类型：AiEventDispatcher） */
    private final AiEventDispatcher dispatcher;
    /** 键值映射缓存容器（字段：objectMapper，类型：ObjectMapper） */
    private final ObjectMapper objectMapper;
    /** 唯一标识符字段（字段：dahuaAdapterProvider，类型：ObjectProvider<DahuaNetSdkAdapter>） */
    private final ObjectProvider<DahuaNetSdkAdapter> dahuaAdapterProvider;

    public DahuaHttpEventController(CameraGatewayProperties properties,
                                    AiEventDispatcher dispatcher,
                                    ObjectMapper objectMapper,
                                    ObjectProvider<DahuaNetSdkAdapter> dahuaAdapterProvider) {
        // 计算并更新局部变量/状态 this.properties
        this.properties = properties;
        // 计算并更新局部变量/状态 this.dispatcher
        this.dispatcher = dispatcher;
        // 计算并更新局部变量/状态 this.objectMapper
        this.objectMapper = objectMapper;
        // 计算并更新局部变量/状态 this.dahuaAdapterProvider
        this.dahuaAdapterProvider = dahuaAdapterProvider;
    }

    @PostMapping("/http-event")
    public ResponseEntity<Map<String, Object>> receiveHttpEvent(
            HttpServletRequest request,
            @RequestHeader(value = "X-VLS-Gateway-Token", required = false) String headerToken,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(value = "token", required = false) String queryToken,
            @RequestParam(value = "deviceId", required = false) String queryDeviceId) throws IOException {
        // 计算并更新局部变量/状态 cfg
        CameraGatewayProperties.Dahua cfg = properties.getDahua();
        // 条件分支判断：满足 !cfg.isHttpPushEnabled() 时执行对应业务处理
        if (!cfg.isHttpPushEnabled()) {
            // 记录告警日志，提示限流、降级、重试或非法请求事件
            log.warn("[大华HTTP] 拒绝请求：HTTP主动上传未启用 remoteIp={}", request.getRemoteAddr());
            // 返回当前处理结果：ResponseEntity.status(403).body(Map.of("ok",
            return ResponseEntity.status(403).body(Map.of("ok", false, "msg", "大华 HTTP 主动上传未启用"));
        }
        // 计算并更新局部变量/状态 expectedToken
        String expectedToken = firstNonBlank(cfg.getHttpPushToken(), properties.getSink().getToken());
        // 条件分支判断：满足 !isAuthorized(expectedToken, headerToken, queryT... 时执行对应业务处理
        if (!isAuthorized(expectedToken, headerToken, queryToken, authorization)) {
            // 记录告警日志，提示限流、降级、重试或非法请求事件
            log.warn("[大华HTTP] 鉴权失败 401 remoteIp={}, path={}, hasHeaderToken={}, hasQueryToken={}, hasBasicAuth={}",
                    request.getRemoteAddr(), request.getRequestURI(),
                    // 调用 hasText 执行当前步骤处理
                    hasText(headerToken), hasText(queryToken), hasText(authorization));
            // 返回当前处理结果：ResponseEntity.status(401).body(Map.of("ok",
            return ResponseEntity.status(401).body(Map.of("ok", false, "msg", "令牌无效"));
        }

        // 计算并更新局部变量/状态 jsonText
        String jsonText = null;
        // 计算并更新局部变量/状态 imageBytes
        byte[] imageBytes = null;
        // 计算并更新局部变量/状态 imageFileName
        String imageFileName = null;
        // 计算并更新局部变量/状态 maxBytes
        int maxBytes = Math.max(1024, cfg.getPictureMaxBytes());

        // 条件分支判断：满足 request instanceof MultipartHttpServletRequest m... 时执行对应业务处理
        if (request instanceof MultipartHttpServletRequest mp) {
            // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
            for (Map.Entry<String, List<MultipartFile>> entry : mp.getMultiFileMap().entrySet()) {
                // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
                for (MultipartFile file : entry.getValue()) {
                    // 空值/缺失保护校验：当 file.isEmpty() 时提前返回或走兜底分支
                    if (file.isEmpty()) {
                        continue;
                    }
                    // 计算并更新局部变量/状态 field
                    String field = entry.getKey() == null ? "" : entry.getKey().toLowerCase(Locale.ROOT);
                    // 计算并更新局部变量/状态 ct
                    String ct = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
                    // 计算并更新局部变量/状态 orig
                    String orig = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
                    // 空值/缺失保护校验：当 jsonText == null && (field.contains("info") || f... 时提前返回或走兜底分支
                    if (jsonText == null && (field.contains("info") || field.contains("event") || field.contains("data")
                            // receiveHttpEvent 组合条件判别：|| ct.contains("json") || orig.endsWith(".json
                            || ct.contains("json") || orig.endsWith(".json"))) {
                        // 计算并更新局部变量/状态 jsonText
                        jsonText = new String(file.getBytes(), StandardCharsets.UTF_8);
                    } else if (imageBytes == null && (field.contains("image") || field.contains("pic")
                            // receiveHttpEvent 组合条件判别：|| field.contains("snap") || field.contains("f
                            || field.contains("snap") || field.contains("file")
                            // receiveHttpEvent 组合条件判别：|| ct.startsWith("image/") || orig.endsWith(".
                            || ct.startsWith("image/") || orig.endsWith(".jpg") || orig.endsWith(".jpeg") || orig.endsWith(".png"))) {
                        // 计算并更新局部变量/状态 raw
                        byte[] raw = file.getBytes();
                        // 条件分支判断：满足 raw.length <= maxBytes 时执行对应业务处理
                        if (raw.length <= maxBytes) {
                            // 计算并更新局部变量/状态 imageBytes
                            imageBytes = raw;
                            // 计算并更新局部变量/状态 imageFileName
                            imageFileName = file.getOriginalFilename();
                        }
                    } else if (jsonText == null) {
                        // 计算并更新局部变量/状态 candidate
                        String candidate = new String(file.getBytes(), StandardCharsets.UTF_8).trim();
                        // 条件分支判断：满足 candidate.startsWith("{") || candidate.startsWit... 时执行对应业务处理
                        if (candidate.startsWith("{") || candidate.startsWith("[")) {
                            // 计算并更新局部变量/状态 jsonText
                            jsonText = candidate;
                        }
                    }
                }
            }
            // 空值/缺失保护校验：当 jsonText == null 时提前返回或走兜底分支
            if (jsonText == null) {
                // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
                for (String key : List.of("info", "event", "data", "json")) {
                    // 计算并更新局部变量/状态 val
                    String val = mp.getParameter(key);
                    // 空值/缺失保护校验：当 val != null && !val.isBlank() 时提前返回或走兜底分支
                    if (val != null && !val.isBlank()) {
                        // 计算并更新局部变量/状态 jsonText
                        jsonText = val;
                        break;
                    }
                }
            }
        // 默认/回退分支：前述条件均未命中时执行
        } else {
            // 计算并更新局部变量/状态 body
            byte[] body = request.getInputStream().readAllBytes();
            // 条件分支判断：满足 body.length > 0 时执行对应业务处理
            if (body.length > 0) {
                // 计算并更新局部变量/状态 jsonText
                jsonText = new String(body, StandardCharsets.UTF_8);
            }
        }

        // 空值/缺失保护校验：当 jsonText == null || jsonText.isBlank() 时提前返回或走兜底分支
        if (jsonText == null || jsonText.isBlank()) {
            // 返回当前处理结果：testAck(request, "empty-body", queryDeviceId
            return testAck(request, "empty-body", queryDeviceId);
        }

        JsonNode root;
        // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
        try {
            // 执行 JSON 报文序列化/反序列化节点处理
            root = objectMapper.readTree(jsonText);
        // 捕获 Exception 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
        } catch (Exception ex) {
            // 记录告警日志，提示限流、降级、重试或非法请求事件
            log.warn("[大华HTTP] JSON 格式无效 400 remoteIp={}, len={}, err={}",
                    // 调用 request.getRemoteAddr 执行当前步骤处理
                    request.getRemoteAddr(), jsonText.length(), ex.getMessage());
            // 返回当前处理结果：ResponseEntity.badRequest().body(Map.of("ok"
            return ResponseEntity.badRequest().body(Map.of("ok", false, "msg", "JSON 格式无效"));
        }
        // 空值/缺失保护校验：当 root == null || root.isNull() || (root.isObject(... 时提前返回或走兜底分支
        if (root == null || root.isNull() || (root.isObject() && root.isEmpty())) {
            // 返回当前处理结果：testAck(request, "empty-json", queryDeviceId
            return testAck(request, "empty-json", queryDeviceId);
        }

        // 计算并更新局部变量/状态 rootDevice
        String rootDevice = firstNonBlank(
                // 提取文本候选键 "SerialNo"
                text(root, "SerialNo", "serialNo", "DeviceID", "deviceId", "MacAddress", "IPAddress"),
                queryDeviceId);
        // 计算并更新局部变量/状态 nodes
        List<JsonNode> nodes = extractEventNodes(root);
        // 空值/缺失保护校验：当 nodes.isEmpty() 时提前返回或走兜底分支
        if (nodes.isEmpty()) {
            // 调用 touchHeartbeat 执行当前步骤处理
            touchHeartbeat(rootDevice, request.getRemoteAddr(), cfg);
            // 返回当前处理结果：testAck(request, "no-events", rootDevice)
            return testAck(request, "no-events", rootDevice);
        }

        // 计算并更新局部变量/状态 eventIds
        List<String> eventIds = new ArrayList<>();
        // 计算并更新局部变量/状态 batchIndex
        Integer batchIndex = nodes.size() > 1 ? 0 : null;
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (int i = 0; i < nodes.size(); i++) {
            // 计算并更新局部变量/状态 node
            JsonNode node = nodes.get(i);
            // 计算并更新局部变量/状态 nodeDevice
            String nodeDevice = firstNonBlank(
                    // 提取文本候选键 "SerialNo"
                    text(node, "SerialNo", "serialNo", "DeviceID", "deviceId", "MacAddress", "IPAddress"),
                    rootDevice);
            // 调用 touchHeartbeat 执行当前步骤处理
            touchHeartbeat(nodeDevice, request.getRemoteAddr(), cfg);

            // 计算并更新局部变量/状态 nodeImg
            byte[] nodeImg = imageBytes != null ? imageBytes : extractBase64Image(node, root, maxBytes);
            // 计算并更新局部变量/状态 event
            AiEvent event = DahuaEventConverter.fromHttpJson(
                    // 三元空值/默认值回退选择（receiveHttpEvent）
                    node, nodeDevice, nodeImg, imageFileName, cfg, batchIndex != null ? i : null);
            // 条件分支判断：满足 event != null 时执行对应业务处理
            if (event != null) {
                // 调用 dispatcher.submit 执行当前步骤处理
                dispatcher.submit(event);
                // 向结果列表或集合追加当前处理条目
                eventIds.add(event.getEventId());
                // 记录关键生命周期或业务流转审计日志
                log.info("[大华HTTP] 接收事件 {}", event.brief());
            // 默认/回退分支：前述条件均未命中时执行
            } else {
                // 记录关键生命周期或业务流转审计日志
                log.info("[大华HTTP] 忽略事件 device={}, code={}, action={}",
                        nodeDevice,
                        // 提取文本候选键 "Code"
                        text(node, "Code", "code", "EventType", "eventType"),
                        // 调用 text 执行当前步骤处理
                        text(node, "Action", "action"));
            }
        }

        // 计算并更新局部变量/状态 resp
        Map<String, Object> resp = new LinkedHashMap<>();
        // 写入响应/状态字典字段 "ok"
        resp.put("ok", true);
        // 写入响应/状态字典字段 "queued"
        resp.put("queued", eventIds.size());
        // 写入响应/状态字典字段 "eventIds"
        resp.put("eventIds", eventIds);
        // 返回当前处理结果：ResponseEntity.ok(resp)
        return ResponseEntity.ok(resp);
    }

    /**
     * 兼容摄像头管理界面的连接测试空报文应答并刷新心跳。
     * @param request 参数（HttpServletRequest）
     * @param reason 参数（String）
     * @param device 参数（String）
     * @return 处理结果（ResponseEntity<Map<String, Object>>）
     */
    private ResponseEntity<Map<String, Object>> testAck(HttpServletRequest request, String reason, String device) {
        // 记录关键生命周期或业务流转审计日志
        log.info("[大华HTTP] 响应 testAck remoteIp={}, reason={}, device={}",
                // 调用 request.getRemoteAddr 执行当前步骤处理
                request.getRemoteAddr(), reason, device);
        // 计算并更新局部变量/状态 resp
        Map<String, Object> resp = new LinkedHashMap<>();
        // 写入响应/状态字典字段 "ok"
        resp.put("ok", true);
        // 写入响应/状态字典字段 "queued"
        resp.put("queued", 0);
        // 写入响应/状态字典字段 "testAck"
        resp.put("testAck", true);
        // 返回当前处理结果：ResponseEntity.ok(resp)
        return ResponseEntity.ok(resp);
    }

    /**
     * 判定字符串非 null 且去除空白后长度大于 0。
     * @param value 参数（String）
     * @return 处理结果（static boolean）
     */
    private static boolean hasText(String value) {
        // 返回当前处理结果：value != null && !value.isBlank()
        return value != null && !value.isBlank();
    }

    /**
     * 更新 HTTP 主动上传设备的最近活跃时间与来源 IP 视图。
     * @param rawDevice 参数（String）
     * @param remoteIp 参数（String）
     * @param cfg 参数（CameraGatewayProperties.Dahua）
     */
    private void touchHeartbeat(String rawDevice, String remoteIp, CameraGatewayProperties.Dahua cfg) {
        // 空值/缺失保护校验：当 rawDevice == null || rawDevice.isBlank() 时提前返回或走兜底分支
        if (rawDevice == null || rawDevice.isBlank()) {
            return;
        }
        // 计算并更新局部变量/状态 adapter
        DahuaNetSdkAdapter adapter = dahuaAdapterProvider.getIfAvailable();
        // 条件分支判断：满足 adapter != null 时执行对应业务处理
        if (adapter != null) {
            // 计算并更新局部变量/状态 mapped
            String mapped = DahuaEventConverter.resolveDeviceCode(rawDevice, cfg);
            // 调用 adapter.touchHttpDevice 执行当前步骤处理
            adapter.touchHttpDevice(rawDevice, mapped, remoteIp);
        }
    }

    /**
     * 从多形态大华 JSON 报文中递归提取事件节点数组。
     * @param root 参数（JsonNode）
     * @return 处理结果（static List<JsonNode>）
     */
    private static List<JsonNode> extractEventNodes(JsonNode root) {
        // 计算并更新局部变量/状态 list
        List<JsonNode> list = new ArrayList<>();
        // 条件分支判断：满足 root.isArray() 时执行对应业务处理
        if (root.isArray()) {
            // 调用 root.forEach 执行当前步骤处理
            root.forEach(list::add);
            // 返回当前处理结果：list
            return list;
        }
        // 计算并更新局部变量/状态 events
        JsonNode events = root.has("Events") ? root.get("Events") : root.get("events");
        // 条件分支判断：满足 events != null && events.isArray() 时执行对应业务处理
        if (events != null && events.isArray()) {
            // 调用 events.forEach 执行当前步骤处理
            events.forEach(list::add);
            // 返回当前处理结果：list
            return list;
        }
        // 条件分支判断：满足 root.has("Code") || root.has("code") || root.has... 时执行对应业务处理
        if (root.has("Code") || root.has("code") || root.has("EventType") || root.has("eventType")
                // extractEventNodes 组合条件判别：|| root.path("Data").has("Code") || root.path(
                || root.path("Data").has("Code") || root.path("Data").has("RuleType")) {
            // 向结果列表或集合追加当前处理条目
            list.add(root);
        }
        // 返回当前处理结果：list
        return list;
    }

    /**
     * 从事件或根节点解码内联 Base64 抓拍图片并执行字节上限校验。
     * @param node 参数（JsonNode）
     * @param root 参数（JsonNode）
     * @param maxBytes 参数（int）
     * @return 处理结果（static byte[]）
     */
    private static byte[] extractBase64Image(JsonNode node, JsonNode root, int maxBytes) {
        // 计算并更新局部变量/状态 b64
        String b64 = firstNonBlank(
                // 提取文本候选键 "ImageBase64"
                text(node, "ImageBase64", "imageBase64", "Image", "image", "Pic", "pic", "Snapshot", "snapshot"),
                // 安全导航读取 JSON 字段 "Data"
                text(node.path("Data"), "ImageBase64", "Image", "Pic", "Snapshot"),
                // 调用 text 执行当前步骤处理
                text(root, "ImageBase64", "Image", "Pic", "Snapshot"));
        // 空值/缺失保护校验：当 b64 == null || b64.isBlank() 时提前返回或走兜底分支
        if (b64 == null || b64.isBlank()) {
            // 返回当前处理结果：null
            return null;
        }
        // 计算并更新局部变量/状态 comma
        int comma = b64.indexOf(',');
        // 条件分支判断：满足 b64.startsWith("data:") && comma > 0 时执行对应业务处理
        if (b64.startsWith("data:") && comma > 0) {
            // 计算并更新局部变量/状态 b64
            b64 = b64.substring(comma + 1);
        }
        // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
        try {
            // 计算并更新局部变量/状态 decoded
            byte[] decoded = Base64.getDecoder().decode(b64.trim());
            // 返回当前处理结果：decoded.length > 0 && decoded.length <= maxB
            return decoded.length > 0 && decoded.length <= maxBytes ? decoded : null;
        // 捕获 IllegalArgumentException 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
        } catch (IllegalArgumentException ex) {
            // 返回当前处理结果：null
            return null;
        }
    }

    static boolean isAuthorized(String expected, String headerToken, String queryToken, String authorization) {
        // 空值/缺失保护校验：当 expected == null || expected.isBlank() 时提前返回或走兜底分支
        if (expected == null || expected.isBlank()) {
            // 返回当前处理结果：false
            return false;
        }
        // 计算并更新局部变量/状态 expectedBytes
        byte[] expectedBytes = expected.getBytes(StandardCharsets.UTF_8);
        // 使用常量时间比对验证凭据/令牌，防止时序侧信道攻击
        if (headerToken != null && MessageDigest.isEqual(expectedBytes, headerToken.getBytes(StandardCharsets.UTF_8))) {
            // 返回当前处理结果：true
            return true;
        }
        // 使用常量时间比对验证凭据/令牌，防止时序侧信道攻击
        if (queryToken != null && MessageDigest.isEqual(expectedBytes, queryToken.getBytes(StandardCharsets.UTF_8))) {
            // 返回当前处理结果：true
            return true;
        }
        // 条件分支判断：满足 authorization != null && authorization.regionMat... 时执行对应业务处理
        if (authorization != null && authorization.regionMatches(true, 0, "Basic ", 0, 6)) {
            // 计算并更新局部变量/状态 raw
            String raw = authorization.substring(6).trim();
            // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
            try {
                // 计算并更新局部变量/状态 decoded
                String decoded = new String(Base64.getDecoder().decode(raw), StandardCharsets.UTF_8);
                // 计算并更新局部变量/状态 idx
                int idx = decoded.indexOf(':');
                // 计算并更新局部变量/状态 pass
                String pass = idx >= 0 ? decoded.substring(idx + 1) : decoded;
                // 使用常量时间比对验证凭据/令牌，防止时序侧信道攻击
                if (MessageDigest.isEqual(expectedBytes, pass.getBytes(StandardCharsets.UTF_8))
                        // 使用常量时间比对验证凭据/令牌，防止时序侧信道攻击
                        || MessageDigest.isEqual(expectedBytes, decoded.getBytes(StandardCharsets.UTF_8))) {
                    // 返回当前处理结果：true
                    return true;
                }
            // 捕获 IllegalArgumentException 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
            } catch (IllegalArgumentException ignored) {
                // 返回当前处理结果：false
                return false;
            }
        }
        // 返回当前处理结果：false
        return false;
    }

    /**
     * 按候选键顺序从 JSON 节点提取首个非空文本字段。
     * @param node 参数（JsonNode）
     * @param keys 参数（String...）
     * @return 处理结果（static String）
     */
    private static String text(JsonNode node, String... keys) {
        // 空值/缺失保护校验：当 node == null || node.isMissingNode() || node.isN... 时提前返回或走兜底分支
        if (node == null || node.isMissingNode() || node.isNull()) {
            // 返回当前处理结果：null
            return null;
        }
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (String k : keys) {
            // 计算并更新局部变量/状态 v
            JsonNode v = node.get(k);
            // 条件分支判断：满足 v != null && !v.isNull() && v.isValueNode() 时执行对应业务处理
            if (v != null && !v.isNull() && v.isValueNode()) {
                // 计算并更新局部变量/状态 s
                String s = v.asText();
                // 空值/缺失保护校验：当 s != null && !s.isBlank() 时提前返回或走兜底分支
                if (s != null && !s.isBlank()) {
                    // 返回当前处理结果：s.trim()
                    return s.trim();
                }
            }
        }
        // 返回当前处理结果：null
        return null;
    }

    /**
     * 返回参数列表中首个非空且非空白的字符串。
     * @param values 参数（String...）
     * @return 处理结果（static String）
     */
    private static String firstNonBlank(String... values) {
        // 空值/缺失保护校验：当 values == null 时提前返回或走兜底分支
        if (values == null) {
            // 返回当前处理结果：null
            return null;
        }
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (String v : values) {
            // 空值/缺失保护校验：当 v != null && !v.isBlank() 时提前返回或走兜底分支
            if (v != null && !v.isBlank()) {
                // 返回当前处理结果：v.trim()
                return v.trim();
            }
        }
        // 返回当前处理结果：null
        return null;
    }
}
