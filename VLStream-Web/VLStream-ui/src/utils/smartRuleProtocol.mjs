// Pure ESM protocol helpers for VLS-Protocol 1.14 / §4.11 aiBiz/smartRule.
// Zero DOM or Vue dependencies so both UI and Node regression tests share identical rules.

export const MAX_RULES_LIMIT = 24
export const MAX_ENABLED_RULES_LIMIT = 8
export const MAX_CONCURRENT_MODELS_LIMIT = 2
export const MAX_RULES_BYTES = 36000
export const MAX_REVISION = 1000000000

const IDENTIFIER_RE = /^[a-zA-Z0-9_-]{1,64}$/
const DATE_RE = /^\d{4}-\d{2}-\d{2}$/
const TIME_RE = /^(?:[01]\d|2[0-3]):[0-5]\d$/
const CTRL_RE = /[\x00-\x1f\x7f]/

export const SMART_EVENT_CATEGORIES = [
  { id: 'all', label: '全部' },
  { id: 'general', label: '通用安防' },
  { id: 'ppe', label: '工业 PPE' },
  { id: 'behavior', label: '行为异常' },
  { id: 'kitchen', label: '明厨亮灶' },
  { id: 'fire_community', label: '社区消防' },
  { id: 'smart_campus', label: '智慧校园' }
]

// Cross-category membership reuses stable rule IDs and runtime state without inflating totals or quotas.
export const SMART_CAMPUS_EVENT_SET = new Set([
  'audio_anomaly_detection', 'face_detection', 'post_absence', 'person_dwell',
  'over_occupancy', 'under_occupancy', 'crowd_gathering',
  'smoking', 'running', 'phone_call', 'fall', 'phone_use', 'weapon', 'fighting',
  'region_intrusion', 'line_crossing', 'loitering', 'region_enter', 'region_leave',
  'passenger_flow', 'object_left', 'object_taken', 'crowd_density',
  'fire', 'smoke', 'fire_equipment'
])

export function eventMatchesCategory(event, categoryId) {
  return categoryId === 'all'
    || event?.category === categoryId
    || event?.categories?.includes(categoryId) === true
}

export const PERSON_VEHICLE_CLASSES = ['人员', '自行车', '汽车', '摩托车', '公交车', '卡车']
const PERSON_VEHICLE_ENGLISH = ['person', 'bicycle', 'car', 'motorcycle', 'bus', 'truck']

export const PERSON_VEHICLE_EVENT_TYPES = [
  'region_intrusion', 'line_crossing', 'region_enter', 'region_leave', 'passenger_flow',
  'post_absence', 'over_occupancy', 'under_occupancy', 'illegal_parking',
  'person_dwell', 'loitering', 'crowd_gathering', 'crowd_density', 'running'
]

export const PERSON_ONLY_SIX_CLASS_TYPES = [
  'post_absence', 'over_occupancy', 'under_occupancy',
  'person_dwell', 'loitering', 'crowd_gathering', 'crowd_density', 'running'
]

export const STATIC_OBJECT_TYPES = ['object_left', 'object_taken', 'object_guard', 'new_clutter']
export const MODEL_FREE_VIDEO_TYPES = ['motion_detection', 'video_occlusion']
export const DRAFT_ONLY_TYPES = ['structured_detection', 'face_recognition']
export const OCCUPANCY_TYPES = ['over_occupancy', 'under_occupancy']

export const CENTER_POINT_SINGLE_CLASS_TYPES = [
  'face_detection', 'no_helmet', 'no_mask', 'fire', 'smoke',
  'no_reflective_vest', 'no_safety_belt', 'no_uniform', 'no_gloves',
  'smoking', 'phone_call', 'phone_use', 'fall', 'sleeping', 'weapon', 'fighting',
  'no_chef_uniform', 'no_chef_hat', 'no_chef_mask', 'bin_open', 'rodent', 'empty_plate',
  'ebike_in_lift', 'fire_equipment', 'clutter', 'liquid_leak'
]

const DURATION_MIN_ONE_SET = new Set([
  ...MODEL_FREE_VIDEO_TYPES,
  ...STATIC_OBJECT_TYPES,
  'post_absence', 'over_occupancy', 'under_occupancy', 'illegal_parking',
  'person_dwell', 'loitering', 'crowd_gathering', 'crowd_density', 'running',
  'unattended_hot_work',
  ...CENTER_POINT_SINGLE_CLASS_TYPES
])

const DURATION_LABELS = {
  line_crossing: '越界前最短连续跟踪时间（秒）',
  passenger_flow: '过线最短连续跟踪时间（秒）',
  region_enter: '进入后区域内确认时间（秒）',
  region_leave: '离开后区域外确认时间（秒）',
  over_occupancy: '连续超员时长（秒）',
  under_occupancy: '连续少员时长（秒）',
  post_absence: '岗位连续无人时长（秒）',
  illegal_parking: '车辆静止禁停时长（秒）',
  person_dwell: '人员连续停留时长（秒）',
  loitering: '人员徘徊持续时长（秒）',
  crowd_gathering: '聚众持续时长（秒）',
  crowd_density: '高密度持续时长（秒）',
  running: '连续奔跑确认时长（秒）',
  motion_detection: '持续触发时长（秒）',
  video_occlusion: '持续触发时长（秒）',
  object_left: '新增变化稳定持续时间（秒）',
  object_taken: '看守区域变化稳定持续时间（秒）',
  object_guard: '物品离位持续确认时长（秒）',
  new_clutter: '新增杂物稳定持续时长（秒）',
  face_detection: '人脸连续出现时长（秒）',
  no_helmet: '未戴安全帽连续确认时长（秒）',
  no_mask: '未佩戴口罩连续确认时长（秒）',
  fire: '火焰连续确认时长（秒）',
  smoke: '烟雾连续确认时长（秒）',
  no_reflective_vest: '未穿反光衣连续确认时长（秒）',
  no_safety_belt: '未系安全带连续确认时长（秒）',
  no_uniform: '未穿工服连续确认时长（秒）',
  no_gloves: '未戴手套连续确认时长（秒）',
  smoking: '抽烟行为连续确认时长（秒）',
  phone_call: '接打电话连续确认时长（秒）',
  phone_use: '看手机行为连续确认时长（秒）',
  fall: '摔倒姿态连续确认时长（秒）',
  sleeping: '睡岗状态持续确认时长（秒）',
  weapon: '持械目标连续确认时长（秒）',
  fighting: '人员扭打连续确认时长（秒）',
  no_chef_uniform: '未穿厨师服连续确认时长（秒）',
  no_chef_hat: '未戴厨师帽连续确认时长（秒）',
  no_chef_mask: '未戴厨师口罩连续确认时长（秒）',
  bin_open: '垃圾桶未盖持续时长（秒）',
  rodent: '老鼠出现连续确认时长（秒）',
  empty_plate: '空盘持续确认时长（秒）',
  ebike_in_lift: '电动车入梯连续确认时长（秒）',
  fire_equipment: '消防设施缺失/在位确认时长（秒）',
  clutter: '杂物堆放持续确认时长（秒）',
  liquid_leak: '液体泄漏持续确认时长（秒）',
  unattended_hot_work: '动火且区域无人持续时长（秒）'
}

