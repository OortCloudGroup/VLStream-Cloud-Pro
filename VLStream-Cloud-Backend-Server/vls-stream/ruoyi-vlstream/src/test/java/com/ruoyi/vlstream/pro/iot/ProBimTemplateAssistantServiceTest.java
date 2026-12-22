package com.ruoyi.vlstream.pro.iot;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.SaTokenContextForThreadLocalStorage;
import cn.dev33.satoken.servlet.model.SaRequestForServlet;
import cn.dev33.satoken.servlet.model.SaResponseForServlet;
import cn.dev33.satoken.servlet.model.SaStorageForServlet;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.LoginHelper;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.controller.ProBimTemplateAssistantController;
import com.ruoyi.vlstream.pro.iot.service.ProBimTemplateAssistantService;
import com.ruoyi.vlstream.pro.iot.service.ProBimTemplateAssistantService.GenerateTemplateRequest;
import com.ruoyi.vlstream.pro.iot.service.ProBimTemplateAssistantService.SavedTemplateScene;
import com.ruoyi.vlstream.pro.iot.service.ProBimTemplateAssistantService.UndoRequest;
import com.ruoyi.vlstream.pro.iot.service.ProBimTemplatePatchValidator;
import com.ruoyi.vlstream.pro.iot.service.ProBimTemplatePatchValidator.InvalidPatchException;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.LlmProvider;
import com.ruoyi.vlstream.test.vlstream.service.LlmSystemProviderService;
import com.ruoyi.vlstream.test.vlstream.service.OpenAiVisionClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;

import static com.ruoyi.vlstream.pro.iot.service.ProBimTemplatePatchValidator.parseAndValidate;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("dev")
class ProBimTemplateAssistantServiceTest {
    private static final String NIGHT = "{'op':'set_theme','stylePreset':'night'}";
    private static final String DAY = "{'op':'set_theme','stylePreset':'day'}";
    private static final String ADD = "{'op':'add_entity','entity':{'type':'glass_tower','label':'主塔','x':-200,'z':300,"
        + "'w':400,'d':0,'h':222,'baseY':-70,'params':{'helipad':true,'rows':99999,'nested':{},'w':-333,"
        + "'constructor':'abc','list':[1,true,'ok'],'deep':[[1]],'variant':'<script>'}}}";
    private static final String TOP = "{'op':'set_camera','preset':'top','pos':[0,420,0.01],'target':[0,0,0]}";
    private static final String ORBIT = "{'op':'set_camera','preset':'orbit','pos':[280,90,280],'target':[0,0,0]}";
    private static final String REMOVE = "{'op':'remove_entity','id':'hall'}";
    private final ObjectMapper json = new ObjectMapper();
    private final LlmSystemProviderService providers = mock(LlmSystemProviderService.class);
    private final OpenAiVisionClient client = mock(OpenAiVisionClient.class);
    private final LlmProvider provider = new LlmProvider();
    private final Deque<String> outputs = new ArrayDeque<>();
    private final List<JsonNode> inputs = new ArrayList<>();
    private final List<ObjectNode> previews = new ArrayList<>();
    private final ObjectNode snapshot = json.createObjectNode();
    private EmbeddedDatabase database;
    private JdbcTemplate jdbc;
    private ProBimTemplateAssistantService service;

    @BeforeEach
    void setup() {
        database = new EmbeddedDatabaseBuilder().generateUniqueName(true).setType(EmbeddedDatabaseType.H2).build();
        jdbc = new JdbcTemplate(database);
        jdbc.execute("CREATE TABLE vls_video_square_scene (tenant_id varchar(64),owner_id varchar(64),view_mode varchar(16),"
            + "revision int NOT NULL,prompt text NOT NULL,scene_json text NOT NULL,PRIMARY KEY(tenant_id,owner_id,view_mode))");
        service = new ProBimTemplateAssistantService(jdbc, providers, client);
        snapshot.putArray("entities").addObject().put("id", "hall").put("type", "podium_hall").put("label", "大堂");
        provider.setModelName("default-model");
        when(providers.requireAuthorized()).thenReturn(provider);
        when(client.listSceneModels(provider)).thenReturn(Arrays.asList("default-model", "other-model"));
        doAnswer(call -> {
            inputs.add(json.readTree(call.<String>getArgument(3)));
            Consumer<String> delta = call.getArgument(4);
            String output = outputs.removeFirst();
            int middle = output.length() / 2;
            delta.accept(output.substring(0, middle));
            delta.accept(output.substring(middle));
            return null;
        }).when(client).generateScene(same(provider), anyString(), anyString(), anyString(), any());
    }

