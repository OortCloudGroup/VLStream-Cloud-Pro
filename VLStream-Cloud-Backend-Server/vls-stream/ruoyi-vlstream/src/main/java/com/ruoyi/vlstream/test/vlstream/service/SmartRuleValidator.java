package com.ruoyi.vlstream.test.vlstream.service;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONNull;
import cn.hutool.json.JSONObject;
import org.apache.commons.lang3.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Strict stateless validator for VLS-Protocol 1.14 / §4.11 smartRule payloads.
 */
public final class SmartRuleValidator {
    public static final int MAX_RULES = 24;
    public static final int MAX_ENABLED_RULES = 8;
    public static final int MAX_CONCURRENT_MODELS = 2;
    public static final int MAX_REVISION = 1_000_000_000;

    private static final Pattern IDENTIFIER_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");
    private static final Pattern DATE_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern TIME_PATTERN = Pattern.compile("^(?:[01]\\d|2[0-3]):[0-5]\\d$");

    private static final Set<String> RULE_KEYS = setOf(
        "id", "name", "event_type", "model_id", "enabled", "parameters", "schedule_time", "linkage_mode");

    private static final Set<String> PARAM_REQUIRED_KEYS = setOf(
        "abnormal_audio_input", "sound_intensity_rises_steeply", "sound_intensity_drops_sharply",
        "sensitivity1", "sensitivity2", "sound_intensity_threshold",
        "confidence", "duration_seconds", "direction");

    private static final Set<String> PARAM_OPTIONAL_KEYS = setOf(
        "geometry", "class_ids", "class_names", "cooldown_seconds", "motion_area_percent",
        "count_threshold", "counting_mode", "flow_shape", "entry_edge", "exit_edge",
        "low_level_enabled", "low_level_dbfs", "low_level_seconds");

    private static final Set<String> SCHEDULE_KEYS = setOf("frequency", "anchor_date", "time_periods");
    private static final Set<String> LINKAGE_KEYS = setOf(
        "email_linkage", "upload_center", "alarm_output", "recording", "storage");
    private static final Set<String> GEOMETRY_KEYS = setOf("points");
    private static final Set<String> POINT_KEYS = setOf("x", "y");
    private static final Set<String> SEGMENT_KEYS = setOf("start", "end");
    private static final Set<String> INTERVAL_KEYS = setOf("interval");
    private static final Set<String> WEEKDAY_KEYS = setOf("weekday");
    private static final Set<String> DAY_KEYS = setOf("day");

    private static final Set<String> ALL_EVENT_TYPES = setOf(
        "audio_anomaly_detection",
        "motion_detection", "video_occlusion",
        "object_left", "object_taken", "object_guard", "new_clutter",
        "region_intrusion", "line_crossing", "region_enter", "region_leave", "passenger_flow",
        "post_absence", "over_occupancy", "under_occupancy", "illegal_parking",
        "person_dwell", "loitering", "crowd_gathering", "crowd_density", "running",
        "face_detection", "no_helmet", "no_mask", "fire", "smoke",
        "no_reflective_vest", "no_safety_belt", "no_uniform", "no_gloves",
        "smoking", "phone_call", "phone_use", "fall", "sleeping", "weapon", "fighting",
        "no_chef_uniform", "no_chef_hat", "no_chef_mask", "bin_open", "rodent", "empty_plate",
        "ebike_in_lift", "fire_equipment", "clutter", "liquid_leak",
        "unattended_hot_work",
        "structured_detection", "face_recognition"
    );

    private static final Set<String> DRAFT_ONLY_TYPES = setOf("structured_detection", "face_recognition");

    private static final Set<String> STATIC_OBJECT_TYPES = setOf(
        "object_left", "object_taken", "object_guard", "new_clutter");

    private static final Set<String> MODEL_FREE_VIDEO_TYPES = setOf(
        "motion_detection", "video_occlusion");

    private static final Set<String> PERSON_VEHICLE_TYPES = setOf(
        "region_intrusion", "line_crossing", "region_enter", "region_leave", "passenger_flow",
        "post_absence", "over_occupancy", "under_occupancy", "illegal_parking",
        "person_dwell", "loitering", "crowd_gathering", "crowd_density", "running");

    private static final Set<String> PERSON_ONLY_SIX_CLASS_TYPES = setOf(
        "post_absence", "over_occupancy", "under_occupancy",
        "person_dwell", "loitering", "crowd_gathering", "crowd_density", "running");

    private static final Set<String> OCCUPANCY_TYPES = setOf("over_occupancy", "under_occupancy");

    private static final Set<String> CENTER_POINT_SINGLE_CLASS_TYPES = setOf(
        "face_detection", "no_helmet", "no_mask", "fire", "smoke",
        "no_reflective_vest", "no_safety_belt", "no_uniform", "no_gloves",
        "smoking", "phone_call", "phone_use", "fall", "sleeping", "weapon", "fighting",
        "no_chef_uniform", "no_chef_hat", "no_chef_mask", "bin_open", "rodent", "empty_plate",
        "ebike_in_lift", "fire_equipment", "clutter", "liquid_leak");

    private static final Set<String> DURATION_MIN_ONE_TYPES;
    private static final List<String> PERSON_VEHICLE_CLASSES = Collections.unmodifiableList(
        Arrays.asList("人员", "自行车", "汽车", "摩托车", "公交车", "卡车"));
    private static final List<String> PERSON_VEHICLE_ENGLISH = Collections.unmodifiableList(
        Arrays.asList("person", "bicycle", "car", "motorcycle", "bus", "truck"));

    private static final Map<String, Set<String>> BUILTIN_MODEL_EVENTS;
    private static final Map<String, Map<String, BuiltinClassSpec>> BUILTIN_MODEL_CLASSES;
    private static final Map<String, Set<String>> EVENT_CLASS_WHITELIST;
    private static final Set<String> PERSON_ALIASES = lowerSetOf("person", "worker", "people", "人员");
    private static final Set<String> FIRE_SPARK_ALIASES = lowerSetOf(
        "fire_spark", "fire", "flame", "spark", "welding_spark", "hot_work", "火焰火花", "火焰");
    private static final Set<String> AUTO_BINDABLE_EVENTS;