const RAW_EVENT_ROWS = [
  // general (24)
  ['audio_anomaly_detection', '音频异常侦测', 'general', '支持低电平/骤升骤降'],
  ['motion_detection', '移动侦测', 'general', '无模型 · 4 点矩形'],
  ['video_occlusion', '遮挡检测', 'general', '无模型 · 4 点矩形'],
  ['object_left', '物品遗留', 'general', '静物类 · 需采基准'],
  ['object_taken', '物品拿取', 'general', '静物类 · 需采基准'],
  ['object_guard', '物品看守', 'general', '静物类 · 需采基准'],
  ['new_clutter', '新增杂物检测', 'general', '静物类 · 需采基准'],
  ['region_intrusion', '入侵检测', 'general', '人车模型 · 凸多边形'],
  ['line_crossing', '越界检测', 'general', '人车模型 · 2 点警戒线'],
  ['region_enter', '进入区域', 'general', '人车模型 · 凸多边形'],
  ['region_leave', '离开区域', 'general', '人车模型 · 凸多边形'],
  ['passenger_flow', '人员进出统计', 'general', '支持线/区/定向多边形'],
  ['post_absence', '人员离岗', 'general', '人车模型 · 仅人员'],
  ['over_occupancy', '人员超员', 'general', '人车模型 · 需阈值'],
  ['under_occupancy', '人员少员', 'general', '人车模型 · 需阈值'],
  ['illegal_parking', '车辆禁停', 'general', '人车模型 · 仅车辆'],
  ['person_dwell', '单人独处/滞留', 'general', '人车模型 · 仅人员'],
  ['loitering', '人员徘徊', 'general', '人车模型 · 仅人员'],
  ['crowd_gathering', '人员聚众', 'general', '人车模型 · 需阈值'],
  ['crowd_density', '区域密度检测', 'general', '人车模型 · 密度阈值'],
  ['running', '人员奔跑', 'general', '人车模型 · 仅人员'],
  ['face_detection', '人脸检测', 'general', '内置人脸 · 支持名单'],
  ['structured_detection', '结构化检测', 'general', '草稿占位 · 暂不可启用'],
  ['face_recognition', '人脸识别', 'general', '草稿占位 · 暂不可启用'],
  // ppe (6)
  ['no_helmet', '未佩戴安全帽', 'ppe', '内置 PPE / 安全帽模型'],
  ['no_mask', '未佩戴口罩', 'ppe', '内置口罩 / 明厨模型'],
  ['no_reflective_vest', '未穿反光衣', 'ppe', '内置 PPE 综合模型'],
  ['no_safety_belt', '未佩戴安全带', 'ppe', '内置 PPE 综合模型'],
  ['no_uniform', '未穿工服', 'ppe', '内置 PPE 综合模型'],
  ['no_gloves', '未戴手套', 'ppe', '内置 PPE / 明厨模型'],
  // behavior (7)
  ['smoking', '抽烟检测', 'behavior', '内置行为异常模型'],
  ['phone_call', '接打电话', 'behavior', '内置行为异常模型'],
  ['phone_use', '看手机检测', 'behavior', '内置行为异常模型'],
  ['fall', '摔倒检测', 'behavior', '内置行为异常模型'],
  ['sleeping', '睡岗检测', 'behavior', '内置行为异常模型'],
  ['weapon', '持械检测', 'behavior', '内置行为异常模型'],
  ['fighting', '人员扭打', 'behavior', '内置行为异常模型'],
  // kitchen (6)
  ['no_chef_uniform', '未穿厨师服', 'kitchen', '内置明厨亮灶模型'],
  ['no_chef_hat', '未戴厨师帽', 'kitchen', '内置明厨亮灶模型'],
  ['no_chef_mask', '未戴厨师口罩', 'kitchen', '内置明厨亮灶模型'],
  ['bin_open', '垃圾桶未盖', 'kitchen', '内置明厨亮灶模型'],
  ['rodent', '老鼠检测', 'kitchen', '内置明厨亮灶模型'],
  ['empty_plate', '光盘检测', 'kitchen', '内置明厨亮灶模型'],
  // fire_community (7)
  ['fire', '火焰报警', 'fire_community', '内置烟火综合模型'],
  ['smoke', '烟雾报警', 'fire_community', '内置烟火综合模型'],
  ['ebike_in_lift', '电动车入梯', 'fire_community', '内置社区消防模型'],
  ['fire_equipment', '消防设施检测', 'fire_community', '内置社区消防模型'],
  ['clutter', '杂物堆放', 'fire_community', '内置社区消防模型'],
  ['liquid_leak', '液体泄漏', 'fire_community', '内置社区消防模型'],
  ['unattended_hot_work', '动火离人', 'fire_community', '双类：火焰火花+人员']
]

export function isStaticObjectType(type) {
  return STATIC_OBJECT_TYPES.includes(type)
}

export function isModelFreeType(type) {
  return type === 'audio_anomaly_detection' || MODEL_FREE_VIDEO_TYPES.includes(type) || STATIC_OBJECT_TYPES.includes(type)
}

export function ruleNeedsModel(type) {
  return !isModelFreeType(type)
}

export function isAudioType(type) {
  return type === 'audio_anomaly_detection'
}

export function isDraftOnlyType(type) {
  return DRAFT_ONLY_TYPES.includes(type)
}

export function countThresholdRange(type) {
  if (type === 'over_occupancy') return [1, 31]
  if (type === 'under_occupancy') return [1, 32]
  if (type === 'crowd_gathering') return [2, 32]
  if (type === 'crowd_density') return [1, 100]
  if (type === 'passenger_flow') return [1, 10000]
  return null
}

function defaultDuration(type) {
  if (['audio_anomaly_detection', 'region_intrusion', 'line_crossing', 'region_enter', 'region_leave', 'passenger_flow'].includes(type)) return 0
  if (['object_left', 'object_taken', 'object_guard', 'new_clutter', 'illegal_parking', 'person_dwell', 'loitering', 'sleeping', 'unattended_hot_work'].includes(type)) return 10
  if (['fire', 'smoke', 'fall', 'weapon', 'fighting', 'ebike_in_lift'].includes(type)) return 2
  return 5
}

export const SMART_EVENT_CATALOG = RAW_EVENT_ROWS.map(([id, name, category, summary]) => Object.freeze({
  id,
  name,
  category,
  categories: Object.freeze([category, ...(SMART_CAMPUS_EVENT_SET.has(id) ? ['smart_campus'] : [])]),
  summary,
  modelRequired: ruleNeedsModel(id),
  staticObject: isStaticObjectType(id),
  audio: isAudioType(id),
  draftOnly: isDraftOnlyType(id),
  durationLabel: DURATION_LABELS[id] || '持续时间（秒）',
  defaultDuration: defaultDuration(id),
  countThresholdRange: countThresholdRange(id)
}))

export const SMART_PRESET_EVENT_CATALOG = Object.freeze(
  SMART_EVENT_CATALOG.filter(item => !item.draftOnly)
)

const TEST_INSTRUCTIONS = {
  audio_anomaly_detection: '先在音视频设置开启麦克风输入，等待声音基线建立，再改变声音强度或保持安静，观察本地触发原因与次数。',
  passenger_flow: '按已保存的计数方式进出区域或穿过计数带，观察进入和离开累计变化；留空告警阈值时不要求产生告警。',
  line_crossing: '沿画面箭头穿过有限警戒线，双向规则可往返穿越。',
  region_enter: '从区域外进入区域，并停留至确认时长。',
  region_leave: '先在区域内出现，再走出区域并保持在外。',
  no_mask: '让未佩戴口罩的面部清晰出现在区域内，保持至设定时长；佩戴口罩作为对照。',
  region_intrusion: '进入绘制区域，停留至设定时长。',
  face_detection: '让正脸出现在检测区域内，保持至设定时长。',
  no_helmet: '让未戴安全帽的头部清晰出现在区域内，保持至设定时长；已戴帽作为对照。',
  object_left: '先在空区域建立基准，再放下明显物品、离开画面，等待变化稳定持续到阈值。',
  object_taken: '先对静止的看守物品建立基准，再拿走物品、离开画面，等待变化稳定持续到阈值。',
  motion_detection: '在检测区域内持续走动，时间超过设定阈值。',
  video_occlusion: '遮住检测区域并保持超过设定时长，随后恢复画面。'
}

