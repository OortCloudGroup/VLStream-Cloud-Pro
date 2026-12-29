package com.ruoyi.vlstream.test.vlstream.data;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 本地 / 局域网双模自动标注配置（兼容 VLStream-Cloud-V2 workers/auto-label/app.py 与 OpenAI-compatible Vision API）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "vlstream.auto-label.local")
public class LocalAutoLabelProperties {
    private boolean enabled = false;
    private String vlmBaseUrl = "";
    private String vlmApiKey = "";
    private String vlmModel = "Qwen3-VL-4B-Instruct";
    private String onnxWorkerUrl = "";
    private int timeoutSeconds = 60;
    private double defaultAcceptThreshold = 0.75;
    private double defaultReviewThreshold = 0.25;
}