    static {
        Set<String> minOne = new HashSet<>();
        minOne.addAll(MODEL_FREE_VIDEO_TYPES);
        minOne.addAll(STATIC_OBJECT_TYPES);
        minOne.addAll(Arrays.asList(
            "post_absence", "over_occupancy", "under_occupancy", "illegal_parking",
            "person_dwell", "loitering", "crowd_gathering", "crowd_density", "running",
            "unattended_hot_work"));
        minOne.addAll(CENTER_POINT_SINGLE_CLASS_TYPES);
        DURATION_MIN_ONE_TYPES = Collections.unmodifiableSet(minOne);

        Map<String, Set<String>> modelEvents = new HashMap<>();
        modelEvents.put("builtin-face-detection", setOf("face_detection"));
        modelEvents.put("builtin-helmet-detection", setOf("no_helmet"));
        modelEvents.put("builtin-mask-detection", setOf("no_mask"));
        modelEvents.put("builtin-person-vehicle-6cls", PERSON_VEHICLE_TYPES);
        modelEvents.put("builtin-fire-smoke", setOf("fire", "smoke"));
        modelEvents.put("builtin-ppe-suite", setOf(
            "no_helmet", "no_reflective_vest", "no_safety_belt", "no_uniform", "no_gloves"));
        modelEvents.put("builtin-behavior-suite", setOf(
            "smoking", "phone_call", "phone_use", "fall", "sleeping", "weapon", "fighting"));
        modelEvents.put("builtin-kitchen-suite", setOf(
            "no_chef_uniform", "no_chef_hat", "no_chef_mask", "bin_open", "rodent", "empty_plate",
            "no_mask", "no_gloves"));
        modelEvents.put("builtin-facility-safety", setOf(
            "ebike_in_lift", "fire_equipment", "clutter", "liquid_leak", "unattended_hot_work"));
        BUILTIN_MODEL_EVENTS = Collections.unmodifiableMap(modelEvents);

        Map<String, Map<String, BuiltinClassSpec>> classes = new HashMap<>();
        classes.put("builtin-face-detection", singleMap("face_detection", 0, "人脸"));
        classes.put("builtin-helmet-detection", singleMap("no_helmet", 1, "未戴安全帽"));
        classes.put("builtin-mask-detection", singleMap("no_mask", 1, "未佩戴口罩"));

        Map<String, BuiltinClassSpec> fireSmoke = new HashMap<>();
        fireSmoke.put("fire", new BuiltinClassSpec(new int[]{0}, new String[]{"火焰"}));
        fireSmoke.put("smoke", new BuiltinClassSpec(new int[]{1}, new String[]{"烟雾"}));
        classes.put("builtin-fire-smoke", fireSmoke);

        Map<String, BuiltinClassSpec> ppe = new HashMap<>();
        ppe.put("no_helmet", new BuiltinClassSpec(new int[]{1}, new String[]{"未戴安全帽"}));
        ppe.put("no_reflective_vest", new BuiltinClassSpec(new int[]{3}, new String[]{"未穿反光衣"}));
        ppe.put("no_safety_belt", new BuiltinClassSpec(new int[]{5}, new String[]{"未系安全带"}));
        ppe.put("no_uniform", new BuiltinClassSpec(new int[]{7}, new String[]{"未穿工服"}));
        ppe.put("no_gloves", new BuiltinClassSpec(new int[]{9}, new String[]{"未戴手套"}));
        classes.put("builtin-ppe-suite", ppe);

        Map<String, BuiltinClassSpec> behavior = new HashMap<>();
        behavior.put("smoking", new BuiltinClassSpec(new int[]{0}, new String[]{"抽烟"}));
        behavior.put("phone_call", new BuiltinClassSpec(new int[]{1}, new String[]{"接打电话"}));
        behavior.put("phone_use", new BuiltinClassSpec(new int[]{2}, new String[]{"看手机"}));
        behavior.put("fall", new BuiltinClassSpec(new int[]{3}, new String[]{"摔倒"}));
        behavior.put("sleeping", new BuiltinClassSpec(new int[]{4}, new String[]{"睡岗"}));
        behavior.put("weapon", new BuiltinClassSpec(new int[]{5}, new String[]{"持械"}));
        behavior.put("fighting", new BuiltinClassSpec(new int[]{6}, new String[]{"扭打"}));
        classes.put("builtin-behavior-suite", behavior);

        Map<String, BuiltinClassSpec> kitchen = new HashMap<>();
        kitchen.put("no_chef_uniform", new BuiltinClassSpec(new int[]{1}, new String[]{"未穿厨师服"}));
        kitchen.put("no_chef_hat", new BuiltinClassSpec(new int[]{3}, new String[]{"未戴厨师帽"}));
        kitchen.put("no_chef_mask", new BuiltinClassSpec(new int[]{5}, new String[]{"未戴厨师口罩"}));
        kitchen.put("no_mask", new BuiltinClassSpec(new int[]{5}, new String[]{"未戴厨师口罩"}));
        kitchen.put("no_gloves", new BuiltinClassSpec(new int[]{7}, new String[]{"未戴手套"}));
        kitchen.put("bin_open", new BuiltinClassSpec(new int[]{8}, new String[]{"垃圾桶未盖"}));
        kitchen.put("rodent", new BuiltinClassSpec(new int[]{9}, new String[]{"老鼠"}));
        kitchen.put("empty_plate", new BuiltinClassSpec(new int[]{10}, new String[]{"空盘"}));
        classes.put("builtin-kitchen-suite", kitchen);

        Map<String, BuiltinClassSpec> facility = new HashMap<>();
        facility.put("ebike_in_lift", new BuiltinClassSpec(new int[]{0}, new String[]{"电动车"}));
        facility.put("fire_equipment", new BuiltinClassSpec(new int[]{1}, new String[]{"消防设施"}));
        facility.put("clutter", new BuiltinClassSpec(new int[]{2}, new String[]{"杂物堆放"}));
        facility.put("liquid_leak", new BuiltinClassSpec(new int[]{3}, new String[]{"液体泄漏"}));
        facility.put("unattended_hot_work", new BuiltinClassSpec(new int[]{4, 5}, new String[]{"火焰火花", "人员"}));
        classes.put("builtin-facility-safety", facility);
        BUILTIN_MODEL_CLASSES = Collections.unmodifiableMap(classes);

        Set<String> autoBind = new HashSet<>();
        for (Set<String> evs : modelEvents.values()) {
            autoBind.addAll(evs);
        }
        AUTO_BINDABLE_EVENTS = Collections.unmodifiableSet(autoBind);

        Map<String, Set<String>> whitelist = new HashMap<>();
        whitelist.put("face_detection", lowerSetOf("face", "人脸"));
        whitelist.put("no_helmet", lowerSetOf("NO-Hardhat", "no-hardhat", "no_helmet", "未戴安全帽", "未佩戴安全帽"));
        whitelist.put("no_mask", lowerSetOf(
            "Tidak_Bermasker", "without_mask", "no_mask", "NO-Mask", "no-mask", "no_chef_mask",
            "未佩戴口罩", "未戴口罩", "未戴厨师口罩"));
        whitelist.put("fire", lowerSetOf("fire", "flame", "火焰"));
        whitelist.put("smoke", lowerSetOf("smoke", "烟雾"));
        whitelist.put("no_reflective_vest", lowerSetOf(
            "no_reflective_vest", "NO-Safety Vest", "no_vest", "no-vest", "未穿反光衣", "未佩戴反光衣"));
        whitelist.put("no_safety_belt", lowerSetOf(
            "no_safety_belt", "no_harness", "no-harness", "未系安全带", "未佩戴安全带"));
        whitelist.put("no_uniform", lowerSetOf("no_uniform", "no_workwear", "no-uniform", "未穿工服"));
        whitelist.put("no_gloves", lowerSetOf("no_gloves", "NO-Gloves", "no-gloves", "未戴手套"));
        whitelist.put("smoking", lowerSetOf("smoking", "cigarette", "抽烟"));
        whitelist.put("phone_call", lowerSetOf("phone_call", "calling", "接打电话"));
        whitelist.put("phone_use", lowerSetOf("phone_use", "playing_phone", "using_phone", "看手机"));
        whitelist.put("fall", lowerSetOf("fall", "falling", "fallen", "摔倒"));
        whitelist.put("sleeping", lowerSetOf("sleeping", "sleep", "睡岗"));
        whitelist.put("weapon", lowerSetOf("weapon", "knife", "gun", "持械"));
        whitelist.put("fighting", lowerSetOf("fighting", "fight", "扭打"));
        whitelist.put("no_chef_uniform", lowerSetOf("no_chef_uniform", "未穿厨师服"));
        whitelist.put("no_chef_hat", lowerSetOf("no_chef_hat", "未戴厨师帽"));
        whitelist.put("no_chef_mask", lowerSetOf(
            "no_chef_mask", "no_mask", "without_mask", "未戴厨师口罩", "未佩戴口罩", "未戴口罩"));
        whitelist.put("bin_open", lowerSetOf("bin_open", "open_bin", "trash_bin_open", "垃圾桶未盖"));
        whitelist.put("rodent", lowerSetOf("rodent", "rat", "mouse", "老鼠"));
        whitelist.put("empty_plate", lowerSetOf("empty_plate", "clean_plate", "空盘"));
        whitelist.put("ebike_in_lift", lowerSetOf("ebike", "electric_bicycle", "scooter", "motorcycle", "电动车"));
        whitelist.put("fire_equipment", lowerSetOf("fire_equipment", "fire_extinguisher", "hydrant", "消防设施"));
        whitelist.put("clutter", lowerSetOf("clutter", "debris", "trash_pile", "杂物堆放"));
        whitelist.put("liquid_leak", lowerSetOf("liquid_leak", "water_leak", "spill", "puddle", "液体泄漏"));
        EVENT_CLASS_WHITELIST = Collections.unmodifiableMap(whitelist);
    }

