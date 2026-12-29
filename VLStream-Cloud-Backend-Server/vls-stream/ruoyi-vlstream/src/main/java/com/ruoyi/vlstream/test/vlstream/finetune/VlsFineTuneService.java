package com.ruoyi.vlstream.test.vlstream.finetune;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.LoginHelper;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.test.vlstream.compute.CloudTrainingService;
import com.ruoyi.vlstream.test.vlstream.compute.ComputeRequests;
import com.ruoyi.vlstream.test.vlstream.service.RemoteTrainingService;
import com.ruoyi.vlstream.test.vlstream.data.DataManagementService;
import com.ruoyi.vlstream.test.vlstream.data.DataRequests;
import com.ruoyi.vlstream.test.vlstream.data.DatasetVersion;
import com.ruoyi.vlstream.test.vlstream.data.LocalAutoLabelClient;
import com.ruoyi.vlstream.test.vlstream.mapper.VlsAlgorithmMapper;
import com.ruoyi.vlstream.test.vlstream.mapper.VlsAlgorithmModelMapper;
import com.ruoyi.vlstream.test.vlstream.mapper.VlsAnnotationImageMapper;
import com.ruoyi.vlstream.test.vlstream.mapper.VlsAnnotationInstanceMapper;
import com.ruoyi.vlstream.test.vlstream.mapper.VlsAnnotationLabelMapper;
import com.ruoyi.vlstream.test.vlstream.enums.AlgorithmTrainingStatusEnum;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.Algorithm;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.AlgorithmModel;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.AlgorithmTraining;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.AnnotationImage;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.AnnotationInstance;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.AnnotationLabel;
import com.ruoyi.vlstream.test.vlstream.service.IVlsAlgorithmTrainingService;
import com.ruoyi.vlstream.test.vlstream.service.TrainingPublicationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 参考 VLStream-Cloud-V2 的视频抽帧/数据集一键微调工作台服务。
 * 支持：自动递增语义版本号、实时流/录像/数据集三种源、样本审查剔除、自动冻结划分并直调 CloudTrainingService 发起微调。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VlsFineTuneService {

    private final FineTuneSessionMapper sessionMapper;
    private final VlsAlgorithmModelMapper modelMapper;
    private final VlsAlgorithmMapper algorithmMapper;
    private final VlsAnnotationImageMapper imageMapper;
    private final VlsAnnotationInstanceMapper instanceMapper;
    private final VlsAnnotationLabelMapper labelMapper;
    private final IVlsAlgorithmTrainingService trainingService;
    private final DataManagementService dataManagementService;
    private final CloudTrainingService cloudTrainingService;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private LocalAutoLabelClient localAutoLabelClient;

    @Autowired(required = false)
    private TrainingPublicationService trainingPublicationService;

    public String currentTenant() {
        try {
            return StringUtils.defaultIfBlank(TenantContextHolder.getTenantId(), "000000");
        } catch (Exception ex) {
            return "000000";
        }
    }

    public Long currentActorId() {
        try {
            String raw = LoginHelper.getUserId();
            return StringUtils.isNumeric(raw) ? Long.valueOf(raw) : null;
        } catch (Exception ex) {
            return null;
        }
    }

    /**
     * 参考 VLStream-Cloud-V2 compute_next_model_version：计算目标算法下一个语义版本号。
     */
    public Map<String, Object> nextVersion(Long algorithmId) {
        String tenant = currentTenant();
        LambdaQueryWrapper<AlgorithmModel> q = new LambdaQueryWrapper<AlgorithmModel>()
                .eq(AlgorithmModel::getTenantId, tenant)
                .eq(algorithmId != null, AlgorithmModel::getAlgorithmId, algorithmId)
                .orderByDesc(AlgorithmModel::getVersion)
                .last("LIMIT 1");
        AlgorithmModel latest = modelMapper.selectOne(q);
        int currentVer = (latest != null && latest.getVersion() != null) ? latest.getVersion() : 0;
        int nextVer = currentVer + 1;
        Map<String, Object> res = new LinkedHashMap<String, Object>();
        res.put("algorithmId", algorithmId == null ? null : String.valueOf(algorithmId));
        res.put("currentVersionNumber", currentVer);
        res.put("nextVersionNumber", nextVer);
        res.put("currentVersion", currentVer > 0 ? ("v1.0." + currentVer) : "无历史版本");
        res.put("nextVersion", "v1.0." + nextVer);
        return res;
    }

    public List<FineTuneSession> listSessions() {
        List<FineTuneSession> rows = sessionMapper.selectList(new LambdaQueryWrapper<FineTuneSession>()
                .eq(FineTuneSession::getTenantId, currentTenant())
                .orderByDesc(FineTuneSession::getCreateTime)
                .last("LIMIT 100"));
        for (FineTuneSession s : rows) {
            syncSessionProgress(s);
        }
        return rows;
    }

    public FineTuneSession requireSession(Long id) {
        FineTuneSession s = sessionMapper.selectById(id);
        if (s == null || !Objects.equals(currentTenant(), s.getTenantId())) {
            throw new ServiceException("微调会话不存在或无权访问", 404);
        }
        return s;
    }

    public Map<String, Object> getSessionDetail(Long id) {
        FineTuneSession s = requireSession(id);
        syncSessionProgress(s);
        Map<String, Object> detail = new LinkedHashMap<String, Object>();
        detail.put("session", s);
        detail.put("logs", parseLogs(s.getLogsJson()));
        List<Map<String, Object>> samples = new ArrayList<Map<String, Object>>();
        if (s.getSourceDatasetId() != null) {
            List<AnnotationImage> imgs = imageMapper.selectList(new LambdaQueryWrapper<AnnotationImage>()
                    .eq(AnnotationImage::getTenantId, s.getTenantId())
                    .eq(AnnotationImage::getAnnotationId, s.getSourceDatasetId())
                    .orderByDesc(AnnotationImage::getId)
                    .last("LIMIT 60"));
            Map<Long, String> labelNames = new LinkedHashMap<Long, String>();
            List<AnnotationLabel> labels = labelMapper.selectList(new LambdaQueryWrapper<AnnotationLabel>()
                    .eq(AnnotationLabel::getTenantId, s.getTenantId())
                    .eq(AnnotationLabel::getAnnotationId, s.getSourceDatasetId()));
            for (AnnotationLabel lb : labels) {
                labelNames.put(lb.getId(), lb.getName());
            }
            for (AnnotationImage img : imgs) {
                Map<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("id", String.valueOf(img.getId()));
                row.put("imageName", img.getImageName());
                row.put("imagePath", img.getLocalPath());
                row.put("mediaWidth", img.getMediaWidth());
                row.put("mediaHeight", img.getMediaHeight());
                row.put("datasetSplit", img.getDatasetSplit());
                List<AnnotationInstance> anns = instanceMapper.selectList(new LambdaQueryWrapper<AnnotationInstance>()
                        .eq(AnnotationInstance::getTenantId, s.getTenantId())
                        .eq(AnnotationInstance::getAnnotationId, s.getSourceDatasetId())
                        .eq(AnnotationInstance::getImageId, img.getId()));
                List<Map<String, Object>> boxes = new ArrayList<Map<String, Object>>();
                for (AnnotationInstance inst : anns) {
                    Map<String, Object> b = new LinkedHashMap<String, Object>();
                    b.put("id", String.valueOf(inst.getId()));
                    b.put("label", labelNames.getOrDefault(inst.getLabelId(), "未命名"));
                    b.put("bboxData", inst.getAnnotationData());
                    boxes.add(b);
                }
                row.put("annotations", boxes);
                row.put("annotationCount", boxes.size());
                samples.add(row);
            }
        }
        detail.put("samples", samples);
        if (localAutoLabelClient != null) {
            detail.put("localAutoLabel", localAutoLabelClient.capabilities());
        }
        return detail;
    }

    @Transactional(rollbackFor = Exception.class)
    public FineTuneSession createSession(FineTuneSession req) {
        if (req.getAlgorithmId() == null) {
            throw new ServiceException("请选择目标算法", 400);
        }
        String tenant = currentTenant();
        Algorithm algo = algorithmMapper.selectById(req.getAlgorithmId());
        if (algo == null || (StringUtils.isNotBlank(algo.getTenantId()) && !Objects.equals(tenant, algo.getTenantId()))) {
            throw new ServiceException("所选算法不存在或无权访问", 404);
        }
        if (req.getBaseModelId() != null) {
            AlgorithmModel baseModel = modelMapper.selectById(req.getBaseModelId());
            if (baseModel == null || !Objects.equals(tenant, baseModel.getTenantId())) {
                throw new ServiceException("所选基座模型不存在或无权访问", 404);
            }
        }
        String sourceType = StringUtils.upperCase(StringUtils.defaultIfBlank(req.getSourceType(), "DATASET"), Locale.ROOT);
        if (!"LIVE".equals(sourceType) && !"RECORDING".equals(sourceType) && !"DATASET".equals(sourceType)) {
            throw new ServiceException("不支持的样本来源：" + sourceType, 400);
        }
        if ("DATASET".equals(sourceType) && req.getSourceDatasetId() == null) {
            throw new ServiceException("请选择已标注数据集", 400);
        }

        String nextVer = String.valueOf(nextVersion(req.getAlgorithmId()).get("nextVersion"));
        FineTuneSession s = new FineTuneSession();
        s.setId(IdWorker.getId());
        s.setTenantId(tenant);
        s.setActorId(currentActorId());
        s.setSessionName(StringUtils.defaultIfBlank(req.getSessionName(),
                algo.getName() + "-微调-" + nextVer));
        s.setSourceType(sourceType);
        s.setProtocol(StringUtils.upperCase(StringUtils.trimToNull(req.getProtocol()), Locale.ROOT));
        s.setDeviceRowId(StringUtils.trimToNull(req.getDeviceRowId()));
        s.setChannelId(StringUtils.trimToNull(req.getChannelId()));
        s.setRecordingStart(req.getRecordingStart());
        s.setRecordingEnd(req.getRecordingEnd());
        s.setSourceDatasetId(req.getSourceDatasetId());
        s.setMergeBaseDatasetId(req.getMergeBaseDatasetId());
        s.setAlgorithmId(req.getAlgorithmId());
        s.setBaseModelId(req.getBaseModelId());
        s.setTargetVersion(StringUtils.defaultIfBlank(req.getTargetVersion(), nextVer));
        s.setNodeId(req.getNodeId());
        s.setEpochs(req.getEpochs() == null || req.getEpochs() <= 0 ? 30 : Math.min(300, req.getEpochs()));
        s.setBatchSize(req.getBatchSize() == null || req.getBatchSize() <= 0 ? 16 : Math.min(128, req.getBatchSize()));
        s.setImgSize(req.getImgSize() == null || req.getImgSize() <= 0 ? 640 : req.getImgSize());
        s.setFrameCount(req.getFrameCount() == null || req.getFrameCount() <= 0 ? 20 : Math.min(200, req.getFrameCount()));
        s.setIntervalSec(req.getIntervalSec() == null || req.getIntervalSec() <= 0 ? 2.0 : req.getIntervalSec());
        s.setAutoLabelMode(StringUtils.upperCase(StringUtils.defaultIfBlank(req.getAutoLabelMode(), "LOCAL_VLM"), Locale.ROOT));
        s.setAcceptThreshold(req.getAcceptThreshold() == null ? new BigDecimal("0.7500") : req.getAcceptThreshold());

        List<String> logs = new ArrayList<String>();
        logs.add(logLine("微调会话已创建：目标算法=" + algo.getName() + "，目标版本=" + s.getTargetVersion()));
        if ("DATASET".equals(sourceType)) {
            Long totalImgs = imageMapper.selectCount(new LambdaQueryWrapper<AnnotationImage>()
                    .eq(AnnotationImage::getTenantId, tenant)
                    .eq(AnnotationImage::getAnnotationId, s.getSourceDatasetId()));
            List<Map<String, Object>> distinctAnnotated = instanceMapper.selectMaps(
                    new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<AnnotationInstance>()
                            .select("COUNT(DISTINCT image_id) AS cnt")
                            .eq("tenant_id", tenant)
                            .eq("annotation_id", s.getSourceDatasetId())
                            .eq("is_deleted", 0));
            int annotatedImgCount = 0;
            if (distinctAnnotated != null && !distinctAnnotated.isEmpty() && distinctAnnotated.get(0) != null) {
                Object cnt = distinctAnnotated.get(0).get("cnt");
                if (cnt instanceof Number) {
                    annotatedImgCount = ((Number) cnt).intValue();
                }
            }
            s.setCapturedCount(totalImgs == null ? 0 : totalImgs.intValue());
            s.setLabeledCount(annotatedImgCount);
            s.setStatus("READY_FOR_REVIEW");
            s.setProgress(50);
            logs.add(logLine("已绑定数据集 ID=" + s.getSourceDatasetId() + "（样本 " + s.getCapturedCount() + " 张，已标注 " + s.getLabeledCount() + " 张）"));
        } else {
            s.setStatus("READY_FOR_REVIEW");
            s.setProgress(25);
            logs.add(logLine("已登记视频源抽帧微调配置（" + sourceType + " / " + s.getProtocol() + "），确认后可一键冻结并启动微调"));
        }
        s.setLogsJson(writeLogs(logs));
        s.setCreateTime(new Date());
        s.setUpdateTime(new Date());
        sessionMapper.insert(s);
        return s;
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean removeSample(Long sessionId, Long imageId) {
        FineTuneSession s = requireSession(sessionId);
        if (s.getSourceDatasetId() == null) {
            return false;
        }
        instanceMapper.delete(new LambdaQueryWrapper<AnnotationInstance>()
                .eq(AnnotationInstance::getTenantId, s.getTenantId())
                .eq(AnnotationInstance::getAnnotationId, s.getSourceDatasetId())
                .eq(AnnotationInstance::getImageId, imageId));
        int removed = imageMapper.delete(new LambdaQueryWrapper<AnnotationImage>()
                .eq(AnnotationImage::getTenantId, s.getTenantId())
                .eq(AnnotationImage::getAnnotationId, s.getSourceDatasetId())
                .eq(AnnotationImage::getId, imageId));
        if (removed > 0) {
            s.setCapturedCount(Math.max(0, (s.getCapturedCount() == null ? 0 : s.getCapturedCount()) - 1));
            List<String> logs = parseLogs(s.getLogsJson());
            logs.add(logLine("已剔除样本 ID=" + imageId));
            s.setLogsJson(writeLogs(logs));
            s.setUpdateTime(new Date());
            sessionMapper.updateById(s);
        }
        return removed > 0;
    }

    /**
     * 一键启动微调：自动划分冻结数据集 -> 新建训练任务记录 -> 调用 CloudTrainingService 启动训练。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> startFineTune(Long sessionId, Long overrideNodeId, Integer overrideEpochs) {
        FineTuneSession s = requireSession(sessionId);
        if (s.getSourceDatasetId() == null) {
            throw new ServiceException("请先绑定或采集包含样本的数据集后再启动微调", 400);
        }
        Long nodeId = overrideNodeId != null ? overrideNodeId : s.getNodeId();
        if (nodeId == null) {
            throw new ServiceException("请选择用于微调训练的 GPU 算力节点", 400);
        }
        int epochs = overrideEpochs != null && overrideEpochs > 0 ? overrideEpochs : (s.getEpochs() == null ? 30 : s.getEpochs());
        List<String> logs = parseLogs(s.getLogsJson());

        // 1) 自动分层划分并生成冻结版本快照
        DataRequests.Split split = new DataRequests.Split();
        split.setMode("stratified");
        split.setTrainPercent(80);
        split.setSeed(42L);
        split.setVersionName(s.getTargetVersion() + "-微调快照");
        DatasetVersion version = dataManagementService.split(s.getSourceDatasetId(), split);
        logs.add(logLine("数据集已自动分层划分并冻结：train=" + (version == null ? 0 : version.getTrainCount())
                + ", val=" + (version == null ? 0 : version.getValidationCount())));

        // 2) 创建算法训练任务记录
        AlgorithmTraining training = new AlgorithmTraining();
        training.setTenantId(s.getTenantId());
        training.setAlgorithmId(s.getAlgorithmId());
        training.setDatasetId(s.getSourceDatasetId());
        training.setTaskName(s.getSessionName());
        training.setTrainStatus(AlgorithmTrainingStatusEnum.pending);
        training.setEpochTotal(epochs);
        training.setEpochCurrent(0);
        training.setProgress(0);
        training.setCreateUser(LoginHelper.getUserId());
        trainingService.save(training);

        // 3) 调 CloudTrainingService 启动微调训练（开启自动入库；extraParams 仅允许 TrainingOptions 白名单字段）
        Algorithm targetAlgo = algorithmMapper.selectById(s.getAlgorithmId());
        boolean useAlgoWeight = s.getBaseModelId() != null
                && targetAlgo != null && StringUtils.isNotBlank(targetAlgo.getPtModelFilePath());
        if (s.getBaseModelId() != null && !useAlgoWeight) {
            logs.add(logLine("目标算法尚未绑定 PT 基础权重，自动回退为系统预训练权重发起微调"));
        }
        ComputeRequests.Start startReq = new ComputeRequests.Start();
        startReq.setNodeId(nodeId);
        startReq.setDatasetId(s.getSourceDatasetId());
        startReq.setModelSource(useAlgoWeight ? "algorithm" : "preset");
        startReq.setEpochs(epochs);
        startReq.setBatchSize(s.getBatchSize() == null ? 16 : s.getBatchSize());
        startReq.setImgSize(s.getImgSize() == null ? 640 : s.getImgSize());
        Map<String, Object> extra = new LinkedHashMap<String, Object>();
        extra.put("autoPublish", Boolean.TRUE);
        try {
            startReq.setExtraParams(objectMapper.writeValueAsString(extra));
        } catch (Exception ex) {
            throw new ServiceException("序列化微调参数失败", 500);
        }

        if (trainingPublicationService != null) {
            trainingPublicationService.configure(training.getId(), true);
        }
        RemoteTrainingService.StartResult started = cloudTrainingService.start(training.getId(), startReq);
        logs.add(logLine("微调任务已提交至 GPU 节点 ID=" + nodeId + "，训练任务 ID=" + training.getId()));

        s.setNodeId(nodeId);
        s.setEpochs(epochs);
        s.setTrainingId(training.getId());
        s.setStatus("TRAINING");
        s.setProgress(75);
        s.setLogsJson(writeLogs(logs));
        s.setUpdateTime(new Date());
        sessionMapper.updateById(s);

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("session", s);
        result.put("trainingId", String.valueOf(training.getId()));
        result.put("executionId", started.getExecutionId());
        result.put("message", started.getMessage());
        return result;
    }

    private void syncSessionProgress(FineTuneSession s) {
        if (s == null || !"TRAINING".equals(s.getStatus()) || s.getTrainingId() == null) {
            return;
        }
        try {
            AlgorithmTraining t = trainingService.getById(s.getTrainingId());
            if (t == null) {
                return;
            }
            boolean changed = false;
            String code = t.getTrainStatus() == null ? "" : t.getTrainStatus().getCode();
            if ("completed".equalsIgnoreCase(code)) {
                s.setStatus("COMPLETED");
                s.setProgress(100);
                changed = true;
            } else if ("failed".equalsIgnoreCase(code) || "stop".equalsIgnoreCase(code)) {
                s.setStatus("FAILED");
                s.setErrorMessage(StringUtils.defaultIfBlank(t.getErrorMessage(), "训练已中止"));
                changed = true;
            } else if (t.getProgress() != null) {
                int mapped = Math.min(99, Math.max(s.getProgress() == null ? 75 : s.getProgress(), 75 + (int) Math.round(t.getProgress() * 0.24)));
                if (!Objects.equals(s.getProgress(), mapped)) {
                    s.setProgress(mapped);
                    changed = true;
                }
            }
            if (trainingPublicationService != null && s.getPublishedModelId() == null) {
                Map<String, Object> pub = trainingPublicationService.status(s.getTrainingId());
                Object modelIdObj = pub == null ? null : pub.get("model_id");
                if (modelIdObj != null && StringUtils.isNumeric(String.valueOf(modelIdObj))) {
                    s.setPublishedModelId(Long.valueOf(String.valueOf(modelIdObj)));
                    changed = true;
                }
            }
            if (changed) {
                s.setUpdateTime(new Date());
                sessionMapper.updateById(s);
            }
        } catch (Exception ex) {
            log.debug("同步微调会话训练状态跳过 sessionId={} err={}", s.getId(), ex.getMessage());
        }
    }

    private List<String> parseLogs(String raw) {
        if (StringUtils.isBlank(raw)) {
            return new ArrayList<String>();
        }
        try {
            return new ArrayList<String>(objectMapper.readValue(raw, new TypeReference<List<String>>() {
            }));
        } catch (Exception ex) {
            return new ArrayList<String>();
        }
    }

    private String writeLogs(List<String> logs) {
        try {
            List<String> trimmed = logs.size() > 150 ? logs.subList(logs.size() - 150, logs.size()) : logs;
            return objectMapper.writeValueAsString(trimmed);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private static String logLine(String msg) {
        return "[" + new SimpleDateFormat("HH:mm:ss").format(new Date()) + "] " + msg;
    }
}
