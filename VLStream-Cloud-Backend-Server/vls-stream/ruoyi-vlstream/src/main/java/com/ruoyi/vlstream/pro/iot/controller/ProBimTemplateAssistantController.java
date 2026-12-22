package com.ruoyi.vlstream.pro.iot.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.iot.service.ProBimTemplateAssistantService;
import com.ruoyi.vlstream.pro.iot.service.ProBimTemplateAssistantService.GenerateTemplateRequest;
import com.ruoyi.vlstream.pro.iot.service.ProBimTemplateAssistantService.SavedTemplateScene;
import com.ruoyi.vlstream.pro.iot.service.ProBimTemplateAssistantService.UndoRequest;
import com.ruoyi.vlstream.test.vlstream.cloudai.CloudAiService;
import com.ruoyi.vlstream.test.vlstream.service.VideoSquareSceneService.ModelChoices;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

@RestController
@Slf4j
@RequiredArgsConstructor
@RequestMapping("/vls/iot/bim-templates/assistant")
@SaCheckPermission("vls:menu:video-square")
public class ProBimTemplateAssistantController {
    private final ProBimTemplateAssistantService service;
    private final ObjectMapper json;

    @GetMapping("/models")
    public R<ModelChoices> models(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return R.data(service.models());
    }

    @GetMapping("/{templateId}")
    public R<SavedTemplateScene> latest(@PathVariable String templateId, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return R.data(service.latest(CloudAiService.tenant(), CloudAiService.actor(), templateId));
    }

    @PostMapping("/{templateId}/undo")
    public R<SavedTemplateScene> undo(@PathVariable String templateId, @RequestBody UndoRequest request,
                                      HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return R.data(service.undo(CloudAiService.tenant(), CloudAiService.actor(), templateId, request));
    }

    @PostMapping("/{templateId}/reset")
    public R<SavedTemplateScene> reset(@PathVariable String templateId, @RequestBody UndoRequest request,
                                       HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return R.data(service.reset(CloudAiService.tenant(), CloudAiService.actor(), templateId, request));
    }

    @PostMapping("/{templateId}")
    public void generate(@PathVariable String templateId, @RequestBody GenerateTemplateRequest request,
                         HttpServletResponse response) throws IOException {
        String tenant = CloudAiService.tenant();
        String owner = CloudAiService.actor();
        response.setContentType("application/x-ndjson;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
        Writer writer = new OutputStreamWriter(response.getOutputStream(), StandardCharsets.UTF_8);
        try {
            write(writer, json.createObjectNode().put("type", "started"));
            ObjectNode terminal;
            try {
                SavedTemplateScene saved = service.generate(tenant, owner, templateId, request, scene ->
                    write(writer, json.createObjectNode().put("type", "preview").set("scene", scene)));
                terminal = json.createObjectNode().put("type", "saved").set("value", json.valueToTree(saved));
            } catch (UncheckedIOException disconnected) {
                throw disconnected;
            } catch (ServiceException failure) {
                terminal = json.createObjectNode().put("type", "error").put("message", failure.getMessage())
                    .put("code", failure.getCode() == null ? 500 : failure.getCode());
            } catch (RuntimeException unexpected) {
                log.error("BIM template generation failed for {}", templateId, unexpected);
                terminal = json.createObjectNode().put("type", "error").put("code", 500)
                    .put("message", "服务暂时无法完成生成，请重新载入查看已保存的模板").put("reload", true);
            }
            write(writer, terminal);
        } catch (UncheckedIOException disconnected) {
            log.debug("BIM template {} preview disconnected", templateId);
        }
    }

    private void write(Writer writer, ObjectNode event) {
        try {
            writer.write(json.writeValueAsString(event));
            writer.write('\n');
            writer.flush();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