    private SmartRuleValidator() {
    }

    public static void validateSetConfig(Integer revision, JSONArray rules) {
        if (revision == null || revision < 0) {
            throw SmartRuleProtocolException.validation(400, 4001, "setConfig 必须携带非负整数 revision");
        }
        if (revision >= MAX_REVISION) {
            throw SmartRuleProtocolException.validation(409, 4091, "设备配置 revision 已达上限 1000000000");
        }
        if (rules == null) {
            throw SmartRuleProtocolException.validation(400, 4001, "setConfig 必须携带 rules 数组");
        }
        if (rules.size() > MAX_RULES) {
            throw SmartRuleProtocolException.validation(400, 4003, "单设备最多保存 24 条规则");
        }

        Set<String> seenIds = new HashSet<>();
        Set<String> activeModels = new HashSet<>();
        int enabledCount = 0;

        for (int i = 0; i < rules.size(); i++) {
            Object rawRule = rules.get(i);
            if (!(rawRule instanceof JSONObject)) {
                throw SmartRuleProtocolException.validation(400, 4001, "第 " + (i + 1) + " 条规则不是对象");
            }
            JSONObject rule = (JSONObject) rawRule;
            String prefix = "规则 #" + (i + 1) + "：";
            requireExactKeys(rule, RULE_KEYS, prefix + "规则对象");

            String id = requireString(rule, "id", prefix);
            if (!IDENTIFIER_PATTERN.matcher(id).matches()) {
                throw SmartRuleProtocolException.validation(400, 4001, prefix + "规则 ID 须为 1～64 个字母、数字、下划线或连字符");
            }
            if (id.startsWith("ordinary_")) {
                throw SmartRuleProtocolException.validation(400, 4007, prefix + "规则 ID 禁止使用保留前缀 ordinary_");
            }
            if (!seenIds.add(id)) {
                throw SmartRuleProtocolException.validation(400, 4001, prefix + "规则 ID 重复：" + id);
            }

            String name = requireString(rule, "name", prefix);
            int nameBytes = name.getBytes(StandardCharsets.UTF_8).length;
            if (name.trim().isEmpty() || nameBytes < 1 || nameBytes > 96 || containsAsciiControl(name)) {
                throw SmartRuleProtocolException.validation(400, 4001, prefix + "规则名称须为 1～96 字节非空白且不含控制字符");
            }

            String eventType = requireString(rule, "event_type", prefix);
            if (!ALL_EVENT_TYPES.contains(eventType)) {
                throw SmartRuleProtocolException.validation(400, 4002, prefix + "未知事件类型：" + eventType);
            }
            boolean enabled = requireBoolean(rule, "enabled", prefix);
            if (enabled && DRAFT_ONLY_TYPES.contains(eventType)) {
                throw SmartRuleProtocolException.validation(400, 4002, prefix + "草稿占位类型不可启用：" + eventType);
            }

            String modelId = requireString(rule, "model_id", prefix);
            if (!modelId.isEmpty() && !IDENTIFIER_PATTERN.matcher(modelId).matches()) {
                throw SmartRuleProtocolException.validation(400, 4001, prefix + "model_id 格式无效");
            }
            boolean modelRequired = isModelRequired(eventType);
            if (enabled && !modelRequired && !modelId.isEmpty()) {
                throw SmartRuleProtocolException.validation(400, 4007, prefix + "无模型规则启用时 model_id 必须为空字符串");
            }
            if (!modelId.isEmpty() && BUILTIN_MODEL_EVENTS.containsKey(modelId)
                && !BUILTIN_MODEL_EVENTS.get(modelId).contains(eventType)) {
                throw SmartRuleProtocolException.validation(400, 4007,
                    prefix + "内置模型 " + modelId + " 不可用于事件 " + eventType);
            }

            if (enabled) {
                enabledCount++;
                if (enabledCount > MAX_ENABLED_RULES) {
                    throw SmartRuleProtocolException.validation(400, 4003, "同时启用的规则不能超过 8 条");
                }
                if (modelRequired && !modelId.isEmpty()) {
                    activeModels.add(modelId);
                    if (activeModels.size() > MAX_CONCURRENT_MODELS) {
                        throw SmartRuleProtocolException.validation(400, 4003, "同时激活的推理模型不能超过 2 个");
                    }
                }
            }

            JSONObject params = requireObject(rule, "parameters", prefix);
            validateParameters(params, eventType, modelId, enabled, prefix);

            JSONObject schedule = requireObject(rule, "schedule_time", prefix);
            validateSchedule(schedule, prefix);

            JSONObject linkage = requireObject(rule, "linkage_mode", prefix);
            validateLinkage(linkage, eventType, prefix);
        }

        int rulesBytes = rules.toString().getBytes(StandardCharsets.UTF_8).length;
        if (rulesBytes > VlsMqttProtocol.SMART_RULE_MAX_RULES_BYTES) {
            throw SmartRuleProtocolException.validation(400, 4003,
                "rules 序列化后为 " + rulesBytes + " 字节，超过 36000 字节上限");
        }
    }

    public static void validateCaptureReference(String ruleId, Integer revision) {
        validateRuleId(ruleId, 4001);
        if (revision == null || revision < 0 || revision > MAX_REVISION) {
            throw SmartRuleProtocolException.validation(400, 4001, "captureReference 的 revision 须为 0～1000000000 整数");
        }
    }

    public static void validateListFaces(String ruleId) {
        validateRuleId(ruleId, 4001);
    }