export function testInstructionForEvent(eventType) {
  return TEST_INSTRUCTIONS[eventType] || '制造符合已保存规则阈值的场景，观察设备是否产生真实事件。'
}

export const SMART_EVENT_MAP = new Map(SMART_EVENT_CATALOG.map(item => [item.id, item]))

export const BUILTIN_SUITES = {
  'builtin-face-detection': {
    capKey: 'builtin_face_model_id',
    confKey: 'builtin_face_default_confidence',
    defaultConfidence: 35,
    label: '内置人脸检测模型',
    events: { face_detection: { ids: [0], names: ['人脸'] } }
  },
  'builtin-helmet-detection': {
    capKey: 'builtin_helmet_model_id',
    confKey: 'builtin_helmet_default_confidence',
    defaultConfidence: 40,
    label: '内置安全帽模型',
    events: { no_helmet: { ids: [1], names: ['未戴安全帽'] } }
  },
  'builtin-mask-detection': {
    capKey: 'builtin_mask_model_id',
    confKey: 'builtin_mask_default_confidence',
    defaultConfidence: 40,
    label: '内置口罩模型',
    events: { no_mask: { ids: [1], names: ['未佩戴口罩'] } }
  },
  'builtin-person-vehicle-6cls': {
    capKey: 'builtin_person_vehicle_model_id',
    confKey: 'builtin_person_vehicle_default_confidence',
    defaultConfidence: 40,
    label: '内置六类人车模型',
    events: Object.fromEntries(PERSON_VEHICLE_EVENT_TYPES.map(t => [t, t === 'illegal_parking'
      ? { ids: [2, 4, 5], names: ['汽车', '公交车', '卡车'] }
      : { ids: [0], names: ['人员'] }]))
  },
  'builtin-fire-smoke': {
    capKey: 'builtin_fire_smoke_model_id',
    confKey: 'builtin_fire_smoke_default_confidence',
    defaultConfidence: 35,
    label: '内置烟火综合模型',
    events: {
      fire: { ids: [0], names: ['火焰'] },
      smoke: { ids: [1], names: ['烟雾'] }
    }
  },
  'builtin-ppe-suite': {
    capKey: 'builtin_ppe_suite_model_id',
    confKey: 'builtin_ppe_suite_default_confidence',
    defaultConfidence: 40,
    label: '内置 PPE 综合模型',
    events: {
      no_helmet: { ids: [1], names: ['未戴安全帽'] },
      no_reflective_vest: { ids: [3], names: ['未穿反光衣'] },
      no_safety_belt: { ids: [5], names: ['未系安全带'] },
      no_uniform: { ids: [7], names: ['未穿工服'] },
      no_gloves: { ids: [9], names: ['未戴手套'] }
    }
  },
  'builtin-behavior-suite': {
    capKey: 'builtin_behavior_suite_model_id',
    confKey: 'builtin_behavior_suite_default_confidence',
    defaultConfidence: 40,
    label: '内置行为异常模型',
    events: {
      smoking: { ids: [0], names: ['抽烟'] },
      phone_call: { ids: [1], names: ['接打电话'] },
      phone_use: { ids: [2], names: ['看手机'] },
      fall: { ids: [3], names: ['摔倒'] },
      sleeping: { ids: [4], names: ['睡岗'] },
      weapon: { ids: [5], names: ['持械'] },
      fighting: { ids: [6], names: ['扭打'] }
    }
  },
  'builtin-kitchen-suite': {
    capKey: 'builtin_kitchen_suite_model_id',
    confKey: 'builtin_kitchen_suite_default_confidence',
    defaultConfidence: 40,
    label: '内置明厨亮灶模型',
    events: {
      no_chef_uniform: { ids: [1], names: ['未穿厨师服'] },
      no_chef_hat: { ids: [3], names: ['未戴厨师帽'] },
      no_chef_mask: { ids: [5], names: ['未戴厨师口罩'] },
      no_mask: { ids: [5], names: ['未戴厨师口罩'] },
      no_gloves: { ids: [7], names: ['未戴手套'] },
      bin_open: { ids: [8], names: ['垃圾桶未盖'] },
      rodent: { ids: [9], names: ['老鼠'] },
      empty_plate: { ids: [10], names: ['空盘'] }
    }
  },
  'builtin-facility-safety': {
    capKey: 'builtin_facility_safety_model_id',
    confKey: 'builtin_facility_safety_default_confidence',
    defaultConfidence: 40,
    label: '内置社区消防模型',
    events: {
      ebike_in_lift: { ids: [0], names: ['电动车'] },
      fire_equipment: { ids: [1], names: ['消防设施'] },
      clutter: { ids: [2], names: ['杂物堆放'] },
      liquid_leak: { ids: [3], names: ['液体泄漏'] },
      unattended_hot_work: { ids: [4, 5], names: ['火焰火花', '人员'] }
    }
  }
}

const PERSON_ALIASES = ['person', 'worker', 'people', '人员']
const FIRE_SPARK_ALIASES = ['fire_spark', 'fire', 'flame', 'spark', 'welding_spark', 'hot_work', '火焰火花', '火焰']

export const EVENT_CLASS_WHITELIST = {
  face_detection: ['face', '人脸'],
  no_helmet: ['no-hardhat', 'no_helmet', '未戴安全帽', '未佩戴安全帽'],
  no_mask: ['tidak_bermasker', 'without_mask', 'no_mask', 'no_chef_mask', '未佩戴口罩', '未戴口罩', '未戴厨师口罩'],
  fire: ['fire', 'flame', '火焰'],
  smoke: ['smoke', '烟雾'],
  no_reflective_vest: ['no_reflective_vest', 'no-safety vest', 'no_vest', 'no-vest', '未穿反光衣', '未佩戴反光衣'],
  no_safety_belt: ['no_safety_belt', 'no_harness', 'no-harness', '未系安全带', '未佩戴安全带'],
  no_uniform: ['no_uniform', 'no_workwear', 'no-uniform', '未穿工服'],
  no_gloves: ['no_gloves', 'no-gloves', '未戴手套'],
  smoking: ['smoking', 'cigarette', '抽烟'],
  phone_call: ['phone_call', 'calling', '接打电话'],
  phone_use: ['phone_use', 'playing_phone', 'using_phone', '看手机'],
  fall: ['fall', 'falling', 'fallen', '摔倒'],
  sleeping: ['sleeping', 'sleep', '睡岗'],
  weapon: ['weapon', 'knife', 'gun', '持械'],
  fighting: ['fighting', 'fight', '扭打'],
  no_chef_uniform: ['no_chef_uniform', '未穿厨师服'],
  no_chef_hat: ['no_chef_hat', '未戴厨师帽'],
  no_chef_mask: ['no_chef_mask', 'no_mask', 'without_mask', '未戴厨师口罩', '未佩戴口罩', '未戴口罩'],
  bin_open: ['bin_open', 'open_bin', 'trash_bin_open', '垃圾桶未盖'],
  rodent: ['rodent', 'rat', 'mouse', '老鼠'],
  empty_plate: ['empty_plate', 'clean_plate', '空盘'],
  ebike_in_lift: ['ebike', 'electric_bicycle', 'scooter', 'motorcycle', '电动车'],
  fire_equipment: ['fire_equipment', 'fire_extinguisher', 'hydrant', '消防设施'],
  clutter: ['clutter', 'debris', 'trash_pile', '杂物堆放'],
  liquid_leak: ['liquid_leak', 'water_leak', 'spill', 'puddle', '液体泄漏']
}