    @AfterEach
    void shutdown() {
        database.shutdown();
    }

    private static String turn(String... ops) {
        return ("{'title':'园区调整','summary':'调整了模板。','ops':[" + String.join(",", ops) + "]}").replace('\'', '"');
    }

    private GenerateTemplateRequest request(int revision) {
        GenerateTemplateRequest request = new GenerateTemplateRequest();
        request.setRevision(revision);
        request.setPrompt("第" + (revision + 1) + "轮调整");
        request.setTemplateSnapshot(snapshot);
        return request;
    }

    private static UndoRequest version(int revision) {
        UndoRequest request = new UndoRequest();
        request.setRevision(revision);
        return request;
    }

    private SavedTemplateScene generate(int revision, String... ops) {
        outputs.add(turn(ops));
        return service.generate("tenant", "owner", "park", request(revision), previews::add);
    }

    private JsonNode stored() throws Exception {
        return json.readTree(jdbc.queryForObject("SELECT scene_json FROM vls_video_square_scene "
            + "WHERE tenant_id='tenant' AND owner_id='owner' AND view_mode='bim_tpl'", String.class));
    }

    private int rowRevision() {
        return jdbc.queryForObject("SELECT revision FROM vls_video_square_scene WHERE tenant_id='tenant' "
            + "AND owner_id='owner' AND view_mode='bim_tpl'", Integer.class);
    }

    private static void expectCode(int code, Executable operation) {
        assertEquals(Integer.valueOf(code), assertThrows(ServiceException.class, operation).getCode());
    }

    @Test
    void parsesFencesClampsGeometryAndFiltersInvalidOpsAndUnsafeParams() {
        String raw = "\uFEFF说明：\n```json\n" + turn(REMOVE, ADD.replace("glass_tower", "castle"),
            "{'op':'add_props','props':{'type':'tree','x':0,'z':0,'columns':1,'rows':1,'spacingX':2,'spacingZ':3}}",
            ADD, "{'op':'update_palette','ground':'bad','accent':'#abcdef'}", "{'op':'script'}") + "\n```\n完成。";
        JsonNode ops = parseAndValidate(raw, snapshot).get("ops");
        assertEquals(2, ops.size());
        JsonNode entity = ops.get(0).get("entity");
        assertEquals(-185, entity.get("x").intValue());
        assertEquals(112, entity.get("z").intValue());
        assertEquals(240, entity.get("w").intValue());
        assertEquals(3, entity.get("d").intValue());
        assertEquals(160, entity.get("h").intValue());
        assertEquals(-20, entity.get("baseY").intValue());
        assertEquals(3, entity.get("params").size());
        assertEquals(64, entity.at("/params/rows").intValue());
        assertTrue(entity.at("/params/helipad").asBoolean());
        assertEquals(3, entity.at("/params/list").size());
        assertTrue(entity.get("id").asText().startsWith("ai-e-"));
        assertEquals(ops, parseAndValidate(raw, snapshot).get("ops"));
        assertFalse(ops.get(1).has("ground"));
        assertEquals("#abcdef", ops.get(1).get("accent").asText());
        assertThrows(InvalidPatchException.class, () -> parseAndValidate(turn(REMOVE), snapshot));
        assertThrows(InvalidPatchException.class, () -> parseAndValidate(turn(), snapshot));
        assertThrows(InvalidPatchException.class, () -> parseAndValidate(turn(Collections.nCopies(41, NIGHT).toArray(new String[0])), snapshot));
        assertThrows(InvalidPatchException.class, () -> parseAndValidate("[" + turn(NIGHT) + "]", snapshot));
    }