    public static void validateLabelFace(String ruleId, String faceId, String previous, String name,
                                         Boolean enroll, Boolean previousEnrolled) {
        validateRuleId(ruleId, 4001);
        if (StringUtils.isEmpty(faceId) || faceId.length() > 128) {
            throw SmartRuleProtocolException.validation(400, 4008, "人脸记录 id 须为 1～128 字符");
        }
        if (previous == null) {
            throw SmartRuleProtocolException.validation(400, 4008, "previous 必填（未命名时传空字符串）");
        }
        if (name == null) {
            throw SmartRuleProtocolException.validation(400, 4008, "name 必填（清除姓名时传空字符串）");
        }
        if (name.getBytes(StandardCharsets.UTF_8).length > 192
            || name.indexOf('\r') >= 0 || name.indexOf('\n') >= 0 || name.indexOf('\t') >= 0) {
            throw SmartRuleProtocolException.validation(400, 4008, "name 须不超过 192 字节且不得包含换行或制表符");
        }
        if ((enroll == null) != (previousEnrolled == null)) {
            throw SmartRuleProtocolException.validation(400, 4008, "enroll 与 previous_enrolled 必须成对传递或同时省略");
        }
        if (Boolean.TRUE.equals(enroll) && name.trim().isEmpty()) {
            throw SmartRuleProtocolException.validation(400, 4008, "enroll=true 时 name 不得为空");
        }
    }

    public static void validateEnvelopeSize(JSONObject envelope) {
        int bytes = envelope.toString().getBytes(StandardCharsets.UTF_8).length;
        if (bytes > VlsMqttProtocol.SMART_RULE_MAX_ENVELOPE_BYTES) {
            throw SmartRuleProtocolException.validation(400, 4003,
                "MQTT 报文长度为 " + bytes + " 字节，超过 128 KiB（131072 字节）上限");
        }
    }

    private static void validateRuleId(String ruleId, int errCode) {
        if (StringUtils.isEmpty(ruleId) || !IDENTIFIER_PATTERN.matcher(ruleId).matches()) {
            throw SmartRuleProtocolException.validation(400, errCode, "rule_id 须为 1～64 个字母、数字、下划线或连字符");
        }
    }

    private static void validateParameters(JSONObject p, String eventType, String modelId,
                                           boolean enabled, String prefix) {
        requireRequiredAndOptionalKeys(p, PARAM_REQUIRED_KEYS, PARAM_OPTIONAL_KEYS, prefix + "parameters");

        boolean abnormalAudio = requireBoolean(p, "abnormal_audio_input", prefix);
        boolean riseSteeply = requireBoolean(p, "sound_intensity_rises_steeply", prefix);
        boolean dropSharply = requireBoolean(p, "sound_intensity_drops_sharply", prefix);
        int sensitivity1 = requireInt(p, "sensitivity1", 0, 100, prefix);
        requireInt(p, "sensitivity2", 0, 100, prefix);
        requireInt(p, "sound_intensity_threshold", 0, 100, prefix);
        requireInt(p, "confidence", 0, 100, prefix);
        int duration = requireInt(p, "duration_seconds", 0, 3600, prefix);
        String direction = requireString(p, "direction", prefix);
        if (!"both".equals(direction) && !"in".equals(direction) && !"out".equals(direction)) {
            throw SmartRuleProtocolException.validation(400, 4001, prefix + "direction 仅允许 both/in/out");
        }

        boolean isAudio = "audio_anomaly_detection".equals(eventType);
        boolean isFlow = "passenger_flow".equals(eventType);
        boolean modelFreeVideoOrStatic = MODEL_FREE_VIDEO_TYPES.contains(eventType) || STATIC_OBJECT_TYPES.contains(eventType);

        if (enabled && modelFreeVideoOrStatic && sensitivity1 < 1) {
            throw SmartRuleProtocolException.validation(400, 4001, prefix + "启用态无模型视频/静物规则 sensitivity1 须为 1～100");
        }
        if (enabled) {
            if (MODEL_FREE_VIDEO_TYPES.contains(eventType) && (duration < 1 || duration > 60)) {
                throw SmartRuleProtocolException.validation(400, 4001, prefix + "移动侦测/遮挡启用时 duration_seconds 须为 1～60");
            } else if (DURATION_MIN_ONE_TYPES.contains(eventType) && duration < 1) {
                throw SmartRuleProtocolException.validation(400, 4001, prefix + "启用时 duration_seconds 须为 1～3600");
            }
        }

        if (p.containsKey("cooldown_seconds")) {
            requireInt(p, "cooldown_seconds", 1, 3600, prefix);
        }
        if (p.containsKey("motion_area_percent")) {
            double areaPct = requireFiniteNumber(p, "motion_area_percent", prefix);
            if (areaPct < 0.1 - 1e-9 || areaPct > 100.0 + 1e-9) {
                throw SmartRuleProtocolException.validation(400, 4001, prefix + "motion_area_percent 须为 0.1～100.0");
            }
        }

        // low_level_* strictly audio-only
        boolean lowLevelEnabled = false;
        if (p.containsKey("low_level_enabled") || p.containsKey("low_level_dbfs") || p.containsKey("low_level_seconds")) {
            if (!isAudio) {
                throw SmartRuleProtocolException.validation(400, 4001, prefix + "low_level_* 参数仅允许 audio_anomaly_detection");
            }
            if (p.containsKey("low_level_enabled")) {
                lowLevelEnabled = requireBoolean(p, "low_level_enabled", prefix);
            }
            if (p.containsKey("low_level_dbfs")) {
                requireInt(p, "low_level_dbfs", -100, -10, prefix);
            }
            if (p.containsKey("low_level_seconds")) {
                requireInt(p, "low_level_seconds", 1, 60, prefix);
            }
        }
        if (enabled && isAudio && !abnormalAudio && !riseSteeply && !dropSharply && !lowLevelEnabled) {
            throw SmartRuleProtocolException.validation(400, 4001,
                prefix + "音频异常启用时至少需开启一项音频检测开关");
        }

        // count_threshold strictly restricted to 5 event types
        int[] thresholdRange = countThresholdRange(eventType);
        if (p.containsKey("count_threshold")) {
            if (thresholdRange == null) {
                throw SmartRuleProtocolException.validation(400, 4001,
                    prefix + "count_threshold 仅允许超员/缺员/聚集/密度/客流规则");
            }
            requireInt(p, "count_threshold", thresholdRange[0], thresholdRange[1], prefix);
        } else if (enabled && thresholdRange != null && !isFlow) {
            throw SmartRuleProtocolException.validation(400, 4001,
                prefix + "启用该规则必须填写 count_threshold");
        }

        // passenger_flow extra keys
        String countingMode = null;
        String flowShape = null;
        boolean hasFlowExtra = p.containsKey("counting_mode") || p.containsKey("flow_shape")
            || p.containsKey("entry_edge") || p.containsKey("exit_edge");
        if (hasFlowExtra && !isFlow) {
            throw SmartRuleProtocolException.validation(400, 4001,
                prefix + "counting_mode/flow_shape/entry_edge/exit_edge 仅允许 passenger_flow");
        }
        if (p.containsKey("counting_mode")) {
            countingMode = requireString(p, "counting_mode", prefix);
            if (!"region".equals(countingMode) && !"directional".equals(countingMode)) {
                throw SmartRuleProtocolException.validation(400, 4001, prefix + "counting_mode 仅允许 region/directional");
            }
        }
        if (p.containsKey("flow_shape")) {
            if (countingMode == null) {
                throw SmartRuleProtocolException.validation(400, 4001, prefix + "flow_shape 需与 counting_mode 同时传递");
            }
            flowShape = requireString(p, "flow_shape", prefix);
            if (!"line".equals(flowShape) && !"polygon".equals(flowShape)) {
                throw SmartRuleProtocolException.validation(400, 4001, prefix + "flow_shape 仅允许 line/polygon");
            }
            if ("region".equals(countingMode) && !"polygon".equals(flowShape)) {
                throw SmartRuleProtocolException.validation(400, 4004, prefix + "region 模式 flow_shape 只能为 polygon");
            }
        }
        boolean hasEdges = p.containsKey("entry_edge") || p.containsKey("exit_edge");
        if (hasEdges && !"directional".equals(countingMode)) {
            throw SmartRuleProtocolException.validation(400, 4004, prefix + "entry_edge/exit_edge 仅允许 directional 人流模式");
        }

        // Geometry
        int pointCount = 0;
        if (p.containsKey("geometry")) {
            JSONObject geometry = requireObject(p, "geometry", prefix);
            requireExactKeys(geometry, GEOMETRY_KEYS, prefix + "geometry");
            JSONArray points = requireArray(geometry, "points", prefix);
            pointCount = points.size();
            if (isAudio && pointCount > 0) {
                throw SmartRuleProtocolException.validation(400, 4004, prefix + "audio_anomaly_detection 禁止传非空 geometry.points");
            }
            if (pointCount > 0) {
                validateGeometry(points, eventType, countingMode, flowShape, prefix);
            } else if (enabled && !isAudio) {
                throw SmartRuleProtocolException.validation(400, 4004, prefix + "启用规则必须配置有效检测区域或警戒线");
            }
        } else if (enabled && !isAudio) {
            throw SmartRuleProtocolException.validation(400, 4004, prefix + "启用规则缺少 geometry");
        }

        if (isFlow && "directional".equals(countingMode) && pointCount >= 3) {
            if (!p.containsKey("entry_edge") || !p.containsKey("exit_edge")) {
                throw SmartRuleProtocolException.validation(400, 4004, prefix + "多边形定向人流必填 entry_edge 与 exit_edge");
            }
            int entryEdge = requireInt(p, "entry_edge", 0, pointCount - 1, prefix);
            int exitEdge = requireInt(p, "exit_edge", 0, pointCount - 1, prefix);
            if (entryEdge == exitEdge) {
                throw SmartRuleProtocolException.validation(400, 4004, prefix + "entry_edge 与 exit_edge 不得相同");
            }
        } else if (hasEdges && pointCount < 3) {
            if (p.containsKey("entry_edge")) {
                requireInt(p, "entry_edge", 0, Math.max(0, pointCount - 1), prefix);
            }
            if (p.containsKey("exit_edge")) {
                requireInt(p, "exit_edge", 0, Math.max(0, pointCount - 1), prefix);
            }
        }

        // Classes
        List<Integer> classIds = new ArrayList<>();
        List<String> classNames = new ArrayList<>();
        if (p.containsKey("class_ids")) {
            JSONArray idsArr = requireArray(p, "class_ids", prefix);
            if (idsArr.size() > 16) {
                throw SmartRuleProtocolException.validation(400, 4001, prefix + "class_ids 最多 16 项");
            }
            Set<Integer> seenClassIds = new HashSet<>();
            for (int j = 0; j < idsArr.size(); j++) {
                int cid = asExactInt(idsArr.get(j), 0, 4095, prefix + "class_ids");
                if (!seenClassIds.add(cid)) {
                    throw SmartRuleProtocolException.validation(400, 4001, prefix + "class_ids 不得重复");
                }
                classIds.add(cid);
            }
        }
        if (p.containsKey("class_names")) {
            JSONArray namesArr = requireArray(p, "class_names", prefix);
            if (p.containsKey("class_ids") && namesArr.size() != classIds.size()) {
                throw SmartRuleProtocolException.validation(400, 4001, prefix + "class_names 与 class_ids 长度必须一致");
            }
            for (int j = 0; j < namesArr.size(); j++) {
                Object item = namesArr.get(j);
                if (!(item instanceof String)) {
                    throw SmartRuleProtocolException.validation(400, 4001, prefix + "class_names 元素必须为字符串");
                }
                String cname = (String) item;
                int bytes = cname.getBytes(StandardCharsets.UTF_8).length;
                if (cname.isEmpty() || bytes > 63 || containsAsciiControl(cname)) {
                    throw SmartRuleProtocolException.validation(400, 4001, prefix + "class_names 元素须为 1～63 字节且无控制字符");
                }
                classNames.add(cname);
            }
        }
        if (p.containsKey("class_ids") != p.containsKey("class_names") && (!classIds.isEmpty() || !classNames.isEmpty())) {
            throw SmartRuleProtocolException.validation(400, 4001, prefix + "传递 class_ids 时须同时传递 class_names");
        }

        validateModelAndClasses(eventType, modelId, enabled, countingMode, classIds, classNames, prefix);
    }

