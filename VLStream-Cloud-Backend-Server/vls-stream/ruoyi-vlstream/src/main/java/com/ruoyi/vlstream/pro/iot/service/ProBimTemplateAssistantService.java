package com.ruoyi.vlstream.pro.iot.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.iot.service.ProBimTemplatePatchValidator.InvalidPatchException;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.LlmProvider;
import com.ruoyi.vlstream.test.vlstream.service.LlmSystemProviderService;
import com.ruoyi.vlstream.test.vlstream.service.OpenAiVisionClient;
import com.ruoyi.vlstream.test.vlstream.service.VideoSquareSceneService.ModelChoices;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class ProBimTemplateAssistantService {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String VIEW_MODE = "bim_tpl";
    private static final String SUITE_FORMAT = "bim-template-suite-v1";
    private static final String OWNER = " WHERE tenant_id=? AND owner_id=? AND view_mode=?";
    private static final Pattern TEMPLATE_ID = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");
    private static final int LOG_LIMIT = 30;
    private static final int UNDO_LIMIT = 8;
    private static final int SNAPSHOT_BYTES = 96 * 1024;
    private static final int MAX_OUTPUT_CHARS = 256 * 1024;
    private final JdbcTemplate jdbc;
    private final LlmSystemProviderService providers;
    private final OpenAiVisionClient client;

    public ModelChoices models() {
        LlmProvider local = providers.vision();
        String visionModel = local != null && Boolean.TRUE.equals(local.getAuthorized()) ? local.getModelName() : null;
        try {
            LlmProvider provider = providers.requireAuthorized();
            return new ModelChoices(provider.getModelName(), client.listSceneModels(provider), visionModel);
        } catch (ServiceException unavailable) {
            if (visionModel == null) throw unavailable;
            return new ModelChoices(null, Collections.emptyList(), visionModel);
        }
    }

    public SavedTemplateScene latest(String tenant, String owner, String templateId) {
        return visible(load(tenant, owner, templateId).entry);
    }

    public SavedTemplateScene generate(String tenant, String owner, String templateId, GenerateTemplateRequest request,
                                       Consumer<ObjectNode> preview) {
        if (request == null || StringUtils.isBlank(request.prompt) || request.prompt.length() > 2000) {
            throw new ServiceException("请输入 1 至 2000 字的模板修改要求", 400);
        }
        JsonNode snapshot = request.templateSnapshot;
        if (snapshot == null || !snapshot.isObject() || snapshot.isEmpty()
            || snapshot.toString().getBytes(StandardCharsets.UTF_8).length > SNAPSHOT_BYTES) {
            throw new ServiceException("模板快照必须是非空对象且不能超过 96 KB", 400);
        }
        Suite suite = load(tenant, owner, templateId);
        ObjectNode current = suite.entry;
        checkRevision(current, request.revision);
        LlmProvider provider = request.visionProvider ? providers.requireVision() : providers.requireAuthorized();
        String model = StringUtils.trimToNull(request.model);
        if (model == null) model = provider.getModelName();
        else if (model.length() > 200 || !client.listSceneModels(provider).contains(model)) {
            throw new ServiceException("所选模型已不在当前 OortCloud 授权目录中，请重新选择", 422);
        }
        if (StringUtils.isBlank(model)) throw new ServiceException("请为本次生成选择一个 OortCloud 模型", 422);

        String prompt = request.prompt.trim();
        boolean fresh = Boolean.TRUE.equals(request.fresh);
        ObjectNode previous = !fresh && current.path("patch").isObject() ? (ObjectNode) current.get("patch") : null;
        List<String> history = previous == null ? Collections.emptyList() : history(current);
        String instructions = ProBimTemplatePatchValidator.instructions();
        String input = ProBimTemplatePatchValidator.input(templateId, prompt, snapshot, previous, history, null);
        ObjectNode turn;
        try {
            turn = generateTurn(provider, model, instructions, input, snapshot, previous, preview);
        } catch (InvalidPatchException invalid) {
            String note = "上次输出未通过校验：" + invalid.getMessage() + "。请修正后仅输出完整的本轮 JSON。";
            progress(preview, 0, "正在重试：" + invalid.getMessage());
            input = ProBimTemplatePatchValidator.input(templateId, prompt, snapshot, previous, history, note);
            try {
                turn = generateTurn(provider, model, instructions, input, snapshot, previous, preview);
            } catch (InvalidPatchException failed) {
                throw new ServiceException("模板修改未保存：" + failed.getMessage(), 422);
            }
        }
        ObjectNode patch;
        try {
            patch = ProBimTemplatePatchValidator.mergePatch(previous, turn, fresh);
        } catch (InvalidPatchException full) {
            throw new ServiceException(full.getMessage(), 422);
        }
        ObjectNode next = initial(templateId, current.path("revision").asInt() + 1).put("customized", true).put("prompt", prompt)
            .put("title", patch.path("title").asText()).put("summary", patch.path("summary").asText())
            .put("generatedWith", model).put("lastOpsCount", turn.path("ops").size());
        next.set("patch", patch);
        ArrayNode stack = next.withArray("undo");
        if (current.path("customized").asBoolean()) {
            ObjectNode backup = JSON.createObjectNode().setAll(current);
            backup.remove(Arrays.asList("log", "undo"));
            stack.add(backup);
        } else {
            stack.addObject().put("_initial", true);
        }
        for (JsonNode earlier : current.path("undo")) {
            if (stack.size() >= UNDO_LIMIT) break;
            stack.add(earlier);
        }
        ObjectNode event = appendLog(current, next, "generate", prompt);
        event.put("model", model).put("edit", "patch").put("edits", next.path("lastOpsCount").asInt());
        if (fresh) event.put("fresh", true);
        return save(tenant, owner, suite, next);
    }

    private ObjectNode generateTurn(LlmProvider provider, String model, String instructions, String input, JsonNode snapshot,
                                    ObjectNode previous, Consumer<ObjectNode> preview) {
        StringBuilder output = new StringBuilder();
        client.generateScene(provider, model, instructions, input, delta -> {
            if (StringUtils.isEmpty(delta) || output.length() > MAX_OUTPUT_CHARS) return;
            int before = output.length();
            output.append(delta, 0, Math.min(delta.length(), MAX_OUTPUT_CHARS + 1 - before));
            if (before == 0 || output.length() / 160 != before / 160) progress(preview, output.length(), "正在生成模板修改");
        });
        if (output.length() > MAX_OUTPUT_CHARS) throw new InvalidPatchException("本轮 JSON 输出过长，请精简操作");
        progress(preview, output.length(), "正在校验模板修改");
        return ProBimTemplatePatchValidator.parseAndValidate(output.toString(), snapshot, previous);
    }

    private static void progress(Consumer<ObjectNode> preview, int chars, String notice) {
        if (preview != null) preview.accept(JSON.createObjectNode().put("format", ProBimTemplatePatchValidator.FORMAT)
            .put("edit", "patch").put("chars", chars).put("notice", notice));
    }

    public SavedTemplateScene undo(String tenant, String owner, String templateId, UndoRequest request) {
        Suite suite = load(tenant, owner, templateId);
        ObjectNode current = suite.entry;
        checkRevision(current, request == null ? null : request.revision);
        JsonNode stack = current.path("undo");
        if (!stack.isArray() || stack.isEmpty()) throw new ServiceException("没有可以回退的上一版", 400);
        JsonNode backup = stack.get(0);
        ObjectNode restored = backup.path("_initial").asBoolean() ? initial(templateId, request.revision + 1)
            : ((ObjectNode) backup).put("revision", request.revision + 1);
        ArrayNode rest = restored.putArray("undo");
        for (int index = 1; index < stack.size(); index++) rest.add(stack.get(index));
        appendLog(current, restored, "undo", "回退到上一版");
        return save(tenant, owner, suite, restored);
    }

    public SavedTemplateScene reset(String tenant, String owner, String templateId, UndoRequest request) {
        Suite suite = load(tenant, owner, templateId);
        ObjectNode current = suite.entry;
        checkRevision(current, request == null ? null : request.revision);
        if (!current.path("customized").asBoolean() && current.path("log").isEmpty() && current.path("undo").isEmpty()) {
            return visible(current);
        }
        return save(tenant, owner, suite, initial(templateId, request.revision + 1));
    }

    private static ObjectNode initial(String templateId, int revision) {
        ObjectNode entry = JSON.createObjectNode().put("templateId", templateId).put("revision", revision)
            .put("customized", false).put("prompt", "").put("title", "").put("summary", "").putNull("patch")
            .put("generatedWith", "").put("lastOpsCount", 0);
        entry.putArray("log");
        entry.putArray("undo");
        return entry;
    }

    private static SavedTemplateScene visible(ObjectNode entry) {
        boolean customized = entry.path("customized").asBoolean();
        ObjectNode scene = null;
        if (customized || !entry.path("log").isEmpty()) {
            scene = JSON.createObjectNode().setAll(entry);
            scene.remove("undo");
            scene.put("undoCount", entry.path("undo").size());
        }
        return new SavedTemplateScene(entry.path("templateId").asText(), entry.path("revision").asInt(), customized,
            entry.path("prompt").asText(""), scene);
    }

    private static List<String> history(ObjectNode entry) {
        List<String> prompts = new ArrayList<>();
        int undone = 0;
        JsonNode log = entry.path("log");
        for (int index = log.size() - 1; index >= 0 && prompts.size() < 8; index--) {
            JsonNode event = log.get(index);
            if ("undo".equals(event.path("kind").asText())) undone++;
            else if (undone > 0) undone--;
            else {
                prompts.add(event.path("prompt").asText());
                if (event.path("fresh").asBoolean()) break;
            }
        }
        Collections.reverse(prompts);
        return prompts;
    }

    private static ObjectNode appendLog(ObjectNode current, ObjectNode next, String kind, String prompt) {
        ArrayNode log = next.putArray("log");
        JsonNode previous = current.path("log");
        for (int index = Math.max(0, previous.size() - LOG_LIMIT + 1); index < previous.size(); index++) log.add(previous.get(index));
        return log.addObject().put("kind", kind).put("revision", next.path("revision").asInt()).put("prompt", prompt)
            .put("title", next.path("title").asText()).put("summary", next.path("summary").asText()).put("at", System.currentTimeMillis());
    }

    private Suite load(String tenant, String owner, String templateId) {
        if (templateId == null || !TEMPLATE_ID.matcher(templateId).matches()) throw new ServiceException("模板标识无效", 400);
        List<Suite> rows = jdbc.query("SELECT revision,scene_json FROM vls_video_square_scene" + OWNER, (rs, row) -> {
            try {
                JsonNode root = JSON.readTree(rs.getString("scene_json"));
                if (!SUITE_FORMAT.equals(root.path("format").asText()) || !root.path("templates").isObject()) {
                    throw new ServiceException("已保存的模板集合格式不兼容");
                }
                ObjectNode templates = (ObjectNode) root.get("templates");
                JsonNode entry = templates.get(templateId);
                if (entry != null && (!entry.isObject() || !entry.path("revision").isInt()
                    || !templateId.equals(entry.path("templateId").asText()))) throw new ServiceException("已保存的模板无法读取");
                return new Suite(rs.getInt("revision"), templates, entry == null ? initial(templateId, 0) : (ObjectNode) entry);
            } catch (JsonProcessingException invalid) {
                throw new ServiceException("已保存的模板集合无法读取");
            }
        }, tenant, owner, VIEW_MODE);
        return rows.isEmpty() ? new Suite(0, JSON.createObjectNode(), initial(templateId, 0)) : rows.get(0);
    }

    private SavedTemplateScene save(String tenant, String owner, Suite suite, ObjectNode next) {
        suite.templates.set(next.path("templateId").asText(), next);
        ObjectNode root = JSON.createObjectNode().put("format", SUITE_FORMAT);
        root.set("templates", suite.templates);
        String serialized = root.toString();
        if (serialized.getBytes(StandardCharsets.UTF_8).length >= 16 * 1024 * 1024) {
            throw new ServiceException("模板集合已达存储上限，请先重置不再需要的模板", 413);
        }
        int changed;
        if (suite.revision == 0) {
            try {
                changed = jdbc.update("INSERT INTO vls_video_square_scene (tenant_id,owner_id,view_mode,revision,prompt,scene_json) VALUES (?,?,?,1,?,?)",
                    tenant, owner, VIEW_MODE, next.path("prompt").asText(), serialized);
            } catch (DuplicateKeyException duplicate) {
                throw conflict();
            }
        } else {
            changed = jdbc.update("UPDATE vls_video_square_scene SET revision=revision+1,prompt=?,scene_json=?" + OWNER + " AND revision=?",
                next.path("prompt").asText(), serialized, tenant, owner, VIEW_MODE, suite.revision);
        }
        if (changed != 1) throw conflict();
        return visible(next);
    }

    private static void checkRevision(ObjectNode entry, Integer revision) {
        if (revision == null || revision < 0 || revision != entry.path("revision").asInt()) throw conflict();
    }

    private static ServiceException conflict() {
        return new ServiceException("模板已在其他页面更新，请重新载入后再操作", 409);
    }

    @Value
    private static class Suite {
        int revision;
        ObjectNode templates;
        ObjectNode entry;
    }

    @Data
    public static class GenerateTemplateRequest {
        private boolean visionProvider;
        private String prompt;
        private String model;
        private Integer revision;
        private JsonNode templateSnapshot;
        private Boolean fresh;
    }

    @Data
    public static class UndoRequest {
        private Integer revision;
    }

    @Value
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class SavedTemplateScene {
        String templateId;
        int revision;
        boolean customized;
        String prompt;
        JsonNode scene;
    }
}