    @Test
    void recognizesAllEighteenNativeOperationsAndRejectsInvalidSelectors() {
        String raw = turn(DAY, "{'op':'set_meta','name':'新园区'}", "{'op':'update_palette','glow':'#aa11BB'}", ADD,
            "{'op':'update_entity','matchLabel':'主塔','patch':{'h':-1,'baseY':77,'label':'副塔'}}", REMOVE,
            "{'op':'update_levels','levels':[{'label':'首层','elevation':0}]}", "{'op':'update_terrain','type':'river'}",
            "{'op':'add_water','water':{'kind':'lake','x':0,'z':0,'w':10,'d':20}}", "{'op':'remove_water','kind':'lake'}",
            "{'op':'add_road','road':{'x1':-222,'z1':0,'x2':40,'z2':999,'w':6,'traffic':true}}", "{'op':'remove_road','index':2}",
            "{'op':'add_props','props':{'type':'fireTrucks','x':0,'z':0,'columns':1,'rows':1,'spacingX':0,'spacingZ':0}}",
            "{'op':'remove_props','type':'streetLights'}", "{'op':'add_particle','particle':{'kind':'aerator_splash'}}",
            "{'op':'remove_particle','kind':'flare_steam'}", TOP,
            "{'op':'set_view','cameraPreset':'top','focusEntity':null,'activeFloorIndex':null}",
            "{'op':'remove_water','kind':'pool'}", "{'op':'remove_particle','kind':'mist'}", "{'op':'remove_props','index':-1}",
            "{'op':'update_terrain','type':'desert'}", "{'op':'set_theme','stylePreset':'dawn'}", "{'op':'set_camera','preset':'bad'}");
        JsonNode ops = parseAndValidate(raw, snapshot).get("ops");
        assertEquals(18, ops.size());
        assertEquals(ops.at("/3/entity/id"), ops.at("/4/id"));
        assertEquals(1, ops.at("/4/patch/h").asInt());
        assertEquals(40, ops.at("/4/patch/baseY").asInt());
        assertEquals(-185, ops.at("/10/road/x1").asInt());
        assertEquals(112, ops.at("/10/road/z2").asInt());
        assertTrue(ops.at("/17/focusEntity").isNull());
    }

    @Test
    void retriesInvalidJsonExactlyOnceWithReasonAndNeverPublishesBrokenOutput() throws Exception {
        outputs.add("not JSON");
        SavedTemplateScene saved = generate(0, NIGHT);
        assertEquals(2, inputs.size());
        assertTrue(inputs.get(1).get("retryNote").asText().contains("未找到完整的 JSON 对象"));
        assertTrue(previews.stream().anyMatch(event -> event.path("notice").asText().contains("重试")));
        assertTrue(previews.stream().allMatch(event -> event.size() == 4 && event.has("chars")
            && "bim-template-patch-v1".equals(event.path("format").asText()) && "patch".equals(event.path("edit").asText())));
        assertEquals(1, saved.getRevision());
        assertEquals(1, saved.getScene().path("undoCount").asInt());
        assertFalse(saved.getScene().has("undo"));
        assertTrue(stored().at("/templates/park/undo/0/_initial").asBoolean());
        assertEquals("default-model", saved.getScene().at("/log/0/model").asText());
        assertEquals(1, saved.getScene().at("/log/0/edits").asInt());
        outputs.add(turn(REMOVE));
        outputs.add(turn(REMOVE));
        expectCode(422, () -> service.generate("tenant", "owner", "park", request(1), previews::add));
        assertEquals(4, inputs.size());
        assertEquals(saved, service.latest("tenant", "owner", "park"));
        assertEquals(1, rowRevision());
    }