    private static void validateModelAndClasses(String eventType, String modelId, boolean enabled,
                                                String countingMode, List<Integer> classIds,
                                                List<String> classNames, String prefix) {
        if (!isModelRequired(eventType)) {
            return;
        }
        if (enabled && modelId.isEmpty() && !AUTO_BINDABLE_EVENTS.contains(eventType)) {
            throw SmartRuleProtocolException.validation(400, 4007, prefix + "该事件启用时必须绑定 model_id");
        }
        if (modelId.isEmpty()) {
            // Firmware will auto-bind built-in model & default classes when model_id is empty.
            if (enabled && !classIds.isEmpty()) {
                validateClassRulesForEvent(eventType, modelId, countingMode, classIds, classNames, prefix);
            }
            return;
        }
        if (enabled && classIds.isEmpty()) {
            throw SmartRuleProtocolException.validation(400, 4007, prefix + "启用规则绑定模型后必须选择 class_ids 与 class_names");
        }
        if (classIds.isEmpty()) {
            return;
        }
        validateClassRulesForEvent(eventType, modelId, countingMode, classIds, classNames, prefix);
    }

    private static void validateClassRulesForEvent(String eventType, String modelId, String countingMode,
                                                   List<Integer> classIds, List<String> classNames, String prefix) {
        if ("builtin-person-vehicle-6cls".equals(modelId)) {
            if (classIds.size() > 6) {
                throw SmartRuleProtocolException.validation(400, 4007, prefix + "内置六类模型最多 6 个类别");
            }
            for (int i = 0; i < classIds.size(); i++) {
                int cid = classIds.get(i);
                String cname = classNames.get(i);
                if (cid < 0 || cid > 5) {
                    throw SmartRuleProtocolException.validation(400, 4007, prefix + "内置六类模型 class_ids 须为 0～5");
                }
                String zh = PERSON_VEHICLE_CLASSES.get(cid);
                String en = PERSON_VEHICLE_ENGLISH.get(cid);
                if (!zh.equals(cname) && !en.equalsIgnoreCase(cname)) {
                    throw SmartRuleProtocolException.validation(400, 4007, prefix + "六类模型类别编号与名称不匹配：" + cid + " / " + cname);
                }
            }
            if (PERSON_ONLY_SIX_CLASS_TYPES.contains(eventType)
                && (classIds.size() != 1 || classIds.get(0) != 0)) {
                throw SmartRuleProtocolException.validation(400, 4007, prefix + "该人车事件绑定内置六类模型时仅允许 [0]/[\"人员\"]");
            }
            if ("illegal_parking".equals(eventType) && classIds.contains(0)) {
                throw SmartRuleProtocolException.validation(400, 4007, prefix + "车辆禁停规则不能绑定人员类别");
            }
            return;
        }

        if (BUILTIN_MODEL_CLASSES.containsKey(modelId)) {
            BuiltinClassSpec spec = BUILTIN_MODEL_CLASSES.get(modelId).get(eventType);
            if (spec == null) {
                throw SmartRuleProtocolException.validation(400, 4007, prefix + "内置模型不支持该事件：" + eventType);
            }
            if (classIds.size() != spec.ids.length) {
                throw SmartRuleProtocolException.validation(400, 4007, prefix + "内置模型类别数量不匹配");
            }
            for (int i = 0; i < spec.ids.length; i++) {
                if (classIds.get(i) != spec.ids[i] || !spec.names[i].equals(classNames.get(i))) {
                    throw SmartRuleProtocolException.validation(400, 4007,
                        prefix + "内置模型 " + modelId + " 固定类别不匹配，期望 " + Arrays.toString(spec.names));
                }
            }
            return;
        }

        // Custom / platform-deployed model whitelists
        if ("passenger_flow".equals(eventType) && countingMode != null) {
            if (classNames.size() != 1 || !PERSON_ALIASES.contains(lowerAscii(classNames.get(0)))) {
                throw SmartRuleProtocolException.validation(400, 4007, prefix + "客流统计启用 counting_mode 时仅允许 1 个人员类");
            }
        }
        if (OCCUPANCY_TYPES.contains(eventType) && classNames.size() != 1) {
            throw SmartRuleProtocolException.validation(400, 4007, prefix + "超员/缺员规则启用时须仅选 1 个人员类别");
        }
        if ("unattended_hot_work".equals(eventType)) {
            if (classNames.size() != 2) {
                throw SmartRuleProtocolException.validation(400, 4007, prefix + "动火离人须同时绑定 1 个火焰/火花类与 1 个人员类");
            }
            int fire = 0;
            int person = 0;
            for (String cname : classNames) {
                String low = lowerAscii(cname);
                if (FIRE_SPARK_ALIASES.contains(low)) {
                    fire++;
                } else if (PERSON_ALIASES.contains(low)) {
                    person++;
                }
            }
            if (fire != 1 || person != 1) {
                throw SmartRuleProtocolException.validation(400, 4007, prefix + "动火离人须同时包含 1 个火焰/火花类与 1 个人员类");
            }
            return;
        }
        if (CENTER_POINT_SINGLE_CLASS_TYPES.contains(eventType)) {
            if (classNames.size() != 1) {
                throw SmartRuleProtocolException.validation(400, 4007, prefix + "该事件启用时必须恰好选择 1 个检测类别");
            }
            Set<String> allowed = EVENT_CLASS_WHITELIST.get(eventType);
            if (allowed != null && !allowed.contains(lowerAscii(classNames.get(0)))) {
                throw SmartRuleProtocolException.validation(400, 4007,
                    prefix + "类别名未命中 4.11.7 白名单：" + classNames.get(0));
            }
        }
    }