const RUNTIME_LABELS = {
  disabled: '未启用',
  armed: '布防中',
  outside_schedule: '布防时段外',
  waiting_time: '等待设备校时',
  waiting_model: '等待推理结果',
  waiting_video: '等待视频画面',
  waiting_reference: '等待参考画面',
  warming: '参考预热中',
  low_texture: '参考纹理不足',
  reference_invalid: '参考失效',
  waiting_audio: '等待音频',
  audio_warming: '音频预热中',
  audio_disabled: '音频未开启',
  audio_muted: '音频静音',
  audio_testing: '音频测试中',
  invalid_model_classes: '类别不兼容',
  audio_unavailable: '音频不可用',
  audio_error: '音频异常',
  capture_error: '采集故障',
  not_configured: '未配置',
  unsupported: '不支持',
  partial_running: '部分运行',
  waiting: '等待条件',
  error: '故障'
}

const LINKAGE_LABELS = {
  none: '暂无触发',
  pending: '待处理',
  local_only: '仅本地计数',
  recording_queued: '等待事件录像',
  no_upload_sink: '未配置上报通道',
  upload_failed: '上报失败',
  jpeg_failed: '抓图失败',
  http_video_unsupported: 'HTTP 不支持录像',
  pipeline_unavailable: '事件管线不可用',
  queue_full_or_stopped: '队列满或已停止',
  submitted_not_acknowledged: '已提交待确认',
  queued: '已入队待发送',
  published: '已发布待确认',
  broker_acked: 'Broker 已确认',
  platform_acked: '平台已确认',
  delivery_failed: '投递失败'
}

export function formatRuntimeState(state) {
  return RUNTIME_LABELS[state] || (state ? `状态：${state}` : '未确认')
}

export function formatLinkageStatus(status) {
  return LINKAGE_LABELS[status] || (status ? status : '暂无触发')
}

export function eventLabel(eventType) {
  return SMART_EVENT_MAP.get(eventType)?.name || eventType
}

export function defaultCountThreshold(eventType) {
  if (eventType === 'over_occupancy' || eventType === 'under_occupancy') return 1
  if (eventType === 'crowd_gathering') return 3
  if (eventType === 'crowd_density') return 30
  return undefined
}

export function preferredBuiltinBinding(eventType, capabilities = {}) {
  const cap = capabilities || {}
  if (eventType === 'face_detection' && cap.builtin_face_model_id) {
    return {
      modelId: cap.builtin_face_model_id,
      confidence: cap.builtin_face_default_confidence ?? 35,
      ids: [0],
      names: ['人脸']
    }
  }
  if (eventType === 'no_helmet') {
    if (cap.builtin_ppe_suite_model_id) {
      return {
        modelId: cap.builtin_ppe_suite_model_id,
        confidence: cap.builtin_ppe_suite_default_confidence ?? 40,
        ids: [1],
        names: ['未戴安全帽']
      }
    }
    if (cap.builtin_helmet_model_id) {
      return {
        modelId: cap.builtin_helmet_model_id,
        confidence: cap.builtin_helmet_default_confidence ?? 40,
        ids: [1],
        names: ['未戴安全帽']
      }
    }
  }
  if (eventType === 'no_mask') {
    if (cap.builtin_mask_model_id) {
      return {
        modelId: cap.builtin_mask_model_id,
        confidence: cap.builtin_mask_default_confidence ?? 40,
        ids: [1],
        names: ['未佩戴口罩']
      }
    }
    if (cap.builtin_kitchen_suite_model_id) {
      return {
        modelId: cap.builtin_kitchen_suite_model_id,
        confidence: cap.builtin_kitchen_suite_default_confidence ?? 40,
        ids: [5],
        names: ['未戴厨师口罩']
      }
    }
  }
  const suiteOrder = [
    'builtin-fire-smoke',
    'builtin-ppe-suite',
    'builtin-behavior-suite',
    'builtin-kitchen-suite',
    'builtin-facility-safety',
    'builtin-person-vehicle-6cls'
  ]
  for (const modelId of suiteOrder) {
    const suite = BUILTIN_SUITES[modelId]
    if (cap[suite.capKey] && suite.events[eventType]) {
      // no_mask/no_gloves in kitchen_suite only auto-bind when explicitly chosen or ppe_suite absent
      if (modelId === 'builtin-kitchen-suite' && (eventType === 'no_mask' || eventType === 'no_gloves')) continue
      return {
        modelId: cap[suite.capKey],
        confidence: cap[suite.confKey] ?? suite.defaultConfidence,
        ids: [...suite.events[eventType].ids],
        names: [...suite.events[eventType].names]
      }
    }
  }
  return null
}

export function bindBuiltinModels(rule, capabilities = {}) {
  if (!rule || !rule.parameters || typeof rule.parameters !== 'object') return rule
  if (!ruleNeedsModel(rule.event_type)) {
    rule.model_id = ''
    return rule
  }
  const auto = preferredBuiltinBinding(rule.event_type, capabilities)
  if (rule.event_type === 'face_detection' && auto) {
    rule.model_id = auto.modelId
    rule.parameters.class_ids = [...auto.ids]
    rule.parameters.class_names = [...auto.names]
    return rule
  }
  if (!rule.model_id && auto) {
    rule.model_id = auto.modelId
    rule.parameters.class_ids = [...auto.ids]
    rule.parameters.class_names = [...auto.names]
    return rule
  }
  if (rule.model_id === 'builtin-person-vehicle-6cls' && PERSON_VEHICLE_EVENT_TYPES.includes(rule.event_type)) {
    if (!Array.isArray(rule.parameters.class_ids) || !rule.parameters.class_ids.length) {
      const def = BUILTIN_SUITES['builtin-person-vehicle-6cls'].events[rule.event_type]
      rule.parameters.class_ids = [...def.ids]
      rule.parameters.class_names = [...def.names]
    } else if (Array.isArray(rule.parameters.class_names)) {
      rule.parameters.class_names = rule.parameters.class_names.map((name, i) => {
        const cid = rule.parameters.class_ids[i]
        return Number.isInteger(cid) && cid >= 0 && cid < 6 && String(name).toLowerCase() === PERSON_VEHICLE_ENGLISH[cid]
          ? PERSON_VEHICLE_CLASSES[cid]
          : name
      })
    }
  }
  return rule
}

export function resolveRuleClassOptions(eventType, modelId, capabilities = {}, deviceModels = []) {
  if (modelId === 'builtin-person-vehicle-6cls') {
    const allowedIds = PERSON_ONLY_SIX_CLASS_TYPES.includes(eventType)
      ? [0]
      : eventType === 'illegal_parking'
        ? [1, 2, 3, 4, 5]
        : [0, 1, 2, 3, 4, 5]
    return allowedIds.map(id => ({ id, name: PERSON_VEHICLE_CLASSES[id] }))
  }
  if (BUILTIN_SUITES[modelId]?.events?.[eventType]) {
    const spec = BUILTIN_SUITES[modelId].events[eventType]
    return spec.ids.map((id, i) => ({ id, name: spec.names[i] }))
  }
  const match = (deviceModels || []).find(m => m && (m.modelId === modelId || m.id === modelId))
  const caps = match?.capabilities || match?.classes
  if (Array.isArray(caps) && caps.length) {
    return caps.map((name, id) => ({ id, name: String(name) }))
  }
  return []
}