    @Test
    void keepsOwnersTenantsTemplatesAndExistingSceneModesSeparate() throws Exception {
        for (String mode : Arrays.asList("bim", "topology")) {
            jdbc.update("INSERT INTO vls_video_square_scene VALUES ('tenant','owner',?,7,'original','legacy')", mode);
        }
        SavedTemplateScene park = generate(0, NIGHT);
        assertNull(service.latest("tenant", "owner", "farm").getScene());
        assertEquals(0, service.latest("other", "owner", "park").getRevision());
        assertFalse(service.latest("tenant", "other", "park").isCustomized());
        outputs.add(turn(DAY));
        SavedTemplateScene farm = service.generate("tenant", "owner", "farm", request(0), previews::add);
        outputs.add(turn(DAY));
        SavedTemplateScene user = service.generate("tenant", "other", "park", request(0), previews::add);
        outputs.add(turn(DAY));
        SavedTemplateScene tenant = service.generate("other", "owner", "park", request(0), previews::add);
        assertEquals("bim-template-suite-v1", stored().get("format").asText());
        assertEquals(2, stored().path("templates").size());
        assertEquals(2, rowRevision());
        assertEquals(park, service.latest("tenant", "owner", "park"));
        service.undo("tenant", "owner", "park", version(1));
        service.reset("tenant", "owner", "park", version(2));
        assertEquals(farm, service.latest("tenant", "owner", "farm"));
        assertEquals(user, service.latest("tenant", "other", "park"));
        assertEquals(tenant, service.latest("other", "owner", "park"));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM vls_video_square_scene WHERE view_mode IN ('bim','topology') "
            + "AND revision=7 AND prompt='original' AND scene_json='legacy'", Integer.class).intValue());
    }

    @Test
    void mergesPartialScalarsPerFieldAndCameraPresetThenFreshAndUndoRestoreEachVersion() throws Exception {
        SavedTemplateScene first = generate(0, NIGHT, ADD, TOP, ORBIT, "{'op':'set_meta','name':'园区'}",
            "{'op':'set_view','focusEntity':'hall','activeFloorIndex':2}", "{'op':'update_palette','ground':'#112233'}",
            "{'op':'update_terrain','type':'flat'}");
        SavedTemplateScene second = generate(1, DAY, TOP, "{'op':'set_meta','heroLabel':'双塔'}",
            "{'op':'set_view','focusEntity':null}", "{'op':'update_palette','accent':'#fedcba'}", "{'op':'update_terrain','type':'coast'}");
        assertEquals(first.getScene().get("patch"), inputs.get(1).get("existingPatch"));
        assertEquals(first.getPrompt(), inputs.get(1).at("/history/0").asText());
        JsonNode patch = second.getScene().get("patch");
        assertEquals(8, patch.path("ops").size());
        assertEquals("day", patch.get("stylePreset").asText());
        assertEquals(2, patch.at("/view/activeFloorIndex").asInt());
        assertTrue(patch.at("/view/focusEntity").isNull());
        assertEquals("园区", patch.findPath("name").asText());
        assertEquals("双塔", patch.findPath("heroLabel").asText());
        assertEquals("#112233", patch.findPath("ground").asText());
        assertEquals("#fedcba", patch.findPath("accent").asText());
        assertEquals(6, second.getScene().path("lastOpsCount").asInt());
        GenerateTemplateRequest fresh = request(2);
        fresh.setFresh(true);
        outputs.add(turn(NIGHT));
        SavedTemplateScene third = service.generate("tenant", "owner", "park", fresh, previews::add);
        assertFalse(inputs.get(2).has("existingPatch"));
        assertFalse(inputs.get(2).has("history"));
        assertEquals(1, third.getScene().at("/patch/ops").size());
        assertEquals(3, third.getScene().get("undoCount").asInt());
        assertEquals(patch, service.undo("tenant", "owner", "park", version(3)).getScene().get("patch"));
        assertEquals(first.getScene().get("patch"), service.undo("tenant", "owner", "park", version(4)).getScene().get("patch"));
        SavedTemplateScene original = service.undo("tenant", "owner", "park", version(5));
        assertFalse(original.isCustomized());
        assertEquals(6, original.getRevision());
        assertEquals("", original.getPrompt());
        assertTrue(original.getScene().path("patch").isNull());
        assertEquals("undo", original.getScene().at("/log/5/kind").asText());
        assertEquals(0, stored().at("/templates/park/undo").size());
        assertEquals(original, service.latest("tenant", "owner", "park"));
        expectCode(400, () -> service.undo("tenant", "owner", "park", version(6)));
    }

    @Test
    void validatesAgainstPriorEditsAndKeepsGeneratedIdsUniqueAcrossTurns() {
        JsonNode first = generate(0, ADD, REMOVE).getScene().at("/patch/ops/0/entity/id");
        JsonNode second = generate(1, ADD).getScene().at("/patch/ops/2/entity/id");
        assertFalse(first.equals(second));
        JsonNode scene = generate(2, "{'op':'remove_entity','id':'" + first.asText() + "'}",
            "{'op':'remove_entity','id':'" + second.asText() + "'}").getScene();
        assertEquals(1, scene.path("lastOpsCount").asInt());
        assertEquals(first, scene.at("/patch/ops/3/id"));
    }

    @Test
    void resetClearsOnlyOneEntryAndKeepsItsRevisionEvenAfterReload() throws Exception {
        assertEquals(0, service.reset("tenant", "owner", "park", version(0)).getRevision());
        generate(0, NIGHT);
        generate(1, DAY);
        outputs.add(turn(ADD));
        service.generate("tenant", "owner", "farm", request(0), previews::add);
        JsonNode farm = stored().at("/templates/farm");
        expectCode(409, () -> service.reset("tenant", "owner", "park", version(1)));
        SavedTemplateScene reset = service.reset("tenant", "owner", "park", version(2));
        assertEquals(3, reset.getRevision());
        assertFalse(reset.isCustomized());
        assertNull(reset.getScene());
        assertEquals("", reset.getPrompt());
        assertEquals(reset, service.latest("tenant", "owner", "park"));
        JsonNode entry = stored().at("/templates/park");
        assertTrue(entry.get("patch").isNull());
        assertTrue(entry.get("log").isEmpty());
        assertTrue(entry.get("undo").isEmpty());
        assertEquals("", entry.get("title").asText());
        assertEquals("", entry.get("summary").asText());
        assertEquals(farm, stored().at("/templates/farm"));
        expectCode(409, () -> service.undo("tenant", "owner", "park", version(2)));
        expectCode(409, () -> service.generate("tenant", "owner", "park", request(2), previews::add));
        assertEquals(reset, service.reset("tenant", "owner", "park", version(3)));
        assertEquals(4, rowRevision());
    }

    @Test
    void detectsCompetingInsertAndUpdateEvenWhenAnotherTemplateWasEdited() {
        for (int revision = 0; revision < 2; revision++) {
            GenerateTemplateRequest competing = request(revision);
            outputs.add(turn(DAY));
            outputs.add(turn(NIGHT));
            expectCode(409, () -> service.generate("tenant", "owner", "park", request(0), event -> {
                if (event.get("chars").asInt() == turn(DAY).length()) {
                    service.generate("tenant", "owner", "farm", competing, previews::add);
                }
            }));
            assertEquals(0, service.latest("tenant", "owner", "park").getRevision());
            assertEquals(revision + 1, service.latest("tenant", "owner", "farm").getRevision());
        }
    }

    @Test
    void boundsTheLogUndoAndCumulativePatchWithoutRecursiveHistory() throws Exception {
        String road = "{'op':'add_road','road':{'x1':0,'z1':0,'x2':20,'z2':40,'w':6}}";
        generate(0, ADD, REMOVE, NIGHT);
        for (int revision = 1; revision < 32; revision++) generate(revision, road, road, road, road);
        JsonNode entry = stored().at("/templates/park");
        assertEquals(120, entry.at("/patch/ops").size());
        assertEquals("add_entity", entry.at("/patch/ops/0/op").asText());
        assertEquals("remove_entity", entry.at("/patch/ops/1/op").asText());
        assertEquals("night", entry.at("/patch/stylePreset").asText());
        assertEquals(30, entry.path("log").size());
        assertEquals(8, entry.path("undo").size());
        for (JsonNode prior : entry.path("undo")) {
            assertFalse(prior.has("log"));
            assertFalse(prior.has("undo"));
        }
    }

    @Test
    void checksTemplateIdPromptSnapshotBytesAndModelAuthorizationBeforeCallingModel() {
        assertEquals("default-model", service.models().getDefaultModel());
        assertEquals(2, service.models().getModels().size());
        expectCode(400, () -> service.latest("tenant", "owner", "../park"));
        GenerateTemplateRequest request = request(0);
        request.setPrompt(" ");
        expectCode(400, () -> service.generate("tenant", "owner", "park", request, previews::add));
        request.setPrompt(String.join("", Collections.nCopies(2001, "字")));
        expectCode(400, () -> service.generate("tenant", "owner", "park", request, previews::add));
        request.setPrompt("修改");
        request.setTemplateSnapshot(json.createObjectNode());
        expectCode(400, () -> service.generate("tenant", "owner", "park", request, previews::add));
        request.setTemplateSnapshot(json.createObjectNode().put("name", String.join("", Collections.nCopies(32768, "字"))));
        expectCode(400, () -> service.generate("tenant", "owner", "park", request, previews::add));
        request.setTemplateSnapshot(snapshot);
        request.setModel("forbidden");
        expectCode(422, () -> service.generate("tenant", "owner", "park", request, previews::add));
        assertTrue(inputs.isEmpty());
        request.setModel("other-model");
        outputs.add(turn(DAY));
        assertEquals("other-model", service.generate("tenant", "owner", "park", request, previews::add)
            .getScene().get("generatedWith").asText());
    }

    @Test
    void streamsProgressAndSavedValueOrConflictWithTrustedIdentity() throws Exception {
        SaTokenContext original = SaManager.getSaTokenContext();
        String priorTenant = TenantContextHolder.getTenantId();
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        SaStorageForServlet storage = new SaStorageForServlet(request);
        storage.set(LoginHelper.USER_KEY, "owner");
        try {
            SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
            SaTokenContextForThreadLocalStorage.setBox(new SaRequestForServlet(request), new SaResponseForServlet(response), storage);
            TenantContextHolder.setTenantId("tenant");
            ProBimTemplateAssistantController controller = new ProBimTemplateAssistantController(service, json);
            outputs.add(turn(NIGHT));
            controller.generate("park", request(0), response);
            assertTrue(response.getHeader("Cache-Control").contains("no-store"));
            assertTrue(response.getContentType().startsWith("application/x-ndjson"));
            String[] events = response.getContentAsString().trim().split("\n");
            assertEquals("started", json.readTree(events[0]).path("type").asText());
            assertEquals("preview", json.readTree(events[1]).path("type").asText());
            assertEquals("patch", json.readTree(events[1]).at("/scene/edit").asText());
            JsonNode terminal = json.readTree(events[events.length - 1]);
            assertEquals("saved", terminal.path("type").asText());
            assertEquals("night", terminal.at("/value/scene/patch/stylePreset").asText());
            assertEquals(1, service.latest("tenant", "owner", "park").getRevision());
            MockHttpServletResponse stale = new MockHttpServletResponse();
            controller.generate("park", request(0), stale);
            JsonNode error = json.readTree(stale.getContentAsString().trim().split("\n")[1]);
            assertEquals("error", error.path("type").asText());
            assertEquals(409, error.path("code").intValue());
        } finally {
            if (priorTenant == null) TenantContextHolder.clear();
            else TenantContextHolder.setTenantId(priorTenant);
            SaTokenContextForThreadLocalStorage.clearBox();
            SaManager.setSaTokenContext(original);
        }
    }
}