    private static void validateGeometry(JSONArray points, String eventType, String countingMode,
                                         String flowShape, String prefix) {
        int n = points.size();
        double[] xs = new double[n];
        double[] ys = new double[n];
        for (int i = 0; i < n; i++) {
            Object raw = points.get(i);
            if (!(raw instanceof JSONObject)) {
                throw SmartRuleProtocolException.validation(400, 4004, prefix + "geometry.points 元素须为对象");
            }
            JSONObject pt = (JSONObject) raw;
            requireExactKeys(pt, POINT_KEYS, prefix + "geometry.points[]");
            double x = requireFiniteNumber(pt, "x", prefix);
            double y = requireFiniteNumber(pt, "y", prefix);
            if (x < 0 || x > 1 || y < 0 || y > 1) {
                throw SmartRuleProtocolException.validation(400, 4004, prefix + "顶点坐标须在 0～1 范围内");
            }
            xs[i] = x;
            ys[i] = y;
        }

        boolean isLineCrossing = "line_crossing".equals(eventType);
        boolean isFlow = "passenger_flow".equals(eventType);
        if (isLineCrossing || (isFlow && countingMode == null)) {
            if (n != 2) {
                throw SmartRuleProtocolException.validation(400, 4004, prefix + "警戒线必须恰好包含 2 个顶点");
            }
            requireMinLineLength(xs, ys, prefix);
            return;
        }
        if (isFlow && "directional".equals(countingMode)) {
            if (n == 2) {
                if ("polygon".equals(flowShape)) {
                    throw SmartRuleProtocolException.validation(400, 4004, prefix + "flow_shape=polygon 时顶点数须为 3～8");
                }
                requireMinLineLength(xs, ys, prefix);
                return;
            }
            if (n < 3 || n > 8) {
                throw SmartRuleProtocolException.validation(400, 4004, prefix + "定向人流仅允许 2 点线或 3～8 点简单多边形");
            }
            if ("line".equals(flowShape)) {
                throw SmartRuleProtocolException.validation(400, 4004, prefix + "flow_shape=line 时顶点数必须为 2");
            }
            requireSimplePolygon(xs, ys, prefix);
            return;
        }
        if (isFlow && "region".equals(countingMode)) {
            if (n < 3 || n > 8) {
                throw SmartRuleProtocolException.validation(400, 4004, prefix + "区域人流必须为 3～8 点简单多边形");
            }
            requireSimplePolygon(xs, ys, prefix);
            return;
        }

        if (n < 3 || n > 8) {
            throw SmartRuleProtocolException.validation(400, 4004, prefix + "区域必须为 3～8 个顶点");
        }
        requireStrictlyConvexPolygon(xs, ys, prefix);

        if (MODEL_FREE_VIDEO_TYPES.contains(eventType) || STATIC_OBJECT_TYPES.contains(eventType)) {
            if (n != 4) {
                throw SmartRuleProtocolException.validation(400, 4004, prefix + "无模型视频/静物规则必须为 4 点轴对齐矩形");
            }
            for (int i = 0; i < 4; i++) {
                int j = (i + 1) % 4;
                if (Math.abs(xs[i] - xs[j]) > 1e-6 && Math.abs(ys[i] - ys[j]) > 1e-6) {
                    throw SmartRuleProtocolException.validation(400, 4004, prefix + "无模型视频/静物规则区域必须是轴对齐水平矩形");
                }
            }
        }
    }

    private static void requireMinLineLength(double[] xs, double[] ys, String prefix) {
        if (Math.hypot(xs[0] - xs[1], ys[0] - ys[1]) < 0.05 - 1e-9) {
            throw SmartRuleProtocolException.validation(400, 4004, prefix + "警戒线长度不能小于 0.05");
        }
    }

    private static void requireStrictlyConvexPolygon(double[] xs, double[] ys, String prefix) {
        int n = xs.length;
        double sign = 0;
        double area = 0;
        for (int i = 0; i < n; i++) {
            int next = (i + 1) % n;
            area += xs[i] * ys[next] - xs[next] * ys[i];
            for (int j = 0; j < n; j++) {
                if (j == i || j == next) {
                    continue;
                }
                double cross = (xs[next] - xs[i]) * (ys[j] - ys[i]) - (ys[next] - ys[i]) * (xs[j] - xs[i]);
                if (Math.abs(cross) < 1e-5 || (sign != 0 && cross * sign <= 0)) {
                    throw SmartRuleProtocolException.validation(400, 4004, prefix + "区域必须为按序非自交的严格凸多边形");
                }
                sign = cross;
            }
        }
        if (Math.abs(area) < 0.002 - 1e-9) {
            throw SmartRuleProtocolException.validation(400, 4004, prefix + "区域面积过小");
        }
    }

