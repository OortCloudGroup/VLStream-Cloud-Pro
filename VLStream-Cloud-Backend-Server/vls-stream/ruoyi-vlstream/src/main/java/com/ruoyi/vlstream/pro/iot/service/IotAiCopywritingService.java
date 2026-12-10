package com.ruoyi.vlstream.pro.iot.service;

import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.LlmProvider;
import com.ruoyi.vlstream.test.vlstream.service.LlmSystemProviderService;
import com.ruoyi.vlstream.test.vlstream.service.OpenAiVisionClient;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Uses the platform's authorized OortCloud LLM relay to draft device model descriptions and component summaries.
 */
@Service
@RequiredArgsConstructor
public class IotAiCopywritingService {

    private final LlmSystemProviderService llmSystemProviderService;
    private final OpenAiVisionClient openAiVisionClient;

    public Map<String, Object> generateModelDescription(GenerateDescriptionRequest request) {
        if (request == null || StringUtils.isBlank(request.getName())) {
            throw new ServiceException("请先输入设备模型名称", 400);
        }
        int rawMax = request.getMaxLength() == null ? 200 : request.getMaxLength();
        int maxLength = Math.max(50, Math.min(rawMax, 500));

        LlmProvider provider = llmSystemProviderService.requireAuthorized();

        String systemPrompt = "SCHEDULE_DESC".equalsIgnoreCase(request.getScene())
                ? "你是工业物联网与智能视频接入平台的 AIoT 运维策略专家。"
                + "请根据用户提供的设备模型名称、定时任务名称、循环频率、下发指令以及现有草稿，"
                + "生成一段精炼、可读性强的中文定时任务说明。"
                + "要求：只输出纯文本正文，不要包含 Markdown 标记、项目符号或任何英文代码标识，"
                + "长度严格控制在 " + maxLength + " 个中文字符以内。"
                : "你是工业物联网与智能视频接入平台的 AIoT 设备建模专家。"
                + "请根据用户提供的设备模型名称、节点类型、接入协议、能力特点以及草稿关键词，"
                + "生成一段专业、精炼、可读性强的中文设备模型简介。"
                + "要求：只输出纯文本正文，不要包含 Markdown 标记、项目符号、标题前缀或首尾引号，"
                + "不要在正文中出现任何英文代码标识（如 VLS_MQTT_V3、basic_hardware），全部使用自然流畅的中文产品表述，"
                + "长度严格控制在 " + maxLength + " 个中文字符以内。";

        StringBuilder userInput = new StringBuilder();
        userInput.append("场景：").append(resolveSceneLabel(request.getScene())).append('\n');
        userInput.append("模型名称：").append(request.getName().trim()).append('\n');
        userInput.append("节点类型：").append(resolveNodeTypeLabel(request.getNodeType())).append('\n');
        if (StringUtils.isNotBlank(request.getProtocolType())) {
            userInput.append("接入协议：").append(resolveProtocolLabel(request.getProtocolType())).append('\n');
        }
        if (request.getTraitCodes() != null && !request.getTraitCodes().isEmpty()) {
            userInput.append("核心能力：").append(resolveTraitLabels(request.getTraitCodes())).append('\n');
        }
        if (StringUtils.isNotBlank(request.getExistingText())) {
            userInput.append("现有草稿或关键词（请在此基础上润色扩写）：").append(request.getExistingText().trim()).append('\n');
        }
        userInput.append("字数上限：").append(maxLength).append(" 字以内");

        String rawText = openAiVisionClient.generateText(
                provider,
                systemPrompt,
                userInput.toString(),
                1024,
                "设备模型描述生成");

        String cleaned = sanitizeGeneratedText(rawText, maxLength);
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("text", cleaned);
        result.put("modelName", provider.getModelName());
        result.put("providerName", provider.getName());
        return result;
    }

    static String sanitizeGeneratedText(String rawText, int maxLength) {
        String text = StringUtils.trimToEmpty(rawText);
        text = text.replaceAll("\\s*\\r?\\n+\\s*", " ");
        text = text.replaceAll("\\s{2,}", " ").trim();
        while (text.length() >= 2 && ((text.startsWith("\"") && text.endsWith("\""))
                || (text.startsWith("“") && text.endsWith("”"))
                || (text.startsWith("'") && text.endsWith("'")))) {
            text = text.substring(1, text.length() - 1).trim();
        }
        if (text.length() > maxLength) {
            text = text.substring(0, maxLength).trim();
        }
        return text;
    }

    private static String resolveNodeTypeLabel(String nodeType) {
        if ("GATEWAY".equalsIgnoreCase(nodeType)) {
            return "网关设备";
        }
        if ("SUB_DEVICE".equalsIgnoreCase(nodeType)) {
            return "子设备";
        }
        return "直连设备";
    }

    private static String resolveSceneLabel(String scene) {
        if ("SCHEDULE_DESC".equalsIgnoreCase(scene)) {
            return "设备模型定时任务描述";
        }
        if ("DETAIL_SUMMARY".equalsIgnoreCase(scene)) {
            return "设备模型元件详情简介";
        }
        return "新建设备模型描述";
    }

    private static String resolveProtocolLabel(String protocol) {
        String p = StringUtils.trimToEmpty(protocol).toUpperCase();
        if ("VLS_MQTT_V3".equals(p) || "VLS_MQTT_V2".equals(p)) return "VLStream MQTT 协议";
        if ("GB28181".equals(p)) return "GB/T 28181 国标视频协议";
        if ("HTTP_JSON".equals(p)) return "HTTP 协议";
        if ("TCP_RAW".equals(p)) return "TCP 协议";
        return StringUtils.trimToEmpty(protocol);
    }

    private static String resolveTraitLabels(List<String> traitCodes) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < traitCodes.size(); i++) {
            if (i > 0) sb.append("、");
            String code = StringUtils.trimToEmpty(traitCodes.get(i));
            if ("basic_hardware".equals(code)) sb.append("基础硬件监测");
            else if ("video_stream".equals(code)) sb.append("音视频流媒体");
            else if ("ptz_control".equals(code)) sb.append("云台控制");
            else if ("recording".equals(code)) sb.append("录像存储");
            else if ("edge_ai".equals(code)) sb.append("端侧 AI 视觉分析");
            else if ("ota".equals(code)) sb.append("远程升级");
            else sb.append(code);
        }
        return sb.toString();
    }

    @Data
    public static class GenerateDescriptionRequest {
        private String name;
        private String nodeType;
        private String protocolType;
        private List<String> traitCodes;
        private String existingText;
        private Integer maxLength;
        private String scene;
    }
}
