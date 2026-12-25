package com.ruoyi.web.controller.config;

import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.test.vlstream.config.VlsLlmReviewProperties;
import com.ruoyi.vlstream.test.vlstream.mapper.LlmProviderMapper;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.LlmProvider;
import com.ruoyi.vlstream.test.vlstream.service.LlmApiKeyCipher;
import com.ruoyi.vlstream.test.vlstream.service.LlmSystemProviderService;
import com.ruoyi.vlstream.test.vlstream.service.OpenAiVisionClient;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Only packaged in CMS Desktop. Adapt an unused factory default to the user's own catalogue. */
@Service
@Primary
public class DesktopLlmProviderService extends LlmSystemProviderService {
    private static final String LEGACY_DEFAULT = "qwen3.6-flash";
    private static final String DEFAULT = "glm-5.3-Flash";
    private final OpenAiVisionClient catalogue;

    public DesktopLlmProviderService(LlmProviderMapper mapper, VlsLlmReviewProperties properties,
                                     LlmApiKeyCipher cipher, OpenAiVisionClient catalogue) {
        super(mapper, properties, cipher);
        this.catalogue = catalogue;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LlmProvider authorize(String userId, String userName, String key, boolean automatic) {
        LlmProvider before = getOrCreate();
        boolean first = Boolean.TRUE.equals(before.getEnabled()) && before.getAuthorizedAt() == null
            && (DEFAULT.equals(before.getModelName()) || LEGACY_DEFAULT.equals(before.getModelName()));
        LlmProvider current = super.authorize(userId, userName, key, automatic);
        if (!first || !isAuthorized(current) || !before.getModelName().equals(current.getModelName())) {
            return current;
        }
        List<String> available;
        try {
            available = catalogue.listModels(current);
        } catch (ServiceException unavailable) {
            // A temporary catalogue outage must not roll back an explicit authorization.
            return current;
        }
        String selected = initialModel(current.getModelName(), available);
        if (!selected.equals(current.getModelName())) {
            selectModel(selected);
            return getOrCreate();
        }
        return current;
    }

    static String initialModel(String original, List<String> available) {
        if (available.contains(original)) return original;
        // Only models verified for both tool calls and image input. Preserve the exact relay ID.
        for (String candidate : new String[]{DEFAULT, "glm-5.4", LEGACY_DEFAULT}) {
            for (String name : available) if (candidate.equalsIgnoreCase(name)) return name;
        }
        return original;
    }
}