    private static void requireSimplePolygon(double[] xs, double[] ys, String prefix) {
        int n = xs.length;
        double area = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            if (Math.hypot(xs[i] - xs[j], ys[i] - ys[j]) < 1e-4) {
                throw SmartRuleProtocolException.validation(400, 4004, prefix + "多边形存在重复或过近顶点");
            }
            area += xs[i] * ys[j] - xs[j] * ys[i];
        }
        for (int i = 0; i < n; i++) {
            int i2 = (i + 1) % n;
            for (int j = i + 1; j < n; j++) {
                int j2 = (j + 1) % n;
                if (i == j || i2 == j || j2 == i) {
                    continue;
                }
                if (segmentsIntersect(xs[i], ys[i], xs[i2], ys[i2], xs[j], ys[j], xs[j2], ys[j2])) {
                    throw SmartRuleProtocolException.validation(400, 4004, prefix + "多边形边框自相交");
                }
            }
        }
        if (Math.abs(area) < 0.002 - 1e-9) {
            throw SmartRuleProtocolException.validation(400, 4004, prefix + "区域面积过小");
        }
    }

    private static boolean segmentsIntersect(double ax, double ay, double bx, double by,
                                             double cx, double cy, double dx, double dy) {
        double d1 = orient(cx, cy, dx, dy, ax, ay);
        double d2 = orient(cx, cy, dx, dy, bx, by);
        double d3 = orient(ax, ay, bx, by, cx, cy);
        double d4 = orient(ax, ay, bx, by, dx, dy);
        if (((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0))
            && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) {
            return true;
        }
        if (Math.abs(d1) < 1e-9 && onSegment(cx, cy, dx, dy, ax, ay)) return true;
        if (Math.abs(d2) < 1e-9 && onSegment(cx, cy, dx, dy, bx, by)) return true;
        if (Math.abs(d3) < 1e-9 && onSegment(ax, ay, bx, by, cx, cy)) return true;
        return Math.abs(d4) < 1e-9 && onSegment(ax, ay, bx, by, dx, dy);
    }

    private static double orient(double ax, double ay, double bx, double by, double cx, double cy) {
        return (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
    }

    private static boolean onSegment(double ax, double ay, double bx, double by, double px, double py) {
        return px >= Math.min(ax, bx) - 1e-9 && px <= Math.max(ax, bx) + 1e-9
            && py >= Math.min(ay, by) - 1e-9 && py <= Math.max(ay, by) + 1e-9;
    }

    private static void validateSchedule(JSONObject schedule, String prefix) {
        requireExactKeys(schedule, SCHEDULE_KEYS, prefix + "schedule_time");
        String frequency = requireString(schedule, "frequency", prefix);
        String anchorDate = requireString(schedule, "anchor_date", prefix);
        validateDate(anchorDate, prefix);
        JSONArray periods = requireArray(schedule, "time_periods", prefix);

        if ("每天".equals(frequency)) {
            validateSegments(periods, 0, prefix);
            return;
        }
        if ("隔天".equals(frequency)) {
            if (periods.isEmpty() || !(periods.get(0) instanceof JSONObject)) {
                throw SmartRuleProtocolException.validation(400, 4005, prefix + "隔天计划首元素须为 {interval}");
            }
            JSONObject head = periods.getJSONObject(0);
            requireExactKeys(head, INTERVAL_KEYS, prefix + "interval");
            requireInt(head, "interval", 1, 365, prefix);
            validateSegments(periods, 1, prefix);
            return;
        }
        if ("每周".equals(frequency) || "每月".equals(frequency)) {
            int maxRows = "每周".equals(frequency) ? 7 : 31;
            String key = "每周".equals(frequency) ? "weekday" : "day";
            Set<String> keySet = "每周".equals(frequency) ? WEEKDAY_KEYS : DAY_KEYS;
            if (periods.size() > maxRows) {
                throw SmartRuleProtocolException.validation(400, 4005, prefix + "布防行数超过上限 " + maxRows);
            }
            Set<Integer> seen = new HashSet<>();
            for (int i = 0; i < periods.size(); i++) {
                Object rawRow = periods.get(i);
                if (!(rawRow instanceof JSONArray)) {
                    throw SmartRuleProtocolException.validation(400, 4005, prefix + "每周/每月布防行须为数组");
                }
                JSONArray row = (JSONArray) rawRow;
                if (row.isEmpty() || !(row.get(0) instanceof JSONObject)) {
                    throw SmartRuleProtocolException.validation(400, 4005, prefix + "布防行首元素须为 {" + key + "}");
                }
                JSONObject head = row.getJSONObject(0);
                requireExactKeys(head, keySet, prefix + key);
                int val = requireInt(head, key, 1, maxRows, prefix);
                if (!seen.add(val)) {
                    throw SmartRuleProtocolException.validation(400, 4005, prefix + "布防日期重复：" + val);
                }
                validateSegments(row, 1, prefix);
            }
            return;
        }
        throw SmartRuleProtocolException.validation(400, 4005, prefix + "布防频率仅支持 每天/隔天/每周/每月");
    }

    private static void validateDate(String value, String prefix) {
        if (!DATE_PATTERN.matcher(value).matches()) {
            throw SmartRuleProtocolException.validation(400, 4005, prefix + "anchor_date 格式须为 yyyy-MM-dd");
        }
        try {
            LocalDate date = LocalDate.parse(value);
            if (!date.toString().equals(value) || date.getYear() < 1970 || date.getYear() > 9999) {
                throw SmartRuleProtocolException.validation(400, 4005, prefix + "anchor_date 日期非法或越界");
            }
        } catch (DateTimeParseException ex) {
            throw SmartRuleProtocolException.validation(400, 4005, prefix + "anchor_date 不是合法公历日期");
        }
    }

    private static void validateSegments(JSONArray list, int skip, String prefix) {
        int count = list.size() - skip;
        if (count < 0 || count > 8) {
            throw SmartRuleProtocolException.validation(400, 4005, prefix + "单行最多允许 8 个时段");
        }
        List<int[]> ranges = new ArrayList<>();
        for (int i = skip; i < list.size(); i++) {
            Object rawSeg = list.get(i);
            if (!(rawSeg instanceof JSONObject)) {
                throw SmartRuleProtocolException.validation(400, 4005, prefix + "时段对象格式无效");
            }
            JSONObject seg = (JSONObject) rawSeg;
            requireExactKeys(seg, SEGMENT_KEYS, prefix + "时段");
            int start = parseMinute(requireString(seg, "start", prefix), false, prefix);
            int end = parseMinute(requireString(seg, "end", prefix), true, prefix);
            if (end <= start) {
                throw SmartRuleProtocolException.validation(400, 4005, prefix + "时段结束时间必须晚于开始时间");
            }
            ranges.add(new int[]{start, end});
        }
        ranges.sort((a, b) -> Integer.compare(a[0], b[0]));
        for (int i = 1; i < ranges.size(); i++) {
            if (ranges.get(i)[0] < ranges.get(i - 1)[1]) {
                throw SmartRuleProtocolException.validation(400, 4005, prefix + "同日内布防时段不得重叠");
            }
        }
    }

    private static int parseMinute(String raw, boolean allowEndOfDay, String prefix) {
        String text = raw;
        if (text.length() == 8 && text.endsWith(":00")) {
            text = text.substring(0, 5);
        }
        if (allowEndOfDay && "24:00".equals(text)) {
            return 1440;
        }
        if (!TIME_PATTERN.matcher(text).matches()) {
            throw SmartRuleProtocolException.validation(400, 4005, prefix + "时段格式须为 HH:mm（end 支持 24:00）");
        }
        return Integer.parseInt(text.substring(0, 2)) * 60 + Integer.parseInt(text.substring(3, 5));
    }

    private static void validateLinkage(JSONObject linkage, String eventType, String prefix) {
        requireExactKeys(linkage, LINKAGE_KEYS, prefix + "linkage_mode");
        boolean email = requireBoolean(linkage, "email_linkage", prefix);
        boolean uploadCenter = requireBoolean(linkage, "upload_center", prefix);
        boolean alarmOutput = requireBoolean(linkage, "alarm_output", prefix);
        boolean recording = requireBoolean(linkage, "recording", prefix);
        boolean storage = requireBoolean(linkage, "storage", prefix);

        boolean disallowAll = "audio_anomaly_detection".equals(eventType) || DRAFT_ONLY_TYPES.contains(eventType);
        if (disallowAll && (email || uploadCenter || alarmOutput || recording || storage)) {
            throw SmartRuleProtocolException.validation(400, 4006, prefix + "音频及草稿规则的 linkage_mode 5 项必须全为 false");
        }
        if (alarmOutput) {
            throw SmartRuleProtocolException.validation(400, 4006, prefix + "当前固件不支持 alarm_output 开关量联动，须为 false");
        }
        if (recording && !uploadCenter) {
            throw SmartRuleProtocolException.validation(400, 4006, prefix + "recording=true 时必须同时设置 upload_center=true");
        }
    }

    private static boolean isModelRequired(String eventType) {
        return !"audio_anomaly_detection".equals(eventType)
            && !MODEL_FREE_VIDEO_TYPES.contains(eventType)
            && !STATIC_OBJECT_TYPES.contains(eventType);
    }

    private static int[] countThresholdRange(String eventType) {
        switch (eventType) {
            case "over_occupancy":
                return new int[]{1, 31};
            case "under_occupancy":
                return new int[]{1, 32};
            case "crowd_gathering":
                return new int[]{2, 32};
            case "crowd_density":
                return new int[]{1, 100};
            case "passenger_flow":
                return new int[]{1, 10000};
            default:
                return null;
        }
    }

    private static void requireExactKeys(JSONObject obj, Set<String> expected, String label) {
        if (obj == null) {
            throw SmartRuleProtocolException.validation(400, 4001, label + " 必须为对象");
        }
        for (String key : obj.keySet()) {
            if (!expected.contains(key)) {
                throw SmartRuleProtocolException.validation(400, 4001, label + " 包含未定义字段：" + key);
            }
        }
        for (String key : expected) {
            if (!obj.containsKey(key) || obj.get(key) == null || obj.get(key) instanceof JSONNull) {
                throw SmartRuleProtocolException.validation(400, 4001, label + " 缺少必填字段：" + key);
            }
        }
    }

    private static void requireRequiredAndOptionalKeys(JSONObject obj, Set<String> required,
                                                       Set<String> optional, String label) {
        for (String key : obj.keySet()) {
            if (!required.contains(key) && !optional.contains(key)) {
                throw SmartRuleProtocolException.validation(400, 4001, label + " 包含未定义字段：" + key);
            }
            Object val = obj.get(key);
            if (val == null || val instanceof JSONNull) {
                throw SmartRuleProtocolException.validation(400, 4001, label + " 字段不得为 null：" + key);
            }
        }
        for (String key : required) {
            if (!obj.containsKey(key)) {
                throw SmartRuleProtocolException.validation(400, 4001, label + " 缺少必填字段：" + key);
            }
        }
    }

    private static String requireString(JSONObject obj, String key, String prefix) {
        Object val = obj.get(key);
        if (!(val instanceof String)) {
            throw SmartRuleProtocolException.validation(400, 4001, prefix + key + " 必须为字符串");
        }
        return (String) val;
    }

    private static boolean requireBoolean(JSONObject obj, String key, String prefix) {
        Object val = obj.get(key);
        if (!(val instanceof Boolean)) {
            throw SmartRuleProtocolException.validation(400, 4001, prefix + key + " 必须为布尔值");
        }
        return (Boolean) val;
    }

    private static int requireInt(JSONObject obj, String key, int min, int max, String prefix) {
        return asExactInt(obj.get(key), min, max, prefix + key);
    }

    private static int asExactInt(Object val, int min, int max, String label) {
        if (!(val instanceof Number) || val instanceof Boolean) {
            throw SmartRuleProtocolException.validation(400, 4001, label + " 必须为整数");
        }
        double d = ((Number) val).doubleValue();
        if (!Double.isFinite(d) || Math.floor(d) != d || d < min || d > max) {
            throw SmartRuleProtocolException.validation(400, 4001, label + " 须为 " + min + "～" + max + " 的整数");
        }
        return (int) d;
    }

    private static double requireFiniteNumber(JSONObject obj, String key, String prefix) {
        Object val = obj.get(key);
        if (!(val instanceof Number) || val instanceof Boolean) {
            throw SmartRuleProtocolException.validation(400, 4001, prefix + key + " 必须为数值");
        }
        double d = ((Number) val).doubleValue();
        if (!Double.isFinite(d)) {
            throw SmartRuleProtocolException.validation(400, 4001, prefix + key + " 必须为有限数值");
        }
        return d;
    }

    private static JSONObject requireObject(JSONObject obj, String key, String prefix) {
        Object val = obj.get(key);
        if (!(val instanceof JSONObject)) {
            throw SmartRuleProtocolException.validation(400, 4001, prefix + key + " 必须为对象");
        }
        return (JSONObject) val;
    }

    private static JSONArray requireArray(JSONObject obj, String key, String prefix) {
        Object val = obj.get(key);
        if (!(val instanceof JSONArray)) {
            throw SmartRuleProtocolException.validation(400, 4001, prefix + key + " 必须为数组");
        }
        return (JSONArray) val;
    }

    private static boolean containsAsciiControl(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 32 || c == 127) {
                return true;
            }
        }
        return false;
    }

    private static String lowerAscii(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private static Set<String> setOf(String... values) {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(values)));
    }

    private static Set<String> lowerSetOf(String... values) {
        Set<String> set = new HashSet<>();
        for (String v : values) {
            set.add(lowerAscii(v));
        }
        return Collections.unmodifiableSet(set);
    }

    private static Map<String, BuiltinClassSpec> singleMap(String eventType, int id, String name) {
        Map<String, BuiltinClassSpec> map = new HashMap<>();
        map.put(eventType, new BuiltinClassSpec(new int[]{id}, new String[]{name}));
        return map;
    }

    private static final class BuiltinClassSpec {
        final int[] ids;
        final String[] names;

        BuiltinClassSpec(int[] ids, String[] names) {
            this.ids = ids;
            this.names = names;
        }
    }
}
