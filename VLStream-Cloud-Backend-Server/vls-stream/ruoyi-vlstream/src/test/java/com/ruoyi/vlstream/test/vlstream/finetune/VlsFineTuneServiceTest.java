package com.ruoyi.vlstream.test.vlstream.finetune;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.vlstream.test.vlstream.compute.CloudTrainingService;
import com.ruoyi.vlstream.test.vlstream.data.DataManagementService;
import com.ruoyi.vlstream.test.vlstream.data.LocalAutoLabelClient;
import com.ruoyi.vlstream.test.vlstream.mapper.VlsAlgorithmMapper;
import com.ruoyi.vlstream.test.vlstream.mapper.VlsAlgorithmModelMapper;
import com.ruoyi.vlstream.test.vlstream.mapper.VlsAnnotationImageMapper;
import com.ruoyi.vlstream.test.vlstream.mapper.VlsAnnotationInstanceMapper;
import com.ruoyi.vlstream.test.vlstream.mapper.VlsAnnotationLabelMapper;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.Algorithm;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.AlgorithmModel;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.AlgorithmTraining;
import com.ruoyi.vlstream.test.vlstream.compute.ComputeRequests;
import com.ruoyi.vlstream.test.vlstream.service.IVlsAlgorithmTrainingService;
import com.ruoyi.vlstream.test.vlstream.service.RemoteTrainingService;
import com.ruoyi.vlstream.test.vlstream.service.TrainingOptions;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("dev")
class VlsFineTuneServiceTest {

    @Test
    void nextVersionIncrementsFromLatestModel() {
        VlsAlgorithmModelMapper modelMapper = mock(VlsAlgorithmModelMapper.class);
        VlsFineTuneService service = new VlsFineTuneService(
                mock(FineTuneSessionMapper.class),
                modelMapper,
                mock(VlsAlgorithmMapper.class),
                mock(VlsAnnotationImageMapper.class),
                mock(VlsAnnotationInstanceMapper.class),
                mock(VlsAnnotationLabelMapper.class),
                mock(IVlsAlgorithmTrainingService.class),
                mock(DataManagementService.class),
                mock(CloudTrainingService.class),
                new ObjectMapper()
        );

        when(modelMapper.selectOne(any())).thenReturn(null);
        Map<String, Object> first = service.nextVersion(100L);
        assertEquals("v1.0.1", first.get("nextVersion"));
        assertEquals(1, first.get("nextVersionNumber"));

        AlgorithmModel latest = new AlgorithmModel();
        latest.setVersion(3);
        when(modelMapper.selectOne(any())).thenReturn(latest);
        Map<String, Object> next = service.nextVersion(100L);
        assertEquals("v1.0.4", next.get("nextVersion"));
        assertEquals(4, next.get("nextVersionNumber"));
    }

    @Test
    void localAutoLabelRoutingSplitsConfidenceAndFlagsClassConflict() {
        Map<String, Object> high = box("person", 0.92, 0.1, 0.1, 0.2, 0.2);
        Map<String, Object> lowDrop = box("person", 0.10, 0.8, 0.8, 0.1, 0.1);
        Map<String, Object> midReview = box("helmet", 0.50, 0.5, 0.5, 0.1, 0.1);
        Map<String, Object> conflictA = box("cat", 0.88, 0.2, 0.2, 0.3, 0.3);
        Map<String, Object> conflictB = box("dog", 0.85, 0.21, 0.21, 0.3, 0.3);

        List<Map<String, Object>> routed = LocalAutoLabelClient.routePredictions(
                Arrays.asList(high, lowDrop, midReview, conflictA, conflictB), 0.75, 0.25, 0.70);

        assertEquals(4, routed.size());
        assertEquals("AUTO_ACCEPT", routed.get(0).get("route"));
        assertEquals("HUMAN_REVIEW", routed.get(1).get("route"));
        assertEquals(Boolean.TRUE, routed.get(2).get("classConflict"));
        assertEquals("HUMAN_REVIEW", routed.get(2).get("route"));
        assertEquals(Boolean.TRUE, routed.get(3).get("classConflict"));
        assertEquals("HUMAN_REVIEW", routed.get(3).get("route"));
    }

    @Test
    void startFineTuneProducesTrainingOptionsCompatibleExtraParams() {
        FineTuneSessionMapper sessionMapper = mock(FineTuneSessionMapper.class);
        VlsAlgorithmMapper algorithmMapper = mock(VlsAlgorithmMapper.class);
        IVlsAlgorithmTrainingService trainingService = mock(IVlsAlgorithmTrainingService.class);
        DataManagementService dataService = mock(DataManagementService.class);
        CloudTrainingService cloudTrainingService = mock(CloudTrainingService.class);

        VlsFineTuneService service = new VlsFineTuneService(
                sessionMapper,
                mock(VlsAlgorithmModelMapper.class),
                algorithmMapper,
                mock(VlsAnnotationImageMapper.class),
                mock(VlsAnnotationInstanceMapper.class),
                mock(VlsAnnotationLabelMapper.class),
                trainingService,
                dataService,
                cloudTrainingService,
                new ObjectMapper()
        );

        FineTuneSession session = new FineTuneSession();
        session.setId(55L);
        session.setTenantId("000000");
        session.setSessionName("helmet-ft");
        session.setSourceDatasetId(200L);
        session.setAlgorithmId(300L);
        session.setTargetVersion("v1.0.2");
        session.setNodeId(9L);
        session.setEpochs(20);
        session.setBatchSize(16);
        session.setImgSize(640);
        when(sessionMapper.selectById(55L)).thenReturn(session);
        when(algorithmMapper.selectById(300L)).thenReturn(new Algorithm());
        when(trainingService.save(any(AlgorithmTraining.class))).thenAnswer(inv -> {
            AlgorithmTraining t = inv.getArgument(0);
            t.setId(777L);
            return true;
        });
        RemoteTrainingService.StartResult started = new RemoteTrainingService.StartResult();
        started.setExecutionId("exec-1");
        started.setMessage("queued");
        when(cloudTrainingService.start(eq(777L), any(ComputeRequests.Start.class))).thenReturn(started);

        service.startFineTune(55L, 9L, 20);

        ArgumentCaptor<ComputeRequests.Start> cap = ArgumentCaptor.forClass(ComputeRequests.Start.class);
        verify(cloudTrainingService).start(eq(777L), cap.capture());
        ComputeRequests.Start req = cap.getValue();
        TrainingOptions parsed = new TrainingOptions(req.getEpochs(), req.getBatchSize(), req.getImgSize(), req.getExtraParams());
        assertTrue(parsed.isAutoPublish());
    }

    private static Map<String, Object> box(String label, double conf, double x, double y, double w, double h) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("label", label);
        m.put("confidence", conf);
        m.put("x", x);
        m.put("y", y);
        m.put("width", w);
        m.put("height", h);
        return m;
    }
}