export function buildNewSmartRule(eventType, capabilities = {}, modelId = '', now = new Date()) {
  const meta = SMART_EVENT_MAP.get(eventType)
  const localDate = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`
  const suffix = `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`
  const safeId = `rule-${eventType.replace(/[^a-zA-Z0-9_-]/g, '').slice(0, 24)}-${suffix}`.slice(0, 64)
  const isAudio = isAudioType(eventType)
  const isStatic = isStaticObjectType(eventType)
  const isModelFreeVideo = MODEL_FREE_VIDEO_TYPES.includes(eventType)
  const isLine = eventType === 'line_crossing' || eventType === 'passenger_flow'
  const threshold = defaultCountThreshold(eventType)
  const auto = preferredBuiltinBinding(eventType, capabilities)

  const parameters = {
    abnormal_audio_input: isAudio,
    sound_intensity_rises_steeply: isAudio,
    sound_intensity_drops_sharply: isAudio,
    sensitivity1: isAudio || isStatic || isModelFreeVideo ? 50 : 50,
    sensitivity2: isAudio ? 50 : 0,
    sound_intensity_threshold: isAudio ? 50 : 0,
    confidence: ruleNeedsModel(eventType) ? (auto?.confidence ?? 40) : 0,
    duration_seconds: meta?.defaultDuration ?? 0,
    direction: eventType === 'fire_equipment' ? 'out' : 'both'
  }

  if (isAudio) {
    parameters.geometry = { points: [] }
    parameters.low_level_enabled = false
    parameters.low_level_dbfs = -50
    parameters.low_level_seconds = 10
  } else if (eventType === 'passenger_flow' && capabilities?.people_flow_region_supported === true) {
    parameters.counting_mode = 'region'
    parameters.flow_shape = 'polygon'
    parameters.geometry = {
      points: [
        { x: 0.15, y: 0.15 },
        { x: 0.85, y: 0.15 },
        { x: 0.85, y: 0.85 },
        { x: 0.15, y: 0.85 }
      ]
    }
  } else if (isLine) {
    parameters.geometry = { points: [{ x: 0.2, y: 0.5 }, { x: 0.8, y: 0.5 }] }
  } else {
    parameters.geometry = {
      points: [
        { x: 0.15, y: 0.15 },
        { x: 0.85, y: 0.15 },
        { x: 0.85, y: 0.85 },
        { x: 0.15, y: 0.85 }
      ]
    }
  }

  if (isModelFreeVideo || isStatic) {
    parameters.motion_area_percent = 3
  }
  if (threshold !== undefined) {
    parameters.count_threshold = threshold
  }
  if (ruleNeedsModel(eventType)) {
    parameters.cooldown_seconds = 60
  } else if (!isAudio) {
    parameters.cooldown_seconds = 60
  }

  const rule = {
    id: safeId,
    name: meta?.name || eventType,
    event_type: eventType,
    model_id: ruleNeedsModel(eventType) ? (modelId || '') : '',
    enabled: false,
    parameters,
    schedule_time: {
      frequency: '每天',
      anchor_date: localDate,
      time_periods: [{ start: '00:00', end: '24:00' }]
    },
    linkage_mode: {
      email_linkage: false,
      upload_center: false,
      alarm_output: false,
      recording: false,
      storage: false
    }
  }

  return bindBuiltinModels(rule, capabilities)
}

export function isAxisAlignedRectangle(points) {
  if (!Array.isArray(points) || points.length !== 4) return false
  for (let i = 0; i < 4; i++) {
    const a = points[i]
    const b = points[(i + 1) % 4]
    if (Math.abs(a.x - b.x) > 1e-6 && Math.abs(a.y - b.y) > 1e-6) return false
  }
  return polygonArea(points) >= 0.002 - 1e-9
}

export function polygonArea(points) {
  let area = 0
  for (let i = 0; i < points.length; i++) {
    const a = points[i]
    const b = points[(i + 1) % points.length]
    area += a.x * b.y - b.x * a.y
  }
  return Math.abs(area)
}

export function isStrictlyConvexPolygon(points) {
  if (!Array.isArray(points) || points.length < 3 || points.length > 8) return false
  let sign = 0
  for (let i = 0; i < points.length; i++) {
    const a = points[i]
    const b = points[(i + 1) % points.length]
    for (let j = 0; j < points.length; j++) {
      if (j === i || j === (i + 1) % points.length) continue
      const p = points[j]
      const cross = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)
      if (Math.abs(cross) < 1e-5 || (sign && cross * sign <= 0)) return false
      sign = cross
    }
  }
  return polygonArea(points) >= 0.002 - 1e-9
}

function orient(a, b, c) {
  return (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
}

function onSegment(a, b, p) {
  return p.x >= Math.min(a.x, b.x) - 1e-9 && p.x <= Math.max(a.x, b.x) + 1e-9 &&
    p.y >= Math.min(a.y, b.y) - 1e-9 && p.y <= Math.max(a.y, b.y) + 1e-9
}

function segmentsIntersect(a, b, c, d) {
  const d1 = orient(c, d, a)
  const d2 = orient(c, d, b)
  const d3 = orient(a, b, c)
  const d4 = orient(a, b, d)
  if (((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) return true
  if (Math.abs(d1) < 1e-9 && onSegment(c, d, a)) return true
  if (Math.abs(d2) < 1e-9 && onSegment(c, d, b)) return true
  if (Math.abs(d3) < 1e-9 && onSegment(a, b, c)) return true
  return Math.abs(d4) < 1e-9 && onSegment(a, b, d)
}

export function isSimplePolygon(points) {
  if (!Array.isArray(points) || points.length < 3 || points.length > 8) return false
  const n = points.length
  for (let i = 0; i < n; i++) {
    const j = (i + 1) % n
    if (Math.hypot(points[i].x - points[j].x, points[i].y - points[j].y) < 1e-4) return false
  }
  for (let i = 0; i < n; i++) {
    const i2 = (i + 1) % n
    for (let j = i + 1; j < n; j++) {
      const j2 = (j + 1) % n
      if (i === j || i2 === j || j2 === i) continue
      if (segmentsIntersect(points[i], points[i2], points[j], points[j2])) return false
    }
  }
  return polygonArea(points) >= 0.002 - 1e-9
}

export function validateSmartGeometry(geometry, eventType, countingMode = null, flowShape = null) {
  if (!geometry || typeof geometry !== 'object' || !Array.isArray(geometry.points)) {
    throw new Error('geometry.points 必须为顶点数组')
  }
  const points = geometry.points
  if (isAudioType(eventType)) {
    if (points.length > 0) throw new Error('音频异常规则禁止配置非空检测区域顶点')
    return
  }
  for (const pt of points) {
    if (!pt || !Number.isFinite(pt.x) || !Number.isFinite(pt.y) || pt.x < 0 || pt.x > 1 || pt.y < 0 || pt.y > 1) {
      throw new Error('检测区域顶点坐标须在 0～1 范围内')
    }
  }
  const n = points.length
  const isFlow = eventType === 'passenger_flow'
  if (eventType === 'line_crossing' || (isFlow && !countingMode)) {
    if (n !== 2) throw new Error('警戒线必须恰好包含 2 个顶点')
    if (Math.hypot(points[0].x - points[1].x, points[0].y - points[1].y) < 0.05 - 1e-9) {
      throw new Error('警戒线过短（长度需 ≥ 0.05）')
    }
    return
  }
  if (isFlow && countingMode === 'directional') {
    if (n === 2) {
      if (flowShape === 'polygon') throw new Error('多边形模式需 3～8 个顶点')
      if (Math.hypot(points[0].x - points[1].x, points[0].y - points[1].y) < 0.05 - 1e-9) {
        throw new Error('警戒线过短（长度需 ≥ 0.05）')
      }
      return
    }
    if (flowShape === 'line') throw new Error('直线模式仅允许 2 个顶点')
    if (!isSimplePolygon(points)) throw new Error('定向人流多边形须为 3～8 点不自交简单多边形且面积 ≥ 0.002')
    return
  }
  if (isFlow && countingMode === 'region') {
    if (!isSimplePolygon(points)) throw new Error('区域人流须为 3～8 点不自交简单多边形且面积 ≥ 0.002')
    return
  }
  if (MODEL_FREE_VIDEO_TYPES.includes(eventType) || STATIC_OBJECT_TYPES.includes(eventType)) {
    if (!isAxisAlignedRectangle(points)) throw new Error('无模型视频/静物规则必须是 4 点轴对齐水平矩形且面积 ≥ 0.002')
    return
  }
  if (!isStrictlyConvexPolygon(points)) throw new Error('区域必须为按序非自交的严格凸多边形（3～8 点，面积 ≥ 0.002）')
}

function parseMinute(raw, allowEnd) {
  let value = String(raw || '')
  if (/^\d{2}:\d{2}:00$/.test(value)) value = value.slice(0, 5)
  if (allowEnd && value === '24:00') return 1440
  if (!TIME_RE.test(value)) throw new Error('时段格式须为 HH:mm（结束时间支持 24:00）')
  return Number(value.slice(0, 2)) * 60 + Number(value.slice(3, 5))
}

function validateSegments(list, skip = 0) {
  if (!Array.isArray(list) || list.length - skip > 8) throw new Error('单行最多允许 8 个布防时段')
  const ranges = list.slice(skip).map(seg => {
    if (!seg || typeof seg !== 'object' || Object.keys(seg).length !== 2 || !('start' in seg) || !('end' in seg)) {
      throw new Error('时段对象仅允许 start 和 end 两个字段')
    }
    const start = parseMinute(seg.start, false)
    const end = parseMinute(seg.end, true)
    if (end <= start) throw new Error('结束时间必须晚于开始时间')
    return { start, end }
  }).sort((a, b) => a.start - b.start)
  for (let i = 1; i < ranges.length; i++) {
    if (ranges[i].start < ranges[i - 1].end) throw new Error('同日内布防时段不能重叠')
  }
}

export function validateSmartSchedule(schedule) {
  if (!schedule || typeof schedule !== 'object') throw new Error('布防时段不能为空')
  const dateStr = String(schedule.anchor_date || '')
  if (!DATE_RE.test(dateStr) || dateStr < '1970-01-01' || dateStr > '9999-12-31') {
    throw new Error('anchor_date 格式须为合法 yyyy-MM-dd')
  }
  const parsedDate = new Date(`${dateStr}T00:00:00Z`)
  if (!Number.isFinite(parsedDate.getTime()) || parsedDate.toISOString().slice(0, 10) !== dateStr) {
    throw new Error('anchor_date 不是合法公历日期')
  }
  const p = schedule.time_periods
  if (schedule.frequency === '每天') {
    validateSegments(p, 0)
    return
  }
  if (schedule.frequency === '隔天') {
    if (!Array.isArray(p) || !p[0] || !Number.isInteger(p[0].interval) || p[0].interval < 1 || p[0].interval > 365) {
      throw new Error('隔天计划 interval 须为 1～365 整数')
    }
    validateSegments(p, 1)
    return
  }
  if (schedule.frequency === '每周' || schedule.frequency === '每月') {
    const maxRows = schedule.frequency === '每周' ? 7 : 31
    const key = schedule.frequency === '每周' ? 'weekday' : 'day'
    if (!Array.isArray(p) || p.length > maxRows) throw new Error('布防行数超过上限')
    const seen = new Set()
    for (const row of p) {
      if (!Array.isArray(row) || !row[0] || !Number.isInteger(row[0][key]) || row[0][key] < 1 || row[0][key] > maxRows) {
        throw new Error(`布防行首项须为合法 ${key}`)
      }
      if (seen.has(row[0][key])) throw new Error('布防日期重复')
      seen.add(row[0][key])
      validateSegments(row, 1)
    }
    return
  }
  throw new Error('布防频率仅支持 每天/隔天/每周/每月')
}

export function hasAnyArmingPeriod(schedule) {
  const p = schedule?.time_periods
  if (!Array.isArray(p)) return false
  return p.some(row => Array.isArray(row)
    ? row.some(seg => seg && seg.start && seg.end)
    : Boolean(row && row.start && row.end))
}

export function countActiveModels(rules = []) {
  const active = new Set()
  for (const r of rules) {
    if (r?.enabled && ruleNeedsModel(r.event_type) && r.model_id) {
      active.add(r.model_id)
    }
  }
  return active.size
}

export function estimateRulesBytes(rules = []) {
  return new TextEncoder().encode(JSON.stringify(rules)).length
}

export function serializeCanonicalSmartRule(rule) {
  const eventType = rule.event_type
  const isAudio = isAudioType(eventType)
  const isFlow = eventType === 'passenger_flow'
  const src = rule.parameters || {}

  const params = {
    abnormal_audio_input: Boolean(src.abnormal_audio_input),
    sound_intensity_rises_steeply: Boolean(src.sound_intensity_rises_steeply),
    sound_intensity_drops_sharply: Boolean(src.sound_intensity_drops_sharply),
    sensitivity1: Math.round(Number(src.sensitivity1 ?? 0)),
    sensitivity2: Math.round(Number(src.sensitivity2 ?? 0)),
    sound_intensity_threshold: Math.round(Number(src.sound_intensity_threshold ?? 0)),
    confidence: Math.round(Number(src.confidence ?? 0)),
    duration_seconds: Math.round(Number(src.duration_seconds ?? 0)),
    direction: ['both', 'in', 'out'].includes(src.direction) ? src.direction : 'both'
  }

  if (isAudio) {
    params.geometry = { points: [] }
    if (src.low_level_enabled !== undefined) params.low_level_enabled = Boolean(src.low_level_enabled)
    if (src.low_level_dbfs !== undefined) params.low_level_dbfs = Math.round(Number(src.low_level_dbfs))
    if (src.low_level_seconds !== undefined) params.low_level_seconds = Math.round(Number(src.low_level_seconds))
  } else if (src.geometry && Array.isArray(src.geometry.points)) {
    params.geometry = {
      points: src.geometry.points.map(pt => ({
        x: Math.round(Number(pt.x) * 1000) / 1000,
        y: Math.round(Number(pt.y) * 1000) / 1000
      }))
    }
  }

  if (Array.isArray(src.class_ids) && src.class_ids.length) {
    params.class_ids = src.class_ids.map(id => Math.round(Number(id)))
    params.class_names = (src.class_names || []).map(name => String(name))
  }
  if (src.cooldown_seconds !== undefined && src.cooldown_seconds !== null && src.cooldown_seconds !== '') {
    params.cooldown_seconds = Math.round(Number(src.cooldown_seconds))
  }
  if (src.motion_area_percent !== undefined && src.motion_area_percent !== null && src.motion_area_percent !== '') {
    params.motion_area_percent = Number(src.motion_area_percent)
  }
  if (countThresholdRange(eventType) && src.count_threshold !== undefined && src.count_threshold !== null && src.count_threshold !== '') {
    params.count_threshold = Math.round(Number(src.count_threshold))
  }
  if (isFlow && src.counting_mode) {
    params.counting_mode = src.counting_mode
    if (src.flow_shape) params.flow_shape = src.flow_shape
    if (src.counting_mode === 'directional' && (params.geometry?.points?.length || 0) >= 3) {
      params.entry_edge = Math.round(Number(src.entry_edge ?? 0))
      params.exit_edge = Math.round(Number(src.exit_edge ?? 1))
    }
  }

  const sched = rule.schedule_time || {}
  const link = rule.linkage_mode || {}
  return {
    id: String(rule.id || ''),
    name: String(rule.name || '').trim(),
    event_type: eventType,
    model_id: ruleNeedsModel(eventType) ? String(rule.model_id || '') : '',
    enabled: Boolean(rule.enabled),
    parameters: params,
    schedule_time: {
      frequency: sched.frequency || '每天',
      anchor_date: sched.anchor_date || '2026-12-23',
      time_periods: JSON.parse(JSON.stringify(sched.time_periods || []))
    },
    linkage_mode: {
      email_linkage: Boolean(link.email_linkage),
      upload_center: Boolean(link.upload_center),
      alarm_output: false,
      recording: Boolean(link.recording),
      storage: Boolean(link.storage)
    }
  }
}

export function validateEventClassWhitelist(eventType, classNames = []) {
  if (!Array.isArray(classNames) || !classNames.length) return false
  if (eventType === 'unattended_hot_work') {
    if (classNames.length !== 2) return false
    let fire = 0
    let person = 0
    for (const raw of classNames) {
      const low = String(raw).toLowerCase()
      if (FIRE_SPARK_ALIASES.includes(low)) fire++
      else if (PERSON_ALIASES.includes(low)) person++
    }
    return fire === 1 && person === 1
  }
  const allowed = EVENT_CLASS_WHITELIST[eventType]
  if (!allowed) return true
  if (CENTER_POINT_SINGLE_CLASS_TYPES.includes(eventType)) {
    return classNames.length === 1 && allowed.includes(String(classNames[0]).toLowerCase())
  }
  return classNames.every(name => allowed.includes(String(name).toLowerCase()))
}

export function validateAndNormalizeSmartConfig({ revision, rules }, capabilities = {}) {
  if (!Number.isInteger(revision) || revision < 0) throw new Error('配置 revision 必须为非负整数')
  if (revision >= MAX_REVISION) throw new Error('配置 revision 已达上限 1000000000，请先排查设备状态')
  if (!Array.isArray(rules)) throw new Error('rules 必须为数组')
  const maxRules = Number.isInteger(capabilities?.max_rules) && capabilities.max_rules > 0 ? Math.min(24, capabilities.max_rules) : MAX_RULES_LIMIT
  const maxEnabled = Number.isInteger(capabilities?.max_enabled_rules) && capabilities.max_enabled_rules > 0 ? Math.min(24, capabilities.max_enabled_rules) : MAX_ENABLED_RULES_LIMIT
  const maxModels = Number.isInteger(capabilities?.max_concurrent_models) && capabilities.max_concurrent_models > 0 ? Math.min(8, capabilities.max_concurrent_models) : MAX_CONCURRENT_MODELS_LIMIT
  if (rules.length > maxRules) throw new Error(`最多保存 ${maxRules} 条规则`)

  const canonicalRules = rules.map(serializeCanonicalSmartRule)
  const seenIds = new Set()
  const encoder = new TextEncoder()

  for (const r of canonicalRules) {
    if (!IDENTIFIER_RE.test(r.id)) throw new Error(`规则 ID 无效：${r.id}`)
    if (r.id.startsWith('ordinary_')) throw new Error(`规则 ID 禁止使用保留前缀 ordinary_：${r.id}`)
    if (seenIds.has(r.id)) throw new Error(`规则 ID 重复：${r.id}`)
    seenIds.add(r.id)
    if (!r.name || encoder.encode(r.name).length > 96 || CTRL_RE.test(r.name)) {
      throw new Error(`规则「${r.name || r.id}」名称须为 1～96 字节非空白且不含控制字符`)
    }
    if (!SMART_EVENT_MAP.has(r.event_type)) throw new Error(`未知事件类型：${r.event_type}`)
    if (r.enabled && isDraftOnlyType(r.event_type)) {
      throw new Error(`「${eventLabel(r.event_type)}」为草稿占位类型，不可启用`)
    }
    if (r.enabled && Array.isArray(capabilities?.execution_event_types) && !capabilities.execution_event_types.includes(r.event_type)) {
      throw new Error(`当前固件不支持执行「${eventLabel(r.event_type)}」`)
    }

    const p = r.parameters
    if (isAudioType(r.event_type)) {
      if (r.enabled && !p.abnormal_audio_input && !p.sound_intensity_rises_steeply && !p.sound_intensity_drops_sharply && !p.low_level_enabled) {
        throw new Error(`「${r.name}」启用时至少需开启一项音频检测开关`)
      }
      if (p.low_level_dbfs !== undefined && (!Number.isInteger(p.low_level_dbfs) || p.low_level_dbfs < -100 || p.low_level_dbfs > -10)) {
        throw new Error(`「${r.name}」低电平阈值须为 -100～-10 dBFS`)
      }
      if (p.low_level_seconds !== undefined && (!Number.isInteger(p.low_level_seconds) || p.low_level_seconds < 1 || p.low_level_seconds > 60)) {
        throw new Error(`「${r.name}」低电平持续时间须为 1～60 秒`)
      }
      if (Object.values(r.linkage_mode).some(Boolean)) {
        throw new Error(`「${r.name}」音频规则禁止开启任何联动`)
      }
    }
    if (isDraftOnlyType(r.event_type) && Object.values(r.linkage_mode).some(Boolean)) {
      throw new Error(`「${r.name}」草稿占位规则禁止开启联动`)
    }
    if (r.linkage_mode.recording && !r.linkage_mode.upload_center) {
      throw new Error(`「${r.name}」开启事件录像时必须同时开启上报中心`)
    }
    if (r.enabled && !isAudioType(r.event_type)) {
      if (MODEL_FREE_VIDEO_TYPES.includes(r.event_type) && (p.duration_seconds < 1 || p.duration_seconds > 60)) {
        throw new Error(`「${r.name}」持续时间须为 1～60 秒`)
      } else if (DURATION_MIN_ONE_SET.has(r.event_type) && p.duration_seconds < 1) {
        throw new Error(`「${r.name}」持续时间须为 1～3600 秒`)
      }
      if ((MODEL_FREE_VIDEO_TYPES.includes(r.event_type) || STATIC_OBJECT_TYPES.includes(r.event_type)) && p.sensitivity1 < 1) {
        throw new Error(`「${r.name}」灵敏度须为 1～100`)
      }
      if (!p.geometry?.points?.length) {
        throw new Error(`「${r.name}」启用前请先绘制检测区域或警戒线`)
      }
      validateSmartGeometry(p.geometry, r.event_type, p.counting_mode || null, p.flow_shape || null)
      if (r.event_type === 'passenger_flow' && p.counting_mode === 'directional' && p.geometry.points.length >= 3) {
        if (!Number.isInteger(p.entry_edge) || !Number.isInteger(p.exit_edge) || p.entry_edge === p.exit_edge) {
          throw new Error(`「${r.name}」多边形定向人流须设置不同的进入边与离开边`)
        }
      }
    } else if (p.geometry?.points?.length) {
      validateSmartGeometry(p.geometry, r.event_type, p.counting_mode || null, p.flow_shape || null)
    }

    const tRange = countThresholdRange(r.event_type)
    if (p.count_threshold !== undefined) {
      if (!tRange || !Number.isInteger(p.count_threshold) || p.count_threshold < tRange[0] || p.count_threshold > tRange[1]) {
        throw new Error(`「${r.name}」阈值须为 ${tRange?.[0]}～${tRange?.[1]} 整数`)
      }
    } else if (r.enabled && tRange && r.event_type !== 'passenger_flow') {
      throw new Error(`「${r.name}」启用前请填写数量阈值`)
    }

    if (r.enabled && ruleNeedsModel(r.event_type) && r.model_id) {
      if (!p.class_ids?.length || !p.class_names?.length) {
        throw new Error(`「${r.name}」请先选择检测类别`)
      }
      if (r.model_id === 'builtin-person-vehicle-6cls') {
        if (PERSON_ONLY_SIX_CLASS_TYPES.includes(r.event_type) && (p.class_ids.length !== 1 || p.class_ids[0] !== 0)) {
          throw new Error(`「${r.name}」绑定六类模型时仅允许选择「人员」`)
        }
        if (r.event_type === 'illegal_parking' && p.class_ids.includes(0)) {
          throw new Error(`「${r.name}」车辆禁停不可绑定「人员」`)
        }
      } else if (!BUILTIN_SUITES[r.model_id]) {
        if (r.event_type === 'passenger_flow' && p.counting_mode && (p.class_names.length !== 1 || !PERSON_ALIASES.includes(p.class_names[0].toLowerCase()))) {
          throw new Error(`「${r.name}」客流模式仅允许选择 1 个人员类`)
        }
        if (OCCUPANCY_TYPES.includes(r.event_type) && p.class_names.length !== 1) {
          throw new Error(`「${r.name}」人数规则仅允许选择 1 个类别`)
        }
        if (CENTER_POINT_SINGLE_CLASS_TYPES.includes(r.event_type) || r.event_type === 'unattended_hot_work') {
          if (!validateEventClassWhitelist(r.event_type, p.class_names)) {
            throw new Error(`「${r.name}」所选类别未命中 4.11.7 白名单`)
          }
        }
      }
    }
    validateSmartSchedule(r.schedule_time)
  }

  const enabledCount = canonicalRules.filter(r => r.enabled).length
  if (enabledCount > maxEnabled) throw new Error(`同时启用的规则不能超过 ${maxEnabled} 条`)
  const activeModels = countActiveModels(canonicalRules)
  if (activeModels > maxModels) throw new Error(`同时激活的推理模型不能超过 ${maxModels} 个`)
  const bytes = estimateRulesBytes(canonicalRules)
  if (bytes > MAX_RULES_BYTES) throw new Error(`rules 序列化后为 ${bytes} 字节，超过 36000 字节上限`)
  return { revision, rules: canonicalRules, bytes }
}

export function buildSmartCatalogCards(config) {
  const rules = Array.isArray(config?.rules) ? config.rules : []
  const runtime = Array.isArray(config?.runtime) ? config.runtime : []
  const capabilities = config?.capabilities || {}
  const execTypes = Array.isArray(capabilities.execution_event_types) ? capabilities.execution_event_types : null

  return SMART_PRESET_EVENT_CATALOG.map(meta => {
    const matches = rules.filter(r => r.event_type === meta.id)
    const singleRule = matches.length === 1 ? matches[0] : null
    const runtimeList = matches.map(r => runtime.find(rt => rt.id === r.id)).filter(Boolean)
    const singleRuntime = singleRule ? runtime.find(rt => rt.id === singleRule.id) : null
    const supported = !meta.draftOnly && (execTypes === null || execTypes.includes(meta.id))
    const configurable = !meta.draftOnly
    const enabledCount = matches.filter(r => r.enabled).length
    const triggerCount = runtimeList.reduce((sum, rt) => sum + Number(rt.trigger_count || 0), 0)
    const armed = runtimeList.some(rt => rt.state === 'armed')
    const waitingRef = runtimeList.some(rt => ['waiting_reference', 'warming', 'reference_invalid', 'low_texture'].includes(rt.state))

    let stateText = '未配置'
    let tone = 'idle'
    if (meta.draftOnly) {
      stateText = '待接入'
      tone = 'muted'
    } else if (!supported) {
      stateText = '固件未支持'
      tone = 'muted'
    } else if (matches.length === 0) {
      stateText = '未配置'
      tone = 'idle'
    } else if (armed) {
      stateText = enabledCount < matches.length ? `部分运行 ${enabledCount}/${matches.length}` : '布防中'
      tone = 'running'
    } else if (waitingRef) {
      stateText = formatRuntimeState(runtimeList.find(rt => ['waiting_reference', 'warming', 'reference_invalid', 'low_texture'].includes(rt.state))?.state)
      tone = 'amber'
    } else if (singleRuntime?.state) {
      stateText = formatRuntimeState(singleRuntime.state)
      tone = singleRule.enabled ? 'blue' : 'idle'
    } else if (enabledCount > 0) {
      stateText = `已启用 ${enabledCount}/${matches.length}`
      tone = 'blue'
    } else {
      stateText = '已配置 · 未启用'
      tone = 'blue'
    }

    return {
      ...meta,
      rules: matches,
      singleRule,
      supported,
      configurable,
      checked: singleRule ? singleRule.enabled === true : false,
      canQuickToggle: Boolean(singleRule && supported && (singleRule.enabled || !meta.draftOnly)),
      enabledCount,
      triggerCount,
      armed,
      tone,
      stateText
    }
  })
}

export function buildQuickFullGeometry(eventType, countingMode = null, flowShape = null) {
  if (isAudioType(eventType)) return { points: [] }
  const isLineMode = eventType === 'line_crossing'
    || (eventType === 'passenger_flow' && (!countingMode || (countingMode === 'directional' && flowShape !== 'polygon')))
  if (isLineMode) {
    return {
      points: [
        { x: 0.15, y: 0.5 },
        { x: 0.85, y: 0.5 }
      ]
    }
  }
  return {
    points: [
      { x: 0.02, y: 0.025 },
      { x: 0.98, y: 0.025 },
      { x: 0.98, y: 0.975 },
      { x: 0.02, y: 0.975 }
    ]
  }
}

/** The device saves a full snapshot. Keep the draft until the current revision and all rules are confirmed. */
export function verifySmartReadback(expected, saved, confirmed) {
  if (!saved?.saved || !Number.isInteger(saved.revision) || !Array.isArray(confirmed?.rules)
      || saved.revision !== confirmed.revision) throw new Error('设备配置已变化，请重新读取并确认')
  const canonical = rules => JSON.stringify(rules.map(serializeCanonicalSmartRule)
    .sort((a, b) => a.id.localeCompare(b.id)))
  if (canonical(expected.rules) !== canonical(confirmed.rules)) throw new Error('规则回读与保存内容不符，请重新读取并确认')
  return confirmed
}
