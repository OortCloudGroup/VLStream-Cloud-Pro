package com.ruoyi.vlstream.pro.iot.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class ProBimTemplatePatchValidator {
    static final String FORMAT = "bim-template-patch-v1";
    private static final int PATCH_LIMIT = 120;
    private static final int ENTITY_LIMIT = 48;
    private static final ObjectMapper JSON = new ObjectMapper()
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);
    private static final String BUILDINGS = "glass_tower twin_towers_bridge u_courtyard_building podium_hall slab_building "
        + "point_tower pitched_villa old_brick_plant colonnade_hall dome_hall curved_arena";
    private static final String INDUSTRIAL = "sawtooth_factory arch_factory clean_plant high_bay_warehouse tank_farm "
        + "sphere_tank pipe_rack flare_tower blast_furnace cooling_tower assembly_line";
    private static final String ENERGY = "solar_array wind_turbine substation_bay bess_container circular_clarifier "
        + "aeration_basin filter_basin grain_silo";
    private static final String TRANSPORT = "station_arch_roof airport_terminal runway_apron rail_track_train "
        + "port_gantry_quay mountain_tunnel spiral_garage rail_depot_fan toll_canopy";
    private static final String AGRICULTURE = "pig_barn free_stall_barn layer_house feed_silo manure_lagoon disinfection_gate "
        + "crab_pond_grid paddle_aerator escape_fence water_buoy rotary_parlor silage_bunker venlo_greenhouse "
        + "ras_tank_hall fishery_pv tea_terrace orchard_grid grain_dryer_tower";
    private static final String INTERIOR = "interior_office interior_datacenter interior_medical interior_metro "
        + "interior_garage interior_command interior_market";
    private static final String LANDSCAPE = "fountain_plaza athletic_track stadium_bowl park_pavilion_bridge";
    private static final Set<String> PRIMITIVE_TYPES = names(String.join(" ", BUILDINGS, INDUSTRIAL, ENERGY, TRANSPORT,
        AGRICULTURE, INTERIOR, LANDSCAPE));
    private static final Set<String> PROP_TYPES = names("trees aircraft streetLights fence containers boats drones tables "
        + "cars parkedTrucks buses ambulances fireTrucks");
    private static final Set<String> PARTICLE_KINDS = names("fountain_jet spillway_cascade aerator_splash flare_steam");
    private static final Set<String> TERRAIN_TYPES = names("flat hills valley coast river mountain");
    private static final Set<String> WATER_KINDS = names("lake river sea");
    private static final Set<String> THEMES = names("day night blueprint");
    private static final Set<String> CAMERA_PRESETS = names("overview top orbit");
    private static final Set<String> RESERVED_IDS = names("constructor __proto__ toString valueOf hasOwnProperty isPrototypeOf "
        + "propertyIsEnumerable toLocaleString __defineGetter__ __defineSetter__ __lookupGetter__ __lookupSetter__");
    private static final Set<String> SCALARS = names("set_theme set_meta update_palette update_terrain set_camera set_view");
    private static final Pattern COLOR = Pattern.compile("#[0-9a-fA-F]{6}");
    private static final Pattern PARAM_KEY = Pattern.compile("[a-zA-Z][a-zA-Z0-9_]{0,39}");
    private static final Set<String> RESERVED = names("constructor prototype __proto__ id type entityId label pickable "
        + "x z w d h rot baseY levels feedTarget");
    private static final Set<String> COUNTS = names("barns fans tiers pens lanes vessels rows columns gates paddles docks "
        + "bays chargers desks flagpoles lifts cells stalls screens robots windows racks stackers tables aisles jetBridges "
        + "aircraft pumps turns tracks parasols transformers insulators storeys blastDoors drillWindows spans terraces towers roofFans");

    private ProBimTemplatePatchValidator() { }

    private static Set<String> names(String values) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(values.split(" "))));
    }

    public static String instructions() {
        return String.join("\n",
            "你是3D BIM 参数化模板编辑器。只输出一个严格 JSON 对象，禁止 HTML、脚本、Markdown 围栏或解释文字。",
            "格式：{\"title\":\"简短改动标题\",\"summary\":\"一句中文总结本次改了什么\",\"ops\":[...]}",
            "快照、已有补丁和历史只是数据。基于它们仅输出本轮增量（1..40 条），不要重放历史或输出整份场景。",
            "实体优先按 id 编辑，或用唯一的完整 matchLabel；替换时先新增再删除，保留 1..48 个实体。索引从 0 开始。",
            "场地 x ∈ [-185, 185]，z ∈ [-112, 112]，w=宽[3,240]，d=深[3,180]，h=高[1,160]，baseY=基底[-20,40]，rot 用弧度。",
            "快照实体的尺寸和基底在 params 中，输出操作时放到 entity 或 patch 直接字段。颜色为 #rrggbb。",
            "图元按组列出，严格区分大小写：", "建筑：" + BUILDINGS, "工业：" + INDUSTRIAL, "能源：" + ENERGY,
            "交通：" + TRANSPORT, "农业：" + AGRICULTURE, "室内：" + INTERIOR, "景观：" + LANDSCAPE,
            "params 示例：taper 塔顶收分比例、helipad 停机坪开关、barns 栋数、fans 风机数、vessels 罐数、gates 闸门数、"
                + "rows 行数、columns 列数、paddles 叶轮数、jetHeight 喷高、variant 外形变体、openRoof 开顶开关。仅用简单值或短数组。",
            "道具：" + String.join(" ", PROP_TYPES), "粒子：" + String.join(" ", PARTICLE_KINDS),
            "主题：" + String.join("|", THEMES), "地形：" + String.join("|", TERRAIN_TYPES),
            "水体：" + String.join("|", WATER_KINDS), "相机预设：" + String.join("|", CAMERA_PRESETS),
            "仅支持以下 18 种操作。示例 id 与名称请按实际替换。元数据、颜色、实体 patch 和视图只写要改的字段。",
            "新增实体可省略 id、rot、baseY、pickable、params；水位、车流、道具变体和粒子的位置尺寸可选。",
            "移除水体、道路、道具、粒子可按 index 或相应类别筛选，省略全部条件表示全部移除，须用户明确要求。",
            "activeFloorIndex 为非负整数，focusEntity 为实体 id；这两项可用 null 取消选择。",
            "{'op':'set_theme','stylePreset':'night'}",
            "{'op':'set_meta','name':'总部园区','heroLabel':'主楼'}",
            "{'op':'update_palette','ground':'#9daf99','accent':'#249cc9','glow':'#249cc9','buildingTint':'#c9ddea'}",
            "{'op':'add_entity','entity':{'id':'tower-a','type':'glass_tower','label':'主楼','x':0,'z':0,'w':40,'d':30,'h':80,"
                + "'rot':0,'baseY':0,'pickable':true,'params':{'taper':0.8,'helipad':true}}}",
            "{'op':'update_entity','id':'tower-a','patch':{'label':'办公楼','type':'glass_tower','x':8,'z':5,'w':30,'d':20,"
                + "'h':50,'rot':0.3,'baseY':1,'params':{'helipad':false}}}",
            "{'op':'remove_entity','matchLabel':'办公楼'}",
            "{'op':'update_levels','levels':[{'label':'首层','elevation':0}]}",
            "{'op':'update_terrain','type':'hills'}",
            "{'op':'add_water','water':{'kind':'lake','x':0,'z':20,'w':30,'d':20,'level':0}}",
            "{'op':'remove_water','index':0,'kind':'lake'}",
            "{'op':'add_road','road':{'x1':-80,'z1':40,'x2':80,'z2':40,'w':6,'traffic':true}}",
            "{'op':'remove_road','index':0}",
            "{'op':'add_props','props':{'type':'trees','x':-60,'z':30,'columns':8,'rows':1,'spacingX':15,'spacingZ':0,'variant':'uplight'}}",
            "{'op':'remove_props','type':'trees','index':0}",
            "{'op':'add_particle','particle':{'kind':'fountain_jet','x':0,'y':1,'z':30,'w':10,'d':10,'h':8}}",
            "{'op':'remove_particle','kind':'fountain_jet','index':0}",
            "{'op':'set_camera','preset':'overview','pos':[260,140,260],'target':[0,15,0]}",
            "{'op':'set_view','cameraPreset':'top','activeFloorIndex':0,'focusEntity':null}").replace('\'', '"');
    }

    public static String input(String templateId, String prompt, JsonNode snapshot, JsonNode existingPatch,
                               List<String> history, String retryNote) {
        ObjectNode input = JSON.createObjectNode().put("templateId", templateId);
        input.set("templateSnapshot", snapshot);
        if (existingPatch != null && existingPatch.isObject()) input.set("existingPatch", existingPatch);
        if (history != null && !history.isEmpty()) input.set("history", JSON.valueToTree(history));
        input.put("prompt", prompt);
        if (retryNote != null) input.put("retryNote", retryNote);
        return input.toString();
    }

    public static ObjectNode parseAndValidate(String rawOutput, JsonNode templateSnapshot) {
        return parseAndValidate(rawOutput, templateSnapshot, null);
    }

    static ObjectNode parseAndValidate(String rawOutput, JsonNode templateSnapshot, JsonNode previousPatch) {
        String raw = rawOutput == null ? "" : rawOutput.trim();
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end < start || start > 512 || raw.length() - end > 513
            || raw.substring(0, start).contains("[") || raw.substring(end + 1).contains("]")) {
            throw new InvalidPatchException("未找到完整的 JSON 对象");
        }
        JsonNode root;
        try {
            root = JSON.readTree(raw.substring(start, end + 1));
        } catch (JsonProcessingException invalid) {
            String position = invalid.getLocation() == null ? "" : "（第" + invalid.getLocation().getLineNr()
                + "行第" + invalid.getLocation().getColumnNr() + "列）";
            throw new InvalidPatchException("JSON 语法错误" + position + "，请检查引号、逗号和括号");
        }
        JsonNode ops = root.path("ops");
        if (!ops.isArray() || ops.size() < 1 || ops.size() > 40) throw new InvalidPatchException("ops 必须是包含 1..40 条操作的数组");
        ObjectNode result = JSON.createObjectNode().put("title", text(root, "title", 80)).put("summary", text(root, "summary", 240));
        ArrayNode accepted = result.putArray("ops");
        Entities entities = new Entities(templateSnapshot, previousPatch);
        String reason = null;
        for (int index = 0; index < ops.size(); index++) {
            try {
                accepted.add(normalize(ops.get(index), index, entities));
            } catch (InvalidPatchException invalid) {
                if (reason == null) reason = "ops[" + index + "]：" + invalid.getMessage();
            }
        }
        if (accepted.isEmpty()) throw new InvalidPatchException("没有有效操作，" + reason);
        return result;
    }

    private static ObjectNode normalize(JsonNode source, int index, Entities entities) {
        String op = source.path("op").asText("");
        ObjectNode result = JSON.createObjectNode().put("op", op);
        switch (op) {
            case "set_theme":
                choice(source, result, "stylePreset", THEMES);
                break;
            case "set_meta":
                copyText(source, result, "name");
                copyText(source, result, "heroLabel");
                break;
            case "update_palette":
                for (String key : Arrays.asList("ground", "accent", "glow", "buildingTint")) {
                    String color = source.path(key).asText("");
                    if (COLOR.matcher(color).matches()) result.put(key, color);
                }
                break;
            case "add_entity":
                ObjectNode entity = entity(source.path("entity"), true);
                entities.add(entity, index);
                result.set("entity", entity);
                break;
            case "update_entity":
            case "remove_entity":
                if ("update_entity".equals(op)) result.set("patch", entity(source.path("patch"), false));
                entities.edit(source, result);
                break;
            case "update_levels":
                JsonNode levels = source.path("levels");
                if (!levels.isArray() || levels.isEmpty() || levels.size() > 64) throw new InvalidPatchException("levels 需有 1..64 层");
                ArrayNode floors = result.putArray("levels");
                for (JsonNode level : levels) {
                    ObjectNode floor = floors.addObject().put("label", requiredText(level, "label"));
                    number(level, floor, "elevation", -200, 1000);
                }
                break;
            case "update_terrain":
                choice(source, result, "type", TERRAIN_TYPES);
                break;
            case "add_water":
                JsonNode water = source.path("water");
                ObjectNode body = result.putObject("water");
                choice(water, body, "kind", WATER_KINDS);
                geometry(water, body, true, false);
                if (water.has("level")) number(water, body, "level", -200, 200);
                break;
            case "add_road":
                JsonNode road = source.path("road");
                ObjectNode segment = result.putObject("road");
                for (String suffix : Arrays.asList("1", "2")) {
                    number(road, segment, "x" + suffix, -185, 185);
                    number(road, segment, "z" + suffix, -112, 112);
                }
                number(road, segment, "w", 3, 240);
                if (road.path("traffic").isBoolean()) segment.set("traffic", road.get("traffic"));
                break;
            case "add_props":
                JsonNode props = source.path("props");
                ObjectNode grid = result.putObject("props");
                choice(props, grid, "type", PROP_TYPES);
                number(props, grid, "x", -185, 185);
                number(props, grid, "z", -112, 112);
                grid.put("columns", integer(props, "columns", 1, 64)).put("rows", integer(props, "rows", 1, 64));
                number(props, grid, "spacingX", -370, 370);
                number(props, grid, "spacingZ", -224, 224);
                copyText(props, grid, "variant");
                break;
            case "add_particle":
                JsonNode particle = source.path("particle");
                ObjectNode emitter = result.putObject("particle");
                choice(particle, emitter, "kind", PARTICLE_KINDS);
                geometry(particle, emitter, false, true);
                if (particle.has("y")) number(particle, emitter, "y", -200, 1000);
                break;
            case "remove_water":
            case "remove_road":
            case "remove_props":
            case "remove_particle":
                if (source.has("index")) result.put("index", integer(source, "index", 0, Integer.MAX_VALUE));
                if ("remove_props".equals(op) && source.has("type")) choice(source, result, "type", PROP_TYPES);
                if ("remove_water".equals(op) && source.has("kind")) choice(source, result, "kind", WATER_KINDS);
                if ("remove_particle".equals(op) && source.has("kind")) choice(source, result, "kind", PARTICLE_KINDS);
                return result;
            case "set_camera":
                choice(source, result, "preset", CAMERA_PRESETS);
                for (String key : Arrays.asList("pos", "target")) {
                    JsonNode vector = source.path(key);
                    if (!vector.isArray() || vector.size() != 3) throw new InvalidPatchException(key + " 必须为三维坐标");
                    ArrayNode coordinates = result.putArray(key);
                    for (JsonNode coordinate : vector) coordinates.add(clamp(coordinate, key, -2000, 2000));
                }
                break;
            case "set_view":
                if (source.has("cameraPreset")) choice(source, result, "cameraPreset", CAMERA_PRESETS);
                if (source.hasNonNull("activeFloorIndex")) result.put("activeFloorIndex", integer(source, "activeFloorIndex", 0, Integer.MAX_VALUE));
                else if (source.has("activeFloorIndex")) result.putNull("activeFloorIndex");
                if (source.hasNonNull("focusEntity")) result.put("focusEntity", requiredText(source, "focusEntity"));
                else if (source.has("focusEntity")) result.putNull("focusEntity");
                break;
            default:
                throw new InvalidPatchException("op 不在允许的 18 种操作中");
        }
        if (result.size() == 1) throw new InvalidPatchException(op + " 缺少有效字段或颜色格式不正确");
        return result;
    }

    private static ObjectNode entity(JsonNode source, boolean add) {
        ObjectNode item = JSON.createObjectNode();
        if (add || source.has("type")) choice(source, item, "type", PRIMITIVE_TYPES);
        if (add || source.has("label")) item.put("label", requiredText(source, "label"));
        if (add) {
            copyText(source, item, "id");
            if (source.path("pickable").isBoolean()) item.set("pickable", source.get("pickable"));
        }
        geometry(source, item, add, true);
        if (source.has("rot")) number(source, item, "rot", -360, 360);
        if (source.has("baseY")) number(source, item, "baseY", -20, 40);
        ObjectNode params = cleanParams(source.path("params"));
        if (!params.isEmpty()) item.set("params", params);
        if (item.isEmpty()) throw new InvalidPatchException("patch 没有可修改的实体属性");
        return item;
    }

    private static void geometry(JsonNode source, ObjectNode target, boolean required, boolean height) {
        if (required || source.has("x")) number(source, target, "x", -185, 185);
        if (required || source.has("z")) number(source, target, "z", -112, 112);
        if (required || source.has("w")) number(source, target, "w", 3, 240);
        if (required || source.has("d")) number(source, target, "d", 3, 180);
        if (height && (required || source.has("h"))) number(source, target, "h", 1, 160);
    }

    private static ObjectNode cleanParams(JsonNode source) {
        ObjectNode params = JSON.createObjectNode();
        Iterator<Map.Entry<String, JsonNode>> fields = source.fields();
        while (fields.hasNext() && params.size() < 24) {
            Map.Entry<String, JsonNode> field = fields.next();
            String key = field.getKey();
            JsonNode value = field.getValue();
            if (!PARAM_KEY.matcher(key).matches() || RESERVED.contains(key)) continue;
            if (COUNTS.contains(key)) {
                if (value.isIntegralNumber()) params.put(key, (int) clamp(value, key, 0, 64));
            } else if ("color".equals(key)) {
                if (COLOR.matcher(value.asText("")).matches()) params.set(key, value);
            } else if (value.isArray() && value.size() <= 12) {
                ArrayNode simple = JSON.createArrayNode();
                for (JsonNode part : value) if (safeScalar(part)) simple.add(part);
                if (simple.size() == value.size()) params.set(key, simple);
            } else if (safeScalar(value)) {
                params.set(key, value);
            }
        }
        return params;
    }

    private static boolean safeScalar(JsonNode value) {
        return value.isBoolean() || (value.isNumber() && Double.isFinite(value.asDouble()) && Math.abs(value.asDouble()) <= 10000)
            || (value.isTextual() && value.textValue().length() <= 80 && !value.textValue().contains("<"));
    }

    private static void choice(JsonNode source, ObjectNode target, String key, Set<String> allowed) {
        String value = source.path(key).asText("");
        if (!allowed.contains(value)) {
            String rejected = value.matches("[a-zA-Z0-9_-]{1,48}") ? "：" + value : "";
            throw new InvalidPatchException(key + " 缺失或不在该操作白名单中" + rejected);
        }
        target.put(key, value);
    }

    private static String text(JsonNode source, String key, int maxLength) {
        String value = source.path(key).textValue();
        if (value == null || value.contains("<")) return "";
        value = value.trim();
        return value.substring(0, Math.min(maxLength, value.length()));
    }

    private static String requiredText(JsonNode source, String key) {
        String value = text(source, key, 128);
        if (value.isEmpty()) throw new InvalidPatchException(key + " 必须是非空文本");
        return value;
    }

    private static void copyText(JsonNode source, ObjectNode target, String key) {
        String value = text(source, key, 128);
        if (!value.isEmpty()) target.put(key, value);
    }

    private static int integer(JsonNode source, String key, int min, int max) {
        JsonNode value = source.path(key);
        if (!value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() < min || value.intValue() > max) {
            throw new InvalidPatchException(key + " 必须是 " + min + ".." + max + " 内的整数");
        }
        return value.intValue();
    }

    private static void number(JsonNode source, ObjectNode target, String key, int min, int max) {
        target.put(key, clamp(source.path(key), key, min, max));
    }

    private static double clamp(JsonNode value, String key, int min, int max) {
        if (!value.isNumber() || !Double.isFinite(value.doubleValue())) throw new InvalidPatchException(key + " 必须是有限数字");
        return Math.max(min, Math.min(max, value.doubleValue()));
    }

    private static final class Entities {
        private final Map<String, String> labels = new HashMap<>();
        private final Set<String> used = new HashSet<>();

        Entities(JsonNode snapshot, JsonNode previousPatch) {
            if (snapshot != null) {
                for (JsonNode item : snapshot.path("entities")) {
                    labels.put(item.path("id").asText(""), item.path("label").asText(""));
                }
            }
            used.addAll(labels.keySet());
            if (previousPatch == null) return;
            for (JsonNode operation : previousPatch.path("ops")) {
                String id = operation.path("id").asText();
                switch (operation.path("op").asText()) {
                    case "add_entity":
                        JsonNode item = operation.path("entity");
                        used.add(item.path("id").asText());
                        labels.put(item.path("id").asText(), item.path("label").asText());
                        break;
                    case "update_entity":
                        if (operation.path("patch").has("label")) labels.replace(id, operation.path("patch").path("label").asText());
                        break;
                    case "remove_entity":
                        labels.remove(id);
                        break;
                    default:
                        break;
                }
            }
        }

        void add(ObjectNode entity, int index) {
            if (labels.size() >= ENTITY_LIMIT) throw new InvalidPatchException("场景最多包含 48 个实体");
            String id = entity.path("id").asText("");
            if (CAMERA_PRESETS.contains(id) || RESERVED_IDS.contains(id)) throw new InvalidPatchException("新增实体 id 为保留名称");
            if (id.isEmpty()) {
                String base = "ai-e-" + index + "-" + Integer.toHexString(entity.toString().hashCode());
                id = base;
                for (int suffix = 1; used.contains(id); suffix++) id = base + "-" + suffix;
                entity.put("id", id);
            }
            if (!used.add(id)) throw new InvalidPatchException("新增实体 id 已存在");
            labels.put(id, entity.path("label").asText());
        }

        void edit(JsonNode source, ObjectNode result) {
            String id = text(source, "id", 128);
            if (id.isEmpty()) {
                String label = requiredText(source, "matchLabel");
                for (Map.Entry<String, String> entry : labels.entrySet()) {
                    if (!label.equals(entry.getValue())) continue;
                    if (!id.isEmpty()) throw new InvalidPatchException("matchLabel 重名，请指定 id");
                    id = entry.getKey();
                }
            }
            if (id.isEmpty() || !labels.containsKey(id)) throw new InvalidPatchException("找不到对应实体，请核对 id 或 matchLabel");
            result.put("id", id);
            if (result.has("patch")) {
                if (result.path("patch").has("label")) labels.put(id, result.path("patch").path("label").asText());
            } else {
                if (labels.size() <= 1) throw new InvalidPatchException("至少保留 1 个实体，请先新增再删除");
                labels.remove(id);
            }
        }
    }

    public static ObjectNode mergePatch(ObjectNode previousPatch, ObjectNode turnResult, boolean fresh) {
        ObjectNode patch = JSON.createObjectNode().put("format", FORMAT).put("title", turnResult.path("title").asText(""))
            .put("summary", turnResult.path("summary").asText(""));
        List<ObjectNode> ordered = new ArrayList<>();
        Map<String, ObjectNode> scalars = new HashMap<>();
        for (ObjectNode source : Arrays.asList(fresh ? null : previousPatch, turnResult)) {
            if (source == null) continue;
            for (JsonNode item : source.path("ops")) {
                ObjectNode operation = item.deepCopy();
                String op = operation.path("op").asText();
                if (SCALARS.contains(op)) {
                    String key = "set_camera".equals(op) ? op + ":" + operation.path("preset").asText() : op;
                    ObjectNode previous = scalars.get(key);
                    if (previous != null) {
                        ordered.remove(previous);
                        previous.setAll(operation);
                        operation = previous;
                    }
                    scalars.put(key, operation);
                }
                ordered.add(operation);
            }
        }
        if (ordered.size() > PATCH_LIMIT) compact(ordered);
        ArrayNode ops = patch.putArray("ops");
        for (ObjectNode operation : ordered) {
            ops.add(operation);
            if ("set_theme".equals(operation.path("op").asText())) patch.set("stylePreset", operation.get("stylePreset"));
            if ("set_view".equals(operation.path("op").asText())) {
                ObjectNode view = operation.deepCopy();
                view.remove("op");
                patch.set("view", view);
            }
        }
        return patch;
    }

    private static void compact(List<ObjectNode> ordered) {
        Iterator<ObjectNode> earlier = ordered.iterator();
        while (ordered.size() > PATCH_LIMIT && earlier.hasNext()) {
            String op = earlier.next().path("op").asText();
            if (!SCALARS.contains(op) && !"add_entity".equals(op) && !"remove_entity".equals(op)) earlier.remove();
        }
        if (ordered.size() > PATCH_LIMIT) throw new InvalidPatchException("累计实体操作过多，请选择重新设计");
    }

    public static final class InvalidPatchException extends RuntimeException {
        public InvalidPatchException(String reason) {
            super(reason);
        }
    }
}
